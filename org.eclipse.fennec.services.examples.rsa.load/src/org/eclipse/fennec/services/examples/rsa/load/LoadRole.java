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
package org.eclipse.fennec.services.examples.rsa.load;

import java.util.Dictionary;
import java.util.Hashtable;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.examples.rsa.load.api.Workload;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.util.tracker.ServiceTracker;

/**
 * Plays the part {@code LOAD_ROLE} names: exports the {@link Workload}, or
 * waits for the one another framework exported and measures it.
 */
@Component(immediate = true)
public class LoadRole {

	private static final Logger LOG = Logger.getLogger(LoadRole.class.getName());

	private ServiceRegistration<Workload> offered;

	private ServiceTracker<Workload, Workload> wanted;

	private Thread driver;

	@Activate
	void activate(BundleContext context) {
		String role = System.getenv().getOrDefault("LOAD_ROLE", "");
		switch (role) {
		case "provider" -> {
			Dictionary<String, Object> properties = new Hashtable<>();
			properties.put("service.exported.interfaces", "*");
			properties.put("service.exported.configs", "fennec.rest");
			properties.put("ddsr.provider.name", "rsa-load");
			offered = context.registerService(Workload.class, new WorkloadImpl(), properties);
		}
		case "driver" -> {
			wanted = new ServiceTracker<>(context, Workload.class, null);
			wanted.open();
			driver = new Thread(this::drive, "load-driver");
			driver.start();
		}
		default -> LOG.warning("LOAD_ROLE says neither provider nor driver: " + role);
		}
	}

	private void drive() {
		try {
			Workload workload = wanted.waitForService(60_000);
			if (workload == null) {
				System.out.println("LOAD\tFAILED\tno Workload within 60 s");
				return;
			}
			new Load(workload, System.out::println).run();
		} catch (InterruptedException stopped) {
			Thread.currentThread().interrupt();
		} catch (Exception failed) {
			LOG.log(Level.SEVERE, "the load broke off", failed);
			System.out.println("LOAD\tFAILED\t" + failed);
		}
	}

	@Deactivate
	void deactivate() {
		if (offered != null) {
			offered.unregister();
		}
		if (driver != null) {
			driver.interrupt();
		}
		if (wanted != null) {
			wanted.close();
		}
	}
}
