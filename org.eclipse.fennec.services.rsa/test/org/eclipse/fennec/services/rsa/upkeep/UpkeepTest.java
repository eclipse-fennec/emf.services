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

package org.eclipse.fennec.services.rsa.upkeep;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import org.eclipse.fennec.services.rsa.upkeep.Attempts.Pace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What is there follows what is wanted, whatever happens in between. */
class UpkeepTest {

	private static final class Recorded implements Upkeep.Work<String, String> {
		final List<String> steps = new CopyOnWriteArrayList<>();
		volatile Function<String, String> opening = Function.identity();
		volatile boolean updates = true;

		@Override
		public String open(String id, String wanted) {
			steps.add("open " + wanted);
			return opening.apply(wanted);
		}

		@Override
		public boolean update(String id, String held, String wanted) {
			steps.add("update " + wanted);
			return updates;
		}

		@Override
		public void close(String id, String held) {
			steps.add("close " + held);
		}

		@Override
		public String describe(String id) {
			return "opening " + id;
		}
	}

	private final Recorded work = new Recorded();

	private final Upkeep<String, String> upkeep = new Upkeep<>(work, new Pace(5, 20, 5, 60_000));

	@Test
	@DisplayName("the same wish twice is one, a changed one is an update, one that cannot be updated is opened anew")
	void wishesAreFollowed() {
		upkeep.want("1", "a");
		upkeep.want("1", "a");
		upkeep.want("1", "b");
		work.updates = false;
		upkeep.want("1", "c");
		upkeep.drop("1");
		upkeep.drop("1");
		assertThat(work.steps).containsExactly("open a", "update b", "update c", "close a", "open c", "close c");
		assertThat(upkeep.held()).isEmpty();
	}

	@Test
	@DisplayName("what is dropped while it is being opened is closed, and nobody waits for the opening")
	void aDepartureWhileOpening() throws Exception {
		CountDownLatch opening = new CountDownLatch(1);
		CountDownLatch go = new CountDownLatch(1);
		work.opening = wanted -> {
			opening.countDown();
			await(go);
			return wanted;
		};
		CompletableFuture<Void> worker = CompletableFuture.runAsync(() -> upkeep.want("1", "a"));
		await(opening);
		upkeep.drop("1");
		go.countDown();
		worker.get(10, TimeUnit.SECONDS);
		assertThat(work.steps).containsExactly("open a", "close a");
	}

	@Test
	@DisplayName("what fails is repeated until it works, and not after it was dropped")
	void failuresAreRepeated() {
		List<String> failures = new CopyOnWriteArrayList<>(List.of("one", "two"));
		work.opening = wanted -> {
			if (!failures.isEmpty()) {
				throw new IllegalStateException(failures.remove(0));
			}
			return wanted;
		};
		upkeep.want("1", "a");
		awaitUntil(() -> !upkeep.held().isEmpty());
		assertThat(work.steps).containsExactly("open a", "open a", "open a");
	}

	@Test
	@DisplayName("what nobody can do now is tried when somebody comes, not before")
	void whatNobodyCanDoWaits() {
		work.opening = wanted -> null;
		upkeep.want("1", "a");
		upkeep.want("1", "a");
		assertThat(work.steps).containsExactly("open a");
		work.opening = Function.identity();
		upkeep.reconsider();
		assertThat(upkeep.held()).containsExactly("1");
	}

	@Test
	@DisplayName("nothing is opened after closing, and what is there is given up")
	void closingEndsEverything() {
		upkeep.want("1", "a");
		upkeep.close();
		upkeep.want("2", "b");
		assertThat(work.steps).containsExactly("open a", "close a");
	}

	private static void await(CountDownLatch latch) {
		try {
			assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
	}

	private static void awaitUntil(BooleanSupplier condition) {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (!condition.getAsBoolean()) {
			assertThat(System.nanoTime()).as("waited ten seconds").isLessThan(deadline);
			Thread.onSpinWait();
		}
	}
}
