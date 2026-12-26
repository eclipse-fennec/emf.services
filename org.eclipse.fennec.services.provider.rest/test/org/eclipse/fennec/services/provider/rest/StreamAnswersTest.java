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

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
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
	void aStreamIsWrittenOnAThreadOfItsOwn() throws Exception {
		CountDownLatch over = new CountDownLatch(1);
		CompletableFuture<Thread> writer = new CompletableFuture<>();
		StreamingOutput open = out -> {
		};
		CallPrincipal.set(ServicesFactory.eINSTANCE.createPrincipal());

		StreamAnswers.send(Response.ok(open).build(), resumed(() -> {
			writer.complete(Thread.currentThread());
			await(over);
		}));

		// Back here although the stream is still being written.
		assertThat(writer.get(10, TimeUnit.SECONDS)).isNotSameAs(Thread.currentThread());
		assertThat(CallPrincipal.current()).as("nothing of the caller stays on the request's thread").isNull();
		over.countDown();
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
