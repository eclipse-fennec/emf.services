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

package org.eclipse.fennec.services.rsa.discovery;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.eclipse.fennec.services.client.DdsrClient;
import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.rsa.spi.ExportedEndpoint;
import org.eclipse.fennec.services.rsa.spi.ServiceDiscovery;
import org.osgi.service.component.ComponentServiceObjects;

/**
 * Discovery over the broker, whatever the events arrive on.
 *
 * <p>Announcing is a publish: the contract goes into the catalog and
 * the implementation is registered, which is what makes it findable —
 * the registry is the discovery. Hearing is the other direction of the
 * same thing: a lookup for what is there now, and the broker's events
 * for what changes.
 *
 * <p>Which transport those events arrive on is not decided here and
 * does not need to be. The SDK's consumer already abstracts it: a
 * deployment wires the client to the SSE source or to the MQTT one, and
 * this class hears the same events either way. That is why the two
 * discovery providers over it — {@code fennec.rest} and
 * {@code fennec.mqtt} — are components rather than copies: what differs
 * between them is which configuration type a deployment names and which
 * event source it insists on, not what discovery means.
 */
public final class BrokerDiscovery implements ServiceDiscovery {

	private static final Logger LOG = Logger.getLogger(BrokerDiscovery.class.getName());

	private final String[] configTypes;

	private final DdsrClient client;

	private final BrokerCatalog catalog;

	private final ComponentServiceObjects<ResourceSet> resourceSets;

	private final String brokerUrl;

	/**
	 * @param configType    the RSA configuration type the owning component
	 *                      answers to
	 * @param brokerUrl     only used to name a contract in the publish
	 *                      body: the announcement references
	 *                      {@code <broker>/catalog/<name>} instead of
	 *                      carrying a second copy of the contract
	 */
	public BrokerDiscovery(String configType, DdsrClient client, BrokerCatalog catalog,
			ComponentServiceObjects<ResourceSet> resourceSets, String brokerUrl) {
		this.configTypes = new String[] { configType };
		this.client = client;
		this.catalog = catalog;
		this.resourceSets = resourceSets;
		this.brokerUrl = brokerUrl;
	}

	@Override
	public String[] supportedConfigs() {
		return configTypes.clone();
	}

	@Override
	public Announcement announce(ExportedEndpoint endpoint) {
		ServiceInterface contract = endpoint.contract();
		ServiceImplementation implementation = endpoint.implementation();

		Diagnostic added = catalog.addCatalogEntry(contract, implementation.getName());
		if (added.getSeverity() == DiagnosticSeverity.ERROR) {
			throw new DdsrException(added);
		}

		Announcements.Announced announcement = Announcements.publish(client, resourceSets, brokerUrl,
				contract, implementation, implementation.getName());
		LOG.info("[DDSR] announced " + contract.getName() + " as " + implementation.getImplementationId());

		return new Announcement() {

			private final AtomicBoolean announced = new AtomicBoolean(true);

			@Override
			public void update() {
				if (announced.get()) {
					List<Property> published = announcement.implementation().getProperties();
					published.clear();
					published.addAll(EcoreUtil.copyAll(implementation.getProperties()));
					announcement.update();
				}
			}

			@Override
			public void close() {
				if (announced.compareAndSet(true, false)) {
					announcement.close();
					LOG.info("[DDSR] withdrew " + contract.getName());
				}
			}
		};
	}

	@Override
	public AutoCloseable watch(String contractName, DiscoveryListener listener) {
		return BrokerWatch.open(client, contractName, listener);
	}
}
