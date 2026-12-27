/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.fennec.services.m2t.example;

import java.io.IOException;
import java.net.URL;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.Set;
import java.util.stream.Stream;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.client.announce.ServedContract;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.UpdatePolicy;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.jakartars.runtime.dto.RuntimeDTO;
import org.osgi.service.jakartars.runtime.JakartarsServiceRuntime;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * Announces the {@code directory-java-rest} implementation of the
 * {@code PersonDirectory} contract.
 *
 * <p>Generated from the provider document — do not edit. What it owns is
 * the moment: the contract is announced once its endpoint is there, and
 * withdrawn when the endpoint or this component goes. How that is done is
 * the client SDK's: this component registers a {@link ServedContract} and
 * configures the announcement of it.
 *
 * <p>The contract is not in this file. It is read from the document that
 * ships with this bundle, which is the same one a generic distribution
 * serves from — one statement of the contract, one fingerprint.
 */
@Component(configurationPid = DirectoryJavaRestPublisher.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE, immediate = true)
@Designate(ocd = DirectoryJavaRestPublisher.Config.class)
public class DirectoryJavaRestPublisher {

	/** The PID this component is configured by. */
	public static final String PID = "org.eclipse.fennec.services.m2t.example.DirectoryJavaRestPublisher";

	private static final Logger LOG = Logger.getLogger(DirectoryJavaRestPublisher.class.getName());

	private static final String IMPLEMENTATION = "directory-java-rest";

	@ObjectClassDefinition(name = "directory-java-rest announcement",
			description = "Where this instance of PersonDirectory runs, and how it supersedes an earlier one.")
	public @interface Config {

		@AttributeDefinition(name = "Model bundle",
				description = "Symbolic name of the bundle carrying the provider document. Required: the "
						+ "document travels with the provider that serves it, and only the deployment "
						+ "knows which bundle that is here.")
		String model_bundle();

		@AttributeDefinition(name = "Model entry",
				description = "Path of that document inside the bundle. The default follows the convention "
						+ "of naming a document after the implementation it holds.")
		String model_entry() default "model/directory-java-rest.xmi";

		@AttributeDefinition(name = "Endpoint",
				description = "Name of the resource or application that answers, as the Jakarta REST whiteboard lists it "
						+ "(osgi.jakartars.name). The contract is announced once it is listed. Empty = at once.")
		String endpoint_name() default "directory-rest";

		@AttributeDefinition(name = "Public URL",
				description = "Where consumers reach this deployment. Where an instance runs is deployment and not contract.")
		String public_url() default "http://localhost:9095";

		@AttributeDefinition(name = "Broker URL",
				description = "Only used to name the contract in the publish body: the announcement references its entry in the catalog of this broker.")
		String broker_url() default "http://localhost:8887/ddsr/rest";

		@AttributeDefinition(name = "Update policy",
				description = "How a successor takes over: EVERGREEN, DEPRECATE_AND_DRAIN or HARD_CUTOVER. Only meaningful with a superseded version.")
		String update_policy() default "UNSPECIFIED";

		@AttributeDefinition(name = "Supersedes version",
				description = "Version of the earlier implementation this one replaces. Empty = a plain publish.")
		String replaces_version() default "";
	}

	@Reference
	private ConfigurationAdmin configurations;

	@Reference(target = "(emf.name=services)")
	private ComponentServiceObjects<ResourceSet> resourceSets;

	private final Set<JakartarsServiceRuntime> whiteboards = ConcurrentHashMap.newKeySet();

	/** The whiteboards list what they serve, and an update says that the list has changed. */
	@Reference(cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC,
			updated = "updatedWhiteboard")
	void bindWhiteboard(JakartarsServiceRuntime whiteboard) {
		whiteboards.add(whiteboard);
		reconsider();
	}

	void updatedWhiteboard(JakartarsServiceRuntime whiteboard) {
		reconsider();
	}

	void unbindWhiteboard(JakartarsServiceRuntime whiteboard) {
		whiteboards.remove(whiteboard);
		reconsider();
	}

	private ResourceSet publishedFrom;

	private Config config;

	private ServedContract served;

	private ServiceRegistration<?> condition;

	/** Whether the condition says that the contract is to be announced. */
	private boolean announced;

	/** The configuration of the announcement, written here and deleted with this component. */
	private Configuration announcement;

