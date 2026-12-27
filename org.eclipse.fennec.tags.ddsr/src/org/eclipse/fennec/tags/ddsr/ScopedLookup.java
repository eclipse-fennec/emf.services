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

import java.lang.reflect.InvocationTargetException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.eclipse.fennec.services.LocalServiceRegistry;
import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.fingerprint.ServiceImplementationFingerprint;
import org.eclipse.fennec.services.invocation.ServiceMethods;
import org.eclipse.fennec.tags.service.TagService;

/**
 * The broker's lookup under one tag: the same answer the broker gives,
 * with what the tag does not cover taken out (#279). Served from a copy
 * of the broker's own {@code BrokerLookup} document, so a consumer reads
 * it exactly as it reads the broker.
 *
 * <p>Asked for one of the broker's consumer contracts, it answers the
 * facade's address under the same tag instead of the broker's: a consumer
 * that finds the broker's API through the facade stays in the facade.
 */
public final class ScopedLookup {

	private final Supplier<Object> broker;

	private final TagService tags;

	private final String tag;

	/** The references shown under this tag — shared with its events, which pass on what becomes of them. */
	private final Set<String> shown;

	ScopedLookup(Supplier<Object> broker, TagService tags, String tag, Set<String> shown) {
		this.broker = broker;
		this.tags = tags;
		this.tag = tag;
		this.shown = shown;
	}

	public LocalServiceRegistry getServiceReferences(String interfaceName, String filter, String flavors,
			String consumerId, String fingerprint) throws Throwable {
		LocalServiceRegistry answer = (LocalServiceRegistry) call(broker.get(), "getServiceReferences",
				interfaceName, filter, flavors, consumerId, fingerprint);
		if (answer == null) {
			return null;
		}
		Visibility visible = Visibility.under(tags, tag);
		Map<ServiceImplementation, Set<ServiceInterface>> contracts = new HashMap<>();
		for (ServiceProvider provider : answer.getProviders()) {
			for (ServiceImplementation implementation : provider.getImplementations()) {
				contracts.put(implementation, visible.contractsOf(implementation));
			}
		}
		// Which implementation a reference stands for is said by its im1,
		// so it is asked before anything is taken out.
		Map<ServiceReference, ServiceImplementation> shownHere = new LinkedHashMap<>();
		for (ServiceReference reference : answer.getReferences()) {
			ServiceImplementation implementation = implementationOf(reference);
			if (implementation != null && names(contracts.getOrDefault(implementation, Set.of())).contains(interfaceName)) {
				shownHere.put(reference, implementation);
				this.shown.add(reference.getId());
			}
		}
		answer.getReferences().retainAll(shownHere.keySet());
		for (ServiceProvider provider : answer.getProviders()) {
			provider.getImplementations().retainAll(shownHere.values());
		}
		answer.getProviders().removeIf(provider -> provider.getImplementations().isEmpty());
		// An implementation answers only for the contracts it is visible for
		// under this tag — card serves Payment and InstallmentPlan, and under
		// payment/terms/instant InstallmentPlan is not the tag's (#282). A
		// contract nothing references any more does not travel.
		shownHere.forEach((reference, implementation) -> {
			Set<ServiceInterface> kept = contracts.get(implementation);
			if (kept.size() < implementation.getServiceInterfaces().size()) {
				keep(implementation, kept);
				trim(reference, names(kept));
				// The consumer finds the implementation by its im1 again.
				setImplementationFingerprint(reference, ServiceImplementationFingerprint.fingerprint(implementation));
			}
		});
		if (Visibility.INFRASTRUCTURE.contains(interfaceName)) {
			for (ServiceProvider provider : answer.getProviders()) {
				for (ServiceImplementation implementation : provider.getImplementations()) {
					for (ServiceFlavor flavor : implementation.getFlavors()) {
						if (flavor instanceof RestFlavor rest) {
							rest.setBasePath(scoped(rest.getBasePath(), tag));
						}
					}
				}
			}
		}
		return answer;
	}

	/**
	 * The implementation a reference stands for. A provider with one is
	 * unambiguous; with several, two versions say, the im1 the broker put
	 * on the reference tells. {@code null} when nothing does: then it is
	 * not shown, because whether it may be cannot be said.
	 */
	private static ServiceImplementation implementationOf(ServiceReference reference) {
		List<ServiceImplementation> candidates = reference.getProvider() == null ? List.of()
				: reference.getProvider().getImplementations();
		if (candidates.size() == 1) {
			return candidates.get(0);
		}
		for (Property property : reference.getProperties()) {
			if (IMPLEMENTATION_FINGERPRINT.equals(property.getName()) && property instanceof StringProperty im1) {
				for (ServiceImplementation candidate : candidates) {
					if (ServiceImplementationFingerprint.fingerprint(candidate).equals(im1.getValue())) {
						return candidate;
					}
				}
			}
		}
		return null;
	}

	private static void setImplementationFingerprint(ServiceReference reference, String im1) {
		for (Property property : reference.getProperties()) {
			if (IMPLEMENTATION_FINGERPRINT.equals(property.getName()) && property instanceof StringProperty value) {
				value.setValue(im1);
			}
		}
	}

	static Set<String> names(Set<ServiceInterface> contracts) {
		return contracts.stream().map(ServiceInterface::getName).collect(Collectors.toSet());
	}

	/**
	 * Leaves an implementation the contracts it is visible for, and its
	 * flavors the operations of those: an operation of a contract that does
	 * not travel is a reference to nothing, and the document cannot be written.
	 */
	static void keep(ServiceImplementation implementation, Set<ServiceInterface> visible) {
		implementation.getServiceInterfaces().retainAll(visible);
		for (ServiceFlavor flavor : implementation.getFlavors()) {
			flavor.getOperationFlavors().removeIf(bound -> bound.getOperation() != null
					&& bound.getOperation().eContainer() instanceof ServiceInterface contract
					&& !visible.contains(contract));
		}
	}

	/**
	 * A reference names every contract of its implementation in a
	 * fingerprint property of its own, {@code ddsr.fingerprint.<contract>}
	 * (several contracts); the ones the tag does not cover go.
	 */
	static void trim(ServiceReference reference, Set<String> visible) {
		reference.getProperties().removeIf(property -> property.getName() != null
				&& property.getName().startsWith(FINGERPRINT_OF)
				&& !visible.contains(property.getName().substring(FINGERPRINT_OF.length())));
	}

	private static final String IMPLEMENTATION_FINGERPRINT = "ddsr.impl.fingerprint";

	private static final String FINGERPRINT_OF = "ddsr.fingerprint.";

	/**
	 * The facade's address of a broker contract: the tag goes before the
	 * contract's mount point, {@code /ddsr/rest/references} becomes
	 * {@code /ddsr/rest/scoped/<tag>/references}.
	 */
	static String scoped(String basePath, String tag) {
		if (basePath == null) {
			return null;
		}
		int mount = basePath.lastIndexOf('/');
		return mount < 0 ? basePath
				: basePath.substring(0, mount) + "/" + TagFacade.SCOPED + "/" + tag + basePath.substring(mount);
	}

	/** A method of the broker's contract adapter, by name and arity, as the dispatcher would call it. */
	static Object call(Object target, String operation, Object... arguments) throws Throwable {
		if (target == null) {
			throw new IllegalStateException("the broker's implementation of " + operation + " is not there");
		}
		try {
			return ServiceMethods.require(target, operation, arguments.length).invoke(target, arguments);
		} catch (InvocationTargetException failed) {
			throw failed.getCause();
		}
	}

}
