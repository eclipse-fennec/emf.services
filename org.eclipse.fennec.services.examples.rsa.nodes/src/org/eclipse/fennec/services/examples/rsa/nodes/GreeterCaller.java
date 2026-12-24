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

package org.eclipse.fennec.services.examples.rsa.nodes;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import org.eclipse.fennec.services.examples.rsa.api.Greeter;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;

/**
 * Greets over every Greeter there is, again and again: each node imports
 * its own, and which one it is shows in what it was imported over.
 */
@Component(immediate = true)
public class GreeterCaller {

	private static final Logger LOG = Logger.getLogger(GreeterCaller.class.getName());

	private final Map<Greeter, String> greeters = new ConcurrentHashMap<>();

	private ScheduledExecutorService caller;

	@Reference(cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC)
	void addGreeter(Greeter greeter, Map<String, Object> properties) {
		Object over = properties.get("service.imported.configs");
		greeters.put(greeter, over instanceof Object[] many ? Arrays.toString(many) : "[" + over + "]");
	}

	void removeGreeter(Greeter greeter) {
		LOG.info("[RSA-Nodes] the Greeter over " + greeters.remove(greeter) + " is gone");
	}

	@Activate
	void activate() {
		// Not from activate itself: a remote call may take its time.
		caller = Executors.newSingleThreadScheduledExecutor(
				task -> Thread.ofPlatform().daemon().name("rsa-example-nodes-caller").unstarted(task));
		caller.scheduleWithFixedDelay(() -> greeters.forEach(GreeterCaller::greet), 0, 2, TimeUnit.SECONDS);
	}

	@Deactivate
	void deactivate() {
		caller.shutdownNow();
	}

	private static void greet(Greeter greeter, String over) {
		try {
			LOG.info("[RSA-Nodes] over " + over + ": " + greeter.greet("two nodes"));
		} catch (RuntimeException failed) {
			LOG.info("[RSA-Nodes] over " + over + " failed: " + failed.getMessage());
		}
	}
}
