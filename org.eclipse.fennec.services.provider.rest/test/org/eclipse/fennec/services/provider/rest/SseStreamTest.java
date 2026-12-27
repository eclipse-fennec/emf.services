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
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/** One stream written as an answer: how far ahead of the caller, and when it goes out. */
class SseStreamTest {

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

	/** Counts what was flushed, and holds the first value until told to go on. */
	private static final class Connection extends ByteArrayOutputStream {

		final AtomicInteger flushes = new AtomicInteger();

		final CountDownLatch goOn;

		final AtomicReference<String> flushed = new AtomicReference<>("");

		Connection(CountDownLatch goOn) {
			this.goOn = goOn;
		}

		@Override
		public void write(byte[] bytes) throws IOException {
			if (new String(bytes, UTF_8).startsWith("event: value")) {
				try {
					goOn.await(5, TimeUnit.SECONDS);
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
				}
			}
			super.write(bytes);
		}

		@Override
		public void flush() {
			flushes.incrementAndGet();
			flushed.set(toString(UTF_8));
		}
	}

	/** Hands over as many values as it is asked for, on the asking thread. */
	private static final class Numbers implements Flow.Publisher<Object>, Flow.Subscription {

		final AtomicLong asked = new AtomicLong();

		final CountDownLatch askedFirst = new CountDownLatch(1);

		private final int count;

		private final boolean ends;

		private int next = 1;

		private Flow.Subscriber<? super Object> subscriber;

		Numbers(int count, boolean ends) {
			this.count = count;
			this.ends = ends;
		}

		@Override
		public void subscribe(Flow.Subscriber<? super Object> given) {
			subscriber = given;
			given.onSubscribe(this);
		}

		@Override
		public synchronized void request(long n) {
			asked.addAndGet(n);
			for (long i = 0; i < n && next <= count; i++) {
				subscriber.onNext(next++);
			}
			if (ends && next == count + 1) {
				next++;
				subscriber.onComplete();
			}
			askedFirst.countDown();
		}

		@Override
		public void cancel() {
			// nothing to stop
		}
	}

	private static CompletableFuture<Void> write(Numbers values, Connection connection, OpenStreams streams) {
		return CompletableFuture.runAsync(() -> {
			try {
				new SseStream(values, TEXT, () -> {
				}, streams).write(connection);
			} catch (IOException unexpected) {
				throw new IllegalStateException(unexpected);
			}
		});
	}

	@Test
	void valuesThatAreThereGoOutTogetherAndInOrder() throws Exception {
		CountDownLatch goOn = new CountDownLatch(1);
		Connection connection = new Connection(goOn);
		Numbers values = new Numbers(100, true);
		CompletableFuture<Void> written = write(values, connection, new OpenStreams());
		assertThat(values.askedFirst.await(5, TimeUnit.SECONDS)).isTrue();
		goOn.countDown();
		written.get(5, TimeUnit.SECONDS);

		List<String> data = connection.toString(UTF_8).lines().filter(line -> line.startsWith("data: "))
				.map(line -> line.substring("data: ".length())).toList();
		assertThat(data).isEqualTo(IntStream.rangeClosed(1, 100).mapToObj(String::valueOf).toList());
		assertThat(connection.toString(UTF_8)).endsWith("event: end\ndata:\n\n");
		assertThat(connection.flushes).hasValueLessThan(10);
	}

	@Test
	void aCallerThatDoesNotReadHoldsTheSourceBack() throws Exception {
		CountDownLatch goOn = new CountDownLatch(1);
		Numbers values = new Numbers(100, true);
		CompletableFuture<Void> written = write(values, new Connection(goOn), new OpenStreams());
		assertThat(values.askedFirst.await(5, TimeUnit.SECONDS)).isTrue();
		Thread.sleep(200);

		assertThat(values.asked).hasValue(SseStream.AHEAD);
		goOn.countDown();
		written.get(5, TimeUnit.SECONDS);
	}

	@Test
	void aValueNothingFollowsGoesOutAtOnce() throws Exception {
		Connection connection = new Connection(new CountDownLatch(0));
		OpenStreams streams = new OpenStreams();
		CompletableFuture<Void> written = write(new Numbers(3, false), connection, streams);

		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while (!connection.flushed.get().contains("data: 3\n") && System.nanoTime() < until) {
			Thread.sleep(10);
		}
		assertThat(connection.flushed.get()).contains("data: 1\n", "data: 2\n", "data: 3\n");
		assertThat(written).isNotDone();
		streams.close();
		written.get(5, TimeUnit.SECONDS);
	}
}
