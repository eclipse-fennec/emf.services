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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import org.eclipse.fennec.services.client.DdsrClient;
import org.eclipse.fennec.services.client.EventSource;
import org.eclipse.fennec.services.common.TokenSupplier;
import org.eclipse.fennec.services.broker.core.BrokerLookup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.dto.ServiceReferenceDTO;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.component.runtime.ServiceComponentRuntime;
import org.osgi.service.component.runtime.dto.ComponentConfigurationDTO;
import org.osgi.service.component.runtime.dto.ComponentDescriptionDTO;
import org.osgi.service.component.runtime.dto.SatisfiedReferenceDTO;
import org.osgi.service.remoteserviceadmin.RemoteServiceAdmin;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.annotation.InjectService;
import org.osgi.test.junit5.context.BundleContextExtension;
import org.osgi.test.junit5.service.ServiceExtension;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;

/**
 * Several nodes in one framework (#397). No broker is there: what is
 * tested is which part binds which, and that a node comes and goes
 * without the other noticing.
 */
@ExtendWith(BundleContextExtension.class)
@ExtendWith(ServiceExtension.class)
class SeveralNodesTest {

	private static final String CONSUMER = "org.eclipse.fennec.services.rsa.consumer";

	private static final String PROVIDER = "org.eclipse.fennec.services.rsa.provider";

	private static final String CLIENT_REST = "org.eclipse.fennec.services.client.rest";

	/** What a broker answers that knows no implementation. */
	private static final byte[] NOTHING_FOUND = """
			<services:LocalServiceRegistry xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" \
			xmlns:services="http://eclipse.org/fennec/services/1.0"/>
			""".getBytes(StandardCharsets.UTF_8);

	private static final String NODE = "fennec.node";

	@InjectBundleContext
	BundleContext context;

	@InjectService
	ConfigurationAdmin configurations;

	@InjectService
	ServiceComponentRuntime components;

	private final List<Configuration> roles = new ArrayList<>();

	@AfterEach
	void nothingIsLeftBehind() throws Exception {
		for (Configuration role : roles) {
			role.delete();
		}
		roles.clear();
		await("every client is gone", () -> services(DdsrClient.class, null).isEmpty());
		await("every derived configuration is gone", () -> derived().isEmpty());
	}

	@Test
	@DisplayName("a node that comes later and goes earlier is not noticed by the one that stays")
	void theOtherNodeStays() throws Exception {
		role("portal", "fennec.rest", "fennec.rest");
		await("the first node is up", () -> isUp("(fennec.node=portal)"));
		List<Object> before = settledIdsOf("(fennec.node=portal)");

		Configuration matter = role("matter", "fennec.mqtt", "fennec.rest");
		await("the second node is up", () -> isUp("(fennec.node=matter)"));
		nobodyIsBoundAcross();
		assertThat(idsOf("(fennec.node=portal)")).isEqualTo(before);
		assertThat(services(null, "(objectClass=org.eclipse.fennec.conditions.client.RemoteConditions)"))
				.as("each node asks for conditions through its own client").hasSize(2);

		roles.remove(matter);
		matter.delete();
		await("the second node is gone", () -> services(null, "(fennec.node=matter)").isEmpty());
		assertThat(idsOf("(fennec.node=portal)")).as("the same services, none registered anew").isEqualTo(before);
	}

	@Test
	@DisplayName("a named role beside an unnamed one writes nothing, and the node that runs keeps running")
	void namedAndUnnamedDoNotMix() throws Exception {
		Dictionary<String, Object> other = new Hashtable<>();
		other.put("broker.url", "http://localhost:1/ddsr/rest");
		// The provider's plain PID and a named consumer: two components of
		// the role bundle, and one set of components below them.
		other.put("manage.http", false);
		other.put("public.url", "http://localhost:2");
		Configuration provider = configurations.getConfiguration(PROVIDER, "?");
		roles.add(provider);
		provider.update(other);
		// No admin: this launch holds no distribution over REST.
		await("the unnamed node is up", () -> services(DdsrClient.class, null).size() == 1);
		List<Object> before = settledIdsOf("(objectClass=" + DdsrClient.class.getName() + ")");

		role("matter", "fennec.mqtt", "fennec.rest");
		Thread.sleep(1_000);

		assertThat(services(null, "(fennec.node=matter)")).isEmpty();
		assertThat(idsOf("(objectClass=" + DdsrClient.class.getName() + ")")).isEqualTo(before);
	}

