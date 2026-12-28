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

package org.eclipse.fennec.services.rsa.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.fennec.services.rsa.config.RsaSettings.CallTimes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * What one node configuration has to turn into.
 *
 * <p>The values matter because they used to be stated twice and could
 * disagree; the order matters because taking the plan down in reverse
 * is what withdraws an export before the transport that carries the
 * withdrawal goes away.
 */
class DerivationTest {

	private static RsaSettings provider() {
		return new RsaSettings("http://broker:8887/ddsr/rest", "", "", 9095, "0.0.0.0", "services",
				true, "ddsrHttp", "node-a", "1.0.0", "fennec.rest", "promiscuous", "promiscuous",
				30, 0, "", "tcp://localhost:1883", "ddsr/rpc", "", "");
	}

	@Test
	@DisplayName("the broker is stated once and reaches both the client and the discovery")
	void oneBrokerUrl() {
		List<DerivedConfiguration> plan = Derivation.forProvider(provider());

		assertThat(byLabel(plan, Derivation.CLIENT_REST_PID).properties())
				.containsEntry("broker.url", "http://broker:8887/ddsr/rest");
		assertThat(byLabel(plan, Derivation.DISCOVERY_PID).properties())
				.containsEntry("broker.url", "http://broker:8887/ddsr/rest");
	}

	@Test
	@DisplayName("the public URL derives from the very port and context path that configure the HTTP stack")
	void publicUrlDerived() {
		List<DerivedConfiguration> plan = Derivation.forProvider(provider());

		assertThat(byLabel(plan, Derivation.DISTRIBUTION_PID).properties())
				.containsEntry("public.url", "http://localhost:9095/services");
		assertThat(byLabel(plan, "org.apache.felix.http~ddsrHttp").properties())
				.containsEntry("org.osgi.service.http.port", "9095")
				.containsEntry("org.apache.felix.http.host", "0.0.0.0")
				.containsEntry("org.apache.felix.http.context_path", "services");
	}

	@Test
	@DisplayName("a stated public URL wins, because a node behind a proxy publishes another address on purpose")
	void publicUrlStated() {
		RsaSettings behindProxy = new RsaSettings("http://broker:8887/ddsr/rest",
				"https://edge.example.org/api/", "", 9095, "0.0.0.0", "services", true, "ddsrHttp",
				"node-a", "1.0.0", "fennec.rest", "promiscuous", "promiscuous", 30, 0, "", "tcp://localhost:1883", "ddsr/rpc", "", "");

		assertThat(behindProxy.effectivePublicUrl()).isEqualTo("https://edge.example.org/api");
	}

	@Test
	@DisplayName("the topology manager is written last, so taking the plan down withdraws first")
	void topologyIsLast() {
		List<DerivedConfiguration> plan = Derivation.forProvider(provider());

		assertThat(plan.get(plan.size() - 1).label()).isEqualTo(Derivation.TOPOLOGY_PID);
		assertThat(plan.get(plan.size() - 2).label()).isEqualTo("org.eclipse.fennec.services.rsa~fennec-rest");
	}

	@Test
	@DisplayName("the HTTP stack comes first, and only when this node owns it")
	void httpFirstAndOptional() {
		assertThat(Derivation.forProvider(provider()).get(0).label()).isEqualTo("org.apache.felix.http~ddsrHttp");

		RsaSettings borrowed = new RsaSettings("http://broker:8887/ddsr/rest",
				"http://node-a:9095/services", "", 9095, "0.0.0.0", "services", false, "ddsrHttp",
				"node-a", "1.0.0", "fennec.rest", "promiscuous", "promiscuous", 30, 0, "", "tcp://localhost:1883", "ddsr/rpc", "", "");

		assertThat(Derivation.forProvider(borrowed).stream().map(DerivedConfiguration::label))
				.doesNotContain("org.apache.felix.http~ddsrHttp",
						"JakartarsServletWhiteboardRuntimeComponent~ddsrHttp",
						"org.eclipse.osgitech.sjrws.whiteboard", "org.gecko.sjrws.whiteboard");
	}

