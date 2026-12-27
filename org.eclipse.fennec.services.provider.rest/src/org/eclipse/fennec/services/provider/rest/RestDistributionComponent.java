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

package org.eclipse.fennec.services.provider.rest;

import java.util.Dictionary;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import jakarta.ws.rs.core.Application;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.telemetry.CallTracer;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiBundleMessageBodyWriter;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiMessageBodyReader;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiMessageBodyWriter;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.jakartars.runtime.JakartarsServiceRuntime;

/**
 * Mounts an endpoint for a flavor handed over at runtime.
 *
 * <p>One Jakarta REST application per served flavor, registered as a
 * service so the whiteboard deploys it — the same mechanism
 * {@link GenericRestDistribution} uses, only the model arrives through
 * the API instead of through a configuration.
 */
@Component(service = RestDistribution.class)
public class RestDistributionComponent implements RestDistribution {

	private static final Logger LOG = Logger.getLogger(RestDistributionComponent.class.getName());

	/** How long a whiteboard may take to deploy one application. */
	private static final long DEPLOY_TIMEOUT_MILLIS = 10_000;

	/**
	 * The ResourceSet that carries the services model.
	 *
	 * <p>Mandatory and static, like every other place in this workspace
	 * that reads or writes a contract: this component needs a ResourceSet,
	 * and it needs one that knows the model, so there is nothing dynamic
	 * about it. {@code emf.name} is the model name, which is exactly what
	 * belongs in the filter.
	 *
	 * <p>It was dynamic for a while (#106), because emf.osgi adds
	 * {@code emf.name} to the registration after the fact, as the union of
	 * the models it has tracked grows. That made this a workaround for a
	 * timing problem rather than a statement about the collaborator, and
	 * the start-order fix in the same wave removed the reason for it.
	 */
	@Reference(target = "(emf.name=services)")
	private ComponentServiceObjects<ResourceSet> resourceSets;

	/**
	 * The whiteboard this distribution mounts into.
	 *
	 * <p>Mandatory and static, and that is the readiness signal itself:
	 * this component exists only where something can actually serve, so
	 * the {@code RestDistribution} service exists only then, so the
	 * {@code FlavorDistribution} above it exists only then, and so does
	 * the remote service admin that is configured for it. A caller never
	 * meets an admin that cannot serve, and nothing has to wait on a
	 * timer to find that out (#114).
	 *
	 * <p>It is also the only way to learn whether an application was
	 * really deployed — registering one is a request, not an
	 * accomplishment — which is what {@link #awaitDeployed} asks it.
	 *
	 * <p>An earlier attempt at this turned "the whiteboard is late" into
	 * "the distribution never appears" in three of seven frameworks of
	 * the RSA TCK. That was not this reference's doing: the component
	 * below it held a static reference to a ResourceSet that gains its
	 * target property only later, and the child framework started our
	 * bundles before the one carrying their configuration. Both are
	 * fixed, and required is what this reference should have been.
	 *
	 * <p>A deployment with more than one whiteboard says which, the way
	 * DS lets any reference be pointed: {@code runtime.target}.
	 */
	@Reference(name = "runtime")
	private JakartarsServiceRuntime runtime;

	/**
	 * Whoever is watching calls, if anyone is (#126). Read per call
	 * through {@link CallTracer#deferred}, because what this component
	 * serves outlives the telemetry bundle in both directions.
	 */
	private final AtomicReference<CallTracer> tracer = new AtomicReference<>();

	@Reference(name = "tracer", cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC)
	void setTracer(CallTracer tracer) {
		this.tracer.set(tracer);
	}

	void unsetTracer(CallTracer tracer) {
		// Only the one that is bound: a replacement is set before the one
		// it replaces is unset.
		this.tracer.compareAndSet(tracer, null);
	}

	private BundleContext context;

	@Activate
	void activate(BundleContext context) {
		this.context = context;
	}

	@Override
	public Served serve(RestFlavor flavor, Object service, String name) {
		return serve(flavor, service, name, Limits.DEFAULT);
	}

