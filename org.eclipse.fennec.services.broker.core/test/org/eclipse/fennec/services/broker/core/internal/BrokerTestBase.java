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
package org.eclipse.fennec.services.broker.core.internal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;

import org.eclipse.fennec.services.ConsumerSession;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/** A broker with the contract {@code Payment}, and the documents a provider sends it. */
abstract class BrokerTestBase {

	static final String ISSUER = "https://idp.example";

	@TempDir
	Path tmp;

	Path file;

	DdsrBrokerImpl broker;

	final RecordingEventSink sink = new RecordingEventSink();

	@BeforeEach
	void openBroker() {
		file = tmp.resolve("broker-state.xmi");
		broker = open();
		broker.addCatalogEntry(contract("Payment"), "test");
	}

	@AfterEach
	void closeBroker() {
		CallPrincipal.clear();
		broker.close();
	}

	DdsrBrokerImpl open() {
		DdsrBrokerImpl opened = new DdsrBrokerImpl(file, new InMemoryLookupBackend(), sink);
		sink.deliveredBy(opened);
		return opened;
	}

	void restart() {
		broker.close();
		broker = open();
	}

	/** From now on no save succeeds; the snapshot as it was comes back with what is returned. */
	AutoCloseable unwritable() throws IOException {
		byte[] before = Files.readAllBytes(file);
		Files.delete(file);
		Files.createDirectory(file);
		return () -> {
			Files.delete(file);
			Files.write(file, before);
		};
	}

	Diagnostic publish(String version) {
		return publish(provider(version));
	}

	Diagnostic publish(ServiceProvider provider) {
		return broker.publishImplementation(provider, provider.getImplementations().get(0));
	}

	Diagnostic publishReplacing(String version, String replaced) {
		ServiceProvider successor = provider(version);
		ServiceImplementation predecessor = ServicesFactory.eINSTANCE.createServiceImplementation();
		predecessor.setName("payment");
		predecessor.setVersion(replaced);
		successor.getImplementations().get(0).setReplaces(predecessor);
		return publish(successor);
	}

	Diagnostic modify(ServiceProvider provider) {
		return broker.modifyImplementation(provider, provider.getImplementations().get(0));
	}

	Diagnostic withdraw(String version) {
		return withdraw(provider(version));
	}

	Diagnostic withdraw(ServiceProvider provider) {
		return broker.withdrawImplementation(provider, provider.getImplementations().get(0));
	}

	List<ServiceReference> references() {
		return broker.getAllServiceReferences("Payment", null, null);
	}

	ServiceReference reference() {
		return references().get(0);
	}

	static <T> T as(String subject, Supplier<T> call) {
		Principal principal = ServicesFactory.eINSTANCE.createPrincipal();
		principal.setSubject(subject);
		principal.setIssuer(ISSUER);
		CallPrincipal.set(principal);
		try {
			return call.get();
		} finally {
			CallPrincipal.clear();
		}
	}

	static ServiceInterface contract(String name) {
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		contract.setName(name);
		contract.setVersion("1.0.0");
		ServiceOperation charge = ServicesFactory.eINSTANCE.createServiceOperation();
		charge.setName("charge");
		contract.getOperations().add(charge);
		return contract;
	}

	static ServiceProvider provider(String implementationVersion) {
		return provider("payments", implementationVersion);
	}

	static ServiceProvider provider(String name, String implementationVersion) {
		ServiceProvider provider = ServicesFactory.eINSTANCE.createServiceProvider();
		provider.setName(name);
		provider.setVersion("1.0.0");
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		implementation.setName("payment");
		implementation.setVersion(implementationVersion);
		implementation.setImplementationId("org.example.payment");
		implementation.getServiceInterfaces().add(contract("Payment"));
		RestFlavor flavor = ServicesFactory.eINSTANCE.createRestFlavor();
		flavor.setName("payment-rest");
		flavor.setBasePath("/payments");
		implementation.getFlavors().add(flavor);
		provider.getImplementations().add(implementation);
		return provider;
	}

	static ConsumerSession session(String consumerId) {
		ConsumerSession session = ServicesFactory.eINSTANCE.createConsumerSession();
		session.setConsumerId(consumerId);
		return session;
	}
}
