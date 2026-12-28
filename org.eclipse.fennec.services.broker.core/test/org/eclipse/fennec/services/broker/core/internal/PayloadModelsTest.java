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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.fennec.emf.osgi.fingerprint.util.FingerprintHelper;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.ModelReference;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.models.ModelDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Payload models at the broker (#256): the store computes the fingerprint
 * fennec EMF generates, and the gate takes a contract only with the models
 * it pins.
 */
class PayloadModelsTest {

	@TempDir
	Path tmp;

	private final EPackage readings = readingsPackage();

	private final EmbeddedModelStore store = new EmbeddedModelStore(FingerprintHelper::fingerprint);

	private DdsrBrokerImpl broker;

	@BeforeEach
	void start() {
		broker = new DdsrBrokerImpl(BrokerSettings.defaults(tmp.resolve("broker-state.xmi")),
				new InMemoryLookupBackend(), null);
		broker.activate();
	}

	@AfterEach
	void stop() {
		broker.close();
	}

	@Test
	void theStoreComputesTheFingerprintFennecEmfGenerates() throws IOException {
		ModelDocument kept = store.store(ecoreOf(readings));

		assertThat(kept.nsURI()).isEqualTo("http://example.org/readings/1.0");
		assertThat(kept.fingerprint()).startsWith("fp1:").isEqualTo(FingerprintHelper.fingerprint(readings));
		assertThat(store.resolve(kept.nsURI(), kept.fingerprint())).contains(kept);
		assertThat(store.resolve(kept.nsURI(), null)).as("unpinned: the one handed in last").contains(kept);
		assertThat(store.resolve(kept.nsURI(), "fp1:other")).isEmpty();
	}

	@Test
	void aDocumentThatDefinesNoPackageIsRefused() {
		assertThatThrownBy(() -> store.store("not ecore".getBytes())).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.store(new byte[0])).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void aContractThatPinsAnUnknownModelIsRefusedUntilTheModelIsHandedIn() throws IOException {
		broker.useModels(store, false);
		String fingerprint = FingerprintHelper.fingerprint(readings);

		Diagnostic refused = broker.addCatalogEntry(contractPinning(fingerprint), "provider-a");
		assertThat(refused.getSeverity()).isEqualTo(DiagnosticSeverity.ERROR);
		assertThat(refused.getMessage()).contains("http://example.org/readings/1.0", "not known here");

		store.store(ecoreOf(readings));
		Diagnostic accepted = broker.addCatalogEntry(contractPinning(fingerprint), "provider-a");
		assertThat(accepted.getSeverity()).as(accepted.getMessage()).isEqualTo(DiagnosticSeverity.OK);
	}

	@Test
	void aStrictBrokerRefusesASlotTypedWithAModelTheContractDoesNotPin() throws IOException {
		broker.useModels(store, true);
		ServiceInterface unpinned = contractPinning(null);
		unpinned.getModels().clear();

		Diagnostic refused = broker.addCatalogEntry(unpinned, "provider-a");
		assertThat(refused.getSeverity()).isEqualTo(DiagnosticSeverity.ERROR);
		assertThat(refused.getMessage()).contains("does not pin");
	}

	@Test
	void aParameterIsASlotToo() {
		broker.useModels(store, true);
		ServiceInterface unpinned = contractPinning(null);
		unpinned.getModels().clear();
		ServiceOperation latest = unpinned.getOperations().get(0);
		latest.getParameters().add(latest.getReturnValue());

		Diagnostic refused = broker.addCatalogEntry(unpinned, "provider-a");

		assertThat(latest.getReturnValue()).isNull();
		assertThat(refused.getMessage()).contains("does not pin");
	}

	@Test
	void aClassOfANestedPackageIsPinnedWithItsRoot() throws IOException {
		// An OpenAPI schema described inline: the codec gives it a class of the
		// sub-package `inline`, and the contract pins the root, which carries it.
		EPackage inline = EcoreFactory.eINSTANCE.createEPackage();
		inline.setName("inline");
		inline.setNsPrefix("inline");
		inline.setNsURI(readings.getNsURI() + "/inline");
		EClass tally = EcoreFactory.eINSTANCE.createEClass();
		tally.setName("Tally");
		inline.getEClassifiers().add(tally);
		readings.getESubpackages().add(inline);
		broker.useModels(store, true);
		store.store(ecoreOf(readings));
		ServiceInterface contract = contractPinning(FingerprintHelper.fingerprint(readings));
		contract.getOperations().get(0).getReturnValue().setEType(tally);

		Diagnostic accepted = broker.addCatalogEntry(contract, "provider-a");

		assertThat(accepted.getSeverity()).as(accepted.getMessage()).isEqualTo(DiagnosticSeverity.OK);
	}

	@Test
	void aModelHandedInMakesTheBrokerOpenNothing() throws IOException {
		try (ServerSocket listening = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
			String elsewhere = "http://127.0.0.1:" + listening.getLocalPort() + "/other.ecore#//Other";
			String typed = new String(ecoreOf(readings), StandardCharsets.UTF_8).replace("name=\"Reading\"",
					"name=\"Reading\" eSuperTypes=\"" + elsewhere + "\"");

			ModelDocument kept = store.store(typed.getBytes(StandardCharsets.UTF_8));

			assertThat(typed).contains(elsewhere);
			assertThat(kept.fingerprint()).startsWith("fp1:");
			assertNobodyCalled(listening);
		}
	}

	@Test
	void aModelWithADoctypeIsRefused() throws IOException {
		String expanding = new String(ecoreOf(readings), StandardCharsets.UTF_8).replaceFirst("\\?>",
				"?><!DOCTYPE x [<!ENTITY a \"aaaa\">]>");

		assertThatThrownBy(() -> store.store(expanding.getBytes(StandardCharsets.UTF_8)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void aTypeThatLiesElsewhereIsNeverFetched() throws IOException {
		try (ServerSocket listening = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
			EClass elsewhere = EcoreFactory.eINSTANCE.createEClass();
			((InternalEObject) elsewhere)
					.eSetProxyURI(URI.createURI("http://127.0.0.1:" + listening.getLocalPort() + "/x.xmi#//Foo"));
			for (int i = 0; i < 2; i++) {
				ServiceInterface contract = contractPinning(null);
				contract.getModels().clear();
				contract.getOperations().get(0).getReturnValue().setEType(elsewhere);
				broker.addCatalogEntry(contract, "provider-a");
			}

			EcoreUtil.resolveAll(broker.getRegistry());

			assertNobodyCalled(listening);
		}
	}

	/** Whoever had connected would be waiting to be accepted by now. */
	private static void assertNobodyCalled(ServerSocket listening) throws IOException {
		listening.setSoTimeout(50);
		assertThatThrownBy(listening::accept).isInstanceOf(SocketTimeoutException.class);
	}

	@Test
	void withoutASourceTheGateAsksNothingAboutPayloadModels() {
		Diagnostic accepted = broker.addCatalogEntry(contractPinning("fp1:nobody-has-it"), "provider-a");
		assertThat(accepted.getSeverity()).as(accepted.getMessage()).isEqualTo(DiagnosticSeverity.OK);
	}

	private ServiceInterface contractPinning(String fingerprint) {
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		contract.setName("Readings");
		contract.setVersion("1.0.0");
		ServiceOperation latest = ServicesFactory.eINSTANCE.createServiceOperation();
		latest.setName("latest");
		Parameter result = ServicesFactory.eINSTANCE.createParameter();
		result.setName("result");
		result.setEType(readings.getEClassifier("Reading"));
		latest.setReturnValue(result);
		contract.getOperations().add(latest);
		ModelReference model = ServicesFactory.eINSTANCE.createModelReference();
		model.setNsURI(readings.getNsURI());
		model.setFingerprint(fingerprint);
		contract.getModels().add(model);
		return contract;
	}

	private static EPackage readingsPackage() {
		EPackage ePackage = EcoreFactory.eINSTANCE.createEPackage();
		ePackage.setName("readings");
		ePackage.setNsPrefix("readings");
		ePackage.setNsURI("http://example.org/readings/1.0");
		EClass reading = EcoreFactory.eINSTANCE.createEClass();
		reading.setName("Reading");
		ePackage.getEClassifiers().add(reading);
		// Where a generated package lives: in a resource under its nsURI,
		// which is what a slot's eType href then names.
		Resource home = new EcoreResourceFactoryImpl().createResource(URI.createURI(ePackage.getNsURI()));
		new ResourceSetImpl().getResources().add(home);
		home.getContents().add(ePackage);
		return ePackage;
	}

	private static byte[] ecoreOf(EPackage ePackage) throws IOException {
		Resource resource = new EcoreResourceFactoryImpl().createResource(URI.createURI("readings.ecore"));
		new ResourceSetImpl().getResources().add(resource);
		EPackage copy = EcoreUtil.copy(ePackage);
		resource.getContents().add(copy);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		resource.save(out, Map.of());
		return out.toByteArray();
	}

	/**
	 * #376: the broker restores its registrations after a restart, so it
	 * keeps the models they pin too - a provider that stayed connected
	 * does not hand them in again.
	 */
	@Test
	void aRestartedStoreStillHasWhatWasHandedIn() throws IOException {
		Path kept = tmp.resolve("broker-models");
		ModelDocument handedIn = new EmbeddedModelStore(FingerprintHelper::fingerprint, kept).store(ecoreOf(readings));

		EmbeddedModelStore restarted = new EmbeddedModelStore(FingerprintHelper::fingerprint, kept);

		assertThat(restarted.resolve(handedIn.nsURI(), handedIn.fingerprint())).contains(handedIn);
		assertThat(restarted.resolve(handedIn.nsURI(), null)).contains(handedIn);
		assertThat(Files.list(kept)).as("one file, nothing left beside it").hasSize(1);
	}

	@Test
	void aFileThatIsNoModelIsSkipped() throws IOException {
		Path kept = tmp.resolve("broker-models");
		ModelDocument handedIn = new EmbeddedModelStore(FingerprintHelper::fingerprint, kept).store(ecoreOf(readings));
		Files.writeString(kept.resolve("broken.ecore"), "not xml");

		EmbeddedModelStore restarted = new EmbeddedModelStore(FingerprintHelper::fingerprint, kept);

		assertThat(restarted.resolve(handedIn.nsURI(), handedIn.fingerprint())).contains(handedIn);
	}
}
