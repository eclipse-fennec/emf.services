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
 * @param contracts contracts in the catalog
 * @param contractsPerPrincipal of these, what one principal added
 * @param modelBytes payload models in the broker's own store
 * @param modelBytesPerPrincipal of these, what one principal handed in
 */
record BrokerLimits(long heartbeatIntervalSeconds, int contracts, int contractsPerPrincipal, long modelBytes,
		long modelBytesPerPrincipal) {

	static final String HEARTBEAT_INTERVAL = "heartbeat.interval.max.seconds";

	static final String CONTRACTS = "catalog.max.contracts";

	static final String CONTRACTS_PER_PRINCIPAL = "catalog.principal.max.contracts";

	static final String MODEL_BYTES = "models.total.max.bytes";

	static final String MODEL_BYTES_PER_PRINCIPAL = "models.principal.max.bytes";

	/** Beyond any use, and small enough to be calculated with. */
	private static final long TEN_YEARS = 10L * 366 * 24 * 60 * 60;

	static final BrokerLimits DEFAULTS = new BrokerLimits(24 * 60 * 60, 20_000, 5_000,
			256L << 20, 128L << 20);

	/** 0 or less is no limit. */
	BrokerLimits {
		heartbeatIntervalSeconds = heartbeatIntervalSeconds <= 0 ? TEN_YEARS
				: Math.min(heartbeatIntervalSeconds, TEN_YEARS);
		contracts = contracts <= 0 ? Integer.MAX_VALUE : contracts;
		contractsPerPrincipal = contractsPerPrincipal <= 0 ? Integer.MAX_VALUE : contractsPerPrincipal;
		modelBytes = modelBytes <= 0 ? Long.MAX_VALUE : modelBytes;
		modelBytesPerPrincipal = modelBytesPerPrincipal <= 0 ? Long.MAX_VALUE : modelBytesPerPrincipal;
	}
}
