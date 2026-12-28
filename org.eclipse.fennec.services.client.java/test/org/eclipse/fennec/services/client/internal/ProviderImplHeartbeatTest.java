/**
 * Copyright (c) 2026 Data In Motion and others.
 * All rights reserved.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Data In Motion - initial API and implementation
 */
package org.eclipse.fennec.services.client.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.eclipse.fennec.services.ConsumerCapability;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServiceRegistration;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.broker.core.BrokerImplementations;
import org.eclipse.fennec.services.broker.core.BrokerLookup;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.client.Registration;
import org.junit.jupiter.api.Test;

/**
 * Provider liveness on the SDK side (#52): every live registration
 * heartbeats, a registration the broker lost is published again and the
 * application's handle follows the fresh reference.
 */
class ProviderImplHeartbeatTest {

	private static final class FakeImplementations implements BrokerImplementations {

		final List<String> heartbeats = new ArrayList<>();
		final List<Long> intervals = new ArrayList<>();
		final Deque<Diagnostic> heartbeatAnswers = new ArrayDeque<>();
		final List<Integer> promised = new ArrayList<>();
		int publishCalls;
		/** What the broker lists after a publish: the lookup fake mirrors it. */
		FakeLookup lookup;
		String assignOnPublish = "ref-1";

		@Override
		public Diagnostic publishImplementation(ServiceProvider provider, ServiceImplementation implementation,
				int heartbeatIntervalSeconds) {
			promised.add(heartbeatIntervalSeconds);
			return publishImplementation(provider, implementation);
		}

		@Override
		public Diagnostic publishImplementation(ServiceProvider provider, ServiceImplementation implementation) {
			publishCalls++;
			lookup.held = assignOnPublish;
			return ok("published");
		}

		@Override
		public Diagnostic withdrawImplementation(ServiceProvider provider, ServiceImplementation implementation) {
			return ok("withdrawn");
		}

		@Override
		public Diagnostic modifyImplementation(ServiceProvider provider, ServiceImplementation implementation) {
			throw new UnsupportedOperationException("not exercised");
		}

		@Override
		public ServiceRegistration registerService(ServiceProvider provider, ServiceImplementation implementation) {
			throw new UnsupportedOperationException("not exercised");
		}

		@Override
		public Diagnostic heartbeat(String referenceId, long intervalSeconds) {
			heartbeats.add(referenceId);
			intervals.add(intervalSeconds);
			return heartbeatAnswers.isEmpty() ? ok("heartbeat accepted") : heartbeatAnswers.pop();
		}
	}

	/** Lists the one reference the broker currently holds for the provider — none when {@code held} is null. */
	private static class FakeLookup implements BrokerLookup {

		String held;
		private final ServiceProvider provider;

		FakeLookup(ServiceProvider provider) {
			this.provider = provider;
		}

		@Override
		public List<ServiceReference> getServiceReferences(String interfaceName, String filter,
				ConsumerCapability capability) {
			if (held == null) {
				return List.of();
			}
			ServiceReference ref = ServicesFactory.eINSTANCE.createServiceReference();
			ref.setId(held);
			ref.setProvider(provider);
			return List.of(ref);
		}

		@Override
		public List<ServiceReference> getAllServiceReferences(String interfaceName, String filter,
				ConsumerCapability capability) {
			return getServiceReferences(interfaceName, filter, capability);
		}

		@Override
		public ServiceImplementation getImplementationForReference(ServiceReference reference) {
			return null;
		}

		@Override
		public ServiceReference getServiceReference(String referenceId) {
			return null;
		}
	}

	@Test
	void everyLiveRegistrationHeartbeatsWithItsReferenceId() {
		ServiceProvider provider = provider("payments-java");
		ServiceImplementation impl = implementation(provider);
		FakeImplementations broker = new FakeImplementations();
		FakeLookup lookup = new FakeLookup(provider);
		broker.lookup = lookup;
		ProviderImpl owner = new ProviderImpl(broker, lookup);

		Registration registration = owner.publish(provider, impl);
		assertThat(registration.reference().getId()).isEqualTo("ref-1");

		assertThat(owner.heartbeatAll(30)).isEqualTo(1);
		assertThat(broker.heartbeats).containsExactly("ref-1");
		assertThat(broker.intervals).containsExactly(30L);
	}

