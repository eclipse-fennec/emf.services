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

package org.eclipse.fennec.services.rsa.internal;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.client.DdsrClient;
import org.eclipse.fennec.services.common.Contracts;
import org.eclipse.fennec.services.common.SecurityRequirements;
import org.eclipse.fennec.services.invocation.LocalEndpoint;
import org.eclipse.fennec.services.client.ServiceLocator;
import org.eclipse.fennec.services.client.ServiceProxyFactory;
import org.eclipse.fennec.services.rsa.registry.ServiceModels;
import org.eclipse.fennec.services.rsa.spi.ExportedEndpoint;
import org.eclipse.fennec.services.rsa.spi.FlavorDistribution;
import org.eclipse.fennec.services.rsa.spi.OsgiProperties;
import org.eclipse.fennec.services.rsa.spi.RsaProperties;
import org.eclipse.fennec.services.rsa.spi.ServiceDiscovery;
import org.eclipse.fennec.services.rsa.spi.ServiceDiscovery.Announcement;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ServiceScope;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;
import org.osgi.service.remoteserviceadmin.EndpointDescription;
import org.osgi.service.remoteserviceadmin.ExportReference;
import org.osgi.service.remoteserviceadmin.ExportRegistration;
import org.osgi.service.remoteserviceadmin.ImportReference;
import org.osgi.service.remoteserviceadmin.ImportRegistration;
import org.osgi.service.remoteserviceadmin.RemoteConstants;
import org.osgi.service.remoteserviceadmin.RemoteServiceAdmin;

/**
 * Remote Service Admin over this registry.
 *
 * <p>It owns no transport. Exporting is two steps that belong to other
 * people: a {@link FlavorDistribution} makes the service reachable over
 * one flavor, and a {@link ServiceDiscovery} tells the world. Which ones
 * run is chosen the way the specification says — by configuration type.
 * That is what lets an MQTT export be a new bundle rather than a change
 * here.
 *
 * <p>One instance per using bundle (122.4.1): what a bundle exported or
 * imported through the service is closed when it lets go of it. The
 * shared view — every export, every import, every listener — lives in
 * {@link Registrations}.
 *
 * <p>The order matters and is the same one this project holds everywhere
 * else: serve before announcing, withdraw before stopping to serve. A
 * consumer must never be sent to an address that has already gone quiet.
 */
@Designate(ocd = FennecRemoteServiceAdmin.Config.class, factory = true)
@Component(service = RemoteServiceAdmin.class, scope = ServiceScope.BUNDLE,
		configurationPid = "org.eclipse.fennec.services.rsa",
		configurationPolicy = ConfigurationPolicy.REQUIRE)
public class FennecRemoteServiceAdmin implements RemoteServiceAdmin {

	private static final Logger LOG = Logger.getLogger(FennecRemoteServiceAdmin.class.getName());

	@ObjectClassDefinition(name = "Fennec Services Remote Service Admin",
			description = "One admin per configuration type: which transport it exports over and which "
					+ "discovery announces it are named here, not searched for.")
	public @interface Config {

		/**
		 * The configuration type this admin serves, and the property the
		 * specification has a topology manager read to find that out
		 * (122.4). Configuration Admin puts it on the registered service,
		 * so what a deployment writes here is what the world sees.
		 */
		@AttributeDefinition(name = "Configuration type",
				description = "e.g. fennec.rest — must be one the targeted distribution supports.")
		String remote_configs_supported() default "fennec.rest";

		/**
		 * Whether this admin imports endpoints of its type (#349). A node
		 * that exports over a type it does not call over has no invoker for
		 * it, and an admin that tried would only fail to find a way.
		 */
		@AttributeDefinition(name = "Imports",
				description = "Whether this admin imports endpoints of its configuration type.")
		boolean imports() default true;
	}

