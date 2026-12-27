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

import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.SecurityScheme;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.common.ServingModes.Check;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Who checks the callers of a served contract — and that nothing is open by mistake. */
class ServingModesTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	@ParameterizedTest
	@ValueSource(strings = { "bearer", "bearer-optional", "mtls", "none" })
	void aModeIsTakenAsItIs(String mode) {
		assertThat(ServingModes.stated("Ledger", mode)).isEqualTo(mode);
	}

	@ParameterizedTest
	@ValueSource(strings = { "Bearer", "NONE", "oauth", "bearer " })
	void anythingElseIsRefusedNamingTheModes(String mode) {
		assertThatThrownBy(() -> ServingModes.stated("Ledger", mode)).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("Ledger").hasMessageContaining("'" + mode + "'")
				.hasMessageContaining("bearer, bearer-optional, mtls, none");
	}

	@Test
	void severalValuesAreNoMode() {
		assertThatThrownBy(() -> ServingModes.stated("Ledger", new String[] { "bearer" }))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("[bearer]");
		assertThatThrownBy(() -> ServingModes.stated("Ledger", List.of("none")))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void nothingStatedIsNoMode() {
		assertThat(ServingModes.stated("Ledger", null)).isNull();
		assertThat(ServingModes.stated("Ledger", " ")).isNull();
	}

	@Test
	void aGuardedContractNeedsASchemeSomebodyChecks() {
		assertThat(check(true, F.createBearerTokenScheme())).isEqualTo(Check.TOKEN);
		assertThat(check(true, F.createConnectionScheme())).isEqualTo(Check.CONNECTION);
		assertThat(check(true, F.createConnectionScheme(), F.createBearerTokenScheme())).isEqualTo(Check.TOKEN);
		assertThat(check(true, F.createApiKeyScheme(), F.createConnectionScheme())).isEqualTo(Check.CONNECTION);

		assertThatThrownBy(() -> check(true)).hasMessageContaining("no scheme").hasMessageContaining("not served");
		assertThatThrownBy(() -> check(true, F.createApiKeyScheme())).hasMessageContaining("only an API key");
	}

	@Test
	void aCertificateCountsWhereTheNodeSeesIt() {
		assertThat(ServingModes.checkOf("Ledger", flavor(true, F.createMutualTlsScheme()), true))
				.isEqualTo(Check.CERTIFICATE);
		assertThatThrownBy(() -> check(true, F.createMutualTlsScheme())).hasMessageContaining("client certificates")
				.hasMessageContaining("connection scheme");
		assertThat(check(true, F.createMutualTlsScheme(), F.createConnectionScheme())).isEqualTo(Check.CONNECTION);
	}

	@Test
	void anOpenContractNeedsNone() {
		assertThat(check(false)).isEqualTo(Check.NOBODY);
		assertThat(check(false, F.createApiKeyScheme())).isEqualTo(Check.NOBODY);
	}

	private static Check check(boolean guarded, SecurityScheme... schemes) {
		return ServingModes.checkOf("Ledger", flavor(guarded, schemes), false);
	}

	private static RestFlavor flavor(boolean guarded, SecurityScheme... schemes) {
		ServiceOperation operation = F.createServiceOperation();
		operation.setName("record");
		SecurityRequirement requirement = F.createSecurityRequirement();
		requirement.setAuthenticated(guarded);
		operation.setSecurity(requirement);
		RestOperationFlavor served = F.createRestOperationFlavor();
		served.setOperation(operation);
		RestFlavor flavor = F.createRestFlavor();
		flavor.getOperationFlavors().add(served);
		flavor.getSecuritySchemes().addAll(List.of(schemes));
		return flavor;
	}
}
