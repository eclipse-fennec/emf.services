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

package org.eclipse.fennec.services.rsa.discovery.local;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.rsa.discovery.EndpointListeners;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.remoteserviceadmin.EndpointDescription;
import org.osgi.service.remoteserviceadmin.EndpointEventListener;
import org.osgi.service.remoteserviceadmin.EndpointListener;
import org.osgi.util.tracker.BundleTracker;
import org.osgi.util.tracker.BundleTrackerCustomizer;

/**
 * Endpoints a bundle brings with it.
 *
 * <p>122.6.2 lets a bundle carry the descriptions of endpoints it knows
 * about, as XML files named by its {@code Remote-Service} header. That
 * is discovery without a network: the answer was written down before the
 * question was asked, which is exactly what a closed deployment, a test
 * fixture or a fixed gateway wants.
 *
 * <p>This is an extender and says so in its manifest. What it does is
 * the same as any other discovery: tell the endpoint listeners here, and
 * tell them again when the bundle goes.
 */
@SuppressWarnings("deprecation")
@Component(service = {}, immediate = true)
public class LocalDiscoveryExtender implements BundleTrackerCustomizer<List<EndpointDescription>> {

	/** The header that names the description files. */
	static final String REMOTE_SERVICE_HEADER = "Remote-Service";

	private static final Logger LOG = Logger.getLogger(LocalDiscoveryExtender.class.getName());

	/** The listeners here, and what the bundles told us. */
	private final EndpointListeners listeners = new EndpointListeners();

	private BundleTracker<List<EndpointDescription>> tracker;

	// Method injection with the properties: the scope a listener asked
	// for is half the news, and it changes as listeners come and go.
	@Reference(cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC)
	void addEventListener(EndpointEventListener listener, Map<String, Object> properties) {
		listeners.add(listener, properties);
	}

	void updatedEventListener(EndpointEventListener listener, Map<String, Object> properties) {
		listeners.update(listener, properties);
	}

	void removeEventListener(EndpointEventListener listener) {
		listeners.remove(listener);
	}

	@Reference(cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC)
	void addLegacyListener(EndpointListener listener, Map<String, Object> properties) {
		listeners.add(listener, properties);
	}

	void updatedLegacyListener(EndpointListener listener, Map<String, Object> properties) {
		listeners.update(listener, properties);
	}

	void removeLegacyListener(EndpointListener listener) {
		listeners.remove(listener);
	}

	@Activate
	void activate(BundleContext bundleContext) {
		// Active bundles only: a description is a claim that something is
		// reachable, and a bundle that has not started is not making it.
		tracker = new BundleTracker<>(bundleContext, Bundle.ACTIVE, this);
		tracker.open();
		LOG.info("[DDSR] local discovery ready — reading " + REMOTE_SERVICE_HEADER + " headers");
	}

	@Deactivate
	void deactivate() {
		if (tracker != null) {
			tracker.close();
			tracker = null;
		}
	}

	@Override
	public List<EndpointDescription> addingBundle(Bundle bundle, BundleEvent event) {
		String header = bundle.getHeaders().get(REMOTE_SERVICE_HEADER);
		if (header == null || header.isBlank()) {
			return null;
		}
		List<EndpointDescription> endpoints = new ArrayList<>();
		for (URL document : documentsOf(bundle, header)) {
			try (InputStream in = document.openStream()) {
				endpoints.addAll(EndpointDescriptions.read(in));
			} catch (IOException | RuntimeException unreadable) {
				// One unreadable file must not hide the others, and the
				// bundle that carries it has to be named.
				LOG.log(Level.WARNING, "[DDSR] " + bundle.getSymbolicName() + " carries an endpoint description "
						+ "that cannot be read: " + document, unreadable);
			}
		}
		if (endpoints.isEmpty()) {
			return null;
		}
		LOG.info("[DDSR] " + bundle.getSymbolicName() + " describes " + endpoints.size() + " endpoint(s)");
		for (int i = 0; i < endpoints.size(); i++) {
			listeners.put(keyOf(bundle, i), endpoints.get(i));
		}
		return endpoints;
	}

	@Override
	public void modifiedBundle(Bundle bundle, BundleEvent event, List<EndpointDescription> endpoints) {
		// The header cannot change without the bundle being updated, and
		// an update takes it out of ACTIVE first — so there is nothing to
		// do here that removedBundle and addingBundle do not already do.
	}

	@Override
	public void removedBundle(Bundle bundle, BundleEvent event, List<EndpointDescription> endpoints) {
		for (int i = 0; i < endpoints.size(); i++) {
			listeners.drop(keyOf(bundle, i));
		}
		LOG.info("[DDSR] " + bundle.getSymbolicName() + " went, and with it " + endpoints.size() + " endpoint(s)");
	}

	private static String keyOf(Bundle bundle, int index) {
		return bundle.getBundleId() + "/" + index;
	}

	/**
	 * The files a {@code Remote-Service} header names, in the bundle and in
	 * its fragments. An entry is a file, whose name may have wildcards, or a
	 * directory; a directory means every XML file directly in it, which is
	 * what the specification says and what lets a bundle add one without
	 * touching its manifest.
	 */
	static List<URL> documentsOf(Bundle bundle, String header) {
		List<URL> documents = new ArrayList<>();
		for (String entry : header.split(",")) {
			String path = entry.split(";", 2)[0].trim();
			if (path.isEmpty()) {
				continue;
			}
			int slash = path.lastIndexOf('/');
			String directory = slash < 0 ? "/" : path.substring(0, slash + 1);
			String file = path.substring(slash + 1);
			Enumeration<URL> found = bundle.findEntries(directory, file.isEmpty() ? "*.xml" : file, false);
			if (found == null) {
				LOG.warning("[DDSR] " + bundle.getSymbolicName() + " names " + path + " in its "
						+ REMOTE_SERVICE_HEADER + " header, and there is no such entry");
				continue;
			}
			while (found.hasMoreElements()) {
				documents.add(found.nextElement());
			}
		}
		return documents;
	}
}