	/**
	 * The transport this admin exports over.
	 *
	 * <p>Mandatory and static, named by the configuration through
	 * {@code distribution.target} against {@code ddsr.rsa.flavor}. It used
	 * to be a dynamic list that {@code exportService} searched by
	 * configuration type, and — because the search could come up empty
	 * while a framework was still starting — a timer that waited for one
	 * to appear. Both were symptoms of modelling a deployment's decision
	 * as a discovery problem: either the transport this admin is for is
	 * here, and then there is an admin, or it is not, and then there is
	 * none to mislead anybody.
	 *
	 * <p>A node that exports nothing points this at
	 * {@link NothingIsExported}.
	 */
	@Reference(name = "distribution")
	private FlavorDistribution distribution;

	/** The discovery that announces what this admin exports, likewise named. */
	@Reference(name = "discovery")
	private ServiceDiscovery discovery;

	@Reference(name = "models")
	private ServiceModels models;

	@Reference(name = "client")
	private DdsrClient client;

	@Reference(name = "proxies")
	private ServiceProxyFactory proxies;

	@Reference
	private Registrations registrations;

	/** What went through this instance — closed with it. */
	private final List<ExportedService> myExports = new CopyOnWriteArrayList<>();

	private final List<ImportedService> myImports = new CopyOnWriteArrayList<>();

	/** The using bundle has let go: what is still under way is closed when it arrives. */
	private volatile boolean closed;

	/** The configuration type this admin is for. */
	private volatile String configType;

	/** Whether it imports endpoints of that type. */
	private volatile boolean imports;

	private BundleContext context;

	@Activate
	void activate(BundleContext context, Config config) {
		this.context = context;
		this.configType = config.remote_configs_supported();
		this.imports = config.imports();
		if (serves(configType)) {
			LOG.info("[DDSR] remote service admin for '" + configType + "' ready — exporting over "
					+ distribution.getClass().getSimpleName() + ", announcing with "
					+ discovery.getClass().getSimpleName() + (imports ? ", importing" : ", not importing"));
		} else {
			// Not a fault: a consumer-only node says so by targeting the
			// distribution that exports nothing. It still imports.
			LOG.info("[DDSR] remote service admin for '" + configType + "' ready — importing only, "
					+ distribution.getClass().getSimpleName() + " exports nothing");
		}
	}

	/** A changed configuration is taken, not died of (#107). */
	@Modified
	void modified(Config config) {
		this.configType = config.remote_configs_supported();
		this.imports = config.imports();
	}

	/**
	 * The using bundle let go of the service — or this bundle stops. Either
	 * way its registrations do not outlive it (122.4.1).
	 */
	@Deactivate
	void deactivate() {
		closed = true;
		for (ExportedService export : List.copyOf(myExports)) {
			export.close();
		}
		for (ImportedService imported : List.copyOf(myImports)) {
			imported.close();
		}
	}

