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

package org.eclipse.fennec.services.client.internal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.ConsumerCapability;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.eclipse.fennec.services.broker.core.BrokerImplementations;
import org.eclipse.fennec.services.broker.core.BrokerLookup;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.client.DdsrProvider;
import org.eclipse.fennec.services.client.Registration;
import org.eclipse.fennec.services.fingerprint.ServiceDescriptionFingerprint;
import org.eclipse.fennec.services.fingerprint.ServiceImplementationFingerprint;

final class ProviderImpl implements DdsrProvider {

	private static final Logger LOG = Logger.getLogger(ProviderImpl.class.getName());

	private final BrokerImplementations implementations;
	private final BrokerLookup lookup;
	/** Where a contract the broker lost is entered again; {@code null} for a provider that cannot. */
	private final BrokerCatalog catalog;
	/** Seconds between two heartbeats, as promised to the broker; 0 for a provider that sends none. */
	private final long heartbeatSeconds;
	/** Every handle this provider issued and has not seen withdrawn — the heartbeat's work list (#52). */
	private final List<RegistrationImpl> registrations = new CopyOnWriteArrayList<>();

	/** The implementations whose lookup failed and was reported, until one works again. */
	private final Set<String> unreferenced = ConcurrentHashMap.newKeySet();

	/** What this runtime published, for the runtime service (#126). */
	List<RegistrationImpl> published() {
		return List.copyOf(registrations);
	}

	private final BooleanSupplier stopping;

	ProviderImpl(BrokerImplementations implementations, BrokerLookup lookup) {
		this(implementations, lookup, 0);
	}

	ProviderImpl(BrokerImplementations implementations, BrokerLookup lookup, long heartbeatSeconds) {
		this(implementations, lookup, null, heartbeatSeconds);
	}

	ProviderImpl(BrokerImplementations implementations, BrokerLookup lookup, BrokerCatalog catalog,
			long heartbeatSeconds) {
		this(implementations, lookup, catalog, heartbeatSeconds, () -> false);
	}

	/** @param stopping whether the framework is going down */
	ProviderImpl(BrokerImplementations implementations, BrokerLookup lookup, BrokerCatalog catalog,
			long heartbeatSeconds, BooleanSupplier stopping) {
		this.stopping = stopping;
		this.implementations = implementations;
		this.lookup = lookup;
		this.catalog = catalog;
		this.heartbeatSeconds = heartbeatSeconds;
	}

	@Override
	public Registration publish(ServiceProvider self, ServiceImplementation implementation) {
		if (self == null || implementation == null) {
			throw new DdsrException("provider and implementation must not be null");
		}
		if (implementation.eContainer() != self) {
			throw new DdsrException("implementation must be contained in provider.implementations");
		}
		if (stopping.getAsBoolean()) {
			throw new DdsrException("the framework is stopping, nothing is announced any more");
		}
		for (RegistrationImpl earlier : registrations) {
			if (earlier.isWithdrawing() && sameIdentity(earlier, self, implementation)) {
				// Its withdraw did not go through and is still to be tried
				// again — which would take this one away.
				earlier.giveUp();
			}
		}
		Published published = publishInternal(self, implementation);
		RegistrationImpl registration = new RegistrationImpl(this, self, implementation,
				published.reference(), published.diagnostic());
		if (published.reused() && heartbeatSeconds > 0) {
			// Before the timer knows the handle, so only one of them beats.
			reportBack(registration);
		}
		registrations.add(registration);
		return registration;
	}

	private static boolean sameIdentity(RegistrationImpl registration, ServiceProvider provider,
			ServiceImplementation implementation) {
		return Objects.equals(registration.provider().getName(), provider.getName())
				&& Objects.equals(registration.implementation().getName(), implementation.getName())
				&& Objects.equals(registration.implementation().getVersion(), implementation.getVersion());
	}

	/**
	 * Tells the broker that the provider of a registration it kept is
	 * there again. Reusing one is only a lookup, and after a restart the
	 * broker waits two intervals and no longer: the next regular heartbeat
	 * may come too late.
	 */
	private void reportBack(RegistrationImpl registration) {
		try {
			heartbeat(registration, heartbeatSeconds);
		} catch (RuntimeException heartbeatFailure) {
			LOG.warning("[DDSR-Client] heartbeat for '" + registration.implementation().getImplementationId()
					+ "' failed, retrying next interval: " + heartbeatFailure);
		}
	}

