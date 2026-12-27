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

package org.eclipse.fennec.services.provider.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Flow;
import java.util.concurrent.SubmissionPublisher;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.services.BearerTokenScheme;
import org.eclipse.fennec.services.Delivery;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.IntProperty;
import org.eclipse.fennec.services.MessagingFlavor;
import org.eclipse.fennec.services.MessagingOperationFlavor;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.ServiceException;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceInvocation;
import org.eclipse.fennec.services.ServiceInvocationResult;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.cloudevents.CloudEventCodec;
import org.eclipse.fennec.services.cloudevents.CloudEvents;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.eclipse.fennec.services.common.ClientOrigin;
import org.eclipse.fennec.services.common.TokenVerifier;
import org.eclipse.fennec.services.flavor.messaging.MessagingRoute;
import org.eclipse.fennec.services.invocation.Flows;
import org.eclipse.fennec.services.invocation.Invocations;
import org.eclipse.fennec.services.messaging.MessagingLink;
import org.eclipse.fennec.services.telemetry.CallSpan;
import org.eclipse.fennec.services.telemetry.CallTracer;
import org.eclipse.fennec.services.telemetry.TraceCarrier;
import org.eclipse.fennec.services.xmi.codec.XmiBundle;
import org.eclipse.fennec.services.xmi.codec.XmiCodec;
import org.eclipse.fennec.services.common.DeclaredFailure;
import org.eclipse.fennec.services.invocation.OperationHandler;
import org.junit.jupiter.api.Test;
import org.osgi.framework.ServiceReference;
import org.osgi.service.component.ComponentServiceObjects;

import io.cloudevents.model.ce.CloudEvent;

/**
 * What the provider side decides, without a broker anywhere near it:
 * the dispatcher takes its publisher and its service as seams, so a
 * call is a byte array in and a byte array out.
 */
class MessagingOperationDispatcherTest {

	private static final String NS = ServicesPackage.eNS_URI;

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	private static final class ResourceSetObjects implements ComponentServiceObjects<ResourceSet> {

		@Override
		public ResourceSet getService() {
			ResourceSet rs = new ResourceSetImpl();
			rs.getResourceFactoryRegistry().getExtensionToFactoryMap()
					.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());
			rs.getPackageRegistry().put(NS, ServicesPackage.eINSTANCE);
			return rs;
		}

		@Override
		public void ungetService(ResourceSet service) {
			// nothing to release in a test
		}

