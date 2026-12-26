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

import org.eclipse.fennec.conditions.ConditionState;

/** Told what becomes of a condition, one call at a time. Must not block. */
@FunctionalInterface
public interface ConditionListener {

	/**
	 * The state of the condition: the first one known, and every newer one.
	 * After the broker was away the same state may be told again. A state
	 * that is {@linkplain ConditionState#isRemoved() removed} is of a
	 * condition the broker no longer has; it is told again should it return.
	 */
	void changed(ConditionState state);

	/**
	 * Nothing is known any more, because the broker cannot be asked, or has
	 * restarted and waits for what the condition expects to be reported. That is
	 * not the same as not satisfied: what already runs should stay running.
	 */
	default void unknown() {
	}
}
