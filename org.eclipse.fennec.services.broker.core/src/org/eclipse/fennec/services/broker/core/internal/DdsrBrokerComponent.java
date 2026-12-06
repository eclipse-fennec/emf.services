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

package org.eclipse.fennec.services.broker.core.internal;

import java.nio.file.Paths;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.EValidator;
import org.eclipse.fennec.services.models.ModelSource;
import org.eclipse.fennec.services.ConsumerCapability;
import org.eclipse.fennec.services.ConsumerSession;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.RemoteServiceRegistry;
import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServiceRegistration;
import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.eclipse.fennec.services.broker.core.BrokerImplementations;
import org.eclipse.fennec.services.broker.core.BrokerLookup;
import org.eclipse.fennec.services.broker.core.BrokerSessions;
import org.eclipse.fennec.services.broker.core.DdsrBroker;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.eclipse.fennec.services.broker.core.EventSink;
import org.eclipse.fennec.services.broker.core.LookupBackend;
import org.eclipse.fennec.services.runtime.BrokerRuntime;
import org.eclipse.fennec.services.runtime.BrokerRuntimeDTO;
import org.eclipse.fennec.services.runtime.ChangeCountPublisher;
import org.eclipse.fennec.services.runtime.LinkState;
import org.eclipse.fennec.services.runtime.LinkStates;
import org.eclipse.fennec.services.common.FrameworkShutdown;
import org.osgi.framework.BundleContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * OSGi DS adapter that exposes a {@link DdsrBrokerImpl} as a
 * {@link DdsrBroker} service. Thin wrapper: configuration reading
 * and the binding of the pluggable {@link LookupBackend} live here;
 * the actual logic lives in {@link DdsrBrokerImpl}, which has no
 * OSGi imports.
 *
 * <p>The broker always has a backend: {@link InMemoryLookupBackend} is
 * registered as the default, and one that outranks it — or is named
 * through {@code broker.backend.target} — is used instead.
 */
@Component(
		service = { DdsrBroker.class, BrokerCatalog.class, BrokerImplementations.class, BrokerLookup.class,
				BrokerSessions.class },
		// The broker is the provider of its own three contracts, so it
		// says so the way every provider does. This is what the generic
		// REST distribution looks it up by (#76) — one service, three
		// contracts, because that is what it is.
		// Two of the three, not three. The lookup's REST surface spreads
		// a ConsumerCapability over query parameters, so the object that
		// has the signature the contract describes is an adapter in
		// broker.rest — and it carries the property (#88).
		property = {
				"ddsr.contract=BrokerCatalog",
				"ddsr.contract=BrokerImplementations",
				// Where payload models come from (#256): the broker's own
				// store unless the configuration names another source.
				"models.target=(" + ModelSource.PROPERTY + "=embedded)",
				// The validation gate's engine (#321): the broker does not
				// start before the OCL delegate is there, so nothing is
				// taken in unchecked during start-up. A launch without the
				// engine says so with invariants.cardinality.minimum=0.
				"invariants.target=(emf.configuratorName=" + Invariants.OCL_DELEGATE + ")",
				"invariants.cardinality.minimum:Integer=1" },
		configurationPid = "org.eclipse.fennec.services.broker.core",
		immediate = true)
@Designate(ocd = DdsrBrokerComponent.Config.class)
public final class DdsrBrokerComponent implements DdsrBroker {

	private static final Logger LOG = Logger.getLogger(DdsrBrokerComponent.class.getName());

	@ObjectClassDefinition(name = "DDSR Broker Core", description = "Configuration for the in-memory DDSR broker")
	public @interface Config {

		@AttributeDefinition(
				name = "Snapshot path",
				description = "File system path of the XMI snapshot. Persisted synchronously after each mutation.",
				required = false)
		String snapshot_path() default "./broker-state.xmi";

		@AttributeDefinition(
				name = "Session expiry (seconds)",
				description = "A consumer session expires this long after its last PUT (renewal interval "
						+ "should be half of it, per UPDATE_POLICY/ACQUISITION: 600s renew, 1200s expire). "
						+ "The expiry sweep runs at a quarter of this value. 0 disables expiry.",
				required = false)
		long session_expiry_seconds() default 1200;

