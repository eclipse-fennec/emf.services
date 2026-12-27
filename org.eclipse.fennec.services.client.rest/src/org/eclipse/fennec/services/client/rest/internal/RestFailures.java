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

package org.eclipse.fennec.services.client.rest.internal;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.channels.UnresolvedAddressException;
import java.util.Locale;

import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.client.DdsrException;

/**
 * What an HTTP call without an answer is to the caller. The question that
 * matters is whether it may be made again: certainly when it was never sent,
 * and otherwise only for a method HTTP calls idempotent.
 */
final class RestFailures {

	private RestFailures() {
	}

	/**
	 * @param what what was tried, the start of the message
	 */
	static DdsrException unanswered(String what, HttpMethod method, RuntimeException failure) {
		String message = what + " failed: " + failure.getMessage();
		return neverSent(failure) ? DdsrException.notSent(message, failure)
				: DdsrException.unanswered(message, failure, repeatable(method));
	}

	/** An answer began and did not come completely: the call was carried out, or is being. */
	static DdsrException brokenOff(RuntimeException failure, HttpMethod method) {
		return DdsrException.unanswered(failure.getMessage(), failure, method == null || repeatable(method));
	}

	/** The methods that mean the same carried out twice (RFC 9110 §9.2.2). */
	static boolean repeatable(HttpMethod method) {
		return method == HttpMethod.GET || method == HttpMethod.HEAD || method == HttpMethod.PUT
				|| method == HttpMethod.DELETE;
	}

	/**
	 * Whether there was no connection to send anything on. What is not
	 * recognised counts as sent: that is the answer that repeats nothing.
	 */
	static boolean neverSent(Throwable failure) {
		for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConnectException || cause instanceof UnknownHostException
					|| cause instanceof NoRouteToHostException || cause instanceof UnresolvedAddressException
					// The HTTP client of the JDK and that of Apache have a type of
					// their own; HttpURLConnection only says it in words.
					|| cause.getClass().getSimpleName().contains("ConnectTimeout")
					|| cause instanceof SocketTimeoutException && cause.getMessage() != null
							&& cause.getMessage().toLowerCase(Locale.ROOT).startsWith("connect")) {
				return true;
			}
			if (cause.getCause() == cause) {
				return false;
			}
		}
		return false;
	}
}
