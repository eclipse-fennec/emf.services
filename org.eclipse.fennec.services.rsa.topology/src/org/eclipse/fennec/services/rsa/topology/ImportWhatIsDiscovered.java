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

package org.eclipse.fennec.services.rsa.topology;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Logger;

import org.eclipse.fennec.services.rsa.upkeep.Attempts;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.remoteserviceadmin.EndpointDescription;
import org.osgi.service.remoteserviceadmin.EndpointEvent;
import org.osgi.service.remoteserviceadmin.EndpointEventListener;
import org.osgi.service.remoteserviceadmin.RemoteServiceAdmin;

/**
 * Imports what a discovery reports.
 *
 * <p>The other importer here waits for someone to ask: it watches the
 * filters local bundles listen with and then goes looking. This one
 * works the other way round — a discovery says an endpoint exists, and a
 * promiscuous topology manager imports it whether or not anyone has
 * asked yet. That is what makes an endpoint described in a bundle's
 * header (122.6.2) or announced by another framework turn into a
 * service here.
 *
 * <p>Registered with a scope that matches every endpoint: which of them
 * are worth importing is the admin's judgement — it refuses the ones
 * whose configuration type nobody here speaks — not a filter's.
 */
@Component(service = EndpointEventListener.class, immediate = true, configurationPid = TopologyPolicy.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE,
		property = EndpointEventListener.ENDPOINT_LISTENER_SCOPE + "=(endpoint.id=*)")
public class ImportWhatIsDiscovered implements EndpointEventListener {

	private static final Logger LOG = Logger.getLogger(ImportWhatIsDiscovered.class.getName());

	/**
	 * Every admin in the framework.
	 *
	 * <p>There is one per configuration type, and they come and go with
	 * the transports they are for — so this is a whiteboard, not a
	 * setting: dynamic, multiple, and bound through methods so the
	 * arrival of one is something this component is told about rather
	 * than something it reads out of a field by luck.
	 */
	@Reference(name = "admins", cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC)
	void addAdmin(RemoteServiceAdmin admin) {
		admins.add(admin);
		// An endpoint that arrived before any admin did is not gone, it is
		// waiting. Discovery reports an endpoint once; if nobody could take
		// it then, nobody ever hears of it again unless we come back to it.
		imports.adminsChanged();
	}

	void removeAdmin(RemoteServiceAdmin admin) {
		admins.remove(admin);
		// Its imports went with it; another admin may take the endpoints.
		imports.adminsChanged();
	}

	private final List<RemoteServiceAdmin> admins = new CopyOnWriteArrayList<>();

	private final Imports imports = new Imports(admins, Attempts.Pace.DEFAULT);

	/** What discoveries report at the moment, by the endpoint's id, whether or not it is imported. */
	private final Map<String, EndpointDescription> known = new ConcurrentHashMap<>();

	private volatile boolean manual;

	private volatile ImportableInterfaces importable = ImportableInterfaces.ALL;

	@Activate
	void activate(TopologyPolicy policy) {
		apply(policy);
	}

	/** A configuration update is taken, not died of (#107). */
	@Modified
	void modified(TopologyPolicy policy) {
		apply(policy);
	}

	private void apply(TopologyPolicy policy) {
		manual = TopologyPolicy.MANUAL.equals(policy.import_policy());
		importable = ImportableInterfaces.of(policy.import_interfaces());
		LOG.info("[DDSR] discovered endpoints are imported: " + !manual
				+ (manual || importable.unlimited() ? "" : ", of " + importable.stated()));
		known.values().stream().filter(endpoint -> !allowed(endpoint))
				.forEach(endpoint -> imports.drop(endpoint.getId()));
		if (!manual) {
			// Reported once, and not again because the policy changed.
			known.values().stream().filter(this::allowed).forEach(imports::want);
		}
	}

	/** Every interface of it: the proxy is registered under all of them. */
	private boolean allowed(EndpointDescription endpoint) {
		return endpoint.getInterfaces().stream().allMatch(importable::allows);
	}

	@Override
	public void endpointChanged(EndpointEvent event, String matchedFilter) {
		EndpointDescription endpoint = event.getEndpoint();
		switch (event.getType()) {
		// Modified: the endpoint says something new about itself. The import
		// is told, which gives the proxy new properties without taking the
		// service away from whoever is using it.
		case EndpointEvent.ADDED, EndpointEvent.MODIFIED -> add(endpoint);
		case EndpointEvent.REMOVED, EndpointEvent.MODIFIED_ENDMATCH -> {
			known.remove(endpoint.getId());
			imports.drop(endpoint.getId());
		}
		default -> LOG.fine(() -> "[DDSR] endpoint event " + event.getType() + " needs no import");
		}
	}

	private void add(EndpointDescription endpoint) {
		String id = endpoint.getId();
		if (!endpoint.getInterfaces().stream().allMatch(RemoteInterfaces::mayBeRemote)) {
			LOG.info("[DDSR] not importing the discovered endpoint " + id + ": " + endpoint.getInterfaces()
					+ " belongs to this framework");
			return;
		}
		known.put(id, endpoint);
		if (!allowed(endpoint)) {
			LOG.info("[DDSR] not importing the discovered endpoint " + id + ": import.interfaces does not name all of "
					+ endpoint.getInterfaces());
			// A modified endpoint may have been imported under other interfaces.
			imports.drop(id);
			return;
		}
		if (!manual) {
			imports.want(endpoint);
			if (!allowed(endpoint)) {
				// The list changed in between, and the change may have looked before.
				imports.drop(id);
			}
		}
	}

	@Deactivate
	void deactivate() {
		known.clear();
		imports.close();
	}
}
