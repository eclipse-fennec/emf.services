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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.ServicesFactory;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.Configuration;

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
		set(distribution, "servedRegistration", condition);
		set(distribution, "application", application);
		set(distribution, "announcement", announcement);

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
}
