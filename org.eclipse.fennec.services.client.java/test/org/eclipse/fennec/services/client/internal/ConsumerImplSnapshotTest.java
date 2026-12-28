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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.eclipse.fennec.services.broker.core.BrokerLookup;
import org.eclipse.fennec.services.broker.core.ServiceEventReasons;
import org.eclipse.fennec.services.client.EventSource;
import org.eclipse.fennec.services.client.ServiceLocator;
import org.eclipse.fennec.services.client.TrackedServiceLocator;
import org.eclipse.fennec.services.ConsumerCapability;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.ServiceEventType;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.junit.jupiter.api.Test;

/**
 * The snapshot the consumer pulls when the event stream comes up
 * (FR-Sync-Reconnect), and what it is good for: routing the withdrawal
 * of a service the consumer never saw registered.
 * <p>
 * Plain JUnit — the consumer takes its lookup and its event source as
 * constructor arguments.
 */
class ConsumerImplSnapshotTest {

	/** Minimal broker stand-in that serves a fixed set of references. */
	private static final class FakeLookup implements BrokerLookup {

		private final Map<String, List<ServiceReference>> byInterface = new LinkedHashMap<>();
		private final Map<ServiceReference, ServiceImplementation> implByRef = new LinkedHashMap<>();
		private int lookupCalls;
		private final Map<String, List<FlavorKind>> askedWith = new LinkedHashMap<>();

		private volatile RuntimeException unavailable;

		private volatile Runnable during = () -> {
		};

		void publish(String interfaceName, String refId) {
			publish(interfaceName, refId, null);
		}

		void publish(String interfaceName, String refId, String fingerprint) {
			ServiceInterface si = ServicesFactory.eINSTANCE.createServiceInterface();
			si.setName(interfaceName);
			ServiceImplementation impl = ServicesFactory.eINSTANCE.createServiceImplementation();
			impl.setName(interfaceName + "-impl");
			impl.getServiceInterfaces().add(si);
			ServiceReference ref = ServicesFactory.eINSTANCE.createServiceReference();
			ref.setId(refId);
			if (fingerprint != null) {
				StringProperty im1 = ServicesFactory.eINSTANCE.createStringProperty();
				im1.setName("ddsr.impl.fingerprint");
				im1.setValue(fingerprint);
				ref.getProperties().add(im1);
			}
			byInterface.computeIfAbsent(interfaceName, k -> new ArrayList<>()).add(ref);
			implByRef.put(ref, impl);
		}

		void withdraw(String interfaceName, String refId) {
			List<ServiceReference> refs = byInterface.getOrDefault(interfaceName, new ArrayList<>());
			refs.removeIf(ref -> refId.equals(ref.getId()));
		}

		@Override
		public List<ServiceReference> getServiceReferences(String interfaceName, String filter,
				ConsumerCapability capability) {
			lookupCalls++;
			askedWith.put(interfaceName, List.copyOf(capability.getSupportedFlavors()));
			List<ServiceReference> answer = List.copyOf(byInterface.getOrDefault(interfaceName, List.of()));
			during.run();
			if (unavailable != null) {
				throw unavailable;
			}
			return answer;
		}

		@Override
		public ServiceReference getServiceReference(String interfaceName) {
			List<ServiceReference> all = byInterface.getOrDefault(interfaceName, List.of());
			return all.isEmpty() ? null : all.get(0);
		}

		@Override
		public List<ServiceReference> getAllServiceReferences(String interfaceName, String filter,
				ConsumerCapability capability) {
			return getServiceReferences(interfaceName, filter, capability);
		}

		@Override
		public ServiceImplementation getImplementationForReference(ServiceReference reference) {
			return implByRef.get(reference);
		}
	}

	private static final class FakeSource implements EventSource {

		private Handler handler;

		@Override
		public AutoCloseable open(Handler handler) {
			this.handler = handler;
			return () -> {
			};
		}
	}

	private static ServiceEvent unregistering(String refId) {
		ServiceReference ref = ServicesFactory.eINSTANCE.createServiceReference();
		ref.setId(refId);
		ServiceEvent event = ServicesFactory.eINSTANCE.createServiceEvent();
		event.setType(ServiceEventType.UNREGISTERING);
		event.setReference(ref);
		return event;
	}

	private final FakeLookup broker = new FakeLookup();

	private final FakeSource source = new FakeSource();

	private ConsumerImpl consumer() {
		return new ConsumerImpl(broker, List.of(FlavorKind.REST), "test-consumer", source);
	}

