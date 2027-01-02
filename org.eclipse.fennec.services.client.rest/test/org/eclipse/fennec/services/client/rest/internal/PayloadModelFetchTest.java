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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.impl.EPackageRegistryImpl;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.fennec.emf.osgi.configurator.EPackageConfigurator;
import org.eclipse.fennec.services.ModelReference;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;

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
	private final Map<String, EPackage> local = new HashMap<>(Map.of(EcorePackage.eNS_URI, EcorePackage.eINSTANCE));

	private PayloadModelFetch fetch = new PayloadModelFetch((nsURI, fingerprint) -> {
		asked.add(nsURI + (fingerprint == null ? "" : " " + fingerprint));
		byte[] version = broker.get(nsURI + " " + fingerprint);
		return Optional.ofNullable(version != null ? version : broker.get(nsURI));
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
	void whatTheBrokerLacksIsNotLookedForElsewhere() throws IOException {
		try (ServerSocket listening = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
			String elsewhere = "http://127.0.0.1:" + listening.getLocalPort() + "/units";
			broker.put(READINGS, new String(ecoreOf(readingsAndUnits().get(READINGS)), StandardCharsets.UTF_8)
					.replaceAll("[^\"# ]*#//Quantity", elsewhere + "#//Quantity").getBytes(StandardCharsets.UTF_8));

			fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings")));

			assertThat(asked).containsExactly(READINGS + " fp1:readings", elsewhere);
			EClass reading = (EClass) EPackage.Registry.INSTANCE.getEPackage(READINGS).getEClassifier("Reading");
			assertThat(reading.getESuperTypes().get(0).eIsProxy()).isTrue();
			listening.setSoTimeout(50);
			assertThatThrownBy(listening::accept).isInstanceOf(SocketTimeoutException.class);
		}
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

	@Test
	void aModelStaysUntilTheLastNodeThatUsesItIsGone() throws IOException {
		holdReadingsAndUnits();
		PayloadModelFetch other = new PayloadModelFetch((nsURI, fingerprint) -> {
			throw new AssertionError("the framework has it already");
		}, EPackage.Registry.INSTANCE::getEPackage, null);
		fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings")));
		other.ensure(List.of(contractPinning(READINGS, "fp1:readings")));

		fetch.deactivate();

		assertThat(EPackage.Registry.INSTANCE.getEPackage(READINGS)).as("the other node still reads it").isNotNull();
		assertThat(EPackage.Registry.INSTANCE.getEPackage(UNITS)).as("and what it refers to").isNotNull();

		other.deactivate();

		assertThat(EPackage.Registry.INSTANCE.getEPackage(READINGS)).isNull();
		assertThat(EPackage.Registry.INSTANCE.getEPackage(UNITS)).isNull();
	}

	@Test
	void whatIsTriggeredByRegisteringAModelMayLookUpItself() throws Exception {
		holdReadingsAndUnits();
		BundleContext context = mock(BundleContext.class);
		Bundle bundle = mock(Bundle.class);
		when(context.getBundle()).thenReturn(bundle);
		when(context.getServiceReferences(eq(EPackage.class), any())).thenReturn(List.of());
		// Another thread, as when a bundle that waited for the model starts
		// and looks something up while this thread still registers it.
		when(context.registerService(eq(EPackage.class), any(EPackage.class), any())).thenAnswer(call -> {
			CompletableFuture.runAsync(() -> fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings"))))
				.get(5, TimeUnit.SECONDS);
			return mock(ServiceRegistration.class);
		});
		when(context.registerService(eq(EPackageConfigurator.class), any(EPackageConfigurator.class), any()))
			.thenAnswer(call -> mock(ServiceRegistration.class));
		fetch = new PayloadModelFetch((nsURI, fingerprint) -> Optional.ofNullable(broker.get(nsURI)), local::get,
				context);

		fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings")));

		assertThat(fetch.fetched()).containsExactlyInAnyOrder(READINGS, UNITS);
	}

	@Test
	void aSlowBrokerDoesNotHoldUpWhoBringsTheModel() throws Exception {
		holdReadingsAndUnits();
		CountDownLatch onItsWay = new CountDownLatch(1);
		CountDownLatch answer = new CountDownLatch(1);
		fetch = new PayloadModelFetch((nsURI, fingerprint) -> {
			onItsWay.countDown();
			try {
				answer.await(20, TimeUnit.SECONDS);
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			}
			return Optional.empty();
		}, local::get, null);
		CompletableFuture<Void> lookup = CompletableFuture
			.runAsync(() -> fetch.ensure(List.of(contractPinning(READINGS, "fp1:readings"))));
		assertThat(onItsWay.await(5, TimeUnit.SECONDS)).isTrue();

		CompletableFuture.runAsync(() -> fetch.yieldTo(READINGS, "the generated model")).get(5, TimeUnit.SECONDS);

		answer.countDown();
		lookup.get(5, TimeUnit.SECONDS);
	}

	@Test
	void aProviderThatRegistersWithAnotherVersionIsFollowed() throws IOException {
		holdReadingsAndUnits();
		broker.put(READINGS + " fp1:later", withAttribute(READINGS, "name"));
		fetch.ensureOffered(List.of(offer("first", READINGS, "fp1:readings")));
		EPackage before = EPackage.Registry.INSTANCE.getEPackage(READINGS);
		EPackage units = EPackage.Registry.INSTANCE.getEPackage(UNITS);

		fetch.ensureOffered(List.of(offer("second", READINGS, "fp1:later")));

		EPackage now = EPackage.Registry.INSTANCE.getEPackage(READINGS);
		assertThat(now).isNotSameAs(before);
		EClass reading = (EClass) now.getEClassifier("Reading");
		assertThat(reading.getEStructuralFeature("name")).isNotNull();
		assertThat(reading.getESuperTypes().get(0)).as("what it refers to stays").isSameAs(units.getEClassifier("Quantity"));
		assertThat(fetch.fetched()).containsExactlyInAnyOrder(READINGS, UNITS);
	}

	@Test
	void whatRefersToAnExchangedPackageRefersToTheNewOne() throws IOException {
		holdReadingsAndUnits();
		broker.put(UNITS + " fp1:units-later", withAttribute(UNITS, "symbol"));
		fetch.ensureOffered(List.of(offer("first", READINGS, "fp1:readings")));
		asked.clear();

		fetch.ensureOffered(List.of(offer("second", UNITS, "fp1:units-later")));

		assertThat(asked).as("what stays in its version is not asked for again").containsExactly(UNITS + " fp1:units-later");
		EClass reading = (EClass) EPackage.Registry.INSTANCE.getEPackage(READINGS).getEClassifier("Reading");
		EClass quantity = (EClass) EPackage.Registry.INSTANCE.getEPackage(UNITS).getEClassifier("Quantity");
		assertThat(quantity.getEStructuralFeature("symbol")).isNotNull();
		assertThat(reading.getESuperTypes().get(0)).isSameAs(quantity);
	}

	@Test
	void twoProvidersWithDifferentVersionsAreNotExchangedForEachOtherAgainAndAgain() throws IOException {
		holdReadingsAndUnits();
		broker.put(READINGS + " fp1:later", withAttribute(READINGS, "name"));
		fetch.ensureOffered(List.of(offer("old", READINGS, "fp1:readings")));
		fetch.ensureOffered(List.of(offer("new", READINGS, "fp1:later")));
		EPackage now = EPackage.Registry.INSTANCE.getEPackage(READINGS);
		asked.clear();

		for (int i = 0; i < 3; i++) {
			fetch.ensureOffered(List.of(offer("old", READINGS, "fp1:readings")));
			fetch.ensureOffered(List.of(offer("new", READINGS, "fp1:later")));
			fetch.ensureOffered(List.of(offer("old", READINGS, "fp1:readings"), offer("new", READINGS, "fp1:later")));
			fetch.ensureOffered(List.of(offer("new", READINGS, "fp1:later"), offer("old", READINGS, "fp1:readings")));
		}

		assertThat(asked).isEmpty();
		assertThat(EPackage.Registry.INSTANCE.getEPackage(READINGS)).isSameAs(now);
	}

	@Test
	void oneLookupWithTwoVersionsTakesTheOneRegisteredLast() throws IOException {
		holdReadingsAndUnits();
		broker.put(READINGS + " fp1:later", withAttribute(READINGS, "name"));

		fetch.ensureOffered(List.of(offer("old", READINGS, "fp1:readings"), offer("new", READINGS, "fp1:later")));
		fetch.ensureOffered(List.of(offer("old", READINGS, "fp1:readings")));

		assertThat(asked).containsExactly(READINGS + " fp1:later", UNITS);
	}

	@Test
	void aProviderSetBackToItsOldVersionIsFollowedToo() throws IOException {
		holdReadingsAndUnits();
		broker.put(READINGS + " fp1:later", withAttribute(READINGS, "name"));
		fetch.ensureOffered(List.of(offer("first", READINGS, "fp1:readings")));
		fetch.ensureOffered(List.of(offer("second", READINGS, "fp1:later")));

		fetch.ensureOffered(List.of(offer("third", READINGS, "fp1:readings")));

		EClass reading = (EClass) EPackage.Registry.INSTANCE.getEPackage(READINGS).getEClassifier("Reading");
		assertThat(reading.getEStructuralFeature("name")).isNull();
	}

	@Test
	void aVersionTheBrokerLacksLeavesTheOneThereIs() throws IOException {
		holdReadingsAndUnits();
		fetch.ensureOffered(List.of(offer("first", READINGS, "fp1:readings")));
		EPackage before = EPackage.Registry.INSTANCE.getEPackage(READINGS);
		broker.clear();

		fetch.ensureOffered(List.of(offer("second", READINGS, "fp1:later")));

		assertThat(EPackage.Registry.INSTANCE.getEPackage(READINGS)).isSameAs(before);

		broker.put(READINGS + " fp1:later", withAttribute(READINGS, "name"));
		fetch.ensureOffered(List.of(offer("second", READINGS, "fp1:later")));

		assertThat(EPackage.Registry.INSTANCE.getEPackage(READINGS)).as("looked for again").isNotSameAs(before);
	}

	@Test
	void aPackageFetchedWithoutAPinIsKeptWhenThePinIsThatVersion() throws IOException {
		holdReadingsAndUnits();
		fetch.ensureOffered(List.of(offer("first", READINGS, "fp1:readings")));
		EPackage units = EPackage.Registry.INSTANCE.getEPackage(UNITS);

		fetch.ensureOffered(List.of(offer("second", UNITS, "fp1:units")));

		assertThat(EPackage.Registry.INSTANCE.getEPackage(UNITS)).isSameAs(units);
	}

	@Test
	void aPackageOfThisFrameworkIsNeverExchanged() throws IOException {
		holdReadingsAndUnits();
		local.put(READINGS, EcoreFactory.eINSTANCE.createEPackage());

		fetch.ensureOffered(List.of(offer("first", READINGS, "fp1:readings")));
		fetch.ensureOffered(List.of(offer("second", READINGS, "fp1:later")));

		assertThat(asked).isEmpty();
	}

	@Test
	void anExchangedPackageStaysForEveryNodeThatUsesIt() throws IOException {
		holdReadingsAndUnits();
		broker.put(READINGS + " fp1:later", withAttribute(READINGS, "name"));
		PayloadModelFetch other = new PayloadModelFetch((nsURI, fingerprint) -> Optional.empty(),
				EPackage.Registry.INSTANCE::getEPackage, null);
		try {
			fetch.ensureOffered(List.of(offer("first", READINGS, "fp1:readings")));
			other.ensureOffered(List.of(offer("first", READINGS, "fp1:readings")));
			fetch.ensureOffered(List.of(offer("second", READINGS, "fp1:later")));

			fetch.deactivate();

			assertThat(EPackage.Registry.INSTANCE.getEPackage(READINGS)).isNotNull();
			assertThat(EPackage.Registry.INSTANCE.getEPackage(UNITS)).isNotNull();
		} finally {
			other.deactivate();
		}
		assertThat(EPackage.Registry.INSTANCE.getEPackage(READINGS)).isNull();
	}

	@Test
	void theServicesOfTheNewVersionAreThereBeforeThoseOfTheOldOneGo() throws Exception {
		holdReadingsAndUnits();
		broker.put(READINGS + " fp1:later", withAttribute(READINGS, "name"));
		EPackage.Registry configured = new EPackageRegistryImpl();
		List<String> happened = new ArrayList<>();
		BundleContext context = mock(BundleContext.class);
		when(context.getBundle()).thenReturn(mock(Bundle.class));
		when(context.getServiceReferences(eq(EPackage.class), any())).thenReturn(List.of());
		when(context.registerService(eq(EPackage.class), any(EPackage.class), any())).thenAnswer(call -> {
			happened.add("+" + ((Dictionary<?, ?>) call.getArgument(2)).get("emf.fingerprint"));
			ServiceRegistration<?> registration = mock(ServiceRegistration.class);
			doAnswer(gone -> happened.add("-" + ((Dictionary<?, ?>) call.getArgument(2)).get("emf.fingerprint")))
				.when(registration).unregister();
			return registration;
		});
		when(context.registerService(eq(EPackageConfigurator.class), any(EPackageConfigurator.class), any()))
			.thenAnswer(call -> {
				EPackageConfigurator configurator = call.getArgument(1);
				configurator.configureEPackage(configured);
				ServiceRegistration<?> registration = mock(ServiceRegistration.class);
				doAnswer(gone -> {
					configurator.unconfigureEPackage(configured);
					return null;
				}).when(registration).unregister();
				return registration;
			});
		fetch = new PayloadModelFetch((nsURI, fingerprint) -> Optional.ofNullable(broker.getOrDefault(
				nsURI + " " + fingerprint, broker.get(nsURI))), local::get, context);
		fetch.ensureOffered(List.of(offer("first", READINGS, "fp1:readings")));
		happened.clear();

		fetch.ensureOffered(List.of(offer("second", READINGS, "fp1:later")));

		assertThat(happened).containsExactly("+fp1:later", "-fp1:readings");
		assertThat(configured.get(READINGS)).as("in the registries emf.osgi configures")
			.isSameAs(EPackage.Registry.INSTANCE.getEPackage(READINGS));
	}

	private static PayloadModelFetch.Offer offer(String reference, String nsURI, String fingerprint) {
		return new PayloadModelFetch.Offer(reference, List.of(contractPinning(nsURI, fingerprint)));
	}

	/** A later version of one of the two: its class has one more attribute. */
	private static byte[] withAttribute(String nsURI, String name) throws IOException {
		EPackage later = readingsAndUnits().get(nsURI);
		EAttribute attribute = EcoreFactory.eINSTANCE.createEAttribute();
		attribute.setName(name);
		attribute.setEType(EcorePackage.Literals.ESTRING);
		((EClass) later.getEClassifiers().get(0)).getEStructuralFeatures().add(attribute);
		return ecoreOf(later);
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
