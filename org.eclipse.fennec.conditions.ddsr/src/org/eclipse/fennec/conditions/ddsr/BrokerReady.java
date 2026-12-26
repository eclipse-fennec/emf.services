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

import java.util.logging.Logger;

import org.eclipse.fennec.conditions.service.ConditionService;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.condition.Condition;

/**
 * Exists while the broker has announced what a client needs, this contract
 * included, and says so as {@link ConditionService#READY}. The names are
 * those of the broker's own documents; the condition that carries them is
 * the self-publisher's.
 */
@Component(service = {}, immediate = true)
public final class BrokerReady {

	private static final Logger LOG = Logger.getLogger(BrokerReady.class.getName());

	static final String ANNOUNCED = "(&(" + Condition.CONDITION_ID + "=org.eclipse.fennec.services.broker.announced)"
			+ "(fennec.contracts=BrokerCatalog)(fennec.contracts=BrokerImplementations)"
			+ "(fennec.contracts=BrokerLookup)(fennec.contracts=BrokerEvents)"
			+ "(fennec.contracts=BrokerModels)(fennec.contracts=Conditions))";

	private final ConditionService conditions;

	@Activate
	public BrokerReady(@Reference ConditionService conditions,
			@Reference(target = ANNOUNCED) Condition announced) {
		this.conditions = conditions;
		conditions.ready(true);
		LOG.info("[Conditions] the broker and its conditions are ready");
	}

	@Deactivate
	void deactivate() {
		conditions.ready(false);
	}
}
