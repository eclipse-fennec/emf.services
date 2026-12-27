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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

import org.eclipse.fennec.services.BearerTokenScheme;
import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceOperation;

/**
 * Which token a call to a provider carries — the one rule every transport
 * asks (SECURITY.md §7b).
 *
 * <p>What a provider announces is the provider's own statement, so it does
 * not decide alone what this node hands over. A token is asked for only for
 * an audience the provider names, and never for the one this node shows its
 * registry broker ({@link TokenSupplier#brokerAudiences()}): such a token
 * would be good at the broker as well. An announced audience is one name; one
 * with white space in it would ask the identity provider for several scopes.
 *
 * <p>An operation that demands a caller fails here, before anything is sent,
 * with what the announcement lacks. One that demands none is called without a
 * token.
 */
public final class ProviderTokens {

	/** A token for this provider is not asked for, or this node has none. */
	public static final class NoTokenException extends IllegalStateException {
		private static final long serialVersionUID = 1L;

		NoTokenException(String message) {
			super(message);
		}
	}

	private static final Logger LOG = Logger.getLogger(ProviderTokens.class.getName());

	/** What was said already; no more of it than a node has providers of this kind. */
	private static final Set<String> SAID = ConcurrentHashMap.newKeySet();

	private static final int MOST_SAID = 256;

	private ProviderTokens() {
		// no instances
	}

	/**
	 * Whether a flavor asks for the token this node shows its own broker and
	 * for no other: what is served beside the broker does. Such a call has
	 * one place it may go to, the broker itself.
	 */
	public static boolean asksForTheBrokersToken(ServiceFlavor flavor, TokenSupplier tokens) {
		BearerTokenScheme scheme = SecurityRequirements.bearerScheme(flavor);
		if (scheme == null || scheme.getAudiences().isEmpty()) {
			return false;
		}
		Set<String> brokers = tokens.brokerAudiences();
		return scheme.getAudiences().stream().allMatch(audience -> audience != null && brokers.contains(audience.strip()));
	}

	/** The provider sees an anonymous caller, and nobody there can tell why. */
	private static void sayWithheld(ServiceFlavor flavor, String issuer, List<String> announced) {
		String provider = flavor.eContainer() instanceof ServiceImplementation implementation
				? implementation.getName() : flavor.getName();
		if (SAID.size() < MOST_SAID && SAID.add(provider + " " + issuer + " " + announced)) {
			LOG.warning("[DDSR] calls to " + provider + " carry no token: it announces a bearer scheme of " + issuer
					+ (announced.isEmpty() ? " without an audience" : " with no audience of its own ("
							+ String.join(", ", announced) + ")")
					+ ", so its operations that demand no caller see an anonymous one");
		}
	}

	/**
	 * @param flavor what the provider announced
	 * @param operation the operation about to be called
	 * @param tokens this node's supplier for providers
	 * @param configuredOn what carries {@code provider.tokens.target}, for the message
	 * @return the token, or {@code null} when the call carries none
	 * @throws NoTokenException when the operation demands a caller and no token can be shown
	 */
	public static String tokenFor(ServiceFlavor flavor, ServiceOperation operation, TokenSupplier tokens,
			String configuredOn) {
		BearerTokenScheme scheme = SecurityRequirements.bearerScheme(flavor);
		if (scheme == null) {
			return null;
		}
		// An API key is another way in, so no token is no failure there.
		boolean demanded = SecurityRequirements.demandsAuthentication(operation)
				&& SecurityRequirements.apiKeyScheme(flavor) == null;
		List<String> announced = scheme.getAudiences().stream()
				.filter(audience -> audience != null && !audience.isBlank()).map(String::strip).toList();
		Set<String> brokers = tokens.brokerAudiences();
		String audience = announced.stream()
				.filter(name -> name.chars().noneMatch(Character::isWhitespace) && !brokers.contains(name))
				.findFirst().orElse(null);
		String token = audience == null ? null : tokens.token(audience);
		if (token != null && !token.isBlank()) {
			return token;
		}
		if (!demanded) {
			if (audience == null && !brokers.isEmpty()) {
				sayWithheld(flavor, scheme.getIssuer(), announced);
			}
			return null;
		}
		if (audience != null) {
			throw new NoTokenException("'" + operation.getName() + "' needs a bearer token of " + scheme.getIssuer()
					+ ", and this node is configured without tokens for providers — set provider.tokens.target on its "
					+ configuredOn + " and configure its client credentials");
		}
		if (announced.isEmpty()) {
			throw new NoTokenException("'" + operation.getName() + "' is not called: the provider announces a bearer "
					+ "scheme of " + scheme.getIssuer() + " that names no audience, so no token can be asked for that "
					+ "is good only there — the provider has to name the audience it verifies (audiences)");
		}
		throw new NoTokenException("'" + operation.getName() + "' is not called: the provider announces "
				+ (announced.size() == 1 ? "the audience " : "the audiences ") + String.join(", ", announced)
				+ ", and this node shows a token of " + String.join(", ", brokers) + " to its own broker. The provider "
				+ "has to name one audience of its own (audiences); a contract served beside the broker is called "
				+ "with the broker's token when the path of its address is under the one of this node's broker.url");
	}
}
