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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.eclipse.fennec.services.BearerTokenScheme;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.common.ProviderTokens.NoTokenException;
import org.junit.jupiter.api.Test;

/** Which token a provider is shown: one of an audience of its own, or none. */
class ProviderTokensTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	private final List<String> asked = new ArrayList<>();

	/** Shows its broker a token of {@code ddsr-broker}. */
	private final TokenSupplier tokens = new TokenSupplier() {

		@Override
		public String token() {
			return "the-brokers";
		}

		@Override
		public String token(String audience) {
			asked.add(audience);
			return "for-" + audience;
		}

		@Override
		public Set<String> brokerAudiences() {
			return Set.of("ddsr-broker", "openid");
		}
	};

	@Test
	void aProviderIsShownATokenOfItsAudience() {
		assertThat(ask(flavor("ledger"), operation(true), tokens)).isEqualTo("for-ledger");
	}

	@Test
	void theBrokersAudienceIsSkipped() {
		assertThat(ask(flavor("ddsr-broker", "ledger"), operation(true), tokens)).isEqualTo("for-ledger");
		assertThat(asked).containsExactly("ledger");
	}

	@Test
	void aProviderThatNamesOnlyTheBrokersAudienceIsShownNothing() {
		assertThatThrownBy(() -> ask(flavor("ddsr-broker"), operation(true), tokens))
				.isInstanceOf(NoTokenException.class).hasMessageContaining("'record'")
				.hasMessageContaining("ddsr-broker").hasMessageContaining("audience of its own");
		assertThat(ask(flavor("ddsr-broker"), operation(false), tokens)).as("nobody asks for a caller").isNull();
		assertThat(asked).isEmpty();
	}

	@Test
	void aSchemeWithoutAnAudienceIsShownNothing() {
		assertThatThrownBy(() -> ask(flavor(), operation(true), tokens)).isInstanceOf(NoTokenException.class)
				.hasMessageContaining("names no audience");
		assertThatThrownBy(() -> ask(flavor(" "), operation(true), tokens)).isInstanceOf(NoTokenException.class)
				.hasMessageContaining("names no audience");
		assertThat(asked).isEmpty();
	}

	@Test
	void aTokenThatIsWithheldIsSaidOncePerProvider() {
		List<String> said = new ArrayList<>();
		Handler log = new Handler() {
			@Override
			public void publish(LogRecord entry) {
				said.add(entry.getMessage());
			}

			@Override
			public void flush() {
				// nothing held
			}

			@Override
			public void close() {
				// nothing open
			}
		};
		Logger logger = Logger.getLogger(ProviderTokens.class.getName());
		logger.addHandler(log);
		try {
			RestFlavor flavor = flavor();
			ServiceImplementation controller = F.createServiceImplementation();
			controller.setName("quiet-controller");
			controller.getFlavors().add(flavor);
			ask(flavor, operation(false), tokens);
			ask(flavor, operation(false), tokens);
			ask(flavor("ledger"), operation(false), tokens);
			ask(flavor(), operation(false), () -> null);
		} finally {
			logger.removeHandler(log);
		}
		assertThat(said).singleElement().asString().contains("quiet-controller", "without an audience");
	}

	@Test
	void anAudienceIsOneName() {
		// White space separates scopes at the identity provider.
		assertThatThrownBy(() -> ask(flavor("ledger ddsr-broker"), operation(true), tokens))
				.isInstanceOf(NoTokenException.class);
		assertThat(asked).isEmpty();
	}

	@Test
	void aSupplierWithOneTokenHasNoneForAProvider() {
		assertThatThrownBy(() -> ask(flavor("ledger"), operation(true), () -> "the-brokers"))
				.isInstanceOf(NoTokenException.class).hasMessageContaining("provider.tokens.target")
				.hasMessageContaining("the test's transport");
	}

	@Test
	void anApiKeyIsAnotherWayIn() {
		RestFlavor flavor = flavor("ledger");
		flavor.getSecuritySchemes().add(F.createApiKeyScheme());

		assertThat(ask(flavor, operation(true), () -> null)).isNull();
	}

	@Test
	void aFlavorWithoutABearerSchemeAsksForNoToken() {
		assertThat(ask(F.createRestFlavor(), operation(true), tokens)).isNull();
		assertThat(asked).isEmpty();
	}

	private static String ask(RestFlavor flavor, ServiceOperation operation, TokenSupplier tokens) {
		return ProviderTokens.tokenFor(flavor, operation, tokens, "the test's transport");
	}

	private static ServiceOperation operation(boolean guarded) {
		ServiceOperation operation = F.createServiceOperation();
		operation.setName(guarded ? "record" : "version");
		SecurityRequirement requirement = F.createSecurityRequirement();
		requirement.setAuthenticated(guarded);
		operation.setSecurity(requirement);
		return operation;
	}

	private static RestFlavor flavor(String... audiences) {
		RestFlavor flavor = F.createRestFlavor();
		BearerTokenScheme scheme = F.createBearerTokenScheme();
		scheme.setIssuer("http://issuer.test");
		scheme.getAudiences().addAll(List.of(audiences));
		flavor.getSecuritySchemes().add(scheme);
		return flavor;
	}

	@Test
	void onlyAFlavorThatNamesNothingButTheBrokerAsksForItsToken() {
		assertThat(ProviderTokens.asksForTheBrokersToken(flavor("ddsr-broker"), tokens)).isTrue();
		assertThat(ProviderTokens.asksForTheBrokersToken(flavor(" ddsr-broker ", "openid"), tokens)).isTrue();
		assertThat(ProviderTokens.asksForTheBrokersToken(flavor("ddsr-broker", "ledger"), tokens)).isFalse();
		assertThat(ProviderTokens.asksForTheBrokersToken(flavor("ledger"), tokens)).isFalse();
		assertThat(ProviderTokens.asksForTheBrokersToken(flavor(), tokens)).as("no audience at all").isFalse();
		assertThat(ProviderTokens.asksForTheBrokersToken(F.createRestFlavor(), tokens)).as("no scheme").isFalse();
	}
}
