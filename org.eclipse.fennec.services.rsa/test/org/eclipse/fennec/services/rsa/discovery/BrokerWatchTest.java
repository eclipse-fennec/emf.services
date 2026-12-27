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

package org.eclipse.fennec.services.rsa.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.ServiceEventType;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.client.DdsrClient;
import org.eclipse.fennec.services.client.DdsrConsumer;
import org.eclipse.fennec.services.client.DdsrServiceListener;
import org.eclipse.fennec.services.client.ServiceLocator;
import org.eclipse.fennec.services.rsa.spi.ServiceDiscovery.DiscoveryListener;
import org.eclipse.fennec.services.rsa.upkeep.Attempts.Pace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What a watch reports while the broker comes up and while it answers. */
class BrokerWatchTest {

	private static final Pace PACE = new Pace(5, 20, 5, 60_000);

	private final BlockingQueue<String> reported = new LinkedBlockingQueue<>();

	private final AtomicReference<DdsrServiceListener> events = new AtomicReference<>();

	private final AtomicBoolean unsubscribed = new AtomicBoolean();

	private volatile Supplier<List<ServiceLocator>> lookup = List::of;

	private final DiscoveryListener listener = new DiscoveryListener() {
		@Override
		public void appeared(String referenceId, ServiceImplementation implementation) {
			reported.add("appeared " + referenceId + " " + implementation.getImplementationId());
		}

		@Override
		public void changed(String referenceId, ServiceImplementation implementation) {
			reported.add("changed " + referenceId + " " + implementation.getImplementationId());
		}

		@Override
		public void gone(String referenceId) {
			reported.add("gone " + referenceId);
		}
	};

	@SuppressWarnings("unchecked")
	private static <T> T fake(Class<T> type, InvocationHandler handler) {
		return (T) Proxy.newProxyInstance(BrokerWatchTest.class.getClassLoader(), new Class<?>[] { type }, handler);
	}

	private DdsrClient client() {
		DdsrConsumer consumer = fake(DdsrConsumer.class, (proxy, method, arguments) -> switch (method.getName()) {
		case "find" -> lookup.get();
		case "addServiceListener" -> {
			events.set((DdsrServiceListener) arguments[2]);
			yield (AutoCloseable) () -> unsubscribed.set(true);
		}
		default -> throw new UnsupportedOperationException(method.getName());
		});
		return fake(DdsrClient.class, (proxy, method, arguments) -> consumer);
	}

	private static ServiceImplementation implementation(String id) {
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		implementation.setImplementationId(id);
		return implementation;
	}

	private static ServiceReference reference(String id, String implementationId) {
		ServiceProvider provider = ServicesFactory.eINSTANCE.createServiceProvider();
		provider.getImplementations().add(implementation(implementationId));
		ServiceReference reference = ServicesFactory.eINSTANCE.createServiceReference();
		reference.setId(id);
		reference.setProvider(provider);
		return reference;
	}

	private static ServiceLocator locator(String id, String implementationId) {
		ServiceReference reference = reference(id, implementationId);
		ServiceImplementation implementation = implementation(implementationId);
		return fake(ServiceLocator.class, (proxy, method, arguments) -> switch (method.getName()) {
		case "reference" -> reference;
		case "implementation" -> implementation;
		default -> throw new UnsupportedOperationException(method.getName());
		});
	}

	private void happens(ServiceEventType type, String id, String implementationId) {
		ServiceEvent event = ServicesFactory.eINSTANCE.createServiceEvent();
		event.setType(type);
		event.setReference(reference(id, implementationId));
		events.get().serviceChanged(event);
	}

	@Test
	@DisplayName("a broker that does not answer yet is asked until it does")
	void aLateBrokerIsWaitedFor() throws Exception {
		AtomicInteger asked = new AtomicInteger();
		lookup = () -> {
			if (asked.incrementAndGet() < 4) {
				throw new IllegalStateException("Connection refused");
			}
			return List.of(locator("ref-1", "one"));
		};
		try (BrokerWatch watch = BrokerWatch.open(client(), "Greeter", listener, PACE)) {
			assertThat(reported.poll(10, TimeUnit.SECONDS)).isEqualTo("appeared ref-1 one");
		}
		assertThat(asked).hasValue(4);
		assertThat(unsubscribed).isTrue();
	}

	@Test
	@DisplayName("what registers while the broker is being asked is not missed, and is newer than the answer")
	void eventsDuringTheLookupCount() throws Exception {
		lookup = () -> {
			List<ServiceLocator> answer = List.of(locator("ref-1", "old"), locator("ref-2", "two"),
					locator("ref-3", "three"));
			happens(ServiceEventType.MODIFIED, "ref-1", "new");
			happens(ServiceEventType.UNREGISTERING, "ref-2", "two");
			happens(ServiceEventType.REGISTERED, "ref-4", "four");
			return answer;
		};
		try (BrokerWatch watch = BrokerWatch.open(client(), "Greeter", listener, PACE)) {
			assertThat(reported).containsExactly("changed ref-1 new", "gone ref-2", "appeared ref-4 four",
					"appeared ref-3 three");
		}
	}

	@Test
	@DisplayName("nothing is reported after closing")
	void closedIsSilent() throws Exception {
		BrokerWatch.open(client(), "Greeter", listener, PACE).close();
		happens(ServiceEventType.REGISTERED, "ref-1", "one");
		assertThat(reported).isEmpty();
	}
}
