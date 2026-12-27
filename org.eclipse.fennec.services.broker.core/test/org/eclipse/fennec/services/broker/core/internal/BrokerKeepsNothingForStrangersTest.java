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

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;

import org.eclipse.fennec.services.ServiceImplementation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Names a caller makes up leave nothing behind in the broker. */
class BrokerKeepsNothingForStrangersTest extends BrokerTestBase {

	private BrokerState state() {
		return new BrokerState(tmp.resolve("other.xmi"), null, new SteadyClock());
	}

	@Test
	void aConsumerWithoutASessionIsNotRemembered() {
		Sessions sessions = new Sessions(state());

		sessions.consumerDisconnected("nobody");

		assertThat(sessions.isConnected("nobody")).isTrue();
	}

	@Test
	void aRemovedSessionLeavesNothing() {
		Sessions sessions = new Sessions(state());
		sessions.putSession(session("consumer"), null);
		sessions.consumerDisconnected("consumer");
		assertThat(sessions.isConnected("consumer")).isFalse();

		sessions.deleteSession("consumer");

		assertThat(sessions.isConnected("consumer")).isTrue();
	}

	@Test
	void onlyLookupsOfKnownContractsAreRemembered() {
		BrokerState state = state();
		ColdCache cold = new ColdCache(state, null, null, null, null);
		state.registry().getCatalog().add(contract("Known"));

		cold.touchAndRehydrate("Known");
		cold.touchAndRehydrate("Made up");

		assertThat(cold.anyInterfaceLookedUpSince(implementing("Known"), Instant.EPOCH)).isTrue();
		assertThat(cold.anyInterfaceLookedUpSince(implementing("Made up"), Instant.EPOCH)).isFalse();
	}

	private static ServiceImplementation implementing(String contract) {
		ServiceImplementation implementation = provider("1.0.0").getImplementations().get(0);
		implementation.getServiceInterfaces().clear();
		implementation.getServiceInterfaces().add(contract(contract));
		return implementation;
	}

	@Test
	@DisplayName("a provider that offers nothing any more is not taken over from an old snapshot")
	void emptyProvidersAreNotRestored() throws IOException {
		publish("1.0.0");
		broker.close();
		String snapshot = Files.readString(file);
		assertThat(snapshot).contains("providers=\"/1\"");
		Files.writeString(file, snapshot.replace("providers=\"/1\"", "providers=\"/1 /2\"").replace("</xmi:XMI>",
				"<services:ServiceProvider name=\"gone\" version=\"1.0.0\"/></xmi:XMI>"));

		broker = open();

		assertThat(broker.liveRegistry().getProviders()).hasSize(1);
	}
}
