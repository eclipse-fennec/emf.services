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

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.common.Contracts;
import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.client.announce.ContractAnnouncement;
import org.eclipse.fennec.services.client.announce.ServedContract;
import org.eclipse.fennec.services.invocation.LocalEndpoint;
import org.eclipse.fennec.services.flavor.rest.PublicUrl;
import org.eclipse.fennec.services.telemetry.CallTracer;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiBundleMessageBodyWriter;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiMessageBodyReader;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiMessageBodyWriter;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.jakartars.runtime.JakartarsServiceRuntime;
import org.osgi.service.jakartars.runtime.dto.RuntimeDTO;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

import jakarta.ws.rs.core.Application;

/**
 * Serves one contract over REST, from its model and nothing else.
 *
 * <p>A factory configuration names the implementation document and the
 * service that implements the contract; this component reads the flavor
 * out of the document and registers itself as a Jakarta REST application
 * under the path the flavor states. The dispatcher inside it routes every
 * request through the same bindings a consumer reads — there is no code
 * per contract, and no generation step.
 *
 * <p>It is registered as an {@link Application} rather than as a resource
 * so each distributed implementation gets its own base path: two contracts
 * of one provider would otherwise collide at the root, and the whiteboard
 * offers exactly this with {@code osgi.jakartars.application.base}.
 *
 * <p>The service is taken through {@link ComponentServiceObjects} so a
 * PROTOTYPE-scoped implementation gets an instance per call rather than
 * one shared across every consumer.
 *
 * <p>With {@code publish} what it serves is also announced, which is
 * what makes a headless provider possible: a configuration and a
 * service, no code — in the FR-P3 order both ways (#204). Announcing is
 * not this component's job, though; it is {@link ContractAnnouncement}'s,
 * which needs a broker client and a catalog and has them as mandatory
 * references. This component says <em>when</em>: it registers a
 * {@link ServedContract} — a condition — whose {@code publish} it
 * raises once a whiteboard lists the application, and derives the
 * announcement's configuration with a target on exactly that. Declarative
 * Services then brings the announcement up after the endpoint answers
 * and takes it down before the endpoint goes.
 *
 * <p>It registers the application itself rather than letting
 * Declarative Services do it, because DS would register it only after
 * {@code activate} and take it away before {@code deactivate} — the
 * wrong side of the announcement both times.
 */
@Designate(ocd = GenericRestDistribution.Config.class, factory = true)
// `ddsr.distribution` says what this service is. Declarative Services
// copies a component's configuration onto the service it registers, so
// this application carries `ddsr.contract=<name>` — the very property a
// transport searches an implementation by. Without the marker the MQTT
// distribution of the same contract finds this application and tries to
// invoke the contract's operations on it (found in harness scenario J).
@Component(
		property = "ddsr.distribution=rest",
		configurationPid = "org.eclipse.fennec.services.provider.rest",
		configurationPolicy = ConfigurationPolicy.REQUIRE)
public class GenericRestDistribution extends Application {

	private static final Logger LOG = Logger.getLogger(GenericRestDistribution.class.getName());

	@ObjectClassDefinition(
			name = "Generic REST distribution",
			description = "Serves one contract over REST from its published model.")
	public @interface Config {

		@AttributeDefinition(
				name = "Contract",
				description = "Name of the contract this configuration serves.")
		String ddsr_contract() default "";

		@AttributeDefinition(
				name = "Service filter",
				description = "Which service implements the contract, as an LDAP filter — usually "
						+ "(ddsr.contract=<name>). A filter rather than a typed reference on purpose: an "
						+ "implementation registers under whatever interface it has, and a generic transport "
						+ "must not require it to be one this bundle knows.")
		String service_filter();

		@AttributeDefinition(
				name = "Model bundle",
				description = "Symbolic name of the bundle carrying the implementation document. The model "
						+ "travels with the provider that serves it, not with this component.")
		String model_bundle() default "";

		@AttributeDefinition(
				name = "Model entry",
				description = "Path of the document inside that bundle, e.g. model/binding-probe.xmi. It "
						+ "holds the ServiceProvider whose implementation is served, and the contract it "
						+ "references — one document, so every reference in it resolves wherever it is read.")
		String model_entry() default "";

