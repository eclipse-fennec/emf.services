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

package org.eclipse.fennec.services.invocation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** What several threads tell, as every subscriber hears it: in order, one at a time, to the last value. */
@Timeout(30)
class BroadcastTest {

	/** Takes what it asked for, and notices when it is called by two threads at once. */
	private static class Taking implements Flow.Subscriber<Integer> {

		final List<Integer> values = Collections.synchronizedList(new ArrayList<>());

		final AtomicInteger inside = new AtomicInteger();

		final AtomicInteger together = new AtomicInteger();

		final CountDownLatch over = new CountDownLatch(1);

		volatile Throwable failure;

		volatile boolean complete;

		Flow.Subscription subscription;

		@Override
		public void onSubscribe(Flow.Subscription given) {
			subscription = given;
		}

		@Override
		public void onNext(Integer value) {
			alone(() -> values.add(value));
		}

		@Override
		public void onError(Throwable reason) {
			alone(() -> failure = reason);
			over.countDown();
		}

		@Override
		public void onComplete() {
			alone(() -> complete = true);
			over.countDown();
		}

		void alone(Runnable work) {
			if (inside.incrementAndGet() > 1) {
				together.incrementAndGet();
			}
			Thread.yield();
			work.run();
			inside.decrementAndGet();
		}
	}

	private static Taking subscribed(Broadcast<Integer> broadcast) {
		Taking taking = new Taking();
		broadcast.publisher().subscribe(taking);
		return taking;
	}

	@Test
	void valuesArriveOneAtATimeAndInOrderWhoeverTellsAndAsks() throws Exception {
		Broadcast<Integer> broadcast = new Broadcast<>();
		Taking taking = subscribed(broadcast);
		int count = 5_000;
		Thread telling = Thread.ofVirtual().start(() -> {
			IntStream.range(0, count).forEach(broadcast::accept);
			broadcast.close();
		});
		Thread asking = Thread.ofVirtual().start(() -> {
			for (int i = 0; i < count; i++) {
				taking.subscription.request(1);
			}
		});
		telling.join();
		asking.join();

		assertThat(taking.over.await(10, TimeUnit.SECONDS)).isTrue();
		assertThat(taking.together).as("two threads in the subscriber at once").hasValue(0);
		assertThat(taking.values).isEqualTo(IntStream.range(0, count).boxed().toList());
		assertThat(taking.complete).isTrue();
	}

	@Test
	void theEndWaitsForWhatWasToldBefore() {
		Broadcast<Integer> broadcast = new Broadcast<>();
		Taking taking = subscribed(broadcast);
		broadcast.accept(1);
		broadcast.accept(2);

		broadcast.close();
		broadcast.accept(3);

		assertThat(taking.complete).isFalse();
		taking.subscription.request(1);
		assertThat(taking.complete).isFalse();
		taking.subscription.request(1);
		assertThat(taking.values).containsExactly(1, 2);
		assertThat(taking.complete).isTrue();
		assertThat(broadcast.hasReceivers()).isFalse();
	}

	@Test
	void whoeverSubscribesAfterTheEndHearsAgain() {
		Broadcast<Integer> broadcast = new Broadcast<>();
		subscribed(broadcast);
		broadcast.close();

		Taking next = subscribed(broadcast);
		next.subscription.request(1);
		broadcast.accept(4);

		assertThat(next.values).containsExactly(4);
	}

	@Test
	void askingForNothingIsAnError() {
		Broadcast<Integer> broadcast = new Broadcast<>();
		Taking taking = subscribed(broadcast);

		taking.subscription.request(0);

		assertThat(taking.failure).isInstanceOf(IllegalArgumentException.class);
		assertThat(broadcast.hasReceivers()).isFalse();
	}

	@Test
	void whoeverNeverAsksIsEndedInsteadOfFillingTheMemory() {
		Broadcast<Integer> broadcast = new Broadcast<>(3);
		Taking taking = subscribed(broadcast);
		IntStream.range(0, 10).forEach(broadcast::accept);

		assertThat(taking.failure).as("what waits comes first").isNull();
		taking.subscription.request(10);

		assertThat(taking.values).containsExactly(0, 1, 2);
		assertThat(taking.failure).hasMessageContaining("fell behind");
		assertThat(broadcast.hasReceivers()).isFalse();
	}

	@Test
	void aReceiverThatFailsIsLeftOutAndTheOthersHearOn() {
		Broadcast<Integer> broadcast = new Broadcast<>();
		Taking failing = new Taking() {
			@Override
			public void onNext(Integer value) {
				throw new IllegalStateException("no");
			}
		};
		broadcast.publisher().subscribe(failing);
		Taking good = subscribed(broadcast);
		failing.subscription.request(5);
		good.subscription.request(5);

		broadcast.accept(1);
		broadcast.accept(2);

		assertThat(good.values).containsExactly(1, 2);
	}

	@Test
	void aCancelledSubscriberHearsNothing() {
		Broadcast<Integer> broadcast = new Broadcast<>();
		Taking taking = subscribed(broadcast);
		taking.subscription.request(5);
		taking.subscription.cancel();

		broadcast.accept(1);
		broadcast.close();

		assertThat(taking.values).isEmpty();
		assertThat(taking.complete).isFalse();
		assertThat(broadcast.hasReceivers()).isFalse();
	}
}