	/**
	 * Outcome of the publish protocol: the broker's reference (may be null
	 * when discovery failed), its diagnostic, and whether the broker held
	 * the registration already and was sent nothing.
	 */
	private record Published(ServiceReference reference, Diagnostic diagnostic, boolean reused) {
	}

	private Published publishInternal(ServiceProvider self, ServiceImplementation implementation) {

		// Idempotent reconnect (ACQUISITION.md §11.1): if the broker still
		// holds an identical registration — im1 match — reuse it instead
		// of re-publishing. Consumers then see no UNREGISTERING/REGISTERED
		// churn for a provider that merely restarted.
		Held held = brokerHeldReference(self, implementation);
		if (held != null && held.identical()) {
			LOG.info(() -> "publish skipped for '" + implementation.getImplementationId()
					+ "': broker already holds an identical registration (im1 match), reusing "
					+ held.reference().getId());
			return new Published(held.reference(), synthAlreadyPublished(), true);
		}
		if (held != null && held.sameContract()) {
			// Row 2 of the reconnect check (FINGERPRINTS.md): same contract,
			// drifted endpoint/properties — a modification, not a new
			// service. The broker keeps the reference id and the leases and
			// tells consumers MODIFIED instead of UNREGISTERING+REGISTERED.
			Diagnostic modified = implementations.modifyImplementation(self, implementation);
			if (modified.getSeverity() != DiagnosticSeverity.ERROR
					&& modified.getSeverity() != DiagnosticSeverity.CANCEL) {
				ServiceReference refreshed = discoverReferenceAfterPublish(self, implementation);
				return new Published(refreshed != null ? refreshed : held.reference(), modified, false);
			}
			LOG.info(() -> "modify of '" + implementation.getImplementationId() + "' refused ("
					+ modified.getMessage() + ") — publishing instead");
		}

		Diagnostic publishDiagnostic = implementations.publishImplementation(self, implementation,
				(int) Math.min(heartbeatSeconds, Integer.MAX_VALUE));
		if (publishDiagnostic.getSeverity() == DiagnosticSeverity.ERROR
				|| publishDiagnostic.getSeverity() == DiagnosticSeverity.CANCEL) {
			throw new DdsrException(publishDiagnostic);
		}

		// The publish response is a Diagnostic without the assigned
		// reference id. Discover it by issuing a follow-up lookup keyed
		// on the first service interface name and matching the provider
		// name back to us.
		ServiceReference ref = discoverReferenceAfterPublish(self, implementation);
		return new Published(ref, publishDiagnostic, false);
	}

	/**
	 * Provider liveness (#52, UPDATE_POLICY.md §4): one heartbeat per live
	 * registration, promising the next one in {@code intervalSeconds}. A
	 * registration the broker no longer knows (404 / IMPL_NOT_PUBLISHED —
	 * broker restart, cold cache, retired for an earlier silence) is
	 * published again through the regular publish protocol and the handle
	 * rebound to the fresh reference, so the application's
	 * {@link Registration} stays valid. One whose withdraw the broker did not
	 * take gets no heartbeat; the withdraw is sent again. Best-effort: failures are logged,
	 * never thrown — the broker treats a missed heartbeat as silence.
	 *
	 * @return the number of registrations the broker acknowledged
	 */
	int heartbeatAll(long intervalSeconds) {
		int acknowledged = 0;
		for (RegistrationImpl registration : registrations) {
			if (registration.isWithdrawn()) {
				registrations.remove(registration);
				continue;
			}
			try {
				if (registration.isWithdrawing()) {
					withdrawAgain(registration);
					continue;
				}
				if (heartbeat(registration, intervalSeconds)) {
					acknowledged++;
				}
			} catch (RuntimeException heartbeatFailure) {
				LOG.warning("[DDSR-Client] heartbeat for '" + registration.implementation().getImplementationId()
						+ "' failed, retrying next interval: " + heartbeatFailure);
			}
		}
		return acknowledged;
	}

	private static void withdrawAgain(RegistrationImpl registration) {
		String id = registration.implementation().getImplementationId();
		Diagnostic answer = registration.withdraw();
		if (registration.isWithdrawing()) {
			LOG.warning("[DDSR-Client] withdrawing '" + id + "' refused again, retrying next interval: ["
					+ answer.getCode() + "] " + answer.getMessage());
		} else {
			LOG.info("[DDSR-Client] withdrew '" + id + "', which had failed before");
		}
	}

