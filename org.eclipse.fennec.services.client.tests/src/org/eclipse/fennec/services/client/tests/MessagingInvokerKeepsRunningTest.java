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

package org.eclipse.fennec.services.client.tests;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Dictionary;
import java.util.Hashtable;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import org.eclipse.fennec.services.client.ServiceInvoker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.annotation.InjectService;
import org.osgi.test.junit5.context.BundleContextExtension;
import org.osgi.test.junit5.service.ServiceExtension;

/**
 * The messaging invoker is there with its configuration, and a new
 * configuration does not take it away (#391).
 *
 * <p>That it stays registered is what the rest of the node hangs on: the
 * client waits for its invokers, and with the client go the exports, over
 * whatever transport. A renewed certificate must not do that.
 */
@ExtendWith(BundleContextExtension.class)
@ExtendWith(ServiceExtension.class)
class MessagingInvokerKeepsRunningTest {

	private static final String PID = "org.eclipse.fennec.services.client.messaging.invoker";

	private static final String SPEAKS_MQTT = "(" + ServiceInvoker.FLAVOR_PROPERTY + "=MQTT)";

	@InjectBundleContext
	BundleContext context;

	@InjectService
	ConfigurationAdmin configurations;

	private Configuration configuration;

	@AfterEach
	void nothingIsLeftBehind() throws Exception {
		if (configuration != null) {
			configuration.delete();
			await("the invoker is gone", () -> invoker() == null);
		}
	}

	@Test
	@DisplayName("without a configuration there is no messaging invoker")
	void requiresAConfiguration() throws Exception {
		Thread.sleep(500);
		assertThat(invoker()).isNull();
	}

	@Test
	@DisplayName("an empty configuration is enough")
	void anEmptyConfigurationIsEnough() throws Exception {
		configure(new Hashtable<>());
		await("the invoker is there", () -> invoker() != null);
	}

	@Test
	@DisplayName("a new configuration leaves the invoker registered, the same object as before")
	void aNewConfigurationIsTaken() throws Exception {
		staysThrough("reply.timeout.seconds", "20");
	}

	@Test
	@DisplayName("so does one whose key store cannot be read")
	void anUnreadableKeyStoreIsNotTaken() throws Exception {
		staysThrough("tls.keystore", "/nowhere/renewed.p12");
	}

	private void staysThrough(String property, String value) throws Exception {
		configure(new Hashtable<>());
		await("the invoker is there", () -> invoker() != null);
		ServiceReference<ServiceInvoker> before = invoker();
		ServiceInvoker instance = context.getService(before);
		List<String> gone = new CopyOnWriteArrayList<>();
		ServiceListener listener = event -> {
			if (event.getType() == ServiceEvent.UNREGISTERING) {
				gone.add(String.valueOf(event.getServiceReference().getProperty(Constants.SERVICE_ID)));
			}
		};
		context.addServiceListener(listener, SPEAKS_MQTT);
		try {
			Dictionary<String, Object> renewed = new Hashtable<>();
			renewed.put(property, value);
			configure(renewed);
			await("the invoker has the new configuration",
					() -> value.equals(invoker().getProperty(property)));
			Thread.sleep(500);

			assertThat(gone).isEmpty();
			assertThat(invoker()).isEqualTo(before);
			assertThat(context.getService(invoker())).isSameAs(instance);
		} finally {
			context.removeServiceListener(listener);
		}
	}

	private void configure(Dictionary<String, Object> properties) throws Exception {
		configuration = configurations.getConfiguration(PID, "?");
		configuration.update(properties);
	}

	private ServiceReference<ServiceInvoker> invoker() {
		try {
			return context.getServiceReferences(ServiceInvoker.class, SPEAKS_MQTT).stream().findFirst().orElse(null);
		} catch (InvalidSyntaxException impossible) {
			throw new IllegalStateException(impossible);
		}
	}

	private static void await(String what, BooleanSupplier condition) throws InterruptedException {
		long deadline = System.nanoTime() + 10_000_000_000L;
		while (!condition.getAsBoolean()) {
			assertThat(System.nanoTime()).as("waited ten seconds for: " + what).isLessThan(deadline);
			Thread.sleep(50);
		}
	}
}
