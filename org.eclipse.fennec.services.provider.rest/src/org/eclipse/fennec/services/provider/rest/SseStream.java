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

package org.eclipse.fennec.services.provider.rest;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.Flow;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.flavor.rest.RestStreams;

import jakarta.ws.rs.core.StreamingOutput;

/**
 * A stream written as the body of one answer, in Server-Sent Events
 * ({@link RestStreams}): only so many values are asked for ahead of the
 * one being written — the connection sets the pace, so a caller that reads
 * slowly slows the stream down instead of piling it up here. Values that
 * are there already go out together, and a value nothing follows yet goes
 * out at once. A caller that goes away shows as a failed write, and the
 * stream is cancelled, and with it the service's.
 *
 * <p>Blocks the thread that writes the answer for as long as the stream
 * lasts, which is what an HTTP answer is. It waits on a queue, never on a
 * monitor: on Java 21 a virtual thread waiting inside {@code synchronized}
 * holds its carrier, and a dozen quiet streams would take every one (found
 * by the harness).
 */
final class SseStream implements StreamingOutput {

	private static final Logger LOG = Logger.getLogger(SseStream.class.getName());

	/** How a value or a failure becomes the data of one event: a CloudEvents message ({@link RestStreams}). */
	interface Encoder {

		String value(Object value) throws Exception;

		String failure(Throwable failure) throws Exception;

		/** The whole event of a value, ready to be written. */
		default byte[] frame(Object value) throws Exception {
			return RestStreams.frame(RestStreams.VALUE, value(value)).getBytes(UTF_8);
		}
	}

	/** Where the values come from. */
	interface Source {

		/**
		 * @param stands run once nothing is missed any more: only then the
		 *               caller hears that its stream is there
		 */
		void subscribe(Flow.Subscriber<Object> subscriber, Runnable stands);
	}

	/**
	 * How many values may wait here to be written. Asked for one by one,
	 * every value costs a switch between the source's thread and this one
	 * and a packet of its own.
	 */
	static final int AHEAD = 16;

	/**
	 * How long a connection may stay silent before it gets an SSE comment:
	 * a proxy keeps it open, a caller that went away without a word is
	 * noticed by the failed write instead of at the next value, and a
	 * reader with a read timeout — the Java client's is 10 s — never waits
	 * that long for a byte.
	 */
	static final long KEEPALIVE_MILLIS = 5_000;

	private static final byte[] CONNECTED = ": connected\n\n".getBytes(UTF_8);

	private static final byte[] KEEPALIVE = ": keepalive\n\n".getBytes(UTF_8);

	private static final Object STANDS = new Object();

	private static final Object END = new Object();

	/** Ended from outside (#378). */
	private static final Object STOP = new Object();

	private final Source values;

	private final Encoder encoder;

	private final Runnable done;

	private final OpenStreams streams;

	private final int ahead;

	private final AtomicBoolean taken = new AtomicBoolean();

	/**
	 * A stream of this caller's own.
	 *
	 * @param done run once the stream is over, however it ended — the
	 *        service is held for the stream's lifetime and returned here
	 * @param streams the open streams of the contract this one belongs to
	 */
	SseStream(Flow.Publisher<Object> values, Encoder encoder, Runnable done, OpenStreams streams) {
		this((subscriber, stands) -> {
			// The headers at once: a caller with a read timeout must not take
			// a stream whose first value is late for a dead one.
			stands.run();
			// Subscribed on a thread of its own, never on this one: a source
			// that pushes on the subscribing thread (a PushStream over a plain
			// Stream) hands over the first value and then waits there for the
			// next request - which only this thread, writing, would make. Done
			// here, it never returned, and not even the headers went out.
			Thread.ofVirtual().name("fennec-rest-stream").start(() -> {
				try {
					values.subscribe(subscriber);
				} catch (Throwable unsubscribable) {
					subscriber.onError(unsubscribable);
				}
			});
		}, encoder, done, streams, AHEAD);
	}

	/** @param ahead how many values may wait here to be written */
	SseStream(Source values, Encoder encoder, Runnable done, OpenStreams streams, int ahead) {
		this.values = values;
		this.encoder = encoder;
		this.done = done;
		this.streams = streams;
		this.ahead = ahead;
	}

	/**
	 * The answer never got as far as its body: whatever the stream reads
	 * from is given back. Does nothing for one that is or was written.
	 */
	void abandon() {
		if (!taken.compareAndSet(false, true)) {
			return;
		}
		Signals signals = new Signals();
		signals.left.set(true);
		try {
			values.subscribe(signals, () -> {
			});
		} finally {
			done.run();
		}
	}

