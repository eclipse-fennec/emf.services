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

import static org.eclipse.fennec.services.ServicesPackage.Literals.SERVICE_INTERFACE__REPLACED_BY;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.CatalogStatus;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.models.ModelSource;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.broker.core.ContractAddressing;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.eclipse.fennec.services.broker.core.exception.CatalogEntryAmbiguous;
import org.eclipse.fennec.services.broker.core.exception.CatalogEntryNotFound;
import org.eclipse.fennec.services.common.CallOrigin;
import org.eclipse.fennec.services.common.CallPrincipal;

/**
 * The contracts the broker knows, and what a publish is measured
 * against.
 *
 * <p>Two jobs that look separate and are not. Governance adds,
 * deprecates and removes entries. Resolution takes the stub contracts a
 * publisher sends in its wire body and rewires them onto the live
 * entries, so that a lookup by interface name can find the result. The
 * second is why a publish cannot simply be told about the catalog: it
 * hands its implementation over to be corrected.
 *
 * <p>An entry is addressed by name, and by fingerprint when a name is
 * not enough. Nothing here compares versions: a fingerprint is
 * identity, a version communicates intent (ACQUISITION.md §11.3).
 */
final class CatalogStore {

	private static final Logger LOG =
			Logger.getLogger(CatalogStore.class.getName());

	private final BrokerState state;

	private final ColdCache cold;

	/** Where payload models come from (#256); null checks none. */
	private volatile ModelSource models;

	/** Whether a contract must pin every model its slots are typed with. */
	private volatile boolean strictModels;

	void useModels(ModelSource source, boolean strict) {
		this.models = source;
		this.strictModels = strict;
	}

	private final BrokerLimits limits;

	CatalogStore(BrokerState state, ColdCache cold, BrokerLimits limits) {
		this.limits = limits;
		this.state = state;
		this.cold = cold;
	}

