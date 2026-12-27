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
package org.eclipse.fennec.services.client.messaging.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/** Which brokers get a password, and which do not. */
class CredentialBrokersTest {

	private static boolean gets(String broker, String... named) {
		return new CredentialBrokers(List.of(named)).contains(broker);
	}

	@Test
	void aHostMeansEveryPortOfIt() {
		assertThat(gets("tcp://mosquitto:1883", "mosquitto")).isTrue();
		assertThat(gets("ssl://MOSQUITTO:8883", "mosquitto")).isTrue();
		assertThat(gets("tcp://mosquitto.example.org:1883", "mosquitto")).isFalse();
		assertThat(gets("tcp://other:1883", "mosquitto")).isFalse();
	}

	@Test
	void aPortMeansThatPort() {
		assertThat(gets("tcp://mosquitto:1883", "mosquitto:1883")).isTrue();
		assertThat(gets("tcp://mosquitto", "mosquitto:1883")).as("the standard port").isTrue();
		assertThat(gets("tcp://mosquitto:1884", "mosquitto:1883")).isFalse();
		assertThat(gets("tcp://[::1]:1883", "[::1]")).isTrue();
	}

	@Test
	void aTlsUrlMeansTlsOnly() {
		assertThat(gets("ssl://mosquitto:8883", "ssl://mosquitto:8883")).isTrue();
		assertThat(gets("tcp://mosquitto:8883", "ssl://mosquitto:8883")).isFalse();
		assertThat(gets("amqps://rabbit:5671/vhost", "amqps://rabbit:5671")).isTrue();
	}

	@Test
	void whatStandsBeforeTheHostIsNotTheHost() {
		assertThat(gets("tcp://mosquitto@other:1883", "mosquitto")).isFalse();
		assertThat(gets("tcp://other:1883/mosquitto", "mosquitto")).isFalse();
	}

	@Test
	void nothingNamedIsNoBroker() {
		assertThat(gets("tcp://mosquitto:1883")).isFalse();
		assertThat(new CredentialBrokers(List.of(" ")).isEmpty()).isTrue();
	}
}
