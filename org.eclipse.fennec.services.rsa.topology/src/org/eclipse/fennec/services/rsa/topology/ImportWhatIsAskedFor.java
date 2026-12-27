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

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.common.SecurityRequirements;
import org.eclipse.fennec.services.rsa.spi.FlavorDistribution;
import org.eclipse.fennec.services.rsa.spi.RsaProperties;
import org.eclipse.fennec.services.rsa.spi.ServiceDiscovery;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.hooks.service.ListenerHook;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.remoteserviceadmin.EndpointDescription;
import org.osgi.service.remoteserviceadmin.ImportRegistration;
import org.osgi.service.remoteserviceadmin.RemoteConstants;
import org.osgi.service.remoteserviceadmin.RemoteServiceAdmin;

/**
 * Imports what somebody in this framework is waiting for.
 *
 * <p>The framework already knows who wants what: every service listener
 * carries a filter, and a {@link ListenerHook} sees them all. An
 * interface that appears in one is an interface a bundle would bind to
 * if it existed — so discovery is asked for its contract, and whatever
 * turns up is imported. Nothing is imported that nobody asked for, and
 * nothing has to be configured to say who is interested. This is the
 * mechanism the specification describes, and the one Aries uses.
 *
 * <p>The contract's name is derived from the interface the way the
 * export side derives it from a service: the simple name, unless the
 * listener's filter also names {@code ddsr.contract}.
 */
@Component(service = ListenerHook.class, immediate = true, configurationPid = TopologyPolicy.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE)
public class ImportWhatIsAskedFor implements ListenerHook {

	private static final Logger LOG = Logger.getLogger(ImportWhatIsAskedFor.class.getName());

	/** {@code (objectClass=some.Interface)} inside a filter, however nested. */
	private static final Pattern OBJECT_CLASS = Pattern.compile("\\(" + Constants.OBJECTCLASS + "=([^)*]+)\\)");

	/** {@code (ddsr.contract=Name)} inside a filter, when a listener says so. */
	private static final Pattern CONTRACT = Pattern.compile("\\(" + RsaProperties.CONTRACT + "=([^)*]+)\\)");

