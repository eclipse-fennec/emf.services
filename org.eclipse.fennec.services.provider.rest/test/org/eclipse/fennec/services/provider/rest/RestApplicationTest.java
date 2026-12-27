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
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.SubmissionPublisher;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.fennec.services.Delivery;
import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.ParameterBinding;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.RestParameterBinding;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceInvocation;
import org.eclipse.fennec.services.ServiceInvocationResult;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.flavor.rest.RestPlacement;
import org.eclipse.fennec.services.invocation.Invocations;
import org.eclipse.fennec.services.telemetry.CallTracer;
import org.eclipse.fennec.services.xmi.codec.XmiCodec;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiBundleMessageBodyWriter;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiMessageBodyReader;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiMessageBodyWriter;
import org.glassfish.jersey.internal.MapPropertiesDelegate;
import org.glassfish.jersey.server.ApplicationHandler;
import org.glassfish.jersey.server.ContainerRequest;
import org.glassfish.jersey.server.ContainerResponse;
import org.glassfish.jersey.server.spi.Container;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;

import jakarta.ws.rs.core.Application;

/** The dispatcher in a real application, as a distribution registers it. */
@Timeout(30)
class RestApplicationTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	/** The service, and how many calls hold it. */
	private static final class Counted implements ServiceObjects<Object> {

		final Object service;

		final AtomicInteger inUse = new AtomicInteger();

		final AtomicInteger taken = new AtomicInteger();

		Counted(Object service) {
			this.service = service;
		}

		@Override
		public Object getService() {
			taken.incrementAndGet();
			inUse.incrementAndGet();
			return service;
		}

		@Override
		public void ungetService(Object returned) {
			inUse.decrementAndGet();
		}

		@Override
		public ServiceReference<Object> getServiceReference() {
			return null;
		}
	}

	public static final class Clock {

		final CompletableFuture<Object> promised = new CompletableFuture<>();

		final FutureTask<Object> future = new FutureTask<>(() -> "in the future");

		public CompletableFuture<Object> later() {
			return promised;
		}

		public Future<Object> future() {
			return future;
		}

		public Flow.Publisher<Object> ticks() {
			return new SubmissionPublisher<>();
		}

		public long[] lengths(List<ServiceInterface> contracts) {
			return contracts.stream().map(ServiceInterface::getName).mapToLong(String::length).toArray();
		}

		public String named(String name) {
			return name;
		}

		public String add(int n) {
			return "ok " + n;
		}
	}

	private final Clock clock = new Clock();

	private final Counted service = new Counted(clock);

	private static ServiceOperation operation(String name, Delivery delivery, Parameter... parameters) {
		Parameter result = F.createParameter();
		result.setName("result");
		result.setType("string");
		if (delivery != null) {
			result.setUpperBound(-1);
			result.setDelivery(delivery);
		}
		ServiceOperation operation = F.createServiceOperation();
		operation.setName(name);
		operation.setReturnValue(result);
		operation.getParameters().addAll(List.of(parameters));
		return operation;
	}

	private static ServiceOperation lengths() {
		Parameter contracts = F.createParameter();
		contracts.setName("contracts");
		contracts.setEType(ServicesPackage.eINSTANCE.getServiceInterface());
		contracts.setUpperBound(-1);
		ServiceOperation lengths = operation("lengths", null, contracts);
		lengths.getReturnValue().setType("long");
		lengths.getReturnValue().setUpperBound(-1);
		return lengths;
	}

	private ApplicationHandler application(int answerSeconds) {
		Parameter n = F.createParameter();
		n.setName("n");
		n.setType("int");
		ServiceInterface contract = F.createServiceInterface();
		contract.setName("Clock");
		contract.getOperations().addAll(List.of(operation("later", null), operation("future", null),
				operation("ticks", Delivery.STREAM), operation("add", null, n)));
		contract.getOperations().add(lengths());
		Parameter name = F.createParameter();
		name.setName("name");
		name.setType("string");
		contract.getOperations().add(operation("named", null, name));
		RestFlavor flavor = F.createRestFlavor();
		for (ServiceOperation operation : contract.getOperations()) {
			RestOperationFlavor operationFlavor = F.createRestOperationFlavor();
			operationFlavor.setMethod("lengths".equals(operation.getName()) ? HttpMethod.POST : HttpMethod.GET);
			operationFlavor.setPath("/" + operation.getName());
			operationFlavor.setOperation(operation);
			if ("named".equals(operation.getName())) {
				operationFlavor.setPath("/named/{name}");
				RestParameterBinding inPath = F.createRestParameterBinding();
				inPath.setParameter(operation.getParameters().get(0));
				inPath.setBinding(ParameterBinding.PATH);
				operationFlavor.getParameterBindings().add(inPath);
			}
			flavor.getOperationFlavors().add(operationFlavor);
		}
		RestDispatcherBodyTest.ResourceSetObjects sets = new RestDispatcherBodyTest.ResourceSetObjects();
		RestDispatcher dispatcher = new RestDispatcher(flavor, () -> service, "Clock", sets, CallTracer.NONE, false,
				new Limits(0, 0, answerSeconds, 0));
		return new ApplicationHandler(new Application() {

			@Override
			public Set<Object> getSingletons() {
				return Set.of(dispatcher, new XmiMessageBodyReader(sets), new XmiMessageBodyWriter(sets),
						new XmiBundleMessageBodyWriter(sets));
			}

			@Override
			public Map<String, Object> getProperties() {
				return RestDispatcher.APPLICATION_PROPERTIES;
			}
		});
	}

	private static ContainerRequest request(String method, String path) {
		ContainerRequest request = new ContainerRequest(URI.create("http://localhost/"),
				URI.create("http://localhost/" + path), method, null, new MapPropertiesDelegate(), null);
		request.setEntityStream(new ByteArrayInputStream(new byte[0]));
		return request;
	}

	@Test
	void headSaysWhatAStreamIsAndDoesNotOpenIt() throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();

		ContainerResponse answer = application(0).apply(request("HEAD", "ticks"), out).get(10, TimeUnit.SECONDS);

		assertThat(answer.getStatus()).isEqualTo(200);
		assertThat(answer.getMediaType()).hasToString("text/event-stream");
		assertThat(out.size()).isZero();
		assertThat(service.taken).hasValue(0);
	}

	@Test
	void theRequestThreadDoesNotWaitForAnAnswerThatComesLater() throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();

		// Returns: the request thread is the server's again.
		Future<ContainerResponse> answer = application(0).apply(request("GET", "later"), out);
		assertThat(answer).isNotDone();
		assertThat(service.inUse).hasValue(1);
		clock.promised.complete("at last");

		assertThat(answer.get(10, TimeUnit.SECONDS).getStatus()).isEqualTo(200);
		assertThat(out.toString(UTF_8)).isEqualTo("at last");
		assertThat(service.inUse).hasValue(0);
	}

	@Test
	void norForAPlainFuture() throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		Future<ContainerResponse> answer = application(0).apply(request("GET", "future"), out);

		clock.future.run();

		assertThat(answer.get(10, TimeUnit.SECONDS).getStatus()).isEqualTo(200);
		assertThat(out.toString(UTF_8)).isEqualTo("in the future");
	}

	@Test
	void anAnswerThatNeverComesIsA504AndTheServiceIsGivenBack() throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();

		ContainerResponse answer = application(1).apply(request("GET", "later"), out).get(10, TimeUnit.SECONDS);

		assertThat(answer.getStatus()).isEqualTo(504);
		assertThat(out.toString(UTF_8)).contains("later did not answer in time");
		assertThat(service.inUse).hasValue(0);
	}

	@Test
	void aLateFailureIsAFailure() throws Exception {
		Future<ContainerResponse> answer = application(0).apply(request("GET", "later"), new ByteArrayOutputStream());

		clock.promised.completeExceptionally(new IllegalStateException());

		ContainerResponse failed = answer.get(10, TimeUnit.SECONDS);
		assertThat(failed.getStatus()).isEqualTo(500);
		assertThat(failed.getEntity()).asString().as("the reason is in the provider's log")
				.contains("later failed at the provider").doesNotContain("IllegalStateException");
	}

	/**
	 * The whiteboard reloads every application whenever one comes or goes.
	 * Jersey answers nothing through a replaced one, but nothing is kept.
	 */
	@Test
	void aServiceIsGivenBackThoughItsApplicationWasReloaded() {
		ApplicationHandler application = application(0);
		application.apply(request("GET", "later"), new ByteArrayOutputStream());
		Container container = mock(Container.class);
		when(container.getApplicationHandler()).thenReturn(application);
		application.onShutdown(container);

		clock.promised.complete("at last");

		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (service.inUse.get() > 0 && System.nanoTime() < until) {
			Thread.onSpinWait();
		}
		assertThat(service.inUse).hasValue(0);
	}

	@Test
	void aSlashInAValueIsPartOfTheValue() throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();

		application(0).apply(request("GET", "named/a%2Fb%20c"), out).get(10, TimeUnit.SECONDS);

		assertThat(out.toString(UTF_8)).isEqualTo("a/b c");
	}

	/** Several models in, several numbers out: one document each way. */
	@Test
	void severalValuesTravelInOneDocumentEachWay() throws Exception {
		RestOperationFlavor flavor = F.createRestOperationFlavor();
		flavor.setOperation(lengths());
		List<ServiceInterface> contracts = List.of("A", "BC", "D").stream().map(name -> {
			ServiceInterface contract = F.createServiceInterface();
			contract.setName(name);
			return contract;
		}).toList();
		ServiceInvocation call = (ServiceInvocation) RestPlacement.of(flavor, Map.of("contracts", contracts)).body()
				.orElseThrow();
		RestDispatcherBodyTest.ResourceSetObjects sets = new RestDispatcherBodyTest.ResourceSetObjects();
		ByteArrayOutputStream sent = new ByteArrayOutputStream();
		XmiCodec.write(sent, sets, Invocations.roots(call).toArray(EObject[]::new));
		ContainerRequest request = request("GET", "lengths");
		request.setEntityStream(new ByteArrayInputStream(sent.toByteArray()));
		request.setMethod("POST");
		ByteArrayOutputStream out = new ByteArrayOutputStream();

		ContainerResponse answer = application(0).apply(request, out).get(10, TimeUnit.SECONDS);

		assertThat(answer.getStatus()).as(out.toString(UTF_8)).isEqualTo(200);
		assertThat(answer.getMediaType()).hasToString("application/xml");
		ServiceInvocationResult result = (ServiceInvocationResult) XmiCodec
				.readBundle(new ByteArrayInputStream(out.toByteArray()), sets).roots().get(0);
		assertThat(Invocations.valueOf(result)).isEqualTo(List.of(1L, 2L, 1L));
	}

	@Test
	void aValueThatIsNoneOfItsTypeIsTheCallersMistakeByName() throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();

		ContainerResponse answer = application(0).apply(request("GET", "add?n=abc"), out).get(10, TimeUnit.SECONDS);

		assertThat(answer.getStatus()).isEqualTo(400);
		assertThat(out.toString(UTF_8)).isEqualTo("n is no int: 'abc'");
		assertThat(service.taken).hasValue(0);
	}

	@Test
	void aBrokenEnvelopeIsTheCallersMistakeToo() throws Exception {
		ContainerRequest request = request("GET", "add?n=1");
		Map.of("ce-id", "1", "ce-source", "/x", "ce-type", "t", "ce-specversion", "1.0", "ce-time", "yesterday")
				.forEach(request::header);

		assertThat(application(0).apply(request, new ByteArrayOutputStream()).get(10, TimeUnit.SECONDS).getStatus())
				.isEqualTo(400);
	}
}
