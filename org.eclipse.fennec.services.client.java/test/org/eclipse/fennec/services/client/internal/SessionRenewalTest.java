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

package org.eclipse.fennec.services.client.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.eclipse.fennec.services.broker.core.BrokerSessions;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** When the session is renewed, and that it is gone once the client is. */
class SessionRenewalTest {

	private final BrokerSessions broker = mock(BrokerSessions.class);

	private final ConsumerSessionKeeper keeper =
			new ConsumerSessionKeeper(broker, "consumer-7", List.of(), List::of);

	@Test
	@DisplayName("a renewal the broker did not take is tried again soon, not in the next interval")
	void aFailedRenewalIsTriedAgainSoon() {
		when(broker.putSession(any(), any())).thenThrow(new IllegalStateException("away"))
				.thenReturn(DdsrDiagnostics.error(502, "bad gateway")).thenReturn(DdsrDiagnostics.ok("renewed"));
		try (SessionRenewal renewal = new SessionRenewal(keeper, 10, 20)) {
			renewal.now();

			verify(broker, timeout(5_000).times(3)).putSession(any(), any());
		}
	}

	@Test
	@DisplayName("a name that belongs to somebody else is not asked for again before the next interval")
	void aForeignNameIsNotTriedAgainSoon() {
		when(broker.putSession(any(), any())).thenReturn(
				DdsrDiagnostics.error(DdsrDiagnostics.CODE_SESSION_OWNERSHIP_VIOLATION, "not yours"));
		try (SessionRenewal renewal = new SessionRenewal(keeper, 10, 20)) {
			renewal.now();

			verify(broker, after(300).times(1)).putSession(any(), any());
		}
	}

	@Test
	@DisplayName("a renewal on its way when the client goes is answered before the session is released")
	void theReleaseIsLast() throws Exception {
		List<String> sent = new CopyOnWriteArrayList<>();
		CountDownLatch onItsWay = new CountDownLatch(1);
		CountDownLatch answer = new CountDownLatch(1);
		when(broker.putSession(any(), any())).thenAnswer(call -> {
			onItsWay.countDown();
			answer.await(5, TimeUnit.SECONDS);
			sent.add("put");
			return DdsrDiagnostics.ok("renewed");
		});
		when(broker.deleteSession(any())).thenAnswer(call -> {
			sent.add("delete");
			return DdsrDiagnostics.ok("released");
		});
		SessionRenewal renewal = new SessionRenewal(keeper);
		renewal.now();
		assertThat(onItsWay.await(5, TimeUnit.SECONDS)).isTrue();

		CompletableFuture<Void> closed = CompletableFuture.runAsync(renewal::close);
		answer.countDown();
		closed.get(5, TimeUnit.SECONDS);

		assertThat(sent).endsWith("delete");
	}

	@Test
	@DisplayName("one that takes longer than the release waits deletes the session it brought back")
	void aLateRenewalCleansUp() throws Exception {
		CountDownLatch onItsWay = new CountDownLatch(1);
		CountDownLatch answer = new CountDownLatch(1);
		when(broker.putSession(any(), any())).thenAnswer(call -> {
			onItsWay.countDown();
			answer.await(20, TimeUnit.SECONDS);
			return DdsrDiagnostics.ok("renewed");
		});
		SessionRenewal renewal = new SessionRenewal(keeper);
		renewal.now();
		assertThat(onItsWay.await(5, TimeUnit.SECONDS)).isTrue();

		renewal.close();
		verify(broker, times(1)).deleteSession("consumer-7");
		answer.countDown();

		verify(broker, timeout(5_000).times(2)).deleteSession("consumer-7");
	}
}
