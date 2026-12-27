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
import java.util.List;

import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What a change takes over, and what counts as one for whoever watches the broker. */
class BrokerCountsChangesTest extends BrokerTestBase {

	private long count() {
		return broker.runtimeSnapshot().changeCount;
	}

	@Test
	@DisplayName("a sweep that finds nothing and a refused call are no change")
	void nothingDoneIsNoChange() {
		publish("1.0.0");
		long before = count();

		broker.retireLostProviders(Instant.now());
		broker.advanceUpdatePolicies(Instant.now());
		broker.expireSessions(Instant.now());
		withdraw("9.9.9");
		assertThat(count()).isEqualTo(before);

		withdraw("1.0.0");
		assertThat(count()).isGreaterThan(before);
	}

	@Test
	void aModificationTakesTheTagsOver() {
		publish("1.0.0");
		ServiceProvider changed = provider("1.0.0");
		changed.getImplementations().get(0).getTags().addAll(List.of("payment/card"));

		modify(changed);

		ServiceImplementation live = broker.liveRegistry().getImplementations().get(0);
		assertThat(live.getTags()).containsExactly("payment/card");
	}
}
