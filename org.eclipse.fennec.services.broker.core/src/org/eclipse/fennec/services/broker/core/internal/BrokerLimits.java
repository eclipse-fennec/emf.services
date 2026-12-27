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

/**
 * What a broker takes in at most. The defaults are far above what a
 * deployment uses; they are there so that one caller cannot fill the
 * registry of all others. A refusal names the setting.
 *
 * @param heartbeatIntervalSeconds the longest interval a provider may promise
 */
record BrokerLimits(long heartbeatIntervalSeconds) {

	static final String HEARTBEAT_INTERVAL = "heartbeat.interval.max.seconds";

	/** Beyond any use, and small enough to be calculated with. */
	private static final long TEN_YEARS = 10L * 366 * 24 * 60 * 60;

	static final BrokerLimits DEFAULTS = new BrokerLimits(24 * 60 * 60);

	BrokerLimits {
		heartbeatIntervalSeconds = heartbeatIntervalSeconds <= 0 ? TEN_YEARS
				: Math.min(heartbeatIntervalSeconds, TEN_YEARS);
	}
}
