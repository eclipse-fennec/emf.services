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
import java.util.concurrent.Flow;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.OverflowPolicy;
import org.eclipse.fennec.services.common.UndeclaredFailures;

/**
 * One receiver of a broadcast: what was sent and not taken yet, and who
 * hands it over.
 *
 * <p>Any thread may send, ask for more, or end it. Whatever is handed to
 * the subscriber is handed over by one thread at a time and outside every
 * lock: whoever finds something to do while another thread is at it leaves
 * it to that one. That is what keeps the values in order and the end
 * behind the last of them.
 *
 * @param <T> what is sent
 */
final class BroadcastReceiver<T> implements Flow.Subscription {

	private static final Logger LOG = Logger.getLogger(BroadcastReceiver.class.getName());

	private final Flow.Subscriber<? super T> subscriber;

	private final int limit;

	private final OverflowPolicy policy;

	private final String describe;

	private final Runnable tookOne;

	private final Runnable gone;

	private final ArrayDeque<T> waiting = new ArrayDeque<>();

	private long demand;

	/** Somebody is handing over. True from the start: nothing goes out before {@code onSubscribe} returned. */
	private boolean draining = true;

	/** No value is taken any more; the end goes out behind the last one waiting. */
	private boolean ended;

	private Throwable failure;

	/** Told the end, or cancelled: nothing goes out any more. */
	private boolean over;

	/**
	 * @param limit   how many values may wait
	 * @param policy  what happens to one more: {@code DISCARD_OLDEST} drops
	 *                the oldest, anything else ends this receiver with a
	 *                failure. Holding the source back ({@code BLOCK}) is up
	 *                to whoever sends, who asks {@link #full()} first
	 * @param tookOne told after a value left the queue
	 * @param gone    told once, when nothing goes out any more
	 */
	BroadcastReceiver(Flow.Subscriber<? super T> subscriber, int limit, OverflowPolicy policy, String describe,
			Runnable tookOne, Runnable gone) {
		this.subscriber = subscriber;
		this.limit = limit;
		this.policy = policy;
		this.describe = describe;
		this.tookOne = tookOne;
		this.gone = gone;
	}

	/** Introduces itself to the subscriber, then hands over what came in the meantime. */
	void begin() {
		try {
			subscriber.onSubscribe(this);
		} catch (RuntimeException refused) {
			abandoned(refused);
		}
		drain(true);
	}

	void offer(T value) {
		synchronized (this) {
			if (over || ended) {
				return;
			}
			if (waiting.size() >= limit) {
				if (policy == OverflowPolicy.DISCARD_OLDEST) {
					waiting.poll();
					waiting.add(value);
				} else {
					ended = true;
					failure = new UndeclaredFailures.ForTheCaller(describe + " fell behind: its buffer of " + limit
							+ " values was full and the contract says a receiver that falls behind fails");
				}
			} else {
				waiting.add(value);
			}
		}
		drain(false);
	}

	/** The stream is over once what waits is taken; {@code null} for one that ended well. */
	void end(Throwable reason) {
		synchronized (this) {
			if (over || ended) {
				return;
			}
			ended = true;
			failure = reason;
		}
		drain(false);
	}

	/** Whether another value would find no room. */
	synchronized boolean full() {
		return !over && !ended && waiting.size() >= limit;
	}

	@Override
	public void request(long n) {
		synchronized (this) {
			if (over) {
				return;
			}
			if (n <= 0) {
				waiting.clear();
				ended = true;
				failure = new IllegalArgumentException("a subscriber asked for " + n + " values");
			} else {
				demand = demand + n < 0 ? Long.MAX_VALUE : demand + n;
			}
		}
		drain(false);
	}

	@Override
	public void cancel() {
		synchronized (this) {
			if (over) {
				return;
			}
			over = true;
			waiting.clear();
		}
		gone.run();
	}

	private void abandoned(Throwable failed) {
		LOG.log(Level.WARNING, "[DDSR] a receiver of " + describe + " failed and hears no more", failed);
		cancel();
	}

	private void drain(boolean mine) {
		synchronized (this) {
			if (draining && !mine) {
				return;
			}
			draining = true;
		}
		while (true) {
			T next = null;
			synchronized (this) {
				if (over) {
					draining = false;
					return;
				}
				if (waiting.isEmpty()) {
					if (!ended) {
						draining = false;
						return;
					}
					over = true;
				} else if (demand == 0) {
					draining = false;
					return;
				} else {
					demand--;
					next = waiting.poll();
				}
			}
			if (next == null) {
				finish();
				return;
			}
			tookOne.run();
			try {
				subscriber.onNext(next);
			} catch (RuntimeException failed) {
				abandoned(failed);
			}
		}
	}

	private void finish() {
		gone.run();
		if (failure == null) {
			subscriber.onComplete();
		} else {
			subscriber.onError(failure);
		}
	}
}