		@AttributeDefinition(
				name = "Model URL",
				description = "Where the document is read from when it is in no bundle, e.g. file:/var/lib/bridge/petstore.xmi "
						+ "— a contract made at runtime (#301). Either this or model.bundle and model.entry.")
		String model_url() default "";

		@AttributeDefinition(
				name = "Publish",
				description = "Whether this component also announces the implementation to the broker. "
						+ "With it, a provider is a configuration and a service and no code at all; "
						+ "without it, something else does the announcing and this only serves.")
		boolean publish() default false;

		@AttributeDefinition(
				name = "Public URL",
				description = "Where consumers reach this deployment, e.g. http://host:9091/payments. Where "
						+ "an instance runs is deployment, not contract, so it is stated here and written "
						+ "into the published flavor — the modelled basePath is appended to it. Needed, and an "
						+ "absolute URL, where publish is true.")
		String public_url() default "";

		@AttributeDefinition(
				name = "Broker URL",
				description = "Only used to name the contract in the publish body: the announcement "
						+ "references <broker>/catalog/<name> instead of carrying a second copy of the "
						+ "contract. The transport to the broker is configured on the client's REST "
						+ "proxy, not here.")
		String broker_url() default "";

		@AttributeDefinition(
				name = "Application base",
				description = "Where the Jakarta REST whiteboard mounts this application. Leave empty to take "
						+ "the flavor's basePath, which is the usual case.")
		String osgi_jakartars_application_base() default "";

		@AttributeDefinition(name = "Token issuer", required = false,
				description = "Mode bearer: the issuer this node's verifier trusts, announced in the "
						+ "published flavor's bearer scheme when the document names none — so a caller "
						+ "knows which token to bring.")
		String issuer() default "";

		@AttributeDefinition(name = "Token audiences", required = false,
				description = "Mode bearer: the audiences a token for this endpoint carries; a caller asks "
						+ "for a token of the first.")
		String[] audiences() default {};

		@AttributeDefinition(name = "JWKS URI", required = false, description = "Mode bearer: where the keys are.")
		String jwks_uri() default "";

		@AttributeDefinition(name = "Scope claim", required = false,
				description = "Mode bearer: where the verifier reads roles from.")
		String scope_claim() default "";

		@AttributeDefinition(name = "Trusted certificate issuers", required = false,
				description = "Mode mtls: the DNs of the authorities this node accepts, announced in the "
						+ "flavor's client-certificate scheme.")
		String[] trusted_issuers() default {};

		@AttributeDefinition(name = "Largest request body", required = false,
				description = "How many bytes of a request body are read before the call is refused "
						+ "with 413. Zero leaves the default of one megabyte.")
		long max_body_bytes() default 0;

		@AttributeDefinition(name = "Time for a request body", required = false,
				description = "How many seconds a request body may take to arrive before the call is refused with "
						+ "408. Zero leaves the default of 60, a negative number sets no limit.")
		int body_timeout_seconds() default 0;

		@AttributeDefinition(name = "Time for a late answer", required = false,
				description = "How many seconds a service that answers later (a Promise, a CompletionStage, a "
						+ "Future) may take before the caller is told 504. Zero leaves the default of 600, a "
						+ "negative number sets no limit.")
		int answer_timeout_seconds() default 0;

		@AttributeDefinition(name = "Open streams", required = false,
				description = "How many streams of this contract may be open at once before the next is refused with "
						+ "503. Zero leaves the default of 10000, a negative number sets no limit.")
		int max_streams() default 0;

		@AttributeDefinition(name = "Failures the caller may read", required = false,
				description = "Exception classes, by their full name, whose message reaches the caller though the "
						+ "contract does not declare them. Only the class itself counts, not one derived from it. "
						+ "Name one only when its messages are written for whoever calls; the contract is the "
						+ "better place to say so. Empty: a caller is told a number, the reason is in the log.")
		String[] failures_told() default {};
	}