	@Test
	@DisplayName("the whiteboard is configured for either implementation, on the node's own HTTP service")
	void whiteboardOfEitherImplementation() {
		List<DerivedConfiguration> plan = Derivation.forProvider(provider());

		assertThat(byLabel(plan, "JakartarsServletWhiteboardRuntimeComponent~ddsrHttp").properties())
				.containsEntry("osgi.http.whiteboard.target", "(id=ddsrHttp)");
		for (String sjrws : List.of("org.eclipse.osgitech.sjrws.whiteboard", "org.gecko.sjrws.whiteboard")) {
			assertThat(byLabel(plan, sjrws).properties())
					.containsEntry("osgi.http.whiteboard.target", "(id=ddsrHttp)");
		}
		assertThat(NodeScope.scope(plan, "portal")).extracting(DerivedConfiguration::label)
				.contains("org.eclipse.osgitech.sjrws.whiteboard", "org.gecko.sjrws.whiteboard");
	}

	@Test
	@DisplayName("a consumer says it exports nothing instead of pointing at a distribution that is missing")
	void consumerSaysItExportsNothing() {
		RsaSettings settings = new RsaSettings("http://broker:8887/ddsr/rest", "", "", 0, "", "",
				false, "", "node-b", "1.0.0", "fennec.rest", "promiscuous", "promiscuous", 30, 0, "node-b", "tcp://localhost:1883", "ddsr/rpc", "", "");

		List<DerivedConfiguration> plan = Derivation.forConsumer(settings);

		assertThat(byLabel(plan, "org.eclipse.fennec.services.rsa~fennec-rest").properties())
				.containsEntry("distribution.target", "(ddsr.rsa.flavor=none)")
				.containsEntry("discovery.target", "(ddsr.rsa.flavor=fennec.rest)");
		assertThat(plan.stream().map(DerivedConfiguration::label))
				.doesNotContain(Derivation.DISTRIBUTION_PID);
	}

	@Test
	@DisplayName("an empty consumer id is left out rather than written as an empty one")
	void emptyConsumerIdIsAbsent() {
		List<DerivedConfiguration> plan = Derivation.forProvider(provider());

		assertThat(byLabel(plan, Derivation.CLIENT_PID).properties()).doesNotContainKey("consumer.id");
	}

	private static DerivedConfiguration byLabel(List<DerivedConfiguration> plan, String label) {
		return plan.stream().filter(entry -> entry.label().equals(label)).findFirst()
				.orElseThrow(() -> new AssertionError("no " + label + " in " + plan.stream()
						.map(DerivedConfiguration::label).toList()));
	}

	/** A node that serves over MQTT and announces over REST — the pairing #98 calls the proof. */
	private static RsaSettings mqttProvider() {
		return new RsaSettings("http://broker:8887/ddsr/rest", "", "", 9095, "0.0.0.0", "services",
				true, "ddsrHttp", "node-a", "1.0.0", "fennec.rest", "promiscuous", "promiscuous",
				30, 0, "", "tcp://mosquitto:1883", "ddsr/rpc", "fennec.mqtt", "");
	}

	@Test
	@DisplayName("serving over MQTT configures the MQTT distribution and no HTTP stack")
	void mqttDistribution() {
		List<DerivedConfiguration> plan = Derivation.forProvider(mqttProvider());

		assertThat(byLabel(plan, Derivation.DISTRIBUTION_MQTT_PID).properties())
				.containsEntry("broker.url", "tcp://mosquitto:1883")
				.containsEntry("topic.prefix", "ddsr/rpc");
		assertThat(plan).extracting(DerivedConfiguration::label)
				.as("an MQTT export answers on topics; it needs no HTTP server of its own")
				.doesNotContain(Derivation.DISTRIBUTION_PID, Derivation.FELIX_HTTP_FACTORY);
	}

	@Test
	@DisplayName("the admin speaks the type it exports with and listens where discovery is")
	void adminFollowsBothHalves() {
		List<DerivedConfiguration> plan = Derivation.forProvider(mqttProvider());

		// By the factory name the flavor gives it, not by prefix: the
		// local registry's PID starts with the admin factory's.
		DerivedConfiguration admin = byLabel(plan,
				Derivation.ADMIN_FACTORY + "~" + Derivation.factoryName("fennec.mqtt"));
		assertThat(admin.properties())
				.as("an endpoint's configuration type says how it is reached, not how it was announced")
				.containsEntry("remote.configs.supported", "fennec.mqtt")
				.containsEntry("distribution.target", "(ddsr.rsa.flavor=fennec.mqtt)")
				.containsEntry("discovery.target", "(ddsr.rsa.flavor=fennec.rest)");
	}

