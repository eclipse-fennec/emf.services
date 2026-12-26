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
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Several nodes in one framework (#397): what a name makes of a derived plan. */
class NodeScopeTest {

	private static RsaSettings consumer() {
		return new RsaSettings("http://broker:8887/ddsr/rest", "", "", 0, "", "", false, "", "devices", "1.0.0",
				"fennec.mqtt", "manual", "promiscuous", 30, 600, "", "ssl://broker:8883", "ddsr/rpc", "",
				"fennec.rest");
	}

	private static Map<String, Object> of(List<DerivedConfiguration> plan, String label) {
		return plan.stream().filter(entry -> entry.label().equals(label)).findFirst().orElseThrow().properties();
	}

	@Test
	@DisplayName("a named node writes only configurations of its own name, each saying which node it is")
	void everythingIsNamed() {
		List<DerivedConfiguration> plan = NodeScope.scope(Derivation.forConsumer(consumer()), "matter");

		assertThat(plan).allSatisfy(entry -> {
			assertThat(entry.name()).startsWith("matter");
			assertThat(entry.properties()).containsEntry("fennec.node", "matter");
		});
		assertThat(plan).extracting(DerivedConfiguration::label).contains(
				"org.eclipse.fennec.services.client~matter",
				"org.eclipse.fennec.services.client.messaging.invoker~matter",
				"org.eclipse.fennec.services.rsa~matter-fennec-mqtt");
	}

	@Test
	@DisplayName("its parts select each other, and what the framework has once stays selectable")
	void partsSelectEachOther() {
		List<DerivedConfiguration> plan = NodeScope.scope(Derivation.forConsumer(consumer()), "matter");

		assertThat(of(plan, "org.eclipse.fennec.services.client~matter"))
				.containsEntry("invokers.target", "(&(fennec.invokers=MQTT)(fennec.node=matter))")
				.containsEntry("invoker.target", "(fennec.node=matter)")
				.containsEntry("sessions.target", "(&(ddsr.broker.transport=rest)(fennec.node=matter))");
		assertThat(of(plan, "org.eclipse.fennec.services.rsa~matter-fennec-mqtt"))
				.containsEntry("client.target", "(fennec.node=matter)")
				.containsEntry("distribution.target", Derivation.NO_DISTRIBUTION);
		assertThat(of(plan, "org.eclipse.fennec.services.client.rest~matter"))
				.containsEntry("broker.tokens.target", "(fennec.tokens=none)");
		assertThat(of(plan, "org.eclipse.fennec.services.rsa.registry~matter"))
				.containsEntry("contracts.target", "(emf.eobject.registry.name=ddsr.contracts.matter)");
	}

	@Test
	@DisplayName("the conditions a node follows are asked for by its own client, and nothing is written without any (#407)")
	void conditions() {
		String pid = "org.eclipse.fennec.conditions.client";
		assertThat(Derivation.forConsumer(consumer())).extracting(DerivedConfiguration::pid).doesNotContain(pid);

		RsaSettings following = consumer().withConditions(List.of(" shop", "", "shop"), List.of("portal "));
		assertThat(of(Derivation.forConsumer(following), pid)).containsOnlyKeys("conditions", "start.conditions")
				.containsEntry("start.conditions", new String[] { "portal" })
				.containsEntry("conditions", new String[] { "shop" });
		assertThat(of(NodeScope.scope(Derivation.forConsumer(following), "matter"), pid + "~matter"))
				.containsEntry("client.target", "(fennec.node=matter)")
				.containsEntry("proxies.target", "(fennec.node=matter)")
				.containsEntry("conditions.target", "(fennec.node=matter)");
	}

	@Test
	@DisplayName("where the framework is one node, the plan is what was derived")
	void oneNode() {
		List<DerivedConfiguration> derived = Derivation.forConsumer(consumer());

		assertThat(NodeScope.scope(derived, null)).isEqualTo(derived);
	}

	@Test
	@DisplayName("the node is what stands behind the ~ of the role's PID")
	void theNameOfANode() {
		assertThat(NodeScope.nodeOf(Map.of("service.pid", RsaConsumer.PID))).isNull();
		assertThat(NodeScope.nodeOf(Map.of("service.pid", RsaConsumer.PID + "~matter",
				"service.factoryPid", RsaConsumer.PID))).isEqualTo("matter");
		assertThat(NodeScope.nodeOf(Map.of("service.pid", RsaConsumer.PID + "~a(b)*",
				"service.factoryPid", RsaConsumer.PID))).isEqualTo("a-b--");
	}
}
