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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.SequenceInputStream;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.flavor.rest.RestStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** A stream read from Server-Sent Events, as the subscriber asks for it (#252). */
class SseValuesTest {

	private static final SseValues.Decoder STRINGS = new SseValues.Decoder() {

		@Override
		public Object value(String message) {
			return message;
		}

		@Override
		public RuntimeException failure(String message) {
			return new DdsrException(message);
		}
	};

	private static String events(String... frames) {
		return String.join("", frames);
	}

	private static String value(String text) {
		return RestStreams.frame(RestStreams.VALUE, text);
	}

	/** Records what arrives and asks for one value at a time, as told. */
	private static final class Recorder implements Flow.Subscriber<Object> {

		final List<Object> values = new CopyOnWriteArrayList<>();

		final CompletableFuture<Throwable> ended = new CompletableFuture<>();

		final AtomicReference<Flow.Subscription> subscription = new AtomicReference<>();

		final CountDownLatch first = new CountDownLatch(1);

		@Override
		public void onSubscribe(Flow.Subscription given) {
			subscription.set(given);
		}

		@Override
		public void onNext(Object item) {
			values.add(item);
			first.countDown();
		}

		@Override
		public void onError(Throwable throwable) {
			ended.complete(throwable);
		}

		@Override
		public void onComplete() {
			ended.complete(null);
		}
	}

	private static SseValues over(InputStream body, AtomicBoolean closed) {
		return over(body, closed, new SseValues.Streams());
	}

	private static SseValues over(InputStream body, AtomicBoolean closed, SseValues.Streams streams) {
		return new SseValues("readings", streams, 0, () -> new SseValues.Opened(body, () -> closed.set(true)), STRINGS);
	}

	@Test
	void valuesArriveInOrderAndEndCompletes() throws Exception {
		AtomicBoolean closed = new AtomicBoolean();
		String body = events(value("1"), value("two\nlines"), RestStreams.frame(RestStreams.END, null));
		Recorder recorder = new Recorder();
		over(new ByteArrayInputStream(body.getBytes(UTF_8)), closed).subscribe(recorder);
		recorder.subscription.get().request(Long.MAX_VALUE);

		assertThat(recorder.ended.get(5, TimeUnit.SECONDS)).isNull();
		assertThat(recorder.values).containsExactly("1", "two\nlines");
		assertThat(closed).isTrue();
	}

	/** A client keeps a connection only when the answer was read to its end. */
	@Test
	void theBodyIsReadToItsEndBeforeTheConnectionCloses() throws Exception {
		AtomicBoolean endSeen = new AtomicBoolean();
		AtomicBoolean endSeenAtClose = new AtomicBoolean();
		InputStream body = new FilterInputStream(new ByteArrayInputStream(
				events(value("1"), RestStreams.frame(RestStreams.END, null)).getBytes(UTF_8))) {

			@Override
			public int read(byte[] bytes, int offset, int length) throws IOException {
				int read = super.read(bytes, offset, length);
				if (read < 0) {
					endSeen.set(true);
				}
				return read;
			}

			@Override
			public void close() throws IOException {
				endSeenAtClose.set(endSeen.get());
				super.close();
			}
		};
		Recorder recorder = new Recorder();
		over(body, new AtomicBoolean()).subscribe(recorder);
		recorder.subscription.get().request(Long.MAX_VALUE);

		assertThat(recorder.ended.get(5, TimeUnit.SECONDS)).isNull();
		assertThat(endSeenAtClose).isTrue();
	}

	@Test
	void aConnectionThatBreaksAfterEndChangesNothing() throws Exception {
		InputStream broken = new InputStream() {

			@Override
			public int read() throws IOException {
				throw new IOException("reset");
			}
		};
		InputStream body = new SequenceInputStream(new ByteArrayInputStream(
				events(value("1"), RestStreams.frame(RestStreams.END, null)).getBytes(UTF_8)), broken);
		Recorder recorder = new Recorder();
		over(body, new AtomicBoolean()).subscribe(recorder);
		recorder.subscription.get().request(Long.MAX_VALUE);

		assertThat(recorder.ended.get(5, TimeUnit.SECONDS)).isNull();
		assertThat(recorder.values).containsExactly("1");
	}

	@Test
	void aValueIsReadOnlyWhenOneIsAskedFor() throws Exception {
		String body = events(value("1"), value("2"), RestStreams.frame(RestStreams.END, null));
		Recorder recorder = new Recorder();
		over(new ByteArrayInputStream(body.getBytes(UTF_8)), new AtomicBoolean()).subscribe(recorder);
		recorder.subscription.get().request(1);

		assertThat(recorder.first.await(5, TimeUnit.SECONDS)).isTrue();
		Thread.sleep(200);
		assertThat(recorder.values).containsExactly("1");
		assertThat(recorder.ended).isNotDone();

		recorder.subscription.get().request(1);
		assertThat(recorder.ended.get(5, TimeUnit.SECONDS)).isNull();
		assertThat(recorder.values).containsExactly("1", "2");
	}

	@Test
	void anErrorEventFailsTheStreamWithWhatItSays() throws Exception {
		String body = events(value("1"),
				RestStreams.frame(RestStreams.ERROR, "the sensor is gone"));
		Recorder recorder = new Recorder();
		over(new ByteArrayInputStream(body.getBytes(UTF_8)), new AtomicBoolean()).subscribe(recorder);
		recorder.subscription.get().request(Long.MAX_VALUE);

		assertThat(recorder.ended.get(5, TimeUnit.SECONDS)).isInstanceOf(DdsrException.class)
				.hasMessage("the sensor is gone");
	}

	@Test
	void aConnectionThatClosesWithoutEndBrokeOff() throws Exception {
		Recorder recorder = new Recorder();
		over(new ByteArrayInputStream(value("1").getBytes(UTF_8)), new AtomicBoolean()).subscribe(recorder);
		recorder.subscription.get().request(Long.MAX_VALUE);

		assertThat(recorder.ended.get(5, TimeUnit.SECONDS)).isInstanceOf(DdsrException.class)
				.hasMessageContaining("broke off");
	}

	@Test
	void cancellingClosesTheConnection() throws Exception {
		PipedOutputStream provider = new PipedOutputStream();
		PipedInputStream body = new PipedInputStream(provider);
		AtomicBoolean closed = new AtomicBoolean();
		Recorder recorder = new Recorder();
		over(body, closed).subscribe(recorder);
		recorder.subscription.get().request(Long.MAX_VALUE);
		provider.write(value("1").getBytes(UTF_8));
		provider.flush();
		assertThat(recorder.first.await(5, TimeUnit.SECONDS)).isTrue();

		recorder.subscription.get().cancel();

		await(closed);
		assertThat(recorder.ended).as("a cancelled stream tells its subscriber nothing more").isNotDone();
	}

	private static void await(AtomicBoolean closed) throws InterruptedException {
		for (int i = 0; i < 500 && !closed.get(); i++) {
			Thread.sleep(10);
		}
		assertThat(closed).isTrue();
	}

	/** A body the JDK would close only when the read that waits in it is through. */
	private static final class Silent extends InputStream {

		final CountDownLatch reading = new CountDownLatch(1);

		final CountDownLatch nextByte = new CountDownLatch(1);

		@Override
		public int read() throws IOException {
			reading.countDown();
			hold();
			return -1;
		}

		@Override
		public void close() throws IOException {
			hold();
		}

		private void hold() throws IOException {
			try {
				nextByte.await();
			} catch (InterruptedException interrupted) {
				throw new IOException(interrupted);
			}
		}
	}

	@Test
	@Timeout(10)
	void cancellingDoesNotWaitForTheProvider() throws Exception {
		Silent body = new Silent();
		AtomicBoolean closed = new AtomicBoolean();
		Recorder recorder = new Recorder();
		over(body, closed).subscribe(recorder);
		assertThat(body.reading.await(5, TimeUnit.SECONDS)).isTrue();

		recorder.subscription.get().cancel();

		assertThat(closed).as("the caller is back before the connection is closed").isFalse();
		body.nextByte.countDown();
		await(closed);
	}

	@Test
	void anInvokerThatGoesEndsItsStreams() throws Exception {
		SseValues.Streams streams = new SseValues.Streams();
		String values = events(value("1"), value("2"), value("3"));
		Recorder waiting = new Recorder();
		over(new ByteArrayInputStream(values.getBytes(UTF_8)), new AtomicBoolean(), streams).subscribe(waiting);
		waiting.subscription.get().request(1);
		assertThat(waiting.first.await(5, TimeUnit.SECONDS)).isTrue();

		streams.close();

		assertThat(waiting.ended.get(5, TimeUnit.SECONDS)).isInstanceOf(DdsrException.class)
				.hasMessageContaining("this node stopped");
		assertThat(waiting.values).containsExactly("1");

		Recorder late = new Recorder();
		over(new ByteArrayInputStream(values.getBytes(UTF_8)), new AtomicBoolean(), streams).subscribe(late);
		assertThat(late.ended.get(5, TimeUnit.SECONDS)).as("asked for afterwards").isInstanceOf(DdsrException.class);
	}

	@Test
	void askingForNoValuesIsToldToTheSubscriber() throws Exception {
		Recorder recorder = new Recorder();
		over(new ByteArrayInputStream(value("1").getBytes(UTF_8)), new AtomicBoolean()).subscribe(recorder);

		recorder.subscription.get().request(0);

		assertThat(recorder.ended.get(5, TimeUnit.SECONDS)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void aCallCancelledBeforehandIsNotSent() throws Exception {
		AtomicBoolean sent = new AtomicBoolean();
		CountDownLatch gone = new CountDownLatch(1);
		SseValues.Streams streams = new SseValues.Streams();
		new SseValues("readings", streams, 0, () -> {
			sent.set(true);
			throw new IllegalStateException();
		}, STRINGS).subscribe(new Flow.Subscriber<>() {

			@Override
			public void onSubscribe(Flow.Subscription subscription) {
				subscription.cancel();
				gone.countDown();
			}

			@Override
			public void onNext(Object item) {
			}

			@Override
			public void onError(Throwable throwable) {
			}

			@Override
			public void onComplete() {
			}
		});
		assertThat(gone.await(5, TimeUnit.SECONDS)).isTrue();
		for (Thread thread : Thread.getAllStackTraces().keySet()) {
			if (thread.getName().equals("ddsr-rest-stream-readings")) {
				thread.join(5000);
			}
		}

		assertThat(sent).isFalse();
	}

	@Test
	void aValueWithoutEndIsGivenUp() throws Exception {
		InputStream endless = new InputStream() {

			private final byte[] start = "data: ".getBytes(UTF_8);

			private int at;

			@Override
			public int read() {
				return at < start.length ? start[at++] : 'x';
			}
		};
		Recorder recorder = new Recorder();
		over(endless, new AtomicBoolean()).subscribe(recorder);
		recorder.subscription.get().request(1);

		assertThat(recorder.ended.get(20, TimeUnit.SECONDS)).isInstanceOf(DdsrException.class)
				.hasMessageContaining("max.body.bytes");
	}

	@Test
	void aRefusedCallFailsTheStreamWithTheRefusal() throws Exception {
		DdsrException refused = new DdsrException("HTTP 403: not yours");
		Recorder recorder = new Recorder();
		new SseValues("readings", new SseValues.Streams(), 0, () -> {
			throw refused;
		}, STRINGS).subscribe(recorder);
		recorder.subscription.get().request(1);

		assertThat(recorder.ended.get(5, TimeUnit.SECONDS)).isSameAs(refused);
	}
}