	/**
	 * Read through the ResourceSet that carries the services model, so the
	 * document resolves against the registered package rather than against
	 * whatever happens to be on a classpath.
	 */
	@Reference(target = "(emf.name=services)")
	private ComponentServiceObjects<ResourceSet> resourceSets;

	/**
	 * Whoever is watching calls, if anyone is (#126). Optional and
	 * dynamic, and read per call through {@link CallTracer#deferred}:
	 * this component outlives the telemetry bundle in both directions.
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

	private RestDispatcher dispatcher;

	/** The implementation, kept in use between calls. */
	private HeldImplementation held;

	/** This contract as consumers in this framework call it (#340). */
	private ServiceRegistration<LocalEndpoint> local;

	private ResourceSet publishedFrom;

	private volatile Config config;

	/**
	 * This application's registration, made by this component and not by
	 * DS, so that it can come before the announcement and go after the
	 * withdrawal. Its service id is what the whiteboard's DTOs name it by.
	 */
	private ServiceRegistration<Application> application;

	private final Set<JakartarsServiceRuntime> runtimes = ConcurrentHashMap.newKeySet();

	/** The whiteboard's refusal, said once rather than on every runtime update. */
	private volatile String reportedRefusal;

	/**
	 * Where the announcement's configuration is written. Mandatory: this
	 * component only exists where someone configured it, so Configuration
	 * Admin is there.
	 */
	@Reference
	private ConfigurationAdmin configurations;

	/** What is served, as a condition whoever announces waits for. */
	private volatile ServedContract served;

	private ServiceRegistration<?> servedRegistration;

	/** Whether the condition currently says {@code publish=true}; read and written by the telling thread. */
	private boolean publishing;

	/** A thread is telling the condition what the whiteboards say. */
	private boolean telling;

	/** Something changed while it did: it looks once more. */
	private boolean lookAgain;

	/** The announcement's configuration, derived from this one and deleted with it. */
	private Configuration announcement;

	/**
	 * The whiteboards, watched for the one moment that matters here: the
	 * application this component is shows up in a runtime's DTO (#204).
	 * A runtime bumps its {@code service.changecount} whenever its DTOs
	 * change, which DS delivers as an update of this reference.
	 *
	 * <p>Announcing before that is the FR-P3 order turned around — a
	 * consumer would dial an address that answers 404 — and this
	 * component cannot wait for it in {@code activate}: it is the
	 * application, and its deployment only starts once activation is
	 * over and the service is registered.
	 */
	@Reference(cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC,
			updated = "updatedRuntime")
	void bindRuntime(JakartarsServiceRuntime runtime) {
		runtimes.add(runtime);
		reconsider();
	}

	void updatedRuntime(JakartarsServiceRuntime runtime) {
		reconsider();
	}

	void unbindRuntime(JakartarsServiceRuntime runtime) {
		runtimes.remove(runtime);
		reconsider();
	}

	/** Where this application stands in the whiteboards, by its own service id. */
	private Deployment deployment(ServiceRegistration<Application> registration) {
		ServiceReference<Application> self;
		try {
			self = registration == null ? null : registration.getReference();
		} catch (IllegalStateException unregistered) {
			self = null;
		}
		if (self == null) {
			return Deployment.PENDING;
		}
		List<RuntimeDTO> dtos = new ArrayList<>();
		for (JakartarsServiceRuntime runtime : runtimes) {
			dtos.add(runtime.getRuntimeDTO());
		}
		return Deployment.of((Long) self.getProperty(Constants.SERVICE_ID), dtos);
	}

