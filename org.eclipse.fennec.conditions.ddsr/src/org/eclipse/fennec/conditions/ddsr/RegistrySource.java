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

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.fennec.conditions.service.ServiceSource;
import org.eclipse.fennec.services.RemoteServiceRegistry;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;

/**
 * The services registry as the source conditions are evaluated against.
 *
 * <p>An implementation parked in the broker's cold cache is not in the
 * registry and does not count until a lookup brings it back.
 */
@Component(service = ServiceSource.class)
public final class RegistrySource implements ServiceSource {

	private final BrokerCatalog catalog;

	private final RegistryChanges changes;

	@Activate
	public RegistrySource(@Reference BrokerCatalog catalog, @Reference RegistryChanges changes) {
		this.catalog = catalog;
		this.changes = changes;
	}

	@Override
	public Collection<Offer> offers() {
		List<Offer> offers = new ArrayList<>();
		for (ServiceImplementation implementation : registry().getImplementations()) {
			Map<String, Object> properties = Implementations.propertiesOf(implementation);
			for (ServiceInterface contract : implementation.getServiceInterfaces()) {
				if (contract.getName() != null) {
					offers.add(new Offer(contract.getName(), properties));
				}
			}
		}
		return offers;
	}

	@Override
	public EObject model() {
		return registry();
	}

	/** A copy the broker made for this call: nothing changes under it, and nothing in it leads into the live one. */
	private RemoteServiceRegistry registry() {
		RemoteServiceRegistry registry = catalog.getRegistry();
		return registry == null ? ServicesFactory.eINSTANCE.createRemoteServiceRegistry() : registry;
	}

	@Override
	public AutoCloseable onChange(Runnable changed) {
		return changes.onChange(changed);
	}
}
