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
package org.eclipse.fennec.services.broker.core.internal;

import java.time.Duration;
import java.time.Instant;
import java.util.function.LongSupplier;

/**
 * The time everything is measured with that has to wait for something: a
 * silent provider, a session, a handover, an idle registration.
 *
 * <p>It starts at the time of day and then only runs, by the monotonic
 * clock of the machine. The time of day itself jumps, most of all on a
 * device that starts without knowing it, and with such a jump every
 * provider would look silent or none ever would.
 */
final class SteadyClock {

	private final Instant start;

	private final LongSupplier nanos;

	private final long startNanos;

	SteadyClock() {
		this(Instant.now(), System::nanoTime);
	}

	SteadyClock(Instant start, LongSupplier nanos) {
		this.start = start;
		this.nanos = nanos;
		this.startNanos = nanos.getAsLong();
	}

	Instant now() {
		return start.plusNanos(nanos.getAsLong() - startNanos);
	}

	/** The time of day a moment of this clock was at, for people to read. */
	Instant timeOfDay(Instant moment) {
		return Instant.now().minus(Duration.between(moment, now()));
	}
}
