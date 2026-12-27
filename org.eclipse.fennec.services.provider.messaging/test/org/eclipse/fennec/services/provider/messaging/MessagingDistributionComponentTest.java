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

package org.eclipse.fennec.services.provider.messaging;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.fennec.services.MessagingFlavor;
import org.eclipse.fennec.services.MessagingOperationFlavor;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What the distribution refuses before it connects to anything. */
class MessagingDistributionComponentTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	@Test
	@DisplayName("a contract that demands a caller is not served where nobody checks one")
	void aGuardedContractIsNotServedOpen() {
		MessagingFlavor bare = guarded();
		MessagingFlavor apiKey = guarded();
		apiKey.getSecuritySchemes().add(F.createApiKeyScheme());
		MessagingFlavor certificate = guarded();
		certificate.getSecuritySchemes().add(F.createMutualTlsScheme());

		for (MessagingFlavor flavor : new MessagingFlavor[] { bare, apiKey, certificate }) {
			assertThatThrownBy(() -> new MessagingDistributionComponent().serve(flavor, new Object(), "Payment"))
					.isInstanceOf(IllegalStateException.class).hasMessageContaining("Payment")
					.hasMessageContaining("not served");
		}
	}

	private static MessagingFlavor guarded() {
		ServiceOperation charge = F.createServiceOperation();
		charge.setName("charge");
		SecurityRequirement requirement = F.createSecurityRequirement();
		requirement.setAuthenticated(true);
		charge.setSecurity(requirement);
		MessagingOperationFlavor served = F.createMessagingOperationFlavor();
		served.setOperation(charge);
		MessagingFlavor flavor = F.createMessagingFlavor();
		flavor.setName("payment-mqtt");
		flavor.getBrokers().add("tcp://nowhere.test:1883");
		flavor.setChannel("payments");
		flavor.getOperationFlavors().add(served);
		return flavor;
	}
}