		@AttributeDefinition(
				name = "Session expiry after a lost event connection (seconds)",
				description = "A consumer whose event connection went away loses its session this long "
						+ "afterwards, instead of waiting out the full expiry. An open connection is a "
						+ "free presence signal, so losing it is worth noticing sooner; a reconnect or a "
						+ "fresh PUT clears it, and the client reconnects within seconds, so this has to "
						+ "stay comfortably above that. Only transports the broker sees a connection for "
						+ "report this at all. 0 disables the shortcut.",
				required = false)
		long session_disconnect_grace_seconds() default 60;

		@AttributeDefinition(
				name = "Cold cache after (seconds)",
				description = "Optional storage policy (ACQUISITION.md \u00a710): a registration that held "
						+ "no lease and saw no lookup on its interfaces for this long is parked on disk "
						+ "but stays discoverable (the next lookup rehydrates it). The sweep runs at a "
						+ "quarter of this value. 0 (default) disables the policy.",
				required = false)
		long cold_after_seconds() default 0;

		@AttributeDefinition(
				name = "Cutover grace (seconds)",
				description = "UPDATE_POLICY.md \u00a72.3: failover window of a HARD_CUTOVER when the successor "
						+ "leaves cutoverGraceMillis at 0. Both versions stay visible during the window.",
				required = false)
		long cutover_grace_seconds() default 30;

		@AttributeDefinition(
				name = "Update-policy sweep (seconds)",
				description = "How often pending DEPRECATE_AND_DRAIN drains and HARD_CUTOVER windows are "
						+ "checked (UPDATE_POLICY.md \u00a72). 0 disables the sweep; policies are then never advanced.",
				required = false)
		long policy_sweep_seconds() default 5;

		@AttributeDefinition(
				name = "Provider-liveness sweep (seconds)",
				description = "How often registrations whose provider promised heartbeats are checked "
						+ "for silence (#52, UPDATE_POLICY.md \u00a74). A registration is retired with "
						+ "PROVIDER_LOST after two missed heartbeats. 0 disables the sweep; heartbeats are "
						+ "then accepted but never enforced.",
				required = false)
		long liveness_sweep_seconds() default 5;

		@AttributeDefinition(
				name = "Domain",
				description = "The one tenant or topology this broker serves (SECURITY.md \u00a73), written "
						+ "onto every registration and session. Which callers belong to it is decided by the "
						+ "token verifier's issuer and audience, so a token of another domain is refused "
						+ "before it gets here. Empty is the single default domain.",
				required = false)
		String domain() default "";

		@AttributeDefinition(name = "Payload models: strict", description = "Refuse a contract whose slots are "
				+ "typed with a payload model it does not pin in its models (#256). Pinned models must resolve "
				+ "in the model source either way.")
		boolean models_strict() default false;

		@AttributeDefinition(name = "Payload models: source", description = "Filter selecting the ModelSource: "
				+ "(fennec.models=embedded) for the broker's own store, (fennec.models=atlas) for the Model Atlas.")
		String models_target() default "(" + ModelSource.PROPERTY + "=embedded)";

		@AttributeDefinition(name = "Payload models: largest model", description = "How many bytes of a model "
				+ "PUT /models reads before it refuses the model with 413. Zero leaves the default of one "
				+ "megabyte.", required = false)
		long models_max_bytes() default 0;

		@AttributeDefinition(name = "Invariants: engine", description = "Filter selecting the OCL validation "
				+ "delegate the validation gate asks; the broker waits for it before it takes anything in.",
				required = false)
		String invariants_target() default "(emf.configuratorName=" + Invariants.OCL_DELEGATE + ")";

		@AttributeDefinition(name = "Invariants: required", description = "1 (the default): the broker waits "
				+ "for the OCL engine. 0: a launch without the engine, whose broker takes documents with the "
				+ "model's invariants NOT checked and says so in the log.", required = false)
		int invariants_cardinality_minimum() default 1;
	}

	/**
	 * The index behind every lookup. Mandatory and static, because the
	 * broker is built around the one it was activated with: a backend
	 * swapped underneath it would be bound here and never asked. Greedy,
	 * because this is the one case greediness is for — a default that is
	 * always there and a better one that may be installed later; the
	 * broker is then rebuilt on it and indexes its registrations again.
	 */
	@Reference(name = "broker.backend", policyOption = ReferencePolicyOption.GREEDY)
	private LookupBackend lookup;

