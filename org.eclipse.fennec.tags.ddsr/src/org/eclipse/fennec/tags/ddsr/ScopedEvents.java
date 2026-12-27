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

package org.eclipse.fennec.tags.ddsr;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Flow;
import java.util.function.Supplier;

import org.eclipse.emf.ecore.util.EcoreUtil.Copier;
import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.ServiceEventType;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.invocation.BroadcastReceivers;
import org.eclipse.fennec.tags.service.TagService;

/**
 * The broker's events under one tag (#279): the registrations the tag
 * covers, and what becomes of them. Served from a copy of the broker's
 * {@code BrokerEvents} document, so a consumer hears it as it hears the
 * broker, and the distribution makes it one broadcast per tag.
 *
 * <p>A withdrawal names only its reference — the implementation is gone by
 * then — so the references shown under this tag, by its lookup or its
 * events, are remembered, and what follows for them is passed on. A registration tagged after it was
 * announced is not heard here; a consumer that looks up again finds it.
 *
 * <p>A receiver that says which consumer it is still ties its connection
 * to that consumer's session: that part is the broker's and is handed on.
 */
public final class ScopedEvents implements BroadcastReceivers {

	private final Supplier<Object> broker;

	private final TagService tags;

	private final String tag;

	/** The references shown under this tag — by a lookup or an event — and still alive. */
	private final Set<String> announced;

	ScopedEvents(Supplier<Object> broker, TagService tags, String tag, Set<String> announced) {
		this.broker = broker;
		this.tags = tags;
		this.tag = tag;
		this.announced = announced;
	}

	@SuppressWarnings("unchecked")
	public Flow.Publisher<ServiceEvent> events() throws Throwable {
		Flow.Publisher<ServiceEvent> all = (Flow.Publisher<ServiceEvent>) ScopedLookup.call(broker.get(), "events");
		return subscriber -> all.subscribe(new Flow.Subscriber<>() {

			private Flow.Subscription upstream;

			@Override
			public void onSubscribe(Flow.Subscription subscription) {
				upstream = subscription;
				subscriber.onSubscribe(subscription);
			}

			@Override
			public void onNext(ServiceEvent event) {
				ServiceEvent mine = narrowed(event);
				if (mine != null) {
					subscriber.onNext(mine);
				} else {
					// Not this receiver's: the demand it stood for is still open.
					upstream.request(1);
				}
			}

			@Override
			public void onError(Throwable failure) {
				subscriber.onError(failure);
			}

			@Override
			public void onComplete() {
				subscriber.onComplete();
			}
		});
	}

	/** The event as this tag may show it, or {@code null} when it is not this tag's. */
	private ServiceEvent narrowed(ServiceEvent event) {
		String id = event.getReference() == null ? null : event.getReference().getId();
		if (id == null) {
			return null;
		}
		ServiceProvider provider = event.getReference().getProvider();
		Map<ServiceImplementation, Set<ServiceInterface>> contracts = new LinkedHashMap<>();
		if (provider != null) {
			Visibility visible = Visibility.under(tags, tag);
			for (ServiceImplementation implementation : provider.getImplementations()) {
				contracts.put(implementation, visible.contractsOf(implementation));
			}
		}
		ServiceEventType type = event.getType();
		if (type == ServiceEventType.REGISTERED || type == ServiceEventType.MODIFIED) {
			if (contracts.values().stream().allMatch(Set::isEmpty)) {
				return null;
			}
			announced.add(id);
		} else if (type == ServiceEventType.UNREGISTERING || type == ServiceEventType.RETIRED) {
			if (!announced.remove(id)) {
				return null;
			}
		} else if (!announced.contains(id)) {
			return null;
		}
		return trimmed(event, provider, contracts);
	}

	/**
	 * An implementation names only the contracts it is visible for here
	 * (#282). The broker hands every receiver the same event document, so
	 * what is trimmed is a copy of its own — and only where there is
	 * something to trim.
	 */
	private static ServiceEvent trimmed(ServiceEvent event, ServiceProvider provider,
			Map<ServiceImplementation, Set<ServiceInterface>> visible) {
		Set<ServiceInterface> contracts = new LinkedHashSet<>();
		visible.keySet().forEach(implementation -> contracts.addAll(implementation.getServiceInterfaces()));
		if (visible.entrySet().stream()
				.allMatch(one -> one.getValue().containsAll(one.getKey().getServiceInterfaces()))) {
			return event;
		}
		Copier copier = new Copier();
		ServiceEvent copy = (ServiceEvent) copier.copy(event);
		copier.copy(event.getReference());
		copier.copy(provider);
		copier.copyAll(contracts);
		copier.copyReferences();
		Set<String> names = new HashSet<>();
		visible.forEach((implementation, shown) -> {
			names.addAll(ScopedLookup.names(shown));
			Set<ServiceInterface> shownCopies = new HashSet<>();
			shown.forEach(contract -> shownCopies.add((ServiceInterface) copier.get(contract)));
			ScopedLookup.keep((ServiceImplementation) copier.get(implementation), shownCopies);
		});
		ScopedLookup.trim(copy.getReference(), names);
		return copy;
	}

	@Override
	public void joined(String operation, Map<String, String> parameters) {
		if (broker.get() instanceof BroadcastReceivers receivers) {
			receivers.joined(operation, parameters);
		}
	}

	@Override
	public void left(String operation, Map<String, String> parameters) {
		if (broker.get() instanceof BroadcastReceivers receivers) {
			receivers.left(operation, parameters);
		}
	}
}
