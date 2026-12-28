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

package org.eclipse.fennec.services.broker.rest.internal;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.broker.core.BrokerLookup;
import org.eclipse.fennec.services.broker.core.BrokerSessions;
import org.eclipse.fennec.services.broker.core.EventDocument;
import org.eclipse.fennec.services.broker.core.EventSink;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.eclipse.fennec.services.common.LogText;
import org.eclipse.fennec.services.invocation.Broadcast;
import org.eclipse.fennec.services.invocation.BroadcastReceivers;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;

/**
 * The events contract ({@code BrokerEvents}), as a service the generic
 * distribution can serve (#252).
 *
 * <p>The broker's events used to have a transport of their own — an SSE
 * resource and a bridge that wrote its frames. They are a contract now:
 * {@code events()} is a stream every receiver shares, and the generic REST
 * distribution serves it as it serves any broadcast. This class is the
 * source: the broker's event sink, turning every event into the next
 * value — the event with what it is about, copied out of the broker's
 * state ({@link EventDocument}).
 *
 * <p>Two things the broker needs beyond a plain broadcast. When an event
 * could not be delivered ({@link #resyncRequired}) every run of the stream
 * ends, every receiver is told the stream is over and takes a fresh
 * snapshot when it connects again (#124). And a receiver that says which
 * consumer it is ties its connection to that consumer's session: the
 * broker hears when the consumer's last stream goes (ACQUISITION.md §4).
 */
@Component(service = { BrokerEventsRest.class, EventSink.class }, immediate = true,
		property = "ddsr.contract=BrokerEvents")
public class BrokerEventsRest implements EventSink, BroadcastReceivers {

	private static final Logger LOG = Logger.getLogger(BrokerEventsRest.class.getName());

	/** The request parameter a receiver names its consumer with. */
	static final String CONSUMER_ID = "consumerId";

	/** The events, for every subscriber the distribution makes. */
	private final Broadcast<ServiceEvent> events = new Broadcast<>();

	/** How many streams each consumer holds — reported when the first comes and the last goes (#127). */
	private final Map<String, Integer> streamsPerConsumer = new ConcurrentHashMap<>();

	/**
	 * The broker this sink is part of. Dynamic and optional on purpose:
	 * the broker binds its event sinks, this one among them, while it is
	 * being built — a static reference back to it is a cycle Declarative
	 * Services refuses. Until it is there, an event is copied without the
	 * lookup ({@link EventDocument} falls back to what the event carries).
	 */
	private final AtomicReference<BrokerLookup> broker = new AtomicReference<>();

	/** The sessions a receiver's connection is tied to; the same broker, for the same reason. */
	private final AtomicReference<BrokerSessions> sessions = new AtomicReference<>();

	@Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC)
	void setBroker(BrokerLookup lookup) {
		broker.set(lookup);
	}

	void unsetBroker(BrokerLookup lookup) {
		broker.compareAndSet(lookup, null);
	}

	@Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC)
	void setSessions(BrokerSessions brokerSessions) {
		sessions.set(brokerSessions);
	}

	void unsetSessions(BrokerSessions brokerSessions) {
		sessions.compareAndSet(brokerSessions, null);
	}

	/** The contract's one operation: every event, from now on, for every receiver. */
	public Flow.Publisher<ServiceEvent> events() {
		return events.publisher();
	}

	@Override
	public void publish(ServiceEvent event) {
		if (!events.hasReceivers()) {
			return;
		}
		ServiceEvent value;
		try {
			List<EObject> roots = EventDocument.roots(event, broker.get());
			value = (ServiceEvent) roots.get(0);
		} catch (RuntimeException failure) {
			LOG.warning("[DDSR] could not render an event: " + failure);
			return;
		}
		events.accept(value);
	}

	/**
	 * Ends every run, so that every receiver re-reads what it holds
	 * (#124): the cheaper truth than a frame of its own, because a
	 * consumer already re-reads everything when its stream comes up.
	 */
	@Override
	public void resyncRequired() {
		if (!events.hasReceivers()) {
			return;
		}
		LOG.warning("[DDSR] an event did not reach the wire — ending the event stream so consumers re-snapshot");
		events.close();
	}

	@Override
	public void joined(String operation, Map<String, String> parameters) {
		String consumerId = ownConsumer(parameters);
		if (consumerId == null) {
			String named = parameters.get(CONSUMER_ID);
			if (named != null && !named.isBlank()) {
				// It hears the events, as any verified caller does; whether
				// another consumer is connected is not its to say. Without a
				// session nothing hangs on that, hence no warning.
				LOG.info("[DDSR] an event stream of '" + CallPrincipal.subject() + "' names consumer '" + LogText.oneLine(named)
						+ "' — it hears the events, but is not counted as that consumer's connection; that matters only for"
						+ " a session, whose id is the caller's name in its token");
			}
			return;
		}
		// Counted and reported in one step: a stream that goes while
		// another comes must not be reported after it.
		streamsPerConsumer.compute(consumerId, (id, count) -> {
			BrokerSessions bound = sessions.get();
			if (count == null && bound != null) {
				bound.consumerConnected(id);
			}
			return count == null ? 1 : count + 1;
		});
	}

	@Override
	public void left(String operation, Map<String, String> parameters) {
		String consumerId = ownConsumer(parameters);
		if (consumerId == null) {
			return;
		}
		streamsPerConsumer.computeIfPresent(consumerId, (id, count) -> {
			if (count > 1) {
				return count - 1;
			}
			BrokerSessions bound = sessions.get();
			if (bound != null) {
				bound.consumerDisconnected(id);
			}
			return null;
		});
	}

	/**
	 * The consumer a receiver says it is, or {@code null} when it names
	 * none or another than the verified caller: a stream says something about
	 * the session of its own caller only, as with the session itself.
	 */
	private static String ownConsumer(Map<String, String> parameters) {
		String consumerId = parameters.get(CONSUMER_ID);
		if (consumerId == null || consumerId.isBlank()) {
			return null;
		}
		return CallPrincipal.mayActAs(consumerId) ? consumerId : null;
	}

	@Deactivate
	void deactivate() {
		events.close();
	}
}
