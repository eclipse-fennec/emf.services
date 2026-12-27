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
 * The report has no name, is valid for no time or for more than an hour, or the caller has too many.
 *
 * <p>Generated from the {@code InvalidReport} exception of the
 * {@code Conditions} contract, version . Do not edit —
 * change the contract instead.
 */
public class InvalidReportException extends Exception {

	private static final long serialVersionUID = 1L;

	/**
	 * The constant metadata the contract declares for this error. Same for
	 * every occurrence — a value that differed per occurrence could not be
	 * part of the contract, and the sd1 fingerprint hashes these.
	 */
	private static final Map<String, Object> PROPERTIES = Map.ofEntries(Map.entry("code", 314));

	public InvalidReportException(String message) {
		super(message);
	}

	public InvalidReportException(String message, Throwable cause) {
		super(message, cause);
	}

	public Map<String, Object> getProperties() {
		return PROPERTIES;
	}
}