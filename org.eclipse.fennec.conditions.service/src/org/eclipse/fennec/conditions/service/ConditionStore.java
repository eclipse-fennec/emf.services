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

	/** The definitions as last written; none the first time. */
	List<ConditionDefinition> load() throws IOException;

	/** Writes all definitions; returns only once they are kept. */
	void save(List<ConditionDefinition> definitions) throws IOException;
}
