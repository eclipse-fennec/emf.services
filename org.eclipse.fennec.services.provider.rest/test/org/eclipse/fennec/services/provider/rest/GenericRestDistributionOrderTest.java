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
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.client.announce.ServedContract;
import org.eclipse.fennec.services.client.announce.ServedRegistration;
import org.eclipse.fennec.services.flavor.rest.PublicUrl;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.jakartars.runtime.JakartarsServiceRuntime;
import org.osgi.service.jakartars.runtime.dto.ApplicationDTO;
import org.osgi.service.jakartars.runtime.dto.RuntimeDTO;

import jakarta.ws.rs.core.Application;

/**
 * FR-P3 both ways for the configuration-driven distribution (#204): it
 * registers its application itself, so it can announce after the
 * whiteboard serves and withdraw before the endpoint goes.
 */
class GenericRestDistributionOrderTest {

	@Test
	@SuppressWarnings("unchecked")
	void onTheWayDownTheConditionGoesBeforeTheEndpoint() throws Exception {
		// The condition is what the announcement is bound to: taking it
		// away deactivates the announcement, which withdraws — and only
		// after that does the application go.
		GenericRestDistribution distribution = new GenericRestDistribution();
		ServiceRegistration<Object> condition = mock(ServiceRegistration.class);
		ServiceRegistration<Application> application = mock(ServiceRegistration.class);
		Configuration announcement = mock(Configuration.class);
		set(distribution, "served", registered(condition, announcement, persons()));
		set(distribution, "application", application);

		distribution.deactivate();

		InOrder order = inOrder(condition, announcement, application);
		order.verify(condition).unregister();
		order.verify(announcement).delete();
		order.verify(application).unregister();
	}

	@Test
	@SuppressWarnings("unchecked")
	void aWhiteboardThatTellsOfTheChangeOnAnotherThreadIsNotWaitedFor() throws Exception {
		GenericRestDistribution distribution = new GenericRestDistribution();
		ServiceRegistration<Application> application = mock(ServiceRegistration.class);
		AtomicBoolean told = new AtomicBoolean();
		// What SJRWS does: unregistering returns once its own thread has
		// let go of the application, and that thread changes the runtime.
		doAnswer(call -> {
			Thread whiteboard = Thread.ofVirtual().start(() -> distribution.updatedRuntime(null));
			told.set(whiteboard.join(Duration.ofSeconds(2)));
			return null;
		}).when(application).unregister();
		set(distribution, "application", application);

		distribution.deactivate();

		assertThat(told).as("the whiteboard's thread was let through").isTrue();
	}

	@Test
	void theRegistrationCarriesWhatDsWouldHavePutOnIt() {
		Dictionary<String, Object> component = new Hashtable<>();
		component.put("osgi.jakartars.application.base", "/persons");
		component.put("fennec.auth", "bearer");
		component.put("ddsr.distribution", "rest");
		component.put("component.id", 17L);
		component.put(".secret", "private by the configuration admin's convention");
		component.put(Constants.SERVICE_ID, 99L);
		component.put(Constants.OBJECTCLASS, new String[] { "x" });

		Dictionary<String, Object> service = GenericRestDistribution.serviceProperties(component);

		assertThat(service.get("osgi.jakartars.application.base")).isEqualTo("/persons");
		assertThat(service.get("fennec.auth")).isEqualTo("bearer");
		assertThat(service.get("ddsr.distribution")).as("what keeps transports from mistaking it for an implementation")
				.isEqualTo("rest");
		assertThat(service.get("component.id")).isEqualTo(17L);
		assertThat(service.get(".secret")).isNull();
		assertThat(service.get(Constants.SERVICE_ID)).isNull();
		assertThat(service.get(Constants.OBJECTCLASS)).isNull();
	}

	@Test
	void withoutAConfiguredBaseTheFlavorsBasePathIsTheApplicationBase() {
		RestFlavor flavor = ServicesFactory.eINSTANCE.createRestFlavor();
		flavor.setBasePath("/bridges/petstore");
		Dictionary<String, Object> component = new Hashtable<>();
		component.put("osgi.jakartars.application.base", "");

		assertThat(GenericRestDistribution.applicationProperties(component, flavor).get("osgi.jakartars.application.base"))
				.as("an application without a base is refused by the whiteboard (#301)").isEqualTo("/bridges/petstore");

		component.put("osgi.jakartars.application.base", "/elsewhere");
		assertThat(GenericRestDistribution.applicationProperties(component, flavor).get("osgi.jakartars.application.base"))
				.as("a configured base wins").isEqualTo("/elsewhere");
	}