	private boolean heartbeat(RegistrationImpl registration, long intervalSeconds) {
		ServiceReference reference = registration.reference();
		String referenceId = reference != null ? reference.getId() : null;
		if (referenceId == null) {
			// Discovery after the publish failed back then — try again
			// before giving up on this round.
			ServiceReference found = discoverReferenceAfterPublish(registration.provider(),
					registration.implementation());
			if (found == null || found.getId() == null) {
				LOG.fine(() -> "heartbeat skipped for '" + registration.implementation().getImplementationId()
						+ "': reference id still unknown");
				return false;
			}
			registration.rebind(found, registration.diagnostic());
			referenceId = found.getId();
		}
		Diagnostic d = implementations.heartbeat(referenceId, intervalSeconds);
		if (!isError(d)) {
			return true;
		}
		if (d.getCode() != DdsrDiagnostics.CODE_IMPL_NOT_PUBLISHED) {
			LOG.warning("[DDSR-Client] heartbeat for " + referenceId + " refused: [" + d.getCode() + "] "
					+ d.getMessage());
			return false;
		}
		// The broker does not hold us any more — publish again and carry
		// the handle over to the new reference. Unless it was withdrawn
		// while the heartbeat was on its way: then that is why.
		String lost = referenceId;
		String[] fresh = new String[1];
		registration.unlessWithdrawing(() -> fresh[0] = republish(registration, lost));
		return fresh[0] != null && !isError(implementations.heartbeat(fresh[0], intervalSeconds));
	}

	/** @return the id of the new reference, or {@code null} while it is unknown */
	private String republish(RegistrationImpl registration, String lost) {
		LOG.warning("[DDSR-Client] broker no longer holds registration " + lost + " of '"
				+ registration.implementation().getImplementationId() + "' — publishing again");
		Published republished;
		try {
			republished = publishInternal(registration.provider(), registration.implementation());
		} catch (DdsrException refused) {
			if (refused.diagnostic() == null
					|| refused.diagnostic().getCode() != DdsrDiagnostics.CODE_IMPL_INTERFACE_NOT_IN_CATALOG
					|| !enterContracts(registration.implementation())) {
				throw refused;
			}
			republished = publishInternal(registration.provider(), registration.implementation());
		}
		registration.rebind(republished.reference(), republished.diagnostic());
		String fresh = republished.reference() != null ? republished.reference().getId() : null;
		if (fresh == null) {
			return null;
		}
		LOG.info(() -> "[DDSR-Client] republished '" + registration.implementation().getImplementationId()
				+ "' as " + fresh + " (was " + lost + ")");
		return fresh;
	}

	/**
	 * Enters the contracts of an implementation again. A broker that lost
	 * its registrations with its state lost its catalog as well, and then
	 * refuses every implementation until somebody brings the contract back.
	 */
	private boolean enterContracts(ServiceImplementation implementation) {
		if (catalog == null) {
			return false;
		}
		for (ServiceInterface contract : implementation.getServiceInterfaces()) {
			if (contract.eIsProxy()) {
				return false;
			}
			Diagnostic entered = catalog.addCatalogEntry(contract, null);
			if (isError(entered) && entered.getCode() != DdsrDiagnostics.CODE_CATALOG_ENTRY_ALREADY_EXISTS) {
				LOG.warning("[DDSR-Client] the broker lost the contract " + contract.getName()
						+ " and refuses to take it again: " + entered.getMessage());
				return false;
			}
			LOG.info("[DDSR-Client] entered the contract " + contract.getName() + " again, the broker had lost it");
		}
		return true;
	}

	/** Called by RegistrationImpl once its withdraw went through: no more heartbeats for it. */
	void forget(RegistrationImpl registration) {
		registrations.remove(registration);
	}

	/** Test hook: handles currently under heartbeat. */
	int liveRegistrationCount() {
		return registrations.size();
	}

	private static boolean isError(Diagnostic d) {
		return d.getSeverity() == DiagnosticSeverity.ERROR || d.getSeverity() == DiagnosticSeverity.CANCEL;
	}

	/** What the broker holds for us: identical (im1 match), same contract but drifted, or a contract drift. */
	private record Held(ServiceReference reference, boolean identical, boolean sameContract) {
	}

