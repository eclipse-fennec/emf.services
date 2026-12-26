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

package org.eclipse.fennec.conditions.service.core;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import javax.security.auth.x500.X500Principal;

import org.eclipse.fennec.conditions.ConditionReport;
import org.eclipse.fennec.conditions.ConditionsFactory;
import org.eclipse.fennec.conditions.ExpectedReport;
import org.eclipse.fennec.conditions.ReportState;
import org.eclipse.fennec.conditions.Reporter;
import org.eclipse.fennec.conditions.service.InvalidReportException;

/**
 * What was reported and has not lapsed, one report per name and reporter.
 * Not thread-safe; the condition service guards it by its lock.
 */
final class Reports {

	/** A mistake in a reporter must not fill the service. */
	static final int MOST_PER_REPORTER = 100;

	/** @param issuer null, as the subject, for a caller that was not verified */
	private record By(String subject, String issuer) {

		boolean is(Reporter named) {
			return subject != null && subject.equals(named.getSubject()) && sameIssuer(issuer, named.getIssuer());
		}
	}

	private record Key(String name, By by) {
	}

	private record Said(boolean fulfilled, String reason, Date since, long lapses) {
	}

	/**
	 * What there is of an expected report.
	 *
	 * @param missing nobody whose word counts said anything
	 */
	record Found(ReportState state, boolean missing) {
	}

	private final Map<Key, Said> said = new HashMap<>();

	private final LongSupplier nanos;

	private final Supplier<Date> now;

	Reports(LongSupplier nanos, Supplier<Date> now) {
		this.nanos = nanos;
		this.now = now;
	}

	/** @return whether it says something else than what counted before */
	boolean take(Reporter reporter, ConditionReport report) {
		By by = reporter == null ? new By(null, null) : new By(reporter.getSubject(), reporter.getIssuer());
		Key key = new Key(report.getName(), by);
		Said before = said.get(key);
		if (before != null && lapsed(before)) {
			before = null;
		}
		if (before == null && said.keySet().stream().filter(other -> other.by().equals(by)).count() >= MOST_PER_REPORTER) {
			throw new InvalidReportException(
					"there are " + MOST_PER_REPORTER + " reports by the same caller already, which is as many as one may");
		}
		boolean news = before == null || before.fulfilled() != report.isFulfilled();
		said.put(key, new Said(report.isFulfilled(), report.getReason(), news ? now.get() : before.since(),
				nanos.getAsLong() + TimeUnit.SECONDS.toNanos(report.getValidSeconds())));
		return news;
	}

	/** @return whether there was one */
	boolean dropLapsed() {
		return said.values().removeIf(this::lapsed);
	}

	/** @return in how many nanoseconds the next one lapses, or {@link Long#MAX_VALUE} without any */
	long nextLapse() {
		long current = nanos.getAsLong();
		return said.values().stream().mapToLong(report -> Math.max(0, report.lapses() - current)).min()
				.orElse(Long.MAX_VALUE);
	}

	private boolean lapsed(Said report) {
		return report.lapses() - nanos.getAsLong() <= 0;
	}

	Found find(ExpectedReport expected) {
		ReportState state = ConditionsFactory.eINSTANCE.createReportState();
		state.setName(expected.getName());
		By from = null;
		Said counts = null;
		By stranger = null;
		for (Map.Entry<Key, Said> entry : said.entrySet()) {
			if (!entry.getKey().name().equals(expected.getName()) || lapsed(entry.getValue())) {
				continue;
			}
			By by = entry.getKey().by();
			if (!mayReport(expected.getReporters(), by)) {
				stranger = by;
			} else if (counts == null || prevails(entry.getValue(), counts)) {
				from = by;
				counts = entry.getValue();
			}
		}
		if (counts == null) {
			state.setProblem(stranger == null ? "nobody reports it" : stranger.subject() == null
					? "reported by a caller nobody verified, while the condition names who may"
					: "reported by '" + stranger.subject() + "' of '" + stranger.issuer()
							+ "', whom the condition does not name");
			return new Found(state, true);
		}
		state.setFulfilled(counts.fulfilled());
		state.setSince(counts.since());
		state.setReason(counts.reason());
		state.setSubject(from.subject());
		state.setIssuer(from.issuer());
		return new Found(state, false);
	}

	/** One "no" outweighs every "yes"; among equals the older one is shown. */
	private static boolean prevails(Said one, Said other) {
		return one.fulfilled() == other.fulfilled() ? one.since().before(other.since()) : !one.fulfilled();
	}

	private static boolean mayReport(List<Reporter> named, By by) {
		return named.isEmpty() || named.stream().anyMatch(by::is);
	}

	/** Two distinguished names are the same whatever their spacing and case. */
	private static boolean sameIssuer(String verified, String named) {
		if (verified == null || verified.equals(named)) {
			return verified != null;
		}
		try {
			return new X500Principal(verified).equals(new X500Principal(named));
		} catch (IllegalArgumentException noDistinguishedName) {
			return false;
		}
	}
}
