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

package org.eclipse.fennec.services.client.announce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.List;

import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;

/** A served contract in the registry: not yet, now, and withdrawn before its announcement's configuration goes. */
class ServedRegistrationTest {

	private final BundleContext context = mock(BundleContext.class);

	@SuppressWarnings("unchecked")
	private final ServiceRegistration<Object> condition = mock(ServiceRegistration.class);

	private final ConfigurationAdmin configurations = mock(ConfigurationAdmin.class);

	private final Configuration announcement = mock(Configuration.class);

	/** What {@code publish} said, in order. */
	private final List<Object> said = new ArrayList<>();

	@BeforeEach
	void registry() throws IOException {
		when(context.registerService(any(String[].class), any(), any())).thenAnswer(call -> {
			said.add(call.<Dictionary<String, Object>>getArgument(2).get(ServedContract.PUBLISH));
			return condition;
		});
		doAnswer(call -> {
			said.add(call.<Dictionary<String, Object>>getArgument(0).get(ServedContract.PUBLISH));
			return null;
		}).when(condition).setProperties(any());
		when(configurations.getFactoryConfiguration(anyString(), anyString(), anyString())).thenReturn(announcement);
	}

	private ServedRegistration served() {
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		contract.setName("Payment");
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		implementation.getServiceInterfaces().add(contract);
		return ServedRegistration.of(context, "pid~payment", new ServedContract("pid~payment", "payment-distribution",
				"http://broker", implementation, null, () -> "here"));
	}

	@Test
	void itSaysNotYetThenNowThenNotAnyMore() {
		ServedRegistration served = served();

		assertThat(served.publish(true)).isTrue();
		assertThat(served.publish(false)).isTrue();

		assertThat(said).containsExactly("false", "true", "false");
	}

	@Test
	void theConditionGoesBeforeTheAnnouncementsConfiguration() throws IOException {
		ServedRegistration served = served();
		served.announce(configurations);

		served.close();
		served.close();

		InOrder order = inOrder(condition, announcement);
		order.verify(condition, times(1)).unregister();
		order.verify(announcement, times(1)).delete();
		assertThat(served.publish(true)).as("nothing is said on the way down").isFalse();
	}

	@Test
	void aFrameworkThatWasFasterIsNoFailure() {
		ServedRegistration served = served();
		doThrow(new IllegalStateException("unregistered")).when(condition).setProperties(any());
		doThrow(new IllegalStateException("unregistered")).when(condition).unregister();

		assertThat(served.publish(true)).isFalse();
		served.close();

		verify(condition).unregister();
	}

	@Test
	void withoutItsConfigurationTheContractIsServedAndNotAnnounced() throws IOException {
		when(configurations.getFactoryConfiguration(anyString(), anyString(), anyString()))
				.thenThrow(new IOException("no disk"));
		ServedRegistration served = served();

		served.announce(configurations);
		served.close();

		verify(condition).unregister();
	}
}