	/**
	 * The three-valued reconnect check: looks for a reference the broker
	 * already holds for exactly this implementation, identified purely by
	 * content — an im1 match implies same implementationId, same
	 * endpoints, same contract components (im1 composes over the sd1
	 * values), so it can only be ours. Returns that reference, or
	 * {@code null} when the broker holds nothing (publish normally) or
	 * holds a drifted entry (re-publish; the broker retires the old one).
	 * The drift direction is logged: all sd1 equal → endpoint/property
	 * drift (INFO, row 2 of the check); an sd1 different → contract
	 * drift (WARNING, row 3 — the catalog contract moved under us, a
	 * policy question, but publish stays the safe default because the
	 * broker validates against the live catalog anyway).
	 */
	private Held brokerHeldReference(ServiceProvider self, ServiceImplementation impl) {
		if (impl.getServiceInterfaces().isEmpty() || self.getName() == null) {
			return null;
		}
		String localIm1 = ServiceImplementationFingerprint.fingerprint(impl);
		List<ServiceReference> candidates;
		try {
			candidates = lookup.getServiceReferences(
					impl.getServiceInterfaces().get(0).getName(), null, buildCapability(impl));
		} catch (Exception unreachableBroker) {
			LOG.log(Level.FINE, "[DDSR-Client] no answer to what the broker holds of '"
					+ impl.getImplementationId() + "', publishing", unreachableBroker);
			return null;
		}
		ServiceReference drifted = null;
		for (ServiceReference candidate : candidates) {
			if (candidate.getProvider() == null
					|| !self.getName().equals(candidate.getProvider().getName())) {
				continue;
			}
			// Same provider name, but a different implementation identity
			// (another version, e.g. a successor published with replaces)
			// is not OUR registration — never modify it, publish alongside.
			if (!isOf(candidate, impl)) {
				continue;
			}
			if (localIm1.equals(stringProperty(candidate, "ddsr.impl.fingerprint"))) {
				return new Held(candidate, true, true);
			}
			if (drifted == null) {
				drifted = candidate;
			}
		}
		if (drifted == null) {
			return null;
		}
		ServiceReference d = drifted;
		boolean sameContract = sd1Match(d, impl);
		if (sameContract) {
			LOG.info(() -> "modifying '" + impl.getImplementationId()
					+ "' in place: broker holds " + d.getId()
					+ " with same contract (sd1) but drifted endpoint/properties (im1)");
		} else {
			LOG.warning(() -> "re-publishing '" + impl.getImplementationId()
					+ "': broker holds " + d.getId()
					+ " with a DIFFERENT contract (sd1 drift) — catalog and local model disagree");
		}
		return new Held(d, false, sameContract);
	}

	/** All local sd1 values equal the broker's decoration on the reference. */
	private static boolean sd1Match(ServiceReference reference, ServiceImplementation impl) {
		List<ServiceInterface> interfaces = impl.getServiceInterfaces();
		for (ServiceInterface si : interfaces) {
			String remote = stringProperty(reference, interfaces.size() == 1
					? "ddsr.fingerprint"
					: "ddsr.fingerprint." + si.getName());
			if (!Objects.equals(ServiceDescriptionFingerprint.fingerprint(si), remote)) {
				return false;
			}
		}
		return true;
	}

	private static String stringProperty(ServiceReference reference, String name) {
		for (Property property : reference.getProperties()) {
			if (property instanceof StringProperty sp && name.equals(sp.getName())) {
				return sp.getValue();
			}
		}
		return null;
	}

	/** Whether a reference of this provider is the one of this implementation; one that says nothing is taken for it. */
	private boolean isOf(ServiceReference reference, ServiceImplementation impl) {
		ServiceImplementation theirs = lookup.getImplementationForReference(reference);
		return theirs == null || Objects.equals(theirs.getName(), impl.getName())
				&& Objects.equals(theirs.getVersion(), impl.getVersion());
	}