	@Activate
	void activate(ComponentContext componentContext, BundleContext context, Config config) {
		Object self = componentContext.getProperties().get("component.id");
		// The ResourceSet is held for as long as the model is: releasing
		// it while still reading the documents it loaded would pull the
		// ground out from under the dispatcher.
		this.publishedFrom = resourceSets.getService();
		ServiceImplementation implementation = load(context, config, publishedFrom);
		RestFlavor flavor = restFlavorOf(implementation);
		String contract = implementation.getServiceInterfaces().get(0).getName();
		// Where the document mounts it. Kept, because announcing writes the
		// public path into the same flavor, and it is announced again whenever
		// the broker comes back.
		String mountPath = flavor.getBasePath();
		PublicUrl publicUrl = config.publish() ? PublicUrl.of(config.public_url(), "public.url") : null;
		RestDispatcher.requireServable(flavor, contract);
		// A stream comes back as Server-Sent Events (#252); a stream handed
		// over as an argument travels nowhere yet (#248). Refused here, by
		// name, instead of on a call.
		Contracts.requireNoStreamArguments(implementation.getServiceInterfaces().get(0),
				"the generic REST distribution");

		// The mode comes with the configuration — Declarative Services puts
		// it on this application too, together with the selector that keeps
		// a bearer application down without a verifier.
		boolean enforce = ServedSecurity.enforcedByConfiguration(contract, flavor,
				componentContext.getProperties().get(ServedSecurity.AUTH));
		HeldImplementation holding = new HeldImplementation(context);
		this.held = holding;
		Implementations implementations = new Implementations() {

			@Override
			public ServiceObjects<Object> get() {
				return holding.holding(implementation(context, config.service_filter(), self));
			}

			@Override
			public Runnable whenGone(ServiceReference<?> reference, Runnable gone) {
				return holding.whenGone(reference, gone);
			}
		};
		this.dispatcher = new RestDispatcher(flavor, implementations, contract,
				resourceSets,
				CallTracer.deferred(tracer::get), enforce,
				new Limits(config.max_body_bytes(), config.body_timeout_seconds(), config.answer_timeout_seconds(),
						config.max_streams(), Set.of(config.failures_told())));
		LOG.info("[DDSR] serving " + contract + " generically at " + flavor.getBasePath());
		// A consumer in this framework calls it without the network (#340):
		// a key of its own on what is announced, and the same lookup the
		// dispatcher makes behind it.
		this.local = serveLocally(context, implementation, holding, config.service_filter(), self);

		String pid = String.valueOf(componentContext.getProperties().get(Constants.SERVICE_PID));
		Object mode = componentContext.getProperties().get(ServedSecurity.AUTH);
		// The condition first and saying "not yet": whoever announces can
		// only bind it once the whiteboard has listed what is registered
		// next.
		ServedContract served = new ServedContract(pid, config.ddsr_contract() + "-distribution",
				config.broker_url(), implementation, publishedFrom,
				() -> deployed(config, implementation, publicUrl, mountPath, mode));
		ServiceRegistration<?> condition = context.registerService(ServedContract.serviceTypes(), served,
				served.properties(false));
		ServiceRegistration<Application> registered = context.registerService(Application.class, this,
				applicationProperties(componentContext.getProperties(), flavor));
		// A runtime that lists the application before the fields are set is
		// not missed: reconsider asks again at the end.
		synchronized (this) {
			this.config = config;
			this.served = served;
			this.servedRegistration = condition;
			this.application = registered;
		}
		if (config.publish()) {
			this.announcement = announcementFor(pid);
		}
		reconsider();
	}

	/** The configuration of the component that announces this contract. */
	private Configuration announcementFor(String pid) {
		try {
			return ServedContract.announcementFor(configurations, pid);
		} catch (IOException | RuntimeException failure) {
			LOG.log(Level.WARNING, "[DDSR] " + config.ddsr_contract() + " is served but cannot be announced: "
					+ "its announcement could not be configured", failure);
			return null;
		}
	}

	/**
	 * What only the deployment knows, written into the flavor before it
	 * is announced: where this instance is reachable, and how a caller
	 * proves itself where the document cannot say it.
	 */
	static String deployed(Config config, ServiceImplementation implementation, PublicUrl publicUrl, String mountPath,
			Object mode) {
		RestFlavor flavor = restFlavorOf(implementation);
		flavor.setHost(publicUrl.host());
		flavor.setBasePath(publicUrl.pathOf(mountPath));
		ServedSecurity.announceScheme(implementation.getServiceInterfaces().get(0).getName(), flavor, mode,
				config.issuer(), config.audiences(), config.jwks_uri(), config.scope_claim(),
				config.trusted_issuers());
		return "at " + flavor.getHost() + flavor.getBasePath();
	}

