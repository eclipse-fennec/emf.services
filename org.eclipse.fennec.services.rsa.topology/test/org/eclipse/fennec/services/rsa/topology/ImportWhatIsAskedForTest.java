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

import java.lang.annotation.Annotation;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.rsa.spi.ExportedEndpoint;
import org.eclipse.fennec.services.rsa.spi.ServiceDiscovery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.hooks.service.ListenerHook.ListenerInfo;
import org.osgi.service.remoteserviceadmin.EndpointDescription;
import org.osgi.service.remoteserviceadmin.EndpointEvent;
import org.osgi.service.remoteserviceadmin.ExportReference;
import org.osgi.service.remoteserviceadmin.ExportRegistration;
import org.osgi.service.remoteserviceadmin.ImportReference;
import org.osgi.service.remoteserviceadmin.ImportRegistration;
import org.osgi.service.remoteserviceadmin.RemoteConstants;
import org.osgi.service.remoteserviceadmin.RemoteServiceAdmin;

/**
 * Which listeners start an import, and which never do.
 *
 * <p>A listener hook sees every service listener in the framework — the
 * first run of this component watched the broker for ConfigurationAdmin,
 * LogService and the broker's own API. What must never be imported is a
 * rule of this component, and this pins it.
 */
class ImportWhatIsAskedForTest {

	/** Records which contracts were asked for; reports nothing back. */
	private static class RecordingDiscovery implements ServiceDiscovery {
		final List<String> watched = new ArrayList<>();
		/** The watch itself, so a test can play discovery to it. */
		DiscoveryListener listener;

		@Override
		public String[] supportedConfigs() {
			return new String[] { "fennec.rest" };
		}

		@Override
		public Announcement announce(ExportedEndpoint endpoint) {
			return () -> { };
		}

		@Override
		public AutoCloseable watch(String contractName, DiscoveryListener listener) {
			watched.add(contractName);
			this.listener = listener;
			return () -> { };
		}
	}

	private static class IdleAdmin implements RemoteServiceAdmin {
		@Override
		public Collection<ExportRegistration> exportService(ServiceReference<?> reference, Map<String, ?> properties) {
			return List.of();
		}

		@Override
		public ImportRegistration importService(EndpointDescription endpoint) {
			return null;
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

	private static ListenerInfo listenerFor(String filter) {
		return new ListenerInfo() {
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
				return false;
			}
		};
	}

	@Test
	void anApplicationInterfaceStartsAWatchForItsContract() {
		RecordingDiscovery discovery = new RecordingDiscovery();
		ImportWhatIsAskedFor topology = new ImportWhatIsAskedFor().with(new IdleAdmin(), discovery);

		topology.added(List.of(listenerFor("(objectClass=org.eclipse.fennec.services.examples.rsa.api.Greeter)")));

		assertThat(discovery.watched).containsExactly("Greeter");
		assertThat(topology.watched()).containsExactly("org.eclipse.fennec.services.examples.rsa.api.Greeter");
	}

	@Test
	void aListenerMayNameTheContractItself() {
		RecordingDiscovery discovery = new RecordingDiscovery();
		new ImportWhatIsAskedFor().with(new IdleAdmin(), discovery)
				.added(List.of(listenerFor("(&(objectClass=com.acme.PaymentApi)(ddsr.contract=Payment))")));

		assertThat(discovery.watched).containsExactly("Payment");
	}

	@Test
	@DisplayName("while a watch starts, another thread may ask for the same interface")
	void startingHoldsNoLock() {
		List<ListenerInfo> asking = List.of(listenerFor("(objectClass=com.acme.Thing)"));
		ImportWhatIsAskedFor topology = new ImportWhatIsAskedFor();
		RecordingDiscovery discovery = new RecordingDiscovery() {
			@Override
			public AutoCloseable watch(String contractName, DiscoveryListener listener) {
				// What an import does: it activates a consumer, and that
				// one waits for another thread that opens a listener.
				assertThat(CompletableFuture.runAsync(() -> topology.added(asking)))
						.succeedsWithin(Duration.ofSeconds(5));
				return super.watch(contractName, listener);
			}
		};
		topology.with(new IdleAdmin(), discovery).added(asking);

		assertThat(discovery.watched).as("one watch for both").containsExactly("Thing");
	}