	@Test
	@DisplayName("two nodes that hear over MQTT have an event connection each")
	void twoEventConnections() throws Exception {
		role("a", "fennec.mqtt", "fennec.mqtt");
		role("b", "fennec.mqtt", "fennec.mqtt");
		await("both nodes are up", () -> isUp("(fennec.node=a)") && isUp("(fennec.node=b)"));

		nobodyIsBoundAcross();
		assertThat(services(EventSource.class, "(ddsr.event.transport=mqtt)")).hasSize(2);
		Configuration[] links = configurations.listConfigurations("(osgi.messaging.name=fennec.services.client.events.*)");
		assertThat(links == null ? List.of() : Arrays.asList(links)).as("one messaging instance each").hasSize(2);
	}

	@Test
	@DisplayName("every node calls its broker as itself, with its own token")
	void nobodyCallsAsAnother() throws Exception {
		List<ServiceRegistration<?>> suppliers = new ArrayList<>();
		Map<String, HttpServer> brokers = new LinkedHashMap<>();
		Map<String, Headers> heard = new ConcurrentHashMap<>();
		try {
			for (String node : List.of("portal", "matter")) {
				HttpServer broker = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
				brokers.put(node, broker);
				broker.createContext("/", call -> {
					heard.put(node, call.getRequestHeaders());
					call.getResponseHeaders().set("Content-Type", "application/xml");
					call.sendResponseHeaders(200, NOTHING_FOUND.length);
					call.getResponseBody().write(NOTHING_FOUND);
					call.close();
				});
				broker.start();
				TokenSupplier supplier = () -> "token-of-" + node;
				suppliers.add(context.registerService(TokenSupplier.class, supplier,
						FrameworkUtil.asDictionary(Map.of("test.node", node))));
				String own = "(test.node=" + node + ")";
				Configuration transport = configurations.getFactoryConfiguration(CLIENT_REST, node, "?");
				roles.add(transport);
				transport.update(FrameworkUtil.asDictionary(Map.of("test.node", node,
						"broker.url", "http://localhost:" + broker.getAddress().getPort(),
						"origin.label", node, "broker.tokens.target", own, "transport.target", own,
						"payloadModels.target", own)));
			}
			for (String node : brokers.keySet()) {
				String own = "(test.node=" + node + ")";
				await("the lookup of " + node, () -> services(BrokerLookup.class, own).size() == 1);
				BrokerLookup lookup = (BrokerLookup) context.getService(services(BrokerLookup.class, own).get(0));
				lookup.getServiceReferences("Payment", null, null);
			}

			for (String node : brokers.keySet()) {
				assertThat(heard.get(node).getFirst("Authorization")).isEqualTo("Bearer token-of-" + node);
				assertThat(heard.get(node).getFirst("X-DDSR-Origin")).startsWith(node);
			}
		} finally {
			suppliers.forEach(ServiceRegistration::unregister);
			brokers.values().forEach(broker -> broker.stop(0));
		}
	}

	private Configuration role(String node, String calls, String hears) throws Exception {
		Configuration role = configurations.getFactoryConfiguration(CONSUMER, node, "?");
		Dictionary<String, Object> properties = new Hashtable<>();
		properties.put("broker.url", "http://localhost:1/ddsr/rest");
		properties.put("mqtt.url", "tcp://localhost:1");
		properties.put("registry.name", node);
		properties.put("flavor", calls);
		properties.put("discovery.flavor", hears);
		properties.put("conditions", new String[] { "shop" });
		role.update(properties);
		roles.add(role);
		return role;
	}

	private boolean isUp(String filter) {
		return services(DdsrClient.class, filter).size() == 1
				&& services(RemoteServiceAdmin.class, filter).size() == 1 && waiting().isEmpty();
	}

