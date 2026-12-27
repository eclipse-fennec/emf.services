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

package org.eclipse.fennec.conditions.ddsr;

import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Regular expressions that end. A pattern can take longer than anybody
 * waits, {@code java.util.regex} knows no limit, and the OCL engine looks
 * at the time only between the parts of an expression. A matcher reads its
 * text character by character, so the text is where it can be stopped.
 */
final class BoundedText implements CharSequence {

	/** How many characters are read between two looks at the time. */
	private static final int LOOK_EVERY = 1024;

	private static final int LONGEST_PATTERN = 1_000;

	private static final int LONGEST_RESULT = 100_000;

	private final CharSequence text;

	private final BooleanSupplier over;

	private int read;

	private BoundedText(CharSequence text, BooleanSupplier over) {
		this.text = text;
		this.over = over;
	}

	static boolean matches(String text, String pattern, BooleanSupplier over) {
		return matcher(text, pattern, over).matches();
	}

	static String replace(String text, String pattern, String replacement, boolean all, BooleanSupplier over) {
		Matcher matcher = matcher(text, pattern, over);
		StringBuilder result = new StringBuilder();
		while (matcher.find()) {
			matcher.appendReplacement(result, replacement);
			if (result.length() > LONGEST_RESULT) {
				throw new IllegalArgumentException("replacing " + pattern + " makes a text longer than " + LONGEST_RESULT);
			}
			if (!all) {
				break;
			}
		}
		return matcher.appendTail(result).toString();
	}

	private static Matcher matcher(String text, String pattern, BooleanSupplier over) {
		if (pattern.length() > LONGEST_PATTERN) {
			throw new IllegalArgumentException("a pattern has at most " + LONGEST_PATTERN + " characters");
		}
		try {
			return Pattern.compile(pattern).matcher(new BoundedText(text, over));
		} catch (PatternSyntaxException unreadable) {
			throw new IllegalArgumentException("the pattern " + pattern + " cannot be read: "
					+ unreadable.getDescription(), unreadable);
		}
	}

	@Override
	public char charAt(int index) {
		if (++read % LOOK_EVERY == 0 && over.getAsBoolean()) {
			throw new IllegalStateException("a regular expression took too long");
		}
		return text.charAt(index);
	}

	@Override
	public int length() {
		return text.length();
	}

	/** Shares the time, not the count: a matcher takes parts only for its groups and the result. */
	@Override
	public CharSequence subSequence(int start, int end) {
		return text.subSequence(start, end);
	}

	@Override
	public String toString() {
		return text.toString();
	}
}