	@Test
	@DisplayName("a watch nobody needs any more when it has started leaves no subscription behind")
	void closedWhileStarting() {
		List<ListenerInfo> asking = List.of(listenerFor("(objectClass=com.acme.Thing)"));
		ImportWhatIsAskedFor topology = new ImportWhatIsAskedFor();
		AtomicInteger closed = new AtomicInteger();
		RecordingDiscovery discovery = new RecordingDiscovery() {
			@Override
			public AutoCloseable watch(String contractName, DiscoveryListener listener) {
				topology.removed(asking);
				return closed::incrementAndGet;
			}
		};
		topology.with(new IdleAdmin(), discovery).added(asking);

		assertThat(topology.watched()).isEmpty();
		assertThat(closed).hasValue(1);
	}

	@Test
	void frameworkAndBrokerInterfacesAreNeverRemote() {
		RecordingDiscovery discovery = new RecordingDiscovery();
		new ImportWhatIsAskedFor().with(new IdleAdmin(), discovery).added(List.of(
				listenerFor("(objectClass=org.osgi.service.cm.ConfigurationAdmin)"),
				listenerFor("(objectClass=org.apache.felix.service.command.CommandProcessor)"),
				listenerFor("(objectClass=org.eclipse.fennec.services.broker.core.BrokerLookup)"),
				listenerFor("(objectClass=org.eclipse.fennec.services.client.DdsrClient)")));

		assertThat(discovery.watched).as("none of these could ever be somebody else's service").isEmpty();
	}

	@Test
	@DisplayName("no part of a node is looked up at the broker, and nothing a node decides about access with")
	void partsOfANodeAreNeverRemote() {
		RecordingDiscovery discovery = new RecordingDiscovery();
		new ImportWhatIsAskedFor().with(new IdleAdmin(), discovery).added(List.of(
				listenerFor("(objectClass=org.eclipse.fennec.services.common.TokenVerifier)"),
				listenerFor("(objectClass=org.eclipse.fennec.services.common.CallerIdentity)"),
				listenerFor("(objectClass=org.eclipse.fennec.services.common.ApiKeySupplier)"),
				listenerFor("(objectClass=org.eclipse.fennec.services.security.jwt.JwtVerifier)"),
				listenerFor("(&(objectClass=org.eclipse.fennec.services.common.TokenSupplier)(fennec.tokens=oauth))"),
				listenerFor("(objectClass=org.eclipse.fennec.tags.service.TagStore)"),
				listenerFor("(objectClass=org.eclipse.jetty.server.RequestLog)"),
				listenerFor("(objectClass=org.eclipse.fennec.conditions.client.RemoteConditions)"),
				listenerFor("(objectClass=org.eclipse.emf.ecore.resource.ResourceSet)"),
				listenerFor("(objectClass=jakarta.ws.rs.client.ClientBuilder)")));

		assertThat(discovery.watched).isEmpty();
	}

	@Test
	@DisplayName("contracts of applications, of the examples and of the broker's own services are looked up")
	void applicationContractsMayBeRemote() {
		RecordingDiscovery discovery = new RecordingDiscovery();
		new ImportWhatIsAskedFor().with(new IdleAdmin(), discovery).added(List.of(
				listenerFor("(objectClass=com.acme.Thing)"),
				listenerFor("(objectClass=org.gecko.weather.Forecast)"),
				listenerFor("(objectClass=org.gecko.messaging.api.MessagingService)"),
				listenerFor("(objectClass=org.eclipse.fennec.services.examples.rsa.api.Greeter)"),
				listenerFor("(objectClass=org.eclipse.fennec.conditions.client.api.Conditions)")));

		assertThat(discovery.watched).containsExactlyInAnyOrder("Thing", "Forecast", "Greeter", "Conditions");
	}

	@Test
	@DisplayName("a provider that appeared while no admin existed is imported when one arrives")
	void whatAppearedTooEarlyIsNotLost() {
		RecordingDiscovery discovery = new RecordingDiscovery();
		ImportWhatIsAskedFor topology = new ImportWhatIsAskedFor().with(new IdleAdmin(), discovery);
		topology.added(List.of(listenerFor("(objectClass=com.acme.Thing)")));

		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		implementation.setImplementationId("thing-1");
		discovery.listener.appeared("endpoint-1", implementation);

		RecordingAdmin late = new RecordingAdmin();
		topology.addAdmin(late);

		assertThat(late.imported).as("discovery reports a provider once; this is the only second chance")
				.containsExactly("endpoint-1");
	}

