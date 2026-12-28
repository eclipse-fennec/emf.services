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

import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.Set;

import org.eclipse.fennec.services.security.jwt.JwtVerifier.KeysUnavailableException;
import org.eclipse.fennec.services.security.jwt.JwtVerifier.TokenRejectedException;
import org.eclipse.fennec.services.security.jwt.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.JWKSetCacheRefreshEvaluator;
import com.nimbusds.jose.jwk.source.JWKSetSource;
import com.nimbusds.jose.jwk.source.JWKSetUnavailableException;
import com.nimbusds.jose.proc.SecurityContext;

/** An issuer that is not there yet, or not any more, seen through the verifier. */
class PacedKeySourceTest {

	private TestTokens tokens;
	private NimbusJwtVerifier verifier;
	private long nanos = Long.MAX_VALUE - 5; // elapsed time may wrap
	private boolean reachable;
	private int asked;

	@BeforeEach
	void setUp() throws JOSEException {
		tokens = new TestTokens();
		verifier = new NimbusJwtVerifier();
		JWKSetSource<SecurityContext> issuer = new JWKSetSource<>() {

			@Override
			public JWKSet getJWKSet(JWKSetCacheRefreshEvaluator evaluator, long currentTime, SecurityContext context)
					throws JWKSetUnavailableException {
				asked++;
				if (!reachable) {
					throw new JWKSetUnavailableException("Connection refused");
				}
				return new JWKSet(List.of(tokens.key.toPublicJWK()));
			}

			@Override
			public void close() {
				// nothing to close
			}
		};
		verifier.init(NimbusJwtVerifier.paced(issuer, () -> nanos), TestTokens.ISSUER, Set.of(TestTokens.AUDIENCE),
				"scope", 5);
	}

	@Test
	void aGoodTokenIsAcceptedASecondAfterTheIssuerIsThere() throws Exception {
		String good = tokens.token("node", null, null);
		for (int i = 0; i < 5; i++) {
			assertThatThrownBy(() -> verifier.verify(good)).isInstanceOf(KeysUnavailableException.class)
					.hasMessageContaining("Connection refused");
			pass(Duration.ofSeconds(1));
		}
		reachable = true;

		assertThat(verifier.verify(good).subject()).isEqualTo("node");
	}

	@Test
	void anIssuerThatIsNotThereIsAskedOnceASecond() throws Exception {
		String good = tokens.token("node", null, null);
		for (int i = 0; i < 50; i++) {
			assertThatThrownBy(() -> verifier.verify(good)).isInstanceOf(KeysUnavailableException.class)
					.hasMessageContaining("Connection refused");
		}

		assertThat(asked).isEqualTo(1);
	}

	@Test
	void unknownKeysDoNotMakeItAskWithoutEnd() throws Exception {
		reachable = true;
		verifier.verify(tokens.token("node", null, null));
		String forged = tokens.token(tokens.otherKey, "node", null, null,
				new Date(System.currentTimeMillis() + 60_000), TestTokens.ISSUER, TestTokens.AUDIENCE);
		for (int i = 0; i < 50; i++) {
			assertThatThrownBy(() -> verifier.verify(forged)).isInstanceOf(TokenRejectedException.class)
					.isNotInstanceOf(KeysUnavailableException.class).message().isNotBlank();
		}
		assertThat(asked).isEqualTo(PacedKeySource.FETCHES);

		pass(PacedKeySource.WINDOW);
		assertThatThrownBy(() -> verifier.verify(forged)).isInstanceOf(TokenRejectedException.class);
		assertThat(asked).as("asked again after the window").isEqualTo(PacedKeySource.FETCHES + 1);
		assertThat(verifier.verify(tokens.token("node", null, null)).subject()).isEqualTo("node");
	}

	private void pass(Duration time) {
		nanos += time.toNanos();
	}

	@Test
	void aCallerLearnsWhenToAskAgain() throws Exception {
		assertThatThrownBy(() -> verifier.verify(tokens.token("node", null, null)))
				.isInstanceOfSatisfying(KeysUnavailableException.class,
						unavailable -> assertThat(unavailable.retryAfter()).isPositive());
	}

	@Test
	void theWindowBeginsWithItsFirstFetch() throws Exception {
		reachable = true;
		String forged = tokens.token(tokens.otherKey, "node", null, null,
				new Date(System.currentTimeMillis() + 60_000), TestTokens.ISSUER, TestTokens.AUDIENCE);
		refused(forged);
		int first = asked;
		assertThat(first).isEqualTo(PacedKeySource.FETCHES);

		pass(PacedKeySource.WINDOW.minusSeconds(1));
		refused(forged);
		assertThat(asked).as("still the same window").isEqualTo(first);

		pass(Duration.ofSeconds(1));
		refused(forged);
		assertThat(asked).as("a window of its own, with as many fetches").isEqualTo(2 * PacedKeySource.FETCHES);
	}

	/** Often enough to use up whatever fetches are left. */
	private void refused(String forged) {
		for (int i = 0; i < 5; i++) {
			assertThatThrownBy(() -> verifier.verify(forged)).isInstanceOf(TokenRejectedException.class);
		}
	}
}
