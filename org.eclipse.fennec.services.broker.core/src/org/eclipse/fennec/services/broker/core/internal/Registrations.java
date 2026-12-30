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

import static org.eclipse.fennec.services.ServicesPackage.Literals.SERVICE_IMPLEMENTATION__REPLACES;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.ComponentDescription;
import org.eclipse.fennec.services.ConsumerSession;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.ServiceEventType;
import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServiceOperationFlavor;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServiceRegistration;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.eclipse.fennec.services.broker.core.LookupBackend;
import org.eclipse.fennec.services.broker.core.ServiceEventReasons;
import org.eclipse.fennec.services.common.BrokerProperties;
import org.eclipse.fennec.services.common.CallOrigin;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.eclipse.fennec.services.fingerprint.ServiceDescriptionFingerprint;
import org.eclipse.fennec.services.fingerprint.ServiceImplementationFingerprint;

/**
 * Publishing, changing and withdrawing what a provider offers.
 *
 * <p>The widest of the concerns, and honestly so: a publish has to ask
 * the catalog to correct the contracts it was sent, mint the
 * reference and registration pair, tell the lookup index, drop a
 * parked twin of the same identity, arm a handover policy if the
 * publish named a predecessor, save, and only then announce. That is
 * one act, not seven, and splitting it further would only spread the
 * order it has to happen in.
 *
 * <p>What it does own alone is the shape of a registration: the pair
 * behind every reference, the decoration that puts the provider's
 * properties and the contract fingerprints onto it, and the removal
 * that four other concerns ask for by the name {@link Retirement}.
 *
 * <p>Two rules run through all of it. A mutation is saved before it is
 * announced, and one that cannot be saved did not happen: every step is
 * part of a {@link Change}, which takes back what it did.
 */
final class Registrations implements Retirement, Republication {

	private static final Logger LOG =
			Logger.getLogger(Registrations.class.getName());

	private final BrokerState state;

	private final LookupBackend lookup;

	private final Announcements announcements;

	private final CatalogStore catalog;

	private final ColdCache cold;

	private final UpdatePolicies policies;

	private final Liveness liveness;

	Registrations(BrokerState state, LookupBackend lookup, Announcements announcements,
			CatalogStore catalog, ColdCache cold, UpdatePolicies policies, Liveness liveness) {
		this.state = state;
		this.lookup = lookup;
		this.announcements = announcements;
		this.catalog = catalog;
		this.cold = cold;
		this.policies = policies;
		this.liveness = liveness;
	}

	/** On behalf of its owner: whoever looks a parked registration up does not get it. */
	@Override
	public Diagnostic republish(ServiceProvider provider, ServiceImplementation implementation) {
		Principal caller = CallPrincipal.current();
		CallPrincipal.set(state.owners().of(Owners.keyOf(provider, implementation)));
		try {
			return publishImplementation(provider, implementation, 0);
		} finally {
			CallPrincipal.set(caller);
		}
	}

	void reindex() {
		// After loading a snapshot the registry has providers and
		// implementations, but the ServiceReference / ServiceRegistration
		// pairs (and the LookupBackend index) are transient and have to
		// be rebuilt. New UUIDs are assigned on each rehydration —
		// references aren't stable across restarts; consumers must
		// re-lookup after a broker reconnect.
		//
		// A provider that offers nothing any more is not kept, and snapshots
		// of older brokers have such.
		state.registry().getProviders().removeIf(provider -> provider.getImplementations().isEmpty());
		for (ServiceImplementation impl : state.registry().getImplementations()) {
			if (impl.eContainer() instanceof ServiceProvider provider) {
				ServiceRegistration reg = pairFor(provider, impl);
				reg.setPrincipal(state.owners().of(Owners.keyOf(reg)));
				decorateReference(reg.getReference(), impl);
				state.register(reg);
				lookup.serviceAdded(impl, reg.getReference());
			}
		}
	}

	private static boolean isBlank(String name) {
		return name == null || name.isBlank();
	}

