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

package org.eclipse.fennec.services.rsa.topology;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.MessagingFlavor;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.rsa.spi.ExportedEndpoint;
import org.eclipse.fennec.services.rsa.spi.OsgiProperties;
import org.eclipse.fennec.services.rsa.spi.ServiceDiscovery;
import org.eclipse.fennec.services.rsa.upkeep.Attempts.Pace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.hooks.service.ListenerHook.ListenerInfo;
import org.osgi.service.remoteserviceadmin.EndpointDescription;
import org.osgi.service.remoteserviceadmin.ExportReference;
import org.osgi.service.remoteserviceadmin.ExportRegistration;
import org.osgi.service.remoteserviceadmin.ImportReference;
import org.osgi.service.remoteserviceadmin.ImportRegistration;
import org.osgi.service.remoteserviceadmin.RemoteServiceAdmin;

/** An import lasts as long as its endpoint, its admin and whoever asked for it. */
class ImportLifeTest {

	private static class Admin implements RemoteServiceAdmin {
		final Map<String, EndpointDescription> imported = new LinkedHashMap<>();
		final List<RuntimeException> failures = new CopyOnWriteArrayList<>();
		int calls;

		@Override
		public ImportRegistration importService(EndpointDescription endpoint) {
			calls++;
			RuntimeException failure = failures.isEmpty() ? null : failures.remove(0);
			if (failure == null) {
				imported.put(endpoint.getId(), endpoint);
			}
			return new ImportRegistration() {
				@Override
				public ImportReference getImportReference() {
					return null;
				}

				@Override
				public void close() {
					imported.remove(endpoint.getId());
				}

				@Override
				public Throwable getException() {
					return failure;
				}

				@Override
				public boolean update(EndpointDescription updated) {
					imported.put(endpoint.getId(), updated);
					return true;
				}
			};
		}

		@Override
		public Collection<ExportRegistration> exportService(ServiceReference<?> reference, Map<String, ?> properties) {
			return List.of();
		}

		@Override
		public Collection<ExportReference> getExportedServices() {
			return List.of();
		}

		@Override
		public Collection<ImportReference> getImportedEndpoints() {
			return List.of();
		}
	}

	private static final class Discovery implements ServiceDiscovery {
		final Map<String, DiscoveryListener> watched = new LinkedHashMap<>();
		final List<String> ended = new ArrayList<>();
		final List<RuntimeException> failures = new CopyOnWriteArrayList<>();

		@Override
		public String[] supportedConfigs() {
			return new String[] { "fennec.rest" };
		}

		@Override
		public Announcement announce(ExportedEndpoint endpoint) {
			throw new UnsupportedOperationException();
		}

		@Override
		public synchronized AutoCloseable watch(String contractName, DiscoveryListener listener) {
			if (!failures.isEmpty()) {
				throw failures.remove(0);
			}
			watched.put(contractName, listener);
			return () -> ended.add(contractName);
		}

		synchronized DiscoveryListener listener() {
			return watched.values().stream().findFirst().orElse(null);
		}
	}

	private static final class Listener implements ListenerInfo {
		final String filter;
		volatile boolean removed;

		Listener(String filter) {
			this.filter = filter;
		}

		@Override
		public BundleContext getBundleContext() {
			return null;
		}

		@Override
		public String getFilter() {
			return filter;
		}

		@Override
		public boolean isRemoved() {
			return removed;
		}
	}

	private static final String THING = "(objectClass=com.acme.Thing)";

	private static ServiceImplementation implementation(Map<String, ?> properties) {
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		implementation.setImplementationId("thing");
		implementation.getProperties().addAll(OsgiProperties.toModel(properties));
		return implementation;
	}

	private final Admin admin = new Admin();

	private final Discovery discovery = new Discovery();

	private ImportWhatIsAskedFor asking(String... filters) {
		ImportWhatIsAskedFor topology = new ImportWhatIsAskedFor().with(admin, discovery);
		topology.pace = new Pace(5, 20, 5, 60_000);
		for (String filter : filters) {
			topology.added(List.of(new Listener(filter)));
		}
		return topology;
	}

