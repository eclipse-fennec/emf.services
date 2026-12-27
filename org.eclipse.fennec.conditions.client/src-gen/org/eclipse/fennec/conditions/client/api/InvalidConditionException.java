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

import java.util.Map;

/**
 * The definition breaks an invariant, a filter or an expression in it cannot be read, or the broker takes no conditions from consumers.
 *
 * <p>Generated from the {@code InvalidCondition} exception of the
 * {@code Conditions} contract, version . Do not edit —
 * change the contract instead.
 */
public class InvalidConditionException extends Exception {

	private static final long serialVersionUID = 1L;

	/**
	 * The constant metadata the contract declares for this error. Same for
	 * every occurrence — a value that differed per occurrence could not be
	 * part of the contract, and the sd1 fingerprint hashes these.
	 */
	private static final Map<String, Object> PROPERTIES = Map.ofEntries(Map.entry("code", 311));

	public InvalidConditionException(String message) {
		super(message);
	}

	public InvalidConditionException(String message, Throwable cause) {
		super(message, cause);
	}

	public Map<String, Object> getProperties() {
		return PROPERTIES;
	}
}