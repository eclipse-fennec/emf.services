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
import java.util.Locale;

/**
 * The properties of a service reference that are the broker's word.
 *
 * <p>A reference carries what the provider says about its
 * implementation and what the broker adds. Whoever decides something on
 * one of the names here has to know that the provider could not write
 * it: the broker leaves out what a provider offers under them.
 *
 * <p>Read them from the reference. The implementation that travels with
 * it is the provider's document, as it was handed in.
 */
public final class BrokerProperties {

	/**
	 * The subject of the account that registered the service, as the
	 * broker verified it; absent when it verified nobody. An account is
	 * subject and {@link #PRINCIPAL_ISSUER issuer} together.
	 */
	public static final String PRINCIPAL_SUBJECT = "ddsr.principal.subject";

	/** Who vouches for the {@link #PRINCIPAL_SUBJECT subject}; absent when the credential names no issuer. */
	public static final String PRINCIPAL_ISSUER = "ddsr.principal.issuer";

	/** The {@code sd1} of the contract; with several contracts one property each, {@code ddsr.fingerprint.<name>}. */
	public static final String FINGERPRINT = "ddsr.fingerprint";

	/** The {@code im1} of the implementation. */
	public static final String IMPLEMENTATION_FINGERPRINT = "ddsr.impl.fingerprint";

	/** Which system the registration came from, as that system calls itself: recorded, not verified. */
	public static final String ORIGIN = "ddsr.origin";

	private static final List<String> NAMES = List.of(PRINCIPAL_SUBJECT, PRINCIPAL_ISSUER, FINGERPRINT,
			IMPLEMENTATION_FINGERPRINT, ORIGIN);

	private BrokerProperties() {
		// no instances
	}

	/**
	 * Whether only the broker writes a property of this name. Without
	 * regard to case, because a filter reads names that way.
	 */
	public static boolean isTheBrokers(String name) {
		if (name == null) {
			return false;
		}
		String lower = name.toLowerCase(Locale.ROOT);
		return NAMES.contains(lower) || lower.startsWith(FINGERPRINT + ".");
	}
}
