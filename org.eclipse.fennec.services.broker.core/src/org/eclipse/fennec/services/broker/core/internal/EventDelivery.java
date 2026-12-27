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

package org.eclipse.fennec.services.broker.core.internal;

import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.broker.core.EventSink;

/**
 * The hand-off between the broker and whoever is listening (#124).
 *
 * <p>The broker used to call the sinks itself, while holding its write
 * lock, and the reason was ordering: per-service order had to match the
 * order the mutations were applied in. The price was that foreign code —
 * an SSE send into a stalled TCP connection, an MQTT publish waiting at
 * the in-flight limit — ran inside the lock that every publish, every
 * withdraw and every lookup needs. One slow subscriber was enough to
 * stop the registry.
 *
 * <p>A queue buys the same ordering for less. The position is decided by
 * {@link #submit}, which the broker calls while it still holds the write
 * lock and which never blocks; exactly one thread drains the queue, so
 * what was enqueued in mutation order is delivered in mutation order.
 * What the broker no longer does is wait.
 *
 * <p><b>The queue is bounded, and that is a decision, not an
 * oversight.</b> An unbounded queue in front of a subscriber that has
 * stopped reading does not remove the failure, it converts it into heap
 * exhaustion and takes the broker down later and less visibly. When the
 * queue is full the event is dropped and counted. A consumer that
 * missed an event is not lost: it re-reads on its next reconnect
 * (FR-Sync-Reconnect), which is the same recovery a dropped MQTT
 * publish needs, and the drop is logged at WARNING so the deployment
 * can see that it happened at all.
 *
 * <p>The bound is against a subscriber that stopped reading, not
 * against a fast producer. A caller that submits faster than the sink
 * consumes, for longer than {@link #CAPACITY} events, will lose some —
 * and in the broker that cannot be reached by submitting alone,
 * because every emit is separated by a mutation and a snapshot write,
 * which is orders of magnitude slower than taking an event off a
 * queue. Whatever happens, an event is either delivered or counted:
 * none goes missing quietly.
 */
final class EventDelivery implements AutoCloseable {

	private static final Logger LOG = Logger.getLogger(EventDelivery.class.getName());

	/**
	 * Room for a burst, not for an outage. A registry emits a handful of
	 * events per lifecycle change; a thousand covers a mass re-publish
	 * after a restart while still being small enough that a subscriber
	 * which stopped reading is noticed in seconds rather than in an
	 * out-of-memory hours later.
	 */
	static final int CAPACITY = 1000;

	/** How long a stop waits for what is still queued. */
	private static final Duration CLOSING = Duration.ofSeconds(5);

	/**
	 * An event, and whether one before it was lost. The sinks are told
	 * there and not earlier: a consumer that re-reads and then hears of
	 * something older than the loss would undo what it just learned.
	 */
	private record Queued(ServiceEvent event, boolean afterLoss) {
	}

	/** Ends the dispatcher without being delivered. */
	private static final Queued END = new Queued(null, false);

	private final EventSink sink;

	private final BlockingQueue<Queued> queue = new ArrayBlockingQueue<>(CAPACITY);

	private final AtomicLong submitted = new AtomicLong();

	/** How many events are done with; its monitor tells whoever waits for that. */
	private final Object progress = new Object();

	private long delivered;

	private final AtomicLong dropped = new AtomicLong();

	/** Set when something was lost; cleared by whoever sees to it that the sinks are told. */
	private final AtomicBoolean owesResync = new AtomicBoolean();

	private volatile Thread dispatcher;

	private volatile boolean closed;

	/** The stop has waited long enough: what is still queued is given up. */
	private volatile boolean abandoned;

	EventDelivery(EventSink sink) {
		this.sink = sink != null ? sink : EventSink.NOOP;
	}