	@Test
	@DisplayName("a discovery that comes up later is watched by the standing watches too")
	void aLateDiscoveryIsAlsoWatched() {
		RecordingDiscovery first = new RecordingDiscovery();
		ImportWhatIsAskedFor topology = new ImportWhatIsAskedFor().with(new IdleAdmin(), first);
		topology.added(List.of(listenerFor("(objectClass=com.acme.Thing)")));

		RecordingDiscovery later = new RecordingDiscovery();
		topology.addDiscovery(later);

		assertThat(later.watched).as("it may know a provider the first one does not").containsExactly("Thing");
	}

	/** An admin that takes every endpoint and says which ones it was given. */
	private static final class RecordingAdmin extends IdleAdmin {
		final List<String> imported = new ArrayList<>();
		final List<String> closed = new ArrayList<>();

		@Override
		public ImportRegistration importService(EndpointDescription endpoint) {
			String id = endpoint.getId();
			imported.add(id);
			return new ImportRegistration() {
				@Override
				public ImportReference getImportReference() {
					return null;
				}

				@Override
				public void close() {
					closed.add(id);
				}

				@Override
				public Throwable getException() {
					return null;
				}

				@Override
				public boolean update(EndpointDescription updated) {
					return true;
				}
			};
		}
	}

	@Test
	@DisplayName("wanted before contract or implementation exist: imported on arrival, closed on departure, again on return")
	void anInterfaceWantedBeforeAnythingExistsFollowsItsImplementations() {
		RecordingDiscovery discovery = new RecordingDiscovery();
		RecordingAdmin admin = new RecordingAdmin();
		ImportWhatIsAskedFor topology = new ImportWhatIsAskedFor().with(admin, discovery);

		// #271: nothing in the broker yet, neither the contract nor an implementation
		topology.added(List.of(listenerFor("(objectClass=com.acme.Thing)")));
		assertThat(discovery.watched).containsExactly("Thing");
		assertThat(admin.imported).isEmpty();

		discovery.listener.appeared("ref-1", implementation("thing-1"));
		assertThat(admin.imported).containsExactly("ref-1");

		discovery.listener.gone("ref-1");
		assertThat(admin.closed).as("the import goes with the implementation").containsExactly("ref-1");

		discovery.listener.appeared("ref-2", implementation("thing-2"));
		assertThat(admin.imported).as("the contract stayed; the next implementation is imported again")
				.containsExactly("ref-1", "ref-2");
	}

	private static ServiceImplementation implementation(String id) {
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		implementation.setImplementationId(id);
		return implementation;
	}

	private static TopologyPolicy importing(String... interfaces) {
		return policy(TopologyPolicy.PROMISCUOUS, TopologyPolicy.PROMISCUOUS, interfaces);
	}

	static TopologyPolicy policy(String exporting, String importing, String... interfaces) {
		return new TopologyPolicy() {
			@Override
			public Class<? extends Annotation> annotationType() {
				return TopologyPolicy.class;
			}

			@Override
			public String policy() {
				return exporting;
			}

			@Override
			public String import_policy() {
				return importing;
			}

			@Override
			public String[] import_interfaces() {
				return interfaces;
			}
		};
	}

	@Test
	@DisplayName("a node that exports but imports nothing looks nothing up; one that is all manual neither")
	void theImportPolicyIsTheOneForImports() {
		for (String exporting : List.of(TopologyPolicy.PROMISCUOUS, TopologyPolicy.MANUAL)) {
			RecordingDiscovery discovery = new RecordingDiscovery();
			ImportWhatIsAskedFor topology = new ImportWhatIsAskedFor().with(new IdleAdmin(), discovery);
			topology.modified(policy(exporting, TopologyPolicy.MANUAL));
			topology.added(List.of(listenerFor("(objectClass=com.acme.Thing)")));
			assertThat(discovery.watched).as("policy " + exporting).isEmpty();

			topology.modified(policy(TopologyPolicy.PROMISCUOUS, TopologyPolicy.PROMISCUOUS));
			assertThat(discovery.watched).as("asked for before, and heard once").containsExactly("Thing");
		}
	}

