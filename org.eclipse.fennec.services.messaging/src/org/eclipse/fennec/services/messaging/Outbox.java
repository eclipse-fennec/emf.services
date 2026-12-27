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
package org.eclipse.fennec.services.messaging;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.eclipse.fennec.services.messaging.MessagingLink.NotSentException;

/**
 * What a link still has to hand to its broker, so that nobody waits for it.
 *
 * <p>A message is settled when the broker confirmed it, and a client library
 * refuses a message when too many are unconfirmed. So a limited number is on
 * its way at a time, and the rest waits here, up to a number and a size. What
 * does not fit fails at once, and so does what waited too long: neither was
 * sent, and the failure says so ({@link NotSentException}).
 */
final class Outbox {

	/** Messages without a confirmation yet; the client library refuses more than 100. */
	static final int IN_FLIGHT = 64;

	/** Messages that wait for one of those to be confirmed. */
	static final int WAITING = 1024;

	/** What the waiting messages may weigh together. */
	static final long WAITING_BYTES = 16L * 1024 * 1024;

	private record Entry(long bytes, long since, Supplier<CompletableFuture<Void>> publish,
			CompletableFuture<Void> done) {
	}

	private final Deque<Entry> waiting = new ArrayDeque<>();

	private final Executor aside;

	private final long limitMillis;

	private long waitingBytes;

	private int inFlight;

	private boolean closed;

	/**
	 * @param aside       runs what follows a confirmation; never the thread that
	 *                    brought it
	 * @param limitMillis how long a message may wait, and then how long its
	 *                    confirmation may take
	 */
	Outbox(Executor aside, long limitMillis) {
		this.aside = aside;
		this.limitMillis = limitMillis;
	}

	/** Hands a message over as soon as there is room; never waits. */
	CompletionStage<Void> send(long bytes, Supplier<CompletableFuture<Void>> publish) {
		Entry entry = new Entry(bytes, System.nanoTime(), publish, new CompletableFuture<>());
		synchronized (this) {
			if (closed) {
				return CompletableFuture.failedFuture(new NotSentException("the connection is closed"));
			}
			// A message larger than the limit still goes, alone.
			if (waiting.size() >= WAITING || !waiting.isEmpty() && waitingBytes + bytes > WAITING_BYTES) {
				return CompletableFuture.failedFuture(new NotSentException("the broker does not keep up: "
						+ waiting.size() + " messages wait for it already (" + waitingBytes + " bytes)"));
			}
			waiting.add(entry);
			waitingBytes += bytes;
		}
		drain();
		return entry.done();
	}

	private void drain() {
		while (true) {
			Entry entry;
			synchronized (this) {
				if (inFlight >= IN_FLIGHT || waiting.isEmpty()) {
					return;
				}
				entry = waiting.poll();
				waitingBytes -= entry.bytes();
				inFlight++;
			}
			CompletableFuture<Void> handing;
			if (System.nanoTime() - entry.since() > TimeUnit.MILLISECONDS.toNanos(limitMillis)) {
				handing = CompletableFuture.failedFuture(
						new NotSentException("the message waited longer than " + limitMillis + " ms for the broker"));
			} else {
				try {
					handing = entry.publish().get();
				} catch (RuntimeException unsendable) {
					handing = CompletableFuture.failedFuture(unsendable);
				}
			}
			if (handing.isDone()) {
				synchronized (this) {
					inFlight--;
				}
				settle(entry, handing);
				continue;
			}
			CompletableFuture<Void> confirmed = handing.orTimeout(limitMillis, TimeUnit.MILLISECONDS);
			confirmed.whenCompleteAsync((sent, failure) -> {
				synchronized (this) {
					inFlight--;
				}
				settle(entry, confirmed);
				drain();
			}, aside);
		}
	}

	private static void settle(Entry entry, CompletableFuture<Void> handed) {
		handed.whenComplete((sent, failure) -> {
			if (failure == null) {
				entry.done().complete(null);
			} else {
				entry.done().completeExceptionally(failure);
			}
		});
	}

	/** Fails whatever still waits. */
	void close() {
		List<Entry> left;
		synchronized (this) {
			closed = true;
			left = new ArrayList<>(waiting);
			waiting.clear();
			waitingBytes = 0;
		}
		left.forEach(entry -> aside.execute(() -> entry.done()
				.completeExceptionally(new NotSentException("the connection was closed before the message was sent"))));
	}
}
