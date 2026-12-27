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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

import org.eclipse.fennec.services.ConsumerCapability;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.broker.core.BrokerLookup;
import org.eclipse.fennec.services.client.DdsrConsumer;
import org.eclipse.fennec.services.client.DdsrServiceListener;
import org.eclipse.fennec.services.client.EventSource;
import org.eclipse.fennec.services.client.ServiceLocator;

final class ConsumerImpl implements DdsrConsumer {

	private static final Logger LOG = Logger.getLogger(ConsumerImpl.class.getName());

	private final BrokerLookup lookup;
	private final List<FlavorKind> supportedFlavors;
	private final String consumerId;
	private final ServiceListenerRegistry listeners;
	/** UPDATE_POLICY.md §3: rebind to the successor on UPGRADE_AVAILABLE instead of waiting for the retire. */
	private final boolean greedyRebind;
	private final TrackedLocators locators = new TrackedLocators();
	/** Interfaces for which the internal tracking listener is registered. */
	private final Set<String> trackedInterfaces = ConcurrentHashMap.newKeySet();
	private final DdsrServiceListener trackingListener = this::onTrackedEvent;

	/** Every locator somebody holds, for the runtime service (#126). */
	List<ServiceLocatorImpl> tracked() {
		return locators.all();
	}

	/** Whether the event stream is currently connected (#126). */
	boolean streamConnected() {
		return listeners.isStreamOpen();
	}

	@Override
	public String consumerId() {
		return consumerId;
	}

	/** The transports it said it speaks. */
	List<FlavorKind> supportedFlavors() {
		return List.copyOf(supportedFlavors);
	}

	/** Flavors beside the supported ones, by the contract that is only served over them. */
	private final Map<String, Set<FlavorKind>> servedOver = new ConcurrentHashMap<>();

	private volatile Runnable afterConnect = () -> {
	};

	ConsumerImpl(BrokerLookup lookup, List<FlavorKind> supportedFlavors, String consumerId) {
		this(lookup, supportedFlavors, consumerId, null);
	}

	ConsumerImpl(BrokerLookup lookup, List<FlavorKind> supportedFlavors, String consumerId,
			EventSource eventSource) {
		this(lookup, supportedFlavors, consumerId, eventSource, false);
	}

	ConsumerImpl(BrokerLookup lookup, List<FlavorKind> supportedFlavors, String consumerId,
			EventSource eventSource, boolean greedyRebind) {
		this.lookup = lookup;
		this.supportedFlavors = supportedFlavors;
		this.consumerId = consumerId;
		this.greedyRebind = greedyRebind;
		// On (re)connect the local view may be stale, so we re-snapshot
		// rather than expect a replay (FR-Sync-Reconnect) and deliver what
		// the listeners missed.
		this.listeners = new ServiceListenerRegistry(eventSource, this::refreshFromSnapshot, consumerId);
	}

	/** Reference ids known from lookups — the session acquisition list (ACQUISITION.md §4). */
	public Set<String> knownReferenceIds() {
		return listeners.knownReferenceIds();
	}

	@Override
	public void release(String referenceId) {
		listeners.forgetReference(referenceId);
	}

	@Override
	public AutoCloseable addServiceListener(String interfaceName, String filter,
			DdsrServiceListener listener) {
		return listeners.add(interfaceName, filter, listener);
	}

	@Override
	public void removeServiceListener(DdsrServiceListener listener) {
		listeners.remove(listener);
	}

	/**
	 * Reads every interface we listen on again and tells the listeners what
	 * they missed.
	 * <p>
	 * FR-Sync-Reconnect: after a drop the broker does not replay missed
	 * events — it keeps no per-client history and the stream carries no
	 * sequence numbers — so the consumer re-reads instead. Reading alone is
	 * not enough, though: a listener that waits for an implementation (an
	 * RSA import, a proxy registrar) only acts on an event. So the snapshot
	 * is compared with what this consumer knew, and the difference is
	 * delivered as events: {@code REGISTERED} for a reference that is new,
	 * {@code MODIFIED} for one whose implementation has another fingerprint,
	 * {@code UNREGISTERING} with reason {@code RESYNCED} for one that is no
	 * longer listed (#271).
	 * <p>
	 * Called on the initial connect too: whatever was published between a
	 * lookup and the stream coming up is heard the same way. The snapshot
	 * resolves without creating locators — a locator is something a caller
	 * holds, and nobody holds these.
	 * <p>
	 * Runs on the stream's own thread before events start flowing, so the
	 * snapshot is in place by the time the first event arrives. What the
	 * broker could not answer then is asked again until it does: the stream
	 * may stay up for weeks.
	 */
	private void refreshFromSnapshot() {
		int connect = connects.incrementAndGet();
		try {
			Set<String> open = takeSnapshot(new LinkedHashSet<>(listeners.subscribedInterfaces()));
			if (!open.isEmpty()) {
				retryLater(connect, open, 0);
			}
		} finally {
			afterConnect.run();
		}
	}

