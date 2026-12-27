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
package org.eclipse.fennec.services.broker.core.internal;

import static org.eclipse.fennec.services.ServicesPackage.Literals.SERVICE_IMPLEMENTATION__REPLACES;
import static org.eclipse.fennec.services.ServicesPackage.Literals.SERVICE_INTERFACE__REPLACED_BY;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.ComponentDescription;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServiceRegistration;
import org.eclipse.fennec.services.ServicesFactory;

/**
 * What the broker hands out: copies, made while the lock is held.
 *
 * <p>A live object changes under whoever reads it, and a reference into
 * the registry would travel as an address in the broker's own snapshot
 * file. A copy holds only what the answer needs: of a provider the
 * implementations that were found, not the others it offers.
 *
 * <p>Nothing is resolved on the way. The type of a slot is a proxy on the
 * broker by design, and stays one.
 */
final class Detached {

	private final EcoreUtil.Copier copier = new EcoreUtil.Copier(false);

	private Detached() {
		// one copier per answer: see the static methods
	}

	/**
	 * References with their registration, provider, implementation and
	 * contracts; what several of them share is one object in the copy too.
	 */
	static List<ServiceReference> references(List<ServiceReference> live) {
		if (live.isEmpty()) {
			return List.of();
		}
		Detached answer = new Detached();
		List<ServiceReference> copies = new ArrayList<>(live.size());
		for (ServiceReference reference : live) {
			copies.add(answer.reference(reference));
		}
		answer.connect();
		return copies;
	}

	/** An implementation in a provider that has only this one, with its contracts. */
	static ServiceImplementation implementation(ServiceImplementation live) {
		Detached answer = new Detached();
		ServiceImplementation copy = answer.found(live);
		answer.connect();
		return copy;
	}

	/** A contract, with the one that replaces it. */
	static ServiceInterface contract(ServiceInterface live) {
		Detached answer = new Detached();
		ServiceInterface copy = answer.contractOf(live);
		if (BrokerState.unresolved(live, SERVICE_INTERFACE__REPLACED_BY) instanceof ServiceInterface successor
				&& !successor.eIsProxy()) {
			answer.contractOf(successor);
		}
		answer.connect();
		return copy;
	}

	/** A provider without its implementations; for a copier that copies one of them itself. */
	static ServiceProvider provider(ServiceProvider live, EcoreUtil.Copier copier) {
		ServiceProvider stub = ServicesFactory.eINSTANCE.createServiceProvider();
		for (EAttribute attribute : live.eClass().getEAllAttributes()) {
			if (live.eIsSet(attribute)) {
				stub.eSet(attribute, live.eGet(attribute));
			}
		}
		stub.getDescriptions().addAll(copier.copyAll(live.getDescriptions()));
		// References to the provider find the stub.
		copier.put(live, stub);
		return stub;
	}

	private ServiceReference reference(ServiceReference live) {
		ServiceReference copy = (ServiceReference) copier.copy(live);
		ServiceRegistration registration = live.getRegistration();
		if (registration == null || registration.getImplementation() == null) {
			return copy;
		}
		ServiceRegistration pair = ServicesFactory.eINSTANCE.createServiceRegistration();
		pair.setImplementation(found(registration.getImplementation()));
		pair.setProvider((ServiceProvider) copier.get(registration.getProvider()));
		pair.setPublishedBy(registration.getPublishedBy());
		pair.setDomain(registration.getDomain());
		if (registration.getPrincipal() != null) {
			pair.setPrincipal((Principal) copier.copy(registration.getPrincipal()));
		}
		copy.setRegistration(pair);
		return copy;
	}

	private ServiceImplementation found(ServiceImplementation live) {
		if (copier.get(live) instanceof ServiceImplementation known) {
			return known;
		}
		if (live.eContainer() instanceof ServiceProvider provider && !copier.containsKey(provider)) {
			provider(provider, copier);
		}
		ServiceImplementation copy = (ServiceImplementation) copier.copy(live);
		if (copier.get(live.eContainer()) instanceof ServiceProvider stub) {
			stub.getImplementations().add(copy);
		}
		live.getServiceInterfaces().forEach(this::contractOf);
		return copy;
	}

	private ServiceInterface contractOf(ServiceInterface live) {
		return copier.get(live) instanceof ServiceInterface known ? known : (ServiceInterface) copier.copy(live);
	}

	/**
	 * Connects the copies with each other. What points at something in the
	 * registry that is not part of the answer is left out; the types of
	 * slots stay, they are not the registry's.
	 */
	private void connect() {
		copier.copyReferences();
		copier.forEach((live, copy) -> {
			if (copy instanceof ServiceImplementation implementation
					&& isElsewhere(BrokerState.unresolved(live, SERVICE_IMPLEMENTATION__REPLACES))) {
				implementation.setReplaces(null);
			} else if (copy instanceof ServiceInterface contract
					&& isElsewhere(BrokerState.unresolved(live, SERVICE_INTERFACE__REPLACED_BY))) {
				contract.setReplacedBy(null);
			} else if (live instanceof ComponentDescription from && copy instanceof ComponentDescription to) {
				from.getServiceInterfaces().stream().filter(this::isElsewhere)
						.forEach(to.getServiceInterfaces()::remove);
			}
		});
	}

	private boolean isElsewhere(EObject target) {
		return target != null && !target.eIsProxy() && !copier.containsKey(target);
	}
}
