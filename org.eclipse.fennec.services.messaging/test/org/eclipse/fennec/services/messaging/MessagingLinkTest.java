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
package org.eclipse.fennec.services.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.fennec.services.messaging.FakeInstance.waitFor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.fennec.services.cloudevents.CloudEventCodec;
import org.eclipse.fennec.services.cloudevents.CloudEvents;
import org.eclipse.fennec.services.messaging.MessagingLink.NoReplyAddressException;
import org.eclipse.fennec.services.messaging.MessagingLink.NotSentException;
import org.eclipse.fennec.services.messaging.MessagingLink.Reply;
import org.eclipse.fennec.services.messaging.MessagingLink.Watcher;
import org.gecko.messaging.api.Message;
import org.gecko.messaging.api.runtime.ConnectionState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.osgi.service.cm.Configuration;
import org.osgi.util.promise.Deferred;

/** What a link does with the threads of its instance, and with subscriptions that end. */
@Timeout(30)
class MessagingLinkTest {

	private FakeInstance instance;

	private MessagingLink link;

	@BeforeEach
	void open() throws Exception {
		instance = new FakeInstance();
		link = instance.connected();
	}

	@AfterEach
	void close() {
		link.close();
	}

	private static CloudEventCodec.Message event(int bytes) {
		return new CloudEventCodec.Message(CloudEvents.newEnvelope(CloudEvents.TYPE_INVOKE, "/test", null),
				new byte[bytes]);
	}

	/** Remembers what it was told. */
	private static final class Watching implements Watcher {

		final List<String> told = new CopyOnWriteArrayList<>();

		@Override
		public void lost(Throwable why) {
			told.add("lost " + why.getMessage());
		}

		@Override
		public void restored() {
			told.add("restored");
		}
	}

	@Test
	void anAnswerIsHandedOverWithoutWaitingForTheBroker() throws Exception {
		instance.confirm = false;
		AtomicReference<CompletionStage<Void>> sent = new AtomicReference<>();
		link.serve("calls", 1, (topic, request, reply) -> sent.set(reply.send(event(10))));

		instance.deliver(0, FakeInstance.message("calls", "answers"));
		waitFor(() -> sent.get() != null);

		CompletableFuture<Void> answer = sent.get().toCompletableFuture();
		assertThat(answer).as("the broker has not confirmed yet").isNotDone();
		instance.published.get(0).resolve(null);
		answer.get(5, TimeUnit.SECONDS);
	}

	@Test
	void aRequestWithoutAReplyAddressCannotBeAnswered() throws Exception {
		AtomicReference<Reply> way = new AtomicReference<>();
		link.serve("calls", 1, (topic, request, reply) -> way.set(reply));

		instance.deliver(0, FakeInstance.message("calls", null));
		waitFor(() -> way.get() != null);

		assertThatThrownBy(() -> way.get().send(event(1)).toCompletableFuture().get(5, TimeUnit.SECONDS))
				.hasCauseInstanceOf(NoReplyAddressException.class);
	}

	@Test
	void moreMessagesThanTheLibraryTakesWaitForTheOnesBeforeThem() throws Exception {
		instance.confirm = false;
		List<CompletionStage<Void>> sent = new CopyOnWriteArrayList<>();
		for (int i = 0; i < Outbox.IN_FLIGHT + 5; i++) {
			sent.add(link.publishLater("events", event(1), 1));
		}
		assertThat(instance.published).hasSize(Outbox.IN_FLIGHT);

		instance.published.get(0).resolve(null);
		waitFor(() -> instance.published.size() == Outbox.IN_FLIGHT + 1);
		instance.confirm = true;
		List.copyOf(instance.published).stream().skip(1).forEach(settling -> settling.resolve(null));
		for (CompletionStage<Void> each : sent) {
			each.toCompletableFuture().get(5, TimeUnit.SECONDS);
		}
	}

	@Test
	void aBrokerThatDoesNotKeepUpGetsNoEndlessQueue() {
		instance.confirm = false;
		for (int i = 0; i < Outbox.IN_FLIGHT + Outbox.WAITING; i++) {
			assertThat(link.publishLater("events", event(1), 1).toCompletableFuture()).isNotDone();
		}
		assertThat(link.publishLater("events", event(1), 1).toCompletableFuture()).isCompletedExceptionally()
				.failsWithin(1, TimeUnit.SECONDS).withThrowableOfType(ExecutionException.class)
				.withCauseInstanceOf(NotSentException.class);
	}

