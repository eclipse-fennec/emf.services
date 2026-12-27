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

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Flow;
import java.util.function.Consumer;

import org.eclipse.fennec.services.OverflowPolicy;

/**
 * Values as a stream every receiver shares — the source behind a
 * {@code BROADCAST} operation, for a service that has something to tell
 * now and then: the broker's events, {@code Tags.changes()} (#278),
 * {@code Conditions.changes()} (#388).
 *
 * <p>Every subscriber gets what is accepted from then on, each at the pace
 * it asks at: one value at a time, in the order they were accepted, and
 * the end behind the last of them. {@link #accept} never waits. The
 * distribution asks for the next value as soon as it has handed one on, so
 * the queue stays short; a subscriber that lets {@value #LIMIT} values wait
 * is ended with a failure instead of holding them for ever.
 *
 * <p>For the other end, a stream somebody else makes and several share,
 * see {@link SharedStream}.
 *
 * @param <T> what is told
 */
public final class Broadcast<T> implements Consumer<T> {

	/** How many values may wait for one subscriber. */
	static final int LIMIT = 10_000;

	private final Set<BroadcastReceiver<T>> receivers = ConcurrentHashMap.newKeySet();

	private final int limit;

	public Broadcast() {
		this(LIMIT);
	}

	Broadcast(int limit) {
		this.limit = limit;
	}

	/** What a {@code BROADCAST} operation returns: every subscriber hears what is accepted from then on. */
	public Flow.Publisher<T> publisher() {
		return subscriber -> {
			Objects.requireNonNull(subscriber);
			@SuppressWarnings("unchecked")
			BroadcastReceiver<T>[] self = new BroadcastReceiver[1];
			self[0] = new BroadcastReceiver<>(subscriber, limit, OverflowPolicy.FAIL, "a broadcast", () -> {
			}, () -> receivers.remove(self[0]));
			receivers.add(self[0]);
			self[0].begin();
		};
	}

	/** Whether anybody listens: what nobody hears need not be made. */
	public boolean hasReceivers() {
		return !receivers.isEmpty();
	}

	@Override
	public void accept(T value) {
		Objects.requireNonNull(value);
		for (BroadcastReceiver<T> receiver : receivers) {
			receiver.offer(value);
		}
	}

	/**
	 * Every receiver of now is told that the stream is over, behind what it
	 * was sent and has not taken yet. Who subscribes afterwards begins a
	 * new one.
	 */
	public void close() {
		for (BroadcastReceiver<T> receiver : Set.copyOf(receivers)) {
			receiver.end(null);
		}
	}
}