	@Test
	void aContractServedOverAnotherFlavorIsAskedForWithItEveryTime() {
		ConsumerImpl consumer = new ConsumerImpl(broker, List.of(FlavorKind.MQTT), "test-consumer", source);
		broker.publish("Conditions", "c1");
		broker.publish("Payment", "p1");

		assertThat(consumer.findFirst("Conditions", null, FlavorKind.REST)).isPresent();
		consumer.find("Payment", null);
		assertThat(broker.askedWith).containsEntry("Conditions", List.of(FlavorKind.MQTT, FlavorKind.REST))
				.containsEntry("Payment", List.of(FlavorKind.MQTT));

		broker.askedWith.clear();
		source.handler.onStreamEstablished();
		assertThat(broker.askedWith).as("or the snapshot would take it for gone")
				.containsEntry("Conditions", List.of(FlavorKind.MQTT, FlavorKind.REST));
	}

	@Test
	void everyConnectOfTheStreamIsReportedAfterItsSnapshot() {
		ConsumerImpl consumer = consumer();
		List<Integer> lookupsByThen = new ArrayList<>();
		consumer.afterConnect(() -> lookupsByThen.add(broker.lookupCalls));
		consumer.addServiceListener("Payment", null, event -> {
		});

		source.handler.onStreamEstablished();
		source.handler.onStreamEstablished();

		assertThat(lookupsByThen).containsExactly(1, 2);
	}

	@Test
	void aWithdrawalOfAServiceWeNeverSawRegisteredIsStillRoutedCorrectly() {
		// The service exists before the consumer starts listening — the
		// case the snapshot is there for.
		broker.publish("Payment", "ref-payment");
		broker.publish("OrderQuery", "ref-orders");

		ConsumerImpl consumer = consumer();
		List<ServiceEventType> payment = new ArrayList<>();
		List<ServiceEventType> orders = new ArrayList<>();
		consumer.addServiceListener("Payment", null, e -> payment.add(e.getType()));
		consumer.addServiceListener("OrderQuery", null, e -> orders.add(e.getType()));

		// Stream comes up → snapshot is pulled.
		source.handler.onStreamEstablished();
		source.handler.onEvent(unregistering("ref-payment"));

		assertThat(payment)
				.as("the snapshot reported ref-payment as new and taught the registry that it is Payment")
				.containsExactly(ServiceEventType.REGISTERED, ServiceEventType.UNREGISTERING);
		assertThat(orders)
				.as("and that it is not OrderQuery — without the snapshot both would have been notified")
				.containsExactly(ServiceEventType.REGISTERED);
	}

	@Test
	void theSnapshotCoversEveryInterfaceWeListenOn() {
		broker.publish("Payment", "ref-1");
		broker.publish("OrderQuery", "ref-2");
		ConsumerImpl consumer = consumer();
		consumer.addServiceListener("Payment", null, e -> {
		});
		consumer.addServiceListener("OrderQuery", null, e -> {
		});

		int before = broker.lookupCalls;
		source.handler.onStreamEstablished();

		assertThat(broker.lookupCalls - before)
				.as("one lookup per distinct subscribed interface")
				.isEqualTo(2);
	}

	@Test
	void duplicateListenersOnOneInterfaceCauseOneLookup() {
		broker.publish("Payment", "ref-1");
		ConsumerImpl consumer = consumer();
		consumer.addServiceListener("Payment", null, e -> {
		});
		consumer.addServiceListener("Payment", null, e -> {
		});

		int before = broker.lookupCalls;
		source.handler.onStreamEstablished();

		assertThat(broker.lookupCalls - before).isEqualTo(1);
	}

	@Test
	void aReconnectPullsTheSnapshotAgain() {
		broker.publish("Payment", "ref-1");
		ConsumerImpl consumer = consumer();
		consumer.addServiceListener("Payment", null, e -> {
		});

		source.handler.onStreamEstablished();
		int afterFirst = broker.lookupCalls;
		source.handler.onStreamEstablished();

		assertThat(broker.lookupCalls - afterFirst)
				.as("every reconnect re-reads; missed events are never replayed")
				.isEqualTo(1);
	}

	@Test
	void registeringAListenerDoesNotQueryTheBroker() {
		broker.publish("Payment", "ref-1");
		ConsumerImpl consumer = consumer();

		consumer.addServiceListener("Payment", null, e -> {
		});

		assertThat(broker.lookupCalls)
				.as("the snapshot belongs to the connect, not to the registration")
				.isZero();
	}

