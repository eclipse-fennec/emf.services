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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.services.Delivery;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.MessagingFlavor;
import org.eclipse.fennec.services.MessagingOperationFlavor;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.cloudevents.CloudEventCodec;
import org.eclipse.fennec.services.cloudevents.CloudEvents;
import org.eclipse.fennec.services.messaging.MessagingLink;
import org.eclipse.fennec.services.provider.messaging.MessagingDistributionComponent.Config;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.osgi.framework.BundleContext;
import org.osgi.service.component.ComponentServiceObjects;

/** What the distribution refuses, and how it shares its connections. */
class MessagingDistributionComponentTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	@Test
	@DisplayName("a contract that demands a caller is not served where nobody checks one")
	void aGuardedContractIsNotServedOpen() {
		MessagingFlavor bare = guarded();
		MessagingFlavor apiKey = guarded();
		apiKey.getSecuritySchemes().add(F.createApiKeyScheme());
		MessagingFlavor certificate = guarded();
		certificate.getSecuritySchemes().add(F.createMutualTlsScheme());

		for (MessagingFlavor flavor : new MessagingFlavor[] { bare, apiKey, certificate }) {
			assertThatThrownBy(() -> new MessagingDistributionComponent().serve(flavor, new Object(), "Payment"))
					.isInstanceOf(IllegalStateException.class).hasMessageContaining("Payment")
					.hasMessageContaining("not served");
		}
	}

	@Test
	void aFlavorThatCannotBeServedAsItIsIsRefused() {
		MessagingFlavor otherProtocol = open("amqp://user:secret@nowhere.test:5672", "charge");
		otherProtocol.setKind(FlavorKind.MQTT);
		assertThatThrownBy(() -> new MessagingDistributionComponent().serve(otherProtocol, new Object(), "Payment"))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("MQTT")
				.hasMessageNotContaining("secret");

		MessagingFlavor wildcard = open("tcp://nowhere.test:1883", "charge");
		wildcard.setChannel("payments/+");
		assertThatThrownBy(() -> new MessagingDistributionComponent().serve(wildcard, new Object(), "Payment"))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("wildcard");
	}

	@Test
	void aConnectionIsOpenedWithoutHoldingUpTheOthers() throws Exception {
		CountDownLatch opening = new CountDownLatch(1);
		CountDownLatch goOn = new CountDownLatch(1);
		MessagingDistributionComponent component = component((context, settings) -> {
			if (settings.url().contains("slow")) {
				opening.countDown();
				awaitQuietly(goOn);
			}
			return link();
		});
		Thread slow = Thread.ofVirtual().start(() -> component.hold("tcp://slow.test:1883", null, () -> {
		}));
		assertThat(opening.await(5, TimeUnit.SECONDS)).isTrue();

		CompletableFuture.runAsync(() -> component.hold("tcp://quick.test:1883", null, () -> {
		})).get(5, TimeUnit.SECONDS);
		goOn.countDown();
		slow.join(5_000);
	}

	@Test
	void aConnectionOpenedWhileTheComponentGoesIsClosed() throws Exception {
		MessagingLink late = link();
		MessagingDistributionComponent[] component = new MessagingDistributionComponent[1];
		component[0] = component((context, settings) -> {
			component[0].deactivate();
			return late;
		});

		assertThatThrownBy(() -> component[0].hold("tcp://nowhere.test:1883", null, () -> {
		})).isInstanceOf(IllegalStateException.class);
		verify(late).close();
	}

	@Test
	void aContractIsNotListeningWhileTheBrokerRefusesOneOfItsChannels() throws Exception {
		MessagingLink link = link();
		MessagingDistribution.Served served = component((context, settings) -> link)
				.serve(open("tcp://nowhere.test:1883", "charge"), new Object(), "Payment");
		List<String> told = new CopyOnWriteArrayList<>();
		served.whenListening(() -> told.add("listening"));
		served.whenInterrupted(why -> told.add(why.getMessage()));
		ArgumentCaptor<MessagingLink.Watcher> watcher = ArgumentCaptor.forClass(MessagingLink.Watcher.class);
		verify(link).serve(eq("payments/charge"), anyInt(), any(), watcher.capture());

		watcher.getValue().lost(new IllegalStateException("refused"));
		watcher.getValue().restored();

		assertThat(told).containsExactly("listening", "refused", "listening");
	}

	@Test
	void oneStreamTooManyIsRefusedAndAnEndedOneMakesRoom() throws Exception {
		MessagingLink link = link();
		MessagingFlavor flavor = open("tcp://nowhere.test:1883", "watch");
		ServiceOperation watch = flavor.getOperationFlavors().get(0).getOperation();
		Parameter values = F.createParameter();
		values.setType("double");
		values.setUpperBound(-1);
		values.setDelivery(Delivery.STREAM);
		watch.setReturnValue(values);
		MessagingDistributionComponent component = component((context, settings) -> link);
		component.serve(flavor, new Object(), "Payment");
		ArgumentCaptor<MessagingLink.SessionReceiver> sessions = ArgumentCaptor
				.forClass(MessagingLink.SessionReceiver.class);
		verify(link).serveSessions(eq("payments/watch"), any(), anyInt(), sessions.capture());
		Field open = MessagingDistributionComponent.class.getDeclaredField("openStreams");
		open.setAccessible(true);
		AtomicInteger count = (AtomicInteger) open.get(component);
		// A call nobody can read ends at once, and is counted no longer.
		CloudEventCodec.Message call = new CloudEventCodec.Message(
				CloudEvents.newEnvelope(CloudEvents.TYPE_INVOKE, "/caller", "application/xml"), null);

		sessions.getValue().opened("payments/watch", call).subscribe(new Ignoring());
		assertThat(count).hasValue(0);

		count.set(LIMIT);
		AtomicReference<Throwable> refused = new AtomicReference<>();
		sessions.getValue().opened("payments/watch", call).subscribe(new Ignoring() {
			@Override
			public void onError(Throwable failure) {
				refused.set(failure);
			}
		});
		assertThat(refused.get()).isInstanceOf(MessagingLink.SessionEnd.class);
		assertThat(((MessagingLink.SessionEnd) refused.get()).reason()).isEqualTo("declared:503");
		assertThat(count).hasValue(LIMIT);
	}

	private static final int LIMIT = 3;

	private static class Ignoring implements Flow.Subscriber<CloudEventCodec.Message> {

		@Override
		public void onSubscribe(Flow.Subscription subscription) {
			subscription.request(1);
		}

		@Override
		public void onNext(CloudEventCodec.Message message) {
			// not looked at
		}

		@Override
		public void onError(Throwable failure) {
			// not looked at
		}

		@Override
		public void onComplete() {
			// not looked at
		}
	}

	private static void awaitQuietly(CountDownLatch latch) {
		try {
			latch.await(20, TimeUnit.SECONDS);
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
	}

	/** A connection that is up. */
	private static MessagingLink link() {
		MessagingLink link = mock(MessagingLink.class);
		AutoCloseable handle = mock(AutoCloseable.class);
		when(link.serve(any(), anyInt(), any(), any())).thenReturn(handle);
		when(link.serveSessions(any(), any(), anyInt(), any())).thenReturn(handle);
		when(link.isConnected()).thenReturn(true);
		when(link.onConnected(any())).thenAnswer(call -> {
			call.<Consumer<Boolean>>getArgument(0).accept(false);
			return (AutoCloseable) () -> {
			};
		});
		return link;
	}

	@SuppressWarnings("unchecked")
	private static MessagingDistributionComponent component(MessagingDistributionComponent.Links links)
			throws Exception {
		MessagingDistributionComponent component = new MessagingDistributionComponent(links);
		Config config = mock(Config.class, call -> call.getMethod().getDefaultValue());
		doReturn(LIMIT).when(config).max_open_streams();
		ComponentServiceObjects<ResourceSet> resourceSets = mock(ComponentServiceObjects.class);
		when(resourceSets.getService()).thenAnswer(call -> {
			ResourceSet fresh = new ResourceSetImpl();
			fresh.getResourceFactoryRegistry().getExtensionToFactoryMap().put("*", new XMIResourceFactoryImpl());
			fresh.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
			return fresh;
		});
		Field injected = MessagingDistributionComponent.class.getDeclaredField("resourceSets");
		injected.setAccessible(true);
		injected.set(component, resourceSets);
		component.activate(mock(BundleContext.class), config);
		return component;
	}

	private static MessagingFlavor open(String broker, String operation) {
		MessagingFlavor flavor = guarded();
		flavor.getBrokers().clear();
		flavor.getBrokers().add(broker);
		ServiceOperation served = flavor.getOperationFlavors().get(0).getOperation();
		served.setName(operation);
		served.setSecurity(null);
		return flavor;
	}

	private static MessagingFlavor guarded() {
		ServiceOperation charge = F.createServiceOperation();
		charge.setName("charge");
		SecurityRequirement requirement = F.createSecurityRequirement();
		requirement.setAuthenticated(true);
		charge.setSecurity(requirement);
		MessagingOperationFlavor served = F.createMessagingOperationFlavor();
		served.setOperation(charge);
		MessagingFlavor flavor = F.createMessagingFlavor();
		flavor.setName("payment-mqtt");
		flavor.getBrokers().add("tcp://nowhere.test:1883");
		flavor.setChannel("payments");
		flavor.getOperationFlavors().add(served);
		return flavor;
	}
}
