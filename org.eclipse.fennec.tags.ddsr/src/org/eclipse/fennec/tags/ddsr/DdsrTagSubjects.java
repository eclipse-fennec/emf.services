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

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.RemoteServiceRegistry;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.eclipse.fennec.services.common.BrokerProperties;
import org.eclipse.fennec.tags.service.TagSubjects;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;

/**
 * The services registry as a source of things to tag: contracts and
 * implementations.
 *
 * <ul>
 * <li>{@code contract} — every contract in the catalog, keyed by its
 * interface name (not its fingerprint, so a tag survives a change of the
 * contract), asking for the tags in {@code ServiceInterface.tags};</li>
 * <li>{@code implementation} — every live implementation, once per
 * contract it serves, keyed {@code <provider>/<contract>@<version>} with
 * the version of the implementation, with its properties and the tags in
 * {@code ServiceImplementation.tags}. {@code <provider>/<contract>} names
 * all its versions; it is also the key of an implementation that has no
 * version.</li>
 * </ul>
 *
 * <p>Read through the catalog contract only ({@code listCatalog}), so the
 * overlay can move to a node of its own and read the same over REST. An
 * implementation parked in the cold cache is not in the registry and is
 * not answered until a lookup brings it back.
 *
 * <p>It also hears the broker's registrations ({@link RegistrationEvents},
 * the in-process side of the {@code BrokerEvents} contract). A
 * {@code REGISTERED} event is a provider registering an implementation,
 * and that is when the implementation and the contracts it serves ask for
 * their tags (#276).
 */
@Component(service = TagSubjects.class)
public final class DdsrTagSubjects implements TagSubjects {

	private final RegistrationEvents registrations;

	public static final String CONTRACT = "contract";
	public static final String IMPLEMENTATION = "implementation";

	private final BrokerCatalog catalog;

	@Activate
	public DdsrTagSubjects(@Reference BrokerCatalog catalog, @Reference RegistrationEvents registrations) {
		this.catalog = catalog;
		this.registrations = registrations;
	}

	@Override
	public Set<String> kinds() {
		return Set.of(CONTRACT, IMPLEMENTATION);
	}

	@Override
	public Collection<Subject> subjects(String kind) {
		// A copy the broker made for this call: nothing changes under it.
		return read(kind, catalog.getRegistry());
	}

	private static Collection<Subject> read(String kind, RemoteServiceRegistry registry) {
		List<Subject> subjects = new ArrayList<>();
		if (registry == null) {
			return subjects;
		}
		if (CONTRACT.equals(kind)) {
			for (ServiceInterface contract : registry.getCatalog()) {
				if (contract.getName() != null) {
					subjects.add(subject(contract));
				}
			}
		} else if (IMPLEMENTATION.equals(kind)) {
			for (ServiceImplementation implementation : registry.getImplementations()) {
				subjects.addAll(subjects(implementation));
			}
		}
		return subjects;
	}

	/** A contract as something to tag. */
	static Subject subject(ServiceInterface contract) {
		return new Subject(CONTRACT, contract.getName(), Map.of(), contract.getTags());
	}

	/** An implementation as something to tag, once per contract it serves; empty when nobody provides it. */
	private static List<Subject> subjects(ServiceImplementation implementation) {
		List<Subject> subjects = new ArrayList<>();
		for (ServiceInterface contract : implementation.getServiceInterfaces()) {
			Subject subject = subject(implementation, contract);
			if (subject != null) {
				subjects.add(subject);
			}
		}
		return subjects;
	}

	/** An implementation as the provider of one contract; {@code null} when either has no name. */
	static Subject subject(ServiceImplementation implementation, ServiceInterface contract) {
		if (!(implementation.eContainer() instanceof ServiceProvider provider) || provider.getName() == null
				|| contract.getName() == null) {
			return null;
		}
		String family = keyOf(provider.getName(), contract.getName());
		String version = implementation.getVersion();
		return new Subject(IMPLEMENTATION, version == null || version.isBlank() ? family : family + "@" + version,
				family, propertiesOf(implementation, provider.getName()), implementation.getTags());
	}

	@Override
	public AutoCloseable onRegistered(Consumer<Collection<Subject>> registered) {
		return registrations.onRegistered(new RegistrationEvents.Listener() {

			@Override
			public void registered(List<ServiceProvider> providers) {
				registered.accept(asking(providers));
			}

			@Override
			public void missed() {
				RemoteServiceRegistry registry = catalog.getRegistry();
				List<Subject> all = new ArrayList<>(read(CONTRACT, registry));
				all.addAll(read(IMPLEMENTATION, registry));
				registered.accept(all);
			}
		});
	}

	/**
	 * Registrations: the implementations they carry ask for their tags,
	 * and so do the contracts these serve, as the catalog holds them.
	 */
	private Collection<Subject> asking(List<ServiceProvider> providers) {
		Map<String, ServiceInterface> served = new LinkedHashMap<>();
		List<Subject> asking = new ArrayList<>();
		for (ServiceProvider provider : providers) {
			for (ServiceImplementation implementation : provider.getImplementations()) {
				asking.addAll(subjects(implementation));
				for (ServiceInterface contract : implementation.getServiceInterfaces()) {
					if (contract.getName() != null) {
						served.putIfAbsent(contract.getName(), contract);
					}
				}
			}
		}
		Set<String> names = Set.copyOf(served.keySet());
		RemoteServiceRegistry registry = catalog.getRegistry();
		if (registry != null) {
			for (ServiceInterface entry : registry.getCatalog()) {
				if (entry.getName() != null && names.contains(entry.getName())) {
					asking.add(subject(entry));
					served.remove(entry.getName());
				}
			}
		}
		served.values().forEach(contract -> asking.add(subject(contract)));
		return asking;
	}

	/** How all versions of an implementation are named: provider and contract, joined by '/'. */
	public static String keyOf(String provider, String contract) {
		return provider + "/" + contract;
	}

	/** What a rule may filter on: the implementation's properties, and who provides it. */
	private static Map<String, Object> propertiesOf(ServiceImplementation implementation, String provider) {
		// A filter reads names without regard to case, so one name is one property here.
		Map<String, Object> properties = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		for (Property property : implementation.getProperties()) {
			Object value = valueOf(property);
			if (property.getName() != null && value != null && !BrokerProperties.isTheBrokers(property.getName())) {
				properties.put(property.getName(), value);
			}
		}
		// A property of the provider must not say who the provider is.
		properties.keySet().removeAll(List.of("ddsr.provider.name", "ddsr.implementation.name"));
		properties.put("ddsr.provider.name", provider);
		if (implementation.getName() != null) {
			properties.put("ddsr.implementation.name", implementation.getName());
		}
		return properties;
	}

	private static Object valueOf(EObject property) {
		EStructuralFeature value = property.eClass().getEStructuralFeature("value");
		return value == null ? null : property.eGet(value);
	}
}
