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

import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.client.ConditionListener;
import org.eclipse.fennec.conditions.client.RemoteConditions;
import org.eclipse.fennec.conditions.client.Reporting;
import org.eclipse.fennec.conditions.client.api.Conditions;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.client.DdsrClient;
import org.eclipse.fennec.services.client.ServiceProxyFactory;
import org.eclipse.fennec.services.common.FennecNode;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;

/**
 * {@link RemoteConditions} over this node's client. It requires the node's
 * configuration, an empty one is enough: with several nodes in one
 * framework it says whose client this is.
 */
@Component(service = RemoteConditions.class, configurationPid = FollowedConditions.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE)
public final class RemoteConditionsComponent implements RemoteConditions {

	private final ScheduledExecutorService worker = thread("fennec-remote-conditions");

	private final ScheduledExecutorService reporter = thread("fennec-condition-reports");

	private final RemoteConditionsImpl conditions;

	@Activate
	public RemoteConditionsComponent(Map<String, Object> configured,
			@Reference(name = "client") DdsrClient client, @Reference(name = "proxies") ServiceProxyFactory proxies) {
		// The broker serves the contract over REST only, also to a node whose
		// own calls travel another way.
		this.conditions = new RemoteConditionsImpl(
				() -> client.consumer().findFirst("Conditions", null, FlavorKind.REST)
						.map(locator -> proxies.newProxy(Conditions.class, locator))
						.orElseThrow(() -> new IllegalStateException("the broker serves no Conditions")),
				client.consumer()::consumerId, worker, reporter, FennecNode.of(configured));
	}

	@Modified
	void modified() {
		// The list of conditions is not this component's concern.
	}

	@Deactivate
	void deactivate() {
		conditions.close();
		worker.shutdown();
		reporter.shutdownNow();
	}

	private static ScheduledExecutorService thread(String name) {
		return Executors.newSingleThreadScheduledExecutor(task -> {
			Thread thread = new Thread(task, name);
			thread.setDaemon(true);
			return thread;
		});
	}

	@Override
	public AutoCloseable watch(String id, ConditionListener listener) {
		return conditions.watch(id, listener);
	}

	@Override
	public AutoCloseable declare(ConditionDefinition definition, ConditionListener listener) {
		return conditions.declare(definition, listener);
	}

	@Override
	public Reporting report(String name) {
		return conditions.report(name);
	}
}
