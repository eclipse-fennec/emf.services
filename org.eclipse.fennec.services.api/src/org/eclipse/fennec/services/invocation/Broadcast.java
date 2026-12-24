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

import java.util.ArrayDeque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Flow;
import java.util.function.Consumer;

/**
 * Values as a stream every receiver shares — the source behind a
 * {@code BROADCAST} operation, for a service that has something to tell
 * now and then: {@code Tags.changes()} (#278), {@code Conditions.changes()}
 * (#388).
 *
 * <p>One run per subscriber the distribution makes: a value goes out as
 * soon as it is asked for, the others wait; the distribution asks for the
 * next as soon as it has handed one on, so the queue stays short. Whoever
 * falls behind is the distribution's to handle, by the overflow policy
 * the contract states.
 *
 * @param <T> what is told
 */
public final class Broadcast<T> implements Consumer<T> {

	private final Set<Run> runs = ConcurrentHashMap.newKeySet();

	/** What a {@code BROADCAST} operation returns: every subscriber hears what is accepted from then on. */
	public Flow.Publisher<T> publisher() {
		return subscriber -> {
			Run run = new Run(subscriber);
			runs.add(run);
			subscriber.onSubscribe(run);
		};
	}

	@Override
	public void accept(T value) {
		for (Run run : runs) {
			run.offer(value);
		}
	}

	/** Every receiver is told the stream is over. */
	public void close() {
		for (Run run : List.copyOf(runs)) {
			run.complete();
		}
	}

	private final class Run implements Flow.Subscription {

		private final Flow.Subscriber<? super T> subscriber;

		private final ArrayDeque<T> waiting = new ArrayDeque<>();

		private long demand;

		private boolean over;

		Run(Flow.Subscriber<? super T> subscriber) {
			this.subscriber = subscriber;
		}

		void offer(T value) {
			synchronized (this) {
				if (over) {
					return;
				}
				waiting.add(value);
			}
			drain();
		}

		void complete() {
			synchronized (this) {
				if (over) {
					return;
				}
				over = true;
			}
			runs.remove(this);
			subscriber.onComplete();
		}

		@Override
		public void request(long n) {
			synchronized (this) {
				demand = demand + n < 0 ? Long.MAX_VALUE : demand + n;
			}
			drain();
		}

		@Override
		public void cancel() {
			synchronized (this) {
				over = true;
				waiting.clear();
			}
			runs.remove(this);
		}

		private void drain() {
			while (true) {
				T next;
				synchronized (this) {
					if (over || demand == 0 || waiting.isEmpty()) {
						return;
					}
					demand--;
					next = waiting.poll();
				}
				subscriber.onNext(next);
			}
		}
	}
}