	@Override
	public Collection<ExportRegistration> exportService(ServiceReference<?> reference,
			Map<String, ?> overrides) {
		if (reference.getBundle() == null) {
			LOG.fine(() -> "[DDSR] not exporting " + reference + ": it is unregistered already");
			return List.of();
		}
		Map<String, Object> effective = effectiveProperties(reference, overrides);

		Class<?>[] contracts = contractsOf(reference, effective);
		if (contracts.length == 0) {
			// Nothing was asked to be exported. Not an error — the
			// specification says an empty collection means "not mine".
			return List.of();
		}
		List<String> asked = configTypesOf(effective);
		if (!asked.isEmpty() && !asked.contains(configType)) {
			// Another admin's business. Answering "not mine" is what the
			// specification asks for, and with one admin per transport it
			// is a fact rather than a guess. A service that names several
			// types is exported once by each admin that speaks one of them
			// (#349): one endpoint per flavor.
			LOG.fine(() -> "[DDSR] " + asked + " does not name this admin's configuration type (" + configType + ")");
			return List.of();
		}
		if (!serves(configType)) {
			LOG.fine(() -> "[DDSR] this admin exports nothing — " + Arrays.toString(contracts) + " is not ours");
			return List.of();
		}

		List<String> promised = List.of(distribution.supportedIntents());
		Set<String> intents = intentsAskedFor(effective);
		intents.removeAll(promised);
		if (!intents.isEmpty()) {
			// An intent is a promise about how the call behaves. One this
			// transport cannot keep is not exported — the consumer relying
			// on it would be told a lie.
			LOG.info("[DDSR] intents " + intents + " are not supported over '" + configType + "' — not exporting "
					+ Arrays.toString(contracts));
			return List.of();
		}

		List<ExportRegistration> result = new ArrayList<>(contracts.length);
		boolean exported = false;
		IllegalArgumentException nonsense = null;
		try {
			for (Class<?> contract : contracts) {
				// One interface, one endpoint: two contracts under one
				// address would make a path mean two things.
				ExportRegistration registration = export(reference, contract, effective, overrides, promised);
				if (registration.getException() instanceof IllegalArgumentException garbage && nonsense == null) {
					nonsense = garbage;
				}
				exported |= registration.getException() == null;
				result.add(registration);
			}
		} catch (Error fatal) {
			result.forEach(ExportRegistration::close);
			throw fatal;
		}
		if (nonsense != null && !exported) {
			// 122.5.1: an export asked for with nonsense — a property that
			// is not what it must be — is the caller's mistake and thrown at
			// the caller. Not when another interface of the service is up:
			// the caller has to get hold of that one.
			throw nonsense;
		}
		for (ExportRegistration registration : result) {
			if (registration.getException() instanceof IllegalArgumentException garbage) {
				registrations.exportFailed((ExportedService) registration, garbage);
			}
		}
		return result;
	}

	private ExportRegistration export(ServiceReference<?> reference, Class<?> exportedAs,
			Map<String, Object> effective, Map<String, ?> overrides, List<String> intents) {
		SharedExports shared = registrations.shared();
		SharedExports.Key key = new SharedExports.Key(reference, exportedAs.getName(), distribution, discovery);
		try {
			LiveExport live = shared.acquire(key, () -> open(reference, exportedAs, effective, overrides, intents));
			ExportedService registration = ExportedService.of(reference, live, () -> shared.release(key, live),
					registrations::exportUpdated, gone -> {
						myExports.remove(gone);
						registrations.exportClosed(gone);
					});
			myExports.add(registration);
			if (closed) {
				registration.close();
				throw new IllegalStateException("the bundle that exports let go of the remote service admin");
			}
			registrations.exported(registration);
			return registration;
		} catch (RuntimeException | LinkageError failure) {
			// Ours to report: a registration that carries the failure, and
			// an EXPORT_ERROR for whoever listens. What it means for the
			// service is said by whoever wanted it exported.
			LOG.log(Level.FINE, "[DDSR] exporting " + exportedAs.getName() + " failed", failure);
			ExportedService failed = ExportedService.failed(failure);
			if (!(failure instanceof IllegalArgumentException)) {
				registrations.exportFailed(failed, failure);
			}
			return failed;
		}
	}

