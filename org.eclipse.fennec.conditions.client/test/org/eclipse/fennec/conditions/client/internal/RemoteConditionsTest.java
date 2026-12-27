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

package org.eclipse.fennec.conditions.client.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Delayed;
import java.util.concurrent.Flow;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RunnableScheduledFuture;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionReport;
import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.ConditionsFactory;
import org.eclipse.fennec.conditions.client.ConditionListener;
import org.eclipse.fennec.conditions.client.Reporting;
import org.eclipse.fennec.conditions.client.api.Conditions;
import org.eclipse.fennec.conditions.client.api.InvalidConditionException;
import org.eclipse.fennec.conditions.client.api.NoConsumerSessionException;
import org.junit.jupiter.api.Test;

/** Following conditions (#388) through what can happen to a connection. */
class RemoteConditionsTest {

	/** Runs a task when the test says so. */
	private static final class ManualWorker extends ScheduledThreadPoolExecutor {

		private static final class Task extends FutureTask<Void> implements RunnableScheduledFuture<Void> {

			private final long due;

			Task(Runnable body, long due) {
				super(body, null);
				this.due = due;
			}

			@Override
			public long getDelay(TimeUnit unit) {
				return due;
			}

			@Override
			public int compareTo(Delayed other) {
				return Long.compare(due, ((Task) other).due);
			}

			@Override
			public boolean isPeriodic() {
				return false;
			}
		}

		private final List<Task> tasks = new ArrayList<>();
		private long now;

		ManualWorker() {
			super(1);
		}

		@Override
		public void execute(Runnable body) {
			schedule(body, 0, TimeUnit.SECONDS);
		}

		@Override
		public ScheduledFuture<?> schedule(Runnable body, long delay, TimeUnit unit) {
			Task task = new Task(body, now + unit.toSeconds(delay));
			tasks.add(task);
			return task;
		}

		void pass(long seconds) {
			for (long i = 0; i <= seconds; i++) {
				now += i == 0 ? 0 : 1;
				for (Task next = due(); next != null; next = due()) {
					tasks.remove(next);
					next.run();
				}
			}
		}

		private Task due() {
			return tasks.stream().filter(task -> task.due <= now).findFirst().orElse(null);
		}
	}

	private static final class FakeBroker implements Conditions {

		final Map<String, ConditionState> states = new LinkedHashMap<>();
		final List<Flow.Subscriber<? super ConditionState>> receivers = new ArrayList<>();
		final List<String> reports = new ArrayList<>();
		boolean away;
		boolean session = true;
		boolean refuses;
		int registrations;
		long revision;

		ConditionState set(String id, boolean satisfied) {
			ConditionState state = ConditionsFactory.eINSTANCE.createConditionState();
			state.setConditionId(id);
			state.setSatisfied(satisfied);
			state.setRevision(++revision);
			states.put(id, state);
			return state;
		}

		void turn(String id, boolean satisfied) {
			ConditionState state = set(id, satisfied);
			List.copyOf(receivers).forEach(receiver -> receiver.onNext(state));
		}

		void drop(String id) {
			ConditionState state = states.remove(id);
			state.setRemoved(true);
			state.setSatisfied(false);
			state.setRevision(++revision);
			List.copyOf(receivers).forEach(receiver -> receiver.onNext(state));
		}

		void restart() {
			revision = 0;
			List<Flow.Subscriber<? super ConditionState>> cut = List.copyOf(receivers);
			receivers.clear();
			cut.forEach(receiver -> receiver.onError(new IllegalStateException("broke off")));
		}

		@Override
		public List<ConditionState> getStates() {
			if (away) {
				throw new IllegalStateException("connection refused");
			}
			return List.copyOf(states.values());
		}

		@Override
		public Flow.Publisher<ConditionState> changes() {
			return receiver -> {
				receiver.onSubscribe(new Flow.Subscription() {

					@Override
					public void request(long n) {
						receivers.add(receiver);
					}

					@Override
					public void cancel() {
						receivers.remove(receiver);
					}
				});
			};
		}

