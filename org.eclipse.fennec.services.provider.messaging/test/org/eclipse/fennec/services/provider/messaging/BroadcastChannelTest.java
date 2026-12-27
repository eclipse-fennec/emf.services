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
package org.eclipse.fennec.services.provider.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

import org.eclipse.fennec.services.cloudevents.CloudEventCodec;
import org.eclipse.fennec.services.cloudevents.CloudEvents;
import org.junit.jupiter.api.Test;

/** When a shared stream begins, pauses, begins again and ends; every step on the test's thread. */
class BroadcastChannelTest {

	private static final CloudEventCodec.Message VALUE = message(CloudEvents.TYPE_BROADCAST);

	private static final CloudEventCodec.Message END = message(CloudEvents.TYPE_BROADCAST_END);

	private static CloudEventCodec.Message message(String type) {
		return new CloudEventCodec.Message(CloudEvents.newEnvelope(type, "/test", null), null);
	}

	/** One time a service was asked for its stream. */
	private static final class Asked implements Flow.Subscription {

		private final Object service;

		private final Flow.Subscriber<? super CloudEventCodec.Message> subscriber;

		private int requested;

		private boolean cancelled;

		Asked(Object service, Flow.Subscriber<? super CloudEventCodec.Message> subscriber) {
			this.service = service;
			this.subscriber = subscriber;
		}

		@Override
		public void request(long n) {
			requested += n;
		}

		@Override
		public void cancel() {
			cancelled = true;
		}
	}

	private final List<Asked> asked = new ArrayList<>();

	private final List<CloudEventCodec.Message> published = new ArrayList<>();

	private final Deque<Runnable> tasks = new ArrayDeque<>();

	private Object service = "one";

	private boolean connected;

	private final BroadcastChannel broadcast = new BroadcastChannel("beats", () -> service,
			from -> subscriber -> {
				Asked now = new Asked(from, subscriber);
				asked.add(now);
				subscriber.onSubscribe(now);
			}, () -> END, this::publish, () -> connected, tasks::add);

	private CompletionStage<Void> publish(CloudEventCodec.Message message) {
		if (!connected) {
			return CompletableFuture.failedFuture(new IllegalStateException("no connection"));
		}
		published.add(message);
		return CompletableFuture.completedFuture(null);
	}

	private void check() {
		broadcast.check();
		settle();
	}

	private void settle() {
		while (!tasks.isEmpty()) {
			tasks.poll().run();
		}
	}

	@Test
	void aRunBeginsOnlyWithAConnectionAndAService() {
		service = null;
		check();
		connected = true;
		check();
		assertThat(asked).as("no service yet").isEmpty();

		service = "one";
		check();
		assertThat(asked).hasSize(1);
		check();
		assertThat(asked).as("the same service is not asked twice").hasSize(1);
	}

	@Test
	void theNextValueIsAskedForAsideAndNotByWhoeverConfirms() {
		connected = true;
		check();
		asked.get(0).subscriber.onNext(VALUE);
		assertThat(asked.get(0).requested).as("the confirmation asked for nothing itself").isEqualTo(1);
		settle();
		assertThat(asked.get(0).requested).isEqualTo(2);
	}

	@Test
	void aValueThatFindsNoConnectionEndsTheRunAndTheNextConnectionBeginsAnother() {
		connected = true;
		check();
		connected = false;
		asked.get(0).subscriber.onNext(VALUE);
		settle();
		assertThat(asked.get(0).cancelled).isTrue();
		assertThat(asked.get(0).requested).isEqualTo(1);

		connected = true;
		check();
		assertThat(asked).hasSize(2);
		asked.get(1).subscriber.onNext(VALUE);
		assertThat(published).containsExactly(VALUE);
	}

	@Test
	void anotherServiceTakesOver() {
		connected = true;
		check();
		service = "two";
		check();
		assertThat(asked.get(0).cancelled).isTrue();
		assertThat(asked.get(1).service).isEqualTo("two");
		asked.get(0).subscriber.onNext(VALUE);
		assertThat(published).as("a value of the run before is none any more").isEmpty();
	}

	@Test
	void aStreamThatEndedIsOverUntilAnotherServiceComes() {
		connected = true;
		check();
		asked.get(0).subscriber.onComplete();
		check();
		assertThat(published).containsExactly(END);
		assertThat(asked).hasSize(1);

		service = "two";
		check();
		assertThat(asked).hasSize(2);
	}

	@Test
	void receiversHearOfTheEndOnceWhenTheContractIsNoLongerServed() {
		connected = true;
		check();
		broadcast.close();
		assertThat(asked.get(0).cancelled).isTrue();
		broadcast.close();
		assertThat(published).containsExactly(END);
		check();
		assertThat(asked).hasSize(1);
	}
}