	/**
	 * Serve, register, announce — in that order — and describe the result.
	 * Whatever stops it on the way, what was done until then is undone.
	 */
	private LiveExport open(ServiceReference<?> reference, Class<?> exportedAs, Map<String, Object> effective,
			Map<String, ?> overrides, List<String> intents) {
		Deque<AutoCloseable> done = new ArrayDeque<>();
		boolean complete = false;
		try {
			Object service = context.getService(reference);
			if (service == null) {
				throw new IllegalStateException(exportedAs.getName() + " is gone, or its factory did not answer");
			}
			done.push(() -> context.ungetService(reference));
			// The registry answers with the provider's own model when
			// there is one, and derives only otherwise. From here on
			// nothing can tell which it was.
			ServiceInterface contract = models.contractFor(exportedAs, effective);
			// A stream is in the contract (Parameter.delivery), and whether
			// it can travel is the transport's to say. Refused at the
			// export, with the slots named, rather than by the first call
			// failing.
			if (distribution.carriesStreams()) {
				Contracts.requireNoStreamArguments(contract, "the distribution over "
						+ String.join(", ", distribution.supportedConfigs()));
			} else {
				Contracts.requireNoStreams(contract, "the distribution over "
						+ String.join(", ", distribution.supportedConfigs()));
			}
			// Asking for fennec.bearer is the OSGi way to say "only an
			// authenticated caller" without annotating the interface. A
			// contract that states nothing of its own is told so; one that
			// states roles keeps them. Told is a copy: the contract may be
			// the provider's own model, which others read and export too.
			if (intentsAskedFor(effective).contains(FlavorDistribution.BEARER_INTENT) && contract.getSecurity() == null
					&& !SecurityRequirements.demandsAuthentication(contract)) {
				SecurityRequirement authenticated = ServicesFactory.eINSTANCE.createSecurityRequirement();
				authenticated.setAuthenticated(true);
				contract = EcoreUtil.copy(contract);
				contract.setSecurity(authenticated);
			}
			ExportedEndpoint endpoint = distribution.export(service, contract, effective);
			done.push(endpoint);
			// The endpoint says what this call is, not everything the
			// transport could do: fennec.bearer only where the contract
			// demands a caller.
			List<String> described = intentsOf(endpoint.contract(), intents);
			String frameworkUuid = context.getProperty(Constants.FRAMEWORK_UUID);

			// An update describes the endpoint again from the service's
			// properties as they are then, with the new overrides — or the
			// ones the export was made with, when the caller passes none.
			AtomicReference<Map<String, ?>> lastOverrides = new AtomicReference<>(
					overrides == null ? null : new LinkedHashMap<>(overrides));
			Function<Map<String, ?>, LiveExport.Said> describe = changed -> {
				if (changed != null) {
					lastOverrides.set(new LinkedHashMap<>(changed));
				}
				Map<String, Object> now = effectiveProperties(reference, lastOverrides.get());
				return new LiveExport.Said(Endpoints.describe(now, reference, exportedAs, endpoint.contract(),
						endpoint.implementation(), frameworkUuid, configType, described, endpoint.properties()),
						OsgiProperties.shared(now));
			};
			LiveExport.Said said = describe.apply(null);

			// What the service says about itself in public, for whoever
			// chooses among several of a kind.
			LiveExport.replace(endpoint.implementation().getProperties(), List.of(), said.properties());
			// Who exported it, on the implementation itself and before
			// anyone hears about it. A node that both exports a contract
			// and waits for one has to be able to tell its own
			// announcement from everyone else's — otherwise it imports
			// itself, and a local call leaves the framework, crosses the
			// network and comes back to the service it started from.
			stamp(endpoint.implementation(), frameworkUuid);
			// And how a consumer in this framework calls it without the
			// network (#340): its own key, and the service behind it.
			ServiceRegistration<LocalEndpoint> local = serveLocally(endpoint.implementation(), service);
			done.push(() -> unregister(local));
			AutoCloseable inRegistry = models.add(endpoint.implementation());
			done.push(inRegistry);
			Announcement announcement = discovery.announce(endpoint);

			LiveExport live = new LiveExport(said, endpoint, announcement,
					List.of(inRegistry, () -> unregister(local), () -> context.ungetService(reference)), describe);
			complete = true;
			return live;
		} finally {
			if (!complete) {
				// In the opposite order of doing.
				done.forEach(step -> LiveExport.close(step, "undoing the export of", exportedAs.getName()));
			}
		}
	}