	@Test
	@DisplayName("hearing over MQTT brings the event transport with it and points the client at it")
	void mqttDiscoveryConfiguresTheEventSource() {
		RsaSettings hearsOverMqtt = new RsaSettings("http://broker:8887/ddsr/rest", "", "", 9095,
				"0.0.0.0", "services", true, "ddsrHttp", "node-a", "1.0.0", "fennec.rest",
				"promiscuous", "promiscuous", 30, 0, "", "tcp://mosquitto:1883", "ddsr/rpc",
				"", "fennec.mqtt");

		List<DerivedConfiguration> plan = Derivation.forProvider(hearsOverMqtt);

		assertThat(byLabel(plan, Derivation.CLIENT_MQTT_PID).properties())
				.containsEntry("broker.url", "tcp://mosquitto:1883")
				.containsEntry("topic.prefix", "ddsr/events");
		assertThat(byLabel(plan, Derivation.DISCOVERY_MQTT_PID).properties())
				.as("announcing is still a publish to the DDSR broker — that is the one API it has")
				.containsEntry("broker.url", "http://broker:8887/ddsr/rest");
		assertThat(byLabel(plan, Derivation.CLIENT_PID).properties())
				.as("a node that hears over MQTT while its client listens over SSE is two facts disagreeing")
				.containsEntry("eventSource.target", "(ddsr.event.transport=mqtt)");
		assertThat(plan).extracting(DerivedConfiguration::label)
				.doesNotContain(Derivation.DISCOVERY_PID);
	}

	@Test
	@DisplayName("a node that speaks one transport still says it once")
	void oneFlavorStillMeansBoth() {
		List<DerivedConfiguration> plan = Derivation.forProvider(provider());

		assertThat(byLabel(plan, Derivation.DISTRIBUTION_PID)).isNotNull();
		assertThat(byLabel(plan, Derivation.DISCOVERY_PID)).isNotNull();
		assertThat(byLabel(plan, Derivation.CLIENT_PID).properties())
				.containsEntry("eventSource.target", "(ddsr.event.transport=rest)");
	}

	@Test
	@DisplayName("serving over AMQP: its own distribution, announced over REST, no HTTP stack")
	void amqpDistribution() {
		RsaSettings servesOverAmqp = new RsaSettings("http://broker:8887/ddsr/rest", "", "", 9095,
				"0.0.0.0", "services", true, "ddsrHttp", "node-a", "1.0.0", "fennec.rest",
				"promiscuous", "promiscuous", 30, 0, "", "tcp://mosquitto:1883", "ddsr/rpc",
				"fennec.amqp", "").withAmqpUrl("amqp://rabbit:5672/calls");

		List<DerivedConfiguration> plan = Derivation.forProvider(servesOverAmqp);

		assertThat(byLabel(plan, Derivation.DISTRIBUTION_AMQP_PID).properties())
				.containsEntry("broker.url", "amqp://rabbit:5672/calls")
				.as("nobody named an encoding, so the flavor's default applies").containsEntry("content.type", "");
		assertThat(byLabel(Derivation.forProvider(servesOverAmqp.withEncoding(" application/json ")),
				Derivation.DISTRIBUTION_AMQP_PID).properties())
				.as("an exported interface has no contract document, so the role says what its calls"
						+ " are encoded in")
				.containsEntry("content.type", "application/json");
		assertThat(plan).extracting(DerivedConfiguration::label)
				.as("a node that serves over AMQP is a client of its broker and needs no server of its own")
				.doesNotContain(Derivation.DISTRIBUTION_PID, Derivation.DISTRIBUTION_MQTT_PID)
				.noneMatch(label -> label.startsWith(Derivation.FELIX_HTTP_FACTORY));
		assertThat(byLabel(plan, Derivation.ADMIN_FACTORY + "~" + Derivation.factoryName("fennec.amqp"))
				.properties())
				.containsEntry("remote.configs.supported", "fennec.amqp")
				.containsEntry("distribution.target", "(ddsr.rsa.flavor=fennec.amqp)")
				.containsEntry("discovery.target", "(ddsr.rsa.flavor=fennec.rest)");
		assertThat(byLabel(plan, Derivation.CLIENT_PID).properties())
				.as("#349: what a node serves over says nothing about what it calls — it imports its flavor")
				.containsEntry("supported.flavors", "REST")
				.containsEntry("invokers.target", "(fennec.invokers=REST)");
		assertThat(byLabel(plan, Derivation.ADMIN_FACTORY + "~" + Derivation.factoryName("fennec.amqp"))
				.properties()).as("the AMQP admin only exports").containsEntry("imports", "false");
		assertThat(byLabel(plan, Derivation.ADMIN_FACTORY + "~" + Derivation.factoryName("fennec.rest"))
				.properties())
				.as("the REST admin imports, and exports nothing")
				.containsEntry("imports", "true")
				.containsEntry("distribution.target", Derivation.NO_DISTRIBUTION);
		assertThat(Derivation.invokersFor("REST")).isEqualTo("(fennec.invokers=REST)");
	}