	/**
	 * What to do each time the event stream came up, after its snapshot. A
	 * stream comes back when the broker does, and a broker that restarted
	 * knows no session.
	 */
	void afterConnect(Runnable action) {
		this.afterConnect = action;
	}

	/** The connect a pending snapshot belongs to; the next one takes its own. */
	private final AtomicInteger connects = new AtomicInteger();

	/** Before a snapshot is taken again; doubled with every failure. Not final for tests. */
	long firstRetryMillis = 2000;

	private static final long LONGEST_RETRY_MILLIS = 30_000;

	/** The last thread that takes a failed snapshot again, so that a close does not leave it waiting. */
	private volatile Thread retrying;

	private void retryLater(int connect, Set<String> interfaces, int failures) {
		long millis = Math.min(firstRetryMillis << Math.min(failures, 10), LONGEST_RETRY_MILLIS);
		// A thread for as long as it takes: this happens rarely, and waits longer than it works.
		Thread retry = new Thread(() -> {
			int failed = failures;
			Set<String> open = interfaces;
			long pause = millis;
			while (!open.isEmpty()) {
				try {
					TimeUnit.MILLISECONDS.sleep(pause);
				} catch (InterruptedException interrupted) {
					return;
				}
				if (connects.get() != connect) {
					return;
				}
				open = takeSnapshot(open);
				failed++;
				pause = Math.min(firstRetryMillis << Math.min(failed, 10), LONGEST_RETRY_MILLIS);
			}
		}, "ddsr-client-snapshot");
		retry.setDaemon(true);
		retrying = retry;
		retry.start();
	}

	/** @return the interfaces the broker gave no answer for that can be used */
	private Set<String> takeSnapshot(Set<String> interfaces) {
		Set<String> open = new LinkedHashSet<>();
		if (interfaces.isEmpty()) {
			return open;
		}
		int seen = 0;
		int missed = 0;
		for (String interfaceName : interfaces) {
			try {
				int changes = -1;
				// An event that arrives during a lookup makes its answer
				// doubtful; one that does each time is no reason to wait.
				for (int i = 0; i < 3 && changes < 0; i++) {
					long asOf = listeners.revision();
					List<ServiceListenerRegistry.Listed> listed = new ArrayList<>();
					for (ServiceLocatorImpl.Resolved resolved : resolve(interfaceName, null)) {
						listed.add(new ServiceListenerRegistry.Listed(resolved.reference(),
								interfaceNamesOf(resolved.implementation()),
								ServiceListenerRegistry.implementationOf(resolved.reference())));
					}
					changes = listeners.applySnapshot(interfaceName, listed, asOf);
					if (changes >= 0) {
						seen += listed.size();
						missed += changes;
					}
				}
				if (changes < 0) {
					open.add(interfaceName);
				}
			} catch (RuntimeException lookupFailure) {
				// A stream that just came up may still race the broker.
				LOG.warning("[DDSR-Client] snapshot for " + interfaceName + " failed, asking again: " + lookupFailure);
				open.add(interfaceName);
			}
		}
		LOG.info("[DDSR-Client] snapshot after connect: " + seen
				+ " reference(s) across " + interfaces + ", " + missed + " missed change(s) delivered");
		return open;
	}

	private static Set<String> interfaceNamesOf(ServiceImplementation impl) {
		if (impl == null) {
			return Set.of();
		}
		Set<String> names = new LinkedHashSet<>();
		for (ServiceInterface si : impl.getServiceInterfaces()) {
			if (si.getName() != null) {
				names.add(si.getName());
			}
		}
		return names;
	}


	/** Stop listening; the locators handed out stay valid as objects. */
	void close() {
		connects.incrementAndGet();
		Thread retry = retrying;
		if (retry != null) {
			retry.interrupt();
		}
		listeners.close();
	}

