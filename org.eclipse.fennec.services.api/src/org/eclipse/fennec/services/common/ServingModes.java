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

package org.eclipse.fennec.services.common;

import java.util.List;

import org.eclipse.fennec.services.ConnectionScheme;
import org.eclipse.fennec.services.ServiceFlavor;

/**
 * Whether a contract that demands a caller may be served, and who checks —
 * the one decision every distribution asks before it serves (SECURITY.md
 * §7b), over REST, MQTT and AMQP alike.
 *
 * <p>Open is only what says so: the mode {@link #NONE} in a configuration, or
 * a connection scheme on the flavor, which names somebody in front of the
 * node. Whatever this node does not know or cannot check is not served, with
 * a message that says what would do.
 */
public final class ServingModes {

	/** The property a served contract's mode is configured with. */
	public static final String PROPERTY = "fennec.auth";

	/** Every call carries a token. */
	public static final String BEARER = "bearer";

	/** A token is verified when there is one; the operation decides whether it needs one. */
	public static final String BEARER_OPTIONAL = "bearer-optional";

	/** The caller proves itself with a client certificate, on the connection. */
	public static final String MTLS = "mtls";

	/** Nobody is asked: the deployment's stated choice of an open node. */
	public static final String NONE = "none";

	/** Every mode there is. */
	public static final List<String> ALL = List.of(BEARER, BEARER_OPTIONAL, MTLS, NONE);

	/** Who holds a call to the contract's requirements. */
	public enum Check {
		/** The contract demands no caller, and its flavor offers no way to be one. */
		NOBODY,
		/** This node, from the token of each call. */
		TOKEN,
		/** This node, from the client certificate of the connection. */
		CERTIFICATE,
		/** Whatever is in front: a messaging broker's ACL, a gateway. */
		CONNECTION
	}

	private ServingModes() {
		// no instances
	}

	/**
	 * The mode a configuration states.
	 *
	 * @param contract what is to be served, for the message
	 * @param stated the value of {@value #PROPERTY}, as configured
	 * @return one of {@link #ALL}, or {@code null} when none is stated
	 * @throws IllegalStateException for a value that is no mode
	 */
	public static String stated(String contract, Object stated) {
		if (stated == null || stated instanceof String text && text.isBlank()) {
			return null;
		}
		if (stated instanceof String text && ALL.contains(text)) {
			return text;
		}
		throw new IllegalStateException(contract + " is not served: " + PROPERTY + " is '" + shown(stated)
				+ "', which is no mode — it is one of " + String.join(", ", ALL));
	}

	private static String shown(Object stated) {
		return stated instanceof Object[] several ? List.of(several).toString() : String.valueOf(stated);
	}

	/**
	 * Who checks the callers of what this flavor serves, from the schemes it
	 * offers.
	 *
	 * @param contract what is to be served, for the message
	 * @param flavor the flavor it is served under
	 * @param seesCertificates whether this transport shows the node the
	 *        caller's certificate: HTTP does; behind a messaging broker only
	 *        the broker sees it
	 * @throws IllegalStateException when the contract demands a caller and no
	 *         scheme is one this node can rely on
	 */
	public static Check checkOf(String contract, ServiceFlavor flavor, boolean seesCertificates) {
		if (SecurityRequirements.bearerScheme(flavor) != null) {
			return Check.TOKEN;
		}
		boolean certificates = SecurityRequirements.mutualTlsScheme(flavor) != null;
		if (certificates && seesCertificates) {
			return Check.CERTIFICATE;
		}
		if (flavor.getSecuritySchemes().stream().anyMatch(ConnectionScheme.class::isInstance)) {
			return Check.CONNECTION;
		}
		if (flavor.getOperationFlavors().stream()
				.noneMatch(served -> SecurityRequirements.demandsAuthentication(served.getOperation()))) {
			return Check.NOBODY;
		}
		String why;
		if (certificates) {
			why = "its flavor offers only client certificates, which this transport does not show the node — where "
					+ "the messaging broker checks them, a connection scheme says so";
		} else if (SecurityRequirements.apiKeyScheme(flavor) != null) {
			// An API key describes an endpoint outside Fennec Services (#299).
			why = "its flavor offers only an API key, which a Fennec Services node does not check";
		} else {
			why = "its flavor offers no scheme to prove it with";
		}
		throw new IllegalStateException(contract + " demands authentication, and this node cannot check it: " + why
				+ " — not served");
	}
}
