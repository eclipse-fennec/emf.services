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
package org.eclipse.fennec.services.client.messaging.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.services.Delivery;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.MessagingFlavor;
import org.eclipse.fennec.services.MessagingOperationFlavor;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.client.ServiceLocator;
import org.eclipse.fennec.services.client.messaging.internal.MessagingServiceInvoker.Config;
import org.eclipse.fennec.services.cloudevents.CloudEventCodec;
import org.eclipse.fennec.services.cloudevents.CloudEvents;
import org.eclipse.fennec.services.common.TokenSupplier;
import org.eclipse.fennec.services.invocation.Invocations;
import org.eclipse.fennec.services.messaging.LinkSettings;
import org.eclipse.fennec.services.messaging.MessagingLink;
import org.eclipse.fennec.services.messaging.MessagingLink.NotSentException;
import org.eclipse.fennec.services.runtime.LinkDTO;
import org.eclipse.fennec.services.runtime.LinkState;
import org.eclipse.fennec.services.xmi.codec.XmiCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.service.component.ComponentServiceObjects;

import io.cloudevents.model.ce.CloudEvent;

/** What a call over a messaging broker waits for, shows and reports. */
@Timeout(30)
class MessagingServiceInvokerTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	private static final String BROKER = "tcp://here.test:1883";

	private final BundleContext context = mock(BundleContext.class);

	private final Config config = mock(Config.class, call -> call.getMethod().getDefaultValue());

	private final Map<String, MessagingLink> links = new ConcurrentHashMap<>();

	private final List<LinkSettings> opened = new CopyOnWriteArrayList<>();

	private final ComponentServiceObjects<ResourceSet> resourceSets = resourceSets();

	private final MessagingServiceInvoker invoker = new MessagingServiceInvoker((where, settings) -> {
		opened.add(settings);
		return links.computeIfAbsent(settings.url(), url -> link());
	});

	@BeforeEach
	void activate() throws Exception {
		doReturn(1).when(config).reply_timeout_seconds();
		inject("resourceSets", resourceSets);
		inject("providerTokens", mock(TokenSupplier.class));
		when(context.getServiceReferences(eq(LinkState.class), any())).thenReturn(List.of());
		invoker.activate(context, config);
	}

	private void inject(String field, Object value) throws Exception {
		Field declared = MessagingServiceInvoker.class.getDeclaredField(field);
		declared.setAccessible(true);
		declared.set(invoker, value);
	}

	@SuppressWarnings("unchecked")
	private static ComponentServiceObjects<ResourceSet> resourceSets() {
		ComponentServiceObjects<ResourceSet> objects = mock(ComponentServiceObjects.class);
		when(objects.getService()).thenAnswer(call -> {
			ResourceSet fresh = new ResourceSetImpl();
			fresh.getResourceFactoryRegistry().getExtensionToFactoryMap().put("*", new XMIResourceFactoryImpl());
			fresh.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
			return fresh;
		});
		return objects;
	}

	/** A connection that is up, and takes every call. */
	private static MessagingLink link() {
		MessagingLink link = mock(MessagingLink.class);
		try {
			when(link.awaitConnected(anyLong(), any())).thenReturn(true);
		} catch (InterruptedException impossible) {
			throw new IllegalStateException(impossible);
		}
		when(link.whenConnected(anyLong(), any())).thenReturn(CompletableFuture.completedFuture(null));
		when(link.subscribe(any(), anyInt(), any(), any(MessagingLink.Watcher.class)))
				.thenReturn(mock(AutoCloseable.class));
		when(link.publishLater(any(), any(), anyInt())).thenReturn(CompletableFuture.completedFuture(null));
		return link;
	}

	private static MessagingFlavor flavor(String broker, String replyTree) {
		MessagingFlavor flavor = F.createMessagingFlavor();
		flavor.setName("payment");
		flavor.setKind(broker.startsWith("amqp") ? FlavorKind.AMQP : FlavorKind.MQTT);
		flavor.getBrokers().add(broker);
		flavor.setChannel("payments");
		flavor.setReplyChannel(replyTree);
		return flavor;
	}

	/** A service with one operation, offered this way. */
	private static ServiceLocator offered(Delivery delivery, MessagingFlavor... flavors) {
		ServiceOperation charge = F.createServiceOperation();
		charge.setName("charge");
		Parameter result = F.createParameter();
		result.setName("result");
		result.setType("double");
		result.setDelivery(delivery);
		result.setUpperBound(delivery == Delivery.VALUE ? 1 : -1);
		charge.setReturnValue(result);
		ServiceInterface contract = F.createServiceInterface();
		contract.setName("Payment");
		contract.getOperations().add(charge);
		ServiceImplementation implementation = F.createServiceImplementation();
		implementation.getServiceInterfaces().add(contract);
		for (MessagingFlavor flavor : flavors) {
			MessagingOperationFlavor bound = F.createMessagingOperationFlavor();
			bound.setName("charge");
			bound.setOperation(charge);
			flavor.getOperationFlavors().add(bound);
			implementation.getFlavors().add(flavor);
		}
		ServiceLocator locator = mock(ServiceLocator.class);
		when(locator.implementation()).thenReturn(implementation);
		return locator;
	}

	private CloudEventCodec.Message answer(String correlation) throws Exception {
		ByteArrayOutputStream document = new ByteArrayOutputStream();
		XmiCodec.write(document, resourceSets, List.of(Invocations.result(42.0)));
		CloudEvent envelope = CloudEvents.newEnvelope(CloudEvents.TYPE_INVOKE_REPLY, "/provider", "application/xml");
		envelope.getExtensions().put(CloudEvents.EXTENSION_CORRELATION_ID, correlation);
		return new CloudEventCodec.Message(envelope, document.toByteArray());
	}

	private DdsrException failure(ServiceLocator locator) {
		return catchThrowableOfType(DdsrException.class, () -> invoker.invoke(locator, "charge", Map.of()));
	}

	private static MessagingLink.Watcher watcherOf(MessagingLink link) {
		ArgumentCaptor<MessagingLink.Watcher> captured = ArgumentCaptor.forClass(MessagingLink.Watcher.class);
		verify(link).subscribe(any(), anyInt(), any(), captured.capture());
		return captured.getValue();
	}

	@Test
	void aCallThatWasNotSentMayBeRepeatedAndOneWithoutAnAnswerMayNot() {
		MessagingLink link = link();
		links.put(BROKER, link);
		ServiceLocator locator = offered(Delivery.VALUE, flavor(BROKER, "answers"));

		DdsrException silent = failure(locator);
		assertThat(silent.isTransportFailure()).isTrue();
		assertThat(silent.isRepeatable()).as("it was handed over").isFalse();

		when(link.publishLater(any(), any(), anyInt()))
				.thenReturn(CompletableFuture.failedFuture(new NotSentException("no connection")));
		assertThat(failure(locator).isRepeatable()).isTrue();
	}

	@Test
	void theTimeForAnAnswerRunsWhileTheReplyChannelIsSubscribed() {
		MessagingLink link = link();
		links.put(BROKER, link);
		CountDownLatch refusing = new CountDownLatch(1);
		when(link.subscribe(any(), anyInt(), any(), any(MessagingLink.Watcher.class))).thenAnswer(call -> {
			refusing.await(20, TimeUnit.SECONDS);
			return mock(AutoCloseable.class);
		});
		long started = System.nanoTime();

		DdsrException late = failure(offered(Delivery.VALUE, flavor(BROKER, "answers")));

		assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
		assertThat(late.isRepeatable()).as("the call never went out").isTrue();
		refusing.countDown();
		verify(link, never()).publishLater(any(), any(), anyInt());
	}

	@Test
	void aBrokerThatIsSlowToSubscribeHoldsUpNoCallToAnother() throws Exception {
		MessagingLink slow = link();
		links.put("tcp://slow.test:1883", slow);
		CountDownLatch subscribing = new CountDownLatch(1);
		CountDownLatch goOn = new CountDownLatch(1);
		when(slow.subscribe(any(), anyInt(), any(), any(MessagingLink.Watcher.class))).thenAnswer(call -> {
			subscribing.countDown();
			goOn.await(20, TimeUnit.SECONDS);
			return mock(AutoCloseable.class);
		});
		invoker.invokeAsync(offered(Delivery.VALUE, flavor("tcp://slow.test:1883", "answers")), "charge", Map.of(),
				Runnable::run);
		assertThat(subscribing.await(5, TimeUnit.SECONDS)).isTrue();

		MessagingLink quick = answering();
		links.put(BROKER, quick);
		assertThat(invoker.invoke(offered(Delivery.VALUE, flavor(BROKER, "answers")), "charge", Map.of()))
				.isEqualTo(42.0);
		goOn.countDown();
	}

	/** A connection whose provider answers each call at once, in the inbox. */
	private MessagingLink answering() {
		return answering(message -> message);
	}

	private MessagingLink answering(UnaryOperator<CloudEventCodec.Message> changed) {
		MessagingLink link = link();
		List<MessagingLink.Receiver> inboxes = new CopyOnWriteArrayList<>();
		when(link.subscribe(any(), anyInt(), any(), any(MessagingLink.Watcher.class))).thenAnswer(call -> {
			inboxes.add(call.getArgument(2));
			return mock(AutoCloseable.class);
		});
		when(link.publishLater(any(), any(), anyInt())).thenAnswer(call -> {
			CloudEventCodec.Message request = call.getArgument(1);
			inboxes.get(inboxes.size() - 1).received("answers",
					changed.apply(answer(request.attributes().getEventId())));
			return CompletableFuture.completedFuture(null);
		});
		return link;
	}

	@Test
	void anAnswerThatCannotBeReadIsNoTransportFailure() {
		links.put(BROKER, answering(message -> new CloudEventCodec.Message(message.attributes(),
				new String(message.data(), StandardCharsets.UTF_8).replace("value=", "unknown=")
						.getBytes(StandardCharsets.UTF_8))));
		ServiceLocator locator = offered(Delivery.VALUE, flavor(BROKER, "answers"));

		DdsrException failure = failure(locator);

		// #468: the provider did answer, so nobody is bound away from it.
		assertThat(failure).hasMessageContaining("the answer to charge arrived and cannot be read here");
		assertThat(failure.isUnreadableAnswer()).isTrue();
		assertThat(failure.isTransportFailure()).isFalse();
		assertThat(failure.isRepeatable()).isFalse();
		assertThat(invoker.invokeAsync(locator, "charge", Map.of(), Runnable::run).toCompletableFuture())
				.failsWithin(Duration.ofSeconds(5)).withThrowableOfType(ExecutionException.class)
				.withMessageContaining("cannot be read here");
	}

	@Test
	void aReplyChannelTheBrokerTookAwayIsSubscribedAgainByTheNextCall() {
		MessagingLink link = answering();
		links.put(BROKER, link);
		ServiceLocator locator = offered(Delivery.VALUE, flavor(BROKER, "answers"));
		invoker.invoke(locator, "charge", Map.of());
		invoker.invoke(locator, "charge", Map.of());

		watcherOf(link).lost(new IllegalStateException("not allowed"));

		assertThat(invoker.invoke(locator, "charge", Map.of())).isEqualTo(42.0);
		verify(link, times(2)).subscribe(any(), anyInt(), any(), any(MessagingLink.Watcher.class));
	}

	@Test
	void whatFollowsAnAnswerDoesNotRunWhereAnswersArrive() throws Exception {
		CompletableFuture<CloudEventCodec.Message> arriving = new CompletableFuture<>();
		MessagingLink link = link();
		when(link.requestLater(any(), any(), anyInt(), anyLong())).thenReturn(arriving);
		links.put(BROKER, link);
		CompletableFuture<Thread> followed = new CompletableFuture<>();
		invoker.invokeAsync(offered(Delivery.VALUE, flavor(BROKER, null)), "charge", Map.of(), Runnable::run)
				.whenComplete((value, failure) -> followed.complete(Thread.currentThread()));

		Thread arrives = Thread.ofPlatform().start(completing(arriving));
		assertThat(followed.get(5, TimeUnit.SECONDS)).isNotSameAs(arrives);
	}

	private Runnable completing(CompletableFuture<CloudEventCodec.Message> arriving) throws Exception {
		CloudEventCodec.Message answer = answer("x");
		return () -> arriving.complete(answer);
	}

	@Test
	void theUserNameGoesOnlyToTheBrokersThisNodeNames() {
		doReturn("node").when(config).username();
		doReturn("secret").when(config)._password();
		doReturn(new String[] { "here.test" }).when(config).credentials_brokers();

		failure(offered(Delivery.VALUE, flavor(BROKER, "answers")));
		failure(offered(Delivery.VALUE, flavor("tcp://elsewhere.test:1883", "answers")));

		assertThat(opened).extracting(LinkSettings::username).containsExactly("node", "");
		assertThat(opened).extracting(LinkSettings::password).containsExactly("secret", "");
	}

	@Test
	void aCallThatFailsForWantOfAUserNameSaysSo() throws Exception {
		doReturn("node").when(config).username();
		doReturn(new String[] { "here.test" }).when(config).credentials_brokers();
		for (String broker : new String[] { BROKER, "tcp://elsewhere.test:1883" }) {
			MessagingLink refused = link();
			when(refused.awaitConnected(anyLong(), any())).thenReturn(false);
			links.put(broker, refused);
		}

		assertThat(failure(offered(Delivery.VALUE, flavor("tcp://elsewhere.test:1883", "answers"))))
				.hasMessageContaining("cannot reach").hasMessageContaining("credentials.brokers");
		assertThat(failure(offered(Delivery.VALUE, flavor(BROKER, "answers")))).hasMessageContaining("cannot reach")
				.message().doesNotContain("credentials.brokers");
	}

	@Test
	@SuppressWarnings("unchecked")
	void withoutAListTheBrokersOfTheNodesOwnConnectionsCount() throws Exception {
		doReturn("node").when(config).username();
		ServiceReference<LinkState> events = mock(ServiceReference.class);
		ServiceReference<LinkState> called = mock(ServiceReference.class);
		when(context.getServiceReferences(eq(LinkState.class), any())).thenReturn(List.of(events, called));
		when(context.getService(events)).thenReturn(() -> dto("fennec.services.client.events", BROKER));
		// A connection of the invoker itself is no evidence.
		when(context.getService(called))
				.thenReturn(() -> dto("fennec.services.invoker.1", "tcp://elsewhere.test:1883"));

		failure(offered(Delivery.VALUE, flavor(BROKER, "answers")));
		failure(offered(Delivery.VALUE, flavor("tcp://elsewhere.test:1883", "answers")));

		assertThat(opened).extracting(LinkSettings::username).containsExactly("node", "");
	}

	private static LinkDTO dto(String name, String url) {
		LinkDTO dto = new LinkDTO();
		dto.name = name;
		dto.url = url;
		return dto;
	}

	@Test
	void theFlavorIsTheOneThisNodeSpeaks() {
		Bundle amqp = mock(Bundle.class);
		when(amqp.getSymbolicName()).thenReturn("org.gecko.messaging.amqp");
		when(context.getBundles()).thenReturn(new Bundle[] { amqp });

		failure(offered(Delivery.VALUE, flavor(BROKER, "answers"), flavor("amqp://rabbit.test:5672", "answers")));

		assertThat(opened).extracting(LinkSettings::url).containsExactly("amqp://rabbit.test:5672");
	}

	@Test
	void theValuesOfAStreamAreNotHeldAgainstTheCall() throws Exception {
		List<String> warnings = new CopyOnWriteArrayList<>();
		Logger logger = Logger.getLogger(MessagingServiceInvoker.class.getName());
		Handler watching = listening(record -> {
			if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
				warnings.add(record.getMessage());
			}
		});
		logger.addHandler(watching);
		try {
			MessagingLink link = link();
			links.put(BROKER, link);
			// Every message of a session names the session.
			CloudEventCodec.Message value = answer("the-session");
			when(link.openSession(any(), any(), anyInt(), any(), anyInt(), anyLong()))
					.thenReturn(subscriber -> subscriber.onSubscribe(new Flow.Subscription() {

						@Override
						public void request(long n) {
							subscriber.onNext(value);
							subscriber.onComplete();
						}

						@Override
						public void cancel() {
							// nothing to stop
						}
					}));

			List<Object> values = new CopyOnWriteArrayList<>();
			CountDownLatch over = new CountDownLatch(1);
			invoker.invokeStream(offered(Delivery.STREAM, flavor(BROKER, "answers")), "charge", Map.of())
					.subscribe(collecting(values, over));

			assertThat(over.await(5, TimeUnit.SECONDS)).isTrue();
			assertThat(values).containsExactly(42.0);
			assertThat(warnings).isEmpty();
			verify(link).openSession(any(), any(), anyInt(), any(), eq(256), anyLong());

			when(link.requestLater(any(), any(), anyInt(), anyLong()))
					.thenReturn(CompletableFuture.completedFuture(value));
			invoker.invoke(offered(Delivery.VALUE, flavor(BROKER, null)), "charge", Map.of());
			assertThat(warnings).as("one answer to one call still has to name it").hasSize(1);
		} finally {
			logger.removeHandler(watching);
		}
	}

	private static Flow.Subscriber<Object> collecting(List<Object> values, CountDownLatch over) {
		return new Flow.Subscriber<>() {

			@Override
			public void onSubscribe(Flow.Subscription subscription) {
				subscription.request(1);
			}

			@Override
			public void onNext(Object value) {
				values.add(value);
			}

			@Override
			public void onError(Throwable failure) {
				values.add(failure);
				over.countDown();
			}

			@Override
			public void onComplete() {
				over.countDown();
			}
		};
	}

	private static Handler listening(Consumer<LogRecord> told) {
		return new Handler() {

			@Override
			public void publish(LogRecord record) {
				told.accept(record);
			}

			@Override
			public void flush() {
				// nothing is held back
			}

			@Override
			public void close() {
				// nothing is open
			}
		};
	}

	@Test
	void aCallThatComesAfterTheInvokerWentLeavesNoConnectionBehind() {
		invoker.deactivate();

		DdsrException refused = failure(offered(Delivery.VALUE, flavor(BROKER, "answers")));

		assertThat(refused).isNotNull();
		assertThat(opened).hasSizeLessThanOrEqualTo(1);
	}
}
