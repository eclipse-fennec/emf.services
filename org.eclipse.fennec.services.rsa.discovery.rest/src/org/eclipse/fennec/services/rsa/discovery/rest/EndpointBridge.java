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

package org.eclipse.fennec.services.rsa.discovery.rest;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.eclipse.fennec.services.client.DdsrClient;
import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.common.FennecNode;
import org.eclipse.fennec.services.rsa.discovery.Announcements;
import org.eclipse.fennec.services.rsa.discovery.BrokerWatch;
import org.eclipse.fennec.services.rsa.discovery.EndpointListeners;
import org.eclipse.fennec.services.rsa.spi.OsgiProperties;
import org.eclipse.fennec.services.rsa.spi.ServiceDiscovery.DiscoveryListener;
import org.eclipse.fennec.services.rsa.upkeep.Attempts;
import org.eclipse.fennec.services.rsa.upkeep.Upkeep;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.service.component.ComponentConstants;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.remoteserviceadmin.EndpointDescription;
import org.osgi.service.remoteserviceadmin.EndpointEvent;
import org.osgi.service.remoteserviceadmin.EndpointEventListener;
import org.osgi.service.remoteserviceadmin.EndpointListener;
import org.osgi.service.remoteserviceadmin.RemoteConstants;

/**
 * Carries endpoint descriptions between frameworks — any of them, not
 * only ours.
 *
 * <p>{@link org.eclipse.fennec.services.rsa.spi.ServiceDiscovery} announces
 * what this implementation exported: a contract and an implementation,
 * the model all the way. A topology manager, however, may hand a
 * discovery an {@link EndpointDescription} that came from anywhere —
 * another vendor's admin, a description read from a bundle's header, one
 * a test wrote by hand. It is a flat map of properties and nothing else,
 * and 122.6 says a discovery has to carry it all the same.
 *
 * <p>So it travels as what it is: one well-known contract,
 * {@code osgi.rsa.endpoint}, whose implementations are endpoints, and
 * whose properties are the description. The registry's lifecycle carries
 * it for free — publish, withdraw, events, heartbeat, the loss of a
 * framework — and a consumer in another language sees these endpoints in
 * the same catalog as everything else.
 *
 * <p>Both directions run through here, which is why the loop has to be
 * cut somewhere: <strong>only endpoints of this framework are
 * published</strong>. One that arrives over the wire is delivered to the
 * listeners here and never announced again, whoever hands it back.
 */
@SuppressWarnings("deprecation")
@Component(service = { EndpointEventListener.class, EndpointListener.class }, immediate = true,
		configurationPid = RestDiscoveryProvider.PID, configurationPolicy = ConfigurationPolicy.REQUIRE,
		property = EndpointEventListener.ENDPOINT_LISTENER_SCOPE + "=(endpoint.id=*)")
public class EndpointBridge implements EndpointEventListener, EndpointListener {

	/**
	 * The contract every foreign endpoint is an implementation of. It has
	 * no operations: what a caller needs to reach the service is in the
	 * description, said the way whoever exported it says it — this
	 * registry is carrying the description, not promising to call it.
	 */
	public static final String ENDPOINT_CONTRACT = "osgi.rsa.endpoint";

	private static final String ENDPOINT_CONTRACT_VERSION = "1.0.0";

	private static final Logger LOG = Logger.getLogger(EndpointBridge.class.getName());

	/** How long shutdown may spend taking announcements back. */
	private static final long WITHDRAW_BUDGET_MILLIS = 2_000;

	@Reference(name = "client")
	private DdsrClient client;

	@Reference(name = "catalog", target = "(ddsr.broker.transport=rest)")
	private BrokerCatalog catalog;

	@Reference(target = "(emf.name=services)")
	private ComponentServiceObjects<ResourceSet> resourceSets;

	private volatile String brokerUrl;

	/** The listeners here, and what arrived over the wire, by the registry's reference id. */
	private final EndpointListeners listeners = new EndpointListeners();

	/** What this framework announces, by endpoint id. */
	private final Upkeep<EndpointDescription, Announcements.Announced> announcements = new Upkeep<>(new Announcing(),
			Attempts.Pace.DEFAULT);

	private String frameworkUuid;

	/** The node this bridge is part of, {@code null} for the unnamed one. */
	private final String node;

	private BrokerWatch watch;

	/** Its own properties are needed before the first listener is bound. */
	@Activate
	public EndpointBridge(Map<String, Object> properties) {
		this.node = FennecNode.of(properties);
	}

	/**
	 * Every listener but bridges. This one is registered as a listener itself,
	 * to be handed endpoints; delivering to itself would be a loop with no end,
	 * and only finding itself is one already, which the component runtime
	 * reports as a circular reference.
	 */
	private static final String NO_BRIDGE = "(!(" + ComponentConstants.COMPONENT_NAME
			+ "=org.eclipse.fennec.services.rsa.discovery.rest.EndpointBridge))";

