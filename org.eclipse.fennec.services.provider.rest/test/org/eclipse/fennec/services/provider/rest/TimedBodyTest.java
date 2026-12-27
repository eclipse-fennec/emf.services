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

package org.eclipse.fennec.services.provider.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

/** A body has until its deadline, however little it sends at a time. */
class TimedBodyTest {

	/** One byte per read, and ten seconds between two. */
	private static InputStream trickling(int bytes, AtomicLong clock) {
		return new ByteArrayInputStream(new byte[bytes]) {

			@Override
			public synchronized int read(byte[] into, int offset, int length) {
				clock.addAndGet(TimeUnit.SECONDS.toNanos(10));
				return super.read(into, offset, 1);
			}
		};
	}

	@Test
	void aBodyThatTricklesIsRefusedAtTheDeadline() {
		AtomicLong clock = new AtomicLong(-5);

		assertThatExceptionOfType(TimedBody.Late.class)
				.isThrownBy(() -> TimedBody.of(trickling(100, clock), 60, clock::get).readAllBytes())
				.withMessageContaining("60 seconds").withMessageContaining("body.timeout.seconds");
		assertThat(clock.get()).isEqualTo(TimeUnit.SECONDS.toNanos(70) - 5);
	}

	@Test
	void aBodyThatArrivesInTimeIsRead() throws IOException {
		AtomicLong clock = new AtomicLong();

		assertThat(TimedBody.of(trickling(3, clock), 60, clock::get).readAllBytes()).hasSize(3);
		assertThat(TimedBody.of(trickling(100, clock), -1, clock::get).readAllBytes()).as("no limit").hasSize(100);
		assertThat(TimedBody.of(null, 60, clock::get)).isNull();
	}
}
