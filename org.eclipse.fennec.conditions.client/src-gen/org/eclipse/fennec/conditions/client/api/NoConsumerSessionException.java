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
 * The caller has no session of this name at the broker, or not yet.
 *
 * <p>Generated from the {@code NoConsumerSession} exception of the
 * {@code Conditions} contract, version . Do not edit —
 * change the contract instead.
 */
public class NoConsumerSessionException extends Exception {

	private static final long serialVersionUID = 1L;

	/**
	 * The constant metadata the contract declares for this error. Same for
	 * every occurrence — a value that differed per occurrence could not be
	 * part of the contract, and the sd1 fingerprint hashes these.
	 */
	private static final Map<String, Object> PROPERTIES = Map.ofEntries(Map.entry("code", 313));

	public NoConsumerSessionException(String message) {
		super(message);
	}

	public NoConsumerSessionException(String message, Throwable cause) {
		super(message, cause);
	}

	public Map<String, Object> getProperties() {
		return PROPERTIES;
	}
}