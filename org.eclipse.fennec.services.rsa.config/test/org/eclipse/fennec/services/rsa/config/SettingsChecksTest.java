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
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * What a node says before anything comes up, and what it only
 * mentions.
 */
class SettingsChecksTest {

	private static RsaSettings with(String brokerUrl, String policy, String registryName) {
		return new RsaSettings(brokerUrl, "", "", 9095, "0.0.0.0", "services", true, "ddsrHttp",
				registryName, "1.0.0", "fennec.rest", policy, "promiscuous", 30, 0, "", "tcp://localhost:1883", "ddsr/rpc", "", "");
	}

	@Test
	@DisplayName("conditions without the bundle that follows them are pointed out")
	void conditionsWithoutTheirBundle() {
		RsaSettings plain = with("http://broker:8887/ddsr/rest", "promiscuous", "node-a");
		RsaSettings following = plain.withConditions(List.of(), List.of("portal"));

		assertThat(SettingsChecks.withoutBundle(following, Set.of("some.bundle")))
				.singleElement().asString().contains("org.eclipse.fennec.conditions.client is not installed");
		assertThat(SettingsChecks.withoutBundle(following, Set.of("org.eclipse.fennec.conditions.client"))).isEmpty();
		assertThat(SettingsChecks.withoutBundle(plain, Set.of())).isEmpty();
	}

	@Test
	@DisplayName("a usable provider configuration has nothing to report")
	void silentWhenSound() {
		assertThat(SettingsChecks.problems(with("http://broker:8887/ddsr/rest", "promiscuous", "node-a"), true))
				.isEmpty();
	}

	@Test
	@DisplayName("a broker URL that is not a URL is named, not swallowed")
	void brokerUrlChecked() {
		assertThat(SettingsChecks.problems(with("broker:8887", "promiscuous", "node-a"), true))
				.anySatisfy(problem -> assertThat(problem).contains("broker.url").contains("absolute"));
	}

	@Test
	@DisplayName("an unknown policy is named together with the ones that exist")
	void policyChecked() {
		assertThat(SettingsChecks.problems(with("http://broker:8887/ddsr/rest", "eager", "node-a"), true))
				.anySatisfy(problem -> assertThat(problem).contains("eager").contains("promiscuous"));
	}

	@Test
	@DisplayName("a name nothing can be imported under is refused, before a node waits for it in vain")
	void importInterfacesChecked() {
		RsaSettings node = with("http://broker:8887/ddsr/rest", "promiscuous", "node-a");

		assertThat(SettingsChecks.problems(
				node.withImportInterfaces(List.of("com.acme.Thing", "com.acme.api.*", "*", "Thing")), true)).isEmpty();
		for (String wrong : List.of("com.*.Thing", "com.acme.api*", ".Thing", "com.acme/Thing", "com.acme.", "**")) {
			assertThat(SettingsChecks.problems(node.withImportInterfaces(List.of(wrong)), true)).as(wrong)
					.singleElement().asString().contains("import.interfaces").contains(wrong);
		}
	}

	@Test
	@DisplayName("an empty registry name is a problem, because it is what services are registered under")
	void registryNameChecked() {
		assertThat(SettingsChecks.problems(with("http://broker:8887/ddsr/rest", "promiscuous", " "), true))
				.anySatisfy(problem -> assertThat(problem).contains("registry.name"));
	}

	@Test
	@DisplayName("a consumer is not asked about ports it does not open")
	void consumerHasNoPort() {
		RsaSettings consumer = new RsaSettings("http://broker:8887/ddsr/rest", "", "", 0, "", "",
				false, "", "node-b", "1.0.0", "fennec.rest", "promiscuous", "promiscuous", 30, 0, "node-b", "tcp://localhost:1883", "ddsr/rpc", "", "");

		assertThat(SettingsChecks.problems(consumer, false)).isEmpty();
	}

	@Test
	@DisplayName("a public URL on another port is what a gateway looks like, and nothing to talk about")
	void aStatedPublicUrlIsBelieved() {
		RsaSettings proxied = flavors("https://edge.example.org:443/api", 9095, "fennec.rest", "");
		assertThat(SettingsChecks.problems(proxied, true)).isEmpty();
		assertThat(SettingsChecks.notes(proxied)).isEmpty();
	}

	@Test
	@DisplayName("a port chosen at start needs a public URL")
	void anUnknownPortNeedsAUrl() {
		assertThat(SettingsChecks.problems(flavors("", 0, "fennec.rest", ""), true))
				.singleElement().asString().contains("public.url");
		assertThat(SettingsChecks.problems(flavors("http://edge/api", 0, "fennec.rest", ""), true)).isEmpty();
	}

	@Test
	@DisplayName("a type nobody ships is pointed out, a messaging type without a broker is refused")
	void typesAreLookedAt() {
		assertThat(SettingsChecks.notes(flavors("", 9095, "rest", ""))).singleElement().asString().contains("[rest]");
		assertThat(SettingsChecks.problems(flavors("", 9095, "fennec.mqtt", ""), true))
				.singleElement().asString().contains("mqtt.url");
		assertThat(SettingsChecks.problems(flavors("", 9095, "fennec.mqtt", "tcp://my_broker:1883"), true)).isEmpty();
	}

	private static RsaSettings flavors(String publicUrl, int port, String flavor, String mqttUrl) {
		return new RsaSettings("http://broker:8887/ddsr/rest", publicUrl, "", port, "0.0.0.0", "services", true,
				"ddsrHttp", "node-a", "1.0.0", flavor, "promiscuous", "promiscuous", 30, 0, "", mqttUrl, "ddsr/rpc", "",
				"");
	}
}
