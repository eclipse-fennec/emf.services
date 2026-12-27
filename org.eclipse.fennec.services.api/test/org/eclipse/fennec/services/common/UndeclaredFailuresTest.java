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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.eclipse.fennec.services.common.UndeclaredFailures.ForTheCaller;
import org.junit.jupiter.api.Test;

class UndeclaredFailuresTest {

	@Test
	void theCallerGetsANumberAndTheLogGetsTheReason() {
		List<LogRecord> logged = new ArrayList<>();
		Handler handler = new Handler() {
			@Override
			public void publish(LogRecord entry) {
				logged.add(entry);
			}

			@Override
			public void flush() {
			}

			@Override
			public void close() {
			}
		};
		Logger logger = Logger.getLogger(UndeclaredFailures.class.getName());
		logger.addHandler(handler);
		IllegalStateException failure = new IllegalStateException("no answer from db.internal:5432");
		String told;
		try {
			told = UndeclaredFailures.told("charge", failure);
		} finally {
			logger.removeHandler(handler);
		}

		assertThat(told).startsWith("charge failed at the provider (").doesNotContain("db.internal");
		String number = told.replaceAll(".*\\((\\w{8}) .*", "$1");
		assertThat(logged).singleElement().satisfies(entry -> {
			assertThat(entry.getMessage()).contains(number);
			assertThat(entry.getThrown()).isSameAs(failure);
		});
	}

	@Test
	void aClassTheDeploymentNamesKeepsItsMessage() {
		Set<String> readable = Set.of(IllegalArgumentException.class.getName());

		assertThat(UndeclaredFailures.told("search", new IllegalArgumentException("at least 2 characters"), readable))
				.isEqualTo("at least 2 characters");
		assertThat(UndeclaredFailures.told("search", new NumberFormatException("For input string: x"), readable))
				.as("derived from it, and written by the JDK").contains("in its log");
		assertThat(UndeclaredFailures.told("search", new IllegalArgumentException(), readable))
				.as("nothing to tell").contains("in its log");
	}

	@Test
	void whatWasWrittenForTheCallerIsToldAsItIs() {
		assertThat(UndeclaredFailures.told("beats", new ForTheCaller("the receiver fell behind")))
				.isEqualTo("the receiver fell behind");
	}
}
