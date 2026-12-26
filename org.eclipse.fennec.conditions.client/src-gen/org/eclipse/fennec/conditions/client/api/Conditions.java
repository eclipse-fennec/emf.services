/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.fennec.conditions.client.api;

import java.util.concurrent.Flow.Publisher;
import java.util.List;
import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionReport;
import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.services.derive.Broadcast;
import org.osgi.annotation.versioning.ProviderType;

/**
 * Conditions over services (#388): which services must be there, and which must not, before something may start. Reading needs service-consumer, and so do conditions that end with the caller's session; changing the others needs condition-admin, and reporting what they expect condition-reporter. A satisfied condition is a signal to start, not a guarantee that a call succeeds.
 *
 * <p>Generated from the {@code Conditions} contract, version
 * 1.0.0. Do not edit — change the contract instead.
 */
@ProviderType
public interface Conditions {

	/**
	 * Register a condition, or replace the one with the same id. Registering what is already there changes nothing. Answers the state it has right now.
	 * @param definition 
	 * @throws ConditionStoreException The change could not be written and was not made.
	 * @throws InvalidConditionException The definition breaks an invariant, a filter or an expression in it cannot be read, or the broker takes no conditions from consumers.
	 */
	ConditionState register(ConditionDefinition definition) throws ConditionStoreException, InvalidConditionException;

	/**
	 * Remove a condition. Receivers of changes get one last state with removed set.
	 * @param id 
	 * @throws ConditionStoreException The change could not be written and was not made.
	 * @throws UnknownConditionException No condition with this id is registered.
	 */
	void unregister(String id) throws ConditionStoreException, UnknownConditionException;

	/**
	 * What a condition looks like right now: satisfied or not, and what each of its entries found.
	 * @param id 
	 * @throws UnknownConditionException No condition with this id is registered.
	 */
	ConditionState getState(String id) throws UnknownConditionException;

	/**
	 * The state of every condition, in the order they were registered.
	 */
	List<ConditionState> getStates();

	/**
	 * The new state whenever a condition is registered or replaced, becomes satisfied, stops being satisfied, becomes known or is removed. Nothing is sent on connect: listen first, then ask getState; of the two the larger revision is newer. A receiver that falls behind is ended and starts over the same way.
	 */
	@Broadcast(overflow = "FAIL") Publisher<ConditionState> changes();

	/**
	 * Register a condition of the caller's own, or replace the one with the same id. It is gone when the caller's session is, has no expressions, and is known to everybody else as consumerId/id. Answers the state it has right now.
	 * @param consumerId 
	 * @param definition 
	 * @throws InvalidConditionException The definition breaks an invariant, a filter or an expression in it cannot be read, or the broker takes no conditions from consumers.
	 * @throws NoConsumerSessionException The caller has no session of this name at the broker, or not yet.
	 */
	ConditionState registerForSession(String consumerId, ConditionDefinition definition) throws InvalidConditionException, NoConsumerSessionException;

	/**
	 * Remove a condition of the caller's own; the id is the one in its definition.
	 * @param consumerId 
	 * @param id 
	 * @throws NoConsumerSessionException The caller has no session of this name at the broker, or not yet.
	 * @throws UnknownConditionException No condition with this id is registered.
	 */
	void unregisterForSession(String consumerId, String id) throws NoConsumerSessionException, UnknownConditionException;

	/**
	 * Say whether something conditions expect is fulfilled. It lapses unless repeated in time, and each caller has one report per name. Which conditions it counts for is theirs to say: they can name who may report.
	 * @param report 
	 * @throws InvalidReportException The report has no name, is valid for no time or for more than an hour, or the caller has too many.
	 */
	void report(ConditionReport report) throws InvalidReportException;
}