	/**
	 * What the application is registered with: the component's properties,
	 * and the flavor's basePath as the application base when the
	 * configuration names none — as its documentation says. Registered without
	 * a base, the whiteboard refuses the application (failure reason 3) and the
	 * contract is never announced (found by the OpenAPI bridge, #301).
	 */
	static Dictionary<String, Object> applicationProperties(Dictionary<String, Object> component, RestFlavor flavor) {
		Dictionary<String, Object> properties = serviceProperties(component);
		Object base = properties.get(APPLICATION_BASE);
		if ((base == null || String.valueOf(base).isBlank()) && flavor.getBasePath() != null
				&& !flavor.getBasePath().isBlank()) {
			properties.put(APPLICATION_BASE, flavor.getBasePath());
		}
		return properties;
	}

	/** The whiteboard property an application is mounted by. */
	static final String APPLICATION_BASE = "osgi.jakartars.application.base";

	/**
	 * What DS would have put on the service: the configuration and the
	 * component's own properties, which is where the whiteboard reads the
	 * base, the name, the mode and the extension selector from — minus
	 * what only the framework may set on a registration.
	 */
	static Dictionary<String, Object> serviceProperties(Dictionary<String, Object> component) {
		Dictionary<String, Object> properties = new Hashtable<>();
		for (Enumeration<String> keys = component.keys(); keys.hasMoreElements();) {
			String key = keys.nextElement();
			if (key.startsWith(".") || FRAMEWORK_PROPERTIES.contains(key)) {
				continue;
			}
			properties.put(key, component.get(key));
		}
		return properties;
	}

	private static final Set<String> FRAMEWORK_PROPERTIES = Set.of(Constants.OBJECTCLASS, Constants.SERVICE_ID,
			Constants.SERVICE_BUNDLEID, Constants.SERVICE_SCOPE);

	/**
	 * Say whether the contract is to be announced now: asked to, and
	 * served. Called from activation and whenever a whiteboard changes,
	 * because the deployment is the one condition that changes by
	 * itself — served first, then told (FR-P3, #204). The answer is a
	 * property of the condition, so a change of it is a service event
	 * and the announcement follows without being called.
	 */
	private void reconsider() {
		synchronized (this) {
			if (telling) {
				lookAgain = true;
				return;
			}
			telling = true;
		}
		boolean again = true;
		while (again) {
			try {
				tell();
			} catch (RuntimeException failed) {
				LOG.log(Level.WARNING, "[DDSR] whether " + config.ddsr_contract() + " is served could not be told", failed);
			} finally {
				synchronized (this) {
					again = lookAgain;
					lookAgain = false;
					telling = again;
				}
			}
		}
	}

	/**
	 * One look at the whiteboards, and the condition says what they said.
	 * Only one thread does this at a time, so what was decided last is also
	 * what is said last. Neither happens under the monitor: a whiteboard is
	 * foreign code, and the change is a service event delivered on this
	 * thread — the announcement it activates calls the broker.
	 */
	private void tell() {
		ServiceRegistration<?> condition;
		ServiceRegistration<Application> self;
		synchronized (this) {
			if (servedRegistration == null || config == null || !config.publish()) {
				return;
			}
			condition = servedRegistration;
			self = application;
		}
		Deployment deployment = deployment(self);
		if (deployment.state() == Deployment.State.FAILED && !deployment.reason().equals(reportedRefusal)) {
			reportedRefusal = deployment.reason();
			LOG.warning("[DDSR] the whiteboard refused " + config.ddsr_contract() + " (" + deployment.reason()
					+ ") — not announced");
		}
		boolean publish = deployment.deployed();
		if (publish == publishing) {
			return;
		}
		try {
			condition.setProperties(served.properties(publish));
			publishing = publish;
		} catch (IllegalStateException unregistered) {
			// on the way down
		}
	}

