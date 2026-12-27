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

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;

import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.ServiceEventType;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.broker.core.BrokerLookup;
import org.eclipse.fennec.services.broker.core.BrokerSessions;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.junit.jupiter.api.Test;

/** The broker's events, as the source of a broadcast (#252). */
class BrokerEventsRestTest {

	private final List<String> sessionCalls = new ArrayList<>();

	private BrokerEventsRest events() {
		BrokerEventsRest events = new BrokerEventsRest();
		events.setBroker((BrokerLookup) Proxy.newProxyInstance(getClass().getClassLoader(),
				new Class<?>[] { BrokerLookup.class }, (self, method, args) -> null));
		events.setSessions((BrokerSessions) Proxy.newProxyInstance(getClass().getClassLoader(),
				new Class<?>[] { BrokerSessions.class }, (self, method, args) -> {
					sessionCalls.add(method.getName() + " " + args[0]);
					return null;
				}));
		return events;
	}

	private static ServiceEvent registered(String id) {
		org.eclipse.fennec.services.ServiceReference reference = ServicesFactory.eINSTANCE.createServiceReference();
		reference.setId(id);
		ServiceEvent event = ServicesFactory.eINSTANCE.createServiceEvent();
		event.setType(ServiceEventType.REGISTERED);
		event.setReference(reference);
		return event;
	}

	/** Takes what a run delivers and how it ends. */
	private static final class Run implements Flow.Subscriber<ServiceEvent> {

		final List<ServiceEvent> values = new ArrayList<>();

		Flow.Subscription subscription;

		boolean complete;

		@Override
		public void onSubscribe(Flow.Subscription given) {
			subscription = given;
		}

		@Override
		public void onNext(ServiceEvent item) {
			values.add(item);
		}

		@Override
		public void onError(Throwable throwable) {
			throw new AssertionError(throwable);
		}

		@Override
		public void onComplete() {
			complete = true;
		}
	}

	@Test
	void everyEventIsTheNextValueACopyOfWhatHappened() {
		BrokerEventsRest events = events();
		Run run = new Run();
		events.events().subscribe(run);
		run.subscription.request(1);

		ServiceEvent first = registered("ref-1");
		events.publish(first);
		events.publish(registered("ref-2"));

		assertThat(run.values).as("only what was asked for").hasSize(1);
		assertThat(run.values.get(0)).as("copied out of the broker's state").isNotSameAs(first);
		assertThat(run.values.get(0).getReference().getId()).isEqualTo("ref-1");

		run.subscription.request(1);
		assertThat(run.values).extracting(event -> event.getReference().getId()).containsExactly("ref-1", "ref-2");
	}

	@Test
	void aLostEventEndsTheRunSoThatEveryReceiverRereads() {
		BrokerEventsRest events = events();
		Run run = new Run();
		events.events().subscribe(run);

		events.resyncRequired();

		assertThat(run.complete).isTrue();
		events.publish(registered("ref-1"));
		run.subscription.request(1);
		assertThat(run.values).as("a run that is over hears nothing").isEmpty();
	}

	@Test
	void aConsumerIsConnectedWithItsFirstStreamAndGoneWithItsLast() {
		BrokerEventsRest events = events();
		Map<String, String> consumer = Map.of(BrokerEventsRest.CONSUMER_ID, "orders");

		events.joined("events", consumer);
		events.joined("events", consumer);
		events.left("events", consumer);
		assertThat(sessionCalls).containsExactly("consumerConnected orders");

		events.left("events", consumer);
		assertThat(sessionCalls).containsExactly("consumerConnected orders", "consumerDisconnected orders");

		events.joined("events", Map.of());
		assertThat(sessionCalls).as("a receiver that names no consumer is just a receiver").hasSize(2);
	}

	@Test
	void aReceiverSpeaksForItsOwnConsumerOnly() {
		BrokerEventsRest events = events();
		Map<String, String> orders = Map.of(BrokerEventsRest.CONSUMER_ID, "orders");
		Principal billing = ServicesFactory.eINSTANCE.createPrincipal();
		billing.setSubject("billing");

		events.joined("events", orders);
		CallPrincipal.set(billing);
		try {
			events.joined("events", orders);
			events.left("events", orders);
			events.left("events", orders);
			assertThat(sessionCalls).containsExactly("consumerConnected orders");

			events.joined("events", Map.of(BrokerEventsRest.CONSUMER_ID, "billing"));
			assertThat(sessionCalls).last().isEqualTo("consumerConnected billing");
		} finally {
			CallPrincipal.clear();
		}
		events.left("events", orders);
		assertThat(sessionCalls).last().isEqualTo("consumerDisconnected orders");
	}

	@Test
	void aStreamInTheNameOfAnotherSaysNothingAboutItsSession() {
		BrokerEventsRest events = events();
		Map<String, String> consumer = Map.of(BrokerEventsRest.CONSUMER_ID, "orders");

		as("stranger", () -> events.joined("events", consumer));
		assertThat(sessionCalls).isEmpty();
		as("orders", () -> events.joined("events", consumer));
		as("stranger", () -> events.left("events", consumer));
		assertThat(sessionCalls).containsExactly("consumerConnected orders");

		as("orders", () -> events.left("events", consumer));
		assertThat(sessionCalls).containsExactly("consumerConnected orders", "consumerDisconnected orders");
	}

	private static void as(String subject, Runnable call) {
		Principal caller = ServicesFactory.eINSTANCE.createPrincipal();
		caller.setSubject(subject);
		CallPrincipal.set(caller);
		try {
			call.run();
		} finally {
			CallPrincipal.clear();
		}
	}

	@Test
	void aStreamThatComesWhileTheLastOneGoesIsReportedAfterIt() throws InterruptedException {
		BrokerEventsRest events = new BrokerEventsRest();
		Map<String, String> consumer = Map.of(BrokerEventsRest.CONSUMER_ID, "orders");
		List<String> reported = Collections.synchronizedList(new ArrayList<>());
		CountDownLatch connected = new CountDownLatch(2);
		Thread comes = new Thread(() -> events.joined("events", consumer));
		events.setSessions((BrokerSessions) Proxy.newProxyInstance(getClass().getClassLoader(),
				new Class<?>[] { BrokerSessions.class }, (proxy, method, args) -> {
					if ("consumerDisconnected".equals(method.getName())) {
						comes.start();
						// Room for the other to overtake, if it can.
						connected.await(200, TimeUnit.MILLISECONDS);
					}
					reported.add(method.getName());
					connected.countDown();
					return null;
				}));
		events.joined("events", consumer);

		events.left("events", consumer);
		comes.join();

		assertThat(reported).containsExactly("consumerConnected", "consumerDisconnected", "consumerConnected");
	}
}