	private ServiceRegistration register(ServiceProvider provider, ServiceImplementation implementation,
			Change change) {
		ServiceRegistration reg = pairFor(provider, implementation);
		// Who published it, as verified — what withdraw, modify and
		// heartbeat are held against. publishedBy is only the claim.
		Ownership.claim(reg);
		decorateReference(reg.getReference(), implementation);
		state.owners().set(Owners.keyOf(reg), reg.getPrincipal(), change);
		state.register(reg);
		change.undo(() -> state.drop(reg));
		change.onceSaved(() -> lookup.serviceAdded(implementation, reg.getReference()));
		return reg;
	}

	/**
	 * The reference and registration pair consumers look up against. Its
	 * properties say whose it is, so they are written once that is known
	 * ({@link #decorateReference}).
	 */
	private ServiceRegistration pairFor(ServiceProvider provider, ServiceImplementation implementation) {
		ServiceReference ref = ServicesFactory.eINSTANCE.createServiceReference();
		ref.setId(UUID.randomUUID().toString());
		ref.setProvider(provider);
		ServiceRegistration reg = ServicesFactory.eINSTANCE.createServiceRegistration();
		reg.setReference(ref);
		reg.setUnregistered(false);
		reg.setProvider(provider);
		reg.setImplementation(implementation);
		// Which system this came from (#125). An in-process caller
		// carries no call origin, and then this records "anonymous" —
		// which is honest: nothing crossed a system boundary.
		reg.setPublishedBy(CallOrigin.requestor(null));
		reg.setDomain(state.domain());
		ref.setRegistration(reg);
		return reg;
	}

	Diagnostic publishImplementation(ServiceProvider provider, ServiceImplementation implementation,
			int heartbeatIntervalSeconds) {
		return publish(provider, implementation, heartbeatIntervalSeconds, false);
	}

	/**
	 * The broker's own implementation on an open node (#320): published
	 * as any other, with {@code scopesNeedAPerCallScheme} waived when
	 * every flavor is behind {@code CONNECTION} schemes only — see
	 * {@link Invariants#violationsOnOpenNode(ServiceImplementation)}.
	 */
	Diagnostic publishOnOpenNode(ServiceProvider provider, ServiceImplementation implementation) {
		return publish(provider, implementation, 0, true);
	}

