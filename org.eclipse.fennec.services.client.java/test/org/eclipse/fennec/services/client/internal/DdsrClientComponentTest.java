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

package org.eclipse.fennec.services.client.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.List;
import java.util.Map;

import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.eclipse.fennec.services.broker.core.BrokerImplementations;
import org.eclipse.fennec.services.broker.core.BrokerLookup;
import org.eclipse.fennec.services.broker.core.BrokerSessions;
import org.eclipse.fennec.services.client.DdsrClient;
import org.eclipse.fennec.services.client.EventSource;
import org.eclipse.fennec.services.runtime.ClientRuntime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.launch.Framework;

/** A client is one service from its first moment to its last; another configuration is another client. */
class DdsrClientComponentTest {

	private static final Map<String, Object> PROPERTIES = Map.of("fennec.node", "portal", ".secret", "x");

	private final BundleContext context = mock(BundleContext.class);

	private final BrokerSessions sessions = mock(BrokerSessions.class);

	@SuppressWarnings("unchecked")
	private final ServiceRegistration<DdsrClient> service = mock(ServiceRegistration.class);

	@SuppressWarnings("unchecked")
	private final ServiceRegistration<ClientRuntime> runtime = mock(ServiceRegistration.class);

	private final DdsrClientComponent component = new DdsrClientComponent();

	@BeforeEach
	void whatTheComponentIsGiven() throws Exception {
		when(context.getBundle(0)).thenReturn(mock(Framework.class));
		when(context.registerService(eq(DdsrClient.class), any(DdsrClient.class), any())).thenReturn(service);
		when(context.registerService(eq(ClientRuntime.class), any(ClientRuntime.class), any())).thenReturn(runtime);
		component.bindEventSource(mock(EventSource.class), Map.of());
		set("implementations", mock(BrokerImplementations.class));
		set("lookup", mock(BrokerLookup.class));
		set("catalog", mock(BrokerCatalog.class));
		set("sessions", sessions);
	}

	@Test
	@DisplayName("the service carries the configuration, without what is private")
	@SuppressWarnings({ "unchecked", "rawtypes" })
	void theServiceSaysWhichNodeItIs() {
		component.activate(context, config(false), PROPERTIES);

		ArgumentCaptor<Dictionary> published = ArgumentCaptor.forClass(Dictionary.class);
		verify(context).registerService(eq(DdsrClient.class), any(DdsrClient.class), published.capture());
		assertThat(published.getValue().get("fennec.node")).isEqualTo("portal");
		assertThat(published.getValue().get(".secret")).isNull();
		component.deactivate();
	}

	@Test
	@DisplayName("the same configuration once more changes nothing")
	void aRepeatIsNoChange() {
		component.activate(context, config(false), PROPERTIES);

		component.modified(config(false), PROPERTIES);

		verify(service, never()).unregister();
		component.deactivate();
	}

	@Test
	@DisplayName("another configuration is another service, and the old client works until everyone let go of it")
	void aChangeIsAnotherClient() {
		List<String> order = new ArrayList<>();
		doAnswer(call -> order.add("service gone")).when(service).unregister();
		when(sessions.deleteSession(any())).thenAnswer(call -> {
			order.add("session released");
			return null;
		});
		component.activate(context, config(false), PROPERTIES);

		component.modified(config(true), PROPERTIES);

		assertThat(order).containsExactly("service gone", "session released");
		ArgumentCaptor<DdsrClient> clients = ArgumentCaptor.forClass(DdsrClient.class);
		verify(context, times(2)).registerService(eq(DdsrClient.class), clients.capture(), any());
		assertThat(clients.getAllValues().get(0)).isNotSameAs(clients.getAllValues().get(1));
		component.deactivate();
	}

	@Test
	@DisplayName("an activation that fails leaves nothing behind")
	void aFailedActivationCleansUp() {
		when(context.registerService(eq(DdsrClient.class), any(DdsrClient.class), any()))
				.thenThrow(new IllegalStateException("the bundle is stopping"));

		assertThatThrownBy(() -> component.activate(context, config(false), PROPERTIES))
				.isInstanceOf(IllegalStateException.class);

		verify(runtime).unregister();
		verify(sessions).deleteSession(any());
	}

	private void set(String name, Object value) throws Exception {
		Field field = DdsrClientComponent.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(component, value);
	}

	private static DdsrClientComponent.Config config(boolean greedy) {
		return (DdsrClientComponent.Config) Proxy.newProxyInstance(DdsrClientComponentTest.class.getClassLoader(),
				new Class<?>[] { DdsrClientComponent.Config.class },
				(proxy, method, arguments) -> "greedy_rebind".equals(method.getName()) ? greedy
						: method.getDefaultValue());
	}
}