	@Activate
	void activate(BundleContext context, Config config) throws IOException {
		this.publishedFrom = resourceSets.getService();
		try {
			ServiceImplementation implementation = load(context, config, publishedFrom);
			supersede(implementation, config);
			synchronized (this) {
				this.config = config;
				this.served = new ServedContract(PID, IMPLEMENTATION, config.broker_url(), implementation, publishedFrom,
						() -> whereItRuns(implementation, config.public_url()));
				this.condition = context.registerService(ServedContract.serviceTypes(), served,
						served.properties(false));
			}
			this.announcement = ServedContract.announcementFor(configurations, PID);
		} catch (IOException | RuntimeException failure) {
			deactivate();
			throw failure;
		}
		reconsider();
	}

	/**
	 * Says whether the contract is to be announced now. The answer is a
	 * property of the condition, so a change of it is a service event, and
	 * the announcement follows it on its own.
	 */
	private void reconsider() {
		ServiceRegistration<?> changed;
		boolean announce;
		synchronized (this) {
			if (condition == null) {
				return;
			}
			announce = endpointIsThere();
			if (announce == announced) {
				return;
			}
			announced = announce;
			changed = condition;
		}
		// Outside the monitor: the announcement this activates calls the
		// broker, on this thread.
		try {
			changed.setProperties(served.properties(announce));
		} catch (IllegalStateException unregistered) {
			// on the way down
		}
	}

	/** Whether a whiteboard lists the endpoint: before that its address answers 404. */
	private boolean endpointIsThere() {
		String name = config.endpoint_name();
		return name == null || name.isBlank()
				|| whiteboards.stream().map(JakartarsServiceRuntime::getRuntimeDTO).anyMatch(now -> lists(now, name));
	}

	private static boolean lists(RuntimeDTO now, String name) {
		return Stream.concat(Stream.ofNullable(now.defaultApplication), Stream.of(now.applicationDTOs))
				.anyMatch(application -> name.equals(application.name)
						|| Stream.of(application.resourceDTOs).anyMatch(resource -> name.equals(resource.name)));
	}

	/**
	 * The condition goes first and takes the announcement with it: when it
	 * is unregistered, the broker has been told. An endpoint that stops
	 * after this component still answers by then (FR-P3).
	 */
	@Deactivate
	void deactivate() {
		ServiceRegistration<?> leaving;
		synchronized (this) {
			leaving = condition;
			condition = null;
			announced = false;
		}
		if (leaving != null) {
			try {
				leaving.unregister();
			} catch (IllegalStateException alreadyGone) {
				// the framework is on its way out and took it already
			}
		}
		if (announcement != null) {
			try {
				announcement.delete();
			} catch (IOException | RuntimeException failure) {
				LOG.log(Level.FINE, "the configuration of the announcement could not be deleted", failure);
			}
			announcement = null;
		}
		if (publishedFrom != null) {
			resourceSets.ungetService(publishedFrom);
			publishedFrom = null;
		}
	}

	/** Where this instance answers, written into the announced flavor. */
	private static String whereItRuns(ServiceImplementation implementation, String publicUrl) {
		if (publicUrl == null || publicUrl.isBlank()) {
			return "as its document says";
		}
		URI url = URI.createURI(publicUrl);
		for (ServiceFlavor flavor : implementation.getFlavors()) {
			if (flavor instanceof RestFlavor rest) {
				String modelled = rest.getBasePath() != null ? rest.getBasePath() : "";
				String mounted = url.path() != null ? url.path().replaceFirst("/+$", "") : "";
				rest.setHost(url.scheme() + "://" + url.authority());
				rest.setBasePath(mounted + modelled);
			}
		}
		return "at " + publicUrl;
	}

	/** What this one replaces, when a deployment says it replaces something. */
	private static void supersede(ServiceImplementation implementation, Config config) {
		if (config.replaces_version() == null || config.replaces_version().isBlank()) {
			return;
		}
		ServiceImplementation previous = ServicesFactory.eINSTANCE.createServiceImplementation();
		previous.setName(implementation.getName());
		previous.setVersion(config.replaces_version());
		implementation.setReplaces(previous);
		UpdatePolicy policy = UpdatePolicy.get(config.update_policy());
		implementation.setUpdatePolicy(policy == null ? UpdatePolicy.UNSPECIFIED : policy);
	}

	private static ServiceImplementation load(BundleContext context, Config config, ResourceSet resourceSet) {
		if (config.model_bundle() == null || config.model_bundle().isBlank()) {
			throw new IllegalStateException(IMPLEMENTATION + " cannot be announced: its configuration names no model.bundle");
		}
		Bundle owner = null;
		for (Bundle candidate : context.getBundles()) {
			if (config.model_bundle().equals(candidate.getSymbolicName())) {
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
		for (ServiceImplementation candidate : provider.getImplementations()) {
			if (IMPLEMENTATION.equals(candidate.getName())) {
				return candidate;
			}
		}
		throw new IllegalStateException(config.model_entry() + " holds no implementation named " + IMPLEMENTATION);
	}
}