	/**
	 * The engine of the validation gate (#321). Unary and static, with a
	 * minimum cardinality of one from the component's own properties: the
	 * broker is not activated before the delegate is there, so its result
	 * no longer depends on whether emf.osgi's whiteboard put the delegate
	 * into EMF's registry before the first publish. Optional only for a
	 * launch that states {@code invariants.cardinality.minimum=0} — the
	 * honest "not checked" of a runtime without the engine (#7). Greedy, so
	 * such a broker takes an engine that arrives later.
	 */
	@Reference(name = "invariants", cardinality = ReferenceCardinality.OPTIONAL,
			policyOption = ReferencePolicyOption.GREEDY)
	private EValidator.ValidationDelegate invariants;

	/** Where payload models come from (#256); which one is the configuration's (models.target). */
	@Reference(name = "models")
	private ModelSource models;

	/**
	 * Event sinks as a whiteboard: every registered {@link EventSink}
	 * service gets the broker's lifecycle events. That is what keeps the
	 * transport open-ended — the SSE endpoint registers one, an MQTT
	 * bridge would register another, and neither requires a change here
	 * or in {@link DdsrBrokerImpl}.
	 */
	private final List<EventSink> eventSinks = new CopyOnWriteArrayList<>();

	/**
	 * Written by the activation thread, read by request threads —
	 * volatile provides the happens-before edge. {@link #required()}
	 * turns the activation/deactivation window into a defined failure
	 * instead of an NPE.
	 */
	private volatile DdsrBrokerImpl delegate;

	/** Removes the JVM shutdown hook again when this component goes. */
	private AutoCloseable cleanShutdown;

	/** The runtime service and the thread that keeps its changeCount current. */
	private ChangeCountPublisher<BrokerRuntime> runtime;

	private static void closeQuietly(AutoCloseable closeable) {
		if (closeable == null) {
			return;
		}
		try {
			closeable.close();
		} catch (Exception removalFailure) {
			LOG.log(Level.FINE, "[DDSR] removing the shutdown hook failed", removalFailure);
		}
	}

	private DdsrBrokerImpl required() {
		DdsrBrokerImpl current = delegate;
		if (current == null) {
			throw new IllegalStateException("DDSR broker is not active (component starting or stopping)");
		}
		return current;
	}

	@Reference(
			cardinality = ReferenceCardinality.MULTIPLE,
			policy = ReferencePolicy.DYNAMIC)
	void addEventSink(EventSink sink) {
		eventSinks.add(sink);
	}

	void removeEventSink(EventSink sink) {
		eventSinks.remove(sink);
	}

	/** The node's messaging links, shown by the runtime service (#297). */
	private final LinkStates links = new LinkStates();

	@Reference(
			cardinality = ReferenceCardinality.MULTIPLE,
			policy = ReferencePolicy.DYNAMIC)
	void addLinkState(LinkState link) {
		links.added(link);
	}

	void updatedLinkState(LinkState link) {
		links.updated(link);
	}

	void removeLinkState(LinkState link) {
		links.removed(link);
	}

	/**
	 * Fans one event out to whatever is currently registered. Passed to
	 * the broker as a stable sink so subscribers can come and go without
	 * the broker knowing.
	 * <p>
	 * Each sink is isolated: one that throws — against its contract —
	 * must not stop the others from being served.
	 */
	private void fanOut(ServiceEvent event) {
		for (EventSink sink : eventSinks) {
			try {
				sink.publish(event);
			} catch (RuntimeException sinkFailure) {
				LOG.warning("[DDSR] event sink failed, continuing: " + sinkFailure);
			}
		}
	}

