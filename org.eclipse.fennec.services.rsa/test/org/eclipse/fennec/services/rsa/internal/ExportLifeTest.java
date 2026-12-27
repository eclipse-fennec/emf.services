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

package org.eclipse.fennec.services.rsa.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.LocalServiceRegistry;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.derive.JavaContracts;
import org.eclipse.fennec.services.rsa.registry.ServiceModels;
import org.eclipse.fennec.services.rsa.spi.ExportedEndpoint;
import org.eclipse.fennec.services.rsa.spi.FlavorDistribution;
import org.eclipse.fennec.services.rsa.spi.OsgiProperties;
import org.eclipse.fennec.services.rsa.spi.ServiceDiscovery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.remoteserviceadmin.ExportRegistration;

/** How an export comes and goes: held once per node, never half, and nobody waits for somebody else's. */
class ExportLifeTest {

	public interface Greeter {
		String greet(String name);
	}

	public interface Other {
		String other(String name);
	}

	/** No contract can be derived from it: Object is not a modelled type. */
	public interface Underivable {
		Object anything();
	}

	@SuppressWarnings("unchecked")
	private static <T> T fake(Class<T> type, Map<String, Function<Object[], Object>> answers) {
		return (T) Proxy.newProxyInstance(ExportLifeTest.class.getClassLoader(), new Class<?>[] { type },
				(proxy, method, arguments) -> {
					Function<Object[], Object> answer = answers.get(method.getName());
					if (answer != null) {
						return answer.apply(arguments);
					}
					switch (method.getName()) {
					case "hashCode":
						return System.identityHashCode(proxy);
					case "equals":
						return proxy == arguments[0];
					case "toString":
						return type.getSimpleName();
					default:
						Class<?> result = method.getReturnType();
						return result == boolean.class ? Boolean.FALSE
								: result == int.class ? (Object) 0 : result == long.class ? (Object) 0L : null;
					}
				});
	}

	private static Object load(Object name) {
		try {
			return Class.forName((String) name);
		} catch (ClassNotFoundException missing) {
			throw new IllegalStateException(missing);
		}
	}

	private static ServiceReference<?> service(Class<?>... types) {
		return service(new LinkedHashMap<>(), types);
	}

	private static ServiceReference<?> service(Map<String, Object> properties, Class<?>... types) {
		String[] names = new String[types.length];
		for (int i = 0; i < types.length; i++) {
			names[i] = types[i].getName();
		}
		properties.put("objectClass", names);
		properties.put("service.id", 7L);
		properties.put("service.exported.interfaces", "*");
		Bundle bundle = fake(Bundle.class, Map.of("loadClass", arguments -> load(arguments[0])));
		return fake(ServiceReference.class, Map.of(
				"getPropertyKeys", arguments -> properties.keySet().toArray(String[]::new),
				"getProperty", arguments -> properties.get(arguments[0]),
				"getBundle", arguments -> bundle));
	}

	private static final class Endpoint implements ExportedEndpoint {
		final ServiceInterface contract;
		final ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		volatile boolean closed;

		Endpoint(ServiceInterface contract) {
			this.contract = contract;
			implementation.setName(contract.getName());
			implementation.setImplementationId("impl-" + contract.getName());
		}

		@Override
		public ServiceInterface contract() {
			return contract;
		}

		@Override
		public ServiceImplementation implementation() {
			return implementation;
		}

		@Override
		public void close() {
			closed = true;
		}
	}

	private static final class Distribution implements FlavorDistribution {
		final List<Endpoint> served = new CopyOnWriteArrayList<>();
		volatile Function<ServiceInterface, Endpoint> serve = Endpoint::new;

		@Override
		public String[] supportedConfigs() {
			return new String[] { "fennec.rest" };
		}

		@Override
		public FlavorKind flavor() {
			return FlavorKind.REST;
		}

		@Override
		public ExportedEndpoint export(Object service, ServiceInterface contract, Map<String, ?> properties) {
			Endpoint endpoint = serve.apply(contract);
			served.add(endpoint);
			return endpoint;
		}
	}

