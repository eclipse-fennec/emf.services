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

package org.eclipse.fennec.services.rsa.registry.internal;

import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.emf.osgi.eobject.registry.EObjectProvider;
import org.eclipse.fennec.emf.osgi.eobject.registry.EObjectRegistryWriter;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.rsa.registry.ServiceModelCapability;
import org.eclipse.fennec.services.rsa.upkeep.InOrder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.wiring.BundleCapability;
import org.osgi.framework.wiring.BundleWiring;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.util.tracker.BundleTracker;
import org.osgi.util.tracker.BundleTrackerCustomizer;

/**
 * The models that bundles bring with them.
 *
 * <p>A provider that wrote its own contract ships the document and says
 * so with a capability. Nothing else is asked of it: no configuration
 * naming the file, no component to register it, no code at all. The
 * bundle is the only place that knows where its model is, so it is the
 * one that says.
 *
 * <p>Bundles come and go, so this keeps watching after the initial load
 * — a provider installed later is no different from one installed at
 * start, and pretending otherwise would make deployment order matter.
 */
@Component(service = EObjectProvider.class, property = "emf.eobject.provider.name=ddsr.bundle.models")
public class BundleServiceModels implements EObjectProvider, BundleTrackerCustomizer<List<String>> {

	private static final Logger LOG = Logger.getLogger(BundleServiceModels.class.getName());

	/** What this provider calls itself when it writes into the registry. */
	static final String SOURCE = "bundle";

	@Reference(target = "(emf.name=services)")
	private ComponentServiceObjects<ResourceSet> resourceSets;

	private BundleContext context;
	private volatile EObjectRegistryWriter writer;
	private BundleTracker<List<String>> tracker;

	@Activate
	void activate(BundleContext context) {
		this.context = context;
	}

	@Deactivate
	void deactivate() {
		if (tracker != null) {
			tracker.close();
			tracker = null;
		}
	}

	@Override
	public CompletableFuture<Void> load(EObjectRegistryWriter writer) {
		this.writer = writer;
		// The tracker reports every bundle that is already there before
		// it returns, so the load is complete when it opens.
		tracker = new BundleTracker<>(context, Bundle.ACTIVE | Bundle.RESOLVED | Bundle.STARTING, this);
		tracker.open();
		return CompletableFuture.completedFuture(null);
	}

	/** @return the names of the contracts read, which is what has to go when the bundle goes */
	@Override
	public List<String> addingBundle(Bundle bundle, BundleEvent event) {
		List<String> names = new ArrayList<>();
		for (BundleCapability capability : capabilities(bundle)) {
			read(bundle, capability).ifPresent(names::add);
		}
		return names.isEmpty() ? null : names;
	}

	@Override
	public void modifiedBundle(Bundle bundle, BundleEvent event, List<String> names) {
		// Nothing to do: a model is what the bundle contains, and that
		// does not change while it is installed.
	}

	@Override
	public void removedBundle(Bundle bundle, BundleEvent event, List<String> names) {
		// Not read again from the bundle: once uninstalled it has nothing
		// left to say.
		for (String name : names) {
			synchronized (news) {
				Map<Bundle, Brought> bringers = brought.getOrDefault(name, Map.of());
				bringers.remove(bundle);
				if (bringers.isEmpty()) {
					brought.remove(name);
					news.add(() -> writer.remove(SOURCE, name));
				} else {
					// Another bundle brings a contract of this name too.
					put(name, bringers.values().iterator().next());
				}
			}
			news.run();
			LOG.fine(() -> "[DDSR] " + name + " left with " + bundle.getSymbolicName());
		}
	}

	private record Brought(ServiceInterface contract, Map<String, Object> origin) {
	}

	/** Who brings a contract of which name, in the order they came. Guarded by {@link #news}. */
	private final Map<String, Map<Bundle, Brought>> brought = new HashMap<>();

	/** The registry tells its listeners about every change, so it is not called under a lock. */
	private final InOrder news = new InOrder();

	private void put(String name, Brought one) {
		news.add(() -> writer.put(SOURCE, name, one.contract(), one.origin()));
	}

	private Iterable<BundleCapability> capabilities(Bundle bundle) {
		BundleWiring wiring = bundle.adapt(BundleWiring.class);
		return wiring == null ? List.of() : wiring.getCapabilities(ServiceModelCapability.NAMESPACE);
	}

	private static String name(BundleCapability capability) {
		Object stated = capability.getAttributes().get(ServiceModelCapability.NAMESPACE);
		return stated == null ? null : stated.toString();
	}

	/** @return the contract's name, if the bundle actually yielded one */
	private Optional<String> read(Bundle bundle, BundleCapability capability) {
		String name = name(capability);
		Object path = capability.getAttributes().get(ServiceModelCapability.PATH);
		if (name == null || path == null) {
			LOG.warning("[DDSR] " + bundle.getSymbolicName() + " declares a service model without "
					+ (name == null ? "a name" : "a path") + " — ignored");
			return Optional.empty();
		}
		URL entry = bundle.getEntry(path.toString());
		if (entry == null) {
			LOG.warning("[DDSR] " + bundle.getSymbolicName() + " points at " + path + ", which it does not contain");
			return Optional.empty();
		}

		ResourceSet resourceSet = resourceSets.getService();
		try {
			Resource document = resourceSet.getResource(
					URI.createURI(entry.toString()), true);
			for (EObject root : document.getContents()) {
				if (root instanceof ServiceInterface contract && name.equals(contract.getName())) {
					synchronized (news) {
						Brought one = new Brought(contract,
								Map.of("bundle", bundle.getSymbolicName(), "path", path.toString()));
						brought.computeIfAbsent(name, first -> new LinkedHashMap<>()).put(bundle, one);
						put(name, one);
					}
					news.run();
					LOG.info("[DDSR] " + name + " read from " + bundle.getSymbolicName() + "/" + path);
					return Optional.of(name);
				}
			}
			LOG.warning("[DDSR] " + bundle.getSymbolicName() + "/" + path
					+ " holds no ServiceInterface named " + name);
			return Optional.empty();
		} catch (RuntimeException unreadable) {
			LOG.log(Level.WARNING, "[DDSR] could not read " + bundle.getSymbolicName() + "/" + path, unreadable);
			return Optional.empty();
		} finally {
			resourceSets.ungetService(resourceSet);
		}
	}
}
