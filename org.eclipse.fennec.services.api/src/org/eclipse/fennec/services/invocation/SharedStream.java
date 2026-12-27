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

package org.eclipse.fennec.services.invocation;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Flow;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.OverflowPolicy;

/**
 * One stream, made once and received by many: what a distribution puts
 * between a service that broadcasts and whoever listens.
 *
 * <p>The source is asked when the first receiver comes and cancelled when
 * the last one goes. In between is one <em>run</em>. Every run keeps its own
 * receivers and its own subscription, so what an earlier run still says,
 * or a subscription that arrives after everybody left, never reaches the
 * next one. When a run is over, however it ended or failed to start, its
 * receivers are told and the next receiver begins a new one.
 *
 * <p>The source is asked and subscribed on a thread of its own, outside
 * every lock: a source that pushes its values on the subscribing thread
 * holds up nobody.
 *
 * <p>Each receiver has a buffer, and the policy says what happens when it
 * is full: {@code DISCARD_OLDEST} drops that receiver's oldest value,
 * {@code FAIL} ends that receiver with a failure behind what it was sent,
 * {@code BLOCK} asks the source for the next value only once every
 * receiver has room. No thread waits for that.
 *
 * @param <T> what is received
 */
public final class SharedStream<T> implements Flow.Publisher<T> {

	private static final Logger LOG = Logger.getLogger(SharedStream.class.getName());

	private final Supplier<? extends Flow.Publisher<T>> source;

	private final OverflowPolicy policy;

	private final int buffer;

	private final String describe;

	private final Object lock = new Object();

	/** The run a receiver joins; {@code null} when the next one begins a new run. */
	private Run current;

	/**
	 * @param source   makes the stream, asked once per run
	 * @param policy   what happens when a receiver's buffer is full
	 * @param buffer   how many values wait for one receiver
	 * @param describe what this is, for the log and for a receiver that
	 *                 fell behind
	 */
	public SharedStream(Supplier<? extends Flow.Publisher<T>> source, OverflowPolicy policy, int buffer,
			String describe) {
		if (buffer < 1) {
			throw new IllegalArgumentException("a buffer of " + buffer + " holds nothing");
		}
		this.source = source;
		this.policy = policy == null ? OverflowPolicy.FAIL : policy;
		this.buffer = buffer;
		this.describe = describe;
	}

	@Override
	public void subscribe(Flow.Subscriber<? super T> subscriber) {
		subscribe(subscriber, () -> {
		});
	}

	/**
	 * @param stands run once the source has accepted the run this receiver
	 *               belongs to: from then on it misses nothing. At once
	 *               where the run is on already, never when the run ends
	 *               before
	 */
	public void subscribe(Flow.Subscriber<? super T> subscriber, Runnable stands) {
		Objects.requireNonNull(subscriber);
		Run run;
		boolean first;
		boolean on;
		BroadcastReceiver<T> receiver;
		synchronized (lock) {
			first = current == null;
			if (first) {
				current = new Run();
			}
			run = current;
			receiver = run.add(subscriber);
			on = run.upstream != null;
			if (!on) {
				run.expecting.add(stands);
			}
		}
		receiver.begin();
		if (on) {
			stands.run();
		}
		if (first) {
			Thread.ofVirtual().name("fennec-broadcast").start(run::start);
		}
	}

	/** One subscription to the source, and who receives it. */
	private final class Run implements Flow.Subscriber<T> {

		private final Set<BroadcastReceiver<T>> receivers = new HashSet<>();

		private final Set<Runnable> expecting = new HashSet<>();

		private Flow.Subscription upstream;

		/** The source said its last, or nobody is left. */
		private boolean over;

		/** {@code BLOCK}: the next value was not asked for, a receiver has no room. */
		private boolean held;

		BroadcastReceiver<T> add(Flow.Subscriber<? super T> subscriber) {
			@SuppressWarnings("unchecked")
			BroadcastReceiver<T>[] self = new BroadcastReceiver[1];
			self[0] = new BroadcastReceiver<>(subscriber, buffer, policy, describe, this::roomAgain,
					() -> left(self[0]));
			receivers.add(self[0]);
			return self[0];
		}

		void start() {
			synchronized (lock) {
				if (over) {
					return;
				}
			}
			try {
				Flow.Publisher<T> values = source.get();
				if (values == null) {
					throw new IllegalStateException(describe + " has no stream");
				}
				values.subscribe(this);
			} catch (Throwable failed) {
				LOG.log(Level.WARNING, "[DDSR] " + describe + " could not start", failed);
				over(failed);
			}
		}

		@Override
		public void onSubscribe(Flow.Subscription subscription) {
			List<Runnable> told;
			synchronized (lock) {
				if (over || upstream != null) {
					told = null;
				} else {
					upstream = subscription;
					told = List.copyOf(expecting);
					expecting.clear();
				}
			}
			if (told == null) {
				// Everybody left before the source answered, or it answers twice.
				subscription.cancel();
				return;
			}
			told.forEach(Runnable::run);
			subscription.request(1);
		}

		@Override
		public void onNext(T value) {
			List<BroadcastReceiver<T>> now;
			synchronized (lock) {
				if (over) {
					return;
				}
				now = List.copyOf(receivers);
			}
			for (BroadcastReceiver<T> receiver : now) {
				receiver.offer(value);
			}
			askForNext(false);
		}

		@Override
		public void onError(Throwable failure) {
			over(failure);
		}

		@Override
		public void onComplete() {
			over(null);
		}

		private void roomAgain() {
			if (policy == OverflowPolicy.BLOCK) {
				askForNext(true);
			}
		}

		/** @param again only if the source was held back before */
		private void askForNext(boolean again) {
			Flow.Subscription asked;
			synchronized (lock) {
				if (over || upstream == null || again && !held) {
					return;
				}
				held = policy == OverflowPolicy.BLOCK && receivers.stream().anyMatch(BroadcastReceiver::full);
				if (held) {
					return;
				}
				asked = upstream;
			}
			asked.request(1);
		}

		private void over(Throwable failure) {
			List<BroadcastReceiver<T>> last;
			synchronized (lock) {
				if (over) {
					return;
				}
				over = true;
				if (current == this) {
					current = null;
				}
				last = List.copyOf(receivers);
			}
			for (BroadcastReceiver<T> receiver : last) {
				receiver.end(failure);
			}
		}

		private void left(BroadcastReceiver<T> receiver) {
			Flow.Subscription abandoned = null;
			synchronized (lock) {
				receivers.remove(receiver);
				if (receivers.isEmpty() && !over) {
					over = true;
					if (current == this) {
						current = null;
					}
					abandoned = upstream;
				}
			}
			if (abandoned != null) {
				LOG.fine(() -> "[DDSR] " + describe + " has no receiver left, its stream is cancelled");
				abandoned.cancel();
			}
			roomAgain();
		}
	}
}
