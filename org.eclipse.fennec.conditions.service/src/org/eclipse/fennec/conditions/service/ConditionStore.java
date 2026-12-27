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

import java.io.IOException;
import java.util.List;

import org.eclipse.fennec.conditions.ConditionDefinition;

/**
 * Where the definitions are kept. Read once, written before a change is
 * acknowledged. States are not kept: they are evaluated.
 */
public interface ConditionStore {

	/**
	 * The definitions as last written; none the first time. What is there
	 * and cannot be read is kept apart, and none are answered.
	 */
	List<ConditionDefinition> load() throws IOException;

	/**
	 * Keeps a copy of what is stored right now. Asked for when something in
	 * it could not be used, before the store is written without it.
	 *
	 * @return where the copy is, for the log
	 */
	String keepCopy() throws IOException;

	/** Writes all definitions; returns only once they are kept. */
	void save(List<ConditionDefinition> definitions) throws IOException;
}
