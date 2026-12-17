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

package org.eclipse.fennec.services.client.rest.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.fennec.services.ModelReference;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A consumer that has only the contract reads its payloads once the
 * models the contract pins are fetched (#354).
 */
class PayloadModelFetchTest {

	private static final String READINGS = "http://example.org/test/readings/1.0";
	private static final String UNITS = "http://example.org/test/units/1.0";

	/** What the broker holds, by nsURI. */
	private final Map<String, byte[]> broker = new HashMap<>();
	private final List<String> asked = new ArrayList<>();
	private final Map<String, EPackage> local = new HashMap<>();

	private PayloadModelFetch fetch = new PayloadModelFetch((nsURI, fingerprint) -> {
		asked.add(nsURI + (fingerprint == null ? "" : " " + fingerprint));
		return Optional.ofNullable(broker.get(nsURI));
	}, local::get, null);

	@AfterEach
	void forget() {
		fetch.deactivate();
	}

	@Test
	void aPinnedModelThisFrameworkLacksIsFetchedInItsVersionWithWhatItRefersTo() throws IOException {
		holdReadingsAndUnits();

		fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings")));

		assertThat(asked).containsExactly(READINGS + " fp1:readings", UNITS);
		EPackage readings = EPackage.Registry.INSTANCE.getEPackage(READINGS);
		assertThat(readings).as("registered where every reader finds it").isNotNull();
		EClass reading = (EClass) readings.getEClassifier("Reading");
		EClass quantity = reading.getESuperTypes().get(0);
		assertThat(quantity.eIsProxy()).as("the reference into the other package is resolved").isFalse();
		assertThat(quantity.getEPackage().getNsURI()).isEqualTo(UNITS);
		assertThat(fetch.fetched()).containsExactlyInAnyOrder(READINGS, UNITS);
	}

	@Test
	void aPackageThisFrameworkHasIsNeitherFetchedNorReplaced() throws IOException {
		holdReadingsAndUnits();
		local.put(READINGS, EcoreFactory.eINSTANCE.createEPackage());

		fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings")));

		assertThat(asked).isEmpty();
	}

	@Test
	void aReferredPackageThisFrameworkHasIsTakenFromHere() throws IOException {
		Map<String, EPackage> packages = readingsAndUnits();
		broker.put(READINGS, ecoreOf(packages.get(READINGS)));
		local.put(UNITS, packages.get(UNITS));

		fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings")));

		assertThat(asked).containsExactly(READINGS + " fp1:readings");
		EClass reading = (EClass) EPackage.Registry.INSTANCE.getEPackage(READINGS).getEClassifier("Reading");
		assertThat(reading.getESuperTypes().get(0)).isSameAs(packages.get(UNITS).getEClassifier("Quantity"));
	}

	@Test
	void aModelTheBrokerDoesNotHaveIsNoFailure() {
		fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings")));

		assertThat(EPackage.Registry.INSTANCE.getEPackage(READINGS)).isNull();
		assertThat(fetch.fetched()).isEmpty();
	}

	@Test
	void whatWasFetchedOnceIsNotAskedForAgain() throws IOException {
		holdReadingsAndUnits();

		fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings")));
		fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings")));

		assertThat(asked).hasSize(2);
	}

	@Test
	void deactivatingTakesTheFetchedPackagesAwayAgain() throws IOException {
		holdReadingsAndUnits();
		fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings")));

		fetch.deactivate();

		assertThat(EPackage.Registry.INSTANCE.getEPackage(READINGS)).isNull();
		assertThat(EPackage.Registry.INSTANCE.getEPackage(UNITS)).isNull();
	}

	@Test
	void aFetchedPackageGivesWayToTheOneTheFrameworkGetsLater() throws IOException {
		holdReadingsAndUnits();
		fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings")));
		EPackage generated = EcoreFactory.eINSTANCE.createEPackage();
		generated.setNsURI(READINGS);
		EPackage.Registry.INSTANCE.put(READINGS, generated);
		try {
			fetch.ensure(List.of());

			assertThat(fetch.fetched()).as("#371: the fetched one stands in only while there is none")
				.containsExactly(UNITS);
			assertThat(EPackage.Registry.INSTANCE.get(READINGS)).isSameAs(generated);
		} finally {
			EPackage.Registry.INSTANCE.remove(READINGS, generated);
		}
	}

	@Test
	void aFetchedPackageGivesWayToAnEPackageServiceOfTheSameNsURI() throws IOException {
		holdReadingsAndUnits();
		fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings")));

		fetch.yieldTo(READINGS, "the generated model");

		assertThat(fetch.fetched()).containsExactly(UNITS);
		assertThat(EPackage.Registry.INSTANCE.getEPackage(READINGS)).as("withdrawn from the global registry").isNull();
	}

	@Test
	void aFetchedPackageNeverReplacesAnEntryOfTheGlobalRegistry() throws IOException {
		holdReadingsAndUnits();
		EPackage other = EcoreFactory.eINSTANCE.createEPackage();
		other.setNsURI(READINGS);
		// Not known to this fetch (a registration it cannot see), yet in
		// the global registry when the fetched package would go there.
		EPackage.Registry.INSTANCE.put(READINGS, other);
		try {
			fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings")));

			assertThat(EPackage.Registry.INSTANCE.get(READINGS)).isSameAs(other);
		} finally {
			EPackage.Registry.INSTANCE.remove(READINGS, other);
		}
	}

	private void holdReadingsAndUnits() throws IOException {
		Map<String, EPackage> packages = readingsAndUnits();
		broker.put(READINGS, ecoreOf(packages.get(READINGS)));
		broker.put(UNITS, ecoreOf(packages.get(UNITS)));
	}

	private static ServiceInterface contractPinning(String nsURI, String fingerprint) {
		ModelReference model = ServicesFactory.eINSTANCE.createModelReference();
		model.setNsURI(nsURI);
		model.setFingerprint(fingerprint);
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		contract.setName("Meter");
		contract.getModels().add(model);
		return contract;
	}

	/** Readings, whose Reading extends units' Quantity: two documents, one reference between them. */
	private static Map<String, EPackage> readingsAndUnits() {
		ResourceSet resources = new ResourceSetImpl();
		resources.getResourceFactoryRegistry().getExtensionToFactoryMap()
				.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new EcoreResourceFactoryImpl());
		EPackage units = ePackage("units", UNITS);
		EClass quantity = EcoreFactory.eINSTANCE.createEClass();
		quantity.setName("Quantity");
		units.getEClassifiers().add(quantity);
		EPackage readings = ePackage("readings", READINGS);
		EClass reading = EcoreFactory.eINSTANCE.createEClass();
		reading.setName("Reading");
		reading.getESuperTypes().add(quantity);
		readings.getEClassifiers().add(reading);
		resources.createResource(URI.createURI(UNITS)).getContents().add(units);
		resources.createResource(URI.createURI(READINGS)).getContents().add(readings);
		return Map.of(READINGS, readings, UNITS, units);
	}

	private static EPackage ePackage(String name, String nsURI) {
		EPackage ePackage = EcoreFactory.eINSTANCE.createEPackage();
		ePackage.setName(name);
		ePackage.setNsPrefix(name);
		ePackage.setNsURI(nsURI);
		return ePackage;
	}

	private static byte[] ecoreOf(EPackage ePackage) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		ePackage.eResource().save(bytes, Map.of());
		return bytes.toByteArray();
	}
}