	/**
	 * Offers the exported service to consumers in this framework (#340):
	 * the implementation gets a key of its own, and a {@link LocalEndpoint}
	 * under that key holds the service the export already holds.
	 */
	private ServiceRegistration<LocalEndpoint> serveLocally(ServiceImplementation implementation, Object service) {
		String key = LocalEndpoint.newKey();
		LocalEndpoint.stamp(implementation, key);
		Dictionary<String, Object> properties = new Hashtable<>();
		properties.put(LocalEndpoint.PROPERTY, key);
		LocalEndpoint endpoint = call -> call.on(service);
		return context.registerService(LocalEndpoint.class, endpoint, properties);
	}

	private static void unregister(ServiceRegistration<?> registration) {
		if (registration == null) {
			return;
		}
		try {
			registration.unregister();
		} catch (IllegalStateException alreadyGone) {
			// the bundle is stopping and the framework was faster
		}
	}

	/**
	 * The service's own properties, with the caller's overrides on top.
	 *
	 * <p>Keys are compared without case, as the specification wants
	 * (122.10.10.1): an override spelled {@code MyKey} replaces
	 * {@code mykey}. Two things cannot be overridden whatever the caller
	 * says — {@code objectClass} and {@code service.id} are the
	 * framework's word about the service, not the exporter's.
	 */
	private static Map<String, Object> effectiveProperties(ServiceReference<?> reference, Map<String, ?> overrides) {
		Map<String, Object> effective = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		for (String key : reference.getPropertyKeys()) {
			effective.put(key, reference.getProperty(key));
		}
		if (overrides != null) {
			effective.putAll(overrides);
		}
		effective.put(Constants.OBJECTCLASS, reference.getProperty(Constants.OBJECTCLASS));
		effective.put(Constants.SERVICE_ID, reference.getProperty(Constants.SERVICE_ID));
		return effective;
	}

	/**
	 * The interfaces to export: what {@code service.exported.interfaces}
	 * names, or every interface the service is registered under when it
	 * says {@code *}, alone or in a list.
	 */
	private Class<?>[] contractsOf(ServiceReference<?> reference, Map<String, Object> effective) {
		Object asked = effective.get(RemoteConstants.SERVICE_EXPORTED_INTERFACES);
		String[] registered = (String[]) reference.getProperty(Constants.OBJECTCLASS);
		List<String> wanted = new ArrayList<>();
		if (asked instanceof String single) {
			Arrays.stream(single.split(",")).map(String::trim).forEach(wanted::add);
		} else if (asked instanceof String[] several) {
			wanted.addAll(List.of(several));
		} else if (asked instanceof Collection<?> several) {
			several.forEach(entry -> wanted.add(String.valueOf(entry)));
		} else {
			// 122.5.1 again: nothing says what this service is to be
			// exported as.
			throw new IllegalArgumentException(reference + " states no " + RemoteConstants.SERVICE_EXPORTED_INTERFACES);
		}

		boolean all = wanted.remove("*");
		Set<String> names = new LinkedHashSet<>(wanted);
		if (all) {
			names.addAll(List.of(registered));
		}
		List<Class<?>> contracts = new ArrayList<>(names.size());
		for (String name : names) {
			if (!List.of(registered).contains(name)) {
				// 122.5.1: an interface the service is not registered
				// under cannot be exported as it, and saying so is required.
				throw new IllegalArgumentException(
						name + " was asked to be exported, but the service is registered as "
								+ Arrays.toString(registered));
			}
			try {
				Bundle owner = reference.getBundle();
				if (owner == null) {
					return new Class<?>[0];
				}
				Class<?> contract = owner.loadClass(name);
				if (contract.isInterface() || wanted.contains(name)) {
					// The star means every interface, not every class.
					contracts.add(contract);
				}
			} catch (ClassNotFoundException | LinkageError notVisible) {
				throw new IllegalArgumentException(
						"the exporting bundle cannot see " + name + ", which it asked to be exported as",
						notVisible);
			}
		}
		return contracts.toArray(Class<?>[]::new);
	}