	@Deactivate
	void deactivate() {
		// FR-P3 on the way down: the condition goes first, which takes the
		// announcement down with it — consumers hear of the withdrawal
		// while the endpoint still answers, and only then does it go.
		ServiceRegistration<?> condition;
		synchronized (this) {
			condition = servedRegistration;
			servedRegistration = null;
		}
		if (condition != null) {
			try {
				condition.unregister();
			} catch (IllegalStateException alreadyGone) {
				// the framework is on its way out and took it already
			}
		}
		if (announcement != null) {
			try {
				announcement.delete();
			} catch (IOException | RuntimeException failure) {
				LOG.log(Level.FINE, "[DDSR] the announcement's configuration could not be deleted", failure);
			}
			announcement = null;
		}
		// Outside the monitor as well: a whiteboard may wait until its own
		// thread has let go of the application, and that thread tells of the
		// change through updatedRuntime, which takes the monitor.
		ServiceRegistration<Application> leaving;
		synchronized (this) {
			leaving = application;
			application = null;
		}
		if (leaving != null) {
			try {
				leaving.unregister();
			} catch (IllegalStateException alreadyGone) {
				// the framework is on its way out and took it already
			}
		}
		if (local != null) {
			try {
				local.unregister();
			} catch (IllegalStateException alreadyGone) {
				// the framework is on its way out and took it already
			}
			local = null;
		}
		if (dispatcher != null) {
			// An open stream holds up neither the application nor its reload
			// any more (#417), so it is ended here, with what it reads from.
			dispatcher.close();
		}
		if (held != null) {
			// After the application is gone: no call is on its way to the
			// implementation any more.
			held.release();
			held = null;
		}
		if (publishedFrom != null) {
			resourceSets.ungetService(publishedFrom);
			publishedFrom = null;
		}
	}


	/**
	 * Offers the served contract to consumers in this framework (#340): the
	 * implementation gets a key of its own, and a {@link LocalEndpoint}
	 * under that key finds the service as the dispatcher does — per call,
	 * an instance per call where it is prototype-scoped.
	 */
	private static ServiceRegistration<LocalEndpoint> serveLocally(BundleContext context,
			ServiceImplementation implementation, HeldImplementation holding, String serviceFilter, Object self) {
		String key = LocalEndpoint.newKey();
		LocalEndpoint.stamp(implementation, key);
		LocalEndpoint endpoint = call -> {
			ServiceObjects<Object> objects = holding.holding(implementation(context, serviceFilter, self));
			Object service = objects == null ? null : objects.getService();
			if (service == null) {
				throw new IllegalStateException("no service matches " + serviceFilter);
			}
			try {
				return call.on(service);
			} finally {
				try {
					objects.ungetService(service);
				} catch (IllegalArgumentException | IllegalStateException notCounted) {
					// gone before it was returned
				}
			}
		};
		Dictionary<String, Object> properties = new Hashtable<>();
		properties.put(LocalEndpoint.PROPERTY, key);
		return context.registerService(LocalEndpoint.class, endpoint, properties);
	}

	/**
	 * The service implementing this contract, looked up per call so a
	 * provider that comes and goes is followed without bookkeeping.
	 * Through {@link ServiceObjects} so a PROTOTYPE-scoped implementation
	 * yields an instance per call instead of one shared across consumers.
	 *
	 * <p>By filter rather than by a typed reference on purpose: an
	 * implementation registers under whatever interface it has, and a
	 * generic transport must not require it to be one this bundle knows.
	 */
	@SuppressWarnings("unchecked")
	private static ServiceObjects<Object> implementation(BundleContext context, String serviceFilter, Object self) {
		try {
			ServiceReference<?>[] candidates = context.getServiceReferences((String) null, serviceFilter);
			if (candidates == null) {
				return null;
			}
			ServiceReference<?> chosen = someoneElse(candidates, self);
			return chosen == null ? null : (ServiceObjects<Object>) context.getServiceObjects(chosen);
		} catch (InvalidSyntaxException malformed) {
			throw new IllegalStateException("service filter is not a filter: " + serviceFilter, malformed);
		}
	}