	@Test
	@DisplayName("an interface the list does not name is not looked up, until the list names it")
	void onlyWhatTheListNames() {
		RecordingDiscovery discovery = new RecordingDiscovery();
		ImportWhatIsAskedFor topology = new ImportWhatIsAskedFor().with(new IdleAdmin(), discovery);
		topology.modified(importing("com.acme.api.*", "com.other.Clock"));
		topology.added(List.of(
				listenerFor("(objectClass=com.acme.api.Thing)"),
				listenerFor("(objectClass=com.acme.api.deep.Forecast)"),
				listenerFor("(objectClass=com.other.Clock)"),
				listenerFor("(objectClass=com.other.ClockFace)"),
				listenerFor("(objectClass=com.acme.apis.Near)"),
				listenerFor("(objectClass=com.acme.internal.Vault)")));
		assertThat(discovery.watched).containsExactly("Thing", "Forecast", "Clock");

		topology.modified(importing("com.acme.api.*", "com.other.Clock", "com.acme.internal.Vault"));
		assertThat(discovery.watched).as("heard once, before it was allowed")
				.containsExactly("Thing", "Forecast", "Clock", "Vault");
	}

	@Test
	@DisplayName("what is taken off the list is given back, also when nothing new is imported any more")
	void takenOffTheList() {
		for (String afterwards : List.of(TopologyPolicy.PROMISCUOUS, TopologyPolicy.MANUAL)) {
			RecordingDiscovery discovery = new RecordingDiscovery();
			RecordingAdmin admin = new RecordingAdmin();
			ImportWhatIsAskedFor topology = new ImportWhatIsAskedFor().with(admin, discovery);
			topology.added(List.of(listenerFor("(objectClass=com.acme.Thing)")));
			discovery.listener.appeared("ref-1", implementation("thing-1"));
			assertThat(admin.imported).containsExactly("ref-1");

			topology.modified(policy(TopologyPolicy.PROMISCUOUS, afterwards, "com.acme.api.*"));

			assertThat(topology.watched()).as(afterwards).isEmpty();
			assertThat(admin.closed).as(afterwards).containsExactly("ref-1");
		}
	}

	@Test
	@DisplayName("the list does not open what belongs to a node itself")
	void theListOpensNoPartOfANode() {
		RecordingDiscovery discovery = new RecordingDiscovery();
		ImportWhatIsAskedFor topology = new ImportWhatIsAskedFor().with(new IdleAdmin(), discovery);
		topology.modified(importing("*", "org.eclipse.fennec.services.common.TokenVerifier"));
		topology.added(List.of(listenerFor("(objectClass=org.eclipse.fennec.services.common.TokenVerifier)"),
				listenerFor("(objectClass=com.acme.Thing)")));

		assertThat(discovery.watched).containsExactly("Thing");
	}

	@Test
	@DisplayName("a discovered endpoint is imported while the list names all of its interfaces")
	void discoveredEndpoints() {
		RecordingAdmin admin = new RecordingAdmin();
		ImportWhatIsDiscovered topology = new ImportWhatIsDiscovered();
		topology.addAdmin(admin);
		topology.activate(importing("com.acme.api.*"));
		topology.endpointChanged(added("named", "com.acme.api.Thing"), null);
		topology.endpointChanged(added("half", "com.acme.api.Thing", "com.acme.internal.Vault"), null);
		assertThat(admin.imported).containsExactly("named");

		topology.modified(importing("com.acme.internal.*", "com.acme.api.*"));
		assertThat(admin.imported).as("reported once, allowed later").contains("half");

		topology.modified(importing("com.acme.internal.*"));
		assertThat(admin.closed).containsExactlyInAnyOrder("named", "half");
	}

	private static EndpointEvent added(String id, String... interfaces) {
		return new EndpointEvent(EndpointEvent.ADDED, new EndpointDescription(Map.of(
				Constants.OBJECTCLASS, interfaces,
				RemoteConstants.ENDPOINT_ID, id,
				RemoteConstants.SERVICE_IMPORTED_CONFIGS, "fennec.rest")));
	}

	@Test
	void oneWatchServesHoweverManyListenersAndEndsWithTheLast() {
		RecordingDiscovery discovery = new RecordingDiscovery();
		ImportWhatIsAskedFor topology = new ImportWhatIsAskedFor().with(new IdleAdmin(), discovery);
		ListenerInfo first = listenerFor("(objectClass=com.acme.Thing)");
		ListenerInfo second = listenerFor("(objectClass=com.acme.Thing)");

		topology.added(List.of(first, second));
		assertThat(discovery.watched).as("two listeners, one watch").containsExactly("Thing");

		topology.removed(List.of(first));
		assertThat(topology.watched()).as("still wanted by the second").containsExactly("com.acme.Thing");

		topology.removed(List.of(second));
		assertThat(topology.watched()).as("nobody left who wants it").isEmpty();
	}
}
