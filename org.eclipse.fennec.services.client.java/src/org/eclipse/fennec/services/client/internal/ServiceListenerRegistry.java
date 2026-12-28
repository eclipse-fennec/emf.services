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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Logger;

import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.ServiceEventType;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.broker.core.ServiceEventReasons;
import org.eclipse.fennec.services.client.DdsrServiceListener;
import org.eclipse.fennec.services.client.EventSource;

/**
 * Keeps the registered {@link DdsrServiceListener}s and routes incoming
 * events to the ones that asked for the affected interface.
 * <p>
 * The stream is opened lazily on the first listener and closed with the
 * last, so a consumer that never listens pays for no connection.
 * <p>
 * <b>How an event is routed.</b> A {@code ServiceEvent} carries only
 * type, reference and timestamp — the reference is the identity, exactly
 * as in {@code org.osgi.framework.ServiceEvent}. For a REGISTERED event
 * the wire document also carries the implementation, so the interfaces
 * can be read off it; that mapping is remembered per reference id. An
 * UNREGISTERING event cannot carry it: by then the implementation is
 * detached from its provider and no longer resolvable, which is
 * deliberate (see the withdraw path in {@code DdsrBrokerImpl}). The
 * remembered mapping covers the normal case of a consumer that saw the
 * registration.
 * <p>
 * If an event's interfaces cannot be determined, it goes to <em>all</em>
 * listeners rather than being dropped. Over-delivery is recoverable — a
 * listener can ignore a reference it does not hold — whereas a silently
 * dropped UNREGISTERING leaves a consumer bound to a service that is
 * gone.
 */
final class ServiceListenerRegistry implements EventSource.Handler {

	private static final Logger LOG = Logger.getLogger(ServiceListenerRegistry.class.getName());

	private record Entry(String interfaceName, String filter, DdsrServiceListener listener) {
	}

	private final List<Entry> entries = new CopyOnWriteArrayList<>();

	/**
	 * What this consumer knows of a reference, from registrations and
	 * lookups.
	 *
	 * @param implementation the fingerprint of the implementation it was
	 *        last heard with, or {@code null} when nobody said
	 * @param claimed whether it counts as acquired. A consumer that let go
	 *        of a reference still knows it: it is no news with the next
	 *        snapshot, and its withdrawal still goes to the right listeners
	 * @param told whether the listeners heard that it is there. What a lookup
	 *        found is known to whoever asked, and to nobody else
	 */
	private record Known(Set<String> interfaces, String implementation, boolean claimed, boolean told) {
	}

	/** Guards what is known and what is still to be delivered; nobody's code runs under it. */
	private final Object state = new Object();

	private final Map<String, Known> known = new LinkedHashMap<>();

	/** Moves with everything learned that is not from a snapshot. */
	private long revision;

	private record Delivery(ServiceEvent event, Set<String> affected) {
	}

	/** In the order the changes were taken in; one thread at a time hands them out. */
	private final Queue<Delivery> pending = new ArrayDeque<>();

	private boolean delivering;

	/**
	 * The reference ids this consumer currently knows from lookups —
	 * exactly the acquisition list of the session protocol
	 * (ACQUISITION.md §4: "der Client hat alles schon").
	 */
	public Set<String> knownReferenceIds() {
		synchronized (state) {
			Set<String> claimed = new LinkedHashSet<>();
			known.forEach((id, what) -> {
				if (what.claimed()) {
					claimed.add(id);
				}
			});
			return claimed;
		}
	}

	private final EventSource eventSource;

	private final Runnable onStreamEstablished;

	private AutoCloseable subscription;

	private boolean closed;

	/** Whether the source has a connection, as far as it says; asked for is not connected. */
	private volatile boolean connected;

	/**
	 * @param eventSource          may be {@code null} — then listener
	 *                             registration is accepted but nothing is
	 *                             ever delivered, which is what a client
	 *                             without an event transport should do
	 *                             rather than fail
	 * @param onStreamEstablished  invoked when the stream comes up, so the
	 *                             caller can re-snapshot (FR-Sync-Reconnect)
	 */
	ServiceListenerRegistry(EventSource eventSource, Runnable onStreamEstablished) {
		this(eventSource, onStreamEstablished, null);
	}

	/**
	 * @param consumerId the name this consumer uses for its session, so
	 *        the broker can tie the stream to it; {@code null} stays
	 *        anonymous and the stream behaves exactly as before
	 */
	ServiceListenerRegistry(EventSource eventSource, Runnable onStreamEstablished, String consumerId) {
		this.eventSource = eventSource;
		this.onStreamEstablished = onStreamEstablished;
		this.consumerId = consumerId;
	}

	private final String consumerId;

	synchronized AutoCloseable add(String interfaceName, String filter, DdsrServiceListener listener) {
		Entry entry = new Entry(interfaceName, filter, listener);
		entries.add(entry);
		openIfNeeded();
		return () -> remove(listener);
	}