	@Test
	@DisplayName("#138: MQTT 5 is said once on the role and reaches every MQTT connection of the node")
	void mqttVersionReachesEveryConnection() {
		RsaSettings speaksMqtt = new RsaSettings("http://broker:8887/ddsr/rest", "", "", 9095,
				"0.0.0.0", "services", true, "ddsrHttp", "node-a", "1.0.0", "fennec.mqtt",
				"promiscuous", "promiscuous", 30, 0, "", "tcp://mosquitto:1883", "ddsr/rpc", "", "");

		List<DerivedConfiguration> five = Derivation.forProvider(speaksMqtt.withMqttVersion(5));

		assertThat(byLabel(five, Derivation.CLIENT_MQTT_PID).properties()).containsEntry("mqtt.version", "5");
		assertThat(byLabel(five, Derivation.INVOKER_MESSAGING_PID).properties()).containsEntry("mqtt.version", "5");
		assertThat(byLabel(five, Derivation.CONNECTION_MESSAGING_PID).properties())
				.containsEntry("mqtt.version", "5");

		List<DerivedConfiguration> three = Derivation.forProvider(speaksMqtt);
		assertThat(byLabel(three, Derivation.CLIENT_MQTT_PID).properties())
				.as("3.1.1 is what a connection speaks unless told otherwise, so nothing is said")
				.doesNotContainKey("mqtt.version");
		assertThat(byLabel(three, Derivation.INVOKER_MESSAGING_PID).properties())
				.as("the invoker requires a configuration, and is told the node's own broker")
				.containsOnlyKeys("credentials.brokers")
				.containsEntry("credentials.brokers", new String[] { "tcp://mosquitto:1883" });
		assertThat(byLabel(three, Derivation.CONNECTION_MESSAGING_PID).properties()).isEmpty();
		assertThat(speaksMqtt.withMqttVersion(4).mqttVersion()).as("anything else is 3").isEqualTo(3);
	}

	@Test
	@DisplayName("#394: how long a call waits is said on the role and reaches the invoker, beside its token")
	void callTimesReachTheInvokerAlone() {
		RsaSettings node = new RsaSettings("http://broker:8887/ddsr/rest", "", "", 9095,
				"0.0.0.0", "services", true, "ddsrHttp", "node-a", "1.0.0", "fennec.mqtt",
				"promiscuous", "promiscuous", 30, 0, "", "tcp://mosquitto:1883", "ddsr/rpc", "", "");

		List<DerivedConfiguration> waiting = Derivation
				.forProvider(node.withMaxBodyBytes(5).withCallTimes(new CallTimes(60, 5, 1024)));

		assertThat(byLabel(waiting, Derivation.INVOKER_MESSAGING_PID).properties())
				.containsEntry("reply.timeout.seconds", "60").containsEntry("connect.timeout.seconds", "5")
				.containsEntry("broadcast.buffer", "1024").containsEntry("max.body.bytes", "5");
		assertThat(byLabel(waiting, Derivation.CONNECTION_MESSAGING_PID).properties())
				.as("the serving side waits for nobody").containsOnlyKeys("max.body.bytes");
		assertThat(byLabel(Derivation.forConsumer(node.withCallTimes(new CallTimes(60, 0, -1))),
				Derivation.INVOKER_MESSAGING_PID).properties())
				.as("what is not set is not said").containsOnlyKeys("reply.timeout.seconds", "credentials.brokers");
	}

