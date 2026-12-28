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

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import java.util.Hashtable;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.component.ComponentContext;
import org.osgi.framework.BundleContext;
import org.eclipse.emf.ecore.resource.ResourceSet;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import java.lang.reflect.Field;

import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.MessagingFlavor;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.client.announce.ServedContract;
import org.eclipse.fennec.services.client.announce.ServedRegistration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;

/**
 * The decisions of the generic MQTT distribution — the twin of #84 on
 * this transport.
 *
 * <p>What is worth pinning is not that it subscribes (the dispatcher's
 * own test covers what a call does) but the two things that would be
 * wrong quietly: which broker an instance ends up listening on, and
 * the order it goes down in.
 */
class GenericMessagingDistributionTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	private static MessagingFlavor flavorOn(String broker) {
		MessagingFlavor flavor = F.createMessagingFlavor();
		flavor.setName("payments-mqtt");
		if (broker != null) {
			flavor.getBrokers().add(broker);
		}
		return flavor;
	}

	@Test
	@DisplayName("a document that names its broker runs as it is")
	void theDocumentIsEnough() {
		MessagingFlavor flavor = flavorOn("tcp://modelled:1883");

		assertThat(GenericMessagingDistribution.listenOn(flavor, "").getBrokers())
			.as("an empty setting is not a configuration")
			.containsExactly("tcp://modelled:1883");
	}

	@Test
	@DisplayName("a configured broker replaces the modelled one rather than joining it")
	void configurationWins() {
		MessagingFlavor flavor = flavorOn("tcp://modelled:1883");

		assertThat(GenericMessagingDistribution.listenOn(flavor, "tcp://deployed:1883").getBrokers())
			.as("a deployment that has moved is not also still at the old address")
			.containsExactly("tcp://deployed:1883");
	}

	@Test
	@DisplayName("a document that leaves the broker to the deployment, and a deployment that says nothing")
	void nobodyNamedABroker() {
		MessagingFlavor flavor = flavorOn(null);

		assertThat(GenericMessagingDistribution.listenOn(flavor, "").getBrokers())
			.as("there is nothing to connect to — which is a component with nothing to do, not a failure")
			.isEmpty();
	}

	@Test
	@DisplayName("an AMQP document is deployed the same way: its broker is the deployment's to say")
	void anAmqpFlavorListensWhereTheDeploymentSays() {
		MessagingFlavor flavor = F.createMessagingFlavor();
		flavor.setKind(FlavorKind.AMQP);
		flavor.getBrokers().add("amqp://modelled:5672");

		assertThat(GenericMessagingDistribution.listenOn(flavor, "amqp://deployed:5672").getBrokers())
			.containsExactly("amqp://deployed:5672");

		ServiceImplementation implementation = F.createServiceImplementation();
		implementation.getFlavors().add(F.createRestFlavor());
		implementation.getFlavors().add(flavor);
		assertThat(GenericMessagingDistribution.messagingFlavorOf(implementation)).isSameAs(flavor);
	}

	@Test
	@DisplayName("an implementation without a messaging flavor says so, rather than serving nothing")
	void noMqttFlavor() {
		ServiceImplementation implementation = F.createServiceImplementation();
		implementation.setName("payments-rest-only");
		RestFlavor rest = F.createRestFlavor();
		rest.setName("payments-rest");
		implementation.getFlavors().add(rest);

		assertThatThrownBy(() -> GenericMessagingDistribution.messagingFlavorOf(implementation))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("announces no flavor that travels over messaging");
	}

	@Test
	@DisplayName("on the way down the condition goes first and the topics go quiet second")
	@SuppressWarnings("unchecked")
	void theConditionGoesBeforeSilence() throws Exception {
		// The announcement is bound to the condition: taking it away
		// deactivates the announcement, which withdraws. FR-P3 on this
		// transport — a consumer is told before the topics go quiet.
		GenericMessagingDistribution distribution = new GenericMessagingDistribution();
		ServiceRegistration<Object> condition = mock(ServiceRegistration.class);
		Configuration announcement = mock(Configuration.class);
		MessagingDistribution.Served served = mock(MessagingDistribution.Served.class);
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		contract.setName("Payment");
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		implementation.getServiceInterfaces().add(contract);
		set(distribution, "registration", registered(condition, announcement,
				new ServedContract("pid", "payment", "", implementation, null, () -> "")));
		set(distribution, "served", served);

		distribution.deactivate();

		InOrder order = inOrder(condition, announcement, served);
		order.verify(condition).unregister();
		order.verify(announcement).delete();
		order.verify(served).close();
	}

	@Test
	@DisplayName("an activation that fails keeps nothing")
	@SuppressWarnings("unchecked")
	void aFailedActivationGivesBackWhatItTook() throws Exception {
		GenericMessagingDistribution distribution = new GenericMessagingDistribution();
		ComponentServiceObjects<ResourceSet> resourceSets = mock(ComponentServiceObjects.class);
		ResourceSet taken = mock(ResourceSet.class);
		when(resourceSets.getService()).thenReturn(taken);
		set(distribution, "resourceSets", resourceSets);
		ComponentContext component = mock(ComponentContext.class);
		when(component.getProperties()).thenReturn(new Hashtable<>());
		// Names no document at all.
		GenericMessagingDistribution.Config config = mock(GenericMessagingDistribution.Config.class);

		assertThatThrownBy(() -> distribution.activate(component, mock(BundleContext.class), config))
				.isInstanceOf(IllegalStateException.class);

		verify(resourceSets).ungetService(taken);
	}

	@Test
	@DisplayName("a distribution that only serves goes down without a condition to take away")
	void servingOnly() {
		GenericMessagingDistribution distribution = new GenericMessagingDistribution();

		assertThatCode(distribution::deactivate).doesNotThrowAnyException();
	}

	/** The condition in the registry, as the distribution registers it. */
	private static ServedRegistration registered(ServiceRegistration<Object> condition, Configuration announcement,
			ServedContract contract) throws Exception {
		BundleContext context = mock(BundleContext.class);
		doReturn(condition).when(context).registerService(any(String[].class), any(), any());
		ConfigurationAdmin configurations = mock(ConfigurationAdmin.class);
		when(configurations.getFactoryConfiguration(any(), any(), any())).thenReturn(announcement);
		ServedRegistration served = ServedRegistration.of(context, "pid", contract);
		served.announce(configurations);
		return served;
	}

	private static void set(GenericMessagingDistribution distribution, String field, Object value)
			throws Exception {
		Field declared = GenericMessagingDistribution.class.getDeclaredField(field);
		declared.setAccessible(true);
		declared.set(distribution, value);
	}
}