	Diagnostic addCatalogEntry(ServiceInterface serviceInterface, String requestor) {
		if (serviceInterface == null || serviceInterface.getName() == null) {
			return DdsrDiagnostics.error(DdsrDiagnostics.CODE_CATALOG_ENTRY_NOT_FOUND,
					"serviceInterface and serviceInterface.name must not be null");
		}
		state.writeLock().lock();
		try {
			// (name, sd1) key (§11.2): identical content is an idempotent
			// no-op; a different contract under the same name COEXISTS as
			// its own entry — consumers address the contract they speak
			// via the fingerprint, never by name alone.
			String sd1 = ContractAddressing.fingerprint(serviceInterface);
			List<ServiceInterface> sameName = findCatalogEntriesByName(serviceInterface.getName());
			for (ServiceInterface entry : sameName) {
				if (sd1.equals(ContractAddressing.fingerprint(entry))) {
					return DdsrDiagnostics.ok("catalog entry already present (identical content), fingerprint="
							+ sd1);
				}
			}
			if (!addressable(serviceInterface.getName())) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_CATALOG_ENTRY_INVALID,
						"a contract is addressed as catalog/{name}, which '" + serviceInterface.getName()
								+ "' cannot be: a name is not blank, '.' or '..' and has no '/', '\\' or '%'");
			}
			Optional<String> full = noRoomFor(CallPrincipal.current());
			if (full.isPresent()) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_CATALOG_ENTRY_INVALID, full.get());
			}
			// The gate: a contract enters the catalog only when it
			// satisfies the model's invariants (semver, deprecation
			// shape, a security requirement that does not contradict
			// itself, ...). Nothing is touched before this.
			Optional<String> violations = Invariants.violations(serviceInterface);
			if (violations.isPresent()) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_CATALOG_ENTRY_INVALID,
						"catalog entry violates the model's invariants: " + violations.get());
			}
			// The payload models it pins resolve here (#256), and with a
			// strict broker every model its slots are typed with is pinned.
			Optional<String> unresolved = PayloadModels.violations(serviceInterface, models, strictModels);
			if (unresolved.isPresent()) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_CATALOG_ENTRY_INVALID,
						"catalog entry names payload models the broker cannot resolve: " + unresolved.get());
			}
			Diagnostic refused = placeSuccessor(serviceInterface);
			if (refused != null) {
				return refused;
			}
			Optional<String> unstorable = Storable.problem(List.of(serviceInterface));
			if (unstorable.isPresent()) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_CATALOG_ENTRY_INVALID,
						"the catalog entry cannot be stored: " + unstorable.get());
			}
			// Who put it there (#125). Set after the fingerprint
			// comparison above, though sd1 excludes it either way — the
			// canonical form names its fields rather than walking
			// attributes, which is why an audit field cannot move a
			// catalog address.
			serviceInterface.setAddedBy(CallOrigin.requestor(requestor));
			try (Change change = state.change()) {
				change.add(state.registry().getCatalog(), serviceInterface);
				state.owners().set(Owners.contractKey(serviceInterface.getName(), sd1), CallPrincipal.current(), change);
				Diagnostic d = change.save();
				if (DdsrDiagnostics.isError(d)) {
					return d;
				}
			}
			// Hand the broker's fingerprint of the accepted entry back to
			// the publisher, so producer and broker can compare views
			// without another round trip (DECISIONS_PARITY D6).
			return DdsrDiagnostics.ok("catalog entry added, fingerprint=" + sd1
					+ (sameName.isEmpty() ? ""
							: " (coexists with " + sameName.size()
							+ " other contract(s) named '" + serviceInterface.getName() + "')"));
		} finally {
			state.writeLock().unlock();
		}
	}

	/** Whether the name can be one segment of a path: HTTP servers refuse the others, even escaped. */
	private static boolean addressable(String name) {
		return !name.isBlank() && !".".equals(name) && !"..".equals(name)
				&& name.chars().noneMatch(c -> c == '/' || c == '\\' || c == '%');
	}

	/** Why the catalog takes no further contract from this caller, if it does not. */
	private Optional<String> noRoomFor(Principal caller) {
		int contracts = state.registry().getCatalog().size();
		if (contracts >= limits.contracts()) {
			return Optional.of("the catalog is full, it has " + contracts + " contracts ("
					+ BrokerLimits.CONTRACTS + "); remove some or raise the limit");
		}
		// Few catalogs are that large, and in most nobody has to be counted.
		if (caller != null && contracts >= limits.contractsPerPrincipal()
				&& state.owners().contractsOf(caller) >= limits.contractsPerPrincipal()) {
			return Optional.of(caller.getSubject() + " has " + limits.contractsPerPrincipal()
					+ " contracts in the catalog already (" + BrokerLimits.CONTRACTS_PER_PRINCIPAL
					+ "); remove some or raise the limit");
		}
		return Optional.empty();
	}

	/**
	 * Points {@code replacedBy} of a contract that is about to enter at the
	 * live entry it names; a refusal when it carries a contract the catalog
	 * does not have.
	 */
	private Diagnostic placeSuccessor(ServiceInterface entering) {
		ServiceInterface named = (ServiceInterface) BrokerState.unresolved(entering, SERVICE_INTERFACE__REPLACED_BY);
		if (named == null) {
			return null;
		}
		CatalogResolution resolution = resolveCatalogEntry(named, catalogNameOf(named),
				DdsrDiagnostics.CODE_CATALOG_ENTRY_INVALID);
		if (resolution.entry() != null) {
			entering.setReplacedBy(resolution.entry());
			return null;
		}
		return named.eIsProxy() ? null : resolution.refusal();
	}

	Diagnostic deprecateCatalogEntry(ServiceInterface serviceInterface, String requestor) {
		return deprecateCatalogEntry(serviceInterface, serviceInterface == null ? null
				: serviceInterface.getDeprecationReason(),
				serviceInterface == null ? null : serviceInterface.getReplacedBy(), requestor);
	}

	private Diagnostic deprecateCatalogEntry(ServiceInterface serviceInterface, String reason,
			ServiceInterface replacedBy, String requestor) {
		if (serviceInterface == null || serviceInterface.getName() == null) {
			return DdsrDiagnostics.error(DdsrDiagnostics.CODE_CATALOG_ENTRY_NOT_FOUND,
					"serviceInterface and serviceInterface.name must not be null");
		}
		state.writeLock().lock();
		try {
			CatalogResolution resolution = resolveCatalogEntry(serviceInterface,
					serviceInterface.getName(), DdsrDiagnostics.CODE_CATALOG_ENTRY_NOT_FOUND);
			if (resolution.refusal() != null) {
				return resolution.refusal();
			}
			ServiceInterface inCatalog = resolution.entry();
			ServiceInterface successor = replacedBy;
			if (replacedBy != null) {
				CatalogResolution named = resolveCatalogEntry(replacedBy, catalogNameOf(replacedBy),
						DdsrDiagnostics.CODE_CATALOG_ENTRY_NOT_FOUND);
				if (named.entry() != null) {
					successor = named.entry();
				} else if (!replacedBy.eIsProxy()) {
					return named.refusal();
				}
			}
			if (reason != null && !Storable.isXmlText(reason)) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_CATALOG_ENTRY_INVALID,
						"the deprecation reason cannot be stored: it holds a character that XML 1.0 cannot carry");
			}
			CatalogStatus previousStatus = inCatalog.getStatus();
			String previousReason = inCatalog.getDeprecationReason();
			ServiceInterface previousReplacedBy = inCatalog.getReplacedBy();
			String previousDeprecatedBy = inCatalog.getDeprecatedBy();

			try (Change change = state.change()) {
				change.undo(() -> {
					inCatalog.setStatus(previousStatus);
					inCatalog.setDeprecationReason(previousReason);
					inCatalog.setReplacedBy(previousReplacedBy);
					inCatalog.setDeprecatedBy(previousDeprecatedBy);
				});
				inCatalog.setStatus(CatalogStatus.DEPRECATED);
				inCatalog.setDeprecatedBy(CallOrigin.requestor(requestor));
				if (reason != null) {
					inCatalog.setDeprecationReason(reason);
				}
				if (successor != null) {
					inCatalog.setReplacedBy(successor);
				}
				return change.save();
			}
		} finally {
			state.writeLock().unlock();
		}
	}
	Diagnostic removeCatalogEntry(ServiceInterface serviceInterface, String requestor) {
		if (serviceInterface == null || serviceInterface.getName() == null) {
			return DdsrDiagnostics.error(DdsrDiagnostics.CODE_CATALOG_ENTRY_NOT_FOUND,
					"serviceInterface and serviceInterface.name must not be null");
		}
		state.writeLock().lock();
		try {
			CatalogResolution resolution = resolveCatalogEntry(serviceInterface,
					serviceInterface.getName(), DdsrDiagnostics.CODE_CATALOG_ENTRY_NOT_FOUND);
			if (resolution.refusal() != null) {
				return resolution.refusal();
			}
			ServiceInterface inCatalog = resolution.entry();
			// Strict-Reject: any live implementation that references this
			// interface blocks the removal (REQUIREMENTS FR-Catalog-Removal-StrictReject).
			// Identity, not name: the publish path rewires every live impl
			// onto its catalog entry, and with (name, sd1) coexistence a
			// same-named SIBLING contract must not block this removal.
			for (ServiceImplementation impl : state.registry().getImplementations()) {
				for (ServiceInterface si : impl.getServiceInterfaces()) {
					if (si == inCatalog) {
						return DdsrDiagnostics.error(DdsrDiagnostics.CODE_CATALOG_HAS_LIVE_IMPLS,
								"cannot remove catalog entry '" + inCatalog.getName()
										+ "': implementation '"
										+ impl.getName() + "' still publishes it");
					}
				}
			}
			// Cold entries count as live for strict-reject: they are still
			// discoverable and would fail to rehydrate without their contract.
			String parked = cold.parkedImplementationNeeding(ContractAddressing.fingerprint(inCatalog));
			if (parked != null) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_CATALOG_HAS_LIVE_IMPLS,
						"cannot remove catalog entry '" + inCatalog.getName()
								+ "': cold implementation '" + parked + "' still references it");
			}
			Diagnostic d;
			try (Change change = state.change()) {
				change.remove(state.registry().getCatalog(), inCatalog);
				state.owners().set(Owners.contractKey(inCatalog.getName(), ContractAddressing.fingerprint(inCatalog)),
						null, change);
				for (ServiceInterface other : state.registry().getCatalog()) {
					if (BrokerState.unresolved(other, SERVICE_INTERFACE__REPLACED_BY) == inCatalog) {
						// It would dangle in the snapshot.
						other.setReplacedBy(null);
						change.undo(() -> other.setReplacedBy(inCatalog));
					}
				}
				d = change.save();
				if (DdsrDiagnostics.isError(d)) {
					return d;
				}
			}
			// The one audit record a removal can leave. There is no
			// removedBy field and there cannot be one: the object that
			// would carry it is what just went away (#125).
			LOG.info("[DDSR] catalog entry '" + inCatalog.getName() + "' removed by "
					+ CallOrigin.requestor(requestor));
			return d;
		} finally {
			state.writeLock().unlock();
		}
	}
	/** Soft-deprecate the contract a name and fingerprint address. */
	Diagnostic deprecateCatalogEntry(String name, String fingerprint, ServiceInterface governance,
			String requestor) {
		// One write section for resolving and applying, and the governance
		// fields travel as values rather than being written onto the live
		// entry first. Before, the caller's reason and replacedBy were set
		// on the resolved entry with no lock held at all, and a save that
		// then failed left them there — the rollback below only knew about
		// the fields the inner call had changed.
		return state.write(() -> deprecateCatalogEntry(governanceTarget(name, fingerprint),
				governance == null ? null : governance.getDeprecationReason(),
				governance == null ? null : governance.getReplacedBy(),
				requestor));
	}
	/** Remove the contract a name and fingerprint address. */
	Diagnostic removeCatalogEntry(String name, String fingerprint, String requestor) {
		// One write section: resolving under the read lock and removing
		// under the write lock left a gap in which the entry that was
		// resolved could already be gone.
		return state.write(() -> removeCatalogEntry(governanceTarget(name, fingerprint), requestor));
	}
	/**
	 * One contract by name.
	 *
	 * <p>Several contracts may share a name — they are told apart by
	 * content fingerprint (ACQUISITION.md §11.2) — so a bare name is
	 * only answered while it addresses one.
	 */
	ServiceInterface getCatalogEntry(String name, String fingerprint) {
		return state.read(() -> Detached.contract(liveEntry(name, fingerprint)));
	}

	/** The entry itself; what is done with it happens under the lock too. */
	private ServiceInterface liveEntry(String name, String fingerprint) {
		state.readLock().lock();
		try {
			List<ServiceInterface> named = entriesNamed(name);
			if (fingerprint != null && !fingerprint.isBlank()) {
				for (ServiceInterface candidate : named) {
					if (ContractAddressing.matches(candidate, fingerprint)) {
						return candidate;
					}
				}
				throw new CatalogEntryNotFound(
						"no catalog entry named '" + name + "' with fingerprint " + fingerprint);
			}
			if (named.isEmpty()) {
				throw new CatalogEntryNotFound("no catalog entry named '" + name + "'");
			}
			if (named.size() > 1) {
				throw new CatalogEntryAmbiguous("interface name '" + name + "' names " + named.size()
						+ " coexisting contracts — address one via its fingerprint; available: "
						+ named.stream().map(ContractAddressing::fingerprint).collect(Collectors.joining(", ")));
			}
			return named.get(0);
		} finally {
			state.readLock().unlock();
		}
	}
	/**
	 * What a governance call acts on: with a fingerprint the entry
	 * itself, so content addressing hits it even where several contracts
	 * share the name; without one a name-only stub, which leaves the
	 * unambiguity rule to the operation that is about to run.
	 */
	ServiceInterface governanceTarget(String name, String fingerprint) {
		if (fingerprint == null || fingerprint.isBlank()) {
			ServiceInterface stub = ServicesFactory.eINSTANCE.createServiceInterface();
			stub.setName(name);
			return stub;
		}
		return liveEntry(name, fingerprint);
	}
	List<ServiceInterface> entriesNamed(String name) {
		List<ServiceInterface> named = new ArrayList<>();
		for (ServiceInterface entry : state.registry().getCatalog()) {
			if (entry.getName() != null && entry.getName().equals(name)) {
				named.add(entry);
			}
		}
		return named;
	}
	List<ServiceInterface> findCatalogEntriesByName(String name) {
		List<ServiceInterface> entries = new ArrayList<>();
		if (name == null) {
			return entries;
		}
		for (ServiceInterface si : state.registry().getCatalog()) {
			if (name.equals(si.getName())) {
				entries.add(si);
			}
		}
		return entries;
	}
	/**
	 * Contract addressing (ACQUISITION.md §11.2): the catalog key is
	 * {@code (name, sd1)} — same-named entries with different contracts
	 * coexist. An incoming ServiceInterface that carries content
	 * (operations or exceptions) addresses its entry EXACTLY by that
	 * content: its sd1 must match one of the same-named entries — a miss
	 * is contract drift, not a lookup fallback. A stub (name-only
	 * sibling, catalog-URL proxy, or bodyless REST call) resolves by
	 * name alone and requires the name to be unambiguous.
	 *
	 * @param notFoundCode the code for "no entry under this name" —
	 *                     differs between the publish path
	 *                     ({@code CODE_IMPL_INTERFACE_NOT_IN_CATALOG})
	 *                     and catalog governance
	 *                     ({@code CODE_CATALOG_ENTRY_NOT_FOUND})
	 */
	CatalogResolution resolveCatalogEntry(ServiceInterface incoming, String name, int notFoundCode) {
		List<ServiceInterface> entries = findCatalogEntriesByName(name);
		if (entries.isEmpty()) {
			return CatalogResolution.refuse(DdsrDiagnostics.error(notFoundCode,
					"service interface '" + name + "' is not in the catalog"));
		}
		boolean carriesContent = !((InternalEObject) incoming).eIsProxy()
				&& (!incoming.getOperations().isEmpty() || !incoming.getExceptions().isEmpty());
		if (carriesContent) {
			String sd1 = ContractAddressing.fingerprint(incoming);
			for (ServiceInterface entry : entries) {
				if (sd1.equals(ContractAddressing.fingerprint(entry))) {
					return CatalogResolution.of(entry);
				}
			}
			return CatalogResolution.refuse(DdsrDiagnostics.error(notFoundCode,
					"contract drift: '" + name + "' is in the catalog ("
					+ entries.size() + " contract(s)), but none matches the submitted content ("
					+ sd1 + ")"));
		}
		// A catalog URL may name the contract exactly, as GET /catalog/{name}
		// takes it: <broker>/catalog/{name}?fingerprint=sd1:… (#301).
		String pinned = pinnedFingerprint(incoming);
		if (pinned != null) {
			for (ServiceInterface entry : entries) {
				if (pinned.equals(ContractAddressing.fingerprint(entry))) {
					return CatalogResolution.of(entry);
				}
			}
			return CatalogResolution.refuse(DdsrDiagnostics.error(notFoundCode,
					"'" + name + "' is in the catalog (" + entries.size() + " contract(s)), but not as " + pinned));
		}
		if (entries.size() > 1) {
			return CatalogResolution.refuse(DdsrDiagnostics.error(
					DdsrDiagnostics.CODE_CATALOG_ENTRY_AMBIGUOUS,
					"interface name '" + name + "' names " + entries.size()
					+ " coexisting catalog contracts — address the contract by content "
					+ "(full ServiceInterface) or by its sd1 fingerprint"));
		}
		return CatalogResolution.of(entries.get(0));
	}
	/** The sd1 a catalog-URL proxy names with {@code ?fingerprint=}, or {@code null}. */
	static String pinnedFingerprint(ServiceInterface incoming) {
		if (!((InternalEObject) incoming).eIsProxy()) {
			return null;
		}
		URI uri = ((InternalEObject) incoming).eProxyURI();
		String query = uri == null ? null : uri.query();
		if (query == null) {
			return null;
		}
		for (String pair : query.split("&")) {
			if (pair.startsWith("fingerprint=")) {
				String value = URI.decode(pair.substring("fingerprint=".length()));
				return value.isBlank() ? null : value;
			}
		}
		return null;
	}

	/** Resolution outcome: exactly one of entry / refusal is set. */
	record CatalogResolution(ServiceInterface entry, Diagnostic refusal) {
		static CatalogResolution of(ServiceInterface entry) {
			return new CatalogResolution(entry, null);
		}
		static CatalogResolution refuse(Diagnostic refusal) {
			return new CatalogResolution(null, refusal);
		}
	}
	/**
	 * Extract the catalog-entry name from a ServiceInterface ref.
	 * Handles both:
	 * <ul>
	 *   <li>resolved SI (sibling root in the wire) → {@code si.getName()}</li>
	 *   <li>EMF proxy with URI like {@code .../catalog/Payment} →
	 *       last path segment</li>
	 * </ul>
	 */
	static String catalogNameOf(ServiceInterface si) {
		if (si == null) {
			return null;
		}
		if (!((InternalEObject) si).eIsProxy()) {
			return si.getName();
		}
		URI proxyUri =
				((InternalEObject) si).eProxyURI();
		if (proxyUri == null) {
			return null;
		}
		// Last path segment of e.g. http://broker/ddsr/rest/catalog/Payment
		int segments = proxyUri.segmentCount();
		if (segments == 0) {
			return null;
		}
		return proxyUri.segment(segments - 1);
	}
	/**
	 * Shared by publish and modify: the incoming impl.serviceInterfaces
	 * may be stub SIs (just name+version, or an href to the catalog URL)
	 * to keep the wire body self-contained. Match them against the live
	 * catalog and rewire the impl ref to the real catalog entry, so
	 * subsequent lookups by interface name can match. Refuses unknown or
	 * unidentifiable interfaces; reports deprecated ones as a note.
	 */
	ContractResolution resolveContracts(ServiceImplementation implementation) {
		StringBuilder deprecationNote = new StringBuilder();
		List<ServiceInterface> sis = implementation.getServiceInterfaces();
		for (int i = 0; i < sis.size(); i++) {
			ServiceInterface si = sis.get(i);
			String name = catalogNameOf(si);
			if (name == null || name.isBlank()) {
				return new ContractResolution(DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_INTERFACE_NOT_IN_CATALOG,
						"impl.serviceInterfaces[" + i + "] has no identifiable name — "
						+ "send it as <serviceInterfaces href=\"<broker>/catalog/{name}\"/> "
						+ "or as a sibling root with name+version set"), null);
			}
			CatalogResolution resolution = resolveCatalogEntry(si, name,
					DdsrDiagnostics.CODE_IMPL_INTERFACE_NOT_IN_CATALOG);
			if (resolution.refusal() != null) {
				return new ContractResolution(resolution.refusal(), null);
			}
			ServiceInterface inCatalog = resolution.entry();
			if (inCatalog.getStatus() == CatalogStatus.DEPRECATED) {
				if (deprecationNote.length() > 0) {
					deprecationNote.append("; ");
				}
				deprecationNote.append(name);
				if (inCatalog.getDeprecationReason() != null) {
					deprecationNote.append(" (").append(inCatalog.getDeprecationReason()).append(")");
				}
			}
			if (inCatalog != si) {
				sis.set(i, inCatalog);
				rewireContractReferences(implementation, si, inCatalog);
			}
		}
		return new ContractResolution(null, deprecationNote.length() == 0 ? null : deprecationNote.toString());
	}
	static record ContractResolution(Diagnostic refusal, String deprecationNote) {
	}
	/**
	 * Re-point everything in the implementation that referenced the
	 * published copy of a contract at the catalog entry that replaced it.
	 *
	 * <p>A publish body carries the contract along, so the broker sees two
	 * objects for one contract: the copy in the payload and the entry in
	 * its catalog. {@link #resolveContracts} keeps the catalog entry —
	 * anything else would let a publisher redefine a contract by
	 * announcing an implementation of it. But a flavor does not only
	 * reference the contract, it references single parameters and
	 * exceptions <em>inside</em> it, and those references would still
	 * point into the payload copy, which is now attached to nothing.
	 * Saving the registry then fails with "not contained in a resource".
	 *
	 * <p>The correspondence is the containment path: the two contracts are
	 * the same contract, and a catalog entry is only accepted when its
	 * fingerprint says so, which makes the path from the contract to a
	 * parameter the same on both sides.
	 *
	 * <p>This stayed invisible while the TypeScript client omitted
	 * single-valued cross-references from what it published (#79) — there
	 * simply was no reference into the contract to rewire.
	 */
	static void rewireContractReferences(ServiceImplementation implementation,
			ServiceInterface published, ServiceInterface inCatalog) {
		List<EObject> elements = new ArrayList<>();
		elements.add(implementation);
		implementation.eAllContents().forEachRemaining(elements::add);
		if (implementation.getComponentDescription() != null) {
			// Beside the implementation in its provider, and it names contracts too.
			elements.add(implementation.getComponentDescription());
		}
		for (EObject element : elements) {
			for (EReference reference : element.eClass().getEAllReferences()) {
				if (reference.isContainment() || reference.isDerived() || !element.eIsSet(reference)) {
					continue;
				}
				if (reference.isMany()) {
					@SuppressWarnings("unchecked")
					List<EObject> values = (List<EObject>) element.eGet(reference);
					for (int i = 0; i < values.size(); i++) {
						EObject replacement = counterpart(values.get(i), published, inCatalog);
						if (replacement != null) {
							values.set(i, replacement);
						}
					}
				} else {
					EObject replacement = counterpart((EObject) element.eGet(reference), published, inCatalog);
					if (replacement != null) {
						element.eSet(reference, replacement);
					}
				}
			}
		}
	}
	/**
	 * The object at the same place inside the catalog entry, or
	 * {@code null} when the reference does not point into the published
	 * copy at all and is to be left alone.
	 */
	static EObject counterpart(EObject target, ServiceInterface published, ServiceInterface inCatalog) {
		if (target == null) {
			return null;
		}
		if (target.eIsProxy()) {
			return behindProxy((InternalEObject) target, inCatalog);
		}
		if (!EcoreUtil.isAncestor(published, target)) {
			return null;
		}
		if (target == published) {
			return inCatalog;
		}
		String path = EcoreUtil.getRelativeURIFragmentPath(published, target);
		EObject counterpart = EcoreUtil.getEObject(inCatalog, path);
		if (counterpart == null) {
			LOG.warning("[DDSR] catalog entry " + inCatalog.getName() + " has nothing at " + path
					+ " — a reference of the published implementation is dropped");
		}
		return counterpart;
	}

	/**
	 * The object a wire href meant, when the href names the broker's own
	 * catalog entry.
	 *
	 * <p>A Java publisher keeps its contract in a resource whose URI is
	 * the broker's canonical {@code /catalog/{name}}, so every reference
	 * from a flavor into the contract — the operation, a parameter of a
	 * binding, an exception — arrives as
	 * {@code http://broker/ddsr/rest/catalog/Payment#//@operations.0/@parameters.1}.
	 * The codec refuses to follow any href (an XMI body must not make the
	 * broker fetch things), so what the broker holds is a proxy. The
	 * operation one was followed positionally in
	 * {@code Registrations.resolveLiveOperation}; the others were left as
	 * proxies, which nothing noticed until the invariants were asked on
	 * publish: a binding whose parameter is a proxy is a binding into
	 * nothing. The fragment is the containment path inside the contract,
	 * and the contract is the catalog entry — so the path is simply
	 * followed there.
	 *
	 * @return the object at that path in the catalog entry, or
	 *         {@code null} when the href names something else — then the
	 *         reference is left alone, as before
	 */
	static EObject behindProxy(InternalEObject proxy, ServiceInterface inCatalog) {
		URI uri = proxy.eProxyURI();
		if (uri == null || uri.fragment() == null || inCatalog.getName() == null
				|| !inCatalog.getName().equals(URI.decode(uri.lastSegment()))) {
			return null;
		}
		String fragment = uri.fragment();
		if ("/".equals(fragment)) {
			return inCatalog;
		}
		if (!fragment.startsWith("//")) {
			return null;
		}
		String path = fragment.substring(2);
		EObject found = EcoreUtil.getEObject(inCatalog, path);
		if (found == null) {
			LOG.warning("[DDSR] catalog entry " + inCatalog.getName() + " has nothing at " + path
					+ " — a reference of the published implementation stays unresolved");
		}
		return found;
	}
}