	@Test
	void aFailingLookupDoesNotBreakTheStream() {
		ConsumerImpl consumer = consumer();
		consumer.addServiceListener("Boom", null, e -> {
		});

		// "Boom" is unknown to the fake broker, which simply returns
		// nothing — the snapshot must complete regardless and the stream
		// stay usable.
		source.handler.onStreamEstablished();
		List<ServiceEventType> received = new ArrayList<>();
		consumer.addServiceListener("Boom", null, e -> received.add(e.getType()));
		source.handler.onEvent(unregistering("whatever"));

		assertThat(received).containsExactly(ServiceEventType.UNREGISTERING);
	}

	// ------------------------------------------------------------------
	// What the listeners missed (#271)
	// ------------------------------------------------------------------

	@Test
	void anImplementationThatArrivedWhileTheStreamWasDownIsHeardAsRegistered() {
		ConsumerImpl consumer = consumer();
		List<ServiceEvent> payment = new ArrayList<>();
		consumer.addServiceListener("Payment", null, payment::add);
		source.handler.onStreamEstablished();
		assertThat(payment).as("nothing implements Payment yet").isEmpty();

		// published while the stream was down: no event reached us
		broker.publish("Payment", "ref-1");
		source.handler.onStreamEstablished();

		assertThat(payment).extracting(ServiceEvent::getType).containsExactly(ServiceEventType.REGISTERED);
		assertThat(payment.get(0).getReference().getId()).isEqualTo("ref-1");
	}

	@Test
	void anImplementationThatLeftWhileTheStreamWasDownIsHeardAsUnregistering() {
		broker.publish("Payment", "ref-1");
		ConsumerImpl consumer = consumer();
		List<ServiceEvent> payment = new ArrayList<>();
		consumer.addServiceListener("Payment", null, payment::add);
		source.handler.onStreamEstablished();
		payment.clear();

		broker.withdraw("Payment", "ref-1");
		source.handler.onStreamEstablished();

		assertThat(payment).extracting(ServiceEvent::getType).containsExactly(ServiceEventType.UNREGISTERING);
		assertThat(payment.get(0).getReasonCode()).isEqualTo(ServiceEventReasons.RESYNCED);
		assertThat(consumer.knownReferenceIds()).as("no longer claimed").isEmpty();
	}

	@Test
	void whatTheConsumerAlreadyKnewIsNotReportedAgain() {
		broker.publish("Payment", "ref-1");
		ConsumerImpl consumer = consumer();
		consumer.find("Payment", null);
		List<ServiceEvent> payment = new ArrayList<>();
		consumer.addServiceListener("Payment", null, payment::add);

		source.handler.onStreamEstablished();
		source.handler.onStreamEstablished();

		assertThat(payment).isEmpty();
	}

	/** A call that fails while the stream is down binds its locator anew; an import that waits for the contract has to hear of it all the same. */
	@Test
	void whatACallFoundWhileTheStreamWasDownIsStillNewsForTheListeners() {
		broker.publish("Payment", "ref-1");
		ConsumerImpl consumer = consumer();
		ServiceLocator inUse = consumer.find("Payment", null).get(0);
		List<ServiceEvent> payment = new ArrayList<>();
		consumer.addServiceListener("Payment", null, payment::add);
		source.handler.onStreamEstablished();
		assertThat(payment).isEmpty();

		broker.withdraw("Payment", "ref-1");
		broker.publish("Payment", "ref-2");
		((ServiceLocatorImpl) inUse).rebindFrom("ref-1");
		assertThat(inUse.reference().getId()).isEqualTo("ref-2");
		source.handler.onStreamEstablished();
		source.handler.onStreamEstablished();

		assertThat(payment).extracting(event -> event.getType() + " " + event.getReference().getId())
				.containsExactly("REGISTERED ref-2", "UNREGISTERING ref-1");
	}

	@Test
	void whatSomebodyElseLookedUpBeforeTheStreamCameUpIsStillNewsForTheListeners() {
		ConsumerImpl consumer = consumer();
		List<ServiceEvent> payment = new ArrayList<>();
		consumer.addServiceListener("Payment", null, payment::add);
		broker.publish("Payment", "ref-1");
		consumer.find("Payment", null);

		source.handler.onStreamEstablished();
		source.handler.onStreamEstablished();

		assertThat(payment).extracting(ServiceEvent::getType).containsExactly(ServiceEventType.REGISTERED);
	}

