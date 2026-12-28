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

package org.eclipse.fennec.services.rsa.spi;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;

/**
 * An export as every {@link FlavorDistribution} makes it: the contract, its
 * implementation in one flavor, and what ends it. What differs between the
 * flavors is the flavor itself and the properties a consumer without our
 * model reads.
 */
public final class ServedEndpoint implements ExportedEndpoint {

	private final ServiceInterface contract;

	private final ServiceImplementation implementation;

	private final Map<String, Object> properties;

	private final Runnable stop;

	private final AtomicBoolean open = new AtomicBoolean(true);

	/**
	 * @param provider   who serves it, see {@link #providerNameFor}
	 * @param suffix     the flavor in names, e.g. {@code rest}
	 * @param properties the configuration type's properties on the endpoint
	 *                   description
	 * @param stop       run once, when the endpoint is closed
	 */
	public ServedEndpoint(ServiceInterface contract, ServiceFlavor flavor, String provider, String suffix,
			Map<String, Object> properties, Runnable stop) {
		this.contract = contract;
		this.implementation = implementationOf(contract, flavor, provider, suffix);
		this.properties = Map.copyOf(properties);
		this.stop = stop;
	}

	/**
	 * Who an endpoint says it is. An exporter that names itself with
	 * {@code ddsr.provider.name} is taken at its word. One that does not gets
	 * a name from this framework and the service's id — the implementation id
	 * is provider, contract and version, and two frameworks exporting the
	 * same interface must not look to the broker like one provider
	 * restarting.
	 *
	 * @param properties of the exported service, may be {@code null}
	 */
	public static String providerNameFor(BundleContext context, Map<String, ?> properties) {
		Object named = properties == null ? null : properties.get("ddsr.provider.name");
		if (named != null && !named.toString().isBlank()) {
			return named.toString();
		}
		String uuid = context.getProperty(Constants.FRAMEWORK_UUID);
		String framework = uuid == null || uuid.length() < 8 ? "local" : uuid.substring(0, 8);
		Object serviceId = properties == null ? null : properties.get(Constants.SERVICE_ID);
		return "rsa-" + framework + (serviceId == null ? "" : "-" + serviceId);
	}

	private static ServiceImplementation implementationOf(ServiceInterface contract, ServiceFlavor flavor,
			String provider, String suffix) {
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		// Named after the flavor too (#349): a node exporting one service over
		// several flavors announces one implementation per flavor, and under
		// one name the broker took the second for a restart of the first —
		// each evicted the other, again and again.
		implementation.setName(provider + "-" + contract.getName() + "-" + suffix);
		implementation.setVersion(contract.getVersion());
		implementation.setImplementationId(
				provider + ":" + contract.getName() + ":" + contract.getVersion() + ":" + suffix);
		implementation.getServiceInterfaces().add(contract);
		implementation.getFlavors().add(flavor);
		return implementation;
	}

	@Override
	public ServiceInterface contract() {
		return contract;
	}

	@Override
	public ServiceImplementation implementation() {
		return implementation;
	}

	@Override
	public Map<String, Object> properties() {
		return properties;
	}

	@Override
	public void close() {
		if (open.compareAndSet(true, false)) {
			stop.run();
		}
	}
}