	// Method injection, and the properties with it: a listener is only
	// half the news — the scope it asked for is the other half, and it
	// changes as listeners come and go (#113).
	@Reference(cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC, target = NO_BRIDGE)
	void addEventListener(EndpointEventListener listener, Map<String, Object> properties) {
		if (someoneElse(properties)) {
			listeners.add(listener, properties);
		}
	}

	void updatedEventListener(EndpointEventListener listener, Map<String, Object> properties) {
		listeners.update(listener, properties);
	}

	void removeEventListener(EndpointEventListener listener) {
		listeners.remove(listener);
	}

	@Reference(cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC, target = NO_BRIDGE)
	void addLegacyListener(EndpointListener listener, Map<String, Object> properties) {
		if (someoneElse(properties)) {
			listeners.add(listener, properties);
		}
	}

	void updatedLegacyListener(EndpointListener listener, Map<String, Object> properties) {
		listeners.update(listener, properties);
	}

	void removeLegacyListener(EndpointListener listener) {
		listeners.remove(listener);
	}

	/**
	 * Whether these properties belong to a listener this bridge serves: not to a
	 * part of another node of this framework (#397): that node asks the
	 * registry itself, and would import everything a second time.
	 */
	boolean someoneElse(Map<String, Object> properties) {
		String theirs = FennecNode.of(properties);
		boolean isPartOfANode = theirs != null || String.valueOf(properties.get(ComponentConstants.COMPONENT_NAME))
				.startsWith("org.eclipse.fennec.services.rsa.");
		return !isPartOfANode || Objects.equals(theirs, node);
	}

	@Activate
	void activate(BundleContext bundleContext, RestDiscoveryProvider.Config config) {
		this.brokerUrl = config.broker_url();
		this.frameworkUuid = bundleContext.getProperty(Constants.FRAMEWORK_UUID);

		// A broker that is not there yet is waited for: this component
		// comes up without it.
		watch = BrokerWatch.open(client, ENDPOINT_CONTRACT, new Arrivals());
		LOG.info("[DDSR] endpoint bridge ready — carrying foreign endpoints as " + ENDPOINT_CONTRACT);
	}

	/** The broker moved; the next announcement goes to the new one (#107). */
	@Modified
	void modified(RestDiscoveryProvider.Config config) {
		this.brokerUrl = config.broker_url();
	}

