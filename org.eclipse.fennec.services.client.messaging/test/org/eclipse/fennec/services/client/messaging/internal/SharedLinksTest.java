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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.eclipse.fennec.services.client.messaging.internal.SharedLinks.Use;
import org.eclipse.fennec.services.invocation.Flows;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Connections change with the configuration, and no call notices (#391). */
class SharedLinksTest {

	private static final String BROKER = "tcp://broker:1883 ";

	private final List<String> closed = new ArrayList<>();

	private final AtomicInteger opened = new AtomicInteger();

	private final Supplier<String> open = () -> new String("link " + opened.incrementAndGet());

	private final SharedLinks<String> links = new SharedLinks<>(closed::add);

	private final Object before = new Object();

	private final Object after = new Object();

	@Test
	@DisplayName("a connection is shared, and stays when nobody uses it")
	void sharedAndKept() {
		links.begin(before);
		Use<String> first = links.take(before, BROKER, open);
		Use<String> second = links.take(before, BROKER, open);

		assertThat(second.link()).isSameAs(first.link());
		first.close();
		second.close();
		assertThat(closed).isEmpty();
		assertThat(links.take(before, BROKER, open).link()).isEqualTo("link 1");
	}

	@Test
	@DisplayName("an unused connection goes with its configuration, at once")
	void unusedGoesAtOnce() {
		links.begin(before);
		links.take(before, BROKER, open).close();

		links.begin(after);

		assertThat(closed).containsExactly("link 1");
		assertThat(links.take(after, BROKER, open).link()).isEqualTo("link 2");
	}

	@Test
	@DisplayName("a connection in use outlives its configuration until the last call is through")
	void inUseStays() {
		links.begin(before);
		Use<String> call = links.take(before, BROKER, open);
		Use<String> stream = links.take(before, BROKER, open);
		links.begin(after);

		assertThat(closed).isEmpty();
		assertThat(links.take(after, BROKER, open).link()).as("a new call takes the new settings").isEqualTo("link 2");
		call.close();
		call.close();
		assertThat(closed).as("closing twice counts once").isEmpty();
		stream.close();
		assertThat(closed).containsExactly("link 1");
	}

	@Test
	@DisplayName("a call that was prepared before the change opens a connection of its own, and it does not stay")
	void lateCallOfThePastEra() {
		links.begin(before);
		links.begin(after);
		Use<String> late = links.take(before, BROKER, open);
		Use<String> next = links.take(after, BROKER, open);

		assertThat(next.link()).isNotSameAs(late.link());
		late.close();
		assertThat(closed).containsExactly("link 1");
	}

	@Test
	@DisplayName("while one is opened, another thread takes its own, and one of them stays")
	void openedOutsideTheLock() {
		links.begin(before);
		Use<String> call = links.take(before, BROKER, () -> {
			// What a service listener hook does: other code calls, too.
			assertThat(CompletableFuture.supplyAsync(() -> links.take(before, BROKER, open).link()))
					.succeedsWithin(Duration.ofSeconds(5)).isEqualTo("link 1");
			return "late";
		});

		assertThat(call.link()).isEqualTo("link 1");
		assertThat(closed).containsExactly("late");
	}

	@Test
	@DisplayName("a removed connection is the remover's to close, and the next call opens another")
	void removed() {
		links.begin(before);
		Use<String> call = links.take(before, BROKER, open);

		assertThat(links.remove(call.link())).isTrue();
		assertThat(links.remove(call.link())).isFalse();
		call.close();
		assertThat(closed).isEmpty();
		assertThat(links.take(before, BROKER, open).link()).isEqualTo("link 2");
	}

	@Test
	@DisplayName("going down takes all of them, in use or not, of every era")
	void closeAllTakesThemOut() {
		links.begin(before);
		Use<String> call = links.take(before, BROKER, open);
		links.begin(after);
		links.take(after, BROKER, open);

		assertThat(links.closeAll()).containsExactlyInAnyOrder("link 1", "link 2");
		call.close();
		assertThat(closed).isEmpty();
	}

	@Test
	@DisplayName("after going down nothing is kept: what was opened meanwhile is closed")
	void nothingIsOpenedAfterwards() {
		links.begin(before);
		assertThatThrownBy(() -> links.take(before, BROKER, () -> {
			String opened = open.get();
			links.closeAll();
			return opened;
		})).isInstanceOf(IllegalStateException.class);
		assertThat(closed).containsExactly("link 1");
	}

	@Test
	@DisplayName("a connection of no use to one call stays while another waits for it")
	void abandonedByTheLast() {
		links.begin(before);
		Use<String> first = links.take(before, BROKER, open);
		Use<String> second = links.take(before, BROKER, open);

		first.abandon();
		assertThat(closed).isEmpty();
		second.abandon();
		assertThat(closed).containsExactly("link 1");
	}

	@Test
	@DisplayName("a stream gives its connection back when it ends, fails or is left")
	void untilOver() {
		AtomicInteger over = new AtomicInteger();
		Listener ended = new Listener();
		Flows.whenEachOver(stream(s -> s.onComplete()), over::incrementAndGet).subscribe(ended);
		assertThat(over).hasValue(1);

		Flows.whenEachOver(stream(s -> s.onError(new IllegalStateException("gone"))), over::incrementAndGet)
				.subscribe(ended);
		assertThat(over).hasValue(2);

		Listener leaving = new Listener();
		Flows.whenEachOver(stream(s -> { }), over::incrementAndGet).subscribe(leaving);
		assertThat(over).as("still running").hasValue(2);
		leaving.subscription.cancel();
		assertThat(over).hasValue(3);
	}

	private static Flow.Publisher<String> stream(Consumer<Flow.Subscriber<? super String>> then) {
		return subscriber -> {
			subscriber.onSubscribe(new Flow.Subscription() {
				@Override
				public void request(long n) {
					// nothing to send
				}

				@Override
				public void cancel() {
					// nothing to stop
				}
			});
			then.accept(subscriber);
		};
	}

	private static final class Listener implements Flow.Subscriber<String> {

		private Flow.Subscription subscription;

		@Override
		public void onSubscribe(Flow.Subscription subscription) {
			this.subscription = subscription;
		}

		@Override
		public void onNext(String item) {
			// not looked at
		}

		@Override
		public void onError(Throwable failure) {
			// not looked at
		}

		@Override
		public void onComplete() {
			// not looked at
		}
	}
}