	private static final class Discovery implements ServiceDiscovery {
		final AtomicInteger announced = new AtomicInteger();
		final List<Map<String, Object>> updates = new CopyOnWriteArrayList<>();
		volatile RuntimeException refusal;
		volatile Runnable whileWithdrawing = () -> {
		};

		@Override
		public String[] supportedConfigs() {
			return new String[] { "fennec.rest" };
		}

		@Override
		public Announcement announce(ExportedEndpoint endpoint) {
			announced.incrementAndGet();
			if (refusal != null) {
				throw refusal;
			}
			return new Announcement() {
				@Override
				public void update() {
					updates.add(OsgiProperties.toOsgi(endpoint.implementation().getProperties()));
				}

				@Override
				public void close() {
					whileWithdrawing.run();
				}
			};
		}

		@Override
		public AutoCloseable watch(String contractName, DiscoveryListener listener) {
			return () -> {
			};
		}
	}

	private static final class Models implements ServiceModels {
		@Override
		public LocalServiceRegistry registry() {
			return null;
		}

		@Override
		public Optional<ServiceInterface> contract(String name) {
			return Optional.empty();
		}

		@Override
		public ServiceInterface contractFor(Class<?> type, Map<String, ?> properties) {
			return JavaContracts.contractOf(type, "1.0.0", null);
		}

		@Override
		public AutoCloseable add(ServiceImplementation implementation) {
			return () -> {
			};
		}
	}

	private static BundleContext context() {
		return fake(BundleContext.class, Map.of(
				"getBundle", arguments -> fake(Bundle.class, Map.of()),
				"getService", arguments -> new Object(),
				"getProperty", arguments -> "framework-1",
				"registerService", arguments -> fake(ServiceRegistration.class, Map.of())));
	}

	private static void set(Object target, String field, Object value) throws ReflectiveOperationException {
		Field found = target.getClass().getDeclaredField(field);
		found.setAccessible(true);
		found.set(target, value);
	}

	private static Registrations registrations() {
		Registrations registrations = new Registrations();
		registrations.activate(context());
		return registrations;
	}

	private static FennecRemoteServiceAdmin admin(Registrations registrations, Distribution distribution,
			Discovery discovery) throws ReflectiveOperationException {
		FennecRemoteServiceAdmin admin = new FennecRemoteServiceAdmin();
		set(admin, "distribution", distribution);
		set(admin, "discovery", discovery);
		set(admin, "models", new Models());
		set(admin, "registrations", registrations);
		set(admin, "configType", "fennec.rest");
		set(admin, "context", context());
		return admin;
	}

	private static ExportRegistration only(Collection<ExportRegistration> registrations) {
		assertThat(registrations).hasSize(1);
		return registrations.iterator().next();
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await(20, TimeUnit.SECONDS);
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
	}

	@Test
	@DisplayName("an export during the withdrawal of the same one gets an endpoint that is up")
	void nobodyJoinsAnExportThatIsBeingWithdrawn() throws Exception {
		Distribution distribution = new Distribution();
		Discovery discovery = new Discovery();
		FennecRemoteServiceAdmin admin = admin(registrations(), distribution, discovery);
		ServiceReference<?> service = service(Greeter.class);
		ExportRegistration first = only(admin.exportService(service, null));

		CountDownLatch withdrawing = new CountDownLatch(1);
		CountDownLatch answer = new CountDownLatch(1);
		discovery.whileWithdrawing = () -> {
			withdrawing.countDown();
			await(answer);
		};
		CompletableFuture<Void> closing = CompletableFuture.runAsync(first::close);
		await(withdrawing);
		// waits for the withdrawal in a fixed version, so not on this thread
		CompletableFuture<ExportRegistration> second = CompletableFuture
				.supplyAsync(() -> only(admin.exportService(service, null)));
		// The withdrawal is held until the second export has had its chance to join.
		assertThat(catchThrowable(() -> second.get(100, TimeUnit.MILLISECONDS))).isInstanceOf(TimeoutException.class);
		answer.countDown();
		closing.get(10, TimeUnit.SECONDS);
		ExportRegistration registration = second.get(10, TimeUnit.SECONDS);

		assertThat(registration.getException()).isNull();
		assertThat(registration.getExportReference()).as("reported as exported").isNotNull();
		assertThat(distribution.served.get(distribution.served.size() - 1).closed)
				.as("the endpoint behind the successful registration is down").isFalse();
	}

