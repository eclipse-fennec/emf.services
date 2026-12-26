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

import java.util.List;
import java.util.concurrent.Flow;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionReport;
import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.ConditionsFactory;
import org.eclipse.fennec.conditions.Reporter;
import org.eclipse.fennec.conditions.service.ConditionService;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.eclipse.fennec.services.invocation.Broadcast;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;

/**
 * The {@code Conditions} contract over the condition service, with the
 * signatures the document describes; the generic REST distribution finds
 * it by {@code ddsr.contract}.
 *
 * <p>Deliberately not a {@link ConditionService}: the dispatcher looks for
 * an operation on public interfaces first, and {@code changes()} is not
 * on that one.
 */
@Component(service = ConditionsEndpoint.class, property = "ddsr.contract=Conditions")
public final class ConditionsEndpoint {

	private final ConditionService conditions;

	private final SessionConditions sessions;

	private final Broadcast<ConditionState> changes = new Broadcast<>();

	private final AutoCloseable listening;

	@Activate
	public ConditionsEndpoint(@Reference ConditionService conditions, @Reference SessionConditions sessions) {
		this.conditions = conditions;
		this.sessions = sessions;
		this.listening = conditions.onChange(changes);
	}

	@Deactivate
	void deactivate() {
		try {
			listening.close();
		} catch (Exception closeFailure) {
			// nothing left to tell
		}
		changes.close();
	}

	public ConditionState register(ConditionDefinition definition) {
		return conditions.register(definition);
	}

	public void unregister(String id) {
		conditions.unregister(id);
	}

	public ConditionState getState(String id) {
		return conditions.getState(id);
	}

	public List<ConditionState> getStates() {
		return conditions.getStates();
	}

	/** Every change of a condition from now on, for every receiver. */
	public Flow.Publisher<ConditionState> changes() {
		return changes.publisher();
	}

	public ConditionState registerForSession(String consumerId, ConditionDefinition definition) {
		return sessions.register(consumerId, definition);
	}

	public void unregisterForSession(String consumerId, String id) {
		sessions.unregister(consumerId, id);
	}

	/** Who reports is whom the credential of this call names, never what the call says. */
	public void report(ConditionReport report) {
		Principal caller = CallPrincipal.current();
		Reporter by = null;
		if (caller != null) {
			by = ConditionsFactory.eINSTANCE.createReporter();
			by.setSubject(caller.getSubject());
			by.setIssuer(caller.getIssuer());
		}
		conditions.report(by, report);
	}
}