	@Activate
	void activate(BundleContext context, Config config) {
		try {
			// Every launch that must shut down cleanly needs this, and a
			// component that already owns a lifecycle is the natural place
			// to install it: a plain SIGTERM otherwise kills the JVM
			// without running a single @Deactivate, so the final snapshot
			// and every subscriber close are skipped.
			this.cleanShutdown = FrameworkShutdown.installFor(context);
			// The delegate this component was activated with goes into the
			// registry the gate asks before anything can be published; the
			// whiteboard of emf.osgi puts the same object there on its own
			// thread, and removes it again when the engine goes.
			if (invariants != null) {
				EValidator.ValidationDelegate.Registry.INSTANCE.putIfAbsent(Invariants.OCL_DELEGATE, invariants);
			}
			// Everything below this line is behaviour, so none of it is
			// decided here: the component turns a configuration into
			// settings and hands them over. A broker embedded in a plain
			// Java program gets the same object with the same settings and
			// behaves the same way, which it did not while the periodic
			// work lived in this class.
			BrokerSettings settings = new BrokerSettings(
					Paths.get(config.snapshot_path()),
					config.session_expiry_seconds(),
					config.session_disconnect_grace_seconds(),
					config.cold_after_seconds(),
					config.policy_sweep_seconds(),
					config.liveness_sweep_seconds(),
					config.cutover_grace_seconds() * 1000L,
					config.domain());
			DdsrBrokerImpl broker = new DdsrBrokerImpl(settings, lookup, this::fanOut);
			broker.useModels(models, config.models_strict());
			this.delegate = broker;
			broker.activate();
			// Registered separately and by hand, because its one property
			// has to change while it is registered — which is how a
			// watcher is told that the broker looks different now (#126).
			this.runtime = new ChangeCountPublisher<>(context, BrokerRuntime.class,
					(BrokerRuntime) () -> {
						BrokerRuntimeDTO dto = broker.runtimeSnapshot();
						dto.changeCount += links.changes();
						dto.links = links.snapshot();
						return dto;
					}, () -> broker.runtimeChangeCount() + links.changes(),
					"broker runtime service");
			runtime.open();
			LOG.info("[DDSR] BrokerCore activated, snapshot=" + settings.snapshotPath().toAbsolutePath()
					+ ", domain=" + (settings.domain() == null || settings.domain().isBlank() ? "(default)" : settings.domain()));
		} catch (RuntimeException activationFailure) {
			LOG.log(Level.SEVERE, "[DDSR] BrokerCore could not be activated", activationFailure);
			throw activationFailure;
		}
	}

	void deactivate() {
		closeQuietly(runtime);
		runtime = null;
		closeQuietly(cleanShutdown);
		cleanShutdown = null;
		DdsrBrokerImpl broker = delegate;
		delegate = null;
		if (broker != null) {
			broker.close();
		}
	}

	// --- Delegation -------------------------------------------------------

	@Override
	public Diagnostic publishImplementation(ServiceProvider provider, ServiceImplementation implementation) {
		return required().publishImplementation(provider, implementation);
	}

	/**
	 * The broker's own announcement on an open node (#320): published as
	 * {@link #publishImplementation} does, with {@code scopesNeedAPerCallScheme}
	 * waived when every flavor is behind {@code CONNECTION} schemes only.
	 * Package-private on purpose: the one caller is
	 * {@link BrokerSelfPublisher} in this bundle; no other bundle and no
	 * transport reaches it.
	 */
	Diagnostic publishOnOpenNode(ServiceProvider provider, ServiceImplementation implementation) {
		return required().publishOnOpenNode(provider, implementation);
	}

	@Override
	public Diagnostic withdrawImplementation(ServiceProvider provider, ServiceImplementation implementation) {
		return required().withdrawImplementation(provider, implementation);
	}

	@Override
	public Diagnostic modifyImplementation(ServiceProvider provider, ServiceImplementation implementation) {
		return required().modifyImplementation(provider, implementation);
	}

	@Override
	public ServiceRegistration registerService(ServiceProvider provider, ServiceImplementation implementation) {
		return required().registerService(provider, implementation);
	}

	@Override
	public Diagnostic heartbeat(String referenceId, long intervalSeconds) {
		return required().heartbeat(referenceId, intervalSeconds);
	}

	@Override
	public ServiceReference getServiceReference(String interfaceName) {
		return required().getServiceReference(interfaceName);
	}

	@Override
	public List<ServiceReference> getServiceReferences(String interfaceName, String filter,
			ConsumerCapability capability) {
		return required().getServiceReferences(interfaceName, filter, capability);
	}

	@Override
	public List<ServiceReference> getAllServiceReferences(String interfaceName, String filter,
			ConsumerCapability capability) {
		return required().getAllServiceReferences(interfaceName, filter, capability);
	}

