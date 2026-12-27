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

import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.eclipse.fennec.services.OverflowPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** One source and many receivers: whose run a signal belongs to, when one begins and how it ends. */
@Timeout(30)
class SharedStreamTest {

	/** A source the test drives. */
	private static final class Source implements Flow.Publisher<Integer>, Flow.Subscription {

		final CountDownLatch subscribed = new CountDownLatch(1);

		final CountDownLatch cancelled = new CountDownLatch(1);

		final AtomicInteger asked = new AtomicInteger();

		final CountDownLatch askedFirst = new CountDownLatch(1);

		private final boolean atOnce;

		volatile Flow.Subscriber<? super Integer> run;

		volatile Thread subscribedOn;

		Source(boolean atOnce) {
			this.atOnce = atOnce;
		}

		@Override
		public void subscribe(Flow.Subscriber<? super Integer> subscriber) {
			run = subscriber;
			subscribedOn = Thread.currentThread();
			if (atOnce) {
				subscriber.onSubscribe(this);
			}
			subscribed.countDown();
		}

		@Override
		public void request(long n) {
			asked.addAndGet((int) n);
			askedFirst.countDown();
		}

		@Override
		public void cancel() {
			cancelled.countDown();
		}
	}

	private static final class Receiver implements Flow.Subscriber<Integer> {

		final BlockingQueue<Object> heard = new LinkedBlockingQueue<>();

		final CountDownLatch stands = new CountDownLatch(1);

		private final long asks;

		Flow.Subscription subscription;

		Receiver(long asks) {
			this.asks = asks;
		}

		@Override
		public void onSubscribe(Flow.Subscription given) {
			subscription = given;
			if (asks > 0) {
				given.request(asks);
			}
		}

		@Override
		public void onNext(Integer value) {
			heard.add(value);
		}

		@Override
		public void onError(Throwable failure) {
			heard.add(failure);
		}

		@Override
		public void onComplete() {
			heard.add("end");
		}

		Object next() throws InterruptedException {
			return heard.poll(10, TimeUnit.SECONDS);
		}
	}

	private static SharedStream<Integer> over(OverflowPolicy policy, int buffer, Source... runs) {
		AtomicInteger next = new AtomicInteger();
		return new SharedStream<>(() -> runs[next.getAndIncrement()], policy, buffer, "readings");
	}

	private static Receiver join(SharedStream<Integer> shared, long asks) {
		Receiver receiver = new Receiver(asks);
		shared.subscribe(receiver, receiver.stands::countDown);
		return receiver;
	}

	private static void reached(CountDownLatch latch) throws InterruptedException {
		assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
	}

	@Test
	void theSourceIsAskedOnceAndSubscribedOnAThreadOfItsOwn() throws Exception {
		Source source = new Source(true);
		SharedStream<Integer> shared = over(null, 4, source);
		Receiver first = join(shared, 10);
		reached(first.stands);
		Receiver second = join(shared, 10);
		reached(second.stands);

		source.run.onNext(1);
		source.run.onComplete();

		assertThat(source.subscribedOn).isNotSameAs(Thread.currentThread());
		assertThat(first.next()).isEqualTo(1);
		assertThat(first.next()).isEqualTo("end");
		assertThat(second.next()).isEqualTo(1);
		assertThat(second.next()).isEqualTo("end");
	}

	@Test
	void aReceiverStandsOnlyOnceTheSourceHasAcceptedTheRun() throws Exception {
		Source source = new Source(false);
		Receiver receiver = join(over(null, 4, source), 10);
		reached(source.subscribed);
		assertThat(receiver.stands.getCount()).isEqualTo(1);

		source.run.onSubscribe(source);

		reached(receiver.stands);
	}

	@Test
	void aFailedStartIsToldAndTheNextReceiverTriesAgain() throws Exception {
		Source good = new Source(true);
		AtomicInteger asked = new AtomicInteger();
		SharedStream<Integer> shared = new SharedStream<>(() -> {
			if (asked.incrementAndGet() == 1) {
				throw new IllegalStateException("not yet");
			}
			return good;
		}, OverflowPolicy.FAIL, 4, "readings");

		assertThat(join(shared, 1).next()).isInstanceOf(IllegalStateException.class);
		Receiver second = join(shared, 1);
		reached(second.stands);
		good.run.onNext(7);

		assertThat(second.next()).isEqualTo(7);
	}

	@Test
	void aSubscriptionThatComesAfterEverybodyLeftIsCancelled() throws Exception {
		Source late = new Source(false);
		Source next = new Source(true);
		SharedStream<Integer> shared = over(null, 4, late, next);
		Receiver first = join(shared, 1);
		reached(late.subscribed);
		first.subscription.cancel();
		Receiver second = join(shared, 5);
		reached(second.stands);

		late.run.onSubscribe(late);
		late.run.onNext(1);
		next.run.onNext(2);

		reached(late.cancelled);
		assertThat(second.next()).isEqualTo(2);
		assertThat(second.heard).isEmpty();
	}

	@Test
	void theEndOfAnAbandonedRunDoesNotEndTheNext() throws Exception {
		Source before = new Source(true);
		Source next = new Source(true);
		SharedStream<Integer> shared = over(null, 4, before, next);
		Receiver first = join(shared, 1);
		reached(first.stands);
		first.subscription.cancel();
		reached(before.cancelled);
		Receiver second = join(shared, 5);
		reached(second.stands);

		before.run.onComplete();
		next.run.onNext(3);

		assertThat(second.next()).isEqualTo(3);
	}

	@Test
	void blockAsksForTheNextValueOnceEveryReceiverHasRoom() throws Exception {
		Source source = new Source(true);
		SharedStream<Integer> shared = over(OverflowPolicy.BLOCK, 2, source);
		Receiver fast = join(shared, 100);
		Receiver slow = join(shared, 0);
		reached(slow.stands);
		// The first value is asked for after the receivers were told.
		reached(source.askedFirst);

		source.run.onNext(1);
		source.run.onNext(2);
		assertThat(source.asked).as("the slow one has no room for a third").hasValue(2);

		slow.subscription.request(1);
		assertThat(source.asked).hasValue(3);
		source.run.onNext(3);
		assertThat(source.asked).hasValue(3);
		slow.subscription.cancel();
		assertThat(source.asked).as("whoever left holds up nobody").hasValue(4);
		assertThat(List.of(fast.next(), fast.next(), fast.next())).containsExactly(1, 2, 3);
	}

	@Test
	void aSlowReceiverLosesTheOldestOrFailsAndTheOthersGoOn() throws Exception {
		for (OverflowPolicy policy : List.of(OverflowPolicy.DISCARD_OLDEST, OverflowPolicy.FAIL)) {
			Source source = new Source(true);
			SharedStream<Integer> shared = over(policy, 3, source);
			Receiver fast = join(shared, 100);
			Receiver slow = join(shared, 0);
			reached(slow.stands);

			IntStream.range(0, 10).forEach(source.run::onNext);
			source.run.onComplete();
			slow.subscription.request(100);

			assertThat(fast.heard).as("%s", policy).hasSize(11).endsWith("end");
			if (policy == OverflowPolicy.FAIL) {
				assertThat(slow.heard).startsWith(0, 1, 2).hasSize(4);
				assertThat(slow.heard.stream().skip(3).findFirst().orElseThrow())
						.isInstanceOfSatisfying(IllegalStateException.class,
								behind -> assertThat(behind).hasMessageContaining("readings fell behind"));
			} else {
				assertThat(slow.heard).containsExactly(7, 8, 9, "end");
			}
		}
	}
}
