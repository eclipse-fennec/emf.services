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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.ConditionsFactory;
import org.eclipse.fennec.conditions.client.ConditionListener;
import org.eclipse.fennec.conditions.client.RemoteConditions;
import org.eclipse.fennec.conditions.client.Reporting;
import org.junit.jupiter.api.Test;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;

/** One list, the broker's own condition first (#407). */
class FollowedConditionsTest {

	private final List<String> registered = new ArrayList<>();

	private final List<Object> nodes = new ArrayList<>();

	private final Map<String, ConditionListener> watched = new LinkedHashMap<>();

	/** What a framework does with whoever waits for a condition that comes or goes. */
	private Runnable whenRegistered = () -> {
	};

	private final BundleContext context = fake(BundleContext.class, (operation, args) -> {
		assertThat(operation).isEqualTo("registerService");
		String id = (String) ((Dictionary<?, ?>) args[2]).get("osgi.condition.id");
		nodes.add(((Dictionary<?, ?>) args[2]).get("fennec.node"));
		registered.add(id);
		whenRegistered.run();
		return fake(ServiceRegistration.class, (what, none) -> {
			whenRegistered.run();
			return registered.remove(id);
		});
	});

	private final RemoteConditions remote = new RemoteConditions() {

		@Override
		public AutoCloseable watch(String id, ConditionListener listener) {
			assertThat(watched.put(id, listener)).as("followed once").isNull();
			return () -> watched.remove(id);
		}

		@Override
		public AutoCloseable declare(ConditionDefinition definition, ConditionListener listener) {
			throw new AssertionError("nothing here is the node's own");
		}

		@Override
		public Reporting report(String name) {
			throw new AssertionError("nothing is reported here");
		}
	};

	@Test
	void theOthersAreFollowedOnceTheBrokerWasReady() {
		FollowedConditions conditions = component(Map.of(), "shop", " ", "fennec.services.ready", "portal");
		assertThat(watched).containsOnlyKeys(FollowedConditions.READY);
		tell(FollowedConditions.READY, false);
		assertThat(watched).containsOnlyKeys(FollowedConditions.READY);

		tell(FollowedConditions.READY, true);
		assertThat(watched).containsOnlyKeys(FollowedConditions.READY, "shop", "portal");
		tell("shop", true);
		assertThat(registered).containsExactly(FollowedConditions.READY, "shop");

		tell(FollowedConditions.READY, false);
		tell(FollowedConditions.READY, true);
		assertThat(registered).as("a broker that was not ready for a moment takes nothing away")
				.containsExactlyInAnyOrder("shop", FollowedConditions.READY);

		conditions.deactivate();
		assertThat(registered).isEmpty();
		assertThat(watched).isEmpty();
	}

	@Test
	void anotherListLeavesAloneWhatStaysOnIt() {
		FollowedConditions conditions = component(Map.of("fennec.node", "office"), "shop", "old");
		conditions.modified(config("shop", "old", "early"));
		tell(FollowedConditions.READY, true);
		tell("shop", true);
		tell("old", true);

		conditions.modified(config("new", "shop"));

		assertThat(watched).containsOnlyKeys(FollowedConditions.READY, "shop", "new");
		assertThat(registered).containsExactly(FollowedConditions.READY, "shop");
		assertThat(nodes).as("registered once each, for this node").containsExactly("office", "office", "office");
	}

	@Test
	void whatIsNeededForTheStartOnlyStays() {
		FollowedConditions conditions = component(Map.of(), config(List.of("shop"),
				List.of(FollowedConditions.READY, "portal")));
		tell(FollowedConditions.READY, true);
		tell("shop", true);
		tell("portal", false);
		assertThat(registered).as("it waits for the first time").doesNotContain("portal");
		tell("portal", true);

		tell("portal", false);
		tell("shop", false);
		tell(FollowedConditions.READY, false);
		assertThat(registered).containsExactlyInAnyOrder(FollowedConditions.READY, "portal");

		conditions.modified(config(List.of("portal"), List.of("shop")));
		assertThat(registered).as("no longer for the start only, and it does not hold").isEmpty();
		tell("portal", true);
		conditions.deactivate();
		assertThat(registered).isEmpty();
	}

	@Test
	void aConditionIsRegisteredOutsideTheLock() {
		AtomicReference<FollowedConditions> conditions = new AtomicReference<>();
		List<Boolean> held = new ArrayList<>();
		whenRegistered = () -> held.add(Thread.holdsLock(conditions.get()));
		conditions.set(component(Map.of(), config(List.of(), List.of("shop"))));
		tell(FollowedConditions.READY, true);
		tell("shop", true);
		conditions.get().modified(config("shop"));
		conditions.get().modified(config("portal"));
		conditions.get().deactivate();

		assertThat(held).isNotEmpty().containsOnly(false);
	}

	@Test
	void anIdInBothListsIsRefused() {
		assertThatThrownBy(() -> component(Map.of(), config(List.of("shop"), List.of("shop "))))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("'shop'");
		assertThat(watched).isEmpty();
	}

	private void tell(String id, boolean satisfied) {
		ConditionState state = ConditionsFactory.eINSTANCE.createConditionState();
		state.setConditionId(id);
		state.setSatisfied(satisfied);
		watched.get(id).changed(state);
	}

	private FollowedConditions component(Map<String, Object> configured, String... ids) {
		return component(configured, config(ids));
	}

	private FollowedConditions component(Map<String, Object> configured, FollowedConditions.Config config) {
		return new FollowedConditions(context, config, configured, remote);
	}

	private static FollowedConditions.Config config(String... ids) {
		return config(List.of(ids), List.of());
	}

	private static FollowedConditions.Config config(List<String> ids, List<String> startOnly) {
		return fake(FollowedConditions.Config.class,
				(operation, args) -> (operation.equals("conditions") ? ids : startOnly).toArray(String[]::new));
	}

	private interface Answer {

		Object to(String operation, Object[] args);
	}

	private static <T> T fake(Class<T> type, Answer answer) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
				(proxy, method, args) -> {
					Object result = answer.to(method.getName(), args);
					return method.getReturnType() == void.class ? null : result;
				}));
	}
}
