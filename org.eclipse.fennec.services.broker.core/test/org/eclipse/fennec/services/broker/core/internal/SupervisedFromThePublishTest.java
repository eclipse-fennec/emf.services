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
package org.eclipse.fennec.services.broker.core.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** A provider that says its heartbeat interval with the publish is supervised from there on. */
class SupervisedFromThePublishTest extends BrokerTestBase {

	private Diagnostic publishWith(int interval) {
		ServiceProvider provider = provider("1.0.0");
		return broker.publishImplementation(provider, provider.getImplementations().get(0), interval);
	}

	private int lostAfter(long seconds) {
		return broker.retireLostProviders(Instant.now().plusSeconds(seconds));
	}

	@Test
	@DisplayName("one that stops before its first heartbeat is lost after two intervals")
	void itIsLostWithoutAnyHeartbeat() {
		publishWith(30);

		assertThat(lostAfter(55)).isZero();
		assertThat(lostAfter(61)).isEqualTo(1);
		assertThat(references()).isEmpty();
	}

	@Test
	void theIntervalSurvivesARestart() {
		publishWith(30);
		restart();

		assertThat(lostAfter(55)).isZero();
		assertThat(lostAfter(61)).isEqualTo(1);
	}

	@Test
	@DisplayName("one that says nothing is supervised from its first heartbeat, as before")
	void withoutAnIntervalNothingChanges() {
		publishWith(0);
		assertThat(lostAfter(1_000_000)).isZero();

		broker.heartbeat(reference().getId(), 30);

		assertThat(lostAfter(61)).isEqualTo(1);
	}

	@Test
	void aPublishThatIsNotSavedSupervisesNothing() throws Exception {
		try (AutoCloseable restored = unwritable()) {
			publishWith(30);
		}

		assertThat(broker.providerLeaseCount()).isZero();
	}

	@Test
	@DisplayName("an interval nobody would be found lost by is refused, and the setting is named")
	void anIntervalHasALimit() {
		assertThat(publishWith(86_401)).satisfies(refused -> {
			assertThat(refused.getCode()).isEqualTo(DdsrDiagnostics.CODE_HEARTBEAT_INVALID);
			assertThat(refused.getMessage()).contains("heartbeat.interval.max.seconds");
		});
		assertThat(publishWith(-1).getCode()).isEqualTo(DdsrDiagnostics.CODE_HEARTBEAT_INVALID);
		assertThat(references()).isEmpty();

		publishWith(86_400);
		String id = reference().getId();
		assertThat(broker.heartbeat(id, Long.MAX_VALUE).getCode()).isEqualTo(DdsrDiagnostics.CODE_HEARTBEAT_INVALID);
		assertThat(lostAfter(2 * 86_400 + 1)).isEqualTo(1);
	}
}
