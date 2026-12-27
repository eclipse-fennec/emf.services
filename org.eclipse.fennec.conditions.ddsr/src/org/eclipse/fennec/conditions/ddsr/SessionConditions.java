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

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.service.ConditionService;
import org.eclipse.fennec.conditions.service.InvalidConditionException;
import org.eclipse.fennec.services.broker.core.BrokerSessions;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * Conditions that belong to a consumer session (#388): registered by the
 * consumer itself, gone when its session is.
 *
 * <p>The broker announces nothing about sessions, so this looks: only at
 * the owners there are, and seldom enough to cost nothing. A session that
 * is renewed or replaced keeps its conditions.
 */
@Designate(ocd = SessionConditions.Config.class)
@Component(service = SessionConditions.class, configurationPid = "org.eclipse.fennec.conditions.ddsr.session",
		configurationPolicy = ConfigurationPolicy.REQUIRE)
public final class SessionConditions {

	@ObjectClassDefinition(name = "Fennec conditions of consumer sessions",
			description = "Whether consumers may define conditions of their own")
	public @interface Config {

		@AttributeDefinition(name = "Allowed",
				description = "false: only who has the role condition-admin defines conditions, everybody else reads")
		boolean allowed() default true;
	}

	private static final Logger LOG = Logger.getLogger(SessionConditions.class.getName());

	private static final long LOOK_SECONDS = 5;

	private final boolean allowed;

	private final ConditionService conditions;

	private final BrokerSessions sessions;

	private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(task -> {
		Thread thread = new Thread(task, "fennec-session-conditions");
		thread.setDaemon(true);
		return thread;
	});

	@Activate
	public SessionConditions(Config config, @Reference ConditionService conditions,
			@Reference BrokerSessions sessions) {
		this(config.allowed(), conditions, sessions);
	}

	SessionConditions(boolean allowed, ConditionService conditions, BrokerSessions sessions) {
		this.allowed = allowed;
		this.conditions = conditions;
		this.sessions = sessions;
		worker.scheduleWithFixedDelay(this::releaseTheGone, LOOK_SECONDS, LOOK_SECONDS, TimeUnit.SECONDS);
	}

	@Deactivate
	void deactivate() {
		worker.shutdownNow();
	}

	ConditionState register(String consumerId, ConditionDefinition definition) {
		requireOwn(consumerId);
		if (!allowed) {
			throw new InvalidConditionException("this broker takes no conditions from consumers; "
					+ "one is defined by whoever has the role condition-admin and can be watched by everybody");
		}
		if (!isThere(consumerId)) {
			throw new NoConsumerSessionException("there is no session '" + consumerId
					+ "' the condition could belong to; a client puts its own within seconds of starting");
		}
		return conditions.registerFor(consumerId, definition);
	}

	void unregister(String consumerId, String id) {
		requireOwn(consumerId);
		conditions.unregisterFor(consumerId, id);
	}

	void releaseTheGone() {
		try {
			for (String owner : conditions.owners()) {
				if (!isThere(owner)) {
					conditions.release(owner);
					LOG.fine(() -> "[Conditions] the session '" + owner + "' is gone, and its conditions with it");
				}
			}
		} catch (RuntimeException | Error failure) {
			// A task that throws is never run again.
			LOG.log(Level.WARNING, "[Conditions] the sessions could not be read, trying again", failure);
		}
	}

	/** On an authenticated call a session is named by its owner, as everywhere at the broker. */
	private static void requireOwn(String consumerId) {
		String caller = CallPrincipal.subject();
		if (caller != null && !caller.equals(consumerId)) {
			throw new NoConsumerSessionException("the session '" + consumerId + "' is not that of '" + caller + "'");
		}
	}

	private boolean isThere(String consumerId) {
		return consumerId != null && sessions.getSession(consumerId).isPresent();
	}
}
