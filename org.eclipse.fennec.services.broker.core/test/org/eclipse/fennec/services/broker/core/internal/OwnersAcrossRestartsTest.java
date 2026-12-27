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
package org.eclipse.fennec.services.broker.core.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;

import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What a principal registered stays its own: over a restart, while it is parked, and by its provider's name. */
class OwnersAcrossRestartsTest extends BrokerTestBase {

	private static void assertRefused(Diagnostic answer) {
		assertThat(answer.getCode()).as(answer.getMessage()).isEqualTo(DdsrDiagnostics.CODE_IMPL_OWNERSHIP_VIOLATION);
	}

	private static void assertOk(Diagnostic answer) {
		assertThat(answer.getSeverity()).as(answer.getMessage()).isNotEqualTo(DiagnosticSeverity.ERROR);
	}

	@Test
	void afterARestartNobodyElseTakesIt() {
		as("owner", () -> publish("1.0.0"));
		restart();
		String id = reference().getId();

		assertRefused(as("stranger", () -> publish("1.0.0")));
		assertRefused(as("stranger", () -> modify(provider("1.0.0"))));
		assertRefused(as("stranger", () -> withdraw("1.0.0")));
		assertRefused(as("stranger", () -> broker.heartbeat(id, 30)));

		assertOk(as("owner", () -> broker.heartbeat(id, 30)));
		assertOk(as("owner", () -> modify(provider("1.0.0"))));
		assertOk(as("owner", () -> withdraw("1.0.0")));
	}

	@Test
	void whatWasWithdrawnIsFreeForAnybody() {
		as("owner", () -> publish("1.0.0"));
		as("owner", () -> withdraw("1.0.0"));

		assertOk(as("other", () -> publish("1.0.0")));
		restart();

		assertRefused(as("owner", () -> publish("1.0.0")));
		assertOk(as("other", () -> publish("1.0.0")));
	}

	@Test
	void anOwnerThatCannotBeSavedOwnsNothing() throws Exception {
		try (AutoCloseable restored = unwritable()) {
			as("owner", () -> publish("1.0.0"));
		}

		assertOk(as("other", () -> publish("1.0.0")));
	}

	@Test
	@DisplayName("an open broker writes no file of owners")
	void withoutPrincipalsNothingIsWritten() {
		publish("1.0.0");

		assertThat(tmp.resolve("broker-state-owners.properties")).doesNotExist();
	}

	@Test
	@DisplayName("a registration kept from an open broker is claimed by whoever publishes or changes it first")
	void anUnownedRegistrationIsClaimed() {
		publish("1.0.0");

		assertOk(as("owner", () -> modify(provider("1.0.0"))));
		restart();

		assertRefused(as("stranger", () -> publish("1.0.0")));
	}

	@Test
	void aParkedRegistrationKeepsItsOwner() {
		as("owner", () -> publish("1.0.0"));
		broker.coldifyIdle(Instant.now().plusSeconds(60));
		restart();
		assertThat(broker.coldCount()).isEqualTo(1);

		assertRefused(as("stranger", () -> publish("1.0.0")));
		assertThat(as("consumer", this::references)).hasSize(1);

		assertRefused(as("consumer", () -> withdraw("1.0.0")));
		assertOk(as("owner", () -> withdraw("1.0.0")));
	}

	@Test
	@DisplayName("a provider name belongs to whoever holds a registration under it, in any version")
	void nobodyElsePublishesUnderTheNameOfAProvider() {
		as("owner", () -> publish("1.0.0"));
		ServiceProvider sameVersion = provider("2.0.0");
		ServiceProvider otherVersion = provider("2.0.0");
		otherVersion.setVersion("3.0.0");

		assertRefused(as("stranger", () -> publish(sameVersion)));
		assertRefused(as("stranger", () -> publish(otherVersion)));
		assertOk(as("stranger", () -> publish(provider("payments-of-mine", "2.0.0"))));
		assertOk(as("owner", () -> publish("2.0.0")));
		assertThat(references()).hasSize(3);
	}

	@Test
	void aProviderWithoutANameIsRefused() {
		assertThat(publish(provider(null, "1.0.0")).getCode()).isEqualTo(DdsrDiagnostics.CODE_IMPL_INVALID);
		ServiceProvider provider = provider("1.0.0");
		provider.getImplementations().get(0).setName(" ");
		assertThat(publish(provider).getCode()).isEqualTo(DdsrDiagnostics.CODE_IMPL_INVALID);
		assertThat(broker.liveRegistry().getProviders()).isEmpty();
	}

	@Test
	void anUnreadableFileOfOwnersIsKept() throws IOException {
		as("owner", () -> publish("1.0.0"));
		broker.close();
		Files.writeString(tmp.resolve("broker-state-owners.properties"), "broken=\\u00zz");

		broker = open();

		try (var files = Files.list(tmp)) {
			assertThat(files.map(f -> f.getFileName().toString()))
					.anyMatch(name -> name.startsWith("broker-state-owners.properties.unreadable-"));
		}
		assertThat(references()).hasSize(1);
	}
}
