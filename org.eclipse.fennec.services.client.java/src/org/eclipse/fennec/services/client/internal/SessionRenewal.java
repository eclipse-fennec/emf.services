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

package org.eclipse.fennec.services.client.internal;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * When a consumer's session is renewed: in its interval, whenever somebody
 * asks for it, and soon after a renewal the broker did not take. The
 * interval is ten minutes, and that long the broker would hold none of this
 * consumer's leases.
 *
 * <p>A thread of its own: a renewal that waits for the broker holds up
 * nothing else, least of all the heartbeats of what this node provides.
 */
final class SessionRenewal implements AutoCloseable {

	private static final Logger LOG = Logger.getLogger(SessionRenewal.class.getName());

	private final ConsumerSessionKeeper keeper;

	private final long firstRetryMillis;

	private final long longestRetryMillis;

	private final ScheduledThreadPoolExecutor thread;

	/** The two below are used on the thread only. */
	private ScheduledFuture<?> retry;

	private int failures;

	SessionRenewal(ConsumerSessionKeeper keeper) {
		this(keeper, 5_000, 60_000);
	}

	SessionRenewal(ConsumerSessionKeeper keeper, long firstRetryMillis, long longestRetryMillis) {
		this.keeper = keeper;
		this.firstRetryMillis = firstRetryMillis;
		this.longestRetryMillis = longestRetryMillis;
		this.thread = new ScheduledThreadPoolExecutor(1, task -> {
			Thread renewing = new Thread(task, "ddsr-client-session");
			renewing.setDaemon(true);
			return renewing;
		});
		// Closed means that nothing begins any more; what is on its way is
		// not interrupted, it could have reached the broker all the same.
		thread.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
	}

	void every(long firstSeconds, long seconds) {
		thread.scheduleAtFixedRate(this::renew, firstSeconds, seconds, TimeUnit.SECONDS);
	}

	/** Returns at once; the renewal happens on the thread. */
	void now() {
		try {
			thread.execute(this::renew);
		} catch (RejectedExecutionException closing) {
			LOG.log(Level.FINE, "[DDSR-Client] no renewal, the client is going", closing);
		}
	}

	private void renew() {
		if (retry != null) {
			retry.cancel(false);
			retry = null;
		}
		if (keeper.renew()) {
			failures = 0;
			return;
		}
		long pause = Math.min(firstRetryMillis << Math.min(failures++, 10), longestRetryMillis);
		try {
			retry = thread.schedule(this::renew, pause, TimeUnit.MILLISECONDS);
		} catch (RejectedExecutionException closing) {
			LOG.log(Level.FINE, "[DDSR-Client] no renewal, the client is going", closing);
		}
	}

	/** Ends the renewals, and the session at the broker. */
	@Override
	public void close() {
		thread.shutdown();
		keeper.release();
	}
}
