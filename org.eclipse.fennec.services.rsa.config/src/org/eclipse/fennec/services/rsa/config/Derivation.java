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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.fennec.services.rsa.config.RsaSettings.CallTimes;

/**
 * Turns a node's few decisions into the configurations the bundles
 * below actually read.
 *
 * <p>Pure on purpose: the order and the derived values are the thing
 * worth testing, and neither needs a framework to be wrong.
 *
 * <p>The order runs from infrastructure outwards, and the topology
 * manager is last because it is the one that starts exporting. Taking
 * the plan down in reverse is therefore a withdrawal before the
 * transports go, which is what FR-P3 asks for.
 */
public final class Derivation {

	/** Where the model registry the RSA registry reads from lives. */
	static final String EOBJECT_REGISTRY_FACTORY = "EObjectRegistry";

	/** The name that registry carries, and that the RSA registry looks up. */
	static final String CONTRACT_REGISTRY_NAME = "ddsrContracts";

	static final String FELIX_HTTP_FACTORY = "org.apache.felix.http";

	static final String WHITEBOARD_FACTORY = "JakartarsServletWhiteboardRuntimeComponent";

	/**
	 * The same whiteboard from SJRWS, which has one configuration instead of
	 * a factory. Which of the two takes effect is decided by the bundles of
	 * the launch; the other one configures nothing. SJRWS is moving from
	 * {@code org.eclipse.osgitech.sjrws} to {@code org.gecko.sjrws}, so
	 * both names are written until no build under the old one is in use.
	 */
	static final List<String> SJRWS_WHITEBOARD_PIDS = List.of("org.gecko.sjrws.whiteboard",
			"org.eclipse.osgitech.sjrws.whiteboard");

	/** The dispatcher has the contract's own limit, up to this one. */
	private static final long LARGEST_BODY = 64L * 1024 * 1024;

	static final String CLIENT_PID = "org.eclipse.fennec.services.client";

	static final String CLIENT_REST_PID = "org.eclipse.fennec.services.client.rest";

	static final String LOCAL_REGISTRY_PID = "org.eclipse.fennec.services.rsa.registry";

	static final String DISTRIBUTION_PID = "org.eclipse.fennec.services.rsa.distribution.rest";

	static final String DISCOVERY_PID = "org.eclipse.fennec.services.rsa.discovery.rest";

	/** The same two, for a node that serves or hears over MQTT (#98). */
	static final String DISTRIBUTION_MQTT_PID = "org.eclipse.fennec.services.rsa.distribution.mqtt";

	static final String DISCOVERY_MQTT_PID = "org.eclipse.fennec.services.rsa.discovery.mqtt";

	/** The same for a node that hears the broker's events over AMQP (#138). */
	static final String DISCOVERY_AMQP_PID = "org.eclipse.fennec.services.rsa.discovery.amqp";

	/** The transport that carries the broker's events to a node hearing over MQTT or AMQP. */
	static final String CLIENT_MQTT_PID = "org.eclipse.fennec.services.client.mqtt";

	/** Where a node that serves over AMQP listens (#138). */
	static final String DISTRIBUTION_AMQP_PID = "org.eclipse.fennec.services.rsa.distribution.amqp";

	/** What a node that hears over REST hears. */
	static final String CLIENT_REST_EVENTS_PID = "org.eclipse.fennec.services.client.rest.events";

	/** How this node calls services announced over a messaging broker — MQTT or AMQP. */
	static final String INVOKER_MESSAGING_PID = "org.eclipse.fennec.services.client.messaging.invoker";

	/** Who this node is to the messaging brokers it serves on. */
	static final String CONNECTION_MESSAGING_PID = "org.eclipse.fennec.services.provider.messaging.connection";

	/** Which conditions at the broker the node follows (#407). */
	static final String CONDITIONS_PID = "org.eclipse.fennec.conditions.client";

	static final String ADMIN_FACTORY = "org.eclipse.fennec.services.rsa";

	static final String TOPOLOGY_PID = "org.eclipse.fennec.services.rsa.topology";

	/** Where the token for this node's calls comes from (SECURITY.md §6). */
	static final String OAUTH_PID = "org.eclipse.fennec.services.security.oauth";

