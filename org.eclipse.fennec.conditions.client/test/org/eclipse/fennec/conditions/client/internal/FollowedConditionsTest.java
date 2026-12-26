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

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

	private final BundleContext context = fake(BundleContext.class, (operation, args) -> {
		assertThat(operation).isEqualTo("registerService");
		String id = (String) ((Dictionary<?, ?>) args[2]).get("osgi.condition.id");
		nodes.add(((Dictionary<?, ?>) args[2]).get("fennec.node"));
		registered.add(id);
		return fake(ServiceRegistration.class, (what, none) -> registered.remove(id));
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

	private void tell(String id, boolean satisfied) {
		ConditionState state = ConditionsFactory.eINSTANCE.createConditionState();
		state.setConditionId(id);
		state.setSatisfied(satisfied);
		watched.get(id).changed(state);
	}

	private FollowedConditions component(Map<String, Object> configured, String... ids) {
		return new FollowedConditions(context, config(ids), configured, remote);
	}

	private static FollowedConditions.Config config(String... ids) {
		return fake(FollowedConditions.Config.class, (operation, args) -> ids);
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
