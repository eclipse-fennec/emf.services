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
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Flow;
import java.util.concurrent.Future;
import java.util.concurrent.SubmissionPublisher;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.fennec.services.OverflowPolicy;
import org.eclipse.fennec.services.flavor.rest.RestStreams;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import jakarta.ws.rs.core.StreamingOutput;

/** One source, many receivers over REST, each protected by its own buffer (#252). */
class RestBroadcastTest {

	private static final SseStream.Encoder TEXT = new SseStream.Encoder() {

		@Override
		public String value(Object value) {
			return String.valueOf(value);
		}

		@Override
		public String failure(Throwable failure) {
			return String.valueOf(failure.getMessage());
		}
	};

	private final ExecutorService threads = Executors.newCachedThreadPool();

	@AfterEach
	void stop() {
		threads.shutdownNow();
	}

	/** A source that sends 0..count-1 once both receivers are there, then ends; counts its runs. */
	private static final class Source {

		final AtomicInteger runs = new AtomicInteger();

		final CountDownLatch bothThere = new CountDownLatch(1);

		final int count;

		Source(int count) {
			this.count = count;
		}

		Flow.Publisher<Object> run() {
			runs.incrementAndGet();
			SubmissionPublisher<Object> values = new SubmissionPublisher<>(Runnable::run, 1);
			new Thread(() -> {
				try {
					bothThere.await(5, TimeUnit.SECONDS);
					// What is sent before anybody subscribed is heard by nobody.
					while (!values.hasSubscribers()) {
						Thread.sleep(1);
					}
				} catch (InterruptedException interrupted) {
					return;
				}
				for (int i = 0; i < count; i++) {
					values.submit(i);
					try {
						// A source with a pace of its own, which a receiver
						// that writes at once keeps up with.
						Thread.sleep(2);
					} catch (InterruptedException interrupted) {
						return;
					}
				}
				values.close();
			}).start();
			return values;
		}
	}

	/** An output that takes nothing until it is let go, then everything. */
	private static final class Stuck extends OutputStream {

		final CountDownLatch letGo = new CountDownLatch(1);

		final ByteArrayOutputStream taken = new ByteArrayOutputStream();

		@Override
		public void write(int b) throws IOException {
			await();
			taken.write(b);
		}

		@Override
		public void write(byte[] b, int off, int len) throws IOException {
			await();
			taken.write(b, off, len);
		}

		private void await() throws IOException {
			try {
				letGo.await();
			} catch (InterruptedException interrupted) {
				throw new IOException(interrupted);
			}
		}
	}

	private Future<?> receive(StreamingOutput receiver, OutputStream out) {
		return threads.submit(() -> {
			receiver.write(out);
			return null;
		});
	}

	private static int values(String events) {
		return events.split("event: " + RestStreams.VALUE, -1).length - 1;
	}

	@Test
	void latestWinsTheFastReceiverGetsEverythingTheSlowOneWhatItsBufferHeld() throws Exception {
		Source source = new Source(50);
		RestBroadcast broadcast = new RestBroadcast(source::run, TEXT, OverflowPolicy.DISCARD_OLDEST, 4, "readings", new OpenStreams());
		ByteArrayOutputStream fast = new ByteArrayOutputStream();
		Stuck slow = new Stuck();
		Future<?> fastDone = receive(broadcast.receiver(), fast);
		Future<?> slowDone = receive(broadcast.receiver(), slow);
		Thread.sleep(200);
		source.bothThere.countDown();

		fastDone.get(5, TimeUnit.SECONDS);
		slow.letGo.countDown();
		slowDone.get(5, TimeUnit.SECONDS);

		String fastEvents = fast.toString(UTF_8);
		String slowEvents = slow.taken.toString(UTF_8);
		assertThat(values(fastEvents)).isEqualTo(50);
		assertThat(fastEvents).endsWith("event: end\ndata:\n\n");
		assertThat(values(slowEvents)).as("what it held, at most one in writing beside the buffer").isLessThanOrEqualTo(5);
		assertThat(slowEvents).contains("data: 49").endsWith("event: end\ndata:\n\n");
		assertThat(source.runs).as("one source, however many receive it").hasValue(1);
	}