	/**
	 * The client is going away: the stream goes with it. Without this the
	 * reader thread outlives the component — and the framework — and
	 * keeps decoding events against a ResourceSet that is no longer
	 * there, once per instance that ever lived (found by the RSA TCK,
	 * whose child frameworks come and go).
	 */
	synchronized void close() {
		closed = true;
		closeStream();
	}

	private void closeStream() {
		connected = false;
		if (subscription == null) {
			return;
		}
		try {
			subscription.close();
		} catch (Exception closeFailure) {
			LOG.warning("[DDSR-Client] closing the event stream failed: " + closeFailure);
		}
		subscription = null;
	}

	synchronized void remove(DdsrServiceListener listener) {
		entries.removeIf(e -> e.listener() == listener);
		closeIfUnused();
	}

	/**
	 * Stops claiming a reference this consumer no longer uses.
	 *
	 * <p>The note is what the session protocol sends as an acquisition,
	 * so dropping it is how a consumer lets go. Until this existed, the
	 * only thing that ever removed a claim was the service going away —
	 * which is the wrong way round for a drain, because a drain is
	 * waiting for consumers to let go before it takes the service away.
	 */
	void forgetReference(String referenceId) {
		synchronized (state) {
			known.computeIfPresent(referenceId, (id, what) -> new Known(what.interfaces(), what.implementation(), false, what.told()));
		}
	}

	/**
	 * Remembers a reference this consumer looked up, and claims it. What was
	 * known of its implementation stays: locators bound to the earlier one
	 * still have to hear that it changed.
	 *
	 * <p>Whoever listens for one of its interfaces is told with the next
	 * snapshot, unless an event does so before: the lookup may have been
	 * somebody else's, such as a call that failed while the stream was down
	 * and went to another implementation. Hearing of one twice is harmless,
	 * never hearing of it is not.
	 */
	void noteReference(String referenceId, Set<String> interfaceNames, String implementation) {
		if (referenceId == null || interfaceNames == null || interfaceNames.isEmpty()) {
			return;
		}
		synchronized (state) {
			Known before = known.get(referenceId);
			if (before == null) {
				revision++;
			}
			known.put(referenceId, new Known(Set.copyOf(interfaceNames),
					before != null && before.implementation() != null ? before.implementation() : implementation, true,
					before != null ? before.told() : !isListenedFor(interfaceNames)));
		}
	}

	private boolean isListenedFor(Set<String> interfaceNames) {
		return entries.stream().anyMatch(entry -> interfaceNames.contains(entry.interfaceName()));
	}

	/** One reference of a snapshot. */
	record Listed(ServiceReference reference, Set<String> interfaces, String implementation) {
	}

	/** To be passed to {@link #applySnapshot} with what was looked up after asking. */
	long revision() {
		synchronized (state) {
			return revision;
		}
	}

	/**
	 * Compares what the broker lists for an interface with what is known,
	 * takes it over and delivers the difference (#271).
	 *
	 * @param asOf the {@link #revision()} before the lookup. If something was
	 *        learned since, the list may be older than that, and nobody can
	 *        tell which is right
	 * @return how many changes were delivered, or -1 when the list was not
	 *         used and has to be looked up again
	 */
	int applySnapshot(String interfaceName, List<Listed> listed, long asOf) {
		int missed = 0;
		synchronized (state) {
			if (revision != asOf) {
				return -1;
			}
			Set<String> ids = new LinkedHashSet<>();
			for (Listed one : listed) {
				String id = one.reference().getId();
				ids.add(id);
				Known before = known.get(id);
				Set<String> interfaces = one.interfaces().isEmpty() ? Set.of(interfaceName) : one.interfaces();
				known.put(id, new Known(interfaces,
						one.implementation() != null || before == null ? one.implementation() : before.implementation(),
						before == null || before.claimed(), true));
				if (before == null || !before.told()) {
					pending.add(new Delivery(event(ServiceEventType.REGISTERED, one.reference(), null), interfaces));
					missed++;
				}
				if (before != null && one.implementation() != null && before.implementation() != null
						&& !one.implementation().equals(before.implementation())) {
					pending.add(new Delivery(event(ServiceEventType.MODIFIED, one.reference(), null), interfaces));
					missed++;
				}
			}
			for (Map.Entry<String, Known> before : List.copyOf(known.entrySet())) {
				if (before.getValue().interfaces().contains(interfaceName) && !ids.contains(before.getKey())) {
					known.remove(before.getKey());
					ServiceReference gone = ServicesFactory.eINSTANCE.createServiceReference();
					gone.setId(before.getKey());
					pending.add(new Delivery(event(ServiceEventType.UNREGISTERING, gone, ServiceEventReasons.RESYNCED),
							before.getValue().interfaces()));
					missed++;
				}
			}
		}
		deliver();
		return missed;
	}

	private static ServiceEvent event(ServiceEventType type, ServiceReference reference, String reason) {
		ServiceEvent event = ServicesFactory.eINSTANCE.createServiceEvent();
		event.setType(type);
		event.setReference(reference);
		event.setTimestamp(new Date());
		event.setReasonCode(reason);
		return event;
	}

	int listenerCount() {
		return entries.size();
	}

	boolean isStreamOpen() {
		return connected;
	}

