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

package org.eclipse.fennec.services.rsa.upkeep;

import java.util.Objects;
import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.common.RetryLaterException;

/**
 * One thing that failed and is tried again: how often so far, how long to
 * wait now, and what the log says about it.
 *
 * <p>Most failures of a node that starts say only that something else is not
 * up yet. They are announced in one line at INFO, without a stack trace and
 * with the time of the next attempt. A WARNING is for what needs somebody: a
 * refusal, which waiting does not cure, or a failure that lasts. The stack
 * trace is there at FINE, each time.
 *
 * <p>Not safe for several threads; whoever repeats something does it one
 * attempt after the other.
 */
public final class Attempts {

	/** How long to wait: first, at most, when somebody said when to come back, and before a failure counts as lasting. */
	public record Pace(long firstMillis, long longestMillis, long askedMillis, long patienceMillis) {

		/** One second, doubled up to thirty; two when asked to come back later; a minute of patience. */
		public static final Pace DEFAULT = new Pace(1_000, 30_000, 2_000, 60_000);

		/** The pause after this many failures in a row: doubled each time, capped. */
		public long delay(int failures) {
			long delay = firstMillis;
			for (int i = 1; i < failures && delay < longestMillis; i++) {
				delay *= 2;
			}
			return Math.min(delay, longestMillis);
		}
	}

	private int count;

	/** How often since somebody last said when to come back; only these make the pause longer (#401). */
	private int unexplained;

	private long since;

	private String said;

	private boolean warned;

	/** How often it has failed in a row. */
	public int count() {
		return count;
	}

	/**
	 * Notes one more failure and says so.
	 *
	 * @param what what was tried, as the start of a sentence, e.g.
	 *        {@code exporting com.acme.Thing}
	 * @return how long to wait before the next attempt, in milliseconds
	 */
	public long failed(Logger log, String what, Throwable failure, Pace pace) {
		if (count++ == 0) {
			since = System.nanoTime();
		}
		OptionalLong told = RetryLaterException.pauseAfter(failure, pace.askedMillis(), pace.longestMillis());
		unexplained = told.isPresent() ? 0 : unexplained + 1;
		long delay = told.orElseGet(() -> pace.delay(unexplained));

		String reason = reasonOf(failure);
		boolean refused = told.isEmpty() && isRefusal(failure);
		long lasting = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - since);
		boolean lasts = !warned && lasting >= pace.patienceMillis();
		boolean news = !Objects.equals(reason, said);
		Level level = news && refused || lasts ? Level.WARNING : news && !warned ? Level.INFO : Level.FINE;
		if (level == Level.WARNING) {
			warned = true;
		}
		said = reason;
		log.log(level, () -> "[DDSR] " + what + (refused ? " was refused: " : " did not work yet: ") + reason
				+ (lasts ? " — for " + TimeUnit.MILLISECONDS.toSeconds(lasting) + " s now" : "")
				+ " — tried again in " + (delay < 1_000 ? delay + " ms" : (delay + 500) / 1_000 + " s"));
		log.log(Level.FINE, failure, () -> "[DDSR] " + what + ", attempt " + count);
		return delay;
	}

	/**
	 * Whether somebody said no, as opposed to not being there: the broker
	 * with a diagnostic, or our own side about what it was given.
	 */
	public static boolean isRefusal(Throwable failure) {
		int depth = 0;
		for (Throwable cause = failure; cause != null && depth < 20; cause = cause.getCause(), depth++) {
			if (cause instanceof DdsrException answered && answered.diagnostic() != null
					|| cause instanceof IllegalArgumentException || cause instanceof LinkageError) {
				return true;
			}
		}
		return false;
	}

	/** What went wrong, in one line: the message, and the cause's where it says more. */
	public static String reasonOf(Throwable failure) {
		String message = lineOf(failure);
		Throwable root = failure;
		for (int depth = 0; root.getCause() != null && depth < 20; depth++) {
			root = root.getCause();
		}
		String deepest = lineOf(root);
		return message.contains(deepest) ? message : message + " (" + deepest + ")";
	}

	private static String lineOf(Throwable failure) {
		String message = failure.getMessage();
		if (message == null || message.isBlank()) {
			return failure.getClass().getSimpleName();
		}
		String line = message.strip().lines().findFirst().orElse("");
		return failure instanceof LinkageError ? failure.getClass().getSimpleName() + ": " + line : line;
	}
}
