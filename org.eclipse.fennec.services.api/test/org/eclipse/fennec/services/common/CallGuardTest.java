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

import java.util.List;

import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.common.CallGuard.Refusal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The one decision every serving path makes (#346). */
class CallGuardTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	@AfterEach
	void unbind() {
		CallPrincipal.clear();
	}

	@Test
	void anOpenOperationAsksNobody() {
		ServiceOperation ping = operation(null);

		assertThat(CallGuard.check(ping, null)).isEmpty();
	}

	@Test
	void noCallerWhereOneIsNeededIs401() {
		ServiceOperation charge = operation(requirement(true, "payment-writer"));

		Refusal refusal = CallGuard.check(charge, null).orElseThrow();

		assertThat(refusal.status()).isEqualTo(CallGuard.UNAUTHENTICATED);
		assertThat(refusal.unauthenticated()).isTrue();
		assertThat(refusal.missing()).isEmpty();
	}

	@Test
	void aCallerWithoutEveryScopeIs403NamingTheMissingOnes() {
		ServiceOperation refund = operation(requirement(true, "payment-writer", "auditor"));

		Refusal refusal = CallGuard.check(refund, principal("payment-writer")).orElseThrow();

		assertThat(refusal.status()).isEqualTo(CallGuard.FORBIDDEN);
		assertThat(refusal.missing()).containsExactly("auditor");
		assertThat(refusal.reason()).isEqualTo("charge needs auditor");
	}

	@Test
	void aCallerWithEveryScopeGoesOn() {
		ServiceOperation refund = operation(requirement(true, "payment-writer", "auditor"));

		assertThat(CallGuard.check(refund, principal("auditor", "payment-writer"))).isEmpty();
	}

	@Test
	void authenticatedWithoutScopesTakesAnyVerifiedCaller() {
		ServiceOperation balance = operation(requirement(true));

		assertThat(CallGuard.check(balance, principal())).isEmpty();
		assertThat(CallGuard.check(balance, null)).isPresent();
	}

	@Test
	void requiredScopesFromElsewhereAlwaysNeedACaller() {
		assertThat(CallGuard.check("/ledger", List.of(), null).orElseThrow().status()).isEqualTo(401);
		assertThat(CallGuard.check("/ledger", List.of(), List.of())).isEmpty();
		assertThat(CallGuard.check("/ledger", List.of("a", "b"), List.of("b")).orElseThrow().reason())
				.isEqualTo("/ledger needs a");
	}

	@Test
	void theCallRunsAsTheCallerAndTheOuterCallerComesBack() {
		Principal outer = principal("outer");
		Principal inner = principal("inner");
		CallPrincipal.set(outer);

		Principal seen = CallGuard.as(inner, CallPrincipal::current);

		assertThat(seen).isSameAs(inner);
		assertThat(CallPrincipal.current()).isSameAs(outer);
	}

	@Test
	void theOuterCallerComesBackWhenTheCallFails() {
		CallPrincipal.set(null);

		assertThatThrownBy(() -> CallGuard.as(principal(), () -> {
			throw new IllegalStateException("failed");
		})).hasMessage("failed");
		assertThat(CallPrincipal.current()).isNull();
	}

	private static ServiceOperation operation(SecurityRequirement security) {
		ServiceInterface contract = F.createServiceInterface();
		contract.setName("Payment");
		ServiceOperation operation = F.createServiceOperation();
		operation.setName("charge");
		operation.setSecurity(security);
		contract.getOperations().add(operation);
		return operation;
	}

	private static SecurityRequirement requirement(boolean authenticated, String... scopes) {
		SecurityRequirement requirement = F.createSecurityRequirement();
		requirement.setAuthenticated(authenticated);
		requirement.getScopes().addAll(List.of(scopes));
		return requirement;
	}

	private static Principal principal(String... scopes) {
		Principal principal = F.createPrincipal();
		principal.setSubject("caller");
		principal.getScopes().addAll(List.of(scopes));
		return principal;
	}
}