	/**
	 * Which configuration types the service asks to be exported under —
	 * {@code service.exported.configs} as one string (comma-separated), a
	 * list or an array. Empty when it names none: then every admin that
	 * exports answers with its own type, which is the only useful reading
	 * of silence (122.5.1 leaves the choice to the admin).
	 */
	private static List<String> configTypesOf(Map<String, Object> effective) {
		Object asked = effective.get(RemoteConstants.SERVICE_EXPORTED_CONFIGS);
		List<String> types = new ArrayList<>();
		if (asked instanceof String single) {
			Arrays.stream(single.split(",")).map(String::trim).filter(type -> !type.isEmpty()).forEach(types::add);
		} else if (asked instanceof String[] several) {
			Arrays.stream(several).map(String::trim).filter(type -> !type.isEmpty()).forEach(types::add);
		} else if (asked instanceof Collection<?> several) {
			several.forEach(entry -> types.add(String.valueOf(entry).trim()));
		}
		return types;
	}

	/**
	 * What an endpoint promises: everything the transport does, except the
	 * bearer intent where the contract does not demand a caller — an open
	 * endpoint must not be filtered for as an authenticated one.
	 */
	static List<String> intentsOf(ServiceInterface contract, List<String> promised) {
		if (SecurityRequirements.demandsAuthentication(contract)) {
			return promised;
		}
		List<String> open = new ArrayList<>(promised);
		open.remove(FlavorDistribution.BEARER_INTENT);
		return open;
	}

	/**
	 * The intents the exporter asks for — {@code service.exported.intents}
	 * and {@code .intents.extra} together, either as one string, a list
	 * or an array.
	 */
	private static Set<String> intentsAskedFor(Map<String, Object> effective) {
		Set<String> intents = new LinkedHashSet<>();
		for (String property : List.of(RemoteConstants.SERVICE_EXPORTED_INTENTS,
				RemoteConstants.SERVICE_EXPORTED_INTENTS_EXTRA)) {
			Object asked = effective.get(property);
			if (asked instanceof String single) {
				Arrays.stream(single.split("[,\\s]+")).map(String::trim).filter(s -> !s.isEmpty())
						.forEach(intents::add);
			} else if (asked instanceof String[] several) {
				intents.addAll(List.of(several));
			} else if (asked instanceof Collection<?> several) {
				several.forEach(entry -> intents.add(String.valueOf(entry)));
			}
		}
		return intents;
	}

	/**
	 * Say on the implementation which framework exported it.
	 *
	 * <p>A property rather than a field of the model: it is deployment
	 * fact, not contract, and it has to survive the wire in a form
	 * anything can read — the name is the specification's own.
	 */
	private static void stamp(ServiceImplementation implementation, String frameworkUuid) {
		if (frameworkUuid == null || frameworkUuid.isBlank()) {
			return;
		}
		StringProperty origin = ServicesFactory.eINSTANCE.createStringProperty();
		origin.setName(RsaProperties.FRAMEWORK_UUID);
		origin.setValue(frameworkUuid);
		implementation.getProperties().removeIf(
				property -> RsaProperties.FRAMEWORK_UUID.equals(property.getName()));
		implementation.getProperties().add(origin);
	}

	/** Whether the bound distribution can serve the type this admin is for. */
	private boolean serves(String type) {
		return List.of(distribution.supportedConfigs()).contains(type);
	}

	@Override
	public Collection<ExportReference> getExportedServices() {
		return registrations.exports();
	}

