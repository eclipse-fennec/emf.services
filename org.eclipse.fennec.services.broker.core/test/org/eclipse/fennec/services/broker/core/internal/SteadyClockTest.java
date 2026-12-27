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
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.UpdatePolicy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A device that started in 1970 and has learned the time of day since: the
 * broker's own clock runs on, and nothing may be measured with another one.
 */
class SteadyClockTest extends BrokerTestBase {

	private final AtomicLong nanos = new AtomicLong(Long.MAX_VALUE - 5);

	private final SteadyClock clock = new SteadyClock(Instant.EPOCH, nanos::get);

	@Override
	DdsrBrokerImpl open() {
		DdsrBrokerImpl opened = new DdsrBrokerImpl(new BrokerSettings(file, 0, 60, 0, 0, 0, 30_000),
				new InMemoryLookupBackend(), sink, clock);
		sink.deliveredBy(opened);
		return opened;
	}

	private Instant after(long seconds) {
		nanos.addAndGet(Duration.ofSeconds(seconds).toNanos());
		return clock.now();
	}

	@Test
	void aProviderIsLostAfterTwoIntervals() {
		publish("1.0.0");
		broker.heartbeat(reference().getId(), 30);

		assertThat(broker.retireLostProviders(after(59))).isZero();
		assertThat(broker.retireLostProviders(after(1))).isEqualTo(1);
	}

	@Test
	void aRestoredProviderHasTwoIntervalsFromTheStart() {
		publish("1.0.0");
		broker.heartbeat(reference().getId(), 30);
		restart();

		assertThat(broker.retireLostProviders(after(59))).isZero();
		assertThat(broker.retireLostProviders(after(1))).isEqualTo(1);
	}

	@Test
	void aSessionExpiresAfterItsLastRenewal() {
		broker.putSession(session("consumer"), List.of());

		assertThat(broker.expireSessions(after(100).minusSeconds(101))).isZero();
		assertThat(broker.expireSessions(clock.now().minusSeconds(99))).isEqualTo(1);
	}

	@Test
	void aDisconnectedSessionExpiresAfterTheGrace() {
		broker.putSession(session("consumer"), List.of());
		broker.consumerDisconnected("consumer");

		assertThat(broker.expireSessions(after(59).minusSeconds(1000))).isZero();
		assertThat(broker.expireSessions(after(1).minusSeconds(1000))).isEqualTo(1);
	}

	@Test
	void aHardCutoverEndsAfterItsGrace() {
		publish("1.0.0");
		ServiceProvider successor = provider("2.0.0");
		ServiceImplementation implementation = successor.getImplementations().get(0);
		implementation.setUpdatePolicy(UpdatePolicy.HARD_CUTOVER);
		ServiceImplementation replaced = provider("1.0.0").getImplementations().get(0);
		implementation.setReplaces(replaced);
		publish(successor);

		assertThat(broker.advanceUpdatePolicies(after(29))).isZero();
		assertThat(broker.advanceUpdatePolicies(after(1))).isEqualTo(1);
	}

	@Test
	void anIdleRegistrationIsParkedAndALookupKeepsItHot() {
		publish("1.0.0");
		after(100);
		references();

		assertThat(broker.coldifyIdle(after(50).minusSeconds(60))).isZero();
		assertThat(broker.coldifyIdle(after(50).minusSeconds(60))).isEqualTo(1);
	}

	@Test
	@DisplayName("what people read is the time of day")
	void theTimeOfDayIsShown() {
		publish("1.0.0");
		broker.heartbeat(reference().getId(), 30);
		after(10);

		assertThat(Instant.ofEpochMilli(broker.runtimeSnapshot().registrations.get(0).lastHeartbeat))
				.isCloseTo(Instant.now().minusSeconds(10), within(5, ChronoUnit.SECONDS));
	}
}