	@Test
	void mustNotLoseTheSlowReceiverFailsAndTheFastOneGoesOn() throws Exception {
		Source source = new Source(50);
		RestBroadcast broadcast = new RestBroadcast(source::run, TEXT, OverflowPolicy.FAIL, 4, "readings", new OpenStreams());
		ByteArrayOutputStream fast = new ByteArrayOutputStream();
		Stuck slow = new Stuck();
		Future<?> fastDone = receive(broadcast.receiver(), fast);
		Future<?> slowDone = receive(broadcast.receiver(), slow);
		Thread.sleep(200);
		source.bothThere.countDown();

		fastDone.get(5, TimeUnit.SECONDS);
		slow.letGo.countDown();
		slowDone.get(5, TimeUnit.SECONDS);

		assertThat(values(fast.toString(UTF_8))).isEqualTo(50);
		String slowEvents = slow.taken.toString(UTF_8);
		assertThat(slowEvents).contains("event: error").contains("fell behind").doesNotContain("event: end");
		assertThat(slowEvents).as("nothing it was given is lost: 0 to what its buffer held, in order")
				.contains("data: 0\n");
	}

	/**
	 * #378: a quiet stream ends when the framework stops, without a last
	 * frame - the HTTP whiteboard waits for it before it tears down.
	 */
	@Test
	void aQuietStreamEndsWhenTheOpenStreamsAreEnded() throws Exception {
		Source quiet = new Source(1);
		RestBroadcast broadcast = new RestBroadcast(quiet::run, TEXT, OverflowPolicy.FAIL, 4, "readings", new OpenStreams());
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		Future<?> done = receive(broadcast.receiver(), out);
		Thread.sleep(200);

		OpenStreams.endAll();

		done.get(2, TimeUnit.SECONDS);
		assertThat(out.toString(StandardCharsets.UTF_8)).startsWith(": connected").doesNotContain("event: end");
		quiet.bothThere.countDown();
	}

	@Test
	void aValueThatCannotBeWrittenEndsTheBroadcastWithAnError() throws Exception {
		SseStream.Encoder picky = new SseStream.Encoder() {

			@Override
			public String value(Object value) throws IOException {
				if (value.equals(2)) {
					throw new IOException("no document for 2");
				}
				return String.valueOf(value);
			}

			@Override
			public String failure(Throwable failure) {
				return String.valueOf(failure.getMessage());
			}
		};
		Source source = new Source(5);
		source.bothThere.countDown();
		ByteArrayOutputStream out = new ByteArrayOutputStream();

		receive(new RestBroadcast(source::run, picky, OverflowPolicy.FAIL, 4, "readings", new OpenStreams()).receiver(),
				out).get(5, TimeUnit.SECONDS);

		assertThat(out.toString(UTF_8)).contains("data: 0\n", "data: 1\n", "event: error", "no document for 2")
				.doesNotContain("data: 3");
	}

	/** Two of these used to share one lock with the source's thread. */
	@Test
	void blockLosesNothingAndHoldsUpNobodyWhoComesLater() throws Exception {
		Source source = new Source(300);
		RestBroadcast broadcast = new RestBroadcast(source::run, TEXT, OverflowPolicy.BLOCK, 4, "readings",
				new OpenStreams());
		Stuck slow = new Stuck();
		Future<?> slowDone = receive(broadcast.receiver(), slow);
		// It is the first one: the second begins no run it would join late.
		while (source.runs.get() == 0) {
			Thread.sleep(1);
		}
		source.bothThere.countDown();
		CountDownLatch connected = new CountDownLatch(1);
		Future<?> second = receive(broadcast.receiver(), new ByteArrayOutputStream() {

			@Override
			public void flush() {
				connected.countDown();
			}
		});
		assertThat(connected.await(5, TimeUnit.SECONDS)).isTrue();

		slow.letGo.countDown();
		slowDone.get(10, TimeUnit.SECONDS);
		second.get(10, TimeUnit.SECONDS);

		assertThat(values(slow.taken.toString(UTF_8))).isEqualTo(300);
	}

	@Test
	void aReceiverIsConnectedOnlyOnceTheSourceHasAcceptedIt() throws Exception {
		CountDownLatch accept = new CountDownLatch(1);
		SubmissionPublisher<Object> values = new SubmissionPublisher<>(Runnable::run, 4);
		RestBroadcast broadcast = new RestBroadcast(() -> {
			try {
				accept.await(5, TimeUnit.SECONDS);
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			}
			return values;
		}, TEXT, OverflowPolicy.FAIL, 4, "readings", new OpenStreams());
		CountDownLatch connected = new CountDownLatch(1);
		ByteArrayOutputStream out = new ByteArrayOutputStream() {

			@Override
			public void flush() {
				connected.countDown();
			}
		};
		Future<?> done = receive(broadcast.receiver(), out);
		assertThat(connected.await(300, TimeUnit.MILLISECONDS)).as("what came now would be missed").isFalse();

		accept.countDown();
		assertThat(connected.await(5, TimeUnit.SECONDS)).isTrue();
		values.submit("first");
		values.close();
		done.get(5, TimeUnit.SECONDS);

		assertThat(out.toString(UTF_8)).contains("data: first");
	}
}
