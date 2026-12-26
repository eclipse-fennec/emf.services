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

/** A report that cannot be taken: without a name, with an impossible validity, or one too many. */
public class InvalidReportException extends ConditionException {

	private static final long serialVersionUID = 1L;

	public InvalidReportException(String message) {
		super(message);
	}

	public InvalidReportException(String message, Throwable cause) {
		super(message, cause);
	}
}
