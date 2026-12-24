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

import java.time.Duration;
import java.util.OptionalLong;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The other side is there, cannot answer yet, and says when asking again
 * is worth it (#389) — over REST a 503 with {@code Retry-After}. A broker
 * that is waiting for its token issuer answers like this. A node that gets
 * no token of its own because the issuer is not up yet is in the same
 * place, and its token supplier says so with this exception.
 *
 * <p>Whoever repeats a failed attempt keeps to that instead of waiting
 * longer after each one. It is no promise: the next answer may be the same.
 */
public class RetryLaterException extends IllegalStateException {

	private static final long serialVersionUID = 1L;

	private final Duration after;

	public RetryLaterException(String message, Duration after) {
		this(message, after, null);
	}

	public RetryLaterException(String message, Duration after, Throwable cause) {
		super(message, cause);
		this.after = after;
	}

	/** How long to wait at least. */
	public Duration after() {
		return after;
	}

	/**
	 * How long to pause after a failure: as long as the other side asked
	 * for, at least {@code atLeast}, and up to half of {@code atLeast} more,
	 * so that not everyone who was turned away comes back at once.
	 *
	 * @param failure what went wrong; the causes are looked at too
	 * @param atLeast the shortest pause, in milliseconds
	 * @param atMost  the longest pause, in milliseconds
	 * @return the pause in milliseconds, or empty when nobody asked for one
	 */
	public static OptionalLong pauseAfter(Throwable failure, long atLeast, long atMost) {
		int depth = 0;
		for (Throwable cause = failure; cause != null && depth < 20; cause = cause.getCause(), depth++) {
			if (cause instanceof RetryLaterException later) {
				long pause = Math.max(later.after.toMillis(), atLeast)
						+ ThreadLocalRandom.current().nextLong(atLeast / 2 + 1);
				return OptionalLong.of(Math.min(pause, atMost));
			}
		}
		return OptionalLong.empty();
	}
}