	@Override
	public Diagnostic addCatalogEntry(ServiceInterface serviceInterface, String requestor) {
		return required().addCatalogEntry(serviceInterface, requestor);
	}

	@Override
	public Diagnostic deprecateCatalogEntry(ServiceInterface serviceInterface, String requestor) {
		return required().deprecateCatalogEntry(serviceInterface, requestor);
	}

	@Override
	public Diagnostic removeCatalogEntry(ServiceInterface serviceInterface, String requestor) {
		return required().removeCatalogEntry(serviceInterface, requestor);
	}

	@Override
	public RemoteServiceRegistry getRegistry() {
		return required().getRegistry();
	}

	// ------------------------------------------------------------
	// The operations the broker's own contracts name (#76). Not on the
	// role interfaces: those are the in-process API and a REST proxy
	// implements them too, while these are this deployment's answer to
	// what its published contracts describe.
	// ------------------------------------------------------------

	public RemoteServiceRegistry listCatalog() {
		return required().listCatalog();
	}

	public ServiceInterface getCatalogEntry(String name, String fingerprint) {
		return required().getCatalogEntry(name, fingerprint);
	}

	public Diagnostic deprecateCatalogEntry(String name, String fingerprint, ServiceInterface governance,
			String requestor) {
		return required().deprecateCatalogEntry(name, fingerprint, governance, requestor);
	}

	public Diagnostic removeCatalogEntry(String name, String fingerprint, String requestor) {
		return required().removeCatalogEntry(name, fingerprint, requestor);
	}

	/**
	 * The publish operations take the provider document, because that is
	 * what travels: the broker accepts exactly one implementation per
	 * call, so which one is not a second argument but a rule about the
	 * document.
	 */
	public Diagnostic publishImplementation(ServiceProvider provider) {
		ServiceImplementation sole = soleImplementation(provider);
		return sole == null ? notExactlyOne(provider) : publishImplementation(provider, sole);
	}

	public Diagnostic modifyImplementation(ServiceProvider provider) {
		ServiceImplementation sole = soleImplementation(provider);
		return sole == null ? notExactlyOne(provider) : modifyImplementation(provider, sole);
	}

	public Diagnostic withdrawImplementation(ServiceProvider provider) {
		ServiceImplementation sole = soleImplementation(provider);
		return sole == null ? notExactlyOne(provider) : withdrawImplementation(provider, sole);
	}

	private static ServiceImplementation soleImplementation(ServiceProvider provider) {
		return provider == null || provider.getImplementations().size() != 1
				? null
				: provider.getImplementations().get(0);
	}

	/**
	 * Refused as a Diagnostic rather than thrown: the caller sent
	 * something this broker will not act on, and that is an answer, not
	 * an accident. No contract declares a code for it, so it travels as
	 * the transport's word for "not a request I can carry out".
	 */
	private static Diagnostic notExactlyOne(ServiceProvider provider) {
		return DdsrDiagnostics.error(DdsrDiagnostics.CODE_MALFORMED_REQUEST,
				"the broker takes exactly one implementation per call, got "
						+ (provider == null ? "no provider" : provider.getImplementations().size()));
	}

	@Override
	public Diagnostic snapshot() {
		return required().snapshot();
	}

	@Override
	public ServiceImplementation getImplementationForReference(ServiceReference reference) {
		return required().getImplementationForReference(reference);
	}

	@Override
	public Diagnostic putSession(ConsumerSession session, Collection<String> acquiredReferenceIds) {
		return required().putSession(session, acquiredReferenceIds);
	}

	@Override
	public Diagnostic deleteSession(String consumerId) {
		return required().deleteSession(consumerId);
	}

	@Override
	public Optional<SessionSnapshot> getSession(String consumerId) {
		return required().getSession(consumerId);
	}

	@Override
	public int expireSessions(Instant cutoff) {
		return required().expireSessions(cutoff);
	}

	@Override
	public void consumerConnected(String consumerId) {
		required().consumerConnected(consumerId);
	}

	@Override
	public void consumerDisconnected(String consumerId) {
		required().consumerDisconnected(consumerId);
	}

	@Override
	public int sessionCount() {
		return required().sessionCount();
	}
}