	@Override
	public void write(OutputStream out) throws IOException {
		if (!taken.compareAndSet(false, true)) {
			throw new IOException("this stream was written or given up before");
		}
		Signals signals = new Signals();
		AutoCloseable open = null;
		try {
			open = streams.open(() -> signals.queue.add(STOP));
			values.subscribe(signals, () -> signals.queue.add(STANDS));
			write(out, signals);
		} catch (IOException gone) {
			// The caller closed the connection: the one way it has to say
			// it wants no more.
			LOG.fine(() -> "[DDSR-REST] the caller of a stream went away: " + gone.getMessage());
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		} catch (Exception unwritable) {
			signals.cancel();
			LOG.log(Level.WARNING, "[DDSR-REST] a value of a stream could not be written", unwritable);
			failed(out, unwritable);
		} finally {
			signals.cancel();
			forget(open);
			done.run();
		}
	}

	private void write(OutputStream out, Signals signals) throws Exception {
		boolean connected = false;
		int written = 0;
		while (true) {
			Object signal = signals.queue.poll(KEEPALIVE_MILLIS, TimeUnit.MILLISECONDS);
			if (signal == STOP) {
				// Ended from outside (#378): no last frame, the caller
				// takes the stream as aborted.
				return;
			}
			if (!connected) {
				// Not before the stream stands: the caller takes it as the
				// moment from which on it misses nothing. A source that takes
				// its time must not keep the headers for ever, though.
				if (signal == null) {
					LOG.warning("[DDSR-REST] a stream is answered before its source has accepted it");
				}
				out.write(CONNECTED);
				out.flush();
				connected = true;
			} else if (signal == null) {
				out.write(KEEPALIVE);
				out.flush();
			}
			if (signal instanceof Value value) {
				out.write(frame(value.value()));
				// Asked for in halves: the source goes on while the other
				// half is written.
				if (++written >= Math.max(1, ahead / 2)) {
					signals.request(written);
					written = 0;
				}
				if (signals.queue.isEmpty()) {
					out.flush();
				}
			} else if (signal instanceof Failure failure) {
				LOG.log(Level.FINE, "[DDSR-REST] a stream ended with a failure", failure.failure());
				failed(out, failure.failure());
				return;
			} else if (signal == END) {
				last(out, RestStreams.END, null);
				return;
			}
		}
	}

	/** The event of a value; one that cannot be written is no lost connection. */
	private byte[] frame(Object value) {
		try {
			return encoder.frame(value);
		} catch (Exception unwritable) {
			throw new IllegalStateException("a value could not be written: " + unwritable.getMessage(), unwritable);
		}
	}

	/** The last event of a stream that failed, if the caller is still there to read it. */
	private void failed(OutputStream out, Throwable failure) {
		String told = null;
		try {
			told = encoder.failure(failure);
		} catch (Exception unsayable) {
			LOG.log(Level.FINE, "[DDSR-REST] the failure of a stream could not be written", unsayable);
		}
		try {
			last(out, RestStreams.ERROR, told);
		} catch (IOException gone) {
			LOG.fine(() -> "[DDSR-REST] the caller of a failed stream went away: " + gone.getMessage());
		}
	}

	private static void forget(AutoCloseable open) {
		if (open == null) {
			return;
		}
		try {
			open.close();
		} catch (Exception unclosable) {
			// closing the handle only forgets the stream
		}
	}

	private static void last(OutputStream out, String event, String data) throws IOException {
		out.write(RestStreams.frame(event, data).getBytes(UTF_8));
		out.flush();
	}

	/** What the source says, for the writing thread to read. Takes its signals from any thread. */
	private final class Signals implements Flow.Subscriber<Object> {

		final LinkedBlockingQueue<Object> queue = new LinkedBlockingQueue<>();

		final AtomicBoolean left = new AtomicBoolean();

		private final AtomicReference<Flow.Subscription> subscription = new AtomicReference<>();

		@Override
		public void onSubscribe(Flow.Subscription given) {
			subscription.set(given);
			// The writer may have gone before the subscription arrived on
			// its own thread: then this is the one place to stop it.
			if (left.get()) {
				given.cancel();
			} else {
				given.request(ahead);
			}
		}

		@Override
		public void onNext(Object value) {
			queue.add(new Value(value));
		}

		@Override
		public void onError(Throwable failure) {
			queue.add(new Failure(failure));
		}

		@Override
		public void onComplete() {
			queue.add(END);
		}

		void request(long n) {
			subscription.get().request(n);
		}

		/** Cancelling a stream that ended is a no-op. */
		void cancel() {
			// Set first, so that a subscription arriving now is cancelled
			// by onSubscribe.
			left.set(true);
			Flow.Subscription given = subscription.get();
			if (given != null) {
				given.cancel();
			}
		}
	}

	private record Value(Object value) {
	}

	private record Failure(Throwable failure) {
	}
}