	@Test
	void aProviderThatMayNotLookItselfUpIsToldOnceWhatComesOfIt() {
		ServiceProvider provider = provider("payments-java");
		FakeImplementations broker = new FakeImplementations();
		FakeLookup lookup = new FakeLookup(provider) {
			@Override
			public List<ServiceReference> getServiceReferences(String interfaceName, String filter,
					ConsumerCapability capability) {
				throw new DdsrException("getServiceReferences needs service-consumer");
			}
		};
		broker.lookup = lookup;
		List<LogRecord> said = new ArrayList<>();
		Handler listening = new Handler() {
			@Override
			public void publish(LogRecord line) {
				if (line.getLevel() == Level.WARNING) {
					said.add(line);
				}
			}

			@Override
			public void flush() {
			}

			@Override
			public void close() {
			}
		};
		Logger log = Logger.getLogger(ProviderImpl.class.getName());
		log.addHandler(listening);
		try {
			ProviderImpl owner = new ProviderImpl(broker, lookup, 30);
			owner.publish(provider, implementation(provider));
			owner.heartbeatAll(30);
			owner.heartbeatAll(30);
		} finally {
			log.removeHandler(listening);
		}

		assertThat(broker.heartbeats).isEmpty();
		assertThat(said).singleElement().extracting(LogRecord::getMessage).asString()
				.contains("no heartbeat", "service-consumer");
	}

	@Test
	void thePublishSaysHowOftenTheProviderWillHeartbeat() {
		ServiceProvider provider = provider("payments-java");
		FakeImplementations broker = new FakeImplementations();
		FakeLookup lookup = new FakeLookup(provider);
		broker.lookup = lookup;

		new ProviderImpl(broker, lookup, 30).publish(provider, implementation(provider));

		assertThat(broker.promised).containsExactly(30);
	}

	/** Holds every implementation it was sent, each under a reference of its own. */
	private static final class SeveralAtTheBroker implements BrokerImplementations, BrokerLookup {

		final Map<String, ServiceReference> references = new LinkedHashMap<>();
		final Map<ServiceReference, ServiceImplementation> held = new LinkedHashMap<>();
		final List<String> heartbeats = new ArrayList<>();
		String forgetful;

		@Override
		public Diagnostic publishImplementation(ServiceProvider provider, ServiceImplementation implementation) {
			ServiceReference reference = ServicesFactory.eINSTANCE.createServiceReference();
			reference.setId("ref-" + implementation.getName());
			reference.setProvider(provider);
			references.put(implementation.getName(), reference);
			held.put(reference, implementation);
			return ok("published");
		}

		@Override
		public Diagnostic modifyImplementation(ServiceProvider provider, ServiceImplementation implementation) {
			return ok("modified");
		}

		@Override
		public Diagnostic withdrawImplementation(ServiceProvider provider, ServiceImplementation implementation) {
			return ok("withdrawn");
		}

		@Override
		public ServiceRegistration registerService(ServiceProvider provider, ServiceImplementation implementation) {
			throw new UnsupportedOperationException("not exercised");
		}

		@Override
		public Diagnostic heartbeat(String referenceId, long intervalSeconds) {
			heartbeats.add(referenceId);
			return ok("heartbeat accepted");
		}

		@Override
		public List<ServiceReference> getServiceReferences(String interfaceName, String filter,
				ConsumerCapability capability) {
			return references.entrySet().stream().filter(entry -> !entry.getKey().equals(forgetful))
					.map(Map.Entry::getValue).toList();
		}

		@Override
		public List<ServiceReference> getAllServiceReferences(String interfaceName, String filter,
				ConsumerCapability capability) {
			return getServiceReferences(interfaceName, filter, capability);
		}

		@Override
		public ServiceImplementation getImplementationForReference(ServiceReference reference) {
			return held.get(reference);
		}

		@Override
		public ServiceReference getServiceReference(String interfaceName) {
			return null;
		}
	}

	@Test
	void eachOfSeveralImplementationsOfOneContractHeartbeatsItself() {
		ServiceProvider provider = provider("bridge");
		SeveralAtTheBroker broker = new SeveralAtTheBroker();
		for (String name : List.of("switch-1", "switch-2", "switch-3")) {
			ServiceImplementation impl = implementation(provider);
			impl.setName(name);
			broker.publishImplementation(provider, impl);
		}
		ProviderImpl published = new ProviderImpl(broker, broker);
		// Held already, without a fingerprint: modified in place.
		provider.getImplementations().forEach(impl -> published.publish(provider, impl));

		assertThat(published.heartbeatAll(30)).isEqualTo(3);
		assertThat(broker.heartbeats).containsExactly("ref-switch-1", "ref-switch-2", "ref-switch-3");
	}

	@Test
	void aReferenceThatIsNotListedYetIsLookedForAgainAndNotTakenFromAnother() {
		ServiceProvider provider = provider("bridge");
		SeveralAtTheBroker broker = new SeveralAtTheBroker();
		ProviderImpl owner = new ProviderImpl(broker, broker);
		for (String name : List.of("switch-1", "switch-2")) {
			ServiceImplementation impl = implementation(provider);
			impl.setName(name);
		}
		broker.forgetful = "switch-2";
		List<Registration> registrations = provider.getImplementations().stream()
				.map(impl -> owner.publish(provider, impl)).toList();
		assertThat(registrations.get(1).reference()).isNull();

		broker.forgetful = null;
		assertThat(owner.heartbeatAll(30)).isEqualTo(2);
		assertThat(broker.heartbeats).containsExactly("ref-switch-1", "ref-switch-2");
	}

