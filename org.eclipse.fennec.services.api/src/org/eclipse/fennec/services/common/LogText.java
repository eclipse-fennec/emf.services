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

package org.eclipse.fennec.services.common;

import java.util.regex.Pattern;

/**
 * Text somebody else chose, on its way into a log line. A log is read line
 * by line, by people and by tools, so what a caller sends must not begin one:
 * control characters become an underscore.
 */
public final class LogText {

	private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\u2028\\u2029]");

	private LogText() {
		// no instances
	}

	/** The text on one line, or {@code null} for none. */
	public static String oneLine(String text) {
		return text == null ? null : CONTROL.matcher(text).replaceAll("_");
	}
}
