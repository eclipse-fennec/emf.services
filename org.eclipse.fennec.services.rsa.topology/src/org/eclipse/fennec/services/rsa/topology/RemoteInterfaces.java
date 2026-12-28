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

package org.eclipse.fennec.services.rsa.topology;

import java.util.List;

/**
 * Which interfaces may be filled by a service of somebody else.
 *
 * <p>Every bundle that waits for a service has a listener, and most of
 * them wait for a part of the platform or of this node itself: a
 * {@code ResourceSet}, a REST client, the verifier that checks tokens. Those
 * are never looked up at the broker. It would only cost requests for most,
 * and for the parts that decide who may do what the answer must come from
 * this framework: whoever may register at the broker must not become the one
 * that checks this node's callers.
 *
 * <p>Said by package, not by type, so that a new part of a node is covered
 * the day it is written. Everything not named here belongs to an
 * application and may be remote, also under an organisation that publishes
 * libraries next to applications ({@code org.gecko}). The binding side has a rule of its own:
 * the references to security services refuse imported ones.
 */
final class RemoteInterfaces {

	/** Packages of the platform and of the parts a node is built from. */
	private static final List<String> LOCAL = List.of(
			"org.osgi.",
			"org.apache.felix.",
			"org.apache.aries.",
			"org.eclipse.equinox.",
			"org.eclipse.osgi.",
			"org.eclipse.osgitech.",
			"org.eclipse.jetty.",
			"org.eclipse.emf.",
			"org.eclipse.fennec.emf.",
			"org.eclipse.fennec.codec.",
			"org.eclipse.fennec.m2x.",
			"org.eclipse.fennec.services.",
			"org.eclipse.fennec.conditions.",
			"org.eclipse.fennec.tags.",
			"org.gecko.messaging.",
			"org.gecko.sjrws.",
			"org.junit.",
			"org.glassfish.",
			"io.opentelemetry.",
			"jakarta.",
			"javax.");

	/** Below the packages above, what is an application all the same: contracts others offer or show. */
	private static final List<String> REMOTE = List.of(
			"org.eclipse.fennec.services.examples.",
			"org.eclipse.fennec.conditions.client.api.",
			// The compliance tests export and import interfaces of their own.
			"org.osgi.test.cases.");

	private RemoteInterfaces() {
	}

	/** Whether a service of another framework may be registered here under this interface. */
	static boolean mayBeRemote(String interfaceName) {
		return REMOTE.stream().anyMatch(interfaceName::startsWith)
				|| LOCAL.stream().noneMatch(interfaceName::startsWith);
	}
}
