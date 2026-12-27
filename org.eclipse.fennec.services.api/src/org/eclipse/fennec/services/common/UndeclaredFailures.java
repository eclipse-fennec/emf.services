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

import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * What a caller is told of a failure the contract does not declare: that
 * the provider failed, and a number under which its log says why. The text
 * of such a failure was written for whoever runs the provider; it names
 * addresses, files and answers of other systems.
 *
 * <p>An error the contract declares is an answer and keeps its message
 * ({@link DeclaredErrors}).
 */
public final class UndeclaredFailures {

	private static final Logger LOG = Logger.getLogger(UndeclaredFailures.class.getName());

	private UndeclaredFailures() {
		// no instances
	}

	/** A failure of the serving side itself whose message is meant for the caller. */
	public static final class ForTheCaller extends IllegalStateException {

		private static final long serialVersionUID = 1L;

		public ForTheCaller(String message) {
			super(message);
		}
	}

	/**
	 * Logs the failure and says what the caller is told of it.
	 *
	 * @param what what was called
	 */
	public static String told(String what, Throwable failure) {
		if (failure instanceof ForTheCaller) {
			return failure.getMessage();
		}
		String number = UUID.randomUUID().toString().substring(0, 8);
		LOG.log(Level.WARNING, "[DDSR] " + what + " failed (" + number + ")", failure);
		return what + " failed at the provider (" + number + " in its log)";
	}
}