		@Override
		public ConditionState registerForSession(String consumerId, ConditionDefinition definition)
				throws InvalidConditionException, NoConsumerSessionException {
			registrations++;
			if (refuses) {
				throw new InvalidConditionException("no");
			}
			if (!session) {
				throw new NoConsumerSessionException("not yet");
			}
			String id = consumerId + "/" + definition.getId();
			return states.containsKey(id) ? states.get(id) : set(id, false);
		}

		@Override
		public void unregisterForSession(String consumerId, String id) {
			drop(consumerId + "/" + id);
		}

		@Override
		public void report(ConditionReport report) {
			if (away) {
				throw new IllegalStateException("connection refused");
			}
			reports.add(report.getName() + " " + report.isFulfilled() + " " + report.getReason());
		}

		@Override
		public ConditionState register(ConditionDefinition definition) {
			throw new AssertionError();
		}

		@Override
		public void unregister(String id) {
			throw new AssertionError();
		}

		@Override
		public ConditionState getState(String id) {
			throw new AssertionError();
		}
	}

	private static final class Heard implements ConditionListener {

		final List<String> told = new ArrayList<>();

		@Override
		public void changed(ConditionState state) {
			told.add(state.getConditionId() + (state.isRemoved() ? " removed" : state.isSatisfied() ? " yes" : " no"));
		}

		@Override
		public void unknown() {
			told.add("unknown");
		}
	}

	private final ManualWorker worker = new ManualWorker();
	private final FakeBroker broker = new FakeBroker();
	private final RemoteConditionsImpl conditions = new RemoteConditionsImpl(() -> broker, () -> "me", worker, worker, null);
	private final Heard heard = new Heard();

	@Test
	void aReportIsRepeatedUntilItIsClosed() {
		Reporting reporting = conditions.report("identity-ready");
		worker.pass(60);
		assertThat(broker.reports).as("nothing was said yet").isEmpty();
		broker.away = true;
		reporting.set(true, "up");
		worker.pass(0);
		broker.away = false;
		worker.pass(1);
		reporting.set(true, "up");
		worker.pass(0);
		assertThat(broker.reports).containsExactly("identity-ready true up");
		worker.pass(20);
		worker.pass(20);
		reporting.set(false, "down");
		worker.pass(0);
		assertThat(broker.reports).containsExactly("identity-ready true up", "identity-ready true up",
				"identity-ready true up", "identity-ready false down");
		reporting.close();
		worker.pass(60);
		assertThat(broker.reports).hasSize(4);
	}

	@Test
	void aStateThatIsNotKnownIsNotANo() {
		broker.set("app", true);
		conditions.watch("app", heard);
		worker.pass(0);
		broker.set("app", false).setKnown(false);
		worker.pass(2);
		broker.turn("app", true);
		worker.pass(0);
		assertThat(heard.told).containsExactly("app yes", "unknown", "app yes");
	}

	@Test
	void tellsWhatIsAndWhatBecomesOfIt() {
		broker.set("app", false);
		conditions.watch("app", heard);
		worker.pass(0);
		broker.turn("app", true);
		broker.turn("other", true);
		worker.pass(60);

		assertThat(heard.told).containsExactly("app no", "app yes");
	}

	@Test
	void aChangeTheStreamMissedWhileItOpenedIsFound() {
		broker.set("app", false);
		conditions.watch("app", heard);
		worker.pass(0);
		broker.set("app", true);
		worker.pass(RemoteConditionsImpl.SOON_SECONDS);

		assertThat(heard.told).containsExactly("app no", "app yes");
	}

	@Test
	void anOlderStateIsNotTold() {
		ConditionState older = broker.set("app", false);
		broker.set("app", true);
		conditions.watch("app", heard);
		worker.pass(0);
		broker.receivers.get(0).onNext(older);
		worker.pass(0);

		assertThat(heard.told).containsExactly("app yes");
	}

