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
 * ({@link RestStreams}): at most {@link #AHEAD} values are asked for ahead
 * of the one being written — the connection sets the pace, so a caller
 * that reads slowly slows the stream down instead of piling it up here.
 * Values that are there already go out together, and a value nothing
 * follows yet goes out at once. A caller that goes away shows as a failed
 * write, and the stream is cancelled, and with it the service's.
 *
 * <p>Blocks the thread that writes the answer for as long as the stream
 * lasts, which is what an HTTP answer is.
 */
final class SseStream implements StreamingOutput {

	private static final Logger LOG = Logger.getLogger(SseStream.class.getName());

	/** How a value or a failure becomes the data of one event: a CloudEvents message ({@link RestStreams}). */
	interface Encoder {

		String value(Object value) throws Exception;

		String failure(Throwable failure) throws Exception;
	}

	/**
	 * How many values may wait here to be written. Asked for one by one,
	 * every value costs a switch between the source's thread and this one
	 * and a packet of its own.
	 */
	static final int AHEAD = 16;

	private static final Object END = new Object();

	/** Ended from outside (#378). */
	private static final Object STOP = new Object();

	private final Flow.Publisher<Object> values;

	private final Encoder encoder;

	private final Runnable done;

	private final OpenStreams streams;

	/**
	 * @param done run once the stream is over, however it ended — the
	 *        service is held for the stream's lifetime and returned here
	 * @param streams the open streams of the contract this one belongs to
	 */
	SseStream(Flow.Publisher<Object> values, Encoder encoder, Runnable done, OpenStreams streams) {
		this.streams = streams;
		this.values = values;
		this.encoder = encoder;
		this.done = done;
	}

	@Override
	public void write(OutputStream out) throws IOException {
		LinkedBlockingQueue<Object> signals = new LinkedBlockingQueue<>();
		AtomicReference<Flow.Subscription> subscription = new AtomicReference<>();
		AtomicBoolean left = new AtomicBoolean();
		AutoCloseable open = streams.open(() -> signals.add(STOP));
		Flow.Subscriber<Object> subscriber = new Flow.Subscriber<>() {

			@Override
			public void onSubscribe(Flow.Subscription given) {
				subscription.set(given);
				// The writer may have gone before the subscription arrived
				// on its own thread: then this is the one place to stop it.
				if (left.get()) {
					given.cancel();
				} else {
					given.request(AHEAD);
				}
			}

			@Override
			public void onNext(Object value) {
				signals.add(new Value(value));
			}

			@Override
			public void onError(Throwable failure) {
				signals.add(new Failure(failure));
			}

			@Override
			public void onComplete() {
				signals.add(END);
			}
		};
		// Subscribed on a thread of its own, never on this one: a source
		// that pushes on the subscribing thread (a PushStream over a plain
		// Stream) hands over the first value and then waits there for the
		// next request - which only this thread, writing, would make. Done
		// here, it never returned, and not even the headers went out.
		Thread.ofVirtual().name("fennec-rest-stream").start(() -> {
			try {
				values.subscribe(subscriber);
			} catch (RuntimeException unsubscribable) {
				signals.add(new Failure(unsubscribable));
			}
		});
		try {
			// The headers at once, and a comment whenever the stream stays
			// quiet: a caller with a read timeout must not take a slow stream
			// for a dead one (RestBroadcast does the same).
			out.write(": connected\n\n".getBytes(UTF_8));
			out.flush();
			int written = 0;
			while (true) {
				Object signal = signals.poll(RestBroadcast.KEEPALIVE_MILLIS, TimeUnit.MILLISECONDS);
				if (signal == STOP) {
					// Ended from outside (#378): no last frame, the caller
					// takes the stream as aborted.
					return;
				}
				if (signal == null) {
					out.write(": keepalive\n\n".getBytes(UTF_8));
					out.flush();
					continue;
				}
				if (signal instanceof Value value) {
					write(out, RestStreams.VALUE, encoder.value(value.value()));
					// Asked for in halves: the source goes on while the
					// other half is written.
					if (++written == AHEAD / 2) {
						subscription.get().request(written);
						written = 0;
					}
					if (signals.isEmpty()) {
						out.flush();
					}
				} else if (signal instanceof Failure failure) {
					LOG.log(Level.FINE, "[DDSR-REST] a stream ended with a failure", failure.failure());
					send(out, RestStreams.ERROR, encoder.failure(failure.failure()));
					return;
				} else {
					send(out, RestStreams.END, null);
					return;
				}
			}
		} catch (IOException gone) {
			// The caller closed the connection: the one way it has to say
			// it wants no more.
			cancel(subscription);
			LOG.fine(() -> "[DDSR-REST] the caller of a stream went away: " + gone.getMessage());
		} catch (InterruptedException interrupted) {
			cancel(subscription);
			Thread.currentThread().interrupt();
		} catch (Exception unwritable) {
			cancel(subscription);
			LOG.log(Level.WARNING, "[DDSR-REST] a value of a stream could not be written", unwritable);
			try {
				send(out, RestStreams.ERROR, encoder.failure(unwritable));
			} catch (Exception unsayable) {
				// the connection is the only one there is to tell
			}
		} finally {
			// Set before cancelling, so that a subscription arriving now is
			// cancelled by onSubscribe; cancelling one that ended is a no-op.
			left.set(true);
			cancel(subscription);
			forget(open);
			done.run();
		}
	}

	private static void forget(AutoCloseable open) {
		try {
			open.close();
		} catch (Exception unclosable) {
			// closing the handle only forgets the stream
		}
	}

	private static void send(OutputStream out, String event, String data) throws IOException {
		write(out, event, data);
		out.flush();
	}

	private static void write(OutputStream out, String event, String data) throws IOException {
		out.write(RestStreams.frame(event, data).getBytes(UTF_8));
	}

	private static void cancel(AtomicReference<Flow.Subscription> subscription) {
		Flow.Subscription given = subscription.get();
		if (given != null) {
			given.cancel();
		}
	}

	private record Value(Object value) {
	}

	private record Failure(Throwable failure) {
	}
}
