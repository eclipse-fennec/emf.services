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

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionReport;
import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.Reporter;

/**
 * Conditions over services: which must be there, and which must not,
 * before something may start (#388).
 *
 * <p>Definitions are kept across a restart. They are evaluated when they
 * are registered and whenever a service changes. Every state handed out
 * is a document of its own.
 */
public interface ConditionService {

	/**
	 * The condition the service has by itself: conditions can be asked, and
	 * what they are asked about is there. It is not registered, removed or
	 * kept, and always among the states.
	 */
	String READY = "fennec.services.ready";

	/**
	 * Whether what the service depends on is there. {@link #READY} holds
	 * while it is, once every kept condition was evaluated.
	 */
	void ready(boolean ready);

	/**
	 * Takes what somebody says about something conditions expect. It counts
	 * until it lapses, and replaces what the same reporter said of it before.
	 *
	 * @param by who reports, as verified by whoever took the call; null
	 *            where callers are not verified, which counts only for a
	 *            condition that names no reporters
	 * @throws InvalidReportException if it cannot be taken
	 */
	void report(Reporter by, ConditionReport report);

	/**
	 * Registers a condition, or replaces the one with the same id.
	 * Registering what is already there changes nothing.
	 *
	 * @return the state it has right now
	 * @throws InvalidConditionException the definition cannot be evaluated
	 * @throws ConditionStoreException it could not be kept; nothing changed
	 */
	ConditionState register(ConditionDefinition definition);

	/**
	 * @throws UnknownConditionException there is no such condition
	 * @throws ConditionStoreException the removal could not be kept; nothing changed
	 */
	void unregister(String id);

	/**
	 * Registers a condition for as long as its owner is there, or replaces
	 * the owner's one with the same id. It is not kept, its id is
	 * {@code <owner>/<id>} everywhere else, and it has no expressions: an
	 * expression sees everything there is.
	 *
	 * @return the state it has right now
	 * @throws InvalidConditionException the definition cannot be evaluated, or the owner has too many
	 */
	ConditionState registerFor(String owner, ConditionDefinition definition);

	/**
	 * Removes a condition of an owner.
	 *
	 * @param id as in its definition
	 * @throws UnknownConditionException the owner has no such condition
	 */
	void unregisterFor(String owner, String id);

	/** Who has conditions of their own right now. */
	Set<String> owners();

	/** The owner is gone: removes every condition of theirs. */
	void release(String owner);

	/** @throws UnknownConditionException there is no such condition */
	ConditionState getState(String id);

	/** The state of every condition, in the order they were registered. */
	List<ConditionState> getStates();

	/**
	 * Tells the listener the new state when a condition is registered or
	 * replaced, becomes satisfied, stops being satisfied or is removed —
	 * one at a time, in the order it happened, on a thread of the service.
	 * A different number of services found is not told by itself.
	 *
	 * @return closing it ends the listening
	 */
	AutoCloseable onChange(Consumer<ConditionState> listener);
}