	@Test
	@DisplayName("when an admin is replaced the next one imports what the first had")
	void anImportSurvivesItsAdmin() {
		ImportWhatIsAskedFor asked = asking(THING);
		discovery.listener().appeared("ref-1", implementation(Map.of()));
		ImportWhatIsDiscovered discovered = new ImportWhatIsDiscovered();
		discovered.addAdmin(admin);
		discovered.endpointChanged(Fakes.added(Fakes.endpoint("described")), null);
		assertThat(admin.imported).containsOnlyKeys("ref-1", "described");

		asked.removeAdmin(admin);
		discovered.removeAdmin(admin);
		assertThat(admin.imported).isEmpty();

		Admin next = new Admin();
		asked.addAdmin(next);
		discovered.addAdmin(next);
		assertThat(next.imported).containsOnlyKeys("ref-1", "described");
	}

	@Test
	@DisplayName("an import and a watch that fail are tried again by themselves")
	void failuresAreRepeated() {
		discovery.failures.add(new IllegalStateException("Connection refused"));
		admin.failures.add(new IllegalStateException("503"));
		asking(THING);
		awaitUntil(() -> discovery.listener() != null);
		discovery.listener().appeared("ref-1", implementation(Map.of()));
		awaitUntil(() -> admin.imported.containsKey("ref-1"));
		assertThat(admin.calls).isEqualTo(2);
	}

	@Test
	@DisplayName("a service that comes back after its import had failed is imported")
	void aReturnAfterAFailure() {
		asking(THING);
		admin.failures.add(new IllegalArgumentException("nonsense"));
		discovery.listener().appeared("ref-1", implementation(Map.of()));
		discovery.listener().gone("ref-1");
		discovery.listener().appeared("ref-1", implementation(Map.of()));
		assertThat(admin.imported).containsOnlyKeys("ref-1");
	}

	@Test
	@DisplayName("a service's public properties are on the imported one, and follow it")
	void propertiesArrive() {
		asking(THING);
		discovery.listener().appeared("ref-1", implementation(Map.of("region", "eu", "endpoint.id", "mine")));
		assertThat(admin.imported.get("ref-1").getProperties()).containsEntry("region", "eu")
				.containsEntry("endpoint.id", "ref-1");

		discovery.listener().changed("ref-1", implementation(Map.of("region", "us")));
		assertThat(admin.imported.get("ref-1").getProperties()).containsEntry("region", "us");
		assertThat(admin.calls).as("updated in place").isEqualTo(1);
	}

	@Test
	@DisplayName("a service offered over two transports names both")
	void everyFlavorCounts() {
		asking(THING);
		ServiceImplementation implementation = implementation(Map.of());
		RestFlavor rest = ServicesFactory.eINSTANCE.createRestFlavor();
		rest.setKind(FlavorKind.REST);
		MessagingFlavor mqtt = ServicesFactory.eINSTANCE.createMessagingFlavor();
		mqtt.setKind(FlavorKind.MQTT);
		implementation.getFlavors().addAll(List.of(rest, mqtt));
		discovery.listener().appeared("ref-1", implementation);
		assertThat(admin.imported.get("ref-1").getConfigurationTypes()).containsExactly("fennec.rest", "fennec.mqtt");
	}

	@Test
	@DisplayName("two contracts asked for behind one interface are two watches")
	void theContractCounts() {
		asking("(&" + THING + "(ddsr.contract=Red))", "(&" + THING + "(ddsr.contract=Blue))");
		assertThat(discovery.watched).containsOnlyKeys("Red", "Blue");
	}

	@Test
	@DisplayName("a listener that was never counted does not end the watch of another")
	void onlyWhoAskedIsCounted() {
		ImportWhatIsAskedFor topology = asking(THING);
		Listener late = new Listener(THING);
		late.removed = true;
		topology.added(List.of(late));
		topology.removed(List.of(late));
		assertThat(topology.watched()).hasSize(1);
		assertThat(discovery.ended).isEmpty();
	}

	@Test
	@DisplayName("with a discovery goes its watch and what only it reported")
	void aDiscoveryThatLeaves() {
		ImportWhatIsAskedFor topology = asking(THING);
		discovery.listener().appeared("ref-1", implementation(Map.of()));
		topology.removeDiscovery(discovery);
		assertThat(discovery.ended).containsExactly("Thing");
		assertThat(admin.imported).isEmpty();
	}

	private static void awaitUntil(BooleanSupplier condition) {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (!condition.getAsBoolean()) {
			assertThat(System.nanoTime()).as("waited ten seconds").isLessThan(deadline);
			Thread.onSpinWait();
		}
	}
}
