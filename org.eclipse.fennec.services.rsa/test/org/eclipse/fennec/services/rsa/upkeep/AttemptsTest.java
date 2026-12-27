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

import static org.assertj.core.api.Assertions.assertThat;

import java.net.ConnectException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.eclipse.fennec.services.rsa.upkeep.Attempts.Pace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What the log says about something that is tried again. */
class AttemptsTest {

	private static final Pace PACE = new Pace(1_000, 30_000, 2_000, 60_000);

	private final List<LogRecord> records = new ArrayList<>();

	private final Logger log = Logger.getAnonymousLogger();

	AttemptsTest() {
		log.setUseParentHandlers(false);
		log.setLevel(Level.INFO);
		log.addHandler(new Handler() {
			@Override
			public void publish(LogRecord entry) {
				records.add(entry);
			}

			@Override
			public void flush() {
				// nothing is held
			}

			@Override
			public void close() {
				// nothing is held
			}
		});
	}

	@Test
	@DisplayName("a broker that is not there yet is one line without a stack trace, however often it is asked")
	void aStartingBrokerIsOneLine() {
		Attempts attempts = new Attempts();
		for (int i = 0; i < 5; i++) {
			attempts.failed(log, "exporting com.acme.Thing",
					new IllegalStateException("no answer", new ConnectException("Connection refused")), PACE);
		}

		assertThat(records).singleElement().satisfies(entry -> {
			assertThat(entry.getLevel()).isEqualTo(Level.INFO);
			assertThat(entry.getThrown()).isNull();
			assertThat(entry.getMessage()).contains("exporting com.acme.Thing", "Connection refused",
					"tried again in 1 s");
		});
	}

	@Test
	@DisplayName("a refusal and a failure that lasts are warnings")
	void whatNeedsSomebodyIsAWarning() {
		new Attempts().failed(log, "exporting com.acme.Thing", new IllegalArgumentException("no such interface"), PACE);
		assertThat(records).singleElement().extracting(LogRecord::getLevel).isEqualTo(Level.WARNING);

		records.clear();
		Attempts lasting = new Attempts();
		lasting.failed(log, "exporting com.acme.Thing", new IllegalStateException("gone"), new Pace(1, 1, 1, 0));
		lasting.failed(log, "exporting com.acme.Thing", new IllegalStateException("gone"), new Pace(1, 1, 1, 0));
		assertThat(records).extracting(LogRecord::getLevel).containsExactly(Level.WARNING);
	}

	@Test
	@DisplayName("the pause doubles and stops at the longest")
	void thePauseDoublesUpToTheLongest() {
		assertThat(List.of(PACE.delay(1), PACE.delay(2), PACE.delay(5), PACE.delay(6), PACE.delay(1_000)))
				.containsExactly(1_000L, 2_000L, 16_000L, 30_000L, 30_000L);
	}
}