	private static void set(Object target, String field, Object value) throws Exception {
		Field declared = GenericRestDistribution.class.getDeclaredField(field);
		declared.setAccessible(true);
		declared.set(target, value);
	}

	/** The announcement is rebuilt whenever the broker comes back, and asks for the address again. */
	@Test
	void announcedAgainTheContractKeepsItsAddress() {
		RestFlavor flavor = ServicesFactory.eINSTANCE.createRestFlavor();
		flavor.setBasePath("/persons");
		ServiceImplementation implementation = implementationOf(flavor);
		GenericRestDistribution.Config config = mock(GenericRestDistribution.Config.class);
		PublicUrl publicUrl = PublicUrl.of("https://gateway.example/payments/", "public.url");

		for (int i = 0; i < 3; i++) {
			GenericRestDistribution.deployed(config, implementation, publicUrl, "/persons", null);

			assertThat(flavor.getHost()).isEqualTo("https://gateway.example");
			assertThat(flavor.getBasePath()).isEqualTo("/payments/persons");
		}
	}

	@Test
	void anOperationNoRequestCanReachIsRefusedByName() {
		RestFlavor flavor = ServicesFactory.eINSTANCE.createRestFlavor();
		RestOperationFlavor operation = ServicesFactory.eINSTANCE.createRestOperationFlavor();
		operation.setName("change");
		operation.setMethod(HttpMethod.PUT);
		flavor.getOperationFlavors().add(operation);
		RestDispatcher.requireServable(flavor, "Persons");

		operation.setMethod(HttpMethod.PATCH);

		assertThatIllegalStateException().isThrownBy(() -> RestDispatcher.requireServable(flavor, "Persons"))
				.withMessageContaining("Persons/change").withMessageContaining("PATCH");
	}

	/** What the whiteboards said last is what the condition says last, whichever thread was slower. */
	@Test
	@SuppressWarnings("unchecked")
	void aSlowYesDoesNotOutliveTheNoThatCameAfterIt() throws Exception {
		GenericRestDistribution.Config config = mock(GenericRestDistribution.Config.class);
		when(config.publish()).thenReturn(true);
		ServiceReference<Application> self = mock(ServiceReference.class);
		when(self.getProperty(Constants.SERVICE_ID)).thenReturn(7L);
		ServiceRegistration<Application> application = mock(ServiceRegistration.class);
		when(application.getReference()).thenReturn(self);
		ApplicationDTO listed = new ApplicationDTO();
		listed.serviceId = 7;
		RuntimeDTO up = new RuntimeDTO();
		up.applicationDTOs = new ApplicationDTO[] { listed };
		RuntimeDTO down = new RuntimeDTO();
		AtomicReference<RuntimeDTO> now = new AtomicReference<>(up);
		GenericRestDistribution distribution = new GenericRestDistribution();
		JakartarsServiceRuntime runtime = mock(JakartarsServiceRuntime.class);
		when(runtime.getRuntimeDTO()).thenAnswer(asked -> {
			assertThat(Thread.holdsLock(distribution)).as("a whiteboard is foreign code").isFalse();
			return now.get();
		});
		CountDownLatch raising = new CountDownLatch(1);
		CountDownLatch changed = new CountDownLatch(1);
		List<Object> said = new CopyOnWriteArrayList<>();
		ServiceRegistration<Object> condition = mock(ServiceRegistration.class);
		doAnswer(call -> {
			if (said.isEmpty()) {
				raising.countDown();
				assertThat(changed.await(10, TimeUnit.SECONDS)).isTrue();
			}
			return said.add(((Dictionary<String, Object>) call.getArgument(0)).get(ServedContract.PUBLISH));
		}).when(condition).setProperties(any());
		set(distribution, "config", config);
		set(distribution, "application", application);
		set(distribution, "served", registered(condition, mock(Configuration.class), persons()));

		Thread first = Thread.ofPlatform().start(() -> distribution.bindRuntime(runtime));
		assertThat(raising.await(10, TimeUnit.SECONDS)).isTrue();
		now.set(down);
		distribution.updatedRuntime(runtime);
		changed.countDown();
		first.join(Duration.ofSeconds(10));

		assertThat(said).containsExactly("true", "false");
	}

	private static ServedContract persons() {
		return new ServedContract("pid", "persons", "",
				implementationOf(ServicesFactory.eINSTANCE.createRestFlavor()), null, () -> "");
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

	private static ServiceImplementation implementationOf(RestFlavor flavor) {
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		contract.setName("Persons");
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		implementation.getServiceInterfaces().add(contract);
		implementation.getFlavors().add(flavor);
		return implementation;
	}
}