	@Override
	public Served serve(RestFlavor flavor, Object service, String name, Limits limits) {
		if (flavor == null || service == null) {
			throw new IllegalArgumentException("a flavor and the service behind it are both needed");
		}
		RestDispatcher.requireServable(flavor, name == null ? "the contract" : name);
		String base = flavor.getBasePath() == null || flavor.getBasePath().isBlank() ? "/" : flavor.getBasePath();

		Dictionary<String, Object> properties = new Hashtable<>();
		boolean enforce = ServedSecurity.enforcedByFlavor(name == null ? base : name, flavor, properties);
		RestDispatcher dispatcher = new RestDispatcher(flavor, () -> new SingleService(service),
				name == null ? base : name, resourceSets, CallTracer.deferred(tracer::get), enforce, limits);

		properties.put("osgi.jakartars.application.base", base);
		properties.put("osgi.jakartars.name", name == null ? base : name);
		String applicationName = name == null ? base : name;
		ServiceRegistration<Application> registration = context.registerService(Application.class,
				new ServedApplication(dispatcher, resourceSets), properties);
		try {
			awaitDeployed(applicationName,
					(Long) registration.getReference().getProperty(Constants.SERVICE_ID));
		} catch (RuntimeException notServed) {
			// Nothing is serving, so nothing may be announced: the whole
			// order this project keeps — serve, then tell the world —
			// rests on this call having actually happened.
			registration.unregister();
			throw notServed;
		}
		LOG.info("[DDSR] serving " + applicationName + " at " + base);

		return new Served() {

			private final AtomicBoolean open = new AtomicBoolean(true);

			@Override
			public String basePath() {
				return base;
			}

			@Override
			public void close() {
				if (open.compareAndSet(true, false)) {
					registration.unregister();
					dispatcher.close();
					LOG.info("[DDSR] stopped serving " + (name == null ? base : name));
				}
			}
		};
	}

	/**
	 * Wait until the whiteboard says the application is deployed.
	 *
	 * <p>Registering an {@code Application} service asks the whiteboard
	 * to deploy it; the deployment happens afterwards, on the
	 * whiteboard's own thread. Returning before it has is what made a
	 * consumer dial an address that answered 404 — the announce-before-
	 * mount race the harness worked around with a retry.
	 *
	 * <p>The runtime's DTO is the only honest answer to "is it up?", and
	 * it also says when the answer is no: a rejected application is in
	 * {@code failedApplicationDTOs} with a reason, and that reason is
	 * worth far more than a timeout.
	 */
	private void awaitDeployed(String applicationName, long serviceId) {
		long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(DEPLOY_TIMEOUT_MILLIS);
		while (true) {
			// By its service id: another application may bear the same name,
			// and then only one of the two is served.
			Deployment deployment = Deployment.of(serviceId, List.of(runtime.getRuntimeDTO()));
			if (deployment.deployed()) {
				return;
			}
			if (deployment.state() == Deployment.State.FAILED) {
				throw new IllegalStateException(
						"the whiteboard refused the application " + applicationName + ": " + deployment.reason());
			}
			if (System.nanoTime() - deadline >= 0) {
				throw new IllegalStateException("the whiteboard did not deploy the application "
						+ applicationName + " within " + DEPLOY_TIMEOUT_MILLIS / 1000 + " s");
			}
			try {
				Thread.sleep(25);
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException("interrupted while waiting for " + applicationName, interrupted);
			}
		}
	}

	/**
	 * The application the whiteboard deploys: the dispatcher plus the
	 * XMI codec, for the same reason {@link GenericRestDistribution}
	 * carries it — the codec's providers attach to the default
	 * application, not to this one.
	 */
	private static final class ServedApplication extends Application {

		private final RestDispatcher dispatcher;
		private final ComponentServiceObjects<ResourceSet> resourceSets;

		ServedApplication(RestDispatcher dispatcher, ComponentServiceObjects<ResourceSet> resourceSets) {
			this.dispatcher = dispatcher;
			this.resourceSets = resourceSets;
		}

		@Override
		public Set<Object> getSingletons() {
			// The bundle writer is here because an answer may need
			// siblings (#88): a value that references contracts nobody
			// else carries travels with them, as one multi-root
			// document. Every application brings its own providers —
			// a whiteboard extension is never asked when an application
			// names its own.
			return Set.of(dispatcher,
					new XmiMessageBodyReader(resourceSets),
					new XmiMessageBodyWriter(resourceSets),
					new XmiBundleMessageBodyWriter(resourceSets));
		}

		@Override
		public Map<String, Object> getProperties() {
			return RestDispatcher.APPLICATION_PROPERTIES;
		}
	}

	/**
	 * The service is known already, so there is nothing to look up. It
	 * still arrives through {@code ServiceObjects} because that is what
	 * the dispatcher asks for, and because a service that is handed over
	 * directly has no per-call instance to hand out.
	 */
	private static final class SingleService implements ServiceObjects<Object> {

		private final Object service;

		SingleService(Object service) {
			this.service = service;
		}

		@Override
		public Object getService() {
			return service;
		}

		@Override
		public void ungetService(Object service) {
			// nothing was acquired
		}

		@Override
		public ServiceReference<Object> getServiceReference() {
			// handed over directly, not looked up
			return null;
		}
	}
}