	/**
	 * Import an endpoint: find it in the broker, wrap it in a proxy,
	 * register the proxy here.
	 *
	 * <p>No per-flavor SPI on this side, and that is not an omission.
	 * The consumer half of the SDK already abstracts the transport — a
	 * {@link ServiceLocator} knows the flavor it was found with and the
	 * {@link ServiceProxyFactory} builds a proxy over whichever it is. The
	 * export needed a seam because serving is transport work; importing
	 * is finding and calling, and both exist.
	 *
	 * <p>{@code null} when the endpoint is not one this admin can import:
	 * not ours, or not (yet) in the broker. That is what the
	 * specification says to answer, and a topology manager treats it as
	 * "ask someone else". An import that should have worked and did not,
	 * because the broker does not answer for one, comes back as a
	 * registration with its exception.
	 */
	@Override
	public ImportRegistration importService(EndpointDescription endpoint) {
		// 122.4.2: an endpoint that names no configuration type this admin
		// speaks is not ours to import, whatever else it says. Answering
		// otherwise would claim an endpoint another admin can actually
		// reach.
		List<String> configTypes = endpoint.getConfigurationTypes();
		if (!imports) {
			// This node exports over this type and does not call over it
			// (#349): another admin, or none, imports the endpoint.
			LOG.fine(() -> "[DDSR] not importing " + endpoint.getId() + ": the admin for '" + configType
					+ "' only exports");
			return null;
		}
		if (!configTypes.contains(configType)) {
			LOG.fine(() -> "[DDSR] not importing " + endpoint.getId() + ": " + configTypes
					+ " is not a configuration type this admin speaks");
			return null;
		}
		Object contract = endpoint.getProperties().get(RsaProperties.CONTRACT);
		if (contract == null) {
			LOG.fine(() -> "[DDSR] not importing " + endpoint.getId() + ": it names no contract of ours");
			return null;
		}
		try {
			return importService(endpoint, contract.toString());
		} catch (BundleException | IOException | RuntimeException | LinkageError failure) {
			LOG.log(Level.FINE, "[DDSR] importing " + endpoint.getId() + " failed", failure);
			ImportedService failed = ImportedService.failed(endpoint, failure);
			registrations.importFailed(failed, failure);
			return failed;
		}
	}

	private ImportRegistration importService(EndpointDescription endpoint, String contract)
			throws BundleException, IOException {
		Object implementationId = endpoint.getProperties().get(RsaProperties.IMPLEMENTATION);
		List<ServiceLocator> candidates = client.consumer().find(contract, null);
		Optional<ServiceLocator> found = candidates.stream()
				.filter(locator -> implementationId == null || locator.implementation() == null
						|| implementationId.equals(locator.implementation().getImplementationId()))
				.findFirst();
		if (found.isEmpty()) {
			LOG.info("[DDSR] not importing " + endpoint.getId() + ": the broker lists " + candidates.size()
					+ " registration(s) of " + contract + candidates.stream()
							.map(locator -> locator.implementation() == null ? "?"
									: locator.implementation().getImplementationId())
							.toList()
					+ ", none of them " + implementationId);
			return null;
		}

		ImportedService imported = new ImportedService(endpoint, found.get(), proxies, registrations::importUpdated,
				gone -> {
					myImports.remove(gone);
					registrations.importClosed(gone);
				},
				// Letting go of the acquisition is what lets a drain finish
				// (#24). Best effort: a client that is already shutting down
				// has nothing left to tell.
				reference -> {
					try {
						client.consumer().release(reference);
					} catch (RuntimeException goingAway) {
						LOG.log(Level.FINE, "[DDSR] releasing " + reference + " failed", goingAway);
					}
				});
		myImports.add(imported);
		try {
			imported.register(ProxyHost.in(context).getBundleContext());
			if (closed) {
				throw new IllegalStateException("the bundle that imports let go of the remote service admin");
			}
		} catch (BundleException | IOException | RuntimeException failure) {
			imported.close();
			throw failure;
		}
		registrations.imported(imported);
		LOG.info("[DDSR] imported " + endpoint.getId() + " as " + endpoint.getInterfaces());
		return imported;
	}

	@Override
	public Collection<ImportReference> getImportedEndpoints() {
		return registrations.imports();
	}
}