	@Test
	void withoutAConnectionNothingIsSentAndTheFailureSaysSo() {
		instance.state(ConnectionState.DISCONNECTED);

		for (CompletionStage<?> refused : List.of(link.publishLater("events", event(1), 1),
				link.requestLater("calls", event(1), 1, 1_000))) {
			assertThatThrownBy(() -> refused.toCompletableFuture().get(5, TimeUnit.SECONDS))
					.hasCauseInstanceOf(NotSentException.class);
		}
	}

	@Test
	void whatFollowsAnAnswerDoesNotHoldUpTheThreadThatBringsIt() throws Exception {
		Deferred<Message> answer = new Deferred<>();
		when(instance.requests.publishWithReply(any())).thenReturn(answer.getPromise());
		CountDownLatch held = new CountDownLatch(1);
		CountDownLatch running = new CountDownLatch(1);
		link.requestLater("calls", event(1), 1, 1_000).thenAccept(there -> {
			running.countDown();
			awaitQuietly(held);
		});
		Thread bringing = Thread.ofPlatform().daemon()
				.start(() -> answer.resolve(FakeInstance.message("answers", null)));

		assertThat(running.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(bringing.join(Duration.ofSeconds(5))).as("the library's thread is free").isTrue();
		held.countDown();
	}

	private static void awaitQuietly(CountDownLatch latch) {
		try {
			latch.await(20, TimeUnit.SECONDS);
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
	}

	@Test
	void aSubscriptionTheBrokerTakesAwayIsToldAndTriedAgain() throws Exception {
		link.retryMillis = 50;
		Watching watching = new Watching();
		link.serve("calls", 1, (topic, request, reply) -> {
		}, watching);
		instance.refuse = new IllegalStateException("not allowed");

		instance.end(0, new IllegalStateException("not allowed any more"));
		waitFor(() -> !watching.told.isEmpty());
		assertThat(watching.told).containsExactly("lost not allowed any more");

		instance.refuse = null;
		waitFor(() -> watching.told.size() == 2);
		assertThat(watching.told).endsWith("restored");
		assertThat(instance.subscribers).hasSize(2);
	}

	@Test
	void aReceiverIsToldThatItsLinkWasClosed() throws Exception {
		List<Throwable> ends = new CopyOnWriteArrayList<>();
		link.subscribe("beats", 1, new MessagingLink.Buffer(4, "FAIL"), (topic, message) -> {
		}, ends::add);

		link.close();

		waitFor(() -> !ends.isEmpty());
		assertThat(ends).hasSize(1);
	}

	@Test
	void aReceiverThatLeavesIsToldNothing() throws Exception {
		List<Throwable> ends = new CopyOnWriteArrayList<>();
		AutoCloseable subscribed = link.subscribe("beats", 1, new MessagingLink.Buffer(4, "FAIL"),
				(topic, message) -> {
				}, ends::add);
		subscribed.close();
		instance.end(0, null);
		CountDownLatch after = new CountDownLatch(1);
		link.onConnected(again -> after.countDown());
		assertThat(after.await(5, TimeUnit.SECONDS)).isTrue();

		assertThat(ends).isEmpty();
	}

	@Test
	void aClosedLinkTakesNoSubscription() {
		link.close();
		assertThatThrownBy(() -> link.subscribe("late", 1, (topic, message) -> {
		})).isInstanceOf(NotSentException.class);
	}

	@Test
	void theInstancesOfAnEarlierRunAreDeleted() throws Exception {
		FakeInstance later = new FakeInstance();
		Configuration left = mock(Configuration.class);
		when(later.configurations.listConfigurations(contains("(!(fennec.framework=this-run))")))
				.thenReturn(new Configuration[] { left });

		try (MessagingLink opened = later.connected()) {
			verify(left).delete();
			assertThat(later.written.get(0).get(MessagingLink.FRAMEWORK_PROPERTY)).isEqualTo("this-run");
		}
	}
}
