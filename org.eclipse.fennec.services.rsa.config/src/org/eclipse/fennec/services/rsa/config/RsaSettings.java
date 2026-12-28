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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.osgi.service.component.ComponentException;

/**
 * What a node states about itself, as a value a test can build
 * without a running framework.
 *
 * <p>Everything a deployment has to decide is here, and everything that
 * follows from a decision is not: the public URL derives from the port
 * and the context path unless something states it, the discovery's
 * broker URL is the client's broker URL because discovery talks to the
 * broker through that very client, and the model registry's name is
 * boilerplate that cannot be anything else.
 *
 * @param brokerUrl where the DDSR broker is
 * @param publicUrl the address consumers should dial, or empty to derive it
 * @param publicHost the host to derive the public URL from, or empty for localhost
 * @param httpPort the port this node serves on
 * @param httpHost the interface to bind, usually {@code 0.0.0.0}
 * @param contextPath the servlet context, without slashes
 * @param manageHttp whether this node writes the HTTP and whiteboard configurations
 * @param httpId the id that ties the whiteboard to the HTTP runtime
 * @param registryName the name of this node's local service registry
 * @param defaultVersion the version a contract gets when it names none
 * @param flavor the RSA configuration type, e.g. {@code fennec.rest}
 * @param exportPolicy the topology manager's export policy
 * @param importPolicy the topology manager's import policy
 * @param heartbeatSeconds how often a provider says it is still there
 * @param sessionIntervalSeconds the consumer session interval, 0 to switch it off
 * @param consumerId how this node names itself to the broker
 * @param identity who this node is to its identity provider (SECURITY.md §6)
 * @param amqpUrl the AMQP broker a node that serves over {@code fennec.amqp} listens on
 * @param encoding the content type calls served over a messaging broker are encoded in; empty is XMI
 * @param maxBodyBytes how large the body of a call may be, in either direction; 0 is the default of one megabyte
 * @param mqttVersion which MQTT this node's MQTT connections speak: 3 (3.1.1, the default) or 5
 * @param reconnectMaxAttempts failed connect attempts in a row after which a messaging connection of
 *        this node gives up (#297); 0 never, less than 0 the library's default
 * @param reconnectMaxDelaySeconds the longest wait between two connect attempts; 0 or less the
 *        library's default
 * @param exportFlavors the configuration types this node serves over, comma-separated; empty is
 *        {@code flavor} (#349)
 * @param importFlavors the configuration types this node imports and calls, comma-separated; empty
 *        is {@code flavor} (#349)
 * @param callTimes what the messaging invoker is told about waiting and buffering (#394)
 * @param conditions the conditions at the broker this node follows (#407); empty is none, and then
 *        nothing is configured for them
 * @param startConditions those it needs for its start only (#414)
 * @param failuresTold exception classes whose message callers get though no contract declares them
 * @param importInterfaces the interfaces this node may import, or packages as {@code com.acme.api.*};
 *        empty is every one somebody waits for
 */
