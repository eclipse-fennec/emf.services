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

package org.eclipse.fennec.services.rsa.tests;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceListener;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.component.runtime.ServiceComponentRuntime;
import org.osgi.service.component.runtime.dto.ComponentConfigurationDTO;
import org.osgi.service.component.runtime.dto.ComponentDescriptionDTO;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.annotation.InjectService;
import org.osgi.test.junit5.context.BundleContextExtension;
import org.osgi.test.junit5.service.ServiceExtension;

import com.sun.net.httpserver.HttpServer;

/** A consumer node that starts before its broker, and what it asks the broker once that is there. */
@ExtendWith(BundleContextExtension.class)
@ExtendWith(ServiceExtension.class)
class NodeBeforeBrokerTest {

	private static final byte[] NOTHING_FOUND = """
			<services:LocalServiceRegistry xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" \
			xmlns:services="http://eclipse.org/fennec/services/1.0"/>
			""".getBytes(StandardCharsets.UTF_8);

	private static final String BRIDGE = "org.eclipse.fennec.services.rsa.discovery.rest.EndpointBridge";

	@InjectBundleContext
	BundleContext context;

	@InjectService
	ConfigurationAdmin configurations;

	@InjectService
	ServiceComponentRuntime components;

	private final List<String> asked = new CopyOnWriteArrayList<>();

	private HttpServer broker(int port) throws Exception {
		HttpServer broker = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
		broker.createContext("/", call -> {
			asked.add(call.getRequestMethod() + " " + call.getRequestURI());
			call.getResponseHeaders().set("Content-Type", "application/xml");
			call.sendResponseHeaders(200, NOTHING_FOUND.length);
			call.getResponseBody().write(NOTHING_FOUND);
			call.close();
		});
		return broker;
	}

	@Test
	@DisplayName("it comes up complete without the broker, asks for what applications want, and for nothing of its own")
	void theBrokerComesLater() throws Exception {
		int port;
		try (ServerSocket probe = new ServerSocket(0)) {
			port = probe.getLocalPort();
		}
		HttpServer broker = null;
		ServiceListener listener = event -> {
			// only its filter matters here
		};
		Configuration role = configurations.getFactoryConfiguration("org.eclipse.fennec.services.rsa.consumer",
				"early", "?");
		context.addServiceListener(listener, "(|(objectClass=com.acme.Thing)"
				+ "(objectClass=org.eclipse.fennec.services.common.TokenVerifier))");
		try {
			Dictionary<String, Object> properties = new Hashtable<>();
			properties.put("broker.url", "http://localhost:" + port + "/ddsr/rest");
			properties.put("registry.name", "node");
			properties.put("flavor", "fennec.rest");
			role.update(properties);
			await("the node's admin", () -> count("org.osgi.service.remoteserviceadmin.RemoteServiceAdmin") == 1);
			await("the bridge is up without a broker",
					() -> states(BRIDGE).equals(List.of(ComponentConfigurationDTO.ACTIVE)));

			broker = broker(port);
			broker.start();
			await("the interface is looked up", () -> asked.stream().anyMatch(call -> call.contains("interface=Thing")));
			await("described endpoints are looked up",
					() -> asked.stream().anyMatch(call -> call.contains("interface=osgi.rsa.endpoint")));
			assertThat(asked).filteredOn(call -> call.contains("interface="))
					.as("nothing the node or its platform is made of")
					.allMatch(call -> call.contains("interface=Thing") || call.contains("interface=osgi.rsa.endpoint"));
		} finally {
			context.removeServiceListener(listener);
			role.delete();
			await("the node is gone", () -> count("org.eclipse.fennec.services.client.DdsrClient") == 0);
			if (broker != null) {
				broker.stop(0);
			}
		}
	}

	private List<Integer> states(String component) {
		List<Integer> states = new ArrayList<>();
		for (ComponentDescriptionDTO description : components.getComponentDescriptionDTOs()) {
			if (description.name.equals(component)) {
				components.getComponentConfigurationDTOs(description).forEach(found -> states.add(found.state));
			}
		}
		return states;
	}

	private int count(String type) {
		try {
			var found = context.getAllServiceReferences(type, null);
			return found == null ? 0 : Arrays.asList(found).size();
		} catch (Exception impossible) {
			throw new IllegalStateException(impossible);
		}
	}

	private void await(String what, BooleanSupplier condition) throws InterruptedException {
		long until = System.nanoTime() + 30_000_000_000L;
		while (!condition.getAsBoolean()) {
			assertThat(System.nanoTime() < until).as(() -> "waited 30 s: " + what + "; asked " + asked).isTrue();
			Thread.sleep(50);
		}
	}
}