	@Test
	void whileTheBrokerIsAwayNothingIsKnownAndThenItIsToldAgain() {
		broker.set("app", true);
		conditions.watch("app", heard);
		worker.pass(0);
		broker.away = true;
		broker.restart();
		worker.pass(20);
		assertThat(heard.told).as("once, however often it is tried").containsExactly("app yes", "unknown");

		broker.away = false;
		broker.set("app", true);
		worker.pass(60);

		assertThat(heard.told).as("although the revisions started over").containsExactly("app yes", "unknown", "app yes");
		assertThat(broker.receivers).hasSize(1);
	}

	@Test
	void aConditionThatIsRegisteredLaterIsTold() {
		conditions.watch("app", heard);
		worker.pass(5);
		assertThat(heard.told).isEmpty();

		broker.turn("app", true);
		worker.pass(0);
		broker.states.clear();
		worker.pass(60);

		assertThat(heard.told).containsExactly("app yes", "app removed");
	}

	@Test
	void oneOfItsOwnIsRegisteredWithTheSessionAndToldByItsOwnName() throws Exception {
		broker.session = false;
		AutoCloseable following = conditions.declare(definition("app"), heard);
		worker.pass(3);
		assertThat(heard.told).as("waits for the session").isEmpty();

		broker.session = true;
		worker.pass(3);
		broker.turn("me/app", true);
		worker.pass(0);
		assertThat(heard.told).containsExactly("app no", "app yes");

		following.close();
		worker.pass(0);
		assertThat(broker.states).isEmpty();
		assertThat(broker.receivers).as("nobody listens, so nothing is streamed").isEmpty();
	}

	@Test
	void oneOfItsOwnThatWasLostIsRegisteredAgain() {
		conditions.declare(definition("app"), heard);
		worker.pass(0);
		broker.turn("me/app", true);
		worker.pass(0);

		broker.drop("me/app");
		worker.pass(0);

		assertThat(broker.states).containsOnlyKeys("me/app");
		assertThat(heard.told).containsExactly("app no", "app yes", "app no");
	}

	@Test
	void aRefusedDefinitionIsTriedAgainNowAndThenAndHoldsUpNobody() {
		broker.set("other", true);
		broker.refuses = true;
		conditions.declare(definition("app"), heard);
		conditions.watch("other", heard);
		worker.pass(120);

		assertThat(broker.registrations).isBetween(3, 7);
		assertThat(heard.told).containsExactly("other yes");

		broker.refuses = false;
		worker.pass(RemoteConditionsImpl.REGULAR_SECONDS);
		assertThat(heard.told).containsExactly("other yes", "app no");
	}

	@Test
	void nothingIsKnownOfOneThatIsRefusedLater() {
		conditions.declare(definition("app"), heard);
		worker.pass(5);
		broker.refuses = true;
		broker.drop("me/app");
		worker.pass(60);

		assertThat(heard.told).containsExactly("app no", "unknown");
	}

	@Test
	void aReportIsRepeatedWhileAListenerTakesItsTime() {
		ManualWorker reporter = new ManualWorker();
		RemoteConditionsImpl both = new RemoteConditionsImpl(() -> broker, () -> "me", worker, reporter, null);
		both.report("identity-ready").set(true, "up");

		// The worker does not come to anything else meanwhile.
		reporter.pass(40);

		assertThat(broker.reports).hasSize(3);
	}

	@Test
	void anErrorOfAListenerIsNotTheEndOfFollowing() {
		broker.set("app", false);
		conditions.watch("app", new ConditionListener() {

			@Override
			public void changed(ConditionState state) {
				throw new NoClassDefFoundError("Missing");
			}

			@Override
			public void unknown() {
			}
		});
		conditions.watch("app", heard);
		worker.pass(0);
		broker.turn("app", true);
		worker.pass(0);

		assertThat(heard.told).containsExactly("app no", "app yes");
	}

	private static ConditionDefinition definition(String id) {
		ConditionDefinition definition = ConditionsFactory.eINSTANCE.createConditionDefinition();
		definition.setId(id);
		return definition;
	}
}
