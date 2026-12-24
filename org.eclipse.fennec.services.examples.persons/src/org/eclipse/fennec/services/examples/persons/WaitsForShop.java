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

package org.eclipse.fennec.services.examples.persons;

import java.util.logging.Logger;

import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.condition.Condition;

/**
 * Runs while the condition {@code shop} holds (#388), which an
 * administrator defines at the broker; this node only names it.
 */
@Component(immediate = true)
public final class WaitsForShop {

	private static final Logger LOG = Logger.getLogger(WaitsForShop.class.getName());

	@Activate
	public WaitsForShop(@Reference(target = "(osgi.condition.id=shop)") Condition condition) {
		LOG.info("[Conditions] what waits for the shop started");
	}

	@Deactivate
	void deactivate() {
		LOG.info("[Conditions] what waits for the shop stopped");
	}
}
