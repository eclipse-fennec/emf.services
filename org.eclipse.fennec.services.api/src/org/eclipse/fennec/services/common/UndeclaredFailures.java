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

import java.util.Set;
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
		return told(what, failure, Set.of());
	}

	/**
	 * The same, on a node whose services write some of their failures for
	 * whoever calls. One of those keeps its message, and is an answer: a
	 * line in the log, without the stack.
	 *
	 * @param what     what was called
	 * @param readable the names of the exception classes the deployment says
	 *                 this of. Only the class itself counts, never one
	 *                 derived from it: a NumberFormatException is an
	 *                 IllegalArgumentException nobody wrote for a caller
	 */
	public static String told(String what, Throwable failure, Set<String> readable) {
		if (failure instanceof ForTheCaller) {
			return failure.getMessage();
		}
		if (failure != null && failure.getMessage() != null && readable.contains(failure.getClass().getName())) {
			LOG.info(() -> "[DDSR] " + what + " refused: " + LogText.oneLine(failure.toString()));
			return failure.getMessage();
		}
		String number = UUID.randomUUID().toString().substring(0, 8);
		LOG.log(Level.WARNING, "[DDSR] " + what + " failed (" + number + ")", failure);
		return what + " failed at the provider (" + number + " in its log)";
	}
}
