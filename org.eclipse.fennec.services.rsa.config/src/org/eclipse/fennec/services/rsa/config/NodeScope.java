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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps the parts of one node together (#397).
 *
 * <p>A plan is derived as if the framework were one node, and where it is,
 * the plan stays as it is. For a named node every entry becomes a factory
 * configuration of that name, says the name as {@value #PROPERTY}, and
 * gets a target at every reference to another part of the node.
 */
final class NodeScope {

	/** {@code FennecNode.PROPERTY} of the api bundle, spelled out: this bundle depends on none it configures. */
	static final String PROPERTY = "fennec.node";

	private static final String OVER_REST = "(ddsr.broker.transport=rest)";

	private static final String ANY = "";

	/** By PID, the references to other parts of the node and what else each selects by. */
	private static final Map<String, Map<String, String>> REFERENCES = Map.ofEntries(
			Map.entry(Derivation.CLIENT_REST_PID, Map.of("transport", ANY, "payloadModels", ANY)),
			Map.entry(Derivation.CLIENT_REST_EVENTS_PID, Map.of("transport", ANY)),
			Map.entry(Derivation.CLIENT_PID, Map.of("implementations", OVER_REST, "sessions", OVER_REST,
					"lookup", OVER_REST, "catalog", OVER_REST, "invoker", ANY, "invokerProvider", ANY)),
			Map.entry(Derivation.CONDITIONS_PID, Map.of("client", ANY, "proxies", ANY, "conditions", ANY)),
			Map.entry(Derivation.DISCOVERY_PID, Map.of("client", ANY, "catalog", OVER_REST)),
			Map.entry(Derivation.DISCOVERY_MQTT_PID, Map.of("client", ANY, "catalog", OVER_REST,
					"events", "(ddsr.event.transport=mqtt)")),
			Map.entry(Derivation.DISCOVERY_AMQP_PID, Map.of("client", ANY, "catalog", OVER_REST,
					"events", "(ddsr.event.transport=amqp)")),
			Map.entry(Derivation.DISTRIBUTION_MQTT_PID, Map.of("distribution", ANY)),
			Map.entry(Derivation.DISTRIBUTION_AMQP_PID, Map.of("distribution", ANY)),
			Map.entry(Derivation.ADMIN_FACTORY, Map.of("models", ANY, "client", ANY, "proxies", ANY)),
			Map.entry(Derivation.TOPOLOGY_PID, Map.of("admins", ANY, "discoveries", ANY)));

	/** Targets the derivation states itself and that select a part of the node. */
	private static final List<String> STATED = List.of("invokers.target", "eventSource.target",
			"distribution.target", "discovery.target", "broker.tokens.target", "provider.tokens.target");

	/** What the framework has once and every node may select: nothing exported, no token. */
	private static final List<String> SHARED = List.of(Derivation.NO_DISTRIBUTION, "(fennec.tokens=none)");

	private NodeScope() {
	}

	/** @param node the node's name, or {@code null} where the framework is one node */
	static List<DerivedConfiguration> scope(List<DerivedConfiguration> plan, String node) {
		return node == null ? plan : plan.stream().map(entry -> scope(entry, node)).toList();
	}

	private static DerivedConfiguration scope(DerivedConfiguration entry, String node) {
		if (Derivation.SJRWS_WHITEBOARD_PID.equals(entry.pid())) {
			// Not a factory, and only one node manages HTTP.
			return entry;
		}
		Map<String, Object> properties = new LinkedHashMap<>(entry.properties());
		for (String key : STATED) {
			if (properties.get(key) instanceof String target && !SHARED.contains(target)) {
				properties.put(key, within(target, node));
			}
		}
		REFERENCES.getOrDefault(entry.pid(), Map.of())
				.forEach((reference, target) -> properties.put(reference + ".target", within(target, node)));
		if (Derivation.EOBJECT_REGISTRY_FACTORY.equals(entry.pid())) {
			properties.put("name", contracts(node));
		}
		if (Derivation.LOCAL_REGISTRY_PID.equals(entry.pid())) {
			String own = "(emf.eobject.registry.name=" + contracts(node) + ")";
			properties.put("contracts.target", own);
			properties.put("writer.target", own);
		}
		properties.put(PROPERTY, node);
		return new DerivedConfiguration(entry.pid(), entry.isFactory() ? node + "-" + entry.name() : node,
				Map.copyOf(properties), entry.yields());
	}

	private static String contracts(String node) {
		return "ddsr.contracts." + node;
	}

	private static String within(String target, String node) {
		String member = "(" + PROPERTY + "=" + node + ")";
		return target.isEmpty() ? member : "(&" + target + member + ")";
	}

	/**
	 * The node a role configuration is for: what stands behind the
	 * {@code ~} of its PID, or {@code null} for the role's plain PID.
	 */
	static String nodeOf(Map<String, ?> configuration) {
		Object factory = configuration.get("service.factoryPid");
		Object pid = configuration.get("service.pid");
		if (factory == null || !(pid instanceof String full) || !full.startsWith(factory + "~")) {
			return factory == null ? null : Derivation.factoryName(String.valueOf(pid));
		}
		// It ends up in filters, client ids and configuration names.
		return Derivation.factoryName(full.substring(factory.toString().length() + 1));
	}
}
