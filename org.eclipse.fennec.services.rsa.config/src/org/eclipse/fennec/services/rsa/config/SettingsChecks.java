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

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a node has to say before anything comes up.
 *
 * <p>Every one of these used to surface much later and much further
 * away: a broker URL with a typo as a client that never connects, a
 * public URL on the wrong port as a consumer dialling an address nobody
 * serves, an unknown policy as a topology manager that quietly exports
 * nothing. Saying it here costs one message at activation.
 */
final class SettingsChecks {

	private static final Set<String> POLICIES = Set.of("promiscuous", "manual");

	private static final Set<String> TYPES = new LinkedHashSet<>(
			List.of(RsaSettings.REST, RsaSettings.MQTT, RsaSettings.AMQP));

	/** A full name, a package with what is below it, or everything. */
	private static final Pattern IMPORTABLE = Pattern
			.compile("\\*|\\p{javaJavaIdentifierStart}\\p{javaJavaIdentifierPart}*"
					+ "(\\.\\p{javaJavaIdentifierStart}\\p{javaJavaIdentifierPart}*)*(\\.\\*)?");

	private SettingsChecks() {
	}

	/** Everything wrong with these settings, in the order it was found. */
	static List<String> problems(RsaSettings settings, boolean serves) {
		List<String> problems = new ArrayList<>();
		checkUrl(problems, "broker.url", settings.brokerUrl());
		if (settings.registryName().isBlank()) {
			problems.add("registry.name is empty: it is what this node's services are registered under");
		}
		if (!POLICIES.contains(settings.exportPolicy())) {
			problems.add("policy is '" + settings.exportPolicy() + "', expected one of " + POLICIES);
		}
		if (!POLICIES.contains(settings.importPolicy())) {
			problems.add("import.policy is '" + settings.importPolicy() + "', expected one of " + POLICIES);
		}
		for (String name : settings.importInterfaces()) {
			if (!IMPORTABLE.matcher(name).matches()) {
				problems.add("import.interfaces names '" + name
						+ "', expected the full name of an interface or a package as com.acme.api.*");
			}
		}
		if (settings.flavor().isBlank()) {
			problems.add("flavor is empty: it names the RSA configuration type this node speaks");
		}
		if (serves) {
			if (settings.httpPort() < 0 || settings.httpPort() > 65535) {
				problems.add("http.port is " + settings.httpPort() + ", which is not a port");
			}
			if (settings.servesOverRest()) {
				if (settings.manageHttp() && settings.httpPort() == 0 && settings.publicUrl().isBlank()) {
					problems.add("http.port is 0, so nobody knows the port beforehand: public.url is needed");
				}
				checkUrl(problems, "the public URL", settings.effectivePublicUrl());
			}
		}
		if (settings.admins().contains(RsaSettings.MQTT) || settings.hearsOverMqtt()) {
			checkMessagingUrl(problems, "mqtt.url", settings.mqttUrl());
		}
		if (settings.admins().contains(RsaSettings.AMQP) || settings.hearsOverAmqp()) {
			checkMessagingUrl(problems, "amqp.url", settings.amqpUrl());
		}
		identity(problems, settings.identity(), serves);
		return List.copyOf(problems);
	}

	/**
	 * Half an identity is worse than none: a token endpoint without a
	 * client fails every call, an issuer without keys or audiences would
	 * either verify nothing or accept tokens meant for somebody else. Said
	 * here, before anything is written, rather than by the supplier and
	 * the verifier refusing to start one by one.
	 */
	private static void identity(List<String> problems, NodeIdentity identity, boolean serves) {
		if (identity.callsWithToken()) {
			checkUrl(problems, "token.uri", identity.tokenUri());
			if (identity.clientId().isBlank() || identity.clientSecret().isBlank()) {
				problems.add("token.uri is set, so client.id and .client.secret are needed as well");
			}
		}
		if (serves && identity.verifies()) {
			checkUrl(problems, "jwks.uri", identity.jwksUri());
			if (identity.audiences().isEmpty()) {
				problems.add("issuer is set, so audiences are needed as well: a token for this node must name it");
			}
		}
		if (identity.brokerByCertificate() && identity.keyStore().isBlank()) {
			problems.add("broker.authentication is certificate, so tls.keystore is needed as well: without it "
					+ "the broker is shown neither a token nor a certificate");
		}
	}

	/**
	 * What is no fault and still worth a look: a configuration type this
	 * project does not ship. It may be another vendor's, and it may be a typo,
	 * after which an admin waits for a distribution that never comes.
	 */
	static List<String> notes(RsaSettings settings) {
		Set<String> types = new LinkedHashSet<>(settings.admins());
		types.add(settings.effectiveDiscoveryFlavor());
		types.removeAll(TYPES);
		return types.isEmpty() ? List.of()
				: List.of("nothing here speaks " + types + ", expected some of " + TYPES
						+ " — it works only when somebody else brings a transport for it");
	}

	/** The URL of a messaging broker; which schemes work is the matter of the bindings in the launch. */
	private static void checkMessagingUrl(List<String> problems, String what, String value) {
		try {
			if (value != null && !value.isBlank()) {
				URI uri = new URI(value.strip());
				if (uri.isAbsolute() && uri.getRawAuthority() != null) {
					return;
				}
			}
			problems.add(what + " is '" + value + "', which names no broker (e.g. tcp://localhost:1883)");
		} catch (URISyntaxException unreadable) {
			problems.add(what + " is '" + value + "', which is not a URL: " + unreadable.getReason());
		}
	}

	/**
	 * What the settings ask for and no bundle of the framework does: the
	 * configuration is written all the same, and without a word nobody
	 * would hear why nothing comes of it.
	 *
	 * @param installed the symbolic names of the bundles of the framework
	 */
	static List<String> withoutBundle(RsaSettings settings, Set<String> installed) {
		boolean conditions = !settings.conditions().isEmpty() || !settings.startConditions().isEmpty();
		if (conditions && !installed.contains(Derivation.CONDITIONS_PID)) {
			return List.of("conditions are configured, but the bundle " + Derivation.CONDITIONS_PID
					+ " is not installed: none of them will be there");
		}
		return List.of();
	}

	private static void checkUrl(List<String> problems, String what, String value) {
		if (value == null || value.isBlank()) {
			problems.add(what + " is empty");
			return;
		}
		try {
			URI uri = new URI(value);
			if (!uri.isAbsolute() || uri.getHost() == null) {
				problems.add(what + " is '" + value + "', which is not an absolute http(s) URL");
				return;
			}
			String scheme = uri.getScheme().toLowerCase();
			if (!"http".equals(scheme) && !"https".equals(scheme)) {
				problems.add(what + " uses scheme '" + scheme + "', expected http or https");
			}
		} catch (URISyntaxException unreadable) {
			problems.add(what + " is '" + value + "', which is not a URL: " + unreadable.getReason());
		}
	}
}