	/** Who verifies the tokens of the calls this node serves. */
	static final String VERIFIER_PID = "org.eclipse.fennec.services.security.jwt";

	/** The distribution a node points at when it exports nothing. */
	static final String NO_DISTRIBUTION = "(ddsr.rsa.flavor=none)";

	private Derivation() {
	}

	/**
	 * A node that serves and announces: it has an HTTP stack, a
	 * distribution, a discovery and an admin that uses both.
	 */
	public static List<DerivedConfiguration> forProvider(RsaSettings settings) {
		List<DerivedConfiguration> plan = new ArrayList<>();
		identity(plan, settings, true);
		// An HTTP stack only where something is served over HTTP. A node
		// that exports over MQTT talks to the broker as a client and
		// needs no server of its own.
		if (settings.manageHttp() && settings.servesOverRest()) {
			plan.add(DerivedConfiguration.ofFactory(FELIX_HTTP_FACTORY, settings.httpId(), Map.of(
					"org.osgi.service.http.port", String.valueOf(settings.httpPort()),
					"org.apache.felix.http.host", settings.httpHost(),
					"org.apache.felix.http.context_path", settings.effectiveContextPath(),
					"org.apache.felix.http.name", settings.registryName() + " HTTP",
					"org.apache.felix.http.runtime.init.id", settings.httpId())));
			plan.add(DerivedConfiguration.ofFactory(WHITEBOARD_FACTORY, settings.httpId(), Map.of(
					"jersey.jakartars.whiteboard.name", settings.registryName() + " Rest",
					"osgi.http.whiteboard.target", "(id=" + settings.httpId() + ")")));
			for (String pid : SJRWS_WHITEBOARD_PIDS) {
				plan.add(DerivedConfiguration.of(pid, Map.of(
						"sjrws.max.entity.size", LARGEST_BODY,
						"sjrws.max.requests", 256,
						"sjrws.max.suspended", 1024,
						"osgi.http.whiteboard.target", "(id=" + settings.httpId() + ")")));
			}
		}
		contracts(plan, settings);
		// The invoker's configuration before the client's: its token source
		// is a static reference, and a client that came up first would be
		// rebuilt with it.
		messagingConnections(plan, settings, true);
		client(plan, settings);
		for (String type : settings.exports()) {
			distribution(plan, settings, type);
		}
		discovery(plan, settings);
		admins(plan, settings, true);
		plan.add(topology(settings));
		return List.copyOf(plan);
	}

	/**
	 * A node that only consumes: no HTTP stack of its own, and an admin
	 * whose distribution is the one that exports nothing.
	 *
	 * <p>That last part is a statement, not a gap — the node says it does
	 * not export, rather than being configured with a reference that
	 * happens to find nothing.
	 */
	public static List<DerivedConfiguration> forConsumer(RsaSettings settings) {
		List<DerivedConfiguration> plan = new ArrayList<>();
		identity(plan, settings, false);
		contracts(plan, settings);
		messagingConnections(plan, settings, false);
		client(plan, settings);
		discovery(plan, settings);
		admins(plan, settings, false);
		plan.add(topology(settings));
		return List.copyOf(plan);
	}

	private static void contracts(List<DerivedConfiguration> plan, RsaSettings settings) {
		plan.add(DerivedConfiguration.ofFactory(EOBJECT_REGISTRY_FACTORY, CONTRACT_REGISTRY_NAME, Map.of(
				"name", "ddsr.contracts",
				"initialProvider.target", "(emf.eobject.provider.name=ddsr.bundle.models)")));
		plan.add(DerivedConfiguration.of(LOCAL_REGISTRY_PID, Map.of(
				"registry.name", settings.registryName(),
				"default.version", settings.defaultVersion())));
	}

