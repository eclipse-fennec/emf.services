/********************************************************************
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Data In Motion Consulting - initial implementation
 ********************************************************************/

package org.eclipse.fennec.conditions.client.internal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Flow;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionReport;
import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.ConditionsFactory;
import org.eclipse.fennec.conditions.client.ConditionListener;
import org.eclipse.fennec.conditions.client.RemoteConditions;
import org.eclipse.fennec.conditions.client.Reporting;
import org.eclipse.fennec.conditions.client.api.Conditions;
import org.eclipse.fennec.conditions.client.api.InvalidConditionException;
import org.eclipse.fennec.conditions.client.api.NoConsumerSessionException;

/**
 * Follows conditions over one stream of changes, whatever their number.
 *
 * <p>The stream has no replay and does not say when it is open. So the
 * states are asked for after it was opened, once more shortly after, and
 * then every now and then; of two states the larger revision counts. When
 * the stream ends, everything is unknown and starts over.
 *
 * <p>Everything happens on the worker, which must have exactly one thread.
 * Listeners are told on it as well, and one that starts a component there
 * takes as long as that does; reports lapse unless repeated in time, so they
 * have a worker of their own. Both are the caller's to stop, after
 * {@link #close()}.
 */
final class RemoteConditionsImpl implements RemoteConditions, AutoCloseable {

	private static final Logger LOG = Logger.getLogger(RemoteConditionsImpl.class.getName());

	/** The stream is certainly open by then. */
	static final long SOON_SECONDS = 2;

	static final long REGULAR_SECONDS = 30;

	private static final long LONGEST_RETRY_SECONDS = 5;

	private static final int REPORT_VALID_SECONDS = 60;

	private static final long REPORT_AGAIN_SECONDS = REPORT_VALID_SECONDS / 3;

	private final Supplier<Conditions> service;

	private final Supplier<String> consumerId;

	private final ScheduledExecutorService worker;

	private final ScheduledExecutorService reporter;

	private final String tag;

	/** Once found it is kept: a proxy finds its service again by itself. */
	private volatile Conditions remote;

	private volatile boolean closed;

	// Only touched by the worker.
	private final List<Watch> watches = new ArrayList<>();
	private Changes changes;
	private ScheduledFuture<?> next;
	private long retrySeconds = 1;
	private boolean away;

	/**
	 * @param service finds the contract at the broker; throws when it is not there
	 * @param consumerId how this node names itself to the broker
	 * @param worker follows the conditions and tells the listeners
	 * @param reporter repeats the reports
	 * @param node the node's name, or null where the framework is one node
	 */
	RemoteConditionsImpl(Supplier<Conditions> service, Supplier<String> consumerId, ScheduledExecutorService worker,
			ScheduledExecutorService reporter, String node) {
		this.service = service;
		this.consumerId = consumerId;
		this.worker = worker;
		this.reporter = reporter;
		this.tag = LocalCondition.tag(node);
	}

	@Override
	public AutoCloseable watch(String id, ConditionListener listener) {
		return add(new Watch(Objects.requireNonNull(id, "id"), null, Objects.requireNonNull(listener, "listener")));
	}

	@Override
	public AutoCloseable declare(ConditionDefinition definition, ConditionListener listener) {
		return add(new Watch(Objects.requireNonNull(definition.getId(), "the condition's id"),
				EcoreUtil.copy(definition), Objects.requireNonNull(listener, "listener")));
	}

	@Override
	public Reporting report(String name) {
		return new Repeated(Objects.requireNonNull(name, "name"));
	}

	/** Nobody is told anything after this; the node's own conditions end with its session. */
	@Override
	public void close() {
		closed = true;
		run(() -> {
			watches.clear();
			disconnect();
		});
	}

	private AutoCloseable add(Watch watch) {
		run(() -> {
			watches.add(watch);
			synchronize();
		});
		return () -> run(() -> remove(watch));
	}

	private void remove(Watch watch) {
		if (!watches.remove(watch)) {
			return;
		}
		boolean shared = watches.stream().anyMatch(other -> other.own != null && other.id.equals(watch.id));
		if (watch.declared && remote != null && !shared) {
			try {
				remote.unregisterForSession(consumerId.get(), watch.id);
			} catch (Exception failure) {
				LOG.log(Level.FINE, tag + watch.id + " was not removed, it ends with the session", failure);
			}
		}
		if (watches.isEmpty()) {
			disconnect();
		}
	}