	@Test
	@DisplayName("#297: when to give up on the broker is said once and reaches every messaging connection")
	void reconnectReachesEveryConnection() {
		RsaSettings node = new RsaSettings("http://broker:8887/ddsr/rest", "", "", 9095,
				"0.0.0.0", "services", true, "ddsrHttp", "node-a", "1.0.0", "fennec.mqtt",
				"promiscuous", "promiscuous", 30, 0, "", "tcp://mosquitto:1883", "ddsr/rpc", "", "");

		List<DerivedConfiguration> giving = Derivation.forProvider(node.withReconnect(2, 5));

		for (String pid : List.of(Derivation.CLIENT_MQTT_PID, Derivation.INVOKER_MESSAGING_PID,
				Derivation.CONNECTION_MESSAGING_PID)) {
			assertThat(byLabel(giving, pid).properties()).as(pid).containsEntry("reconnect.max.attempts", "2")
					.containsEntry("reconnect.max.delay.seconds", "5");
		}
		assertThat(byLabel(Derivation.forProvider(node.withReconnect(0, -1)), Derivation.CLIENT_MQTT_PID).properties())
				.as("0 never gives up, and is said").containsEntry("reconnect.max.attempts", "0")
				.doesNotContainKey("reconnect.max.delay.seconds");
		assertThat(byLabel(Derivation.forProvider(node), Derivation.CLIENT_MQTT_PID).properties())
				.as("the library's defaults are not said").doesNotContainKey("reconnect.max.attempts");
	}

	@Test
	@DisplayName("#138: a consumer whose one flavor is AMQP hears over AMQP — one event transport, another URL")
	void amqpConsumerHearsOverAmqp() {
		RsaSettings speaksAmqp = new RsaSettings("http://broker:8887/ddsr/rest", "", "", 0, "", "",
				false, "", "node-b", "1.0.0", "fennec.amqp", "promiscuous", "promiscuous", 30, 0, "",
				"tcp://mosquitto:1883", "ddsr/rpc", "", "").withAmqpUrl("amqp://rabbit:5672");

		List<DerivedConfiguration> plan = Derivation.forConsumer(speaksAmqp);

		assertThat(byLabel(plan, Derivation.CLIENT_MQTT_PID).properties())
				.as("the same event transport as over MQTT; the scheme of its URL says which protocol")
				.containsEntry("broker.url", "amqp://rabbit:5672")
				.as("said the way MQTT writes it — the transport spells it as a routing key")
				.containsEntry("topic.prefix", "ddsr/events");
		assertThat(byLabel(plan, Derivation.DISCOVERY_AMQP_PID).properties())
				.as("announcing is still a publish to the registry")
				.containsEntry("broker.url", "http://broker:8887/ddsr/rest");
		assertThat(byLabel(plan, Derivation.CLIENT_PID).properties())
				.containsEntry("supported.flavors", "AMQP")
				.containsEntry("eventSource.target", "(ddsr.event.transport=amqp)");
		assertThat(byLabel(plan, Derivation.ADMIN_FACTORY + "~" + Derivation.factoryName("fennec.amqp"))
				.properties())
				.containsEntry("remote.configs.supported", "fennec.amqp")
				.containsEntry("discovery.target", "(ddsr.rsa.flavor=fennec.amqp)");
		assertThat(plan).extracting(DerivedConfiguration::label)
				.doesNotContain(Derivation.DISCOVERY_PID, Derivation.DISCOVERY_MQTT_PID);
	}

	@Test
	@DisplayName("#138: where the registry publishes no events over AMQP, the node says it hears over REST")
	void amqpConsumerCanStillHearOverRest() {
		RsaSettings callsOverAmqp = new RsaSettings("http://broker:8887/ddsr/rest", "", "", 0, "", "",
				false, "", "node-b", "1.0.0", "fennec.amqp", "promiscuous", "promiscuous", 30, 0, "",
				"tcp://mosquitto:1883", "ddsr/rpc", "", "fennec.rest");

		List<DerivedConfiguration> plan = Derivation.forConsumer(callsOverAmqp);

		assertThat(byLabel(plan, Derivation.DISCOVERY_PID).properties())
				.containsEntry("broker.url", "http://broker:8887/ddsr/rest");
		assertThat(byLabel(plan, Derivation.CLIENT_PID).properties())
				.as("a lookup filters by what the consumer says it speaks: without AMQP here the node"
						+ " is never shown a service that is reachable only that way")
				.as("#349: hearing the broker over REST is not calling over it")
				.containsEntry("supported.flavors", "AMQP")
				.containsEntry("eventSource.target", "(ddsr.event.transport=rest)");
		assertThat(byLabel(plan, Derivation.CLIENT_REST_EVENTS_PID).properties())
				.as("#391: what is heard is what can be called, or the events about AMQP services are passed over")
				.containsEntry("flavors", "AMQP");
		assertThat(plan).extracting(DerivedConfiguration::label)
				.doesNotContain(Derivation.CLIENT_MQTT_PID, Derivation.DISCOVERY_AMQP_PID);
	}