	/** Every reference bound to a part of a node is bound by a part of the same node. */
	private void nobodyIsBoundAcross() {
		int checked = 0;
		Collection<ComponentDescriptionDTO> described = components.getComponentDescriptionDTOs();
		for (ComponentDescriptionDTO description : described) {
			for (ComponentConfigurationDTO component : components.getComponentConfigurationDTOs(description)) {
				if (!description.name.startsWith("org.eclipse.fennec.")) {
					continue;
				}
				Object own = component.properties.get(NODE);
				for (SatisfiedReferenceDTO reference : component.satisfiedReferences) {
					if (reference.name.endsWith("Listener")) {
						// A whiteboard is handed everybody and chooses itself.
						continue;
					}
					for (ServiceReferenceDTO bound : reference.boundServices) {
						Object theirs = bound.properties.get(NODE);
						if (theirs != null || own != null && isPartOfANode(bound)) {
							assertThat(theirs).as(description.name + " of " + own + " binds " + reference.name)
									.isEqualTo(own);
							checked++;
						}
					}
				}
			}
		}
		assertThat(checked).as("references between parts of a node").isGreaterThan(10);
	}

	private static boolean isPartOfANode(ServiceReferenceDTO service) {
		String[] types = (String[]) service.properties.get(Constants.OBJECTCLASS);
		return Arrays.stream(types).anyMatch(type -> type.startsWith("org.eclipse.fennec.conditions.client.")
				|| type.startsWith("org.eclipse.fennec.services.client.") && !type.endsWith(".CallTracer"));
	}

	/**
	 * What is there once nothing has come or gone for a second: a node is
	 * several configurations, and its topology comes after its admin.
	 */
	private List<Object> settledIdsOf(String filter) throws InterruptedException {
		List<Object> seen = idsOf(filter);
		long since = System.nanoTime();
		while (System.nanoTime() - since < 1_000_000_000L) {
			Thread.sleep(50);
			List<Object> now = idsOf(filter);
			if (!now.equals(seen)) {
				seen = now;
				since = System.nanoTime();
			}
		}
		return seen;
	}

	private List<Object> idsOf(String filter) {
		return services(null, filter).stream().map(service -> service.getProperty(Constants.SERVICE_ID)).sorted()
				.toList();
	}

	private List<ServiceReference<?>> services(Class<?> type, String filter) {
		try {
			ServiceReference<?>[] found = context.getAllServiceReferences(type == null ? null : type.getName(), filter);
			return found == null ? List.of() : List.of(found);
		} catch (InvalidSyntaxException broken) {
			throw new IllegalArgumentException(broken);
		}
	}

	private List<String> derived() {
		try {
			Configuration[] left = configurations.listConfigurations("(service.pid=org.eclipse.fennec.services.*)");
			return left == null ? List.of() : Arrays.stream(left).map(Configuration::getPid).toList();
		} catch (Exception unreadable) {
			throw new IllegalStateException(unreadable);
		}
	}

	/** What is configured and does not come up, and for which reference. */
	private List<String> waiting() {
		List<String> waiting = new ArrayList<>();
		for (ComponentDescriptionDTO description : components.getComponentDescriptionDTOs()) {
			for (ComponentConfigurationDTO component : components.getComponentConfigurationDTOs(description)) {
				if (component.state == ComponentConfigurationDTO.FAILED_ACTIVATION) {
					waiting.add(description.name + " failed: "
							+ component.failure.lines().findFirst().orElse("without a reason"));
				}
				if (component.state == ComponentConfigurationDTO.UNSATISFIED_REFERENCE) {
					waiting.add(description.name + " for " + Arrays.stream(component.unsatisfiedReferences)
							.map(reference -> reference.name + reference.target).toList());
				}
			}
		}
		return waiting;
	}

	private void await(String what, BooleanSupplier condition) throws InterruptedException {
		long until = System.nanoTime() + 10_000_000_000L;
		while (!condition.getAsBoolean()) {
			assertThat(System.nanoTime() < until).as(() -> "waited 10 s: " + what + "; waiting are " + waiting()).isTrue();
			Thread.sleep(50);
		}
	}
}
