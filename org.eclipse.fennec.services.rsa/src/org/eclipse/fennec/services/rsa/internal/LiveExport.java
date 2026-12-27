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

package org.eclipse.fennec.services.rsa.internal;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.rsa.spi.ExportedEndpoint;
import org.eclipse.fennec.services.rsa.spi.OsgiProperties;
import org.eclipse.fennec.services.rsa.spi.ServiceDiscovery.Announcement;
import org.eclipse.fennec.services.rsa.upkeep.InOrder;
import org.osgi.service.remoteserviceadmin.EndpointDescription;

/**
 * A service that is being served and announced right now. How many
 * registrations hold it is {@link SharedExports}' business.
 *
 * <p>The description is the first export's. A later export with other
 * overrides gets the same endpoint — it is the same endpoint.
 */
final class LiveExport {

	private static final Logger LOG = Logger.getLogger(LiveExport.class.getName());

	/** What an endpoint says about itself: the description, and the properties the announcement carries. */
	record Said(EndpointDescription description, List<Property> properties) {
	}

	private final ExportedEndpoint endpoint;
	private final Announcement announcement;
	private final List<AutoCloseable> release;
	private final Function<Map<String, ?>, Said> describe;
	private final InOrder announcing = new InOrder();

	private volatile Said said;

	/** What the announcement carries. Only touched by what {@link #announcing} runs. */
	private List<Property> announced;

	/**
	 * @param release what to give back once nothing is served any more, in
	 *        this order
	 * @param describe what to say for a set of overrides — the same
	 *        derivation the export was made with, so that an update says
	 *        exactly what a fresh export would say
	 */
	LiveExport(Said said, ExportedEndpoint endpoint, Announcement announcement,
			List<AutoCloseable> release, Function<Map<String, ?>, Said> describe) {
		this.said = said;
		this.announced = said.properties();
		this.endpoint = endpoint;
		this.announcement = announcement;
		this.release = List.copyOf(release);
		this.describe = describe;
	}

	EndpointDescription description() {
		return said.description();
	}

	/**
	 * Describe the endpoint again, from the service's current properties
	 * and {@code overrides} — or the last overrides when {@code null}, as
	 * the specification reads it. The endpoint itself does not move: what
	 * changes is what is said about it, here and to other nodes.
	 */
	EndpointDescription update(Map<String, ?> overrides) {
		EndpointDescription description;
		synchronized (this) {
			said = describe.apply(overrides);
			description = said.description();
		}
		announcing.add(this::announce);
		announcing.run();
		return description;
	}

	private void announce() {
		List<Property> current = said.properties();
		if (EcoreUtil.equals(announced, current)) {
			return;
		}
		replace(endpoint.implementation().getProperties(), announced, current);
		announcement.update();
		announced = current;
	}

	/** Puts a service's own properties beside what the implementation says itself, which wins. */
	static void replace(EList<Property> properties, List<Property> before, List<Property> now) {
		Set<String> former = new HashSet<>();
		before.forEach(property -> former.add(property.getName()));
		properties.removeIf(property -> former.contains(property.getName()));
		Set<String> taken = new HashSet<>();
		properties.forEach(property -> taken.add(property.getName()));
		now.stream().filter(property -> !taken.contains(property.getName()))
				.map(EcoreUtil::copy)
				.forEach(properties::add);
	}

	/**
	 * Withdraw first, then stop serving, whatever fails on the way.
	 *
	 * <p>That order is the whole of FR-P3: a consumer that has not heard
	 * about the withdrawal yet must still find something answering at the
	 * endpoint. The other way round is a request that fails for no reason
	 * anyone can see.
	 */
	void takeDown() {
		close(announcement, "withdrawing", description().getId());
		close(endpoint, "taking down", description().getId());
		release.forEach(held -> close(held, "letting go of", description().getId()));
	}

	/** Closes one thing; that it failed is logged and does not keep the others from being closed. */
	static void close(AutoCloseable closeable, String doing, String what) {
		if (closeable == null) {
			return;
		}
		try {
			closeable.close();
		} catch (Exception | LinkageError failure) {
			LOG.log(Level.WARNING, "[DDSR] " + doing + " " + what + " failed", failure);
		}
	}
}
