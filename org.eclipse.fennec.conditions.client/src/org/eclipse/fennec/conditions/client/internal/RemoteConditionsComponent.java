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

package org.eclipse.fennec.conditions.client.internal;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.client.ConditionListener;
import org.eclipse.fennec.conditions.client.RemoteConditions;
import org.eclipse.fennec.conditions.client.api.Conditions;
import org.eclipse.fennec.services.client.DdsrClient;
import org.eclipse.fennec.services.client.ServiceProxyFactory;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;

/** {@link RemoteConditions} over this node's client. */
@Component(service = RemoteConditions.class)
public final class RemoteConditionsComponent implements RemoteConditions {

	private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(task -> {
		Thread thread = new Thread(task, "fennec-remote-conditions");
		thread.setDaemon(true);
		return thread;
	});

	private final RemoteConditionsImpl conditions;

	@Activate
	public RemoteConditionsComponent(@Reference DdsrClient client, @Reference ServiceProxyFactory proxies) {
		this.conditions = new RemoteConditionsImpl(
				() -> client.consumer().findFirst("Conditions", null)
						.map(locator -> proxies.newProxy(Conditions.class, locator))
						.orElseThrow(() -> new IllegalStateException("the broker serves no Conditions")),
				client.consumer()::consumerId, worker);
	}

	@Deactivate
	void deactivate() {
		conditions.close();
		worker.shutdown();
	}

	@Override
	public AutoCloseable watch(String id, ConditionListener listener) {
		return conditions.watch(id, listener);
	}

	@Override
	public AutoCloseable declare(ConditionDefinition definition, ConditionListener listener) {
		return conditions.declare(definition, listener);
	}
}