	private static void client(List<DerivedConfiguration> plan, RsaSettings settings) {
		Map<String, Object> rest = new LinkedHashMap<>();
		rest.put("broker.url", settings.brokerUrl());
		NodeIdentity identity = settings.identity();
		// The certificate the node shows, and how it proves itself to the
		// broker (SECURITY.md §7d): with certificate the broker gets no
		// token, while calls to providers keep theirs.
		if (identity.hasTls()) {
			rest.put("tls.keystore", identity.keyStore());
			rest.put(".tls.keystore.password", identity.keyStorePassword());
			rest.put("tls.truststore", identity.trustStore());
			rest.put(".tls.truststore.password", identity.trustStorePassword());
		}
		// Which token supplier the transport binds, as the targets of its
		// two references — the supplier's own property, so the transport
		// does not exist before the supplier it was configured for does.
		// By certificate the broker is shown the supplier that has none.
		rest.put("broker.tokens.target", tokens(identity.callsWithToken() && !identity.brokerByCertificate()));
		rest.put("provider.tokens.target", tokens(identity.callsWithToken()));
		// Only where it allows more: a node that takes small calls still has
		// to read what the broker answers.
		if (settings.maxBodyBytes() > DEFAULT_BODY_BYTES) {
			rest.put(MAX_BODY_BYTES, String.valueOf(settings.maxBodyBytes()));
		}
		plan.add(DerivedConfiguration.of(CLIENT_REST_PID, Map.copyOf(rest)));
		Map<String, Object> client = new LinkedHashMap<>();
		client.put("provider.heartbeat.seconds", String.valueOf(settings.heartbeatSeconds()));
		client.put("session.interval.seconds", String.valueOf(settings.sessionIntervalSeconds()));
		client.put("supported.flavors", settings.supportedFlavors());
		// The same list a second time, as the condition: the client waits
		// for an invoker for each flavor it is about to say it speaks.
		client.put("invokers.target", invokersFor(settings.supportedFlavors()));
		client.put("eventSource.target", "(ddsr.event.transport=" + settings.eventTransport() + ")");
		if (!settings.effectiveConsumerId().isBlank()) {
			client.put("consumer.id", settings.effectiveConsumerId());
		}
		plan.add(DerivedConfiguration.of(CLIENT_PID, Map.copyOf(client)));
		if (!settings.conditions().isEmpty() || !settings.startConditions().isEmpty()) {
			plan.add(DerivedConfiguration.of(CONDITIONS_PID,
					Map.of("conditions", settings.conditions().toArray(String[]::new),
							"start.conditions", settings.startConditions().toArray(String[]::new))));
		}
	}

	/**
	 * The filter over {@code fennec.invokers} that is satisfied once there
	 * is an invoker for every flavor in the list.
	 */
	static String invokersFor(String flavors) {
		StringBuilder all = new StringBuilder();
		int count = 0;
		for (String flavor : flavors.split(",")) {
			if (!flavor.isBlank()) {
				all.append("(fennec.invokers=").append(flavor.trim()).append(')');
				count++;
			}
		}
		return count == 1 ? all.toString() : "(&" + all + ")";
	}

	/**
	 * One admin per configuration type (#349), named after it — which is
	 * what makes another flavor another line here rather than a change to
	 * the admin, and what keeps a transport that goes from taking the
	 * others with it: each admin is its own condition.
	 *
	 * <p>An admin for a type the node exports binds that type's
	 * distribution; one for a type it only imports binds the distribution
	 * that exports nothing, so a node that calls over MQTT needs the
	 * invoker for it and not the bundle that serves over it. An admin for
	 * a type the node only exports imports nothing.
	 */
	private static void admins(List<DerivedConfiguration> plan, RsaSettings settings, boolean serves) {
		List<String> exports = serves ? settings.exports() : List.of();
		List<String> types = new ArrayList<>(exports);
		for (String type : settings.imports()) {
			if (!types.contains(type)) {
				types.add(type);
			}
		}
		for (String type : types) {
			plan.add(DerivedConfiguration.ofFactory(ADMIN_FACTORY, factoryName(type), Map.of(
					"remote.configs.supported", type,
					"distribution.target", exports.contains(type) ? "(ddsr.rsa.flavor=" + type + ")"
							: NO_DISTRIBUTION,
					"discovery.target", "(ddsr.rsa.flavor=" + settings.effectiveDiscoveryFlavor() + ")",
					"imports", String.valueOf(settings.imports().contains(type)))));
		}
	}

