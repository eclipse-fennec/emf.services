/**
 * Copyright (c) 2026 Data In Motion and others.
 * All rights reserved.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Data In Motion - initial API and implementation
 */
package org.eclipse.fennec.services.client.rest.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.eclipse.fennec.services.ConsumerCapability;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.IntProperty;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.common.RetryLaterException;
import org.junit.jupiter.api.Test;

/** The query-parameter side of GET /references (#56); the TS twin is {@code broker-http.test.ts}. */
class LookupHttpProxyTest {

	@Test
	void flavorsTravelAsCsvInDeclaredOrder() {
		assertThat(LookupHttpProxy.flavorCsv(List.of(FlavorKind.MQTT, FlavorKind.REST))).isEqualTo("MQTT,REST");
		assertThat(LookupHttpProxy.flavorCsv(List.of())).isEmpty();
	}

	@Test
	void aBrokerThatIsNotReadyYetSaysWhenToComeBack() throws IOException {
		try (RealHttp http = new RealHttp()) {
			http.serve("/broker", exchange -> {
				exchange.getResponseHeaders().add("Retry-After", "7");
				exchange.sendResponseHeaders(503, -1);
				exchange.close();
			});
			RestTransport transport = http.transport(Map.of());
			LookupHttpProxy lookup = new LookupHttpProxy();
			RealHttp.set(lookup, "tx", transport);
			SessionsHttpProxy sessions = new SessionsHttpProxy();
			RealHttp.set(sessions, "tx", transport);
			CatalogHttpProxy catalog = new CatalogHttpProxy();
			RealHttp.set(catalog, "tx", transport);

			assertThatThrownBy(() -> lookup.getServiceReferences("Payment", null, null))
				.isInstanceOf(RetryLaterException.class);
			assertThatThrownBy(() -> sessions.getSession("me")).isInstanceOf(RetryLaterException.class);
			assertThatThrownBy(catalog::getRegistry).isInstanceOf(RetryLaterException.class);
		}
	}

	@Test
	void aRefusedLookupSaysWhy() throws IOException {
		try (RealHttp http = new RealHttp()) {
			http.serve("/broker", exchange -> {
				byte[] reason = "the role service-consumer is missing".getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "text/plain");
				exchange.sendResponseHeaders(403, reason.length);
				exchange.getResponseBody().write(reason);
				exchange.close();
			});
			LookupHttpProxy lookup = new LookupHttpProxy();
			RealHttp.set(lookup, "tx", http.transport(Map.of()));

			assertThatThrownBy(() -> lookup.getServiceReferences("Payment", null, null))
				.hasMessageContaining("403").hasMessageContaining("service-consumer is missing");
		}
	}

	@Test
	void theContractFingerprintTravelsAsTheFingerprintParameter() {
		ConsumerCapability cap = ServicesFactory.eINSTANCE.createConsumerCapability();
		StringProperty fp = ServicesFactory.eINSTANCE.createStringProperty();
		fp.setName("ddsr.fingerprint");
		fp.setValue("sd1:abc");
		cap.getProperties().add(fp);

		assertThat(LookupHttpProxy.requestedFingerprint(cap)).isEqualTo("sd1:abc");
	}

	@Test
	void noCapabilityBlankOrForeignPropertiesMeanNoFingerprint() {
		assertThat(LookupHttpProxy.requestedFingerprint(null)).isNull();

		ConsumerCapability cap = ServicesFactory.eINSTANCE.createConsumerCapability();
		StringProperty blank = ServicesFactory.eINSTANCE.createStringProperty();
		blank.setName("ddsr.fingerprint");
		blank.setValue("  ");
		IntProperty other = ServicesFactory.eINSTANCE.createIntProperty();
		other.setName("ddsr.fingerprint");
		other.setValue(7);
		cap.getProperties().add(blank);
		cap.getProperties().add(other);

		assertThat(LookupHttpProxy.requestedFingerprint(cap)).as("only a non-blank StringProperty counts").isNull();
	}
}
