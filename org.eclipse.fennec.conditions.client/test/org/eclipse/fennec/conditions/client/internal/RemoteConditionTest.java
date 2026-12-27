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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.ConditionsFactory;
import org.eclipse.fennec.conditions.ServiceMatch;
import org.eclipse.fennec.conditions.client.ConditionListener;
import org.eclipse.fennec.conditions.client.RemoteConditions;
import org.eclipse.fennec.conditions.client.Reporting;
import org.junit.jupiter.api.Test;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;

/** One configuration, one OSGi Condition (#388). */
class RemoteConditionTest {

	private final List<Dictionary<?, ?>> registered = new ArrayList<>();

	private final BundleContext context = fake(BundleContext.class, (operation, args) -> {
		assertThat(operation).isEqualTo("registerService");
		Dictionary<?, ?> properties = (Dictionary<?, ?>) args[2];
		registered.add(properties);
		return fake(ServiceRegistration.class, (what, none) -> {
			assertThat(what).isEqualTo("unregister");
			registered.remove(properties);
			return null;
		});
	});

	private String watched;
	private ConditionListener listener;
	private ConditionDefinition declared;

	private final RemoteConditions conditions = new RemoteConditions() {

		@Override
		public AutoCloseable watch(String id, ConditionListener listener) {
			watched = id;
			RemoteConditionTest.this.listener = listener;
			return () -> watched = null;
		}

		@Override
		public AutoCloseable declare(ConditionDefinition definition, ConditionListener listener) {
			declared = definition;
			return () -> declared = null;
		}

		@Override
		public Reporting report(String name) {
			throw new AssertionError("nothing is reported here");
		}
	};

	@Test
	void theConditionIsThereWhileItHoldsAndStaysWhileNothingIsKnown() {
		RemoteCondition condition = component(Map.of("condition.id", "shop", "condition.properties.region", "eu"));
		assertThat(watched).isEqualTo("shop");
		assertThat(registered).isEmpty();

		listener.changed(state(true));
		listener.changed(state(true));
		listener.unknown();
		assertThat(registered).singleElement().satisfies(properties -> {
			assertThat(properties.get("osgi.condition.id")).isEqualTo("shop");
			assertThat(properties.get("region")).isEqualTo("eu");
		});

		listener.changed(state(false));
		assertThat(registered).isEmpty();

		listener.changed(state(true));
		condition.deactivate();
		listener.changed(state(true));
		assertThat(registered).as("what arrives after the end counts for nothing").isEmpty();
		assertThat(watched).isNull();
	}

	@Test
	void theConditionSaysWhichNodeItBelongsTo() {
		component(Map.of("condition.id", "shop", "fennec.node", "office"));
		listener.changed(state(true));

		assertThat(registered).singleElement()
				.satisfies(properties -> assertThat(properties.get("fennec.node")).isEqualTo("office"));
	}

	@Test
	void whatIsActivatedByAConditionCanWaitForItsEnd() throws Exception {
		AtomicReference<LocalCondition> condition = new AtomicReference<>();
		AtomicBoolean ended = new AtomicBoolean();
		AtomicInteger there = new AtomicInteger();
		BundleContext framework = fake(BundleContext.class, (operation, args) -> {
			there.incrementAndGet();
			// A component that is activated and waits for another thread, which takes the condition away.
			Thread closing = new Thread(() -> {
				condition.get().close();
				ended.set(true);
			});
			closing.start();
			try {
				closing.join(TimeUnit.SECONDS.toMillis(10));
			} catch (InterruptedException interrupted) {
				throw new IllegalStateException(interrupted);
			}
			return fake(ServiceRegistration.class, (what, none) -> {
				there.decrementAndGet();
				return null;
			});
		});
		condition.set(new LocalCondition(framework, "shop", null, Map.of()));

		condition.get().changed(state(true));

		assertThat(ended).as("closing came through").isTrue();
		assertThat(there).as("and the condition is gone").hasValue(0);
	}

	@Test
	void whatToMatchMakesItOneOfTheNodesOwn() {
		component(Map.of("condition.id", "shop", "hold.seconds", 10, "match.all",
				new String[] { "Payment", "InstallmentPlan;minimum=2;filter=(|(a=b;c)(minimum=3))" }, "match.none",
				new String[] { "Maintenance" }));

		assertThat(watched).isNull();
		assertThat(declared.getId()).isEqualTo("shop");
		assertThat(declared.getHoldSeconds()).isEqualTo(10);
		assertThat(declared.getMatchAll()).extracting(ServiceMatch::getContract).containsExactly("Payment",
				"InstallmentPlan");
		assertThat(declared.getMatchAll().get(1).getMinimum()).isEqualTo(2);
		assertThat(declared.getMatchAll().get(1).getFilter()).isEqualTo("(|(a=b;c)(minimum=3))");
		assertThat(declared.getMatchNone()).hasSize(1);
	}

	@Test
	void anEntryThatCannotBeReadIsRefused() {
		assertThatThrownBy(() -> Matches.parse("Payment;(a=b)")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Matches.parse("Payment;minimum=two")).isInstanceOf(IllegalArgumentException.class);
	}

	private RemoteCondition component(Map<String, Object> configuration) {
		RemoteCondition.Config config = fake(RemoteCondition.Config.class, (operation, args) -> {
			Object value = configuration.get(operation.replace('_', '.'));
			return value != null ? value : operation.startsWith("match") ? new String[0] : 0;
		});
		return new RemoteCondition(context, config, configuration, conditions);
	}

	private static ConditionState state(boolean satisfied) {
		ConditionState state = ConditionsFactory.eINSTANCE.createConditionState();
		state.setSatisfied(satisfied);
		return state;
	}

	private interface Answer {

		Object to(String operation, Object[] args);
	}

	private static <T> T fake(Class<T> type, Answer answer) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
				(proxy, method, args) -> answer.to(method.getName(), args)));
	}
}