public record RsaSettings(
		String brokerUrl,
		String publicUrl,
		String publicHost,
		int httpPort,
		String httpHost,
		String contextPath,
		boolean manageHttp,
		String httpId,
		String registryName,
		String defaultVersion,
		String flavor,
		String exportPolicy,
		String importPolicy,
		long heartbeatSeconds,
		long sessionIntervalSeconds,
		String consumerId,
		String mqttUrl,
		String topicPrefix,
		String exportFlavors,
		String discoveryFlavor,
		NodeIdentity identity,
		String amqpUrl,
		String encoding,
		long maxBodyBytes,
		int mqttVersion,
		int reconnectMaxAttempts,
		long reconnectMaxDelaySeconds,
		String importFlavors,
		CallTimes callTimes,
		List<String> conditions,
		List<String> startConditions,
		List<String> failuresTold,
		List<String> importInterfaces) {

	/** Where RabbitMQ listens when nobody says otherwise. */
	public static final String DEFAULT_AMQP_URL = "amqp://localhost:5672";

	public RsaSettings {
		identity = identity == null ? NodeIdentity.NONE : identity;
		amqpUrl = amqpUrl == null || amqpUrl.isBlank() ? DEFAULT_AMQP_URL : amqpUrl.strip();
		encoding = encoding == null ? "" : encoding.strip();
		mqttVersion = mqttVersion == 5 ? 5 : 3;
		importFlavors = importFlavors == null ? "" : importFlavors.strip();
		callTimes = callTimes == null ? CallTimes.DEFAULTS : callTimes;
		conditions = ids(conditions);
		startConditions = ids(startConditions);
		failuresTold = ids(failuresTold);
		importInterfaces = ids(importInterfaces);
	}

	private static List<String> ids(List<String> named) {
		return named == null ? List.of()
				: named.stream().map(String::strip).filter(id -> !id.isEmpty()).distinct().toList();
	}

	/** A node that does not say where its AMQP broker is — every node before #138. */
	public RsaSettings(String brokerUrl, String publicUrl, String publicHost, int httpPort, String httpHost,
			String contextPath, boolean manageHttp, String httpId, String registryName, String defaultVersion,
			String flavor, String exportPolicy, String importPolicy, long heartbeatSeconds,
			long sessionIntervalSeconds, String consumerId, String mqttUrl, String topicPrefix,
			String exportFlavors, String discoveryFlavor, NodeIdentity identity) {
		this(brokerUrl, publicUrl, publicHost, httpPort, httpHost, contextPath, manageHttp, httpId, registryName,
				defaultVersion, flavor, exportPolicy, importPolicy, heartbeatSeconds, sessionIntervalSeconds,
				consumerId, mqttUrl, topicPrefix, exportFlavors, discoveryFlavor, identity, null, null, 0, 3, -1, -1, "",
				CallTimes.DEFAULTS, List.of(), List.of(), List.of(), List.of());
	}

	/** The same node, with its AMQP broker named. */
	public RsaSettings withAmqpUrl(String url) {
		return new RsaSettings(brokerUrl, publicUrl, publicHost, httpPort, httpHost, contextPath, manageHttp,
				httpId, registryName, defaultVersion, flavor, exportPolicy, importPolicy, heartbeatSeconds,
				sessionIntervalSeconds, consumerId, mqttUrl, topicPrefix, exportFlavors, discoveryFlavor,
				identity, url, encoding, maxBodyBytes, mqttVersion, reconnectMaxAttempts,
				reconnectMaxDelaySeconds, importFlavors, callTimes, conditions, startConditions, failuresTold,
				importInterfaces);
	}

	/**
	 * The same node, with the encoding of what it serves over a
	 * messaging broker named. An exported interface has no contract
	 * document to say it, so the role may.
	 */
	public RsaSettings withEncoding(String contentType) {
		return new RsaSettings(brokerUrl, publicUrl, publicHost, httpPort, httpHost, contextPath, manageHttp,
				httpId, registryName, defaultVersion, flavor, exportPolicy, importPolicy, heartbeatSeconds,
				sessionIntervalSeconds, consumerId, mqttUrl, topicPrefix, exportFlavors, discoveryFlavor,
				identity, amqpUrl, contentType, maxBodyBytes, mqttVersion, reconnectMaxAttempts,
				reconnectMaxDelaySeconds, importFlavors, callTimes, conditions, startConditions, failuresTold,
				importInterfaces);
	}

	/**
	 * The same node, with the largest body it takes named (#219): what a
	 * provider reads of a call, and what a consumer reads of an answer
	 * that came over a messaging broker. Zero or less is the default.
	 */
	public RsaSettings withMaxBodyBytes(long bytes) {
		return new RsaSettings(brokerUrl, publicUrl, publicHost, httpPort, httpHost, contextPath, manageHttp,
				httpId, registryName, defaultVersion, flavor, exportPolicy, importPolicy, heartbeatSeconds,
				sessionIntervalSeconds, consumerId, mqttUrl, topicPrefix, exportFlavors, discoveryFlavor,
				identity, amqpUrl, encoding, Math.max(0, bytes), mqttVersion, reconnectMaxAttempts,
				reconnectMaxDelaySeconds, importFlavors, callTimes, conditions, startConditions, failuresTold,
				importInterfaces);
	}

	/**
	 * The same node, speaking this MQTT version on its MQTT connections
	 * (#138): 3 for MQTT 3.1.1, 5 for MQTT 5. Anything else is 3.
	 */
	public RsaSettings withMqttVersion(int version) {
		return new RsaSettings(brokerUrl, publicUrl, publicHost, httpPort, httpHost, contextPath, manageHttp,
				httpId, registryName, defaultVersion, flavor, exportPolicy, importPolicy, heartbeatSeconds,
				sessionIntervalSeconds, consumerId, mqttUrl, topicPrefix, exportFlavors, discoveryFlavor,
				identity, amqpUrl, encoding, maxBodyBytes, version == 5 ? 5 : 3, reconnectMaxAttempts,
				reconnectMaxDelaySeconds, importFlavors, callTimes, conditions, startConditions, failuresTold,
				importInterfaces);
	}

	/**
	 * The same node, giving up on its messaging brokers as this says
	 * (#297): every MQTT and AMQP connection of the node is told the
	 * same, as it is told its MQTT version.
	 */
	public RsaSettings withReconnect(int maxAttempts, long maxDelaySeconds) {
		return new RsaSettings(brokerUrl, publicUrl, publicHost, httpPort, httpHost, contextPath, manageHttp,
				httpId, registryName, defaultVersion, flavor, exportPolicy, importPolicy, heartbeatSeconds,
				sessionIntervalSeconds, consumerId, mqttUrl, topicPrefix, exportFlavors, discoveryFlavor,
				identity, amqpUrl, encoding, maxBodyBytes, mqttVersion, maxAttempts, maxDelaySeconds, importFlavors, callTimes, conditions, startConditions, failuresTold,
				importInterfaces);
	}

	/**
	 * The same node, importing and calling over these configuration types
	 * (#349), comma-separated: what its client asks the broker for, which
	 * invokers it waits for, and which admins import. Empty is
	 * {@link #flavor()}.
	 */
	public RsaSettings withImportFlavors(String flavors) {
		return new RsaSettings(brokerUrl, publicUrl, publicHost, httpPort, httpHost, contextPath, manageHttp,
				httpId, registryName, defaultVersion, flavor, exportPolicy, importPolicy, heartbeatSeconds,
				sessionIntervalSeconds, consumerId, mqttUrl, topicPrefix, exportFlavors, discoveryFlavor,
				identity, amqpUrl, encoding, maxBodyBytes, mqttVersion, reconnectMaxAttempts,
				reconnectMaxDelaySeconds, flavors, callTimes, conditions, startConditions, failuresTold,
				importInterfaces);
	}

	/**
	 * The same node, following these conditions at the broker (#407).
	 *
	 * @param startIds those it needs for its start only (#414)
	 */
	public RsaSettings withConditions(List<String> ids, List<String> startIds) {
		return new RsaSettings(brokerUrl, publicUrl, publicHost, httpPort, httpHost, contextPath, manageHttp,
				httpId, registryName, defaultVersion, flavor, exportPolicy, importPolicy, heartbeatSeconds,
				sessionIntervalSeconds, consumerId, mqttUrl, topicPrefix, exportFlavors, discoveryFlavor,
				identity, amqpUrl, encoding, maxBodyBytes, mqttVersion, reconnectMaxAttempts,
				reconnectMaxDelaySeconds, importFlavors, callTimes, ids, startIds, failuresTold,
				importInterfaces);
	}

	/** The same node, telling its callers the message of these exception classes though no contract declares them. */
	public RsaSettings withFailuresTold(List<String> classes) {
		return new RsaSettings(brokerUrl, publicUrl, publicHost, httpPort, httpHost, contextPath, manageHttp,
				httpId, registryName, defaultVersion, flavor, exportPolicy, importPolicy, heartbeatSeconds,
				sessionIntervalSeconds, consumerId, mqttUrl, topicPrefix, exportFlavors, discoveryFlavor,
				identity, amqpUrl, encoding, maxBodyBytes, mqttVersion, reconnectMaxAttempts,
				reconnectMaxDelaySeconds, importFlavors, callTimes, conditions, startConditions, classes,
				importInterfaces);
	}

	/** The same node, importing these interfaces and no others. */
	public RsaSettings withImportInterfaces(List<String> names) {
		return new RsaSettings(brokerUrl, publicUrl, publicHost, httpPort, httpHost, contextPath, manageHttp,
				httpId, registryName, defaultVersion, flavor, exportPolicy, importPolicy, heartbeatSeconds,
				sessionIntervalSeconds, consumerId, mqttUrl, topicPrefix, exportFlavors, discoveryFlavor,
				identity, amqpUrl, encoding, maxBodyBytes, mqttVersion, reconnectMaxAttempts,
				reconnectMaxDelaySeconds, importFlavors, callTimes, conditions, startConditions, failuresTold,
				names);
	}

	/**
	 * What a node is told about how long its calls may take: its messaging
	 * invoker about those it makes (#394), its REST distribution about
	 * those it serves. Zero leaves the default of the part, and is not
	 * said.
	 *
	 * @param replyTimeoutSeconds how long a call waits for its answer
	 * @param connectTimeoutSeconds how long it waits for the connection to the messaging broker
	 * @param broadcastBuffer how many values of a broadcast the node holds before the contract's
	 *            overflow policy decides
	 * @param bodyTimeoutSeconds how long a request body may take to arrive over REST; negative for no limit
	 * @param answerTimeoutSeconds how long a served method that answers later may take over REST; negative
	 *            for no limit
	 */
	public record CallTimes(int replyTimeoutSeconds, int connectTimeoutSeconds, int broadcastBuffer,
			int bodyTimeoutSeconds, int answerTimeoutSeconds) {

		/** What only the calling side is told. */
		public CallTimes(int replyTimeoutSeconds, int connectTimeoutSeconds, int broadcastBuffer) {
			this(replyTimeoutSeconds, connectTimeoutSeconds, broadcastBuffer, 0, 0);
		}

		/** Nothing said: the invoker's defaults. */
		public static final CallTimes DEFAULTS = new CallTimes(0, 0, 0);
	}

	/** The same node, its calls over a messaging broker waiting and buffering as this says (#394). */
	public RsaSettings withCallTimes(CallTimes times) {
		return new RsaSettings(brokerUrl, publicUrl, publicHost, httpPort, httpHost, contextPath, manageHttp,
				httpId, registryName, defaultVersion, flavor, exportPolicy, importPolicy, heartbeatSeconds,
				sessionIntervalSeconds, consumerId, mqttUrl, topicPrefix, exportFlavors, discoveryFlavor,
				identity, amqpUrl, encoding, maxBodyBytes, mqttVersion, reconnectMaxAttempts,
				reconnectMaxDelaySeconds, importFlavors, times, conditions, startConditions, failuresTold,
				importInterfaces);
	}

	/** A node without an identity — what every node was before SECURITY.md §6. */
	public RsaSettings(String brokerUrl, String publicUrl, String publicHost, int httpPort, String httpHost,
			String contextPath, boolean manageHttp, String httpId, String registryName, String defaultVersion,
			String flavor, String exportPolicy, String importPolicy, long heartbeatSeconds,
			long sessionIntervalSeconds, String consumerId, String mqttUrl, String topicPrefix,
			String exportFlavors, String discoveryFlavor) {
		this(brokerUrl, publicUrl, publicHost, httpPort, httpHost, contextPath, manageHttp, httpId, registryName,
				defaultVersion, flavor, exportPolicy, importPolicy, heartbeatSeconds, sessionIntervalSeconds,
				consumerId, mqttUrl, topicPrefix, exportFlavors, discoveryFlavor, NodeIdentity.NONE);
	}

	/**
	 * The consumer id, or the client id when none is said: on a broker in
	 * mode bearer a session belongs to the name the token carries, so a
	 * node with an identity is that name unless told otherwise.
	 */
	public String effectiveConsumerId() {
		return consumerId == null || consumerId.isBlank() ? identity.clientId() : consumerId;
	}

	/** Whether {@code broker.authentication} says certificate; a word it does not know is refused. */
	static boolean byCertificate(String stated) {
		return switch (stated.strip()) {
		case "certificate" -> true;
		case "token", "" -> false;
		default -> throw new ComponentException(
				"[DDSR] broker.authentication is '" + stated + "', expected token or certificate");
		};
	}

	/** {@code mqtt.version} as it is stated; one that does not exist is refused, not replaced by another. */
	static int knownMqttVersion(int stated) {
		if (stated != 3 && stated != 5) {
			throw new ComponentException("[DDSR] mqtt.version is " + stated + ", expected 3 (3.1.1) or 5");
		}
		return stated;
	}

	/** The configuration types this node knows how to serve over. */
	public static final String REST = "fennec.rest";

	/** And the second one (#98). */
	public static final String MQTT = "fennec.mqtt";

	/** And the third (#138). */
	public static final String AMQP = "fennec.amqp";

	/**
	 * Which configuration types this node <em>exports</em> over (#349):
	 * one distribution and one admin each. Empty says {@link #flavor()},
	 * so a node that speaks one transport says it once.
	 */
	public List<String> exports() {
		return listOr(exportFlavors, flavor);
	}

	/**
	 * Which configuration types this node <em>imports</em> and calls over
	 * (#349): the flavors its client asks the broker for and waits for an
	 * invoker of, and an admin each that imports. Independent of what it
	 * exports — a node may serve over REST and call a service that is only
	 * offered over MQTT. Empty says {@link #flavor()}.
	 */
	public List<String> imports() {
		return listOr(importFlavors, flavor);
	}

	/** Every configuration type this node has an admin for: what it exports, then what else it imports. */
	public List<String> admins() {
		Set<String> types = new LinkedHashSet<>(exports());
		types.addAll(imports());
		return List.copyOf(types);
	}

	/** Whether this node serves over a messaging broker at all. */
	public boolean exportsOverMessaging() {
		return exports().contains(MQTT) || exports().contains(AMQP);
	}

	/** Whether it calls over a messaging broker at all. */
	public boolean importsOverMessaging() {
		return imports().contains(MQTT) || imports().contains(AMQP);
	}

	/**
	 * The entries of a comma-separated list, or the fallback alone when it
	 * names none. A list may arrive split already (a configuration's
	 * {@code String[]}) and joined again, so commas are the one separator.
	 */
	private static List<String> listOr(String list, String fallback) {
		Set<String> entries = new LinkedHashSet<>();
		if (list != null) {
			for (String entry : list.split(",")) {
				if (!entry.isBlank()) {
					entries.add(entry.strip());
				}
			}
		}
		if (entries.isEmpty() && fallback != null && !fallback.isBlank()) {
			entries.add(fallback.strip());
		}
		return List.copyOf(entries);
	}

	/**
	 * Which transport this node announces and hears over; {@link #flavor()}
	 * unless said.
	 *
	 * <p>No exception for AMQP any more (#138): the broker's events
	 *      travel over an AMQP broker as they do over an MQTT one, so a
	 *      node whose one flavor is AMQP hears over AMQP. A deployment
	 *      whose registry publishes no events there says
	 *      {@code discovery.flavor=fennec.rest}.
	 */
	public String effectiveDiscoveryFlavor() {
		return discoveryFlavor == null || discoveryFlavor.isBlank() ? flavor : discoveryFlavor.strip();
	}

	/** Whether this node serves over HTTP and therefore needs one. */
	public boolean servesOverRest() {
		return exports().contains(REST);
	}

	/** Whether the broker's events reach this node over MQTT. */
	public boolean hearsOverMqtt() {
		return MQTT.equals(effectiveDiscoveryFlavor());
	}

	/** Whether the broker's events reach this node over AMQP. */
	public boolean hearsOverAmqp() {
		return AMQP.equals(effectiveDiscoveryFlavor());
	}

	/** Whether they reach it over a messaging broker at all. */
	public boolean hearsOverMessaging() {
		return hearsOverMqtt() || hearsOverAmqp();
	}

	/** The messaging brokers this node talks to by its own configuration: for its events and its flavors. */
	public List<String> messagingBrokers() {
		Set<String> types = new LinkedHashSet<>(admins());
		types.add(effectiveDiscoveryFlavor());
		List<String> brokers = new ArrayList<>();
		if (types.contains(MQTT)) {
			brokers.add(mqttUrl);
		}
		if (types.contains(AMQP)) {
			brokers.add(amqpUrl);
		}
		return brokers;
	}

	/**
	 * What the client's event source says it is — the value of
	 * {@code ddsr.event.transport} the client is pointed at.
	 */
	public String eventTransport() {
		return hearsOverMqtt() ? "mqtt" : hearsOverAmqp() ? "amqp" : "rest";
	}

	/** The messaging broker the events arrive from, for a node that hears over one. */
	public String eventsUrl() {
		return hearsOverAmqp() ? amqpUrl : mqttUrl;
	}

	/**
	 * The flavors this node tells the broker it speaks, as the client
	 * wants them: the kinds of what it imports (#349).
	 *
	 * <p>Not a detail: a lookup filters by what the consumer says it can
	 * speak, so a node that says REST is never shown a service reachable
	 * only over MQTT — and nothing anywhere reports that, because from
	 * the broker's side nothing went wrong. What it serves over and how it
	 * hears the broker's events say nothing about what it calls.
	 */
	public String supportedFlavors() {
		Set<String> kinds = new LinkedHashSet<>();
		for (String type : imports()) {
			kinds.add(kindOf(type));
		}
		kinds.remove(null);
		return kinds.isEmpty() ? "REST" : String.join(",", kinds);
	}

	/** The model's name for a configuration type, or null for one we have none for. */
	private static String kindOf(String configType) {
		if (REST.equals(configType)) {
			return "REST";
		}
		if (AMQP.equals(configType)) {
			return "AMQP";
		}
		return MQTT.equals(configType) ? "MQTT" : null;
	}

	/**
	 * The address this node tells consumers to dial.
	 *
	 * <p>Derived from the very values that configure the HTTP runtime, so
	 * the two cannot disagree by construction. A deployment behind a
	 * reverse proxy states {@link #publicUrl()} instead, which is the one
	 * case where they legitimately differ.
	 */
	public String effectivePublicUrl() {
		if (!publicUrl.isBlank()) {
			return trimTrailingSlash(publicUrl.strip());
		}
		String host = publicHost.isBlank() ? "localhost" : publicHost.strip();
		String context = trimSlashes(contextPath);
		return "http://" + host + ":" + httpPort + (context.isEmpty() ? "" : "/" + context);
	}

	/** The context path as the HTTP runtime wants it: no slashes around it. */
	public String effectiveContextPath() {
		return trimSlashes(contextPath);
	}

	private static String trimSlashes(String value) {
		String trimmed = value == null ? "" : value.strip();
		while (trimmed.startsWith("/")) {
			trimmed = trimmed.substring(1);
		}
		return trimTrailingSlash(trimmed);
	}

	private static String trimTrailingSlash(String value) {
		String trimmed = value;
		while (trimmed.endsWith("/")) {
			trimmed = trimmed.substring(0, trimmed.length() - 1);
		}
		return trimmed;
	}
}
