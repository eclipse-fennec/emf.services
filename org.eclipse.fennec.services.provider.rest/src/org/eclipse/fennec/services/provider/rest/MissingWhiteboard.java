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

package org.eclipse.fennec.services.provider.rest;

import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.cm.ConfigurationEvent;
import org.osgi.service.cm.ConfigurationListener;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.jakartars.runtime.JakartarsServiceRuntime;

/**
 * Says that a contract is to be served over REST and nothing serves REST.
 *
 * <p>Everything that serves waits for the Jakarta REST whiteboard, which is
 * right and also silent: a node without one starts, and nobody hears why
 * its contract never appears. This component waits for nothing. It looks
 * once, some time after a distribution has been configured, and says what
 * is missing.
 */
@Component(service = ConfigurationListener.class, immediate = true)
public class MissingWhiteboard implements ConfigurationListener {

	private static final Logger LOG = Logger.getLogger(MissingWhiteboard.class.getName());

	/** The generic distribution, and what an RSA node that exports over REST is configured with. */
	private static final Set<String> SERVING_PIDS = Set.of("org.eclipse.fennec.services.provider.rest",
			"org.eclipse.fennec.services.rsa.distribution.rest");

	/** How long a whiteboard may take to appear. */
	private static final long GRACE_SECONDS = 30;

	private final BundleContext context;

	private final ConfigurationAdmin configurations;

	private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(task -> {
		Thread thread = new Thread(task, "fennec-missing-whiteboard");
		thread.setDaemon(true);
		return thread;
	});

	private ScheduledFuture<?> look;

	@Activate
	public MissingWhiteboard(BundleContext context, @Reference ConfigurationAdmin configurations) {
		this.context = context;
		this.configurations = configurations;
		lookLater();
	}

	@Deactivate
	void deactivate() {
		timer.shutdownNow();
	}

	@Override
	public void configurationEvent(ConfigurationEvent event) {
		if (event.getType() == ConfigurationEvent.CM_UPDATED
				&& serves(event.getFactoryPid(), event.getPid())) {
			lookLater();
		}
	}

	/** @param factoryPid {@code null} for a configuration that is no factory's */
	private static boolean serves(String factoryPid, String pid) {
		return SERVING_PIDS.contains(factoryPid != null ? factoryPid : pid);
	}

	private synchronized void lookLater() {
		if (!timer.isShutdown() && (look == null || look.isDone())) {
			look = timer.schedule(this::look, GRACE_SECONDS, TimeUnit.SECONDS);
		}
	}

	private void look() {
		try {
			String missing = missing();
			if (missing != null) {
				LOG.warning(missing);
			}
		} catch (Exception failure) {
			LOG.log(Level.FINE, "whether a whiteboard is missing could not be found out", failure);
		}
	}

	/** What is missing, or {@code null} when nothing is, or nothing is to be served. */
	String missing() throws Exception {
		if (context.getServiceReference(JakartarsServiceRuntime.class) != null) {
			return null;
		}
		Configuration[] all = configurations.listConfigurations(null);
		boolean serving = all != null && Arrays.stream(all)
				.anyMatch(configuration -> serves(configuration.getFactoryPid(), configuration.getPid()));
		if (!serving) {
			return null;
		}
		String start = "[DDSR] a contract is to be served over REST, but there is no REST whiteboard: ";
		for (Bundle bundle : context.getBundles()) {
			if (carriesWhiteboard(bundle)) {
				return start + bundle.getSymbolicName() + (bundle.getState() == Bundle.ACTIVE
						? " is started but serves nothing. It needs its configuration, and an HTTP service with the"
								+ " id that configuration names"
						: " is installed but not started");
			}
		}
		return start + "no bundle of this framework provides one (osgi.implementation=osgi.jakartars)";
	}

	private static boolean carriesWhiteboard(Bundle bundle) {
		String provided = bundle.getHeaders("").get("Provide-Capability");
		return provided != null && provided.contains(JakartarsServiceRuntime.class.getName());
	}
}
