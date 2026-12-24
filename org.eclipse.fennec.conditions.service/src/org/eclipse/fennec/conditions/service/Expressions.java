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

import org.eclipse.emf.ecore.EObject;

/** How an expression over the registry model is read and evaluated. */
public interface Expressions {

	/**
	 * @param holds whether the expression answered {@code true}
	 * @param problem why there is no answer, or {@code null} when it simply is not true
	 */
	record Outcome(boolean holds, String problem) {
	}

	/** @throws InvalidConditionException the expression cannot be read or does not fit the model */
	void check(String expression);

	/** Never throws: what goes wrong is the outcome's problem. */
	Outcome evaluate(String expression, EObject model);
}
