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

import java.util.Collection;
import java.util.Map;

import org.eclipse.emf.ecore.EObject;

/** Which services there are. */
public interface ServiceSource {

	/**
	 * One implementation of one contract.
	 *
	 * @param contract the contract's name
	 * @param properties what a filter is matched against
	 */
	record Offer(String contract, Map<String, Object> properties) {
	}

	/** Every implementation right now, once per contract it serves. */
	Collection<Offer> offers();

	/**
	 * The registry right now, as a model that does not change while an
	 * expression reads it. Only asked for when there are expressions.
	 */
	EObject model();

	/**
	 * Calls back after anything {@link #offers()} or {@link #model()}
	 * would answer has changed. The callback returns at once.
	 *
	 * @return closing it ends the calls
	 */
	AutoCloseable onChange(Runnable changed);
}
