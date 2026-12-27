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
package org.eclipse.fennec.services.client.messaging.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The messaging brokers this node shows its user name and password.
 *
 * <p>Where to dial comes from the flavor a provider announced, and anybody
 * may announce one. A password must not follow it there, so it goes only to
 * the brokers this node names itself: a host, a host with its port, or a
 * URL — one of a TLS scheme then means TLS only.
 */
final class CredentialBrokers {

	private static final Set<String> TLS = Set.of("ssl", "wss", "amqps", "mqtts");

	private record Address(String scheme, String host, String port) {

		static Address of(String text) {
			String rest = text.strip().toLowerCase(Locale.ROOT);
			int separator = rest.indexOf("://");
			String scheme = separator < 0 ? "" : rest.substring(0, separator);
			rest = separator < 0 ? rest : rest.substring(separator + 3);
			int path = rest.indexOf('/');
			rest = path < 0 ? rest : rest.substring(0, path);
			rest = rest.substring(rest.lastIndexOf('@') + 1);
			int port = rest.lastIndexOf(':');
			if (port <= rest.lastIndexOf(']')) {
				port = -1;
			}
			return new Address(scheme, port < 0 ? rest : rest.substring(0, port),
					port < 0 ? standardPort(scheme) : rest.substring(port + 1));
		}

		private static String standardPort(String scheme) {
			return switch (scheme) {
			case "tcp" -> "1883";
			case "ssl" -> "8883";
			case "amqp" -> "5672";
			case "amqps" -> "5671";
			case "ws" -> "80";
			case "wss" -> "443";
			default -> "";
			};
		}

		/** Whether this entry of the list means that broker. */
		boolean means(Address broker) {
			return host.equals(broker.host) && (port.isEmpty() || port.equals(broker.port))
					&& (!TLS.contains(scheme) || TLS.contains(broker.scheme));
		}
	}

	private final List<Address> named = new ArrayList<>();

	CredentialBrokers(Collection<String> brokers) {
		for (String broker : brokers) {
			if (broker != null && !broker.isBlank()) {
				named.add(Address.of(broker));
			}
		}
	}

	boolean isEmpty() {
		return named.isEmpty();
	}

	/** Whether this node names the broker at this URL. */
	boolean contains(String brokerUrl) {
		Address broker = Address.of(brokerUrl);
		return named.stream().anyMatch(entry -> entry.means(broker));
	}
}