	private void openIfNeeded() {
		if (!closed && subscription == null && eventSource != null && !entries.isEmpty()) {
			// A source may return null when its transport is not up yet.
			// Leaving subscription null means the next registration tries
			// again, rather than us holding a dead handle forever.
			subscription = eventSource.open(this, consumerId);
		}
	}

	private void closeIfUnused() {
		if (subscription != null && entries.isEmpty()) {
			closeStream();
		}
	}

	@Override
	public void onStreamEstablished() {
		connected = true;
		if (onStreamEstablished != null) {
			onStreamEstablished.run();
		}
	}

	/**
	 * The source stopped for good (#171). The handle is dropped, not
	 * closed — there is nothing left to close — so the next listener
	 * opens a new stream instead of finding a dead one.
	 */
	@Override
	public synchronized void onStreamEnded() {
		connected = false;
		subscription = null;
	}

	@Override
	public void onStreamLost() {
		connected = false;
	}

	@Override
	public void onEvent(ServiceEvent event) {
		if (event == null) {
			return;
		}
		synchronized (state) {
			revision++;
			pending.add(new Delivery(event, interfacesOf(event)));
		}
		deliver();
	}

	/**
	 * Hands out what is pending, outside every lock. While one thread does,
	 * another one's events wait in the queue: a listener hears one at a time,
	 * in the order they happened.
	 */
	private void deliver() {
		while (true) {
			Delivery next;
			synchronized (state) {
				if (delivering || (next = pending.poll()) == null) {
					return;
				}
				delivering = true;
			}
			try {
				deliver(next.event(), next.affected());
			} finally {
				synchronized (state) {
					delivering = false;
				}
			}
		}
	}

	private void deliver(ServiceEvent event, Set<String> affected) {
		for (Entry entry : entries) {
			if (!affected.isEmpty() && !affected.contains(entry.interfaceName())) {
				continue;
			}
			try {
				entry.listener().serviceChanged(event);
			} catch (RuntimeException listenerFailure) {
				// One bad listener must not stop delivery to the others.
				LOG.warning("[DDSR-Client] service listener threw, continuing: " + listenerFailure);
			}
		}
	}

	/**
	 * Interfaces the event is about — read off the document when it is
	 * there, otherwise from what we remembered for this reference.
	 * Empty means "unknown", which the caller treats as "deliver to all".
	 */
	private Set<String> interfacesOf(ServiceEvent event) {
		ServiceReference reference = event.getReference();
		if (reference == null) {
			return Set.of();
		}
		String referenceId = reference.getId();
		Set<String> fromDocument = fromDocument(reference);
		// Read what we remember BEFORE forgetting it: for a withdrawal
		// this map may be the only thing that can still name the
		// interfaces, and the caller needs them to route the event.
		Known remembered = referenceId == null ? null : known.get(referenceId);

		// The service is gone; stop remembering it — whether or not the
		// document happened to carry its interfaces. Forgetting used to
		// sit after an early return that a self-contained UNREGISTERING
		// always took, which is every withdrawal the broker sends. The
		// map therefore only ever grew, and since it IS the session's
		// acquisition list (ACQUISITION.md §4), a long-lived consumer
		// kept claiming leases on services that had been gone for hours
		// (#124).
		if ((event.getType() == ServiceEventType.UNREGISTERING || event.getType() == ServiceEventType.RETIRED)
				&& referenceId != null) {
			known.remove(referenceId);
		}

		if (!fromDocument.isEmpty()) {
			if (event.getType() == ServiceEventType.REGISTERED || event.getType() == ServiceEventType.MODIFIED) {
				known.put(referenceId, new Known(fromDocument, implementationOf(reference),
						remembered == null || remembered.claimed(),
						event.getType() == ServiceEventType.REGISTERED || remembered != null && remembered.told()));
			}
			return fromDocument;
		}
		return remembered != null ? remembered.interfaces() : Set.of();
	}

	/** The fingerprint of its implementation, as the broker writes it on a reference. */
	static String implementationOf(ServiceReference reference) {
		for (Property property : reference.getProperties()) {
			if ("ddsr.impl.fingerprint".equals(property.getName()) && property instanceof StringProperty text) {
				return text.getValue();
			}
		}
		return null;
	}

	private static Set<String> fromDocument(ServiceReference reference) {
		ServiceProvider provider = reference.getProvider();
		if (provider == null) {
			return Set.of();
		}
		// The broker builds one document per event containing exactly the
		// implementation the reference belongs to, so every implementation
		// present here is the right one to read interfaces from.
		Set<String> names = new LinkedHashSet<>();
		for (ServiceImplementation impl : provider.getImplementations()) {
			for (ServiceInterface si : impl.getServiceInterfaces()) {
				if (si.getName() != null) {
					names.add(si.getName());
				}
			}
		}
		return names;
	}

	/** Snapshot of the current listeners, for diagnostics. */
	List<String> subscribedInterfaces() {
		List<String> names = new ArrayList<>();
		for (Entry e : entries) {
			names.add(e.interfaceName());
		}
		return names;
	}
}