	/**
	 * Where this node serves, in the terms of the transport it serves
	 * over. One line per flavor, which is what #109 promised a second
	 * flavor would cost.
	 */
	private static void distribution(List<DerivedConfiguration> plan, RsaSettings settings, String type) {
		if (RsaSettings.MQTT.equals(type)) {
			Map<String, Object> mqtt = new LinkedHashMap<>();
			mqtt.put("broker.url", settings.mqttUrl());
			mqtt.put("topic.prefix", settings.topicPrefix());
			mqtt.put("content.type", settings.encoding());
			bearer(mqtt, settings.identity());
			plan.add(DerivedConfiguration.of(DISTRIBUTION_MQTT_PID, Map.copyOf(mqtt)));
			return;
		}
		if (RsaSettings.AMQP.equals(type)) {
			Map<String, Object> amqp = new LinkedHashMap<>();
			amqp.put("broker.url", settings.amqpUrl());
			amqp.put("content.type", settings.encoding());
			bearer(amqp, settings.identity());
			plan.add(DerivedConfiguration.of(DISTRIBUTION_AMQP_PID, Map.copyOf(amqp)));
			return;
		}
		if (!RsaSettings.REST.equals(type)) {
			// A type this node knows no distribution for: the admin waits
			// for one somebody else configures.
			return;
		}
		Map<String, Object> rest = new LinkedHashMap<>();
		rest.put("public.url", settings.effectivePublicUrl());
		bearer(rest, settings.identity());
		if (settings.maxBodyBytes() > 0) {
			rest.put(MAX_BODY_BYTES, String.valueOf(settings.maxBodyBytes()));
		}
		if (settings.callTimes().bodyTimeoutSeconds() != 0) {
			rest.put("body.timeout.seconds", String.valueOf(settings.callTimes().bodyTimeoutSeconds()));
		}
		if (settings.callTimes().answerTimeoutSeconds() != 0) {
			rest.put("answer.timeout.seconds", String.valueOf(settings.callTimes().answerTimeoutSeconds()));
		}
		failuresTold(rest, settings);
		plan.add(DerivedConfiguration.of(DISTRIBUTION_PID, Map.copyOf(rest)));
	}

	/**
	 * The scheme a guarded contract's flavor names, on every transport
	 * (REST, and MQTT/AMQP since #347): the same issuer the verifier
	 * checks, so what a consumer is told and what this node accepts cannot
	 * drift apart. Nothing for a node that verifies no tokens.
	 */
	private static void bearer(Map<String, Object> distribution, NodeIdentity identity) {
		if (identity.verifies()) {
			distribution.put("issuer", identity.issuer());
			distribution.put("audiences", identity.audiences().toArray(String[]::new));
			distribution.put("jwks.uri", identity.jwksUri());
			distribution.put("scope.claim", identity.scopeClaim());
		}
	}

	/**
	 * Who this node is (SECURITY.md §6), first in the plan: the token
	 * supplier and the verifier are there before the client calls the
	 * broker and before anything is served — and, the plan coming down in
	 * reverse, they go last. A node without an identity writes neither.
	 */
	private static void identity(List<DerivedConfiguration> plan, RsaSettings settings, boolean serves) {
		NodeIdentity identity = settings.identity();
		if (identity.callsWithToken()) {
			plan.add(DerivedConfiguration.of(OAUTH_PID, Map.of(
					"token.uri", identity.tokenUri(),
					"client.id", identity.clientId(),
					".client.secret", identity.clientSecret(),
					"scope", identity.scope())));
		}
		if (serves && identity.verifies()) {
			plan.add(DerivedConfiguration.of(VERIFIER_PID, Map.of(
					"issuer", identity.issuer(),
					"jwks.uri", identity.jwksUri(),
					"audiences", identity.audiences().toArray(String[]::new),
					"scope.claim", identity.scopeClaim(),
					"subject.claim", identity.subjectClaim())));
		}
	}