	/**
	 * Takes an event for delivery and returns at once.
	 *
	 * <p>Called under the broker's write lock, which is what fixes the
	 * order, and which is also why it must not block or do I/O.
	 */
	void submit(ServiceEvent event) {
		if (event == null || closed) {
			return;
		}
		start();
		submitted.incrementAndGet();
		boolean afterLoss = owesResync.getAndSet(false);
		if (!queue.offer(new Queued(event, afterLoss))) {
			long total = dropped.incrementAndGet();
			// The subscribers cannot notice this by themselves, so the
			// broker owes them the one recovery there is: re-read.
			owesResync.set(true);
			LOG.warning("[DDSR] event queue full (" + CAPACITY + ") — dropped "
					+ event.getType().getLiteral() + ", " + total + " dropped so far."
					+ " A subscriber is not reading; they will be told to re-snapshot.");
		}
	}

	/**
	 * Blocks until everything submitted so far has been handed to the
	 * sink.
	 *
	 * <p>For tests, and for a clean shutdown. Deterministic on purpose:
	 * it counts rather than sleeps, because a barrier that waits "long
	 * enough" is the kind of test that passes for the wrong reason.
	 */
	void awaitIdle() {
		awaitIdle(Duration.ofMinutes(1));
	}

	/** @return whether it was, within this time */
	private boolean awaitIdle(Duration limit) {
		long target = submitted.get() - dropped.get();
		long end = System.nanoTime() + limit.toNanos();
		synchronized (progress) {
			while (delivered < target) {
				Thread current = dispatcher;
				long left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime());
				if (current == null || !current.isAlive() || left <= 0) {
					return false; // nothing is going to move it along any more
				}
				try {
					progress.wait(left);
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
					return false;
				}
			}
		}
		return true;
	}

	long droppedCount() {
		return dropped.get();
	}

	boolean owesResync() {
		return owesResync.get();
	}

	private synchronized void start() {
		if (dispatcher != null || closed) {
			return;
		}
		Thread thread = new Thread(this::run, "ddsr-event-delivery");
		// A daemon: the delivery of a lifecycle event must never be the
		// reason a JVM refuses to exit.
		thread.setDaemon(true);
		dispatcher = thread;
		thread.start();
	}

	private void run() {
		while (!abandoned) {
			Queued next;
			try {
				next = queue.take();
			} catch (InterruptedException interrupted) {
				return;
			}
			if (next == END) {
				return;
			}
			if (next.afterLoss()) {
				tell("being told to resync", sink::resyncRequired);
			}
			tell("receiving " + next.event().getType().getLiteral(), () -> sink.publish(next.event()));
			if (queue.isEmpty() && owesResync.getAndSet(false)) {
				// The loss was the last thing that happened so far.
				tell("being told to resync", sink::resyncRequired);
			}
			synchronized (progress) {
				delivered++;
				progress.notifyAll();
			}
		}
	}

	/**
	 * A sink must not throw, and we do not trust it to keep that promise:
	 * the change behind an event is committed and saved, and one bad
	 * subscriber may not stop the others from hearing about it. Errors
	 * count too, there is no second thread that would go on.
	 */
	private static void tell(String what, Runnable call) {
		try {
			call.run();
		} catch (Throwable sinkFailure) {
			LOG.log(Level.WARNING, "[DDSR] a sink threw while " + what, sinkFailure);
		}
	}

	/**
	 * Delivers what is still queued, then stops.
	 *
	 * <p>Draining rather than dropping: these events are about changes
	 * that are already saved, and a subscriber that is still connected
	 * during a shutdown has every right to hear about them. Only for a few
	 * seconds, though: a stop has to end.
	 */
	@Override
	public void close() {
		Thread current;
		synchronized (this) {
			if (closed) {
				return;
			}
			closed = true;
			current = dispatcher;
		}
		if (current == null) {
			return;
		}
		if (awaitIdle(CLOSING)) {
			queue.offer(END);
		} else {
			abandoned = true;
			current.interrupt();
			LOG.warning("[DDSR] stopped with " + queue.size() + " event(s) not delivered: a subscriber takes too long."
					+ " Consumers read again when they are connected again.");
		}
		try {
			current.join(TimeUnit.SECONDS.toMillis(1));
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
		dispatcher = null;
	}
}
