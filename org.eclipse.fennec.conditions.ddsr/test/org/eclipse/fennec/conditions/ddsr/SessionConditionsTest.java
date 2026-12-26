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

package org.eclipse.fennec.conditions.ddsr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionsFactory;
import org.eclipse.fennec.conditions.service.ConditionService;
import org.eclipse.fennec.conditions.service.InvalidConditionException;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.broker.core.BrokerSessions;
import org.eclipse.fennec.services.broker.core.BrokerSessions.SessionSnapshot;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Whose session a condition may belong to, and when it goes (#388). */
class SessionConditionsTest {

	private final Set<String> open = new HashSet<>();

	private final Map<String, String> registered = new LinkedHashMap<>();

	private final BrokerSessions sessions = fake(BrokerSessions.class, (operation, args) -> {
		assertThat(operation).isEqualTo("getSession");
		return open.contains(args[0])
				? Optional.of(new SessionSnapshot(ServicesFactory.eINSTANCE.createConsumerSession(), List.of()))
				: Optional.empty();
	});

	private final ConditionService service = fake(ConditionService.class, (operation, args) -> switch (operation) {
	case "registerFor" -> {
		registered.put((String) args[0], ((ConditionDefinition) args[1]).getId());
		yield ConditionsFactory.eINSTANCE.createConditionState();
	}
	case "unregisterFor", "release" -> {
		registered.remove(args[0]);
		yield null;
	}
	case "owners" -> Set.copyOf(registered.keySet());
	default -> throw new AssertionError(operation);
	});

	private final SessionConditions conditions = new SessionConditions(true, service, sessions);

	@AfterEach
	void tearDown() {
		CallPrincipal.clear();
		conditions.deactivate();
	}

	@Test
	void aConditionNeedsASessionAndGoesWithIt() {
		assertThatThrownBy(() -> conditions.register("shop", condition()))
				.isInstanceOf(NoConsumerSessionException.class);
		open.add("shop");
		open.add("other");
		conditions.register("shop", condition());
		conditions.register("other", condition());

		conditions.releaseTheGone();
		assertThat(registered).containsOnlyKeys("shop", "other");

		open.remove("shop");
		conditions.releaseTheGone();
		assertThat(registered).containsOnlyKeys("other");
	}

	@Test
	void aBrokerMayTakeNone() {
		open.add("shop");
		SessionConditions closed = new SessionConditions(false, service, sessions);
		try {
			assertThatThrownBy(() -> closed.register("shop", condition()))
					.isInstanceOf(InvalidConditionException.class).hasMessageContaining("condition-admin");
			assertThat(registered).isEmpty();
		} finally {
			closed.deactivate();
		}
	}

	@Test
	void anAuthenticatedCallerOnlySpeaksForItself() {
		open.add("shop");
		open.add("other");
		Principal shop = ServicesFactory.eINSTANCE.createPrincipal();
		shop.setSubject("shop");
		CallPrincipal.set(shop);

		conditions.register("shop", condition());
		assertThatThrownBy(() -> conditions.register("other", condition()))
				.isInstanceOf(NoConsumerSessionException.class);
		registered.put("other", "app");
		assertThatThrownBy(() -> conditions.unregister("other", "app"))
				.isInstanceOf(NoConsumerSessionException.class);
		assertThat(registered).containsOnlyKeys("shop", "other");
	}

	private static ConditionDefinition condition() {
		ConditionDefinition definition = ConditionsFactory.eINSTANCE.createConditionDefinition();
		definition.setId("app");
		return definition;
	}

	private interface Answer {

		Object to(String operation, Object[] args);
	}

	private static <T> T fake(Class<T> type, Answer answer) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
				(proxy, method, args) -> answer.to(method.getName(), args)));
	}
}
