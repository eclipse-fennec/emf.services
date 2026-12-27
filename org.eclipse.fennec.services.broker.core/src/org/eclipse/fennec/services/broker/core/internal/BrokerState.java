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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.RegistryKind;
import org.eclipse.fennec.services.RemoteServiceRegistry;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceRegistration;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.eclipse.fennec.services.xmi.codec.ConfinedResourceSet;

/**
 * What every part of the broker shares: the registry model, the lock
 * that guards it, the file it is saved to, and the handles that only
 * exist at runtime.
 *
 * <p>This is deliberately not one of the seven concerns. The concerns
 * are behaviours over one registry, not seven separate stores, and
 * pretending otherwise would mean seven copies of the same locking and
 * saving. Naming the shared part instead makes each behaviour's use of
 * it visible: a component that only reads takes the read lock and never
 * calls {@link #persist()}.
 */
final class BrokerState {

	private static final Logger LOG = Logger.getLogger(BrokerState.class.getName());

	private static final String DEFAULT_SNAPSHOT_PATH = "./broker-state.xmi";

	private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

	private final Resource resource;

	private final Path snapshotPath;

	/**
	 * Serializes {@link #persist()} against itself: a snapshot runs under
	 * the <em>read</em> lock, so two concurrent snapshots (or a snapshot
	 * racing the deactivate path) would otherwise write the same resource
	 * to the same file at the same time.
	 */
	private final Object persistMonitor = new Object();

	private final RemoteServiceRegistry registry;

	/**
	 * The runtime home of the provider-side handles. Registrations have
	 * no containment place in the persisted registry — they carry their
	 * links as model references instead (ACQUISITION.md §8). Insertion
	 * order, deterministic, guarded by the broker lock.
	 */
	private final List<ServiceRegistration> registrations = new ArrayList<>();

	/** The same by reference id, which every heartbeat and every lookup asks for. */
	private final Map<String, ServiceRegistration> registrationsById = new HashMap<>();

	/** Whether a snapshot was read, so the caller knows to rebuild the index. */
	private final boolean rehydrated;

	/**
	 * The domain this broker serves, or {@code null} for the default one.
	 * One per broker in the first version (SECURITY.md §3): which tokens
	 * belong to it is the verifier's issuer and audience, so a token of
	 * another domain never gets this far. What is left to do here is to
	 * say so on what a call creates.
	 */
	private final String domain;

	/** Whose the registrations are, over a restart too. */
	private final Owners owners;

	private final SteadyClock clock;

	BrokerState(Path snapshotPath, String domain, SteadyClock clock) {
		this.clock = clock;
		this.snapshotPath = snapshotPath != null ? snapshotPath : Paths.get(DEFAULT_SNAPSHOT_PATH);
		this.domain = domain == null || domain.isBlank() ? null : domain.trim();

		this.owners = new Owners(this.snapshotPath);

		// EMF setup: register the DDSR package. This has to work both in
		// OSGi (where emf.osgi may have registered already) and in plain
		// Java tests. The snapshot is read in a set that opens nothing
		// else: what it holds came from providers, and so did every
		// reference in it.
		ServicesPackage.eINSTANCE.eClass();
		RemoteServiceRegistry kept = null;
		Resource loaded = null;
		if (Files.isRegularFile(this.snapshotPath)) {
			try {
				loaded = emptyResourceSet().getResource(uri(), true);
				kept = loaded.getContents().isEmpty() ? null
						: (RemoteServiceRegistry) loaded.getContents().get(0);
			} catch (RuntimeException unreadable) {
				keepUnreadable(unreadable);
			}
		}
		if (kept != null) {
			this.resource = loaded;
			this.registry = kept;
			this.rehydrated = true;
		} else {
			this.resource = emptyResourceSet().createResource(uri());
			this.registry = freshRegistry();
			this.resource.getContents().add(this.registry);
			this.rehydrated = false;
		}
	}

	private URI uri() {
		return URI.createFileURI(snapshotPath.toAbsolutePath().toString());
	}

	/** It opens the snapshot and nothing else. */
	private ResourceSet emptyResourceSet() {
		return new ConfinedResourceSet(uri());
	}

	/**
	 * The broker starts empty then, and its first change writes a new
	 * snapshot, so the old one gets another name first. A broker that cannot
	 * even do that does not start: it would destroy the only copy.
	 */
	private void keepUnreadable(RuntimeException unreadable) {
		try {
			Path aside = KeptFile.setAside(snapshotPath);
			LOG.log(Level.SEVERE, "[DDSR] the snapshot " + snapshotPath.toAbsolutePath()
					+ " cannot be read. It is kept as " + aside
					+ ", and the broker starts with an EMPTY registry: providers have to register again", unreadable);
		} catch (IOException stuck) {
			stuck.addSuppressed(unreadable);
			throw new UncheckedIOException("the snapshot " + snapshotPath.toAbsolutePath()
					+ " cannot be read and cannot be kept under another name; the broker does not start,"
					+ " because its first change would overwrite it", stuck);
		}
	}

	private static RemoteServiceRegistry freshRegistry() {
		RemoteServiceRegistry fresh = ServicesFactory.eINSTANCE.createRemoteServiceRegistry();
		fresh.setName("ddsr-broker");
		fresh.setKind(RegistryKind.REMOTE);
		return fresh;
	}

	/** True when a snapshot was read and the transient handles need rebuilding. */
	boolean rehydrated() {
		return rehydrated;
	}

	RemoteServiceRegistry registry() {
		return registry;
	}

	/** Every live registration, in the order they came; changed with {@link #register} and {@link #unregister} only. */
	List<ServiceRegistration> registrations() {
		return Collections.unmodifiableList(registrations);
	}

