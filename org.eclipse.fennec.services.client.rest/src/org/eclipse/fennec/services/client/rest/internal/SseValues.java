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

package org.eclipse.fennec.services.client.rest.internal;

import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.flavor.rest.RestStreams;

/**
 * A stream answered over REST, read as it arrives (#252): the request is
 * sent when a subscriber is there, every {@code value} event becomes the
 * next value, {@code error} fails the stream with what its document says,
 * {@code end} completes it ({@link RestStreams}).
 *
 * <p>An event is read only when the subscriber has asked for one, so a
 * slow subscriber leaves the rest in the connection — TCP tells the
 * provider to wait. Cancelling closes the connection, which is how the
 * provider learns the caller wants no more.
 *
 * <p>One thread per subscription, reading; an HTTP response is read by
 * whoever holds it.
 */
final class SseValues implements Flow.Publisher<Object> {

	private static final Logger LOG = Logger.getLogger(SseValues.class.getName());

	/**
	 * The stream as it arrives: the body to read, and what closes the
	 * connection.
	 */
	record Opened(InputStream body, AutoCloseable connection) {
	}

	/** Sends the call; throws what the caller is to see when the answer is no stream. */
	interface Request {

		Opened open() throws Exception;
	}

	/** What the data of an event — a CloudEvents message ({@link RestStreams}) — is to the caller. */
	interface Decoder {

		Object value(String message) throws Exception;

		RuntimeException failure(String message) throws Exception;
	}

	/**
	 * The streams one invoker reads. It ends them when it goes: their
	 * subscribers would otherwise wait for values of a node that has none.
	 */
	static final class Streams {

		private final Set<Reader> reading = new HashSet<>();

		private boolean closed;

		private synchronized boolean add(Reader reader) {
			return !closed && reading.add(reader);
		}

		private synchronized void remove(Reader reader) {
			reading.remove(reader);
		}

		/** Every stream open now fails, and so does every one asked for later. */
		void close() {
			List<Reader> open;
			synchronized (this) {
				closed = true;
				open = List.copyOf(reading);
			}
			open.forEach(Reader::giveUp);
		}
	}

	private final String operationName;

	private final Streams streams;

	private final long maxBodyBytes;

	private final Request request;

	private final Decoder decoder;

	/**
	 * @param streams where a stream is known while it is read
	 * @param maxBodyBytes the largest document of one value, 0 for the default
	 * @param request sends the call; asked once per subscriber
	 */
	SseValues(String operationName, Streams streams, long maxBodyBytes, Request request, Decoder decoder) {
		this.streams = streams;
		this.maxBodyBytes = maxBodyBytes;
		this.operationName = operationName;
		this.request = request;
		this.decoder = decoder;
	}

	@Override
	public void subscribe(Flow.Subscriber<? super Object> subscriber) {
		Reader reader = new Reader(subscriber);
		subscriber.onSubscribe(reader);
		Thread thread = new Thread(reader, "ddsr-rest-stream-" + operationName);
		thread.setDaemon(true);
		thread.start();
	}

	private final class Reader implements Flow.Subscription, Runnable {

		private final Flow.Subscriber<? super Object> subscriber;

		private final AtomicBoolean running = new AtomicBoolean(true);

		private final AtomicBoolean ended = new AtomicBoolean();

		/** The provider said the stream is over; only the end of the body is still to come. */
		private boolean over;

		private final Object lock = new Object();

		private long demand;

		private volatile Opened opened;

		/** Why the stream ends although its subscriber wants more and the provider has more. */
		private volatile RuntimeException givenUp;

		Reader(Flow.Subscriber<? super Object> subscriber) {
			this.subscriber = subscriber;
		}

		@Override
		public void request(long n) {
			if (n <= 0) {
				// Told by the reading thread: a subscriber hears one call at a time.
				giveUp(new IllegalArgumentException("a subscriber asks for at least one value, not " + n));
				return;
			}
			synchronized (lock) {
				demand = demand + n < 0 ? Long.MAX_VALUE : demand + n;
				lock.notifyAll();
			}
		}

