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

package org.eclipse.fennec.services.client.announce;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;

/**
 * A {@link ServedContract} in the service registry, from "not yet" to
 * "withdrawn", with the configuration of the component that announces it.
 *
 * <p>Whoever serves registers it before anything answers, says when the
 * contract can be reached ({@link #publish}), and closes it before anything
 * stops answering: the condition goes first and takes the announcement with
 * it, so consumers hear of the withdrawal while they are still answered
 * (FR-P3).
 *
 * <p>Changing or removing the condition activates or deactivates the
 * announcement on the calling thread. Nothing here is done under a lock, and
 * nobody should call it under one.
 */
public final class ServedRegistration implements AutoCloseable {

	private static final Logger LOG = Logger.getLogger(ServedRegistration.class.getName());

	private final ServedContract contract;

	private final String distribution;

	/** {@code null} once closed. */
	private ServiceRegistration<?> condition;

	/** The announcement's configuration, deleted with this; {@code null} where nobody announces. */
	private Configuration announcement;

	private ServedRegistration(ServedContract contract, String distribution) {
		this.contract = contract;
		this.distribution = distribution;
	}

	/**
	 * Registers the condition, saying "not yet".
	 *
	 * @param distribution the PID the contract is served from, as the
	 *                     contract says it
	 */
	public static ServedRegistration of(BundleContext context, String distribution, ServedContract contract) {
		ServedRegistration served = new ServedRegistration(contract, distribution);
		ServiceRegistration<?> condition = context.registerService(ServedContract.serviceTypes(), contract,
				contract.properties(false));
		synchronized (served) {
			served.condition = condition;
		}
		return served;
	}

	/**
	 * Has the contract announced while {@link #publish} says so. Without the
	 * configuration it is served and not announced, which is logged.
	 */
	public void announce(ConfigurationAdmin configurations) {
		try {
			announcement = ServedContract.announcementFor(configurations, distribution);
		} catch (IOException | RuntimeException failure) {
			LOG.log(Level.WARNING, "[DDSR] " + contract.implementation().getServiceInterfaces().get(0).getName()
					+ " is served but cannot be announced: its announcement could not be configured", failure);
		}
	}

	/**
	 * Says whether the contract can be reached now.
	 *
	 * @return whether that was said; not on the way down
	 */
	public boolean publish(boolean reachable) {
		ServiceRegistration<?> current;
		synchronized (this) {
			current = condition;
		}
		if (current == null) {
			return false;
		}
		try {
			current.setProperties(contract.properties(reachable));
			return true;
		} catch (IllegalStateException unregistered) {
			return false;
		}
	}

	/** Withdraws the contract. Idempotent. */
	@Override
	public void close() {
		ServiceRegistration<?> current;
		synchronized (this) {
			current = condition;
			condition = null;
		}
		if (current != null) {
			try {
				current.unregister();
			} catch (IllegalStateException alreadyGone) {
				// the framework is on its way out and took it already
			}
		}
		Configuration derived = announcement;
		announcement = null;
		if (derived != null) {
			try {
				derived.delete();
			} catch (IOException | RuntimeException failure) {
				LOG.log(Level.FINE, "[DDSR] the announcement's configuration could not be deleted", failure);
			}
		}
	}
}