	@Test
	@DisplayName("how long a served call may take is said on the role and reaches the part that serves over REST")
	void servingTimesReachTheRestDistribution() {
		assertThat(byLabel(Derivation.forProvider(provider()), Derivation.DISTRIBUTION_PID).properties())
				.doesNotContainKeys("body.timeout.seconds", "answer.timeout.seconds");
		assertThat(byLabel(Derivation.forProvider(provider().withCallTimes(new CallTimes(0, 0, 0, 20, -1))),
				Derivation.DISTRIBUTION_PID).properties()).containsEntry("body.timeout.seconds", "20")
				.containsEntry("answer.timeout.seconds", "-1");
	}

	@Test
	@DisplayName("#219: the largest body is said once, on the role, and reaches the part that reads bodies")
	void maxBodyBytes() {
		assertThat(byLabel(Derivation.forProvider(provider()), Derivation.DISTRIBUTION_PID).properties())
				.as("nobody named a limit, so the default of the part applies").doesNotContainKey("max.body.bytes");
		assertThat(byLabel(Derivation.forProvider(provider().withMaxBodyBytes(8_000_000)),
				Derivation.DISTRIBUTION_PID).properties()).containsEntry("max.body.bytes", "8000000");
		assertThat(byLabel(Derivation.forProvider(provider().withMaxBodyBytes(8_000_000)),
				Derivation.CLIENT_REST_PID).properties())
				.as("and what this node reads of an answer over REST").containsEntry("max.body.bytes", "8000000");
		assertThat(byLabel(Derivation.forProvider(provider().withMaxBodyBytes(1000)),
				Derivation.CLIENT_REST_PID).properties())
				.as("small calls do not make the broker's answers small").doesNotContainKey("max.body.bytes");

		List<DerivedConfiguration> overMqtt = Derivation.forProvider(mqttProvider().withMaxBodyBytes(8_000_000));
		assertThat(byLabel(overMqtt, Derivation.CONNECTION_MESSAGING_PID).properties())
				.as("over a messaging broker the connection reads the call").containsEntry("max.body.bytes", "8000000");
		assertThat(byLabel(overMqtt, Derivation.INVOKER_MESSAGING_PID).properties())
				.as("and the invoker the answer").containsEntry("max.body.bytes", "8000000");
		assertThat(byLabel(Derivation.forProvider(mqttProvider()), Derivation.INVOKER_MESSAGING_PID).properties())
				.as("nobody named a limit").doesNotContainKey("max.body.bytes");
		assertThat(Derivation.forProvider(provider().withMaxBodyBytes(8_000_000)))
				.extracting(DerivedConfiguration::label)
				.as("a node that only speaks REST has no messaging connection to tell")
				.doesNotContain(Derivation.CONNECTION_MESSAGING_PID, Derivation.INVOKER_MESSAGING_PID);
	}

	@Test
	@DisplayName("the interfaces a node may import reach its topology, and nothing is said when none are named")
	void importInterfaces() {
		assertThat(byLabel(Derivation.forProvider(provider().withImportInterfaces(List.of("com.acme.api.*", " "))),
				Derivation.TOPOLOGY_PID).properties().get("import.interfaces"))
				.isEqualTo(new String[] { "com.acme.api.*" });
		assertThat(byLabel(Derivation.forProvider(provider()), Derivation.TOPOLOGY_PID).properties())
				.doesNotContainKey("import.interfaces");
	}

	@Test
	@DisplayName("which failures a caller may read is said once, and reaches only the parts that serve")
	void failuresTold() {
		List<String> classes = List.of("java.lang.SecurityException");

		assertThat(byLabel(Derivation.forProvider(provider().withFailuresTold(classes)),
				Derivation.DISTRIBUTION_PID).properties().get("failures.told"))
				.isEqualTo(new String[] { "java.lang.SecurityException" });
		List<DerivedConfiguration> overMqtt = Derivation.forProvider(mqttProvider().withFailuresTold(classes));
		assertThat(byLabel(overMqtt, Derivation.CONNECTION_MESSAGING_PID).properties()).containsKey("failures.told");
		assertThat(byLabel(overMqtt, Derivation.INVOKER_MESSAGING_PID).properties()).doesNotContainKey("failures.told");
		assertThat(byLabel(Derivation.forProvider(provider()), Derivation.DISTRIBUTION_PID).properties())
				.doesNotContainKey("failures.told");
	}

