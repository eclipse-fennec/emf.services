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
import static org.mockito.Mockito.mock;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.fennec.services.Delivery;
import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.telemetry.CallTracer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;

import jakarta.ws.rs.container.AsyncResponse;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;

/** A stream lives as long as the service it comes from, and the service is held as long as the stream. */
@Timeout(30)
class StreamLifetimeTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	/** A service whose stream says nothing and never ends by itself. */
	public static final class Clock {

		final CountDownLatch cancelled = new CountDownLatch(1);

		final CountDownLatch subscribed = new CountDownLatch(1);

		public Flow.Publisher<Object> ticks() {
			return subscriber -> {
				subscriber.onSubscribe(new Flow.Subscription() {

					@Override
					public void request(long n) {
						// nothing comes
					}

					@Override
					public void cancel() {
						cancelled.countDown();
					}
				});
				subscribed.countDown();
			};
		}
	}

	/** One registered service, which the test can take away. */
	private static final class Registered implements Implementations, ServiceObjects<Object> {

		@SuppressWarnings("unchecked")
		final ServiceReference<Object> reference = mock(ServiceReference.class);

		final AtomicReference<Runnable> gone = new AtomicReference<>();

		final AtomicInteger inUse = new AtomicInteger();

		final Clock clock = new Clock();

		@Override
		public ServiceObjects<Object> get() {
			return this;
		}

		@Override
		public Runnable whenGone(ServiceReference<?> watched, Runnable told) {
			assertThat(watched).isSameAs(reference);
			gone.set(told);
			return () -> gone.set(null);
		}

		@Override
		public Object getService() {
			inUse.incrementAndGet();
			return clock;
		}

		@Override
		public void ungetService(Object service) {
			inUse.decrementAndGet();
		}

		@Override
		public ServiceReference<Object> getServiceReference() {
			return reference;
		}
	}

	private static RestDispatcher dispatcher(Delivery delivery, Implementations implementations) {
		return dispatcher(delivery, implementations, Limits.DEFAULT);
	}

	private static RestDispatcher dispatcher(Delivery delivery, Implementations implementations, Limits limits) {
		Parameter result = F.createParameter();
		result.setName("result");
		result.setType("string");
		result.setUpperBound(-1);
		result.setDelivery(delivery);
		ServiceOperation operation = F.createServiceOperation();
		operation.setName("ticks");
		operation.setReturnValue(result);
		ServiceInterface contract = F.createServiceInterface();
		contract.setName("Clock");
		contract.getOperations().add(operation);
		RestOperationFlavor operationFlavor = F.createRestOperationFlavor();
		operationFlavor.setMethod(HttpMethod.GET);
		operationFlavor.setPath("/ticks");
		operationFlavor.setOperation(operation);
		RestFlavor flavor = F.createRestFlavor();
		flavor.getOperationFlavors().add(operationFlavor);
		return new RestDispatcher(flavor, implementations, "Clock", new RestDispatcherBodyTest.ResourceSetObjects(),
				CallTracer.NONE, false, limits);
	}

	private static StreamingOutput call(RestDispatcher dispatcher) {
		return (StreamingOutput) dispatcher.dispatch("GET", "/ticks", name -> List.of(), name -> null, null)
				.getEntity();
	}

	@ParameterizedTest
	@EnumSource(value = Delivery.class, names = { "STREAM", "BROADCAST" })
	void aServiceThatGoesEndsItsStreamsWithAnError(Delivery delivery) throws Exception {
		Registered service = new Registered();
		RestDispatcher dispatcher = dispatcher(delivery, service);
		StreamingOutput answer = call(dispatcher);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		CompletableFuture<Void> written = CompletableFuture.runAsync(() -> {
			try {
				answer.write(out);
			} catch (IOException failed) {
				throw new IllegalStateException(failed);
			}
		});
		assertThat(service.clock.subscribed.await(10, TimeUnit.SECONDS)).isTrue();

		service.gone.get().run();
		written.get(10, TimeUnit.SECONDS);

		assertThat(out.toString(UTF_8)).contains("event: error", "Clock/ticks ended: the service behind it is gone");
		assertThat(service.clock.cancelled.await(10, TimeUnit.SECONDS)).isTrue();
		assertThat(service.inUse).hasValue(0);
		assertThat(service.gone).as("nobody watches any more").hasValue(null);
	}

	@Test
	void theStreamAboveTheLimitIsRefusedUntilOneEnds() throws Exception {
		Registered service = new Registered();
		RestDispatcher dispatcher = dispatcher(Delivery.STREAM, service, new Limits(0, 0, 0, 1));
		StreamingOutput open = call(dispatcher);
		CompletableFuture<Void> written = CompletableFuture.runAsync(() -> {
			try {
				open.write(new ByteArrayOutputStream());
			} catch (IOException failed) {
				throw new IllegalStateException(failed);
			}
		});
		assertThat(service.clock.subscribed.await(10, TimeUnit.SECONDS)).isTrue();

		Response refused = dispatcher.dispatch("GET", "/ticks", name -> List.of(), name -> null, null);
		assertThat(refused.getStatus()).isEqualTo(503);
		assertThat(refused.getHeaderString("Retry-After")).isEqualTo("5");
		assertThat(service.inUse).as("the refused call never took the service").hasValue(1);

		service.gone.get().run();
		written.get(10, TimeUnit.SECONDS);
		assertThat(dispatcher.dispatch("GET", "/ticks", name -> List.of(), name -> null, null).getStatus())
				.isEqualTo(200);
	}

	@Test
	void aStreamWhoseAnswerIsNeverWrittenGivesItsServiceBack() throws Exception {
		Registered service = new Registered();
		RestDispatcher dispatcher = dispatcher(Delivery.STREAM, service);
		Response answer = dispatcher.dispatch("GET", "/ticks", name -> List.of(), name -> null, null);
		assertThat(service.inUse).hasValue(1);

		// What Jakarta REST does when the request is over before its answer: nothing.
		StreamAnswers.send(answer, mock(AsyncResponse.class));

		assertThat(service.clock.cancelled.await(10, TimeUnit.SECONDS)).isTrue();
	}
}