	@Test
	void theSnapshotCreatesNoLocators() {
		broker.publish("Payment", "ref-1");
		ConsumerImpl consumer = consumer();
		consumer.addServiceListener("Payment", null, e -> {
		});

		for (int i = 0; i < 5; i++) {
			source.handler.onStreamEstablished();
		}

		assertThat(consumer.trackedLocatorCount()).as("nobody holds what a snapshot reads").isZero();
	}

	@Test
	void anImplementationThatChangedWhileTheStreamWasDownIsHeardAsModified() {
		broker.publish("Payment", "ref-1", "im1:old");
		ConsumerImpl consumer = consumer();
		List<ServiceEvent> payment = new ArrayList<>();
		consumer.addServiceListener("Payment", null, payment::add);
		ServiceLocator locator = consumer.find("Payment", null).get(0);
		ServiceImplementation before = locator.implementation();

		broker.withdraw("Payment", "ref-1");
		broker.publish("Payment", "ref-1", "im1:new");
		source.handler.onStreamEstablished();
		source.handler.onStreamEstablished();

		assertThat(payment).extracting(ServiceEvent::getType).as("each once: that it is there, and that it changed")
				.containsExactly(ServiceEventType.REGISTERED, ServiceEventType.MODIFIED);
		assertThat(locator.implementation()).as("and the locator does not call the old one").isNotSameAs(before);
	}

	@Test
	void aSnapshotTheBrokerCouldNotAnswerIsTakenAgain() throws Exception {
		ConsumerImpl consumer = consumer();
		consumer.firstRetryMillis = 20;
		CountDownLatch heard = new CountDownLatch(1);
		consumer.addServiceListener("Payment", null, event -> heard.countDown());
		broker.publish("Payment", "ref-1");
		broker.unavailable = new IllegalStateException("503");
		CountDownLatch askedAgain = new CountDownLatch(3);
		broker.during = askedAgain::countDown;

		source.handler.onStreamEstablished();
		assertThat(askedAgain.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(heard.getCount()).isEqualTo(1);
		broker.unavailable = null;

		assertThat(heard.await(5, TimeUnit.SECONDS)).as("without another connect").isTrue();
		consumer.close();
	}

	@Test
	void anEventDuringTheSnapshotIsNewerThanItsAnswer() {
		ConsumerImpl consumer = consumer();
		List<ServiceEventType> payment = new ArrayList<>();
		consumer.addServiceListener("Payment", null, event -> payment.add(event.getType()));
		broker.during = () -> {
			// Published after the broker looked, and before its answer is here.
			broker.during = () -> {
			};
			broker.publish("Payment", "ref-1");
			ServiceEvent event = unregistering("ref-1");
			event.setType(ServiceEventType.REGISTERED);
			ServiceProvider provider = ServicesFactory.eINSTANCE.createServiceProvider();
			provider.getImplementations().add(broker.implByRef.values().iterator().next());
			event.getReference().setProvider(provider);
			source.handler.onEvent(event);
		};

		source.handler.onStreamEstablished();

		assertThat(payment).as("not taken for gone").containsExactly(ServiceEventType.REGISTERED);
	}

	@Test
	void whatWasReleasedStaysReleased() {
		broker.publish("Payment", "ref-1");
		ConsumerImpl consumer = consumer();
		List<ServiceEvent> payment = new ArrayList<>();
		consumer.addServiceListener("Payment", null, payment::add);
		consumer.find("Payment", null);
		consumer.release("ref-1");

		source.handler.onStreamEstablished();
		source.handler.onStreamEstablished();

		assertThat(consumer.knownReferenceIds()).isEmpty();
		assertThat(payment).as("the listener hears of it once, whoever looked it up")
				.extracting(ServiceEvent::getType).containsExactly(ServiceEventType.REGISTERED);

		consumer.find("Payment", null);
		assertThat(consumer.knownReferenceIds()).as("looked up again").containsExactly("ref-1");
	}

	@Test
	void aLocatorNobodyHoldsIsForgotten() throws Exception {
		broker.publish("Payment", "ref-1");
		ConsumerImpl consumer = consumer();
		ServiceLocator held = consumer.find("Payment", null).get(0);
		for (int i = 0; i < 1000; i++) {
			consumer.find("Payment", null);
		}

		for (int i = 0; i < 100 && consumer.trackedLocatorCount() > 1; i++) {
			System.gc();
			Thread.sleep(10);
		}

		assertThat(consumer.trackedLocatorCount()).isEqualTo(1);
		source.handler.onEvent(unregistering("ref-1"));
		assertThat(((TrackedServiceLocator) held).state()).isEqualTo(TrackedServiceLocator.State.REBIND);
	}
}
