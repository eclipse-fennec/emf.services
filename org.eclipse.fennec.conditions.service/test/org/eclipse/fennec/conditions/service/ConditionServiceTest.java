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

package org.eclipse.fennec.conditions.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EValidator;
import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionExpression;
import org.eclipse.fennec.conditions.ConditionReport;
import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.ConditionsFactory;
import org.eclipse.fennec.conditions.ConditionsPackage;
import org.eclipse.fennec.conditions.ExpectedCondition;
import org.eclipse.fennec.conditions.ExpectedConditionState;
import org.eclipse.fennec.conditions.ExpectedReport;
import org.eclipse.fennec.conditions.MatchState;
import org.eclipse.fennec.conditions.Reporter;
import org.eclipse.fennec.conditions.ServiceMatch;
import org.eclipse.fennec.conditions.service.core.ConditionServiceImpl;
import org.eclipse.fennec.conditions.service.core.GivenConditions;
import org.eclipse.fennec.conditions.service.store.XmiConditionStore;
import org.eclipse.fennec.conditions.util.ConditionsValidator;
import org.eclipse.fennec.m2x.ocl.engine.internal.OclEngineImpl;
import org.eclipse.fennec.m2x.ocl.engine.internal.OclValidationDelegateFactory;
import org.eclipse.fennec.m2x.ocl.parser.OclParserSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The condition service (#388) on a worker and a time the test drives. */
class ConditionServiceTest {

	@BeforeAll
	static void registerOcl() {
		EValidator.ValidationDelegate.Registry.INSTANCE.put("http://www.eclipse.org/fennec/m2x/ocl/1.0",
				new OclValidationDelegateFactory(new OclEngineImpl(new OclParserSupport())));
		EValidator.Registry.INSTANCE.put(ConditionsPackage.eINSTANCE, ConditionsValidator.INSTANCE);
	}

	/** Runs a task when the test says so. */
	private static final class ManualWorker extends ScheduledThreadPoolExecutor {

		private record Task(Runnable body, long due) {
		}

		private final List<Task> tasks = new ArrayList<>();
		private long now;

		ManualWorker() {
			super(1);
		}

		@Override
		public void execute(Runnable body) {
			tasks.add(new Task(body, now));
		}

		@Override
		public ScheduledFuture<?> schedule(Runnable body, long delay, TimeUnit unit) {
			tasks.add(new Task(body, now + unit.toNanos(delay)));
			return null;
		}

		void pass(long seconds) {
			now += TimeUnit.SECONDS.toNanos(seconds);
			run();
		}

		void run() {
			for (Task next = due(); next != null; next = due()) {
				tasks.remove(next);
				next.body().run();
			}
		}

		private Task due() {
			return tasks.stream().filter(task -> task.due() <= now).findFirst().orElse(null);
		}
	}

	private static final class FakeSource implements ServiceSource {

		final List<Offer> offers = new ArrayList<>();
		Runnable changed;
		int reads;
		int models;
		RuntimeException failure;

		@Override
		public Collection<Offer> offers() {
			reads++;
			if (failure != null) {
				throw failure;
			}
			return List.copyOf(offers);
		}

		@Override
		public EObject model() {
			models++;
			return null;
		}

		@Override
		public AutoCloseable onChange(Runnable callback) {
			changed = callback;
			return () -> changed = () -> {
			};
		}
	}

	private static final class MemoryStore implements ConditionStore {

		List<ConditionDefinition> kept = List.of();
		boolean full;
		List<ConditionDefinition> copy;

		@Override
		public String keepCopy() {
			copy = kept;
			return "a copy";
		}

		@Override
		public List<ConditionDefinition> load() {
			return kept;
		}

		@Override
		public void save(List<ConditionDefinition> definitions) throws IOException {
			if (full) {
				throw new IOException("disk full");
			}
			kept = List.copyOf(definitions);
		}
	}

	/** Reads the words true, false and broken. */
	private static final class FakeExpressions implements Expressions {

		String answer;
		Runnable before = () -> {
		};

		@Override
		public void check(String expression) {
			if (expression.contains("nonsense")) {
				throw new InvalidConditionException("no such feature");
			}
		}

		@Override
		public Outcome evaluate(String expression, EObject model) {
			before.run();
			String word = answer == null ? expression : answer;
			return "broken".equals(word) ? new Outcome(false, "division by zero")
					: new Outcome("true".equals(word), null);
		}
	}

	private final ManualWorker worker = new ManualWorker();
	private final FakeSource source = new FakeSource();
	private final MemoryStore store = new MemoryStore();
	private GivenConditions given = GivenConditions.NONE;
	private final FakeExpressions expressions = new FakeExpressions();
	private final List<ConditionState> heard = new ArrayList<>();
	/** What was heard of the service's own condition. */
	private final List<ConditionState> readiness = new ArrayList<>();
	private ConditionServiceImpl service;

	@BeforeEach
	void setUp() {
		service = start();
	}

	@AfterEach
	void tearDown() {
		service.close();
		worker.shutdownNow();
	}

	private ConditionServiceImpl start() {
		ConditionServiceImpl started = new ConditionServiceImpl(store, given, source, expressions, worker,
				Clock.systemUTC(), () -> worker.now, 60, 20);
		started.onChange(state -> (ConditionService.READY.equals(state.getConditionId()) ? readiness : heard).add(state));
		return started;
	}

	@Test
	void isSatisfiedOnceEveryServiceIsThere() {
		assertThat(service.register(condition("app", match("A"), match("B"))).isSatisfied()).isFalse();

		arrive("A");
		ConditionState waiting = service.getState("app");
		assertThat(waiting.isSatisfied()).isFalse();
		assertThat(waiting.getMatchAll()).extracting(MatchState::getContract, MatchState::isFulfilled)
				.as("says what is missing").containsExactly(tuple("A", true),
						tuple("B", false));

		arrive("B");
		assertThat(service.getState("app").isSatisfied()).isTrue();
		assertThat(heard).extracting(ConditionState::isSatisfied).containsExactly(false, true);
		assertThat(heard).extracting(ConditionState::getRevision).isSorted().doesNotHaveDuplicates();
	}

	@Test
	void answersTheStateItHasWhenItIsRegistered() {
		arrive("A");

		assertThat(service.register(condition("app", match("A"))).isSatisfied()).isTrue();
	}

	@Test
	void aFilterAndAMinimumNarrowWhatMatches() {
		ServiceMatch match = match("A");
		match.setFilter("(region=eu)");
		match.setMinimum(2);
		service.register(condition("app", match));

		source.offers.add(new ServiceSource.Offer("A", Map.of("region", "eu")));
		source.offers.add(new ServiceSource.Offer("A", Map.of("region", "us")));
		change();
		assertThat(service.getState("app").getMatchAll().get(0).getFound()).isEqualTo(1);
		assertThat(service.getState("app").isSatisfied()).isFalse();

		source.offers.add(new ServiceSource.Offer("A", Map.of("region", "eu")));
		change();
		assertThat(service.getState("app").isSatisfied()).isTrue();
	}

	@Test
	void whatMustNotBeThereKeepsItUnsatisfied() {
		ConditionDefinition definition = condition("app");
		definition.getMatchNone().add(match("Maintenance"));
		assertThat(service.register(definition).isSatisfied()).isTrue();

		arrive("Maintenance");

		assertThat(service.getState("app").isSatisfied()).isFalse();
		assertThat(service.getState("app").getMatchNone().get(0).isFulfilled()).isFalse();
	}

	@Test
	void anExpressionMustHoldAndSaysWhatWentWrong() {
		ConditionDefinition definition = condition("app");
		definition.getExpressions().add(expression("same region", "false"));
		assertThat(service.register(definition).isSatisfied()).isFalse();
		assertThat(service.getState("app").getExpressions().get(0).getProblem()).isNull();

		expressions.answer = "broken";
		change();
		assertThat(service.getState("app").getExpressions().get(0).getProblem()).isEqualTo("division by zero");

		expressions.answer = "true";
		change();
		assertThat(service.getState("app").isSatisfied()).isTrue();
	}

	@Test
	void theModelIsReadOnlyForExpressions() {
		service.register(condition("app", match("A")));
		change();

		assertThat(source.models).isZero();
	}

	@Test
	void manyChangesShareOneEvaluation() {
		service.register(condition("app", match("A")));
		int before = source.reads;

		source.changed.run();
		source.changed.run();
		source.changed.run();
		worker.run();

		assertThat(source.reads).isEqualTo(before + 1);
	}

	@Test
	void anInterruptionShorterThanTheHoldTimeIsNotTold() {
		ConditionDefinition definition = condition("app", match("A"));
		definition.setHoldSeconds(10);
		arrive("A");
		service.register(definition);
		worker.run();
		heard.clear();

		leave();
		worker.pass(9);
		assertThat(service.getState("app").isSatisfied()).isTrue();
		assertThat(service.getState("app").getMatchAll().get(0).isFulfilled())
				.as("the state shows it is on its way down").isFalse();
		arrive("A");
		worker.pass(60);

		assertThat(service.getState("app").isSatisfied()).isTrue();
		assertThat(heard).isEmpty();
	}

	@Test
	void anInterruptionLongerThanTheHoldTimeIsToldOnce() {
		ConditionDefinition definition = condition("app", match("A"));
		definition.setHoldSeconds(10);
		arrive("A");
		service.register(definition);
		worker.run();
		heard.clear();

		leave();
		worker.pass(4);
		change();
		worker.pass(6);

		assertThat(service.getState("app").isSatisfied()).isFalse();
		assertThat(heard).extracting(ConditionState::isSatisfied).containsExactly(false);
	}

	@Test
	void theHoldTimeStartsOverAfterARecovery() {
		ConditionDefinition definition = condition("app", match("A"));
		definition.setHoldSeconds(10);
		arrive("A");
		service.register(definition);

		leave();
		worker.pass(8);
		arrive("A");
		leave();
		worker.pass(8);

		assertThat(service.getState("app").isSatisfied()).isTrue();
	}

	@Test
	void registeringTheSameAgainChangesNothing() {
		service.register(condition("app", match("A")));
		worker.run();
		heard.clear();

		service.register(condition("app", match("A")));
		worker.run();

		assertThat(heard).isEmpty();
	}

	@Test
	void anotherOrderOrDescriptionIsKeptAndNotTold() {
		arrive("A");
		ConditionState before = service.register(condition("app", match("A"), match("B")));
		worker.run();
		heard.clear();

		ConditionDefinition reworded = condition("app", match("B"), match("A"));
		reworded.setDescription("in other words");
		ConditionState after = service.register(reworded);
		worker.run();

		assertThat(heard).isEmpty();
		assertThat(after.getFingerprint()).startsWith("cd1:").isEqualTo(before.getFingerprint());
		assertThat(after.getRevision()).isEqualTo(before.getRevision());
		assertThat(after.getMatchAll()).extracting(MatchState::getContract).containsExactly("B", "A");
		assertThat(store.kept.get(0).getDescription()).isEqualTo("in other words");

		service.close();
		service = start();
		assertThat(service.getState("app").getFingerprint()).as("after a restart").isEqualTo(before.getFingerprint());
		assertThat(service.register(condition("app", match("A"))).getFingerprint())
				.isNotEqualTo(before.getFingerprint());
	}

	@Test
	void theServicesOwnConditionSaysWhenItIsReady() {
		assertThat(service.getState(ConditionService.READY).isSatisfied()).isFalse();
		assertThat(service.getState(ConditionService.READY).isKnown()).as("it has just started").isFalse();
		service.ready(true);
		worker.run();
		assertThat(readiness).singleElement().satisfies(state -> {
			assertThat(state.isKnown()).isTrue();
			assertThat(state.isSatisfied()).isTrue();
		});

		assertThatThrownBy(() -> service.register(condition(ConditionService.READY)))
				.isInstanceOf(InvalidConditionException.class);
		assertThatThrownBy(() -> service.unregister(ConditionService.READY))
				.isInstanceOf(UnknownConditionException.class);
		service.register(condition("app", match("A")));
		assertThat(store.kept).as("not kept").extracting(ConditionDefinition::getId).containsExactly("app");

		service.ready(false);
		assertThat(service.getState(ConditionService.READY).isSatisfied()).isFalse();
	}

	@Test
	void itIsNotReadyBeforeTheKeptConditionsWereEvaluated() {
		service.register(condition("app", match("A")));
		service.close();
		source.failure = new IllegalStateException("not now");
		service = start();
		service.ready(true);
		worker.run();
		assertThat(service.getState(ConditionService.READY).isSatisfied()).isFalse();

		source.failure = null;
		worker.pass(1);
		assertThat(service.getState(ConditionService.READY).isSatisfied()).isTrue();
	}

	@Test
	void aReplacementCountsAtOnce() {
		ConditionDefinition first = condition("app", match("A"));
		first.setHoldSeconds(60);
		arrive("A");
		service.register(first);
		ConditionDefinition second = condition("app", match("B"));
		second.setHoldSeconds(60);

		assertThat(service.register(second).isSatisfied()).isFalse();
		assertThat(registered()).hasSize(1);
	}

	@Test
	void theLastStateSaysItIsRemoved() {
		arrive("A");
		service.register(condition("app", match("A")));

		service.unregister("app");
		worker.run();

		assertThat(heard).last().satisfies(last -> {
			assertThat(last.isRemoved()).isTrue();
			assertThat(last.isSatisfied()).isFalse();
		});
		assertThatThrownBy(() -> service.getState("app")).isInstanceOf(UnknownConditionException.class);
		assertThatThrownBy(() -> service.unregister("app")).isInstanceOf(UnknownConditionException.class);
	}

	@Test
	void whatCannotBeEvaluatedIsRefused() {
		ServiceMatch filter = match("A");
		filter.setFilter("(region=eu");
		ConditionDefinition nonsense = condition("app");
		nonsense.getExpressions().add(expression("same region", "nonsense"));

		assertThatThrownBy(() -> service.register(condition(" "))).isInstanceOf(InvalidConditionException.class)
				.hasMessageContaining("idNotBlank");
		assertThatThrownBy(() -> service.register(condition("app", filter)))
				.isInstanceOf(InvalidConditionException.class).hasMessageContaining("(region=eu");
		assertThatThrownBy(() -> service.register(nonsense)).isInstanceOf(InvalidConditionException.class)
				.hasMessageContaining("same region");
		assertThatThrownBy(() -> service.register(null)).isInstanceOf(InvalidConditionException.class);
		assertThat(registered()).isEmpty();
	}

	@Test
	void whatIsNotKeptDidNotHappen() {
		service.register(condition("kept", match("A")));
		store.full = true;

		assertThatThrownBy(() -> service.register(condition("lost"))).isInstanceOf(ConditionStoreException.class);
		assertThatThrownBy(() -> service.unregister("kept")).isInstanceOf(ConditionStoreException.class);

		assertThat(registered()).extracting(ConditionState::getConditionId).containsExactly("kept");
	}

	@Test
	void anEvaluationThatFailsIsRepeated() {
		service.register(condition("app", match("A")));
		source.failure = new IllegalStateException("registry on the move");
		arrive("A");
		assertThat(service.getState("app").isSatisfied()).isFalse();

		source.failure = null;
		worker.pass(1);

		assertThat(service.getState("app").isSatisfied()).isTrue();
	}

	@Test
	void theDefinitionsSurviveARestart(@TempDir Path directory) throws IOException {
		XmiConditionStore file = new XmiConditionStore(directory.resolve("conditions.xmi"));
		assertThat(file.load()).isEmpty();
		ConditionDefinition definition = condition("app", match("A"));
		definition.getExpressions().add(expression("same region", "true"));
		file.save(List.of(definition, condition("other")));

		store.kept = file.load();
		source.offers.add(new ServiceSource.Offer("A", Map.of()));
		service.close();
		service = start();

		assertThat(registered()).extracting(ConditionState::getConditionId, ConditionState::isSatisfied)
				.containsExactly(tuple("app", true),
						tuple("other", true));
	}

	@Test
	void anOwnersConditionIsNamedByItAndNotKept() {
		service.register(condition("app", match("A")));

		assertThat(service.registerFor("shop", condition("app", match("B"))).getConditionId()).isEqualTo("shop/app");
		arrive("B");

		assertThat(registered()).extracting(ConditionState::getConditionId, ConditionState::isSatisfied)
				.containsExactly(tuple("app", false), tuple("shop/app", true));
		assertThat(store.kept).extracting(ConditionDefinition::getId).containsExactly("app");
		assertThat(service.owners()).containsExactly("shop");
	}

	@Test
	void anOwnerThatIsGoneTakesItsConditionsAlong() {
		service.register(condition("app"));
		service.registerFor("shop", condition("one"));
		service.registerFor("shop", condition("two"));
		service.registerFor("other", condition("one"));
		service.unregisterFor("shop", "two");
		worker.run();
		heard.clear();

		service.release("shop");
		worker.run();

		assertThat(registered()).extracting(ConditionState::getConditionId).containsExactly("app", "other/one");
		assertThat(heard).extracting(ConditionState::getConditionId, ConditionState::isRemoved)
				.containsExactly(tuple("shop/one", true));
		assertThatThrownBy(() -> service.unregisterFor("shop", "one")).isInstanceOf(UnknownConditionException.class);
	}

	@Test
	void whatAnOwnerMayNotRegisterIsRefused() {
		ConditionDefinition expressive = condition("app");
		expressive.getExpressions().add(expression("anything", "true"));

		assertThatThrownBy(() -> service.registerFor("shop", expressive)).isInstanceOf(InvalidConditionException.class)
				.hasMessageContaining("expressions");
		assertThatThrownBy(() -> service.registerFor("shop", condition("a/b")))
				.isInstanceOf(InvalidConditionException.class);
		assertThatThrownBy(() -> service.register(condition("shop/app"))).as("it would pass for one of the shop's")
				.isInstanceOf(InvalidConditionException.class);
		for (int i = 0; i < 100; i++) {
			service.registerFor("shop", condition("c" + i));
		}
		assertThatThrownBy(() -> service.registerFor("shop", condition("one more")))
				.isInstanceOf(InvalidConditionException.class).hasMessageContaining("100");
		assertThat(service.registerFor("shop", condition("c1", match("A"))).isSatisfied())
				.as("replacing one is no addition").isFalse();
	}

	// ------------------------------------------------------------------

	private void arrive(String contract) {
		source.offers.add(new ServiceSource.Offer(contract, Map.of()));
		change();
	}

	private void leave() {
		source.offers.clear();
		change();
	}

	private void change() {
		source.changed.run();
		worker.run();
	}

	@Test
	void whatIsReportedCountsUntilItLapses() {
		worker.pass(60);
		ConditionDefinition shop = condition("shop");
		shop.getReports().add(expected("identity-ready"));
		assertThat(service.register(shop).isSatisfied()).isFalse();
		assertThat(state("shop").isKnown()).as("the service runs long enough").isTrue();
		assertThat(state("shop").getReports().get(0).getProblem()).contains("nobody");

		service.report(reporter("login", "https://issuer"), report("identity-ready", true, 60));
		worker.run();
		assertThat(state("shop").isSatisfied()).isTrue();
		heard.clear();
		for (int i = 0; i < 6; i++) {
			worker.pass(20);
			service.report(reporter("login", "https://issuer"), report("identity-ready", true, 60));
		}
		worker.run();
		assertThat(heard).as("repeating is no news").isEmpty();

		worker.pass(59);
		assertThat(state("shop").isSatisfied()).isTrue();
		worker.pass(1);
		assertThat(heard).singleElement().satisfies(state -> assertThat(state.isSatisfied()).isFalse());
		assertThat(worker.tasks).as("nothing is left waiting").isEmpty();
	}

	@Test
	void onlyWhomTheConditionNamesCounts() {
		worker.pass(60);
		ConditionDefinition shop = condition("shop");
		shop.getReports().add(expected("identity-ready", reporter("login", "CN=Our CA, O=Shop")));
		service.register(shop);

		service.report(null, report("identity-ready", true, 60));
		worker.run();
		assertThat(state("shop").getReports().get(0).getProblem()).contains("nobody verified");
		service.close();
		service = start();
		service.register(shop);
		service.report(reporter("login", "CN=Another CA,O=Shop"), report("identity-ready", true, 60));
		service.report(reporter("somebody", "CN=Our CA,O=Shop"), report("identity-ready", false, 60));
		worker.run();
		assertThat(state("shop").isSatisfied()).isFalse();
		assertThat(state("shop").getReports().get(0).getProblem()).contains("does not name");

		service.report(reporter("login", "cn=our ca,o=shop"), report("identity-ready", true, 60));
		worker.run();
		assertThat(state("shop").isSatisfied()).as("a name of an authority, however it is written").isTrue();
		assertThat(state("shop").getReports().get(0)).satisfies(found -> {
			assertThat(found.getSubject()).isEqualTo("login");
			assertThat(found.getProblem()).isNull();
			assertThat(found.getReason()).isEqualTo("because");
		});
	}

	@Test
	void oneThatSaysNoIsEnough() {
		worker.pass(60);
		ConditionDefinition shop = condition("shop");
		shop.getReports().add(expected("ready"));
		service.register(shop);
		service.report(reporter("one", "i"), report("ready", true, 60));
		service.report(reporter("two", "i"), report("ready", false, 60));
		worker.run();
		assertThat(state("shop").isSatisfied()).isFalse();
		assertThat(state("shop").getReports().get(0).getSubject()).isEqualTo("two");
		service.report(reporter("two", "i"), report("ready", true, 60));
		worker.run();
		assertThat(state("shop").isSatisfied()).isTrue();
	}

	@Test
	void afterARestartItIsUnknownUntilTheReportsHadTimeToCome() {
		arrive("A");
		ConditionDefinition both = condition("both", match("A"));
		both.getReports().add(expected("ready"));
		ConditionDefinition lacking = condition("lacking", match("B"));
		lacking.getReports().add(expected("ready"));
		store.kept = List.of(both, lacking);
		service.close();
		service = start();
		worker.run();
		assertThat(state("both").isKnown()).isFalse();
		assertThat(state("lacking").isKnown()).as("a service is missing, whatever is reported").isTrue();

		heard.clear();
		worker.pass(20);
		service.report(reporter("login", "i"), report("ready", true, 60));
		worker.run();
		assertThat(heard).singleElement().satisfies(state -> {
			assertThat(state.isKnown()).isTrue();
			assertThat(state.isSatisfied()).isTrue();
		});

		service.close();
		service = start();
		worker.run();
		heard.clear();
		worker.pass(59);
		assertThat(heard).isEmpty();
		worker.pass(1);
		assertThat(heard).singleElement().satisfies(state -> {
			assertThat(state.isKnown()).isTrue();
			assertThat(state.isSatisfied()).isFalse();
		});
	}

	@Test
	void aReportThatSaysNoIsKnownAtOnce() {
		ConditionDefinition shop = condition("shop");
		shop.getReports().add(expected("ready"));
		shop.getReports().add(expected("other"));
		service.register(shop);
		assertThat(state("shop").isKnown()).isFalse();
		service.report(reporter("login", "i"), report("ready", false, 60));
		worker.run();
		assertThat(state("shop").isKnown()).isTrue();
		assertThat(state("shop").isSatisfied()).isFalse();
	}

	@Test
	void aReportThatCannotBeTakenIsRefused() {
		assertThatThrownBy(() -> service.report(null, null)).isInstanceOf(InvalidReportException.class);
		assertThatThrownBy(() -> service.report(null, report(" ", true, 60)))
				.isInstanceOf(InvalidReportException.class).hasMessageContaining("nameNotBlank");
		assertThatThrownBy(() -> service.report(null, report("a", true, 3601)))
				.isInstanceOf(InvalidReportException.class).hasMessageContaining("validSecondsInRange");
		for (int i = 0; i < 100; i++) {
			service.report(reporter("one", "i"), report("r" + i, true, 60));
		}
		assertThatThrownBy(() -> service.report(reporter("one", "i"), report("more", true, 60)))
				.isInstanceOf(InvalidReportException.class);
		service.report(reporter("one", "i"), report("r1", false, 60));
		service.report(reporter("one", "another"), report("more", true, 60));

		ConditionDefinition unnamed = condition("app");
		unnamed.getReports().add(expected("ready", reporter("login", null)));
		assertThatThrownBy(() -> service.register(unnamed)).isInstanceOf(InvalidConditionException.class);
	}

	@Test
	void aConditionHoldsWhileTheOnesItExpectsDo() {
		worker.pass(60);
		service.register(condition("whole", new ServiceMatch[0]));
		service.unregister("whole");
		ConditionDefinition whole = expecting("whole", "first", "second");
		assertThat(service.register(whole).isSatisfied()).isFalse();
		assertThat(state("whole").getConditions()).extracting(ExpectedConditionState::isRegistered)
				.containsExactly(false, false);

		service.register(condition("second", match("B")));
		service.register(condition("first", match("A")));
		assertThat(state("whole").getConditions()).allSatisfy(part -> {
			assertThat(part.isRegistered()).isTrue();
			assertThat(part.isFulfilled()).isFalse();
		});
		arrive("A");
		arrive("B");
		worker.run();
		assertThat(state("whole").isSatisfied()).isTrue();

		heard.clear();
		service.unregister("first");
		worker.run();
		assertThat(heard).extracting(ConditionState::getConditionId).containsExactly("first", "whole");
		assertThat(state("whole").isSatisfied()).isFalse();
		assertThat(state("whole").getConditions().get(0).isRegistered()).isFalse();
	}

	@Test
	void theOnesItExpectsAreLookedAtFirst() {
		worker.pass(60);
		// Registered first, so looked at first if nobody took care.
		ConditionDefinition whole = expecting("whole", "part");
		whole.getMatchAll().add(match("B"));
		service.register(whole);
		ConditionDefinition part = condition("part");
		part.getMatchNone().add(match("B"));
		service.register(part);
		worker.run();
		heard.clear();

		arrive("B");
		worker.run();

		assertThat(heard).as("never both").extracting(ConditionState::getConditionId).containsExactly("part");
	}

	@Test
	void aCircleIsRefused() {
		assertThatThrownBy(() -> service.register(expecting("self", "self")))
				.isInstanceOf(InvalidConditionException.class);
		service.register(expecting("a", "b"));
		service.register(expecting("b", "c"));
		assertThatThrownBy(() -> service.register(expecting("c", "x", "a")))
				.isInstanceOf(InvalidConditionException.class).hasMessageContaining("c -> a -> b -> c");
		assertThatThrownBy(() -> service.register(expecting("d", "me/own")))
				.isInstanceOf(InvalidConditionException.class);
		assertThat(service.registerFor("me", expecting("a", "a", "b")).getConditionId())
				.as("the one of the service, not its own").isEqualTo("me/a");
	}

	@Test
	void theWholeIsUnknownAsLongAsAPartIs() {
		ConditionDefinition part = condition("part");
		part.getReports().add(expected("ready"));
		store.kept = List.of(expecting("whole", "part", ConditionService.READY), part, expecting("other", "part", "none"));
		service.close();
		service = start();
		worker.run();
		assertThat(state(ConditionService.READY).isKnown()).isFalse();
		assertThat(state("whole").isKnown()).isFalse();
		assertThat(state("other").isKnown()).as("one of its parts is not registered").isTrue();

		service.ready(true);
		service.report(reporter("login", "i"), report("ready", true, 3600));
		worker.run();
		assertThat(state("whole").isSatisfied()).isTrue();
		assertThat(state("whole").isKnown()).isTrue();

		service.close();
		service = start();
		service.ready(true);
		worker.pass(60);
		assertThat(state("whole").isKnown()).isTrue();
		assertThat(state("whole").isSatisfied()).isFalse();
	}

	@Test
	void theHoldTimeOfAPartIsAwaited() {
		worker.pass(60);
		ConditionDefinition part = condition("part", match("A"));
		part.setHoldSeconds(10);
		service.register(part);
		service.register(expecting("whole", "part"));
		arrive("A");
		worker.run();
		assertThat(state("whole").isSatisfied()).isTrue();
		leave();
		worker.pass(9);
		assertThat(state("whole").isSatisfied()).isTrue();
		worker.pass(1);
		assertThat(state("whole").isSatisfied()).isFalse();
	}

	@Test
	void whatIsGivenIsNobodysToChange() {
		service.register(condition("app", match("Old")));
		service.register(condition("other", match("A")));
		service.close();
		given = new GivenConditions(List.of(condition("app", match("A")), expecting("portal", "app")), List.of());
		service = start();
		service.ready(true);
		worker.run();

		assertThat(service.getState(ConditionService.READY).isSatisfied()).isTrue();
		assertThat(service.getStates()).filteredOn(ConditionState::isGiven).extracting(ConditionState::getConditionId)
				.containsExactly("app", "portal");
		assertThat(store.kept).as("the given one counts, what was kept under its id is gone")
				.extracting(ConditionDefinition::getId).containsExactly("other");
		arrive("A");
		assertThat(service.getState("portal").isSatisfied()).isTrue();

		ConditionDefinition same = condition("app", match("A"));
		same.setDescription("said again");
		assertThat(service.register(same).isGiven()).as("the same again is no news").isTrue();
		assertThatThrownBy(() -> service.register(condition("app", match("B"))))
				.isInstanceOf(InvalidConditionException.class).hasMessageContaining("configuration");
		assertThatThrownBy(() -> service.unregister("app")).isInstanceOf(UnknownConditionException.class)
				.hasMessageContaining("configuration");
		service.register(condition("late", match("A")));
		assertThat(store.kept).extracting(ConditionDefinition::getId).containsExactly("other", "late");

		service.close();
		given = GivenConditions.NONE;
		service = start();
		assertThat(service.getStates()).extracting(ConditionState::getConditionId)
				.containsExactly(ConditionService.READY, "other", "late");
	}

	@Test
	void aGivenOneThatIsWrongKeepsTheServiceFromBeingReady() {
		given = new GivenConditions(List.of(condition("app", match("A")), condition("app", match("B")),
				condition("fennec.own"), expecting("round", "trip"), expecting("trip", "round")),
				List.of("a file that is not there"));
		service.close();
		service = start();
		service.ready(true);
		worker.run();

		ConditionState ready = service.getState(ConditionService.READY);
		assertThat(ready.isSatisfied()).isFalse();
		assertThat(ready.isKnown()).as("time does not help").isTrue();
		assertThat(ready.getProblem()).contains("a file that is not there", "'app' is given twice", "fennec.own",
				"trip -> round -> trip");
		assertThat(service.getStates()).as("the others count").extracting(ConditionState::getConditionId)
				.containsExactly(ConditionService.READY, "app", "round");
	}

	// ---- time, load and damage -------------------------------------------

	@Test
	void manyThatWaitShareOneLookAhead() {
		arrive("A");
		for (int i = 0; i < 50; i++) {
			ConditionDefinition definition = condition("app" + i, match("A"));
			definition.setHoldSeconds(10 + i % 2);
			service.register(definition);
		}
		worker.run();
		leave();
		for (int i = 0; i < 20; i++) {
			change();
		}
		assertThat(worker.tasks).as("the first to be over looks for the others; besides it there may be the one"
				+ " the start planned").hasSizeLessThanOrEqualTo(2);

		int before = source.reads;
		worker.pass(10);
		worker.pass(1);
		assertThat(source.reads).isEqualTo(before + 2);
		assertThat(service.getStates()).filteredOn(state -> state.getConditionId().startsWith("app"))
				.allMatch(state -> !state.isSatisfied());
	}

	@Test
	void anExpressionThatTakesItsTimeHoldsNobodyUp() throws Exception {
		ConditionDefinition slow = condition("slow");
		slow.getExpressions().add(expression("takes long", "true"));
		service.register(slow);
		worker.run();
		CountDownLatch underWay = new CountDownLatch(1);
		CountDownLatch done = new CountDownLatch(1);
		expressions.before = () -> {
			underWay.countDown();
			await(done);
		};
		Thread evaluation = new Thread(this::change);
		evaluation.start();
		await(underWay);

		try {
			CompletableFuture<ConditionState> other = CompletableFuture
					.supplyAsync(() -> service.register(condition("other", match("A"))));
			assertThat(other.get(10, TimeUnit.SECONDS).isSatisfied()).isFalse();
		} finally {
			done.countDown();
			evaluation.join(TimeUnit.SECONDS.toMillis(10));
		}
		assertThat(service.getState("slow").isSatisfied()).isTrue();
	}

	@Test
	void aChangeWhileAConditionIsRegisteredIsNotMissed() {
		ConditionDefinition definition = condition("app", match("A"));
		definition.getExpressions().add(expression("any", "true"));
		expressions.before = () -> {
			expressions.before = () -> {
			};
			// The services were read already, and a whole evaluation runs before the condition is in.
			arrive("A");
		};

		assertThat(service.register(definition).isSatisfied()).isFalse();
		worker.run();

		assertThat(service.getState("app").isSatisfied()).isTrue();
	}

	@Test
	void anErrorInAnEvaluationIsNotTheEndOfIt() {
		ConditionDefinition definition = condition("app", match("A"));
		definition.getExpressions().add(expression("any", "true"));
		service.register(definition);
		expressions.before = () -> {
			throw new StackOverflowError();
		};
		arrive("A");
		assertThat(service.getState("app").isSatisfied()).isFalse();

		expressions.before = () -> {
		};
		worker.pass(1);

		assertThat(service.getState("app").isSatisfied()).isTrue();
	}

	@Test
	void anOwnersConditionsHaveSoManyEntriesTogether() {
		ServiceMatch[] ten = IntStream.range(0, 10).mapToObj(i -> match("C" + i)).toArray(ServiceMatch[]::new);
		service.registerFor("portal", condition("first", ten));
		service.registerFor("portal", condition("second", ten));
		service.registerFor("portal", condition("first", IntStream.range(10, 20).mapToObj(i -> match("C" + i))
				.toArray(ServiceMatch[]::new)));

		assertThatThrownBy(() -> service.registerFor("portal", condition("third", match("A"))))
				.isInstanceOf(InvalidConditionException.class).hasMessageContaining("max.entries.per.owner");
		service.registerFor("another", condition("third", match("A")));
		service.register(condition("kept", IntStream.range(0, 30).mapToObj(i -> match("C" + i))
				.toArray(ServiceMatch[]::new)));

		ServiceMatch longOne = match("A");
		longOne.setFilter("(a=" + "x".repeat(4000) + ")");
		assertThatThrownBy(() -> service.registerFor("another", condition("fourth", longOne)))
				.isInstanceOf(InvalidConditionException.class).hasMessageContaining("(filter)");
	}

	@Test
	void aKeptOneThatCannotBeUsedIsLeftOutAndTheOthersWork() {
		ServiceMatch unreadable = match("A");
		unreadable.setFilter("(a=");
		ConditionDefinition twice = condition("good", match("B"));
		store.kept = List.of(condition("broken", unreadable), condition("good", match("A")), twice,
				condition("a/b", match("A")), condition("also good", match("A")));
		List<ConditionDefinition> before = store.kept;
		source.offers.add(new ServiceSource.Offer("A", Map.of()));

		service = start();

		assertThat(service.getStates()).extracting(ConditionState::getConditionId, ConditionState::isSatisfied)
				.containsExactly(tuple(ConditionService.READY, false), tuple("good", true), tuple("also good", true));
		assertThat(store.copy).as("a copy of all of it").isEqualTo(before);
		assertThat(store.kept).extracting(ConditionDefinition::getId).containsExactly("good", "also good");
	}

	@Test
	void aDamagedFileIsKeptUnderAnotherName(@TempDir Path directory) throws IOException {
		Path file = directory.resolve("broker-conditions.xmi");
		Files.writeString(file, "<conditions:ConditionDefinition");
		XmiConditionStore damaged = new XmiConditionStore(file);

		assertThat(damaged.load()).isEmpty();
		damaged.save(List.of(condition("app", match("A"))));
		String copy = damaged.keepCopy();

		assertThat(new XmiConditionStore(file).load()).extracting(ConditionDefinition::getId).containsExactly("app");
		assertThat(copy).contains("broker-conditions.xmi.unreadable-");
		try (Stream<Path> files = Files.list(directory)) {
			assertThat(files.filter(one -> one.getFileName().toString().contains(".unreadable-"))).hasSize(2)
					.anySatisfy(one -> assertThat(one).hasContent("<conditions:ConditionDefinition"));
		}
	}

	@Test
	void afterARestartTheRevisionGoesOn() {
		long before = service.register(condition("app", match("A"))).getRevision();
		service.close();
		long started = System.currentTimeMillis();
		while (System.currentTimeMillis() <= started + 10) {
			Thread.onSpinWait();
		}

		service = start();

		assertThat(service.register(condition("other", match("A"))).getRevision()).isGreaterThan(before);
	}

	private static void await(CountDownLatch latch) {
		try {
			assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
		} catch (InterruptedException interrupted) {
			throw new IllegalStateException(interrupted);
		}
	}

	@Test
	void givenConditionsAreReadFromAFileAndFromTheConfiguration(@TempDir Path directory) throws IOException {
		Path file = directory.resolve("given.xmi");
		new XmiConditionStore(file).save(List.of(condition("one", match("A")), condition("two", match("B"))));
		GivenConditions read = GivenConditions.read(file.toString(), "\n " + Files.readString(file));
		assertThat(read.problems()).isEmpty();
		assertThat(read.definitions()).extracting(ConditionDefinition::getId).containsExactly("one", "two", "one", "two");

		assertThat(GivenConditions.read("", " ")).isEqualTo(GivenConditions.NONE);
		GivenConditions wrong = GivenConditions.read(directory.resolve("none.xmi").toString(), "<not xml");
		assertThat(wrong.definitions()).isEmpty();
		assertThat(wrong.problems()).hasSize(2);
	}

	private static ConditionDefinition expecting(String id, String... others) {
		ConditionDefinition definition = condition(id);
		for (String other : others) {
			ExpectedCondition expected = ConditionsFactory.eINSTANCE.createExpectedCondition();
			expected.setId(other);
			definition.getConditions().add(expected);
		}
		return definition;
	}

	private ConditionState state(String id) {
		return service.getState(id);
	}

	private static ExpectedReport expected(String name, Reporter... by) {
		ExpectedReport expected = ConditionsFactory.eINSTANCE.createExpectedReport();
		expected.setName(name);
		expected.getReporters().addAll(List.of(by));
		return expected;
	}

	private static Reporter reporter(String subject, String issuer) {
		Reporter reporter = ConditionsFactory.eINSTANCE.createReporter();
		reporter.setSubject(subject);
		reporter.setIssuer(issuer);
		return reporter;
	}

	private static ConditionReport report(String name, boolean fulfilled, int validSeconds) {
		ConditionReport report = ConditionsFactory.eINSTANCE.createConditionReport();
		report.setName(name);
		report.setFulfilled(fulfilled);
		report.setReason("because");
		report.setValidSeconds(validSeconds);
		return report;
	}

	/** Everything but the service's own condition, which is always there. */
	private List<ConditionState> registered() {
		List<ConditionState> states = service.getStates();
		assertThat(states.get(0).getConditionId()).isEqualTo(ConditionService.READY);
		return states.subList(1, states.size());
	}

	private static ConditionDefinition condition(String id, ServiceMatch... all) {
		ConditionDefinition definition = ConditionsFactory.eINSTANCE.createConditionDefinition();
		definition.setId(id);
		definition.getMatchAll().addAll(List.of(all));
		return definition;
	}

	private static ServiceMatch match(String contract) {
		ServiceMatch match = ConditionsFactory.eINSTANCE.createServiceMatch();
		match.setContract(contract);
		return match;
	}

	private static ConditionExpression expression(String name, String text) {
		ConditionExpression expression = ConditionsFactory.eINSTANCE.createConditionExpression();
		expression.setName(name);
		expression.setExpression(text);
		return expression;
	}
}