	@Test
	@DisplayName("a service can leave while another one is being exported")
	void aHangingExportDoesNotHoldUpAnotherServiceLeaving() throws Exception {
		Distribution distribution = new Distribution();
		FennecRemoteServiceAdmin admin = admin(registrations(), distribution, new Discovery());
		ExportRegistration leaving = only(admin.exportService(service(Greeter.class), null));

		CountDownLatch entered = new CountDownLatch(1);
		CountDownLatch broker = new CountDownLatch(1);
		distribution.serve = contract -> {
			entered.countDown();
			await(broker);
			return new Endpoint(contract);
		};
		CompletableFuture<?> hanging = CompletableFuture.runAsync(() -> admin.exportService(service(Other.class), null));
		await(entered);
		CompletableFuture<Void> closing = CompletableFuture.runAsync(leaving::close);
		Throwable late = catchThrowable(() -> closing.get(2, TimeUnit.SECONDS));
		broker.countDown();
		hanging.get(10, TimeUnit.SECONDS);
		assertThat(late).as("closing waited for the export of another service").isNull();
	}

	@Test
	@DisplayName("two nodes in one framework export the same service to two brokers")
	void everyNodeExportsOverItsOwnDistribution() throws Exception {
		Registrations shared = registrations();
		Distribution portal = new Distribution();
		Discovery portalBroker = new Discovery();
		Distribution devices = new Distribution();
		Discovery devicesBroker = new Discovery();
		ServiceReference<?> service = service(Greeter.class);
		ExportRegistration one = only(admin(shared, portal, portalBroker).exportService(service, null));
		ExportRegistration two = only(admin(shared, devices, devicesBroker).exportService(service, null));

		assertThat(one.getException()).isNull();
		assertThat(two.getException()).as("both report success").isNull();
		assertThat(portalBroker.announced).hasValue(1);
		assertThat(devicesBroker.announced).as("the second node's broker hears of it").hasValue(1);
	}

	@Test
	@DisplayName("an export that finishes after its admin went is closed")
	void anExportThatFinishesAfterItsAdminWentIsClosed() throws Exception {
		Registrations registrations = registrations();
		Distribution distribution = new Distribution();
		FennecRemoteServiceAdmin admin = admin(registrations, distribution, new Discovery());
		CountDownLatch entered = new CountDownLatch(1);
		CountDownLatch broker = new CountDownLatch(1);
		distribution.serve = contract -> {
			entered.countDown();
			await(broker);
			return new Endpoint(contract);
		};
		CompletableFuture<?> exporting = CompletableFuture
				.runAsync(() -> admin.exportService(service(Greeter.class), null));
		await(entered);
		CompletableFuture<Void> deactivating = CompletableFuture.runAsync(admin::deactivate);
		deactivating.get(10, TimeUnit.SECONDS);
		broker.countDown();
		exporting.handle((done, failure) -> done).get(10, TimeUnit.SECONDS);

		assertThat(registrations.exports()).as("exports of an admin that is gone").isEmpty();
	}

	@Test
	@DisplayName("an exported component may wait for another service to leave while it is activated")
	void anExportedComponentMayWaitWhileItIsActivated() throws Exception {
		Registrations registrations = registrations();
		FennecRemoteServiceAdmin admin = admin(registrations, new Distribution(), new Discovery());
		ExportRegistration leaving = only(admin.exportService(service(Greeter.class), null));
		// getService activates the exported component; it waits for a thread that stops another service
		AtomicInteger freed = new AtomicInteger();
		set(admin, "context", fake(BundleContext.class, Map.of(
				"getProperty", arguments -> "framework-1",
				"registerService", arguments -> fake(ServiceRegistration.class, Map.of()),
				"getService", arguments -> {
					try {
						CompletableFuture.runAsync(leaving::close).get(5, TimeUnit.SECONDS);
						freed.incrementAndGet();
					} catch (Exception stuck) {
						// counted below as not freed
					}
					return new Object();
				})));
		admin.exportService(service(Other.class), null);
		assertThat(freed).hasValue(1);
	}