	@Override
	public Optional<ServiceLocator> findFirst(String interfaceName, String filter, FlavorKind flavor) {
		if (supportedFlavors != null && !supportedFlavors.isEmpty() && !supportedFlavors.contains(flavor)) {
			servedOver.computeIfAbsent(interfaceName, name -> ConcurrentHashMap.newKeySet()).add(flavor);
		}
		return findFirst(interfaceName, filter);
	}

	@Override
	public List<ServiceLocator> find(String interfaceName, String filter) {
		ConsumerCapability cap = buildCapability(interfaceName);
		List<ServiceReference> refs = lookup.getServiceReferences(interfaceName, filter, cap);
		if (refs.isEmpty()) {
			return List.of();
		}
		// BrokerLookup contract: returned references carry their provider
		// chain (impl + flavors) populated either by direct EMF traversal
		// (embedded) or by the REST proxy after deserialising the
		// envelope. We ask the lookup for the impl by reference rather
		// than walking ourselves, so flavor selection stays consistent
		// across transports.
		List<ServiceLocator> result = new ArrayList<>(refs.size());
		for (ServiceReference ref : refs) {
			ServiceImplementation impl = lookup.getImplementationForReference(ref);
			if (impl == null) {
				// Withdrawn after the lookup had listed it.
				continue;
			}
			// Remember which interfaces this reference serves. An
			// UNREGISTERING event carries no interface information — by then
			// the implementation is detached — so what we learn here is what
			// lets us route the withdrawal of a service we looked up.
			listeners.noteReference(ref.getId(), interfaceNamesOf(impl), ServiceListenerRegistry.implementationOf(ref));
			ServiceLocatorImpl locator = new ServiceLocatorImpl(ref, impl, this::resolve, interfaceName, filter);
			track(locator);
			result.add(locator);
		}
		return result;
	}

	// ------------------------------------------------------------------
	// Locator tracking (#57): locators follow their service
	// ------------------------------------------------------------------

	/** The same lookup as find(), without locators and without claiming anything. */
	private List<ServiceLocatorImpl.Resolved> resolve(String interfaceName, String filter) {
		List<ServiceReference> refs = lookup.getServiceReferences(interfaceName, filter, buildCapability(interfaceName));
		List<ServiceLocatorImpl.Resolved> resolved = new ArrayList<>(refs.size());
		for (ServiceReference ref : refs) {
			ServiceImplementation impl = lookup.getImplementationForReference(ref);
			if (impl != null) {
				resolved.add(new ServiceLocatorImpl.Resolved(ref, impl));
			}
		}
		return resolved;
	}

	private void track(ServiceLocatorImpl locator) {
		locators.bound(locator, locator.boundReferenceId(), null);
		locator.onRebound(this::rebound);
		// Interest in the interface keeps the event stream open and puts the
		// interface into the reconnect snapshot: one internal listener per
		// interface, for as long as the client lives.
		if (locator.interfaceName() != null && trackedInterfaces.add(locator.interfaceName())) {
			listeners.add(locator.interfaceName(), null, trackingListener);
		}
	}

	/** Another reference is in use now, and claimed for it. */
	private void rebound(ServiceLocatorImpl locator, String previousReferenceId) {
		String id = locator.boundReferenceId();
		locators.bound(locator, id, previousReferenceId);
		listeners.noteReference(id, interfaceNamesOf(locator.lastKnownImplementation()),
				ServiceListenerRegistry.implementationOf(locator.reference()));
	}

	private void onTrackedEvent(ServiceEvent event) {
		if (event.getReference() == null || event.getReference().getId() == null) {
			return;
		}
		for (ServiceLocatorImpl locator : locators.boundTo(event.getReference().getId())) {
			locator.onEvent(event, greedyRebind);
		}
	}

	/** Test hook: number of locators currently tracked. */
	int trackedLocatorCount() {
		return locators.all().size();
	}

	private ConsumerCapability buildCapability(String interfaceName) {
		if ((supportedFlavors == null || supportedFlavors.isEmpty())
				&& (consumerId == null || consumerId.isBlank())) {
			return null;
		}
		ConsumerCapability cap = ServicesFactory.eINSTANCE.createConsumerCapability();
		if (supportedFlavors != null) {
			cap.getSupportedFlavors().addAll(supportedFlavors);
			cap.getSupportedFlavors().addAll(servedOver.getOrDefault(interfaceName, Set.of()));
		}
		if (consumerId != null && !consumerId.isBlank()) {
			cap.setConsumerId(consumerId);
		}
		return cap;
	}
}
