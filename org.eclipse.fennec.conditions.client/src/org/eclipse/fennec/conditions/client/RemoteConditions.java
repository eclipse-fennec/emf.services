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

package org.eclipse.fennec.conditions.client;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.osgi.annotation.versioning.ProviderType;

/**
 * Conditions evaluated by the service beside the broker (#388), for a
 * program that learns at runtime what it has to wait for. Whoever knows it
 * beforehand uses a configuration of
 * {@code org.eclipse.fennec.conditions.client.condition} and a reference to
 * the OSGi {@code Condition} it registers.
 *
 * <p>Every call returns at once; the broker need not be there yet.
 */
@ProviderType
public interface RemoteConditions {

	/**
	 * Follows a condition that is, or will be, registered at the broker.
	 *
	 * @return closing it ends the following
	 */
	AutoCloseable watch(String id, ConditionListener listener);

	/**
	 * Registers a condition of this node's own and follows it. It belongs
	 * to the node's session at the broker and ends with it, so it is
	 * registered again whenever that is needed. It cannot have expressions.
	 *
	 * @return closing it removes the condition
	 */
	AutoCloseable declare(ConditionDefinition definition, ConditionListener listener);

	/**
	 * Says something conditions at the broker expect, and keeps saying it:
	 * a report lapses there within a minute once this node no longer
	 * repeats it. Nothing is said before {@link Reporting#set}. Needs the
	 * role {@code condition-reporter}, and a condition may name who counts.
	 *
	 * @param name as in {@code ExpectedReport.name}
	 */
	Reporting report(String name);
}