	@Test
	@DisplayName("#349: a node exports over REST and calls over REST and MQTT")
	void importsOverAnotherFlavorThanItExports() {
		RsaSettings portal = provider().withImportFlavors("fennec.rest, fennec.mqtt");

		List<DerivedConfiguration> plan = Derivation.forProvider(portal);

		assertThat(byLabel(plan, Derivation.CLIENT_PID).properties())
				.containsEntry("supported.flavors", "REST,MQTT")
				.containsEntry("invokers.target", "(&(fennec.invokers=REST)(fennec.invokers=MQTT))");
		assertThat(byLabel(plan, Derivation.ADMIN_FACTORY + "~" + Derivation.factoryName("fennec.mqtt"))
				.properties())
				.as("an admin that imports over MQTT and exports nothing over it")
				.containsEntry("remote.configs.supported", "fennec.mqtt")
				.containsEntry("distribution.target", Derivation.NO_DISTRIBUTION)
				.containsEntry("imports", "true");
		assertThat(plan).extracting(DerivedConfiguration::label)
				.as("calling over MQTT needs the invoker (which reads its broker off the flavor), not the"
						+ " distribution that serves over it")
				.doesNotContain(Derivation.DISTRIBUTION_MQTT_PID, Derivation.CONNECTION_MESSAGING_PID);
	}

	@Test
	@DisplayName("#349: a node exports over REST and MQTT at once — one distribution and one admin each")
	void exportsOverSeveralFlavors() {
		RsaSettings both = new RsaSettings("http://broker:8887/ddsr/rest", "", "", 9095, "0.0.0.0", "services",
				true, "ddsrHttp", "node-a", "1.0.0", "fennec.rest", "promiscuous", "promiscuous", 30, 0, "",
				"tcp://mosquitto:1883", "ddsr/rpc", "fennec.rest,fennec.mqtt", "");

		List<DerivedConfiguration> plan = Derivation.forProvider(both);

		assertThat(plan).extracting(DerivedConfiguration::label)
				.contains(Derivation.DISTRIBUTION_PID, Derivation.DISTRIBUTION_MQTT_PID,
						Derivation.ADMIN_FACTORY + "~fennec-rest", Derivation.ADMIN_FACTORY + "~fennec-mqtt")
				.anyMatch(label -> label.startsWith(Derivation.FELIX_HTTP_FACTORY));
		assertThat(byLabel(plan, Derivation.ADMIN_FACTORY + "~fennec-mqtt").properties())
				.containsEntry("distribution.target", "(ddsr.rsa.flavor=fennec.mqtt)")
				.as("it calls over its flavor only").containsEntry("imports", "false");
		assertThat(byLabel(plan, Derivation.ADMIN_FACTORY + "~fennec-rest").properties())
				.containsEntry("distribution.target", "(ddsr.rsa.flavor=fennec.rest)")
				.containsEntry("imports", "true");
	}

	@Test
	@DisplayName("#349: a consumer imports over several flavors, one admin each, none of them exports")
	void consumerImportsOverSeveralFlavors() {
		RsaSettings consumer = new RsaSettings("http://broker:8887/ddsr/rest", "", "", 0, "", "", false, "",
				"node-b", "1.0.0", "fennec.rest", "promiscuous", "promiscuous", 30, 0, "",
				"tcp://mosquitto:1883", "ddsr/rpc", "", "").withImportFlavors("fennec.rest,fennec.mqtt,fennec.amqp");

		List<DerivedConfiguration> plan = Derivation.forConsumer(consumer);

		for (String type : List.of("fennec.rest", "fennec.mqtt", "fennec.amqp")) {
			assertThat(byLabel(plan, Derivation.ADMIN_FACTORY + "~" + Derivation.factoryName(type)).properties())
					.containsEntry("distribution.target", Derivation.NO_DISTRIBUTION)
					.containsEntry("imports", "true");
		}
		assertThat(byLabel(plan, Derivation.CLIENT_PID).properties())
				.containsEntry("supported.flavors", "REST,MQTT,AMQP");
	}
}