		@Override
		public void cancel() {
			if (running.compareAndSet(true, false)) {
				release();
			}
		}

		/** The node calls nothing any more. */
		void giveUp() {
			giveUp(DdsrException.unanswered("the stream of " + operationName + " ended: this node stopped reading it",
					null, false));
		}

		private void giveUp(RuntimeException why) {
			synchronized (lock) {
				if (givenUp == null) {
					givenUp = why;
				}
			}
			release();
		}

		/** Wakes the reading thread, wherever it waits; the caller waits for nothing. */
		private void release() {
			synchronized (lock) {
				lock.notifyAll();
			}
			Opened open = opened;
			if (open != null) {
				Connections.closeElsewhere(open.body(), open.connection());
			}
		}

		private boolean wanted() {
			return running.get() && !ended.get() && givenUp == null;
		}

		@Override
		public void run() {
			if (!streams.add(this)) {
				giveUp();
			}
			try {
				if (wanted()) {
					opened = request.open();
				}
				// Asked again: whoever cancelled meanwhile found nothing to close.
				if (wanted()) {
					SseFrames.pumpEvents(opened.body(), SseFrames.eventBytes(maxBodyBytes), this::wanted,
							this::onEvent);
				}
				if (givenUp != null) {
					fail(givenUp);
				} else if (over) {
					complete();
				} else if (running.get() && !ended.get()) {
					fail(new DdsrException("the stream of " + operationName + " broke off: the provider closed it"
							+ " without saying it was over"));
				}
			} catch (Exception broken) {
				if (givenUp != null) {
					fail(givenUp);
				} else if (over) {
					// Every value was there, and so was the word that it is
					// over: how the connection ends changes nothing.
					complete();
				} else if (running.get() && !ended.get()) {
					fail(broken instanceof DdsrException failure ? failure
							: DdsrException.transport("the stream of " + operationName + " broke off: "
									+ broken.getMessage(), broken));
				}
			} finally {
				streams.remove(this);
				close();
			}
		}

		private void onEvent(String event, String data) {
			if (over) {
				return;
			}
			try {
				switch (event) {
				case RestStreams.VALUE -> {
					if (awaitDemand()) {
						subscriber.onNext(decoder.value(data));
					}
				}
				case RestStreams.ERROR -> fail(decoder.failure(data));
				// Read on to the end of the body, which follows at once: a
				// client keeps a connection for its next call only when the
				// answer before was read completely.
				case RestStreams.END -> over = true;
				default -> LOG.fine(() -> "[DDSR-Client] the stream of " + operationName
						+ " carried an event '" + event + "' that means nothing here");
				}
			} catch (RuntimeException failure) {
				fail(failure);
			} catch (Exception unreadable) {
				fail(new DdsrException("a value of the stream of " + operationName + " could not be read: "
						+ unreadable.getMessage(), unreadable));
			}
		}

		/** Waits until a value is asked for; false when the subscriber wants none any more. */
		private boolean awaitDemand() {
			synchronized (lock) {
				while (demand == 0 && wanted()) {
					try {
						lock.wait();
					} catch (InterruptedException interrupted) {
						Thread.currentThread().interrupt();
						return false;
					}
				}
				if (!wanted()) {
					return false;
				}
				demand--;
				return true;
			}
		}

		private void complete() {
			if (ended.compareAndSet(false, true) && running.get()) {
				// The connection first: a subscriber told the stream is over
				// finds nothing of it still open.
				close();
				subscriber.onComplete();
			}
		}

		private void fail(Throwable failure) {
			if (ended.compareAndSet(false, true) && running.get()) {
				subscriber.onError(failure);
			}
		}

		private void close() {
			Opened open = opened;
			if (open != null) {
				Connections.closeQuietly(open.body(), open.connection());
			}
		}
	}
}
