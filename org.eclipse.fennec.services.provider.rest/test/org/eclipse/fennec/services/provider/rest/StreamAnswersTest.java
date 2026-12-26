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
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import jakarta.ws.rs.container.AsyncResponse;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;

/**
 * An open stream does not keep the request that opened it: the whiteboard
 * holds its lock for as long as a request lasts (#417).
 */
class StreamAnswersTest {

	@AfterEach
	void clear() {
		CallPrincipal.clear();
	}

	@Test
	void aRequestLastsUntilItsStreamHasBegunAndNoLonger() throws Exception {
		CountDownLatch begin = new CountDownLatch(1);
		CountDownLatch over = new CountDownLatch(1);
		CompletableFuture<Thread> writer = new CompletableFuture<>();
		StreamingOutput open = out -> {
			writer.complete(Thread.currentThread());
			await(begin);
			out.write(": connected\n\n".getBytes(UTF_8));
			out.flush();
			await(over);
		};
		CompletableFuture<Boolean> cleared = new CompletableFuture<>();
		Thread request = Thread.ofPlatform().start(() -> {
			CallPrincipal.set(ServicesFactory.eINSTANCE.createPrincipal());
			StreamAnswers.send(Response.ok(open).build(), WRITES);
			cleared.complete(CallPrincipal.current() == null);
		});

		assertThat(writer.get(10, TimeUnit.SECONDS)).isNotSameAs(request);
		request.join(300);
		assertThat(request.isAlive()).as("a reload now would leave the caller without an answer").isTrue();

		begin.countDown();
		assertThat(cleared.get(5, TimeUnit.SECONDS)).as("over while the stream is open, and nothing left behind")
				.isTrue();
		over.countDown();
	}

	@Test
	void aStreamThatCannotBeginDoesNotHoldTheRequest() {
		StreamingOutput never = out -> {
			throw new IOException("the caller went away");
		};

		assertTimeoutPreemptively(Duration.ofSeconds(5),
				() -> StreamAnswers.send(Response.ok(never).build(), WRITES));
	}

	@Test
	void anythingElseIsAnsweredOnTheThreadOfTheRequest() throws Exception {
		CompletableFuture<Thread> writer = new CompletableFuture<>();
		Principal caller = ServicesFactory.eINSTANCE.createPrincipal();
		CallPrincipal.set(caller);

		StreamAnswers.send(Response.ok("one answer").build(), resumed(() -> writer.complete(Thread.currentThread())));

		assertThat(writer.getNow(null)).isSameAs(Thread.currentThread());
		assertThat(CallPrincipal.current()).as("left to the response filter, which runs here").isSameAs(caller);
	}

	@Test
	void aContractThatIsWithdrawnEndsItsStreamsAndNoOthers() throws Exception {
		OpenStreams mine = new OpenStreams();
		OpenStreams others = new OpenStreams();
		AtomicInteger ended = new AtomicInteger();
		AtomicInteger untouched = new AtomicInteger();
		mine.open(ended::incrementAndGet);
		try (AutoCloseable gone = mine.open(untouched::incrementAndGet)) {
			// over by itself before the contract goes
		}
		try (AutoCloseable other = others.open(untouched::incrementAndGet)) {
			mine.close();

			assertThat(ended).hasValue(1);
			assertThat(untouched).hasValue(0);
			mine.open(ended::incrementAndGet);
			assertThat(ended).as("one that comes too late is ended at once").hasValue(2);
		}
	}

	/** Writes a stream where it is resumed, as Jersey does. */
	private static final AsyncResponse WRITES = (AsyncResponse) Proxy.newProxyInstance(
			StreamAnswersTest.class.getClassLoader(), new Class<?>[] { AsyncResponse.class },
			(proxy, method, arguments) -> {
				try {
					((StreamingOutput) ((Response) arguments[0]).getEntity()).write(new ByteArrayOutputStream());
				} catch (IOException gone) {
					throw new IllegalStateException(gone);
				}
				return true;
			});

	private static AsyncResponse resumed(Runnable resume) {
		return (AsyncResponse) Proxy.newProxyInstance(StreamAnswersTest.class.getClassLoader(),
				new Class<?>[] { AsyncResponse.class }, (proxy, method, arguments) -> {
					assertThat(method.getName()).isEqualTo("resume");
					resume.run();
					return true;
				});
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await(10, TimeUnit.SECONDS);
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
	}
}
