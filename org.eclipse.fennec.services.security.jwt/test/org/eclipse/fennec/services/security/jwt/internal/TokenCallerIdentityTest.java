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

package org.eclipse.fennec.services.security.jwt.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.common.TokenSupplier;
import org.eclipse.fennec.services.security.jwt.JwtVerifier.TokenRejectedException;
import org.eclipse.fennec.services.security.jwt.VerifiedPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** This node as a caller (#340): its own token for an audience, verified by its own verifier. */
class TokenCallerIdentityTest {

	@Test
	@DisplayName("the token for the audience is verified, and the principal is what the verifier says")
	void theOwnTokenIsVerified() {
		List<String> asked = new ArrayList<>();
		TokenCallerIdentity identity = new TokenCallerIdentity();
		identity.tokens = tokens(audience -> {
			asked.add(audience);
			return "token-for-" + audience;
		});
		identity.verifier = token -> new VerifiedPrincipal("portal", "http://issuer",
				Set.of("ledger-reader", token));

		Principal principal = identity.principal("ledger");

		assertThat(asked).containsExactly("ledger");
		assertThat(principal.getSubject()).isEqualTo("portal");
		assertThat(principal.getScopes()).contains("ledger-reader", "token-for-ledger");
	}

	@Test
	@DisplayName("no token, or one that does not verify, is no identity")
	void noIdentityWithoutAVerifiedToken() {
		TokenCallerIdentity identity = new TokenCallerIdentity();
		identity.tokens = tokens(audience -> null);
		identity.verifier = token -> new VerifiedPrincipal("portal", "http://issuer", Set.of());
		assertThatThrownBy(() -> identity.principal("ledger")).isInstanceOf(IllegalStateException.class);

		identity.tokens = tokens(audience -> "expired");
		identity.verifier = token -> {
			throw new TokenRejectedException("expired");
		};
		assertThatThrownBy(() -> identity.principal("ledger")).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("did not verify");
	}

	/** A token source that answers per audience. */
	private static TokenSupplier tokens(UnaryOperator<String> perAudience) {
		return new TokenSupplier() {

			@Override
			public String token() {
				return perAudience.apply(null);
			}

			@Override
			public String token(String audience) {
				return perAudience.apply(audience);
			}
		};
	}
}
