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
package org.eclipse.fennec.services.provider.messaging;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.cloudevents.CloudEventCodec;

/**
 * Publishes a stream every receiver shares (#252): the service is asked once
 * for all of them, and every value goes out on the channel at the source's
 * pace — the next is asked for when the broker has the one before, never when
 * a receiver is ready, so no receiver slows the others down.
 *
 * <p>That is a run. One begins as soon as both a service and a connection are
 * there, and another when a different service takes over or the connection is
 * back after a loss: without a connection the source is let go, instead of
 * producing for nobody. A stream that ended is over for good, and the same
 * service is not asked again.
 *
 * <p>The source is asked on a thread of this class's own, never on one that
 * confirms messages: what a source does when it is asked is its own affair.
 */
final class BroadcastChannel {

	private static final Logger LOG = Logger.getLogger(BroadcastChannel.class.getName());

	private final String channel;

	private final Supplier<Object> service;

	private final Function<Object, Flow.Publisher<CloudEventCodec.Message>> source;

	private final Supplier<CloudEventCodec.Message> end;

	private final Function<CloudEventCodec.Message, CompletionStage<Void>> publish;

	private final BooleanSupplier connected;

	private final Executor executor;

	private Run run;

	/** The service whose stream ended. */
	private Object finished;

	/** Whether the last thing receivers heard was that it is over. */
	private boolean over;

	private boolean closed;

	private boolean checking;

	private boolean again;

	/**
	 * @param service what broadcasts now, or null
	 * @param source  the messages of its stream; a failure with
	 *                {@link MessagingOperationDispatcher.BroadcastFailed}
	 *                carries the last one
	 * @param end     what says that a broadcast is over
	 */
	BroadcastChannel(String channel, Supplier<Object> service,
			Function<Object, Flow.Publisher<CloudEventCodec.Message>> source,
			Supplier<CloudEventCodec.Message> end, Function<CloudEventCodec.Message, CompletionStage<Void>> publish,
			BooleanSupplier connected, Executor executor) {
		this.channel = channel;
		this.service = service;
		this.source = source;
		this.end = end;
		this.publish = publish;
		this.connected = connected;
		this.executor = executor;
	}

	/** The service or the connection may be another now. Never waits; one check at a time. */
	void check() {
		synchronized (this) {
			if (checking) {
				again = true;
				return;
			}
			checking = true;
		}
		executor.execute(this::checkUntilQuiet);
	}

	private void checkUntilQuiet() {
		while (true) {
			try {
				decide();
			} catch (RuntimeException failed) {
				LOG.log(Level.WARNING, "[DDSR-MSG] the broadcast on " + channel + " could not start", failed);
			}
			synchronized (this) {
				if (!again) {
					checking = false;
					return;
				}
				again = false;
			}
		}
	}

	private void decide() {
		if (!connected.getAsBoolean()) {
			// The value that finds no connection ends the run.
			return;
		}
		Object now = service.get();
		Run begun = null;
		Run replaced;
		synchronized (this) {
			if (closed || (run == null ? now == null || now == finished : run.service == now)) {
				return;
			}
			replaced = run;
			run = now == null || now == finished ? null : new Run(now);
			begun = run;
			if (begun != null) {
				over = false;
				finished = null;
			}
		}
		if (replaced != null) {
			replaced.cancel();
		}
		if (begun != null) {
			source.apply(now).subscribe(begun);
		}
	}

	/** Ends the run and tells the receivers; completes when the broker has that. */
	CompletionStage<Void> close() {
		Run running;
		boolean told;
		synchronized (this) {
			if (closed) {
				return CompletableFuture.completedFuture(null);
			}
			closed = true;
			running = run;
			run = null;
			told = over;
		}
		if (running != null) {
			running.cancel();
		}
		return told || !connected.getAsBoolean() ? CompletableFuture.completedFuture(null) : publish.apply(end.get());
	}

	/** Whether this run is still the one; then it is no longer. */
	private synchronized boolean finish(Run which, boolean ended) {
		if (run != which) {
			return false;
		}
		run = null;
		if (ended) {
			finished = which.service;
			over = true;
		}
		return true;
	}

	private synchronized boolean isCurrent(Run which) {
		return run == which;
	}

	private final class Run implements Flow.Subscriber<CloudEventCodec.Message> {

		private final Object service;

		private volatile Flow.Subscription subscription;

		Run(Object service) {
			this.service = service;
		}

		@Override
		public void onSubscribe(Flow.Subscription subscription) {
			this.subscription = subscription;
			if (isCurrent(this)) {
				subscription.request(1);
			} else {
				subscription.cancel();
			}
		}

		@Override
		public void onNext(CloudEventCodec.Message message) {
			if (!isCurrent(this)) {
				return;
			}
			publish.apply(message).whenComplete((sent, lost) -> executor.execute(() -> {
				if (lost != null && !connected.getAsBoolean()) {
					if (finish(this, false)) {
						LOG.info("[DDSR-MSG] the broadcast on " + channel
								+ " pauses: its connection is gone, and it begins again with the next");
						cancel();
						// It may be back already, and its check was before this.
						check();
					}
					return;
				}
				if (lost != null) {
					LOG.fine(() -> "[DDSR-MSG] a value of the broadcast on " + channel + " was lost: " + lost);
				}
				if (isCurrent(this)) {
					subscription.request(1);
				}
			}));
		}

		@Override
		public void onError(Throwable failure) {
			if (!finish(this, true)) {
				return;
			}
			if (failure instanceof MessagingOperationDispatcher.BroadcastFailed failed) {
				publish.apply(failed.last());
			} else {
				LOG.log(Level.WARNING, "[DDSR-MSG] the broadcast on " + channel + " could not go on", failure);
				publish.apply(end.get());
			}
		}

		@Override
		public void onComplete() {
			if (finish(this, true)) {
				LOG.info("[DDSR-MSG] the broadcast on " + channel + " is over");
				publish.apply(end.get());
			}
		}

		void cancel() {
			Flow.Subscription open = subscription;
			if (open != null) {
				open.cancel();
			}
		}
	}
}