	void register(ServiceRegistration registration) {
		register(registrations.size(), registration);
	}

	private void register(int index, ServiceRegistration registration) {
		registrations.add(index, registration);
		registrationsById.put(registration.getReference().getId(), registration);
	}

	/** Drops a registration; taken back, it is at its place again. */
	void unregister(ServiceRegistration registration, Change change) {
		int index = registrations.indexOf(registration);
		if (index < 0) {
			return;
		}
		drop(registration);
		change.undo(() -> register(index, registration));
	}

	void drop(ServiceRegistration registration) {
		registrations.remove(registration);
		registrationsById.remove(registration.getReference().getId());
	}

	Resource resource() {
		return resource;
	}

	Path snapshotPath() {
		return snapshotPath;
	}

	Lock readLock() {
		return lock.readLock();
	}

	Lock writeLock() {
		return lock.writeLock();
	}

	/** Runs a read under the read lock. */
	<T> T read(Supplier<T> action) {
		lock.readLock().lock();
		try {
			return action.get();
		} finally {
			lock.readLock().unlock();
		}
	}

	/** Runs a mutation under the write lock. */
	<T> T write(Supplier<T> action) {
		lock.writeLock().lock();
		try {
			return action.get();
		} finally {
			lock.writeLock().unlock();
		}
	}

	SteadyClock clock() {
		return clock;
	}

	Owners owners() {
		return owners;
	}

	/** Starts a change; to be made with the write lock held. */
	Change change() {
		return new Change(this);
	}

	/**
	 * Writes the registry to its file, completely or not at all.
	 *
	 * <p>Every acknowledged mutation is saved before it is announced, so
	 * a subscriber never hears about a change that a restart would undo.
	 * A mutation goes through {@link #change()}, which takes it back when
	 * this fails.
	 */
	Diagnostic persist() {
		synchronized (persistMonitor) {
			try {
				ByteArrayOutputStream document = new ByteArrayOutputStream();
				resource.save(document, Map.of(XMLResource.OPTION_ENCODING, "UTF-8"));
				owners.beforeSnapshot();
				KeptFile.write(snapshotPath, document.toByteArray());
				owners.afterSnapshot();
				return DdsrDiagnostics.ok();
			} catch (IOException | RuntimeException failure) {
				// EMF throws a RuntimeException for what XML cannot carry.
				LOG.log(Level.WARNING, "[DDSR] the registry could not be saved to " + snapshotPath, failure);
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_PERSISTENCE_FAILED,
						"failed to persist registry snapshot: " + failure.getMessage());
			}
		}
	}

	ServiceProvider providerNamed(String name, String version) {
		if (name == null) {
			return null;
		}
		for (ServiceProvider provider : registry.getProviders()) {
			if (name.equals(provider.getName()) && Objects.equals(version, provider.getVersion())) {
				return provider;
			}
		}
		return null;
	}

	ServiceRegistration registrationOf(ServiceImplementation implementation) {
		for (ServiceRegistration registration : registrations) {
			if (registration.getImplementation() == implementation) {
				return registration;
			}
		}
		return null;
	}

	ServiceRegistration registrationWithReferenceId(String referenceId) {
		return referenceId == null ? null : registrationsById.get(referenceId);
	}

	/** The implementation with this (name, version) among the given ones. */
	static ServiceImplementation implementationNamed(List<ServiceImplementation> candidates,
			String name, String version) {
		if (name == null) {
			return null;
		}
		for (ServiceImplementation candidate : candidates) {
			if (name.equals(candidate.getName()) && Objects.equals(version, candidate.getVersion())) {
				return candidate;
			}
		}
		return null;
	}

	/**
	 * What a single-valued reference points at, a proxy as the proxy: a
	 * generated getter would go and load it, with the lock held.
	 */
	static EObject unresolved(EObject from, EReference reference) {
		return (EObject) from.eGet(reference, false);
	}

	/** How a registration is named in a log line. */
	static String identityOf(ServiceRegistration registration) {
		ServiceImplementation impl = registration.getImplementation();
		return impl == null ? "?" : impl.getName() + "/" + impl.getVersion();
	}

	/**
	 * Returns a <b>detached copy</b> of the registry, created under the
	 * read lock. Callers (the REST layer serializing it as an entity, the
	 * self-publisher scanning names) work on a consistent snapshot while
	 * concurrent mutations proceed — serializing the <em>live</em> tree
	 * outside the lock was a torn-document race, and it leaked
	 * {@code file:} hrefs of the snapshot path into responses (W1).
	 * <p>
	 * The copy is the registry plus its providers, cross-references
	 * rewired, and the providers are left in no resource at all. That is
	 * what makes them travel with an answer (#88): a value that
	 * references an object nobody contains carries it as a sibling root,
	 * so {@code /registry} and {@code listCatalog} are one document whose
	 * {@code implementations} and {@code providers} point into it. They
	 * used to be parked in a throwaway resource {@code services:registry},
	 * which gave the references a target in memory and left them as
	 * hrefs into a document nobody was sent (#174).
	 */
	RemoteServiceRegistry getRegistry() {
		lock.readLock().lock();
		try {
			EcoreUtil.Copier copier = new EcoreUtil.Copier(false);
			RemoteServiceRegistry registryCopy = (RemoteServiceRegistry) copier.copy(registry);
			copier.copyAll(new ArrayList<>(registry.getProviders()));
			copier.copyReferences();
			return registryCopy;
		} finally {
			lock.readLock().unlock();
		}
	}

	/** The domain this broker serves; {@code null} is the default domain. */
	String domain() {
		return domain;
	}

	Diagnostic snapshot() {
		lock.readLock().lock();
		try {
			return persist();
		} finally {
			lock.readLock().unlock();
		}
	}
}