	/**
	 * How this node announces and hears.
	 *
	 * <p>Announcing is a publish to the broker either way — that is the
	 * one API it has. What the MQTT variant changes is where the events
	 * come from, so it brings the event transport with it and points the
	 * client at it. Writing both here is the point of a role
	 * configuration: a node that hears over MQTT while its client
	 * listens over SSE is two facts disagreeing, and nobody should have
	 * to keep them in step by hand.
	 */
	private static void discovery(List<DerivedConfiguration> plan, RsaSettings settings) {
		if (!settings.hearsOverMessaging()) {
			// What is heard is what can be called: a node that hears over
			// REST and calls over MQTT would otherwise pass over every
			// service that is reachable only that way (#391).
			plan.add(DerivedConfiguration.unlessPresent(CLIENT_REST_EVENTS_PID, Map.of(
					"flavors", settings.supportedFlavors())));
			plan.add(DerivedConfiguration.of(DISCOVERY_PID, Map.of(
					"broker.url", settings.brokerUrl())));
			return;
		}
		// One event transport for both protocols (#138): which one it
		// speaks is the scheme of the URL it is given, and the prefix is
		// said the way MQTT writes it — the transport spells it for AMQP.
		Map<String, Object> events = new LinkedHashMap<>();
		events.put("broker.url", settings.eventsUrl());
		events.put("topic.prefix", "ddsr/events");
		if (settings.mqttVersion() == 5) {
			events.put(MQTT_VERSION, "5");
		}
		reconnect(events, settings);
		events.putAll(mqttTls(settings.identity()));
		plan.add(DerivedConfiguration.of(CLIENT_MQTT_PID, Map.copyOf(events)));
		plan.add(DerivedConfiguration.of(settings.hearsOverAmqp() ? DISCOVERY_AMQP_PID : DISCOVERY_MQTT_PID,
				Map.of("broker.url", settings.brokerUrl())));
	}

	/**
	 * The node's certificate on its messaging connections (SECURITY.md
	 * §7d): the calls it makes over an announced MQTT or AMQP flavor,
	 * and — where it serves over one of them — the distribution's
	 * connection. One invoker and one distribution serve both protocols,
	 * so there is one configuration of each, wherever messaging is in play
	 * at all. With a certificate its CN is, over MQTT, the node's name on
	 * the reply topics, the user a broker's ACL names.
	 */
	private static void messagingConnections(List<DerivedConfiguration> plan, RsaSettings settings,
			boolean serves) {
		NodeIdentity identity = settings.identity();
		boolean servesOverMessaging = serves && settings.exportsOverMessaging();
		boolean messaging = settings.importsOverMessaging() || settings.hearsOverMessaging() || servesOverMessaging;
		// What the connections are told beside the certificate: how large
		// a document they carry (#219). A node with neither says nothing,
		// in a configuration that is there all the same: both require one
		// (#391).
		Map<String, Object> connection = new LinkedHashMap<>(mqttTls(identity));
		if (settings.maxBodyBytes() > 0) {
			connection.put(MAX_BODY_BYTES, String.valueOf(settings.maxBodyBytes()));
		}
		// And which MQTT they speak, where that is not the default (#138).
		// Said once on the role and here for every connection of the node:
		// one that hears over MQTT 5 and calls over 3.1.1 would work, and
		// would be nobody's intention.
		if (settings.mqttVersion() == 5) {
			connection.put(MQTT_VERSION, "5");
		}
		// And when they give up on their broker (#297), said once for all.
		reconnect(connection, settings);
		if (!messaging) {
			return;
		}
		// Where the invoker's tokens for providers come from (#345), as on
		// the REST transport: a provider whose messaging flavor names a
		// bearer scheme is called with a token in the envelope.
		// Without tokens the invoker's default (none) is what is meant, and
		// nothing needs saying.
		Map<String, Object> invoker = new LinkedHashMap<>(connection);
		if (identity.callsWithToken()) {
			invoker.put("provider.tokens.target", tokens(true));
		}
		// How long a call waits and how much of a broadcast is held (#394):
		// the invoker's alone, the serving side waits for nobody.
		CallTimes calls = settings.callTimes();
		sayIfSet(invoker, "reply.timeout.seconds", calls.replyTimeoutSeconds());
		sayIfSet(invoker, "connect.timeout.seconds", calls.connectTimeoutSeconds());
		sayIfSet(invoker, "broadcast.buffer", calls.broadcastBuffer());
		// The only brokers a user name and a password are ever shown to: a
		// flavor may name any other.
		invoker.put("credentials.brokers", settings.messagingBrokers().toArray(String[]::new));
		plan.add(connection(INVOKER_MESSAGING_PID, invoker));
		if (servesOverMessaging) {
			failuresTold(connection, settings);
			plan.add(connection(CONNECTION_MESSAGING_PID, connection));
		}
	}