	private void run(Runnable task) {
		run(worker, task);
	}

	private void run(ScheduledExecutorService on, Runnable task) {
		try {
			on.execute(task);
		} catch (RejectedExecutionException stopped) {
			LOG.log(Level.FINE, tag + "the client has stopped", stopped);
		}
	}

	// ---- on the worker ------------------------------------------------

	private Conditions remote() {
		Conditions found = remote;
		return found != null ? found : service.get();
	}

	private void synchronizeIn(long seconds) {
		if (next != null) {
			next.cancel(false);
		}
		next = worker.schedule(this::synchronize, seconds, TimeUnit.SECONDS);
	}

	/** Asks for every state there is and tells whoever knows an older one. */
	private void synchronize() {
		if (closed || watches.isEmpty()) {
			return;
		}
		try {
			boolean opened = changes == null;
			if (opened) {
				remote = remote();
				watches.forEach(watch -> watch.revision = -1);
				changes = new Changes();
				remote.changes().subscribe(changes);
			}
			Map<String, ConditionState> states = new HashMap<>();
			List<ConditionState> answered = remote.getStates();
			if (answered != null) {
				answered.forEach(state -> states.put(state.getConditionId(), state));
			}
			boolean soon = opened;
			for (Watch watch : List.copyOf(watches)) {
				soon |= !settle(watch, states.get(watch.remoteId()));
			}
			retrySeconds = 1;
			if (away) {
				away = false;
				LOG.info(() -> tag + "the conditions at the broker can be asked again");
			}
			synchronizeIn(soon ? SOON_SECONDS : REGULAR_SECONDS);
		} catch (Exception | Error failure) {
			lost(failure);
		}
	}

	/** @return false if it has to be looked at again soon */
	private boolean settle(Watch watch, ConditionState state) throws Exception {
		if (watch.own != null && (state == null || !watch.declared)) {
			try {
				watch.tell(remote.registerForSession(consumerId.get(), watch.own));
				watch.declared = true;
			} catch (NoConsumerSessionException early) {
				watch.report(Level.INFO, "waits for this node's session at the broker: " + early.getMessage());
				watch.unknown();
				return false;
			} catch (InvalidConditionException refusal) {
				// Not for good: the session may have had too many, or the broker may take none until it is set up otherwise.
				watch.report(Level.SEVERE, "is refused by the broker, trying again: " + refusal.getMessage());
				watch.unknown();
			}
			return true;
		}
		if (state != null) {
			watch.tell(state);
		} else if (watch.own == null) {
			watch.missing();
		}
		return true;
	}

	private void changed(ConditionState state) {
		for (Watch watch : List.copyOf(watches)) {
			if (!watch.remoteId().equals(state.getConditionId())) {
				continue;
			}
			if (watch.own != null && state.isRemoved()) {
				// Its session was gone for a moment; nobody took it back.
				watch.declared = false;
				synchronizeIn(0);
			} else {
				watch.tell(state);
			}
		}
	}

	private void lost(Throwable why) {
		disconnect();
		if (closed || watches.isEmpty()) {
			return;
		}
		LOG.log(retrySeconds == 1 ? Level.INFO : Level.FINE,
				() -> tag + "the conditions at the broker cannot be asked, trying again: " + why);
		away = true;
		watches.forEach(Watch::unknown);
		synchronizeIn(retrySeconds);
		retrySeconds = Math.min(LONGEST_RETRY_SECONDS, retrySeconds * 2);
	}

	private void disconnect() {
		Changes open = changes;
		changes = null;
		if (next != null) {
			next.cancel(false);
			next = null;
		}
		if (open != null) {
			open.cancel();
		}
	}

	/** One connection's stream; what an earlier one still says is ignored. */
	private final class Changes implements Flow.Subscriber<ConditionState> {

		private volatile Flow.Subscription subscription;

		private volatile boolean cancelled;

		@Override
		public void onSubscribe(Flow.Subscription granted) {
			subscription = granted;
			if (cancelled) {
				granted.cancel();
				return;
			}
			granted.request(Long.MAX_VALUE);
		}

		@Override
		public void onNext(ConditionState state) {
			current(() -> changed(state));
		}