	/**
	 * Interfaces that are never remote, however many listeners wait for
	 * them. Framework and specification services are this framework's
	 * own by definition, and the broker's own API is what discovery runs
	 * over — importing a proxy of it beside the client's HTTP proxy would
	 * give the SDK two of everything. The first run of this component
	 * did exactly that.
	 */
	private static final List<String> NEVER_REMOTE = List.of(
			"org.osgi.",
			"org.apache.felix.",
			"org.eclipse.fennec.services.broker.core.",
			"org.eclipse.fennec.services.client.",
			"org.eclipse.fennec.services.rsa.");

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
		// Discovery reports a provider once. Whatever appeared while no
		// admin could take it has been waiting since, and this is the only
		// moment anyone comes back to it.
		watches.values().forEach(Watch::importWhatIsWaiting);
	}

	void removeAdmin(RemoteServiceAdmin admin) {
		admins.remove(admin);
	}

	private final List<RemoteServiceAdmin> admins = new CopyOnWriteArrayList<>();

	/**
	 * Every discovery, for the same reason: one per flavor, coming and
	 * going with its transport. A watch is placed on all of them.
	 */
	@Reference(name = "discoveries", cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC)
	void addDiscovery(ServiceDiscovery discovery) {
		discoveries.add(discovery);
		// A watch subscribes to the discoveries that exist when it is
		// created. One that comes up afterwards knows providers the others
		// do not, so every standing watch subscribes to it too.
		watches.values().forEach(watch -> watch.subscribeTo(discovery));
	}

	void removeDiscovery(ServiceDiscovery discovery) {
		discoveries.remove(discovery);
		watches.values().forEach(watch -> watch.subscribed.remove(discovery));
	}

	private final List<ServiceDiscovery> discoveries = new CopyOnWriteArrayList<>();

	/** Package-private: tests wire the two collaborators by hand. */
	ImportWhatIsAskedFor with(RemoteServiceAdmin admin, ServiceDiscovery watching) {
		admins.add(admin);
		discoveries.add(watching);
		return this;
	}

	/** One watch per interface asked for, however many listeners ask. */
	private final Map<String, Watch> watches = new ConcurrentHashMap<>();

	private volatile boolean manual;

	/** This framework, so that its own exports can be told apart. */
	private String frameworkUuid;

	@Activate
	void activate(BundleContext context, TopologyPolicy policy) {
		this.frameworkUuid = context.getProperty(Constants.FRAMEWORK_UUID);
		apply(policy);
	}

	/** See the export side: a configuration update is taken, not died of (#107). */
	@Modified
	void modified(TopologyPolicy policy) {
		apply(policy);
	}

	private void apply(TopologyPolicy policy) {
		manual = TopologyPolicy.MANUAL.equals(policy.policy());
		if (manual) {
			LOG.info("[DDSR] topology policy is manual — nothing is imported on its own");
			// Whatever is already watched stays: dropping it would
			// unregister proxies a consumer is using, and manual means
			// "start nothing new", not "take away what runs".
		}
	}

	@Override
	public void added(Collection<ListenerInfo> listeners) {
		if (manual) {
			return;
		}
		for (ListenerInfo listener : listeners) {
			if (listener.isRemoved() || listener.getFilter() == null) {
				continue;
			}
			if (listener.getBundleContext() != null && listener.getBundleContext().getBundle().getBundleId() == 0) {
				// The system bundle's listeners are the framework's own.
				continue;
			}
			Matcher interfaces = OBJECT_CLASS.matcher(listener.getFilter());
			while (interfaces.find()) {
				String interfaceName = interfaces.group(1);
				if (NEVER_REMOTE.stream().anyMatch(interfaceName::startsWith)) {
					continue;
				}
				// The increment belongs with the lookup, not after it: the
				// count decides when a watch and every import under it are
				// closed, and a lost increment closed them under a live
				// consumer (#124).
				AtomicReference<Watch> created = new AtomicReference<>();
				Watch watch = watches.computeIfAbsent(interfaceName, name -> {
					created.set(new Watch(name, contractNameOf(listener.getFilter(), name)));
					return created.get();
				});
				watch.listeners.incrementAndGet();
				// Started outside the map's lock: starting imports what is
				// there already, which activates the consumers waiting for
				// it, and they run code that is not ours. One that opened a
				// connection came back here from another thread and both
				// waited for each other forever.
				if (watch == created.get()) {
					start(watch);
				}
			}
		}
	}

	private void start(Watch watch) {
		try {
			watch.start();
		} catch (RuntimeException failure) {
			// The next listener tries again, instead of finding a watch
			// that hears nothing.
			watches.remove(watch.interfaceName, watch);
			watch.close();
			throw failure;
		}
	}

	@Override
	public void removed(Collection<ListenerInfo> listeners) {
		for (ListenerInfo listener : listeners) {
			if (listener.getFilter() == null) {
				continue;
			}
			Matcher interfaces = OBJECT_CLASS.matcher(listener.getFilter());
			while (interfaces.find()) {
				Watch watch = watches.get(interfaces.group(1));
				if (watch != null && watch.listeners.decrementAndGet() <= 0) {
					// Nobody is waiting for it any more. What was imported
					// for them goes too — an imported service without a
					// consumer is only a proxy that will never be called.
					watches.remove(watch.interfaceName);
					watch.close();
				}
			}
		}
	}

	@Deactivate
	void deactivate() {
		watches.values().forEach(Watch::close);
		watches.clear();
	}

	private static String contractNameOf(String filter, String interfaceName) {
		Matcher stated = CONTRACT.matcher(filter);
		if (stated.find()) {
			return stated.group(1);
		}
		int lastDot = interfaceName.lastIndexOf('.');
		return lastDot < 0 ? interfaceName : interfaceName.substring(lastDot + 1);
	}

	/**
	 * Everything that is imported because one interface was asked for:
	 * the discovery watch, and one import per registration it reported.
	 */
	private final class Watch implements ServiceDiscovery.DiscoveryListener {

		final String interfaceName;
		final String contractName;
		final AtomicInteger listeners = new AtomicInteger();
		private final Map<String, ImportRegistration> imports = new ConcurrentHashMap<>();
		/** What appeared while no admin could take it. */
		private final Map<String, ServiceImplementation> waiting = new ConcurrentHashMap<>();
		/** One subscription per discovery: each may know a different provider. */
		private final List<AutoCloseable> subscriptions = new CopyOnWriteArrayList<>();
		/** The discoveries subscribed to: one may arrive while the watch starts. */
		private final Set<ServiceDiscovery> subscribed = ConcurrentHashMap.newKeySet();
		private volatile boolean closed;

		/** Only remembers; {@link #start()} is what asks and imports. */
		Watch(String interfaceName, String contractName) {
			this.interfaceName = interfaceName;
			this.contractName = contractName;
		}

		void start() {
			LOG.info("[DDSR] " + interfaceName + " is wanted here — watching for " + contractName);
			discoveries.forEach(this::subscribeTo);
		}

		@Override
		public void appeared(String referenceId, ServiceImplementation implementation) {
			if (imports.containsKey(referenceId)) {
				return;
			}
			if (ours(implementation)) {
				// This framework's own export, heard back through the
				// registry. Importing it would send a local call out over
				// the network and back to the service it started from —
				// and would hide the local one behind a proxy while doing
				// it.
				LOG.fine(() -> "[DDSR] not importing " + referenceId + ": this framework exported it");
				return;
			}
			// Claimed before the slow part. A discovery replays what it
			// already knows and then subscribes, so the replay thread and
			// the event thread overlap by design — both used to import,
			// and the loser's registration became a proxy nothing could
			// close (#124).
			if (!importing.add(referenceId)) {
				return;
			}
			try {
				// Whichever admin speaks this endpoint's configuration type
				// takes it; the others answer null.
				for (RemoteServiceAdmin admin : admins) {
					ImportRegistration imported = admin.importService(describe(referenceId, implementation));
					if (imported != null) {
						waiting.remove(referenceId);
						if (withdrawnWhileImporting.remove(referenceId)) {
							// It went away while we were importing it, and
							// discovery says a provider is gone only once.
							closeQuietly(referenceId, imported);
							return;
						}
						imports.put(referenceId, imported);
						if (closed && imports.remove(referenceId, imported)) {
							closeQuietly(referenceId, imported);
						}
						return;
					}
				}
				// Nobody could, for now. Remembered rather than dropped: the
				// admin for this flavor is a component like any other and may
				// still be bringing its transports up.
				waiting.put(referenceId, implementation);
			} finally {
				importing.remove(referenceId);
			}
		}

		/** Reference ids currently being imported by this watch. */
		private final Set<String> importing = ConcurrentHashMap.newKeySet();

		/** Ids reported gone while their import was still in flight. */
		private final Set<String> withdrawnWhileImporting = ConcurrentHashMap.newKeySet();

		private void closeQuietly(String referenceId, ImportRegistration imported) {
			try {
				imported.close();
				LOG.fine(() -> "[DDSR] " + referenceId + " went away while it was being imported");
			} catch (RuntimeException failure) {
				LOG.log(Level.WARNING, "[DDSR] closing the import of " + referenceId + " failed", failure);
			}
		}

		/** Offer everything that is still waiting to the admins there are now. */
		void importWhatIsWaiting() {
			Map<String, ServiceImplementation> pending = Map.copyOf(waiting);
			pending.forEach(this::appeared);
		}

		/** Once per discovery, whether it was there first or this watch. */
		void subscribeTo(ServiceDiscovery discovery) {
			if (closed || !subscribed.add(discovery)) {
				return;
			}
			subscriptions.add(discovery.watch(contractName, this));
			if (closed) {
				unsubscribe();
			}
		}

		@Override
		public void changed(String referenceId, ServiceImplementation implementation) {
			ImportRegistration imported = imports.get(referenceId);
			if (imported != null && !imported.update(describe(referenceId, implementation))) {
				// Update is not implemented yet (#96). Re-importing here
				// would make the service flicker for its consumers; the
				// locator underneath already follows the change on its
				// own, so the proxy keeps working. Nothing to do.
				LOG.fine(() -> "[DDSR] " + referenceId + " changed; the proxy follows it through its locator");
			}
		}

		@Override
		public void gone(String referenceId) {
			waiting.remove(referenceId);
			if (importing.contains(referenceId)) {
				withdrawnWhileImporting.add(referenceId);
			}
			ImportRegistration imported = imports.remove(referenceId);
			if (imported != null) {
				imported.close();
				LOG.info("[DDSR] " + referenceId + " is gone; its import is closed");
			}
		}

		/**
		 * The endpoint as the RSA core reads it. Built here, on the
		 * consumer side, from what discovery knows — which is the model,
		 * not the exporter's service reference. The interface name is
		 * the one that was asked for: that is the only place it exists
		 * on this side, and the reason a listener's filter is where an
		 * import starts.
		 */
		private EndpointDescription describe(String referenceId, ServiceImplementation implementation) {
			Map<String, Object> properties = new LinkedHashMap<>();
			properties.put(Constants.OBJECTCLASS, new String[] { interfaceName });
			properties.put(RemoteConstants.ENDPOINT_ID, referenceId);
			properties.put(RemoteConstants.SERVICE_IMPORTED_CONFIGS, new String[] { configTypeOf(implementation) });
			properties.put(RsaProperties.CONTRACT, contractName);
			if (implementation.getImplementationId() != null) {
				properties.put(RsaProperties.IMPLEMENTATION, implementation.getImplementationId());
			}
			// What the call is: osgi.basic and osgi.async always — a proxy
			// answers later for every method that declares a holder — and
			// fennec.bearer where the
			// contract demands a caller — reflected so that a consumer can
			// filter on it like on any specification-conformant endpoint
			// (SECURITY.md §6). The proxy shows this node's token either way.
			properties.put(RemoteConstants.SERVICE_INTENTS, intentsOf(implementation));
			String origin = frameworkOf(implementation);
			if (origin != null) {
				// Carried through, so that everything downstream — an
				// admin, a listener, a log — can see where this came from
				// under the name the specification gives it.
				properties.put(RemoteConstants.ENDPOINT_FRAMEWORK_UUID, origin);
			}
			return new EndpointDescription(properties);
		}

		static String[] intentsOf(ServiceImplementation implementation) {
			boolean guarded = implementation.getServiceInterfaces().stream()
					.anyMatch(SecurityRequirements::demandsAuthentication);
			return guarded
					? new String[] { "osgi.basic", FlavorDistribution.ASYNC_INTENT, FlavorDistribution.BEARER_INTENT }
					: new String[] { "osgi.basic", FlavorDistribution.ASYNC_INTENT };
		}

		/** Whether this framework is the one that exported it. */
		private boolean ours(ServiceImplementation implementation) {
			String origin = frameworkOf(implementation);
			return origin != null && origin.equals(frameworkUuid);
		}

		/** Which framework announced it, when it said. */
		private static String frameworkOf(ServiceImplementation implementation) {
			for (Property property : implementation.getProperties()) {
				if (RsaProperties.FRAMEWORK_UUID.equals(property.getName())
						&& property instanceof StringProperty origin) {
					return origin.getValue();
				}
			}
			return null;
		}

		private static String configTypeOf(ServiceImplementation implementation) {
			// The flavor kind, lower-cased under our prefix: fennec.rest,
			// fennec.mqtt. Same spelling the distribution providers use.
			return implementation.getFlavors().isEmpty() || implementation.getFlavors().get(0).getKind() == null
					? "fennec.rest"
					: "fennec." + implementation.getFlavors().get(0).getKind().getLiteral().toLowerCase();
		}

		void close() {
			closed = true;
			imports.forEach((referenceId, imported) -> {
				if (imports.remove(referenceId, imported)) {
					imported.close();
				}
			});
			unsubscribe();
		}

		private void unsubscribe() {
			for (AutoCloseable subscription : subscriptions) {
				if (!subscriptions.remove(subscription)) {
					continue;
				}
				try {
					subscription.close();
				} catch (Exception failure) {
					LOG.log(Level.WARNING, "[DDSR] stopping the watch for " + contractName + " failed", failure);
				}
			}
		}
	}

	/** For tests: what is currently watched. */
	List<String> watched() {
		return List.copyOf(watches.keySet());
	}
}