	@Test
	void aRegistrationTheBrokerLostIsPublishedAgainAndTheHandleFollows() {
		ServiceProvider provider = provider("payments-java");
		ServiceImplementation impl = implementation(provider);
		FakeImplementations broker = new FakeImplementations();
		FakeLookup lookup = new FakeLookup(provider);
		broker.lookup = lookup;
		broker.assignOnPublish = "ref-before-restart";
		ProviderImpl owner = new ProviderImpl(broker, lookup);
		Registration registration = owner.publish(provider, impl);
		assertThat(broker.publishCalls).isEqualTo(1);
		assertThat(registration.reference().getId()).isEqualTo("ref-before-restart");

		// The broker restarted: it neither holds our reference (404 on the
		// heartbeat) nor anything under our name (the reconnect lookup is
		// empty), then assigns a new reference on the publish.
		broker.heartbeatAnswers.add(error(DdsrDiagnostics.CODE_IMPL_NOT_PUBLISHED, "no live registration"));
		lookup.held = null;
		broker.assignOnPublish = "ref-after-restart";

		assertThat(owner.heartbeatAll(30)).as("the fresh registration is acknowledged").isEqualTo(1);

		assertThat(broker.publishCalls).as("published again").isEqualTo(2);
		assertThat(broker.heartbeats).containsExactly("ref-before-restart", "ref-after-restart");
		assertThat(registration.reference().getId()).as("same handle, new reference").isEqualTo("ref-after-restart");
		assertThat(owner.liveRegistrationCount()).isEqualTo(1);
	}

	@Test
	void otherRefusalsAreLoggedNotRepublished() {
		ServiceProvider provider = provider("payments-java");
		ServiceImplementation impl = implementation(provider);
		FakeImplementations broker = new FakeImplementations();
		FakeLookup lookup = new FakeLookup(provider);
		broker.lookup = lookup;
		ProviderImpl owner = new ProviderImpl(broker, lookup);
		owner.publish(provider, impl);
		broker.heartbeatAnswers.add(error(DdsrDiagnostics.CODE_HEARTBEAT_INVALID, "bad interval"));

		assertThat(owner.heartbeatAll(30)).isZero();
		assertThat(broker.publishCalls).isEqualTo(1);
		assertThat(broker.heartbeats).containsExactly("ref-1");
	}

	@Test
	void aWithdrawnRegistrationStopsHeartbeating() {
		ServiceProvider provider = provider("payments-java");
		ServiceImplementation impl = implementation(provider);
		FakeImplementations broker = new FakeImplementations();
		FakeLookup lookup = new FakeLookup(provider);
		broker.lookup = lookup;
		ProviderImpl owner = new ProviderImpl(broker, lookup);
		Registration registration = owner.publish(provider, impl);

		assertThat(registration.withdraw().getSeverity()).isEqualTo(DiagnosticSeverity.OK);

		assertThat(owner.heartbeatAll(30)).isZero();
		assertThat(broker.heartbeats).isEmpty();
		assertThat(owner.liveRegistrationCount()).isZero();
	}

	// ------------------------------------------------------------------

	private static ServiceProvider provider(String name) {
		ServiceProvider provider = ServicesFactory.eINSTANCE.createServiceProvider();
		provider.setName(name);
		provider.setVersion("1.0.0");
		return provider;
	}

	private static ServiceImplementation implementation(ServiceProvider owner) {
		ServiceInterface payment = ServicesFactory.eINSTANCE.createServiceInterface();
		payment.setName("Payment");
		payment.setVersion("1.0.0");
		ServiceImplementation impl = ServicesFactory.eINSTANCE.createServiceImplementation();
		impl.setName("payment-impl");
		impl.setVersion("1.0.0");
		impl.setImplementationId("org.example.PaymentImpl");
		impl.getServiceInterfaces().add(payment);
		RestFlavor rest = ServicesFactory.eINSTANCE.createRestFlavor();
		rest.setName("rest");
		rest.setBasePath("/payments");
		rest.setHost("http://localhost:9091");
		impl.getFlavors().add(rest);
		owner.getImplementations().add(impl);
		return impl;
	}

	private static Diagnostic ok(String message) {
		Diagnostic d = ServicesFactory.eINSTANCE.createDiagnostic();
		d.setSeverity(DiagnosticSeverity.OK);
		d.setMessage(message);
		return d;
	}

	private static Diagnostic error(int code, String message) {
		Diagnostic d = ServicesFactory.eINSTANCE.createDiagnostic();
		d.setSeverity(DiagnosticSeverity.ERROR);
		d.setCode(code);
		d.setMessage(message);
		return d;
	}
}