	@Test
	@DisplayName("the endpoint of a node goes with that node")
	void aNodesEndpointGoesWithTheNode() throws Exception {
		Registrations shared = registrations();
		Distribution portal = new Distribution();
		FennecRemoteServiceAdmin first = admin(shared, portal, new Discovery());
		ServiceReference<?> service = service(Greeter.class);
		first.exportService(service, null);
		admin(shared, new Distribution(), new Discovery()).exportService(service, null);
		first.deactivate();
		assertThat(portal.served.get(0).closed).as("the endpoint of the node that is gone").isTrue();
	}

	@Test
	@DisplayName("of two interfaces one cannot be exported: the other is handed to the caller, the failure said")
	void aHalfExportIsHandedToTheCaller() throws Exception {
		Registrations registrations = registrations();
		Distribution distribution = new Distribution();
		FennecRemoteServiceAdmin admin = admin(registrations, distribution, new Discovery());

		Collection<ExportRegistration> answer = admin.exportService(service(Greeter.class, Underivable.class), null);

		assertThat(answer).hasSize(2);
		assertThat(answer).extracting(ExportRegistration::getException).first().isNull();
		assertThat(answer).extracting(ExportRegistration::getException).last()
				.isInstanceOf(IllegalArgumentException.class);
		answer.forEach(ExportRegistration::close);
		assertThat(registrations.exports()).isEmpty();
		assertThat(distribution.served.get(0).closed).isTrue();
	}

	@Test
	@DisplayName("nonsense is thrown at the caller when nothing of the service can be exported")
	void nonsenseIsThrown() throws Exception {
		FennecRemoteServiceAdmin admin = admin(registrations(), new Distribution(), new Discovery());
		assertThat(catchThrowable(() -> admin.exportService(service(Underivable.class), null)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("an export the broker refuses serves nothing afterwards, and works at the next attempt")
	void aRefusedAnnouncementTakesTheEndpointDown() throws Exception {
		Registrations registrations = registrations();
		Distribution distribution = new Distribution();
		Discovery discovery = new Discovery();
		FennecRemoteServiceAdmin admin = admin(registrations, distribution, discovery);
		ServiceReference<?> service = service(Greeter.class);

		discovery.refusal = new IllegalStateException("refused");
		assertThat(only(admin.exportService(service, null)).getException()).isSameAs(discovery.refusal);
		assertThat(distribution.served.get(0).closed).isTrue();

		discovery.refusal = null;
		assertThat(only(admin.exportService(service, null)).getException()).isNull();
		assertThat(registrations.exports()).hasSize(1);
	}

	@Test
	@DisplayName("classes that do not link are a failed export, with everything undone")
	void aLinkageErrorIsAFailedExport() throws Exception {
		Distribution distribution = new Distribution();
		distribution.serve = contract -> {
			throw new NoClassDefFoundError("com/acme/Missing");
		};
		FennecRemoteServiceAdmin admin = admin(registrations(), distribution, new Discovery());
		assertThat(only(admin.exportService(service(Greeter.class), null)).getException())
				.isInstanceOf(NoClassDefFoundError.class);
	}

	@Test
	@DisplayName("a changed public property is announced, a changed private one is not")
	void changedPropertiesAreAnnounced() throws Exception {
		Discovery discovery = new Discovery();
		Distribution distribution = new Distribution();
		FennecRemoteServiceAdmin admin = admin(registrations(), distribution, discovery);
		Map<String, Object> properties = new LinkedHashMap<>(Map.of("room", "kitchen", ".token", "a"));
		ExportRegistration registration = only(admin.exportService(service(properties, Greeter.class), null));
		assertThat(OsgiProperties.sharedBy(distribution.served.get(0).implementation.getProperties()))
				.containsExactly(Map.entry("room", "kitchen"));

		properties.put(".token", "b");
		registration.update(null);
		assertThat(discovery.updates).isEmpty();

		properties.put("room", "hall");
		registration.update(null);
		assertThat(discovery.updates).singleElement().satisfies(said -> assertThat(said)
				.containsEntry("room", "hall").containsKey("endpoint.framework.uuid"));
	}
}
