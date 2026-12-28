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

import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.ServicesFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Who the current call is by, and for whom it may speak. */
class CallPrincipalTest {

	@AfterEach
	void nobody() {
		CallPrincipal.clear();
	}

	@Test
	void aCallerSpeaksForItselfOnly() {
		CallPrincipal.set(principal("payments-node"));

		assertThat(CallPrincipal.subject()).isEqualTo("payments-node");
		assertThat(CallPrincipal.mayActAs("payments-node")).isTrue();
		assertThat(CallPrincipal.mayActAs("ledger-node")).isFalse();
		assertThat(CallPrincipal.mayActAs(null)).isFalse();
	}

	@Test
	void whereNobodyIsAskedForAnIdentityAnyNameWillDo() {
		assertThat(CallPrincipal.subject()).isNull();
		assertThat(CallPrincipal.mayActAs("anyone")).isTrue();
	}

	@Test
	void theNextCallOnTheThreadDoesNotInheritTheCaller() {
		CallPrincipal.set(principal("payments-node"));
		CallPrincipal.clear();

		assertThat(CallPrincipal.current()).isNull();
	}

	private static Principal principal(String subject) {
		Principal principal = ServicesFactory.eINSTANCE.createPrincipal();
		principal.setSubject(subject);
		return principal;
	}
}
