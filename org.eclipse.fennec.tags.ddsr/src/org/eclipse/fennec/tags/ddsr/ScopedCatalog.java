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

package org.eclipse.fennec.tags.ddsr;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import org.eclipse.emf.ecore.util.EcoreUtil.Copier;
import org.eclipse.fennec.services.RemoteServiceRegistry;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.broker.core.exception.CatalogEntryNotFound;
import org.eclipse.fennec.services.fingerprint.ServiceDescriptionFingerprint;
import org.eclipse.fennec.tags.service.TagService;

/**
 * The broker's catalog under one tag, read only (#279): the contracts the
 * tag covers, and those a covered implementation serves. Served from a
 * copy of the broker's {@code BrokerCatalog} document with its two reading
 * operations; changing the catalog is not a consumer's business and is
 * not offered here.
 */
public final class ScopedCatalog {

	private final Supplier<Object> broker;

	private final TagService tags;

	private final String tag;

	ScopedCatalog(Supplier<Object> broker, TagService tags, String tag) {
		this.broker = broker;
		this.tags = tags;
		this.tag = tag;
	}

	public RemoteServiceRegistry listCatalog() throws Throwable {
		RemoteServiceRegistry live = (RemoteServiceRegistry) ScopedLookup.call(broker.get(), "listCatalog");
		// The providers are roots of their own beside the registry, not in
		// it: one copier for both, so the copy points at copies only and
		// travels as the broker's answer does, providers as sibling roots.
		Copier copier = new Copier();
		RemoteServiceRegistry copy = (RemoteServiceRegistry) copier.copy(live);
		copier.copyAll(live.getProviders());
		copier.copyReferences();
		Visibility visible = Visibility.under(tags, tag);
		// An implementation shows only the contracts it is visible for here:
		// card serves Payment and InstallmentPlan, and under
		// payment/terms/instant only its Payment is the tag's business (a
		// case the access checklist found, #282).
		Set<ServiceImplementation> all = new LinkedHashSet<>(copy.getImplementations());
		copy.getProviders().forEach(provider -> all.addAll(provider.getImplementations()));
		Set<ServiceImplementation> hidden = new HashSet<>();
		Set<ServiceInterface> served = new HashSet<>();
		for (ServiceImplementation implementation : all) {
			Set<ServiceInterface> contracts = visible.contractsOf(implementation);
			ScopedLookup.keep(implementation, contracts);
			served.addAll(contracts);
			if (contracts.isEmpty()) {
				hidden.add(implementation);
			}
		}
		copy.getImplementations().removeAll(hidden);
		copy.getProviders().forEach(provider -> provider.getImplementations().removeAll(hidden));
		copy.getProviders().removeIf(provider -> provider.getImplementations().isEmpty());
		// A successor names what it replaces; a version that is not shown is
		// not in this document, and a reference to it could not be written.
		for (ServiceImplementation implementation : all) {
			if (hidden.contains(implementation.getReplaces())) {
				implementation.setReplaces(null);
			}
		}
		copy.getCatalog().removeIf(contract -> !visible.contract(contract) && !served.contains(contract));
		return copy;
	}

	/**
	 * One contract. Of several versions the one asked for has to be shown
	 * here, not just one of the same name; asked for by name only, a
	 * version that is shown answers.
	 */
	public ServiceInterface getCatalogEntry(String name, String fingerprint) throws Throwable {
		Set<String> shown = new LinkedHashSet<>();
		for (ServiceInterface contract : listCatalog().getCatalog()) {
			if (contract.getName() != null && contract.getName().equals(name)) {
				shown.add(ServiceDescriptionFingerprint.fingerprint(contract));
			}
		}
		if (!shown.isEmpty()) {
			ServiceInterface entry = entry(name, fingerprint);
			if (entry != null && shown.contains(ServiceDescriptionFingerprint.fingerprint(entry))) {
				return entry;
			}
			if (fingerprint == null || fingerprint.isBlank()) {
				return entry(name, List.copyOf(shown).get(shown.size() - 1));
			}
		}
		throw new CatalogEntryNotFound("no catalog entry named '" + name + "' under '" + tag + "'");
	}

	private ServiceInterface entry(String name, String fingerprint) throws Throwable {
		return (ServiceInterface) ScopedLookup.call(broker.get(), "getCatalogEntry", name, fingerprint);
	}
}