	/**
	 * Take the announcements back — but never at the price of the
	 * framework's shutdown.
	 *
	 * <p>Withdrawing is an HTTP call, and on the way down the broker may
	 * be slow, unreachable, or behind a transport that is already
	 * closing. A component that blocks there blocks
	 * {@code Framework.stop()}, and a framework that does not stop is a
	 * worse failure than a registration that lingers — the broker's
	 * liveness supervision retires what we could not withdraw within two
	 * missed heartbeats.
	 *
	 * <p>So a daemon thread does the work and we wait a bounded time for
	 * it: the same shape {@code RestEventSource.close()} uses for the
	 * event stream, for the same reason.
	 */
	@Deactivate
	void deactivate() {
		close(watch);
		watch = null;
		// Whoever imported what this bridge found has to look elsewhere.
		listeners.clear();
		int open = announcements.held().size();
		Thread withdrawals = new Thread(announcements::close, "ddsr-endpoint-withdrawals");
		withdrawals.setDaemon(true);
		withdrawals.start();
		try {
			withdrawals.join(WITHDRAW_BUDGET_MILLIS);
			if (open > 0 && withdrawals.isAlive()) {
				LOG.warning("[DDSR] " + open + " endpoint(s) could not be withdrawn within "
						+ WITHDRAW_BUDGET_MILLIS + " ms — the broker will retire them by heartbeat");
			}
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
	}

	// ---------------------------------------------------------------- in

	@Override
	public void endpointChanged(EndpointEvent event, String matchedFilter) {
		EndpointDescription endpoint = event.getEndpoint();
		switch (event.getType()) {
		case EndpointEvent.ADDED, EndpointEvent.MODIFIED -> announce(endpoint);
		case EndpointEvent.REMOVED, EndpointEvent.MODIFIED_ENDMATCH -> announcements.drop(endpoint.getId());
		default -> LOG.fine(() -> "[DDSR] endpoint event " + event.getType() + " is not one we carry");
		}
	}

	@Override
	public void endpointAdded(EndpointDescription endpoint, String matchedFilter) {
		announce(endpoint);
	}

	@Override
	public void endpointRemoved(EndpointDescription endpoint, String matchedFilter) {
		announcements.drop(endpoint.getId());
	}

	/**
	 * Tell the world about an endpoint of this framework.
	 *
	 * <p>Only of this framework: an endpoint that arrived over the wire
	 * and is handed back to us is already known everywhere, and
	 * announcing it again would make every framework echo every other.
	 */
	private void announce(EndpointDescription endpoint) {
		if (!ours(endpoint)) {
			LOG.fine(() -> "[DDSR] not announcing " + endpoint.getId() + ": it belongs to framework "
					+ endpoint.getFrameworkUUID());
			return;
		}
		announcements.want(endpoint.getId(), endpoint);
	}

	/** Keeps the broker saying what this framework says. */
	private final class Announcing implements Upkeep.Work<EndpointDescription, Announcements.Announced> {

		@Override
		public Announcements.Announced open(String id, EndpointDescription endpoint) {
			ServiceInterface contract = endpointContract();
			Diagnostic added = catalog.addCatalogEntry(contract, frameworkUuid);
			if (added.getSeverity() == DiagnosticSeverity.ERROR) {
				throw new DdsrException(added);
			}

			ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
			implementation.setName("endpoint-" + id);
			implementation.setVersion(ENDPOINT_CONTRACT_VERSION);
			implementation.setImplementationId(frameworkUuid + ":" + id);
			implementation.getServiceInterfaces().add(contract);
			implementation.getProperties().addAll(said(endpoint));

			Announcements.Announced announced = Announcements.publish(client, resourceSets, brokerUrl, contract,
					implementation, "rsa-endpoints-" + frameworkUuid);
			LOG.info("[DDSR] announced foreign-format endpoint " + id + " " + endpoint.getInterfaces());
			return announced;
		}

		/**
		 * A modification has to reach the other side as one: withdrawing and
		 * announcing again would tell every consumer the endpoint went away
		 * and a new one arrived, and a listener waiting for a change would
		 * wait forever. The registry modifies in place when the identity is
		 * unchanged.
		 */
		@Override
		public boolean update(String id, Announcements.Announced announced, EndpointDescription endpoint) {
			ServiceImplementation published = announced.implementation();
			published.getProperties().clear();
			published.getProperties().addAll(said(endpoint));
			announced.update();
			LOG.info("[DDSR] modified endpoint " + id);
			return true;
		}

		@Override
		public void close(String id, Announcements.Announced announced) {
			announced.close();
			LOG.info("[DDSR] withdrew endpoint " + id);
		}

		@Override
		public boolean same(EndpointDescription one, EndpointDescription other) {
			return OsgiProperties.same(one.getProperties(), other.getProperties());
		}

		@Override
		public String describe(String id) {
			return "announcing endpoint " + id;
		}
	}

	/** The whole description, but for what is private to the framework it comes from. */
	private static List<Property> said(EndpointDescription endpoint) {
		return OsgiProperties.toModel(endpoint.getProperties()).stream()
				.filter(property -> !property.getName().startsWith("."))
				.toList();
	}

	private boolean ours(EndpointDescription endpoint) {
		return frameworkUuid != null && frameworkUuid.equals(endpoint.getFrameworkUUID());
	}

	/** The contract foreign endpoints are implementations of. */
	private static ServiceInterface endpointContract() {
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		contract.setName(ENDPOINT_CONTRACT);
		contract.setVersion(ENDPOINT_CONTRACT_VERSION);
		return contract;
	}

	// --------------------------------------------------------------- out

	/** Our own come back to us through the registry; the framework they belong to already knows. */
	private final class Arrivals implements DiscoveryListener {

		@Override
		public void appeared(String referenceId, ServiceImplementation implementation) {
			EndpointDescription endpoint = endpointOf(implementation);
			if (endpoint == null || ours(endpoint)) {
				listeners.drop(referenceId);
			} else {
				listeners.put(referenceId, endpoint);
			}
		}

		@Override
		public void changed(String referenceId, ServiceImplementation implementation) {
			appeared(referenceId, implementation);
		}

		@Override
		public void gone(String referenceId) {
			listeners.drop(referenceId);
		}
	}

	/** An endpoint description, as the registry carried it. */
	private static EndpointDescription endpointOf(ServiceImplementation implementation) {
		Map<String, Object> properties = OsgiProperties.toOsgi(implementation.getProperties());
		if (!properties.containsKey(RemoteConstants.ENDPOINT_ID)) {
			return null;
		}
		try {
			return new EndpointDescription(properties);
		} catch (IllegalArgumentException incomplete) {
			// Someone published something under our contract that is not
			// an endpoint description. Say so once and move on.
			LOG.log(Level.WARNING, "[DDSR] " + implementation.getImplementationId()
					+ " is not a usable endpoint description", incomplete);
			return null;
		}
	}

	private static void close(AutoCloseable closeable) {
		if (closeable == null) {
			return;
		}
		try {
			closeable.close();
		} catch (Exception failure) {
			LOG.log(Level.WARNING, "[DDSR] closing the endpoint watch failed", failure);
		}
	}
}