	private Diagnostic publish(ServiceProvider provider, ServiceImplementation implementation,
			int heartbeatIntervalSeconds, boolean ownOnOpenNode) {
		if (provider == null || implementation == null) {
			return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_OWNERSHIP_VIOLATION,
					"provider and implementation must not be null");
		}
		if (implementation.eContainer() != provider) {
			return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_OWNERSHIP_VIOLATION,
					"implementation must be contained in provider.implementations");
		}
		if (isBlank(provider.getName()) || isBlank(implementation.getName())) {
			// Name and version are what a registration is found by again.
			return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_INVALID,
					"provider and implementation need a name: without one they can be neither replaced nor withdrawn");
		}
		if (heartbeatIntervalSeconds != 0) {
			Diagnostic invalid = liveness.intervalRefusal(heartbeatIntervalSeconds);
			if (invalid != null) {
				return invalid;
			}
		}

		state.writeLock().lock();
		try {
			// Catalog validation + by-name resolve: incoming
			// impl.serviceInterfaces may be stub SIs (just name+version
			// to keep the publish body self-contained). Match them
			// against the live catalog and rewire the impl ref to the
			// real catalog entry, so subsequent lookups by interface
			// name can match.
			CatalogStore.ContractResolution contracts = catalog.resolveContracts(implementation);
			if (contracts.refusal() != null) {
				return contracts.refusal();
			}
			boolean anyDeprecated = contracts.deprecationNote() != null;
			String deprecationNote = contracts.deprecationNote();

			// Rewire operation cross-refs on the impl's flavors to point
			// at the LIVE catalog operations. The publisher set them on
			// stub-SI copies sent in the wire bundle; without this
			// rewire, the broker would hold dangling refs to the now-
			// orphaned stub-SI tree and XMI serialise would fail.
			rewireOperationRefs(implementation);

			// The gate: with the contracts resolved to their live catalog
			// entries the document is complete, and the model's
			// invariants can be asked — among them whether every flavor
			// can satisfy what its contract's security requirement
			// demands. Before any state is touched, so a refusal leaves
			// nothing behind.
			Optional<String> violations = ownOnOpenNode ? Invariants.violationsOnOpenNode(implementation)
					: Invariants.violations(implementation);
			if (violations.isPresent()) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_INVALID,
						"implementation violates the model's invariants: " + violations.get());
			}

			// Update policy (UPDATE_POLICY.md §2): `replaces` arrives as a
			// stub from the wire. Rewire it to the live predecessor — a
			// dangling non-containment ref would break the XMI save — or
			// clear it with a WARNING when nothing matches: a restarting
			// successor whose predecessor is long gone must still publish.
			ServiceImplementation predecessor = null;
			String replacesNote = null;
			if (implementation.getReplaces() != null) {
				ServiceImplementation wanted = implementation.getReplaces();
				ServiceImplementation live = BrokerState.implementationNamed(
						state.registry().getImplementations(), wanted.getName(), wanted.getVersion());
				boolean ownIdentity = live != null
						&& Objects.equals(live.getName(), implementation.getName())
						&& Objects.equals(live.getVersion(), implementation.getVersion());
				// Handing over is changing what somebody registered: only
				// the principal that published the predecessor may.
				Diagnostic refused = live == null || ownIdentity ? null
						: Ownership.refusal(state.registrationOf(live), "replacing");
				if (refused != null) {
					return refused;
				}
				if (live == null || ownIdentity) {
					replacesNote = "replaces " + wanted.getName() + "/" + wanted.getVersion()
							+ (live == null
									? " is not published — treated as a plain publish"
									: " names the implementation's own identity — the same (name, version) is deduplicated anyway");
					implementation.setReplaces(null);
				} else {
					implementation.setReplaces(live);
					predecessor = live;
				}
			}

			// Provider dedup: if a provider with the same (name, version)
			// is already in the registry, reuse it instead of adding a
			// duplicate.
			ServiceProvider sent = provider;
			ServiceProvider existing = state.providerNamed(provider.getName(), provider.getVersion());
			ServiceProvider live = existing != null ? existing : sent;

			// Implementation dedup: the same (name, version) published again
			// replaces the registration it has.
			ServiceImplementation old = BrokerState.implementationNamed(
					live.getImplementations(), implementation.getName(), implementation.getVersion());
			ServiceRegistration replaced = old == null ? null : state.registrationOf(old);
			// Publishing the same identity again replaces it, so it is
			// a change like any other — and the one that would let a
			// stranger take a registration over by re-announcing it.
			Diagnostic refused = Ownership.refusal(replaced, "publishing over");
			if (refused == null) {
				refused = Ownership.providerRefusal(live.getName(), state.owners().ofProvider(live.getName()));
			}
			if (refused != null) {
				return refused;
			}

			// One file holds the registry: what it cannot hold stays out.
			ComponentDescription description = implementation.getComponentDescription();
			Optional<String> unstorable = Storable.problem(live == sent ? List.of(sent)
					: description == null ? List.of(implementation) : List.of(implementation, description));
			if (unstorable.isPresent()) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_INVALID,
						"the implementation cannot be stored: " + unstorable.get());
			}

			ServiceReference retired = null;
			ServiceRegistration reg;
			try (Change change = state.change()) {
				if (old != null && (old != implementation || replaced != null)) {
					retired = retire(live, old, change, true);
				}
				if (implementation.eContainer() != live) {
					// Containment moves it here; without the save it goes
					// back to the document it came in.
					live.getImplementations().add(implementation);
					change.undo(() -> {
						live.getImplementations().remove(implementation);
						if (sent != live) {
							sent.getImplementations().add(implementation);
						}
					});
				}
				if (description != null && description.eContainer() != live) {
					live.getDescriptions().add(description);
					change.undo(() -> {
						live.getDescriptions().remove(description);
						if (sent != live) {
							sent.getDescriptions().add(description);
						}
					});
				}
				change.add(state.registry().getProviders(), live);
				change.add(state.registry().getImplementations(), implementation);
				// Non-containment refs (registry.providers / .implementations)
				// need their targets to be URI-resolvable for XMI save to work.
				// Park the provider as an additional resource root if it has no
				// container yet — the implementation rides along via containment.
				if (live.eResource() == null) {
					change.add(state.resource().getContents(), live);
				}
				reg = register(live, implementation, change);
				if (heartbeatIntervalSeconds != 0) {
					liveness.arm(reg, heartbeatIntervalSeconds, change);
				}
				// A (re-)publish supersedes a cold twin of the same identity —
				// e.g. a provider restarting while its old registration is
				// parked cold. The stub goes, the file goes.
				change.onceSaved(() -> cold.dropTwin(live.getName(), implementation.getName(),
						implementation.getVersion()));

				Diagnostic d = change.save();
				if (DdsrDiagnostics.isError(d)) {
					return d;
				}
			}
			cold.touch(reg);
			// Order matters for a consumer holding the old reference: the
			// replaced service goes away, then the new one appears.
			announcements.emit(ServiceEventType.UNREGISTERING, retired, ServiceEventReasons.REPLACED);
			announcements.emit(ServiceEventType.REGISTERED, reg.getReference());
			LOG.info("[DDSR] published " + BrokerState.identityOf(reg)
					+ (retired == null ? "" : " (replacing the previous copy)"));
			if (predecessor != null) {
				policies.armUpdatePolicy(reg, predecessor);
			}

			if (replacesNote != null) {
				return DdsrDiagnostics.warning(DdsrDiagnostics.CODE_IMPL_REPLACES_NOT_FOUND, replacesNote
						+ (anyDeprecated ? "; interface(s) marked deprecated: " + deprecationNote : ""));
			}
			return anyDeprecated
					? DdsrDiagnostics.warning(DdsrDiagnostics.CODE_INTERFACE_DEPRECATED,
							"interface(s) marked deprecated: " + deprecationNote)
					: DdsrDiagnostics.ok();
		} finally {
			state.writeLock().unlock();
		}
	}
	Diagnostic modifyImplementation(ServiceProvider provider, ServiceImplementation implementation) {
		if (provider == null || implementation == null) {
			return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_OWNERSHIP_VIOLATION,
					"provider and implementation must not be null");
		}
		if (implementation.eContainer() != provider) {
			return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_OWNERSHIP_VIOLATION,
					"implementation must be contained in provider.implementations");
		}
		state.writeLock().lock();
		try {
			// Over REST the pair is freshly parsed from the wire; resolve the
			// live registration by (name, version) like withdraw does.
			ServiceProvider liveProvider = state.providerNamed(provider.getName(), provider.getVersion());
			ServiceImplementation liveImpl = liveProvider == null ? null
					: BrokerState.implementationNamed(liveProvider.getImplementations(),
							implementation.getName(), implementation.getVersion());
			ServiceRegistration registration = liveImpl == null ? null : state.registrationOf(liveImpl);
			if (liveImpl == null || registration == null || registration.isUnregistered()
					|| !state.registry().getImplementations().contains(liveImpl)) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_NOT_PUBLISHED,
						"modify needs a live registration of " + implementation.getName() + "/"
						+ implementation.getVersion() + " — publish instead");
			}
			Diagnostic refused = Ownership.refusal(registration, "modifying");
			if (refused != null) {
				return refused;
			}
			CatalogStore.ContractResolution contracts = catalog.resolveContracts(implementation);
			if (contracts.refusal() != null) {
				return contracts.refusal();
			}
			// A modification keeps the contract. resolveContracts rewired the
			// incoming refs onto the live catalog entries, so identity
			// comparison is exactly "same (name, sd1) entries".
			if (!new HashSet<>(implementation.getServiceInterfaces()).equals(new HashSet<>(liveImpl.getServiceInterfaces()))) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_CONTRACT_CHANGED,
						"the modification changes the implemented contracts (sd1) — a contract change is a new"
						+ " registration: publish it (with replaces for a policy-driven handover)");
			}
			rewireOperationRefs(implementation);
			// Same gate as publish: what replaces the live document has to
			// satisfy the invariants the live one does.
			Optional<String> violations = Invariants.violations(implementation);
			if (violations.isPresent()) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_INVALID,
						"modification violates the model's invariants: " + violations.get());
			}

			Optional<String> unstorable = Storable.problem(List.of(implementation));
			if (unstorable.isPresent()) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_INVALID,
						"the modification cannot be stored: " + unstorable.get());
			}

			ServiceImplementation before = copyOf(liveImpl);
			ServiceReference reference = registration.getReference();
			List<Property> decorationBefore = new ArrayList<>(reference.getProperties());
			// The registration survives a modify, so its origin has to
			// move with it: the field names the system responsible for
			// what is registered NOW, not for what was registered once
			// (#125). Restored with everything else if the save fails.
			String publishedByBefore = registration.getPublishedBy();
			try (Change change = state.change()) {
				change.undo(() -> {
					applyModification(liveImpl, before);
					registration.setPublishedBy(publishedByBefore);
					reference.getProperties().clear();
					reference.getProperties().addAll(decorationBefore);
				});
				registration.setPublishedBy(CallOrigin.requestor(null));
				if (registration.getPrincipal() == null && CallPrincipal.current() != null) {
					// Kept from a time without verified callers.
					Ownership.claim(registration);
					change.undo(() -> registration.setPrincipal(null));
					state.owners().set(Owners.keyOf(registration), registration.getPrincipal(), change);
				}
				// A copy: the caller keeps its document whatever becomes of this.
				applyModification(liveImpl, liveImpl == implementation ? implementation : copyOf(implementation));
				reference.getProperties().clear();
				decorateReference(reference, liveImpl);
				change.onceSaved(() -> lookup.serviceModified(liveImpl, reference));
				Diagnostic d = change.save();
				if (DdsrDiagnostics.isError(d)) {
					return d;
				}
			}
			liveness.heardFrom(registration);
			// Same reference id, same leases: consumers refresh, they do
			// not rebind (UPDATE_POLICY/#55 — MODIFIED is OSGi's MODIFIED).
			announcements.emit(ServiceEventType.MODIFIED, reference);
			LOG.info("[DDSR] modified " + BrokerState.identityOf(registration) + " in place");
			return contracts.deprecationNote() != null
					? DdsrDiagnostics.warning(DdsrDiagnostics.CODE_INTERFACE_DEPRECATED,
							"interface(s) marked deprecated: " + contracts.deprecationNote())
					: DdsrDiagnostics.ok();
		} finally {
			state.writeLock().unlock();
		}
	}
	/**
	 * Moves "what is registered" from the wire object onto the live
	 * implementation: flavors, properties, capabilities, tags, description,
	 * implementationId, update-policy knobs. The contract (serviceInterfaces)
	 * is checked equal by the caller and {@code replaces} stays — arming a
	 * policy is a publish-time act.
	 */
	static void applyModification(ServiceImplementation target, ServiceImplementation source) {
		if (target == source) {
			// In process the provider hands in the very object the broker
			// keeps as live (#258): it carries the new values already, and
			// clearing its lists before copying them from itself would
			// leave it without properties, flavors and capabilities.
			return;
		}
		target.setDescription(source.getDescription());
		target.setImplementationId(source.getImplementationId());
		target.setUpdatePolicy(source.getUpdatePolicy());
		target.setCutoverGraceMillis(source.getCutoverGraceMillis());
		target.getFlavors().clear();
		target.getFlavors().addAll(new ArrayList<>(source.getFlavors()));
		target.getProperties().clear();
		target.getProperties().addAll(new ArrayList<>(source.getProperties()));
		target.getCapabilities().clear();
		target.getCapabilities().addAll(new ArrayList<>(source.getCapabilities()));
		target.getTags().clear();
		target.getTags().addAll(new ArrayList<>(source.getTags()));
	}
	Diagnostic withdrawImplementation(ServiceProvider provider, ServiceImplementation implementation) {
		if (provider == null || implementation == null) {
			return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_OWNERSHIP_VIOLATION,
					"provider and implementation must not be null");
		}
		// Ownership is only checkable while the impl is contained
		// somewhere. A DETACHED impl (eContainer() == null) is what a
		// double withdraw on the same live objects looks like — that
		// falls through to the live resolution below and ends as
		// IMPL_NOT_PUBLISHED, not as an ownership violation.
		if (implementation.eContainer() != null && implementation.eContainer() != provider) {
			return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_OWNERSHIP_VIOLATION,
					"implementation must belong to the given provider");
		}

		state.writeLock().lock();
		try {
			// Over REST the provider/implementation pair is freshly parsed
			// from the wire body and never identical to the live objects —
			// resolve by (name, version) before concluding "not published".
			ServiceProvider liveProvider = provider;
			ServiceImplementation liveImpl = implementation;
			if (!state.registry().getImplementations().contains(liveImpl)) {
				liveProvider = state.providerNamed(provider.getName(), provider.getVersion());
				liveImpl = liveProvider == null ? null
						: BrokerState.implementationNamed(liveProvider.getImplementations(),
								implementation.getName(), implementation.getVersion());
				if (liveImpl == null || !state.registry().getImplementations().contains(liveImpl)) {
					return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_NOT_PUBLISHED,
							"implementation is not currently published");
				}
			}

			// Find and drop the matching registration / reference pair
			// (deterministic: insertion order of the registrations list).
			ServiceRegistration toRemove = state.registrationOf(liveImpl);
			Diagnostic refused = Ownership.refusal(toRemove, "withdrawing");
			if (refused != null) {
				return refused;
			}
			// As with every retirement the event is made before anything is
			// detached, and announced after the save, never before: a
			// withdrawal that could not be persisted must not be announced.
			Diagnostic d;
			ServiceReference announced;
			try (Change change = state.change()) {
				announced = retire(liveProvider, liveImpl, change);
				d = change.save();
				if (DdsrDiagnostics.isError(d)) {
					return d;
				}
			}
			announcements.emit(ServiceEventType.UNREGISTERING, announced, ServiceEventReasons.WITHDRAWN);
			// Like a catalog removal, a withdraw leaves no object to carry
			// who did it — the registration is what went away (#125).
			LOG.info("[DDSR] withdrew " + liveImpl.getName() + "/" + liveImpl.getVersion()
					+ " of " + liveProvider.getName() + " by " + CallOrigin.requestor(null));
			return d;
		} finally {
			state.writeLock().unlock();
		}
	}
	ServiceRegistration registerService(ServiceProvider provider, ServiceImplementation implementation) {
		Diagnostic d = publishImplementation(provider, implementation, 0);
		if (DdsrDiagnostics.isError(d)) {
			return null;
		}
		state.readLock().lock();
		try {
			return state.registrationOf(implementation);
		} finally {
			state.readLock().unlock();
		}
	}
	/**
	 * Walk every flavor on the implementation and rewire each
	 * {@code operationFlavor.operation} to the matching
	 * {@link ServiceOperation} in {@code impl.serviceInterfaces}
	 * (which by this point has been pointed at the live catalog
	 * entries). Handles wire-side EMF proxies by reading the proxy
	 * URI fragment ({@code //@operations.N}) so we never trigger an
	 * HTTP fetch on the broker side.
	 */
	void rewireOperationRefs(ServiceImplementation implementation) {
		for (ServiceFlavor flavor : implementation.getFlavors()) {
			for (ServiceOperationFlavor of : flavor.getOperationFlavors()) {
				ServiceOperation live = resolveLiveOperation(implementation, of);
				if (live != null && live != of.getOperation()) {
					of.setOperation(live);
				}
			}
		}
	}
	ServiceOperation resolveLiveOperation(
			ServiceImplementation impl,
			ServiceOperationFlavor of) {
		ServiceOperation refOp = of.getOperation();
		// (1) Operation cross-ref present and not a proxy: use its name.
		if (refOp != null && !((InternalEObject) refOp).eIsProxy()) {
			return findOperationByName(impl, refOp.getName());
		}
		// (2) Operation cross-ref is a proxy from a wire href like
		// http://broker/.../catalog/Payment#//@operations.0 — pull the
		// positional index from the fragment without resolving.
		if (refOp != null) {
			URI proxyUri =
					((InternalEObject) refOp).eProxyURI();
			Integer idx = positionalIndex(proxyUri);
			if (idx != null) {
				for (ServiceInterface si : impl.getServiceInterfaces()) {
					if (idx >= 0 && idx < si.getOperations().size()) {
						return si.getOperations().get(idx);
					}
				}
			}
		}
		// (3) Fallback: the flavor's own name conventionally matches the
		// operation name (BrokerSelfPublisher and PaymentPublisher both
		// follow this).
		return findOperationByName(impl, of.getName());
	}
	ServiceOperation findOperationByName(ServiceImplementation impl, String opName) {
		if (opName == null) {
			return null;
		}
		for (ServiceInterface si : impl.getServiceInterfaces()) {
			for (ServiceOperation op : si.getOperations()) {
				if (opName.equals(op.getName())) {
					return op;
				}
			}
		}
		return null;
	}
	static Integer positionalIndex(URI uri) {
		if (uri == null) {
			return null;
		}
		String fragment = uri.fragment();
		if (fragment == null) {
			return null;
		}
		// Expect "//@operations.N"
		int dot = fragment.lastIndexOf('.');
		if (dot < 0 || dot == fragment.length() - 1) {
			return null;
		}
		try {
			return Integer.parseInt(fragment.substring(dot + 1));
		} catch (NumberFormatException e) {
			return null;
		}
	}
	@Override
	public ServiceReference retire(ServiceProvider provider, ServiceImplementation implementation, Change change) {
		return retire(provider, implementation, change, false);
	}

	/**
	 * Takes an implementation out of the registry, with everything that
	 * belongs to it: its registration, the leases on it, what was to become
	 * of it, and what points at it from elsewhere in the snapshot.
	 *
	 * @param replaced whether another implementation of the same provider
	 *                 takes its place within the same change; otherwise a
	 *                 provider that has nothing left goes too
	 */
	private ServiceReference retire(ServiceProvider provider, ServiceImplementation implementation, Change change,
			boolean replaced) {
		ServiceRegistration registration = state.registrationOf(implementation);
		// The event material BEFORE the detach: afterwards the
		// implementation is no longer in the provider, and a copy taken
		// then carries an empty subtree.
		ServiceReference announced = registration == null ? null
				: Announcements.selfContained(provider, implementation, registration.getReference());

		change.remove(provider.getImplementations(), implementation);
		change.remove(state.registry().getImplementations(), implementation);
		// References to it would dangle, and a snapshot with one of those
		// cannot be saved.
		for (ServiceImplementation other : state.registry().getImplementations()) {
			if (BrokerState.unresolved(other, SERVICE_IMPLEMENTATION__REPLACES) == implementation) {
				other.setReplaces(null);
				change.undo(() -> other.setReplaces(implementation));
			}
		}
		ComponentDescription description = implementation.getComponentDescription();
		if (description != null && provider.getImplementations().stream()
				.noneMatch(other -> other.getComponentDescription() == description)) {
			change.remove(provider.getDescriptions(), description);
		}
		if (!replaced && provider.getImplementations().isEmpty()) {
			change.remove(state.registry().getProviders(), provider);
			change.remove(state.resource().getContents(), provider);
		}
		if (registration == null) {
			return null;
		}
		state.unregister(registration, change);
		state.owners().set(Owners.keyOf(provider, implementation), null, change);
		cold.forget(registration, change);
		liveness.forget(registration, change);
		policies.forgetSupersession(registration, change);
		// A registration that is gone must never stay acquired: holders
		// acquire a live one with their next session PUT.
		List<ConsumerSession> holders = List.copyOf(registration.getUsingSessions());
		registration.getUsingSessions().clear();
		change.undo(() -> registration.getUsingSessions().addAll(holders));
		// The links stay on the dead pair, the flag is what says "dead": a
		// withdrawn reference must stop answering getImplementationForReference.
		registration.setUnregistered(true);
		change.undo(() -> registration.setUnregistered(false));
		change.onceSaved(() -> lookup.serviceRemoved(implementation, registration.getReference()));
		return announced;
	}

	private static ServiceImplementation copyOf(ServiceImplementation implementation) {
		EcoreUtil.Copier copier = new EcoreUtil.Copier(false);
		ServiceImplementation copy = (ServiceImplementation) copier.copy(implementation);
		copier.copyReferences();
		return copy;
	}

	/**
	 * Framework decoration of a freshly minted reference: the
	 * implementation's provider-supplied properties are copied onto the
	 * reference (the OSGi rule — consumers read properties from the
	 * reference, not the implementation), plus the {@code sd1}
	 * fingerprint of each serviced description as
	 * {@code ddsr.fingerprint} (single interface) or
	 * {@code ddsr.fingerprint.<interfaceName>} (several), so any party
	 * can compare its view of the contract against the broker's.
	 *
	 * <p>What the broker writes, only the broker writes: a property of
	 * the provider under one of {@link BrokerProperties those names} is
	 * left out.
	 */
	static void decorateReference(ServiceReference reference, ServiceImplementation implementation) {
		for (Property property : implementation.getProperties()) {
			if (!BrokerProperties.isTheBrokers(property.getName())) {
				reference.getProperties().add(EcoreUtil.copy(property));
			}
		}
		List<ServiceInterface> interfaces = implementation.getServiceInterfaces();
		if (interfaces.size() == 1) {
			addFingerprint(reference, BrokerProperties.FINGERPRINT, interfaces.get(0));
		} else {
			for (ServiceInterface si : interfaces) {
				addFingerprint(reference, BrokerProperties.FINGERPRINT + "." + si.getName(), si);
			}
		}
		// im1 beside the sd1s (ACQUISITION.md §11.1): computed AFTER the
		// publish path rewired the impl onto the live catalog entries, so
		// the contract components are the catalog truth. Providers compare
		// it on reconnect to decide lease-renew vs re-publish.
		String implFingerprint = ServiceImplementationFingerprint.fingerprint(implementation);
		add(reference, BrokerProperties.IMPLEMENTATION_FINGERPRINT, implFingerprint);
		// The origin, projected from the registration onto the reference
		// (#125). The registration itself is runtime state — it is in no
		// snapshot and in no wire document — so the field alone could be
		// written but never read back. Consumers read properties from the
		// reference, so this is where an auditor and an event can see it,
		// and there is still exactly one source: the field.
		ServiceRegistration registration = reference.getRegistration();
		if (registration == null) {
			return;
		}
		add(reference, BrokerProperties.ORIGIN, registration.getPublishedBy());
		// The origin is what the system calls itself; this is the account
		// the broker verified, projected for the same reason.
		Principal owner = registration.getPrincipal();
		if (owner != null) {
			add(reference, BrokerProperties.PRINCIPAL_SUBJECT, owner.getSubject());
			add(reference, BrokerProperties.PRINCIPAL_ISSUER, owner.getIssuer());
		}
	}
	static void addFingerprint(ServiceReference reference, String propertyName, ServiceInterface si) {
		add(reference, propertyName, ServiceDescriptionFingerprint.fingerprint(si));
	}

	private static void add(ServiceReference reference, String name, String value) {
		if (value == null) {
			return;
		}
		StringProperty property = ServicesFactory.eINSTANCE.createStringProperty();
		property.setName(name);
		property.setValue(value);
		reference.getProperties().add(property);
	}
}
