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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.common.SecurityRequirements;
import org.eclipse.fennec.services.rsa.spi.FlavorDistribution;
import org.eclipse.fennec.services.rsa.spi.OsgiProperties;
import org.eclipse.fennec.services.rsa.spi.RsaProperties;
import org.eclipse.fennec.services.rsa.spi.ServiceDiscovery;
import org.eclipse.fennec.services.rsa.upkeep.Attempts;
import org.eclipse.fennec.services.rsa.upkeep.Upkeep;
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
		adminsChanged();
	}

	void removeAdmin(RemoteServiceAdmin admin) {
		admins.remove(admin);
		// Its imports went with it; another admin may take the endpoints.
		adminsChanged();
	}

	private void adminsChanged() {
		standing().forEach(watch -> watch.imports.adminsChanged());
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
		standing().forEach(watch -> watch.subscribeTo(discovery));
	}

	void removeDiscovery(ServiceDiscovery discovery) {
		discoveries.remove(discovery);
		standing().forEach(watch -> watch.unsubscribeFrom(discovery));
	}

	private final List<ServiceDiscovery> discoveries = new CopyOnWriteArrayList<>();

	/** Package-private: tests wire the two collaborators by hand. */
	ImportWhatIsAskedFor with(RemoteServiceAdmin admin, ServiceDiscovery watching) {
		admins.add(admin);
		discoveries.add(watching);
		return this;
	}

	/** What somebody waits for: the interface it binds, and the contract that is behind it. */
	private record Wanted(String interfaceName, String contractName) {
	}

	/**
	 * Every listener that waits for something that may be remote, and for
	 * what. Remembered also while the policy is manual or does not allow the
	 * interface, because the framework reports a listener once. Guarded by {@link #watches}.
	 */
	private final Map<ListenerInfo, Set<Wanted>> asking = new LinkedHashMap<>();

	/**
	 * One watch per interface and contract asked for, however many listeners
	 * ask. Guarded by itself, and only for as long as it takes to note who
	 * asks: starting a watch imports what is there already, which activates the
	 * consumers waiting for it, and they run code that is not ours. One that
	 * opened a connection came back here from another thread and both waited for
	 * each other forever.
	 */
	private final Map<Wanted, Watch> watches = new LinkedHashMap<>();

	private List<Watch> standing() {
		synchronized (watches) {
			return List.copyOf(watches.values());
		}
	}

	/** Package-private so that tests need not wait. */
	Attempts.Pace pace = Attempts.Pace.DEFAULT;

	private volatile boolean manual;

	private volatile ImportableInterfaces importable = ImportableInterfaces.ALL;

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
		// Either of them: the general one means that nothing happens on its own.
		manual = TopologyPolicy.MANUAL.equals(policy.policy())
				|| TopologyPolicy.MANUAL.equals(policy.import_policy());
		importable = ImportableInterfaces.of(policy.import_interfaces());
		closeWhatIsNotAllowed();
		if (manual) {
			LOG.info("[DDSR] topology policy is manual — nothing is imported on its own");
			// Whatever is already watched stays: dropping it would
			// unregister proxies a consumer is using, and manual means
			// "start nothing new", not "take away what runs".
			return;
		}
		if (importable.unlimited()) {
			LOG.warning("[DDSR] every interface somebody waits for here may be served by another node — "
					+ "import.interfaces names those that are meant to be");
		}
		if (!importable.neverRemote().isEmpty()) {
			LOG.warning("[DDSR] import.interfaces names " + importable.neverRemote()
					+ ", which belong to the platform or to a part of a node and are never imported");
		}
		List<ListenerInfo> remembered;
		synchronized (watches) {
			remembered = List.copyOf(asking.keySet());
		}
		added(remembered);
	}

	/**
	 * An interface that was taken off the list must not stay in somebody
	 * else's hands until the next start. That is where it differs from the
	 * policy, which only says whether anything new is imported.
	 */
	private void closeWhatIsNotAllowed() {
		List<Watch> ended = new ArrayList<>();
		synchronized (watches) {
			watches.values().removeIf(watch -> !importable.allows(watch.interfaceName) && ended.add(watch));
		}
		ended.forEach(watch -> {
			LOG.info("[DDSR] " + watch.interfaceName + " is not in import.interfaces any more; its imports are closed");
			watch.close();
		});
	}

	@Override
	public void added(Collection<ListenerInfo> listeners) {
		List<Watch> started = new ArrayList<>();
		for (ListenerInfo listener : listeners) {
			Set<Wanted> wanted = wantedBy(listener);
			if (wanted.isEmpty()) {
				continue;
			}
			synchronized (watches) {
				if (listener.isRemoved()) {
					// Its removal may have come and gone on another thread.
					continue;
				}
				asking.put(listener, wanted);
				for (Wanted what : wanted) {
					Watch watch = watches.get(what);
					if (watch == null && !manual && !importable.allows(what.interfaceName())) {
						LOG.fine(() -> "[DDSR] " + what.interfaceName()
								+ " is wanted here and not looked up: import.interfaces does not name it");
					} else if (watch == null && !manual) {
						watch = new Watch(what);
						watches.put(what, watch);
						started.add(watch);
					}
					if (watch != null) {
						watch.listeners.add(listener);
					}
				}
			}
		}
		started.forEach(Watch::start);
	}

	@Override
	public void removed(Collection<ListenerInfo> listeners) {
		List<Watch> ended = new ArrayList<>();
		synchronized (watches) {
			for (ListenerInfo listener : listeners) {
				for (Wanted what : asking.getOrDefault(listener, Set.of())) {
					Watch watch = watches.get(what);
					if (watch != null && watch.listeners.remove(listener) && watch.listeners.isEmpty()) {
						// Nobody is waiting for it any more. What was imported
						// for them goes too — an imported service without a
						// consumer is only a proxy that will never be called.
						watches.remove(what);
						ended.add(watch);
					}
				}
				asking.remove(listener);
			}
		}
		ended.forEach(Watch::close);
	}

	@Deactivate
	void deactivate() {
		List<Watch> ended;
		synchronized (watches) {
			ended = List.copyOf(watches.values());
			watches.clear();
			asking.clear();
		}
		ended.forEach(Watch::close);
	}

	/** What a listener waits for that another framework could offer. */
	private static Set<Wanted> wantedBy(ListenerInfo listener) {
		if (listener.getFilter() == null || listener.isRemoved()) {
			return Set.of();
		}
		BundleContext context = listener.getBundleContext();
		if (context != null && context.getBundle().getBundleId() == Constants.SYSTEM_BUNDLE_ID) {
			// The system bundle's listeners are the framework's own.
			return Set.of();
		}
		Set<Wanted> wanted = new LinkedHashSet<>();
		Matcher interfaces = OBJECT_CLASS.matcher(listener.getFilter());
		while (interfaces.find()) {
			String interfaceName = interfaces.group(1);
			if (RemoteInterfaces.mayBeRemote(interfaceName)) {
				wanted.add(new Wanted(interfaceName, contractNameOf(listener.getFilter(), interfaceName)));
			} else {
				LOG.fine(() -> "[DDSR] " + interfaceName + " is not looked up at the broker: it belongs to the platform"
						+ " or to a part of a node");
			}
		}
		return wanted;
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
	 * a subscription per discovery, each of which may know a different
	 * provider, and one import per registration they report.
	 */
	private final class Watch implements Upkeep.Work<ServiceDiscovery, AutoCloseable> {

		final String interfaceName;
		final String contractName;
		/** Who asks. Guarded by {@link ImportWhatIsAskedFor#watches}. */
		final Set<ListenerInfo> listeners = new HashSet<>();
		final Imports imports = new Imports(admins, pace);
		private final Upkeep<ServiceDiscovery, AutoCloseable> subscriptions = new Upkeep<>(this, pace);
		/** Which discoveries report a registration: it is there for as long as one of them does. */
		private final Map<String, Set<ServiceDiscovery>> reported = new ConcurrentHashMap<>();

		/** Only remembers; {@link #start()} is what asks and imports. */
		Watch(Wanted wanted) {
			this.interfaceName = wanted.interfaceName();
			this.contractName = wanted.contractName();
		}

		void start() {
			LOG.info("[DDSR] " + interfaceName + " is wanted here — watching for " + contractName);
			discoveries.forEach(this::subscribeTo);
		}

		/** Once per discovery, whether it was there first or this watch. */
		void subscribeTo(ServiceDiscovery discovery) {
			subscriptions.want(idOf(discovery), discovery);
			if (!discoveries.contains(discovery)) {
				unsubscribeFrom(discovery);
			}
		}

		void unsubscribeFrom(ServiceDiscovery discovery) {
			subscriptions.drop(idOf(discovery));
			// Nobody would say any more when these go.
			reported.forEach((referenceId, reporters) -> {
				if (reporters.remove(discovery) && reporters.isEmpty()) {
					gone(referenceId);
				}
			});
		}

		private static String idOf(ServiceDiscovery discovery) {
			return discovery.getClass().getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(discovery));
		}

		@Override
		public AutoCloseable open(String id, ServiceDiscovery discovery) {
			return discovery.watch(contractName, new ServiceDiscovery.DiscoveryListener() {

				@Override
				public void appeared(String referenceId, ServiceImplementation implementation) {
					reported.computeIfAbsent(referenceId, unknown -> ConcurrentHashMap.newKeySet()).add(discovery);
					want(referenceId, implementation);
				}

				@Override
				public void changed(String referenceId, ServiceImplementation implementation) {
					if (reported.containsKey(referenceId)) {
						want(referenceId, implementation);
					}
				}

				@Override
				public void gone(String referenceId) {
					Watch.this.gone(referenceId);
				}
			});
		}

		@Override
		public boolean update(String id, AutoCloseable subscription, ServiceDiscovery discovery) {
			return true;
		}

		@Override
		public void close(String id, AutoCloseable subscription) throws Exception {
			subscription.close();
		}

		@Override
		public String describe(String id) {
			return "watching for " + contractName;
		}

		private void want(String referenceId, ServiceImplementation implementation) {
			if (ours(implementation)) {
				// This framework's own export, heard back through the
				// registry. Importing it would send a local call out over
				// the network and back to the service it started from —
				// and would hide the local one behind a proxy while doing
				// it.
				LOG.fine(() -> "[DDSR] not importing " + referenceId + ": this framework exported it");
				return;
			}
			imports.want(describe(referenceId, implementation));
		}

		private void gone(String referenceId) {
			reported.remove(referenceId);
			if (imports.imported().contains(referenceId)) {
				LOG.info("[DDSR] " + referenceId + " is gone; its import is closed");
			}
			imports.drop(referenceId);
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
			// What the service says about itself, for a filter to find it by
			// (100.3). Names differ by more than case, or the description
			// is refused.
			Map<String, Object> properties = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
			properties.putAll(OsgiProperties.sharedBy(implementation.getProperties()));
			properties.put(Constants.OBJECTCLASS, new String[] { interfaceName });
			properties.put(RemoteConstants.ENDPOINT_ID, referenceId);
			properties.put(RemoteConstants.SERVICE_IMPORTED_CONFIGS, configTypesOf(implementation));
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

		/** One type per flavor kind it is offered over: a node that speaks one of them can call it. */
		private static String[] configTypesOf(ServiceImplementation implementation) {
			// The flavor kind, lower-cased under our prefix: fennec.rest,
			// fennec.mqtt. Same spelling the distribution providers use.
			String[] types = implementation.getFlavors().stream().map(ServiceFlavor::getKind)
					.filter(Objects::nonNull)
					.map(kind -> "fennec." + kind.getLiteral().toLowerCase(Locale.ROOT))
					.distinct()
					.toArray(String[]::new);
			return types.length == 0 ? new String[] { "fennec.rest" } : types;
		}

		void close() {
			subscriptions.close();
			imports.close();
		}
	}

	/** For tests: what is currently watched. */
	List<String> watched() {
		return standing().stream().map(watch -> watch.interfaceName).toList();
	}
}