	/**
	 * The candidate the framework prefers — the highest
	 * {@code service.ranking}, the oldest among equals — that is not this
	 * component itself.
	 *
	 * <p>Declarative Services propagates configuration properties onto
	 * the service it registers, so a configuration that names the
	 * contract makes this component match the very filter it uses to
	 * look for an implementation of that contract. Left alone it would
	 * find itself and try to invoke the contract's operations on this
	 * class — which fails with a message about a missing method and
	 * tells nobody what actually went wrong.
	 */
	static ServiceReference<?> someoneElse(ServiceReference<?>[] candidates, Object self) {
		if (candidates == null) {
			return null;
		}
		ServiceReference<?> chosen = null;
		for (ServiceReference<?> candidate : candidates) {
			// Not this component, and not another transport of the same
			// contract either: a distribution serves an implementation,
			// it is not one.
			if (candidate.getProperty("ddsr.distribution") != null) {
				continue;
			}
			if (self != null && self.equals(candidate.getProperty("component.id"))) {
				continue;
			}
			// getServiceReferences promises no order.
			if (chosen == null || candidate.compareTo(chosen) > 0) {
				chosen = candidate;
			}
		}
		return chosen;
	}

	/**
	 * The implementation document, from the bundle that owns it. The model
	 * stays where the provider keeps it — this component only needs to be
	 * told which bundle and which entry.
	 */
	private static ServiceImplementation load(BundleContext context, Config config, ResourceSet resourceSet) {
		boolean fromUrl = config.model_url() != null && !config.model_url().isBlank();
		boolean fromBundle = config.model_bundle() != null && !config.model_bundle().isBlank();
		if (fromUrl == fromBundle) {
			throw new IllegalStateException("say where the document is: model.url, or model.bundle and model.entry — "
					+ (fromUrl ? "not both" : "neither is set"));
		}
		if (fromUrl) {
			Resource document = resourceSet.getResource(URI.createURI(config.model_url().strip()), true);
			return ((ServiceProvider) document.getContents().get(0)).getImplementations().get(0);
		}
		Bundle owner = null;
		for (Bundle candidate : context.getBundles()) {
			if (candidate.getSymbolicName().equals(config.model_bundle())) {
				owner = candidate;
				break;
			}
		}
		if (owner == null) {
			throw new IllegalStateException("no bundle " + config.model_bundle() + " to read the model from");
		}
		URL entry = owner.getEntry(config.model_entry());
		if (entry == null) {
			throw new IllegalStateException(config.model_bundle() + " carries no entry " + config.model_entry());
		}
		Resource document = resourceSet.getResource(URI.createURI(entry.toString()), true);
		ServiceProvider provider = (ServiceProvider) document.getContents().get(0);
		return provider.getImplementations().get(0);
	}

	/** Nothing of an answer held back, so that a stream flows ({@link RestDispatcher#APPLICATION_PROPERTIES}). */
	@Override
	public Map<String, Object> getProperties() {
		return RestDispatcher.APPLICATION_PROPERTIES;
	}

	/**
	 * The dispatcher, and the XMI codec it needs.
	 *
	 * <p>The codec's providers are registered as whiteboard extensions
	 * elsewhere, which attaches them to the default application — not to
	 * this one. An application carries its own, so a contract whose
	 * operations take or return a model is served here the same way the
	 * hand-written broker endpoints serve theirs.
	 */
	@Override
	public Set<Object> getSingletons() {
		if (dispatcher == null) {
			return Set.of();
		}
		// The bundle writer is here because an answer may need siblings
		// (#88): a value that references contracts nobody else carries
		// travels with them, as one multi-root document. Every
		// application brings its own providers — a whiteboard extension
		// is never asked when an application names its own, which is
		// what made the lookup a hand-written resource until now.
		return Set.of(dispatcher,
				new XmiMessageBodyReader(resourceSets),
				new XmiMessageBodyWriter(resourceSets),
				new XmiBundleMessageBodyWriter(resourceSets));
	}

	private static RestFlavor restFlavorOf(ServiceImplementation implementation) {
		for (ServiceFlavor flavor : implementation.getFlavors()) {
			if (flavor instanceof RestFlavor rest) {
				return rest;
			}
		}
		throw new IllegalStateException("implementation " + implementation.getName()
				+ " has no RestFlavor — nothing to serve over REST");
	}
}
