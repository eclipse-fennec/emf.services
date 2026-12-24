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
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil.Copier;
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

	/** How often a read that met a change is repeated. */
	private static final int ATTEMPTS = 5;

	private final BrokerCatalog catalog;

	private final RegistryChanges changes;

	@Activate
	public RegistrySource(@Reference BrokerCatalog catalog, @Reference RegistryChanges changes) {
		this.catalog = catalog;
		this.changes = changes;
	}

	@Override
	public Collection<Offer> offers() {
		return read(registry -> {
			List<Offer> offers = new ArrayList<>();
			for (ServiceImplementation implementation : List.copyOf(registry.getImplementations())) {
				Map<String, Object> properties = Implementations.propertiesOf(implementation);
				for (ServiceInterface contract : List.copyOf(implementation.getServiceInterfaces())) {
					if (contract.getName() != null) {
						offers.add(new Offer(contract.getName(), properties));
					}
				}
			}
			return offers;
		});
	}

	/** A copy: the registry with its contracts, providers and implementations, and nothing that leads back into the live one. */
	@Override
	public EObject model() {
		return read(registry -> {
			Copier copier = new Copier(true, false);
			EObject copy = copier.copy(registry);
			copier.copyAll(List.copyOf(registry.getProviders()));
			copier.copyReferences();
			return copy;
		});
	}

	@Override
	public AutoCloseable onChange(Runnable changed) {
		return changes.onChange(changed);
	}

	/**
	 * The registry is the broker's live document and may change while it
	 * is read. Reading again is cheaper than holding the broker.
	 */
	private <T> T read(Function<RemoteServiceRegistry, T> reader) {
		RemoteServiceRegistry registry = catalog.getRegistry();
		if (registry == null) {
			return reader.apply(ServicesFactory.eINSTANCE.createRemoteServiceRegistry());
		}
		for (int attempt = 1;; attempt++) {
			try {
				return reader.apply(registry);
			} catch (ConcurrentModificationException | IndexOutOfBoundsException changed) {
				if (attempt == ATTEMPTS) {
					throw changed;
				}
			}
		}
	}
}