	/**
	 * The reference the broker gave this implementation, or {@code null} if
	 * it lists none. Never another one: a provider can offer a contract
	 * several times, and a heartbeat for the wrong reference is
	 * acknowledged while its own goes silent (#412).
	 */
	private ServiceReference discoverReferenceAfterPublish(ServiceProvider self, ServiceImplementation impl) {
		if (impl.getServiceInterfaces().isEmpty()) {
			return null;
		}
		String firstInterface = impl.getServiceInterfaces().get(0).getName();
		ConsumerCapability cap = buildCapability(impl);
		try {
			List<ServiceReference> refs = lookup.getServiceReferences(firstInterface, null, cap);
			for (ServiceReference candidate : refs) {
				if (candidate.getProvider() != null && self.getName() != null
						&& self.getName().equals(candidate.getProvider().getName()) && isOf(candidate, impl)) {
					unreferenced.remove(String.valueOf(impl.getImplementationId()));
					return candidate;
				}
			}
			return null;
		} catch (Exception unanswered) {
			// Said once: without the reference there is no heartbeat, and the
			// broker takes a provider away that promised one and is not heard.
			boolean first = unreferenced.add(String.valueOf(impl.getImplementationId()));
			LOG.log(first ? Level.WARNING : Level.FINE, () -> "[DDSR-Client] '" + impl.getImplementationId()
					+ "' cannot be looked up at the broker, so no heartbeat is sent for it and the broker takes it "
					+ "away after two missed ones. A provider needs the role service-consumer as well. The broker said: "
					+ unanswered.getMessage());
			return null;
		}
	}

	private static ConsumerCapability buildCapability(ServiceImplementation impl) {
		List<FlavorKind> kinds = new ArrayList<>();
		impl.getFlavors().forEach(f -> {
			if (f.getKind() != null && !kinds.contains(f.getKind())) {
				kinds.add(f.getKind());
			}
		});
		List<FlavorKind> effective = kinds.isEmpty() ? Arrays.asList(FlavorKind.values()) : kinds;
		ConsumerCapability cap = ServicesFactory.eINSTANCE.createConsumerCapability();
		cap.getSupportedFlavors().addAll(effective);
		return cap;
	}

	/**
	 * Called by RegistrationImpl.withdraw(). Sends a detached identity
	 * stub instead of the live objects: the broker resolves a withdraw by
	 * (name, version) anyway and never needs the interface tree, while
	 * the live tree may no longer be serializable by the time a component
	 * deactivates — the ServiceInterfaces it references typically lived
	 * in a prototype ResourceSet that emf.osgi clears on ungetService,
	 * which turns every cross-reference into a DanglingHREF (#50).
	 */
	Diagnostic withdrawInternal(ServiceProvider provider, ServiceImplementation implementation) {
		ServiceProvider stub = withdrawStub(provider, implementation);
		return implementations.withdrawImplementation(stub, stub.getImplementations().get(0));
	}

	/** Called by RegistrationImpl.update(): the live objects travel, the broker resolves by (name, version). */
	Diagnostic modifyInternal(ServiceProvider provider, ServiceImplementation implementation) {
		return implementations.modifyImplementation(provider, implementation);
	}

	/** Provider (name, version, symbolicName) containing one implementation (name, version, implementationId). */
	static ServiceProvider withdrawStub(ServiceProvider provider, ServiceImplementation implementation) {
		ServiceProvider stub = ServicesFactory.eINSTANCE.createServiceProvider();
		stub.setName(provider.getName());
		stub.setVersion(provider.getVersion());
		stub.setSymbolicName(provider.getSymbolicName());
		ServiceImplementation implStub = ServicesFactory.eINSTANCE.createServiceImplementation();
		implStub.setName(implementation.getName());
		implStub.setVersion(implementation.getVersion());
		implStub.setImplementationId(implementation.getImplementationId());
		stub.getImplementations().add(implStub);
		return stub;
	}

	/** Synthetic OK Diagnostic for the skipped re-publish on reconnect. */
	private static Diagnostic synthAlreadyPublished() {
		Diagnostic d = ServicesFactory.eINSTANCE.createDiagnostic();
		d.setSeverity(DiagnosticSeverity.OK);
		d.setSource("org.eclipse.fennec.services.client");
		d.setMessage("already published — broker holds an identical registration (im1 match)");
		return d;
	}

	/** Synthetic OK Diagnostic used for idempotent withdraw. */
	Diagnostic synthOk() {
		Diagnostic d = ServicesFactory.eINSTANCE.createDiagnostic();
		d.setSeverity(DiagnosticSeverity.OK);
		d.setSource("org.eclipse.fennec.services.client");
		d.setMessage("already withdrawn");
		return d;
	}
}
