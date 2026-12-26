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
package org.eclipse.fennec.services.broker.core.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Dictionary;
import java.util.List;
import java.util.function.Function;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.services.RemoteServiceRegistry;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.broker.core.BrokerApiDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.component.ComponentServiceObjects;

/**
 * A broker that is updated and keeps its files (#405): what the catalog
 * and the snapshot hold of its own contracts is from the version before.
 */
class BrokerSelfPublisherUpdateTest {

	private static final Path DOCUMENT = Path.of("..", "org.eclipse.fennec.services.broker.rest", "resources",
			"broker-catalog-api.xmi");

	@TempDir
	Path tmp;

	private DdsrBrokerImpl broker;

	private String name;

	/** The document of this version, and one whose contract has another operation name. */
	private URL current;

	private URL older;

	@BeforeEach
	void documents() throws IOException {
		String text = Files.readString(DOCUMENT);
		current = DOCUMENT.toUri().toURL();
		Path changed = tmp.resolve("older-api.xmi");
		String before = text.replace("name=\"listCatalog\"", "name=\"listEverything\"");
		assertThat(before).as("the document has the operation this test renames").isNotEqualTo(text);
		older = Files.writeString(changed, before).toUri().toURL();
	}

	@Test
	void aChangedContractIsAnnouncedAfterAnOrderlyStop() {
		start();
		BrokerSelfPublisher publisher = announce(older, "http://broker:8887/ddsr/rest");
		publisher.removeDocument(offered);
		broker.close();

		start();
		announce(current, "http://broker:8887/ddsr/rest");

		assertOnlyTheCurrentContract();
	}

	@Test
	void aChangedContractIsAnnouncedAfterAHardStop() {
		start();
		announce(older, "http://broker:8887/ddsr/rest");
		broker.close();

		start();
		assertThat(broker.getRegistry().getImplementations()).as("restored").hasSize(1);
		announce(current, "http://broker:8887/ddsr/rest");

		assertOnlyTheCurrentContract();
	}

	@Test
	void whatIsStillTrueStaysAndAnotherAddressIsAnnouncedAnew() {
		start();
		announce(current, "http://broker:8887/ddsr/rest");
		broker.close();

		start();
		String restored = soleReferenceId();
		announce(current, "http://broker:8887/ddsr/rest");
		assertThat(soleReferenceId()).as("nothing to say").isEqualTo(restored);
		broker.close();

		start();
		announce(current, "https://moved:8443/ddsr/rest");
		assertOnlyTheCurrentContract();
		RestFlavor flavor = (RestFlavor) broker.getRegistry().getImplementations().get(0).getFlavors().get(0);
		assertThat(flavor.getHost()).isEqualTo("https://moved:8443");
	}

	@Test
	void aContractOfSomebodyElseUnderThatNameStays() {
		start();
		announce(current, "http://broker:8887/ddsr/rest");
		ServiceInterface foreign = ServicesFactory.eINSTANCE.createServiceInterface();
		foreign.setName(name);
		foreign.setVersion("1.0.0");
		broker.addCatalogEntry(foreign, "somebody");
		broker.close();

		start();
		announce(current, "http://broker:8887/ddsr/rest");
		assertThat(broker.getRegistry().getCatalog()).hasSize(2);
		assertThat(broker.getRegistry().getImplementations()).hasSize(1);
	}

	@Test
	void whatIsAnnouncedIsSaidAsACondition() throws IOException {
		start();
		BrokerSelfPublisher publisher = announce(current, "http://broker:8887/ddsr/rest");
		assertThat(said).containsExactly("BrokerCatalog");

		URL missing = tmp.resolve("nothing.xmi").toUri().toURL();
		BrokerApiDocument unreadable = () -> missing;
		publisher.addDocument(unreadable);
		assertThat(said).as("not what could not be announced").containsExactly("BrokerCatalog");

		publisher.removeDocument(offered);
		assertThat(said).isEmpty();
		publisher.deactivate();
		assertThat(said).isNull();
	}

	@Test
	void whatIsServedGoesAndComesBackAsOftenAsItLikes() {
		start();
		BrokerSelfPublisher publisher = announce(current, "http://broker:8887/ddsr/rest");
		for (int round = 1; round <= 3; round++) {
			assertOnlyTheCurrentContract();
			publisher.removeDocument(offered);
			assertThat(broker.getServiceReferences(name, null, null)).as("withdrawn, round %s", round).isEmpty();
			publisher.addDocument(offered);
		}
	}

	private void assertOnlyTheCurrentContract() {
		RemoteServiceRegistry registry = broker.getRegistry();
		List<ServiceInterface> catalog = registry.getCatalog();
		assertThat(catalog).as("the older contract is gone").hasSize(1);
		assertThat(catalog.get(0).getOperations()).extracting("name").contains("listCatalog")
				.doesNotContain("listEverything");
		assertThat(registry.getImplementations()).hasSize(1);
		ServiceImplementation announced = registry.getImplementations().get(0);
		assertThat(announced.getServiceInterfaces()).containsExactly(catalog.get(0));
		assertThat(broker.getServiceReferences(name, null, null)).hasSize(1);
	}

	private String soleReferenceId() {
		var references = broker.getServiceReferences(name, null, null);
		assertThat(references).hasSize(1);
		return references.get(0).getId();
	}

	private void start() {
		broker = new DdsrBrokerImpl(tmp.resolve("broker-state.xmi"), new InMemoryLookupBackend(),
				new RecordingEventSink());
	}

	private BrokerApiDocument offered;

	/** The contracts the publisher says are announced, or null without its condition. */
	private String[] said;

	private final BundleContext context = fake(BundleContext.class, args -> {
		said = (String[]) ((Dictionary<?, ?>) args[2]).get(BrokerSelfPublisher.CONTRACTS);
		return fake(ServiceRegistration.class, changed -> {
			said = changed == null ? null
					: (String[]) ((Dictionary<?, ?>) changed[0]).get(BrokerSelfPublisher.CONTRACTS);
			return null;
		});
	});

	private static <T> T fake(Class<T> type, Function<Object[], Object> answer) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
				(proxy, method, args) -> answer.apply(args)));
	}

	private BrokerSelfPublisher announce(URL document, String publicUrl) {
		BrokerSelfPublisher publisher = new BrokerSelfPublisher();
		publisher.catalog = broker;
		publisher.implementations = broker;
		publisher.rsObjects = RESOURCE_SETS;
		publisher.context = context;
		publisher.activate(BrokerSelfPublisherSchemeTest.config("bearer", "http://issuer/realms/fennec", publicUrl));
		offered = () -> document;
		publisher.addDocument(offered);
		if (!broker.getRegistry().getImplementations().isEmpty()) {
			name = broker.getRegistry().getImplementations().get(0).getServiceInterfaces().get(0).getName();
		}
		return publisher;
	}

	private static final ComponentServiceObjects<ResourceSet> RESOURCE_SETS = new ComponentServiceObjects<>() {
		@Override
		public ResourceSet getService() {
			ResourceSet rs = new ResourceSetImpl();
			rs.getResourceFactoryRegistry().getExtensionToFactoryMap()
					.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());
			rs.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
			return rs;
		}

		@Override
		public void ungetService(ResourceSet service) {
		}

		@Override
		public ServiceReference<ResourceSet> getServiceReference() {
			throw new UnsupportedOperationException("not needed");
		}
	};
}