		@Override
		public void onError(Throwable failure) {
			current(() -> lost(failure));
		}

		@Override
		public void onComplete() {
			current(() -> lost(new IllegalStateException("the stream of changes ended")));
		}

		private void current(Runnable task) {
			run(() -> {
				if (changes == this) {
					task.run();
				}
			});
		}

		void cancel() {
			cancelled = true;
			Flow.Subscription open = subscription;
			if (open != null) {
				open.cancel();
			}
		}
	}

	/** One report, repeated until it is closed. */
	private final class Repeated implements Reporting {

		private final String name;
		private volatile boolean ended;

		// Only touched by the reporter.
		private ConditionReport saying;
		private ScheduledFuture<?> again;
		private long retry = 1;
		private boolean failing;

		Repeated(String name) {
			this.name = name;
		}

		@Override
		public void set(boolean fulfilled, String reason) {
			ConditionReport report = ConditionsFactory.eINSTANCE.createConditionReport();
			report.setName(name);
			report.setFulfilled(fulfilled);
			report.setReason(reason);
			report.setValidSeconds(REPORT_VALID_SECONDS);
			run(reporter, () -> {
				if (saying == null || !EcoreUtil.equals(saying, report)) {
					saying = report;
					send();
				}
			});
		}

		@Override
		public void close() {
			ended = true;
			run(reporter, () -> {
				if (again != null) {
					again.cancel(false);
				}
			});
		}

		private void send() {
			if (again != null) {
				again.cancel(false);
			}
			if (ended || closed) {
				return;
			}
			long next = REPORT_AGAIN_SECONDS;
			try {
				Conditions told = remote();
				remote = told;
				told.report(EcoreUtil.copy(saying));
				if (failing) {
					LOG.info(() -> tag + "'" + name + "' is reported again");
				}
				failing = false;
				retry = 1;
			} catch (Exception | Error failure) {
				LOG.log(failing ? Level.FINE : Level.WARNING,
						() -> tag + "'" + name + "' could not be reported, trying again: " + failure);
				failing = true;
				next = retry;
				retry = Math.min(REPORT_AGAIN_SECONDS, retry * 2);
			}
			again = reporter.schedule(this::send, next, TimeUnit.SECONDS);
		}
	}

	private final class Watch {

		final String id;
		/** The definition of a condition of this node's own, or null for one of the broker's. */
		final ConditionDefinition own;
		private final ConditionListener listener;

		boolean declared;
		long revision = -1;
		private ConditionState told;
		private boolean lost;
		private String reported;

		Watch(String id, ConditionDefinition own, ConditionListener listener) {
			this.id = id;
			this.own = own;
			this.listener = listener;
		}

		String remoteId() {
			return own == null ? id : consumerId.get() + "/" + id;
		}

		void tell(ConditionState state) {
			if (state.getRevision() <= revision) {
				return;
			}
			revision = state.getRevision();
			if (!state.isKnown()) {
				report(Level.INFO, "cannot be said yet, the broker has just started");
				unknown();
				return;
			}
			ConditionState copy = EcoreUtil.copy(state);
			copy.setConditionId(id);
			told = copy;
			lost = false;
			reported = null;
			safely(() -> listener.changed(EcoreUtil.copy(copy)));
		}

		/** The broker has no such condition. */
		void missing() {
			if (told == null) {
				report(Level.INFO, "is not registered at the broker yet");
			} else if (!told.isRemoved()) {
				ConditionState gone = ConditionsFactory.eINSTANCE.createConditionState();
				gone.setConditionId(id);
				gone.setRemoved(true);
				told = gone;
				lost = false;
				safely(() -> listener.changed(EcoreUtil.copy(gone)));
			}
		}

		void unknown() {
			if (told != null && !lost) {
				lost = true;
				safely(listener::unknown);
			}
		}

		/** Once, until something else is to be said. */
		void report(Level level, String what) {
			if (!what.equals(reported)) {
				reported = what;
				LOG.log(level, () -> tag + "the condition '" + id + "' " + what);
			}
		}

		private void safely(Runnable telling) {
			try {
				telling.run();
			} catch (RuntimeException | Error failure) {
				LOG.log(Level.WARNING, tag + "a listener of '" + id + "' failed", failure);
			}
		}
	}
}