		@Override
		public ServiceReference<ResourceSet> getServiceReference() {
			throw new UnsupportedOperationException("not needed for these tests");
		}
	}

	/** The service behind the contract. */
	public static final class Payments {

		@SuppressWarnings("unused")
		public double charge(double amount) {
			if (amount > 100) {
				throw new IllegalStateException("insufficient funds");
			}
			return 1000 - amount;
		}
	}

	/** What the dispatcher handed back, call by call. */
	private final List<CloudEventCodec.Message> sent = new ArrayList<>();

	private CompletionStage<Void> answered(CloudEventCodec.Message answer) {
		sent.add(answer);
		return CompletableFuture.completedFuture(null);
	}

	private final ResourceSetObjects resourceSets = new ResourceSetObjects();

	private MessagingFlavor payments() {
		Parameter amount = F.createParameter();
		amount.setName("amount");
		amount.setType("double");
		amount.setIndex(0);
		ServiceOperation charge = F.createServiceOperation();
		charge.setName("charge");
		charge.getParameters().add(amount);
		ServiceInterface contract = F.createServiceInterface();
		contract.setName("Payment");
		contract.getOperations().add(charge);

		MessagingFlavor flavor = F.createMessagingFlavor();
		flavor.setName("payments-mqtt");
		flavor.getBrokers().add("tcp://fake:1883");
		flavor.setChannel("ddsr/rpc/payments");
		MessagingOperationFlavor operationFlavor = F.createMessagingOperationFlavor();
		operationFlavor.setName("charge");
		operationFlavor.setOperation(charge);
		flavor.getOperationFlavors().add(operationFlavor);
		return flavor;
	}

	private MessagingOperationDispatcher dispatcher(MessagingFlavor flavor) {
		return new MessagingOperationDispatcher(flavor, Payments::new, "/provider/Payment", resourceSets);
	}

	private MessagingOperationDispatcher dispatcher(MessagingFlavor flavor, CallTracer tracer) {
		return new MessagingOperationDispatcher(flavor, Payments::new, "/provider/Payment", resourceSets,
				tracer);
	}

	/**
	 * A tracer that remembers what it was told. Enough to answer the one
	 * question this side owns: does the caller's context reach it.
	 */
	private static final class Watching implements CallTracer {

		private final List<String> served = new ArrayList<>();

		private String sawTraceparent;

		private String failure;

		private final Map<String, String> attributes = new LinkedHashMap<>();

		@Override
		public CallSpan calling(String operation, TraceCarrier outbound) {
			throw new AssertionError("a dispatcher serves, it does not call");
		}

		@Override
		public CallSpan serving(String operation, TraceCarrier inbound) {
			served.add(operation);
			sawTraceparent = inbound.get("traceparent");
			return new CallSpan() {

				@Override
				public CallSpan attribute(String name, String value) {
					attributes.put(name, value);
					return this;
				}

				@Override
				public void failed(Throwable error) {
					failure = String.valueOf(error.getMessage());
				}

				@Override
				public void close() {
					// nothing to close in a fake
				}
			};
		}
	}

	/** The same call, with a caller's trace context in the envelope. */
	private CloudEventCodec.Message tracedCall(MessagingFlavor flavor, String replyTo, double amount, String traceparent)
			throws Exception {
		ServiceOperation operation = ((MessagingOperationFlavor) flavor.getOperationFlavors().get(0))
				.getOperation();
		ServiceInvocation invocation = Invocations.invocation(operation, Map.of("amount", amount));
		ByteArrayOutputStream document = new ByteArrayOutputStream();
		XmiCodec.write(document, resourceSets, Invocations.roots(invocation));
		CloudEvent envelope = MessagingRoute.request("/consumer/probe", "charge", "application/xml", replyTo);
		envelope.getExtensions().put("traceparent", traceparent);
		return new CloudEventCodec.Message(envelope, document.toByteArray());
	}

	@Test
	void the_callers_trace_travels_in_the_envelope() throws Exception {
		MessagingFlavor flavor = payments();
		Watching watching = new Watching();

		dispatcher(flavor, watching).onRequest("ddsr/rpc/payments/charge", tracedCall(flavor, "ddsr/rpc/payments/charge/reply/11", 12.5,
						"00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01"), this::answered);

		assertThat(watching.served)
			.as("named by contract and operation, which is what a reader groups by")
			.containsExactly("Payment/charge");
		assertThat(watching.sawTraceparent)
			.as("MQTT 3 has no user properties, so the extensions are the only place it can ride")
			.isEqualTo("00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01");
		assertThat(sent)
			.as("and the call was served as it always was")
			.hasSize(1);
		assertThat(watching.attributes)
			.as("who called (#125) — over MQTT the envelope's source is where that travels")
			.containsEntry(ClientOrigin.ATTRIBUTE, "/consumer/probe");
	}

	@Test
	void a_failing_call_is_marked_on_the_span_as_well_as_answered() throws Exception {
		MessagingFlavor flavor = payments();
		Watching watching = new Watching();

		dispatcher(flavor, watching).onRequest("ddsr/rpc/payments/charge", call(flavor, "ddsr/rpc/payments/charge/reply/12", 500), this::answered);

		assertThat(watching.failure).contains("insufficient funds");
		assertThat(answerIn(sent.get(0)).getDiagnostic())
			.as("the consumer is still told, which is the answer that matters")
			.isNotNull();
	}

	/** A call, as a consumer would put it on the wire. */
	private CloudEventCodec.Message call(MessagingFlavor flavor, String replyTo, double amount) throws Exception {
		ServiceOperation operation = ((MessagingOperationFlavor) flavor.getOperationFlavors().get(0)).getOperation();
		ServiceInvocation invocation = Invocations.invocation(operation, Map.of("amount", amount));
		ByteArrayOutputStream document = new ByteArrayOutputStream();
		XmiCodec.write(document, resourceSets, Invocations.roots(invocation));
		CloudEvent envelope = MessagingRoute.request("/consumer/probe", "charge", "application/xml", replyTo);
		return new CloudEventCodec.Message(envelope, document.toByteArray());
	}

	private ServiceInvocationResult answerIn(CloudEventCodec.Message message) throws Exception {
		assertThat(message.attributes().getType()).isEqualTo(CloudEvents.TYPE_INVOKE_REPLY);
		return resultIn(message);
	}

	/** The result a message carries, whatever kind of message it is. */
	private ServiceInvocationResult resultIn(CloudEventCodec.Message message) throws Exception {
		XmiBundle bundle = XmiCodec.readBundle(new ByteArrayInputStream(message.data()), resourceSets);
		for (EObject root : bundle.roots()) {
			if (root instanceof ServiceInvocationResult result) {
				return result;
			}
		}
		throw new AssertionError("the answer carried no ServiceInvocationResult");
	}

	@Test
	void a_call_is_answered_on_the_way_back_it_came_with() throws Exception {
		MessagingFlavor flavor = payments();
		MessagingOperationDispatcher dispatcher = dispatcher(flavor);

		assertThat(dispatcher.channels()).containsExactly("ddsr/rpc/payments/charge");
		assertThat(dispatcher.qosFor("ddsr/rpc/payments/charge")).isEqualTo(1);

		dispatcher.onRequest("ddsr/rpc/payments/charge", call(flavor, "ddsr/rpc/payments/charge/reply/7", 12.5), this::answered);

		assertThat(sent)
			.as("handed to the way back the connection supplied — where that leads is the connection's")
			.hasSize(1);
		assertThat(Invocations.valueOf(answerIn(sent.get(0)))).isEqualTo(987.5);
	}

	@Test
	void the_answer_names_the_call_it_answers() throws Exception {
		MessagingFlavor flavor = payments();
		CloudEventCodec.Message request = call(flavor, "ddsr/rpc/payments/charge/reply/9", 1);
		String requestId = request.attributes().getEventId();

		dispatcher(flavor).onRequest("ddsr/rpc/payments/charge", request, this::answered);

		CloudEvent answer = sent.get(0).attributes();
		assertThat(MessagingRoute.correlationOf(answer)).isEqualTo(requestId);
		assertThat(answer.getEventId())
			.as("an event of its own, not the request handed back")
			.isNotEqualTo(requestId);
	}

	@Test
	void a_failing_service_answers_with_a_diagnostic_rather_than_silence() throws Exception {
		MessagingFlavor flavor = payments();

		dispatcher(flavor).onRequest("ddsr/rpc/payments/charge", call(flavor, "ddsr/rpc/payments/charge/reply/3", 500), this::answered);

		ServiceInvocationResult answer = answerIn(sent.get(0));
		assertThat(answer.getDiagnostic()).isNotNull();
		assertThat(answer.getDiagnostic().getMessage())
			.as("the reason is for the provider's log")
			.contains("failed at the provider").doesNotContain("insufficient funds");
		assertThat(Invocations.valueOf(answer))
			.as("a failure has no value and must not read as one")
			.isNull();
	}

	/** What a provider throws for the contract's 'InsufficientFunds'. */
	public static final class InsufficientFundsException extends RuntimeException {
		private static final long serialVersionUID = 1L;

		public InsufficientFundsException(String message) {
			super(message);
		}
	}

	/** Raises the declared error by throwing it. */
	public static final class ThrowingPayments {

		@SuppressWarnings("unused")
		public double charge(double amount) {
			throw new InsufficientFundsException("only 3.50 left");
		}
	}

	/** Raises the declared error the other way: a failing Diagnostic as the result. */
	public static final class ReportingPayments {

		@SuppressWarnings("unused")
		public Object charge(double amount) {
			Diagnostic refused = F.createDiagnostic();
			refused.setSeverity(DiagnosticSeverity.ERROR);
			refused.setCode(402);
			refused.setMessage("only 3.50 left");
			return refused;
		}
	}

	/** The payments contract, with 'InsufficientFunds' (code 402) declared on charge. */
	private MessagingFlavor paymentsDeclaringInsufficientFunds() {
		MessagingFlavor flavor = payments();
		ServiceOperation charge = ((MessagingOperationFlavor) flavor.getOperationFlavors().get(0)).getOperation();
		ServiceException declared = F.createServiceException();
		declared.setName("InsufficientFunds");
		declared.setType("payment.InsufficientFunds");
		IntProperty code = F.createIntProperty();
		code.setName("code");
		code.setValue(402);
		declared.getProperties().add(code);
		((ServiceInterface) charge.eContainer()).getExceptions().add(declared);
		charge.getExceptions().add(declared);
		return flavor;
	}

	@Test
	void a_failure_the_deployment_names_keeps_its_message() throws Exception {
		MessagingFlavor flavor = payments();

		new MessagingOperationDispatcher(flavor, ThrowingPayments::new, "/provider/Payment", resourceSets,
				CallTracer.NONE, 0, () -> null, Set.of(InsufficientFundsException.class.getName()))
				.onRequest("ddsr/rpc/payments/charge", call(flavor, "ddsr/rpc/payments/charge/reply/4", 5), this::answered);

		Diagnostic diagnostic = answerIn(sent.get(0)).getDiagnostic();
		assertThat(diagnostic.getMessage()).isEqualTo("only 3.50 left");
		assertThat(diagnostic.getCode()).as("it is still no error of the contract").isZero();
	}

	/**
	 * Over a messaging broker a declared error is its code and nothing
	 * else (#185): there is no status to bind it to, and the answer
	 * carries the Diagnostic anyway.
	 */
	@Test
	void a_declared_error_that_is_thrown_travels_under_its_code() throws Exception {
		MessagingFlavor flavor = paymentsDeclaringInsufficientFunds();

		new MessagingOperationDispatcher(flavor, ThrowingPayments::new, "/provider/Payment", resourceSets)
				.onRequest("ddsr/rpc/payments/charge", call(flavor, "ddsr/rpc/payments/charge/reply/4", 5), this::answered);

		Diagnostic diagnostic = answerIn(sent.get(0)).getDiagnostic();
		assertThat(diagnostic.getCode()).isEqualTo(402);
		assertThat(diagnostic.getMessage())
			.as("the provider's words, not the name of its exception class")
			.isEqualTo("only 3.50 left");
	}

	@Test
	void a_service_that_answers_by_name_is_called_by_name() throws Exception {
		MessagingFlavor flavor = paymentsDeclaringInsufficientFunds();
		OperationHandler handler = (operation, arguments) -> {
			if ((Double) arguments.get("amount") > 10) {
				throw new DeclaredFailure(402, null, "only 10 left");
			}
			return operation + ":" + arguments.get("amount");
		};

		new MessagingOperationDispatcher(flavor, () -> handler, "/provider/Payment", resourceSets)
				.onRequest("ddsr/rpc/payments/charge", call(flavor, "ddsr/rpc/payments/charge/reply/6", 5), this::answered);
		new MessagingOperationDispatcher(flavor, () -> handler, "/provider/Payment", resourceSets)
				.onRequest("ddsr/rpc/payments/charge", call(flavor, "ddsr/rpc/payments/charge/reply/7", 50), this::answered);

		assertThat(Invocations.valueOf(answerIn(sent.get(0)))).isEqualTo("charge:5.0");
		assertThat(answerIn(sent.get(1)).getDiagnostic().getCode())
				.as("a DeclaredFailure travels under the code it says (#301)").isEqualTo(402);
	}

	@Test
	void a_failure_returned_as_a_diagnostic_is_the_answers_diagnostic_and_not_its_value() throws Exception {
		MessagingFlavor flavor = paymentsDeclaringInsufficientFunds();

		new MessagingOperationDispatcher(flavor, ReportingPayments::new, "/provider/Payment", resourceSets)
				.onRequest("ddsr/rpc/payments/charge", call(flavor, "ddsr/rpc/payments/charge/reply/5", 5), this::answered);

		ServiceInvocationResult answer = answerIn(sent.get(0));
		assertThat(answer.getDiagnostic()).isNotNull();
		assertThat(answer.getDiagnostic().getCode()).isEqualTo(402);
		assertThat(answer.getValue())
			.as("a failure must not read as a successful call that returned a Diagnostic")
			.isNull();
	}

	@Test
	void an_error_the_contract_does_not_declare_has_no_code() throws Exception {
		MessagingFlavor flavor = paymentsDeclaringInsufficientFunds();

		dispatcher(flavor).onRequest("ddsr/rpc/payments/charge", call(flavor, "ddsr/rpc/payments/charge/reply/6", 500), this::answered);

		assertThat(answerIn(sent.get(0)).getDiagnostic().getCode())
			.as("IllegalStateException is nothing the contract announced")
			.isZero();
	}

	/** Answers later, when the test says so (osgi.async). */
	public static final class LaterPayments {

		static final CompletableFuture<Double> PENDING = new CompletableFuture<>();

		@SuppressWarnings("unused")
		public CompletableFuture<Double> charge(double amount) {
			return PENDING.thenApply(left -> left - amount);
		}
	}

	/**
	 * A service that answers later does not hold the subscription's
	 * thread: the dispatch returns, and the answer goes out when there
	 * is one. That is the point of a Promise over a messaging broker —
	 * a slow call no longer holds up every call behind it.
	 */
	@Test
	void a_service_that_answers_later_is_answered_when_it_has_an_answer() throws Exception {
		MessagingFlavor flavor = payments();

		new MessagingOperationDispatcher(flavor, LaterPayments::new, "/provider/Payment", resourceSets)
				.onRequest("ddsr/rpc/payments/charge", call(flavor, "ddsr/rpc/payments/charge/reply/8", 12.5), this::answered);

		assertThat(sent).as("the dispatch came back without an answer, and without waiting for one").isEmpty();
		LaterPayments.PENDING.complete(1000.0);

		assertThat(sent).hasSize(1);
		assertThat(Invocations.valueOf(answerIn(sent.get(0)))).isEqualTo(987.5);
	}

	/** Fails later, with the error the contract declares. */
	public static final class LaterRefusingPayments {

		@SuppressWarnings("unused")
		public CompletableFuture<Double> charge(double amount) {
			return CompletableFuture.failedFuture(new InsufficientFundsException("only 3.50 left"));
		}
	}

	@Test
	void a_holder_that_fails_is_the_error_a_throw_would_have_been() throws Exception {
		MessagingFlavor flavor = paymentsDeclaringInsufficientFunds();

		new MessagingOperationDispatcher(flavor, LaterRefusingPayments::new, "/provider/Payment", resourceSets)
				.onRequest("ddsr/rpc/payments/charge", call(flavor, "ddsr/rpc/payments/charge/reply/9", 5), this::answered);

		Diagnostic diagnostic = answerIn(sent.get(0)).getDiagnostic();
		assertThat(diagnostic.getCode()).as("the declared error, under its code").isEqualTo(402);
		assertThat(diagnostic.getMessage()).isEqualTo("only 3.50 left");
	}

	/** Answers with a stream of three values (Delivery.STREAM). */
	public static final class StreamingPayments {

		@SuppressWarnings("unused")
		public Flow.Publisher<Double> charge(double amount) {
			return subscriber -> {
				SubmissionPublisher<Double> values = new SubmissionPublisher<>(Runnable::run, 8);
				values.subscribe(subscriber);
				values.submit(amount);
				values.submit(amount * 2);
				values.submit(amount * 3);
				values.close();
			};
		}
	}

	/** Takes what a session would send, all of it, and asserts that it ended normally. */
	private static List<CloudEventCodec.Message> sessionOf(Flow.Publisher<CloudEventCodec.Message> answers)
			throws Exception {
		List<CloudEventCodec.Message> taken = new CopyOnWriteArrayList<>();
		assertThat(endOf(answers, taken)).as("a session's stream ends normally").isNull();
		return taken;
	}

	/** Takes what a session would send into the list given, and returns how it ended. */
	private static Throwable endOf(Flow.Publisher<CloudEventCodec.Message> answers,
			List<CloudEventCodec.Message> taken) throws Exception {
		CompletableFuture<Throwable> ended = new CompletableFuture<>();
		answers.subscribe(new Flow.Subscriber<>() {
			@Override
			public void onSubscribe(Flow.Subscription subscription) {
				subscription.request(Long.MAX_VALUE);
			}

			@Override
			public void onNext(CloudEventCodec.Message answer) {
				taken.add(answer);
			}

			@Override
			public void onError(Throwable failure) {
				ended.complete(failure);
			}

			@Override
			public void onComplete() {
				ended.complete(null);
			}
		});
		return ended.get(5, TimeUnit.SECONDS);
	}

	/**
	 * A stream travels in a session: one message per value, each a result
	 * in the flavor's encoding, and the session ends when the stream does.
	 */
	@Test
	void a_stream_is_answered_value_by_value_in_a_session() throws Exception {
		MessagingFlavor flavor = payments();
		CloudEventCodec.Message request = call(flavor, null, 2);

		List<CloudEventCodec.Message> answers = sessionOf(
				new MessagingOperationDispatcher(flavor, StreamingPayments::new, "/provider/Payment", resourceSets)
						.onSession("ddsr/rpc/payments/charge", request));

		assertThat(answers).extracting(message -> Invocations.valueOf(answerIn(message)))
				.containsExactly(2.0, 4.0, 6.0);
	}

	/** A sensor whose readings every receiver shares (Delivery.BROADCAST); counts how often it is asked. */
	public static final class Sensor {

		static final AtomicInteger asked = new AtomicInteger();

		public Flow.Publisher<Double> readings() {
			asked.incrementAndGet();
			return subscriber -> {
				SubmissionPublisher<Double> values = new SubmissionPublisher<>(Runnable::run, 8);
				values.subscribe(subscriber);
				values.submit(1.5);
				values.submit(2.5);
				values.close();
			};
		}

		public Flow.Publisher<Double> broken() {
			return Flows.failed(new IllegalStateException("the sensor is gone"));
		}
	}

	private MessagingFlavor sensor(String operationName) {
		Parameter result = F.createParameter();
		result.setName("result");
		result.setType("double");
		result.setUpperBound(-1);
		result.setDelivery(Delivery.BROADCAST);
		ServiceOperation readings = F.createServiceOperation();
		readings.setName(operationName);
		readings.setReturnValue(result);
		ServiceInterface contract = F.createServiceInterface();
		contract.setName("Sensor");
		contract.getOperations().add(readings);
		MessagingFlavor flavor = F.createMessagingFlavor();
		flavor.setName("sensor-mqtt");
		flavor.getBrokers().add("tcp://fake:1883");
		flavor.setChannel("ddsr/rpc/sensor");
		MessagingOperationFlavor operationFlavor = F.createMessagingOperationFlavor();
		operationFlavor.setName(operationName);
		operationFlavor.setOperation(readings);
		flavor.getOperationFlavors().add(operationFlavor);
		return flavor;
	}

	/** A broadcast is not called: the service is asked once, and every value is a message for the channel. */
	@Test
	void a_broadcast_is_every_value_of_one_call_as_a_message_for_the_channel() throws Exception {
		MessagingOperationDispatcher dispatcher = new MessagingOperationDispatcher(sensor("readings"), Sensor::new,
				"/provider/Sensor", resourceSets);
		assertThat(dispatcher.broadcasts("ddsr/rpc/sensor/readings")).isTrue();
		assertThat(dispatcher.streams("ddsr/rpc/sensor/readings")).isFalse();
		int before = Sensor.asked.get();

		List<CloudEventCodec.Message> messages = sessionOf(dispatcher.broadcast("ddsr/rpc/sensor/readings"));

		assertThat(Sensor.asked.get() - before).isEqualTo(1);
		assertThat(messages).extracting(message -> message.attributes().getType())
				.containsOnly(CloudEvents.TYPE_BROADCAST);
		assertThat(messages).extracting(message -> Invocations.valueOf(resultIn(message))).containsExactly(1.5, 2.5);
		assertThat(dispatcher.broadcastEnd().attributes().getType()).isEqualTo(CloudEvents.TYPE_BROADCAST_END);
	}

	/** A broadcast that fails ends with the message that says why, for every receiver. */
	@Test
	void a_broadcast_that_fails_ends_with_the_diagnostic() throws Exception {
		MessagingOperationDispatcher dispatcher = new MessagingOperationDispatcher(sensor("broken"), Sensor::new,
				"/provider/Sensor", resourceSets);

		Throwable ended = endOf(dispatcher.broadcast("ddsr/rpc/sensor/broken"), new CopyOnWriteArrayList<>());

		assertThat(ended).isInstanceOf(MessagingOperationDispatcher.BroadcastFailed.class);
		CloudEventCodec.Message last = ((MessagingOperationDispatcher.BroadcastFailed) ended).last();
		assertThat(last.attributes().getType()).isEqualTo(CloudEvents.TYPE_BROADCAST);
		assertThat(resultIn(last).getDiagnostic().getMessage())
			.contains("failed at the provider").doesNotContain("the sensor is gone");
	}

	/** Fails after one value, with the error the contract declares. */
	public static final class BreakingPayments {

		@SuppressWarnings("unused")
		public Flow.Publisher<Double> charge(double amount) {
			return subscriber -> {
				SubmissionPublisher<Double> values = new SubmissionPublisher<>(Runnable::run, 8);
				values.subscribe(subscriber);
				values.submit(amount);
				values.closeExceptionally(new InsufficientFundsException("only 3.50 left"));
			};
		}
	}

	/**
	 * A failure ends the session with a reason of the application
	 * (org.gecko.messaging#32): its last message holds the Diagnostic a
	 * single answer would carry, and the reason says which declared error.
	 */
	@Test
	void a_stream_that_fails_ends_with_the_error_a_single_answer_would_carry() throws Exception {
		MessagingFlavor flavor = paymentsDeclaringInsufficientFunds();
		List<CloudEventCodec.Message> answers = new CopyOnWriteArrayList<>();

		Throwable ended = endOf(
				new MessagingOperationDispatcher(flavor, BreakingPayments::new, "/provider/Payment", resourceSets)
						.onSession("ddsr/rpc/payments/charge", call(flavor, null, 5)), answers);

		assertThat(answers).hasSize(1);
		assertThat(Invocations.valueOf(answerIn(answers.get(0)))).isEqualTo(5.0);
		assertThat(ended).isInstanceOf(MessagingLink.SessionEnd.class);
		MessagingLink.SessionEnd end = (MessagingLink.SessionEnd) ended;
		assertThat(end.reason()).isEqualTo("declared:402");
		assertThat(answerIn(end.last()).getDiagnostic().getCode())
				.as("the declared error, under its code — as in a single answer").isEqualTo(402);
		assertThat(answerIn(end.last()).getDiagnostic().getMessage()).isEqualTo("only 3.50 left");
	}

	/** Never ends by itself, and says when it was told to stop. */
	public static final class EndlessPayments {

		static final CompletableFuture<Void> STOPPED = new CompletableFuture<>();

		@SuppressWarnings("unused")
		public Flow.Publisher<Double> charge(double amount) {
			return subscriber -> subscriber.onSubscribe(new Flow.Subscription() {
				@Override
				public void request(long n) {
					subscriber.onNext(amount);
				}

				@Override
				public void cancel() {
					STOPPED.complete(null);
				}
			});
		}
	}

	/** A session that ends first — the caller closed it — stops the service's stream. */
	@Test
	void a_session_that_ends_stops_the_services_stream() throws Exception {
		MessagingFlavor flavor = payments();
		Flow.Publisher<CloudEventCodec.Message> answers = new MessagingOperationDispatcher(flavor,
				EndlessPayments::new, "/provider/Payment", resourceSets)
				.onSession("ddsr/rpc/payments/charge", call(flavor, null, 1));
		List<CloudEventCodec.Message> taken = new CopyOnWriteArrayList<>();
		answers.subscribe(new Flow.Subscriber<>() {
			private Flow.Subscription subscription;

			@Override
			public void onSubscribe(Flow.Subscription subscription) {
				this.subscription = subscription;
				subscription.request(1);
			}

			@Override
			public void onNext(CloudEventCodec.Message answer) {
				taken.add(answer);
				if (taken.size() < 3) {
					subscription.request(1);
				} else {
					subscription.cancel();
				}
			}

			@Override
			public void onError(Throwable failure) {
			}

			@Override
			public void onComplete() {
			}
		});

		EndlessPayments.STOPPED.get(5, TimeUnit.SECONDS);
		assertThat(taken).hasSize(3);
	}

	@Test
	void a_stream_is_served_in_sessions_only_where_the_contract_says_so() {
		MessagingFlavor flavor = payments();
		MessagingOperationDispatcher dispatcher = dispatcher(flavor);
		assertThat(dispatcher.streams("ddsr/rpc/payments/charge")).isFalse();

		ServiceOperation charge = flavor.getOperationFlavors().get(0).getOperation();
		Parameter returned = ServicesFactory.eINSTANCE.createParameter();
		returned.setName("result");
		returned.setType("double");
		charge.setReturnValue(returned);
		returned.setUpperBound(-1);
		returned.setDelivery(Delivery.STREAM);
		assertThat(dispatcher(flavor).streams("ddsr/rpc/payments/charge")).isTrue();
	}

	@Test
	void a_message_that_is_not_a_call_is_dropped() {
		MessagingFlavor flavor = payments();
		CloudEventCodec.Message foreign = new CloudEventCodec.Message(
				CloudEvents.newEnvelope("com.example.something.happened", "/elsewhere", "application/xml"),
				"<x/>".getBytes(StandardCharsets.UTF_8));
		CloudEventCodec.Message empty = new CloudEventCodec.Message(
				CloudEvents.newEnvelope(CloudEvents.TYPE_INVOKE, "/consumer/probe", "application/xml"), null);

		dispatcher(flavor).onRequest("ddsr/rpc/payments/charge", foreign, this::answered);
		dispatcher(flavor).onRequest("ddsr/rpc/payments/charge", empty, this::answered);

		assertThat(sent)
			.as("there is nothing to answer to, and a subscription must survive it")
			.isEmpty();
	}

	@Test
	void a_service_that_is_not_there_is_an_answer_too() throws Exception {
		MessagingFlavor flavor = payments();
		MessagingOperationDispatcher dispatcher = new MessagingOperationDispatcher(flavor, () -> null,
				"/provider/Payment", resourceSets);

		dispatcher.onRequest("ddsr/rpc/payments/charge", call(flavor, "r/1", 1), this::answered);

		assertThat(answerIn(sent.get(0)).getDiagnostic().getMessage())
			.contains("no service implements this contract");
	}

	@Test
	void a_way_back_that_fails_does_not_escape() throws Exception {
		MessagingFlavor flavor = payments();

		// The subscription is shared by every caller of the operation:
		// one answer that cannot be sent must not end it.
		dispatcher(flavor).onRequest("ddsr/rpc/payments/charge", call(flavor, "r/1", 1), answer -> {
			throw new IllegalStateException("the request named no reply address");
		});
	}

	@Test
	void an_answer_that_fails_later_is_not_followed_by_another() throws Exception {
		CompletableFuture<Void> handing = new CompletableFuture<>();
		MessagingFlavor flavor = payments();

		// Whether it arrived nobody knows; the caller must not get two.
		dispatcher(flavor).onRequest("ddsr/rpc/payments/charge", call(flavor, "r/1", 1), answer -> {
			sent.add(answer);
			return handing;
		});
		handing.completeExceptionally(new IllegalStateException("connection lost"));

		assertThat(sent).hasSize(1);
	}

	@Test
	void an_answer_refused_on_the_spot_is_followed_by_the_reason() throws Exception {
		MessagingFlavor flavor = payments();

		dispatcher(flavor).onRequest("ddsr/rpc/payments/charge", call(flavor, "r/1", 1), answer -> {
			sent.add(answer);
			return sent.size() == 1 ? CompletableFuture.failedFuture(new IllegalStateException("too large"))
					: CompletableFuture.completedFuture(null);
		});

		assertThat(sent).hasSize(2);
		assertThat(answerIn(sent.get(1)).getDiagnostic().getMessage()).contains("too large");
	}

	@Test
	void an_answer_goes_only_where_the_flavor_names_a_place_for_it() throws Exception {
		MessagingFlavor flavor = payments();
		flavor.setReplyChannel("ddsr/res");
		AtomicInteger asked = new AtomicInteger();
		MessagingOperationDispatcher dispatcher = new MessagingOperationDispatcher(flavor, () -> {
			asked.incrementAndGet();
			return new Payments();
		}, "/provider/Payment", resourceSets);

		dispatcher.onRequest("ddsr/rpc/payments/charge", call(flavor, "plant/valve", 1), this::answered);
		dispatcher.onRequest("ddsr/rpc/payments/charge", call(flavor, "ddsr/resolute/x", 1), this::answered);
		assertThat(sent).isEmpty();
		assertThat(asked).as("nor is it carried out").hasValue(0);

		dispatcher.onRequest("ddsr/rpc/payments/charge", call(flavor, "ddsr/res/me/1", 1), this::answered);
		assertThat(sent).hasSize(1);
	}

	@Test
	void whoever_may_not_call_does_not_get_its_document_read() throws Exception {
		MessagingFlavor flavor = guardedPayments();
		CloudEventCodec.Message unreadable = new CloudEventCodec.Message(
				MessagingRoute.request("/consumer/probe", "charge", "application/xml", "r/1"),
				"no document".getBytes(StandardCharsets.UTF_8));

		guarded(flavor, VERIFIER).onRequest("ddsr/rpc/payments/charge", unreadable, this::answered);

		assertThat(answerIn(sent.get(0)).getDiagnostic().getCode()).isEqualTo(401);
	}

	@Test
	void an_amqp_flavor_is_dispatched_by_its_routing_key_and_nothing_else_differs() throws Exception {
		MessagingFlavor mqtt = payments();
		ServiceOperation charge = ((MessagingOperationFlavor) mqtt.getOperationFlavors().get(0)).getOperation();
		MessagingFlavor flavor = F.createMessagingFlavor();
		flavor.setName("payments-amqp");
		flavor.setKind(FlavorKind.AMQP);
		flavor.getBrokers().add("amqp://fake:5672");
		flavor.setChannel("ddsr.rpc.payments");
		MessagingOperationFlavor operationFlavor = F.createMessagingOperationFlavor();
		operationFlavor.setName("charge");
		operationFlavor.setOperation(charge);
		flavor.getOperationFlavors().add(operationFlavor);
		MessagingOperationDispatcher dispatcher = new MessagingOperationDispatcher(flavor, Payments::new,
				"/provider/Payment", resourceSets);

		assertThat(dispatcher.channels()).containsExactly("ddsr.rpc.payments.charge");

		dispatcher.onRequest("ddsr.rpc.payments.charge", call(mqtt, null, 10.0), this::answered);

		assertThat(Invocations.valueOf(answerIn(sent.get(0)))).isEqualTo(990.0);
		assertThat(sent.get(0).attributes().getDataschema())
			.as("the answer says what schema its document adheres to")
			.isEqualTo(ServicesPackage.eNS_URI);
	}

	@Test
	void a_topic_this_contract_does_not_answer_on_is_ignored() throws Exception {
		MessagingFlavor flavor = payments();

		dispatcher(flavor).onRequest("ddsr/rpc/payments/refund", call(flavor, "ddsr/rpc/payments/charge/reply/1", 1), this::answered);

		assertThat(sent).isEmpty();
	}

	// --- #345: who calls, checked per call when the flavor names a bearer scheme ---

	/** The payments flavor with a bearer scheme, and 'charge' asking for the role payment-writer. */
	private MessagingFlavor guardedPayments() {
		MessagingFlavor flavor = payments();
		BearerTokenScheme bearer = F.createBearerTokenScheme();
		bearer.setName("bearer");
		bearer.setIssuer("http://idp/realms/fennec");
		flavor.getSecuritySchemes().add(bearer);
		SecurityRequirement writer = F.createSecurityRequirement();
		writer.setAuthenticated(true);
		writer.getScopes().add("payment-writer");
		flavor.getOperationFlavors().get(0).getOperation().setSecurity(writer);
		return flavor;
	}

	/** Takes "<subject>:<scope>,<scope>" as a token; "bad" does not verify. */
	private static final TokenVerifier VERIFIER = token -> {
		if ("bad".equals(token)) {
			throw new IllegalArgumentException("signature does not verify");
		}
		String[] parts = token.split(":", 2);
		Principal principal = F.createPrincipal();
		principal.setSubject(parts[0]);
		if (parts.length > 1) {
			principal.getScopes().addAll(List.of(parts[1].split(",")));
		}
		return principal;
	};

	/** The principal the service saw on its last call. */
	public static final class WatchedPayments {

		static volatile Principal seen;

		public double charge(double amount) {
			seen = CallPrincipal.current();
			return 1000 - amount;
		}
	}

	private MessagingOperationDispatcher guarded(MessagingFlavor flavor, TokenVerifier verifier) {
		return new MessagingOperationDispatcher(flavor, WatchedPayments::new, "/provider/Payment", resourceSets,
				CallTracer.NONE, 0, () -> verifier);
	}

	private CloudEventCodec.Message callWith(MessagingFlavor flavor, String token) throws Exception {
		CloudEventCodec.Message call = call(flavor, "ddsr/rpc/payments/charge/reply/1", 10);
		if (token != null) {
			call.attributes().getExtensions().put(CloudEvents.EXTENSION_BEARER_TOKEN, token);
		}
		return call;
	}

	@Test
	void a_call_without_a_token_is_refused_with_401() throws Exception {
		MessagingFlavor flavor = guardedPayments();
		WatchedPayments.seen = null;

		guarded(flavor, VERIFIER).onRequest("ddsr/rpc/payments/charge", callWith(flavor, null), this::answered);

		Diagnostic refused = answerIn(sent.get(0)).getDiagnostic();
		assertThat(refused.getCode()).isEqualTo(401);
		assertThat(WatchedPayments.seen).as("the service is never asked").isNull();
	}

	@Test
	void a_caller_without_the_role_is_refused_with_403_naming_it() throws Exception {
		MessagingFlavor flavor = guardedPayments();

		guarded(flavor, VERIFIER).onRequest("ddsr/rpc/payments/charge", callWith(flavor, "shop:payment-reader"),
				this::answered);

		Diagnostic refused = answerIn(sent.get(0)).getDiagnostic();
		assertThat(refused.getCode()).isEqualTo(403);
		assertThat(refused.getMessage()).isEqualTo("charge needs payment-writer");
	}

	@Test
	void a_caller_with_the_role_is_served_as_itself() throws Exception {
		MessagingFlavor flavor = guardedPayments();

		guarded(flavor, VERIFIER).onRequest("ddsr/rpc/payments/charge", callWith(flavor, "shop:payment-writer"),
				this::answered);

		assertThat(Invocations.valueOf(answerIn(sent.get(0)))).isEqualTo(990.0);
		assertThat(WatchedPayments.seen.getSubject()).isEqualTo("shop");
		assertThat(CallPrincipal.current()).as("unbound after the call").isNull();
	}

	@Test
	void a_token_that_does_not_verify_is_401_and_says_nothing_of_why() throws Exception {
		MessagingFlavor flavor = guardedPayments();

		guarded(flavor, VERIFIER).onRequest("ddsr/rpc/payments/charge", callWith(flavor, "bad"), this::answered);

		Diagnostic refused = answerIn(sent.get(0)).getDiagnostic();
		assertThat(refused.getCode()).isEqualTo(401);
		assertThat(refused.getMessage()).doesNotContain("signature");
	}

	@Test
	void a_token_that_cannot_be_judged_now_is_503() throws Exception {
		MessagingFlavor flavor = guardedPayments();

		guarded(flavor, token -> {
			throw new IllegalStateException("Connection refused");
		}).onRequest("ddsr/rpc/payments/charge", callWith(flavor, "shop:payment-writer"), this::answered);

		Diagnostic refused = answerIn(sent.get(0)).getDiagnostic();
		assertThat(refused.getCode()).isEqualTo(503);
		assertThat(refused.getMessage()).isEqualTo("charge cannot verify its callers right now");
	}

	@Test
	void without_a_verifier_a_token_is_refused_rather_than_trusted() throws Exception {
		MessagingFlavor flavor = guardedPayments();

		guarded(flavor, null).onRequest("ddsr/rpc/payments/charge", callWith(flavor, "shop:payment-writer"),
				this::answered);

		assertThat(answerIn(sent.get(0)).getDiagnostic().getCode()).isEqualTo(401);
	}

	@Test
	void without_a_bearer_scheme_the_connection_is_trusted_as_before() throws Exception {
		MessagingFlavor flavor = payments();

		guarded(flavor, null).onRequest("ddsr/rpc/payments/charge", callWith(flavor, null), this::answered);

		assertThat(Invocations.valueOf(answerIn(sent.get(0)))).isEqualTo(990.0);
	}

	@Test
	void a_refused_session_ends_with_the_refusal_as_its_last_message() throws Exception {
		MessagingFlavor flavor = guardedPayments();
		List<CloudEventCodec.Message> taken = new CopyOnWriteArrayList<>();

		Throwable end = endOf(new MessagingOperationDispatcher(flavor, StreamingPayments::new, "/provider/Payment",
				resourceSets, CallTracer.NONE, 0, () -> VERIFIER)
				.onSession("ddsr/rpc/payments/charge", callWith(flavor, "shop:payment-reader")), taken);

		assertThat(end).isInstanceOf(MessagingLink.SessionEnd.class);
		MessagingLink.SessionEnd last = (MessagingLink.SessionEnd) end;
		assertThat(answerIn(last.last()).getDiagnostic().getCode()).isEqualTo(403);
	}

	/** One call of an operation with one argument, and the result that came back. */
	private ServiceInvocationResult called(ServiceOperation operation, Object argument, OperationHandler service)
			throws Exception {
		MessagingFlavor flavor = payments();
		((MessagingOperationFlavor) flavor.getOperationFlavors().get(0)).setOperation(operation);
		Map<String, Object> arguments = new HashMap<>();
		if (argument != null) {
			arguments.put(operation.getParameters().get(0).getName(), argument);
		}
		ByteArrayOutputStream document = new ByteArrayOutputStream();
		XmiCodec.write(document, resourceSets, Invocations.roots(Invocations.invocation(operation, arguments)));
		new MessagingOperationDispatcher(flavor, () -> service, "/provider/Payment", resourceSets)
				.onRequest("ddsr/rpc/payments/charge", new CloudEventCodec.Message(MessagingRoute.request(
						"/consumer/probe", "charge", "application/xml", "reply"), document.toByteArray()), this::answered);
		return (ServiceInvocationResult) XmiCodec
				.readBundle(new ByteArrayInputStream(sent.get(sent.size() - 1).data()), resourceSets).roots().get(0);
	}

	private static ServiceOperation operationOf(String type, int upperBound) {
		Parameter in = F.createParameter();
		in.setName("in");
		in.setType(type);
		in.setUpperBound(upperBound);
		Parameter out = F.createParameter();
		out.setName("result");
		out.setType(type);
		out.setUpperBound(upperBound);
		ServiceOperation operation = F.createServiceOperation();
		operation.setName("charge");
		operation.getParameters().add(in);
		operation.setReturnValue(out);
		return operation;
	}

	@Test
	void bytes_go_in_and_come_out() throws Exception {
		ServiceOperation turned = operationOf("byte", -1);
		OperationHandler same = (name, arguments) -> arguments.get("in");

		assertThat(Invocations.valueOf(called(turned, new byte[] { 1, -1 }, same)))
				.isEqualTo(List.of((byte) 1, (byte) -1));
		assertThat(Invocations.valueOf(called(turned, new byte[0], same))).isEqualTo(List.of());
		ServiceInvocationResult none = called(turned, null, same);
		assertThat(none.getDiagnostic()).isNull();
		assertThat(none.getValue()).isNull();
	}

	@Test
	void an_argument_left_out_has_its_default() throws Exception {
		ServiceOperation times = operationOf("int", 1);
		times.getParameters().get(0).setDefaultValue("3");

		assertThat(Invocations.valueOf(called(times, null, (name, arguments) -> arguments.get("in")))).isEqualTo(3);
	}

	@Test
	void what_an_answer_refers_to_travels_with_it() throws Exception {
		ServiceInterface contract = F.createServiceInterface();
		contract.setName("Referred");
		ServiceImplementation answer = F.createServiceImplementation();
		answer.getServiceInterfaces().add(contract);

		Object read = Invocations.valueOf(called(operationOf(null, 1), null, (name, arguments) -> answer));

		assertThat(((ServiceImplementation) read).getServiceInterfaces().get(0).getName()).isEqualTo("Referred");
		assertThat(answer.eContainer()).isNull();
	}
}