	private static void failuresTold(Map<String, Object> serving, RsaSettings settings) {
		if (!settings.failuresTold().isEmpty()) {
			serving.put(FAILURES_TOLD, settings.failuresTold().toArray(String[]::new));
		}
	}

	/** With nothing to say about a connection the role only sees to it that there is a configuration. */
	private static DerivedConfiguration connection(String pid, Map<String, Object> properties) {
		return properties.isEmpty() ? DerivedConfiguration.unlessPresent(pid, Map.of())
				: DerivedConfiguration.of(pid, Map.copyOf(properties));
	}

	private static void sayIfSet(Map<String, Object> configuration, String key, int value) {
		if (value > 0) {
			configuration.put(key, String.valueOf(value));
		}
	}

	private static void reconnect(Map<String, Object> connection, RsaSettings settings) {
		if (settings.reconnectMaxAttempts() >= 0) {
			connection.put(RECONNECT_MAX_ATTEMPTS, String.valueOf(settings.reconnectMaxAttempts()));
		}
		if (settings.reconnectMaxDelaySeconds() > 0) {
			connection.put(RECONNECT_MAX_DELAY, String.valueOf(settings.reconnectMaxDelaySeconds()));
		}
	}

	/** When a connection gives up on its broker (#297) — the same keys on every part that opens one. */
	static final String RECONNECT_MAX_ATTEMPTS = "reconnect.max.attempts";

	static final String RECONNECT_MAX_DELAY = "reconnect.max.delay.seconds";

	/** Which MQTT a connection speaks — the same key on every part that opens one. */
	static final String MQTT_VERSION = "mqtt.version";

	/** The largest body a node takes — the same key on every part that reads one. */
	static final String FAILURES_TOLD = "failures.told";

	static final String MAX_BODY_BYTES = "max.body.bytes";

	/** What every part reads of a document when nobody names a limit. */
	private static final long DEFAULT_BODY_BYTES = 1024 * 1024;

	/**
	 * The target that selects a token supplier by what it says it is
	 * ({@code TokenSupplier.KIND} in the api bundle; spelled out because
	 * this bundle writes configurations and depends on none of the
	 * bundles it configures).
	 */
	private static String tokens(boolean shown) {
		return "(fennec.tokens=" + (shown ? "oauth" : "none") + ")";
	}

	private static Map<String, Object> mqttTls(NodeIdentity identity) {
		if (!identity.hasTls()) {
			return Map.of();
		}
		return Map.of(
				"tls.keystore", identity.keyStore(),
				".tls.keystore.password", identity.keyStorePassword(),
				"tls.truststore", identity.trustStore(),
				".tls.truststore.password", identity.trustStorePassword());
	}

	/**
	 * A factory configuration's name shows up in logs and in the
	 * Configurator's own {@code pid~name} spelling, so the flavor's dots
	 * become dashes: {@code fennec.rest} names the admin
	 * {@code …rsa~fennec-rest}.
	 */
	static String factoryName(String flavor) {
		return flavor.replaceAll("[^A-Za-z0-9_-]", "-");
	}

	private static DerivedConfiguration topology(RsaSettings settings) {
		Map<String, Object> topology = new LinkedHashMap<>();
		topology.put("policy", settings.exportPolicy());
		topology.put("import.policy", settings.importPolicy());
		if (!settings.importInterfaces().isEmpty()) {
			topology.put("import.interfaces", settings.importInterfaces().toArray(String[]::new));
		}
		return DerivedConfiguration.of(TOPOLOGY_PID, topology);
	}
}
