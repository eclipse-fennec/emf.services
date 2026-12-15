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

package org.eclipse.fennec.services.models.atlas.local;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.fennec.model.atlas.mgmt.management.ManagementFactory;
import org.eclipse.fennec.model.atlas.mgmt.management.ObjectMetadata;
import org.eclipse.fennec.model.atlas.registry.api.ObjectAddress;
import org.eclipse.fennec.model.atlas.registry.api.PackageAddress;
import org.eclipse.fennec.model.atlas.registry.api.RegistryReader;
import org.junit.jupiter.api.Test;

/**
 * The in-process read asks the atlas the way its own REST endpoint does,
 * and the answer goes through the same checks as the REST variant's.
 */
class LocalAtlasModelSourceTest {

	private static final String NS_URI = "http://example.org/orders/1.0";

	private static final Function<EPackage, String> FINGERPRINTS = ePackage -> "fp1:" + ePackage.getName() + "-"
			+ ePackage.getEClassifiers().size();

	private final List<String> asked = new ArrayList<>();

	@Test
	void aReleasedPackageIsReadByItsMetadataAndObjectId() {
		LocalAtlasModelSource source = source(metadata("fp1:orders-1"));

		var found = source.resolve(NS_URI, "fp1:orders-1");

		assertThat(found).isPresent();
		assertThat(found.get().fingerprint()).isEqualTo("fp1:orders-1");
		assertThat(found.get().origin()).isEqualTo("atlas shop/release version 1.0");
		assertThat(asked).containsExactly("metadata shop/release " + NS_URI, "content shop/schema/release/orders-id");
	}

	@Test
	void aPinTheAtlasMetadataContradictsReadsNoContent() {
		LocalAtlasModelSource source = source(metadata("fp1:orders-2"));

		assertThat(source.resolve(NS_URI, "fp1:orders-1")).isEmpty();
		assertThat(asked).containsExactly("metadata shop/release " + NS_URI);
	}

	@Test
	void metadataThatLiesAboutTheVersionIsCaughtByTheFingerprintComputedHere() {
		// The atlas says the pin matches, the package says otherwise: the
		// package wins, as it does over REST.
		LocalAtlasModelSource source = source(metadata("fp1:orders-9"));

		assertThat(source.resolve(NS_URI, "fp1:orders-9")).isEmpty();
	}

	@Test
	void aPackageTheAtlasDoesNotHoldIsNoAnswer() {
		LocalAtlasModelSource source = source(null);

		assertThat(source.resolve(NS_URI, null)).isEmpty();
	}

	@Test
	void aPinnedAnswerIsKept() {
		LocalAtlasModelSource source = source(metadata("fp1:orders-1"));

		source.resolve(NS_URI, "fp1:orders-1");
		source.resolve(NS_URI, "fp1:orders-1");

		assertThat(asked).hasSize(2);
	}

	@Test
	void anAtlasThatFailsIsNoAnswer() {
		RegistryReader failing = reader(null, () -> {
			throw new IllegalStateException("no such scope");
		});
		LocalAtlasModelSource source = new LocalAtlasModelSource(
				LocalAtlasModelSource.readingFrom(failing, "shop", "release"), FINGERPRINTS, "shop", "release", null);

		assertThat(source.resolve(NS_URI, null)).isEmpty();
	}

	private LocalAtlasModelSource source(ObjectMetadata metadata) {
		return new LocalAtlasModelSource(LocalAtlasModelSource.readingFrom(reader(metadata, null), "shop", "release"),
				FINGERPRINTS, "shop", "release", null);
	}

	private static ObjectMetadata metadata(String fingerprint) {
		ObjectMetadata metadata = ManagementFactory.eINSTANCE.createObjectMetadata();
		metadata.setObjectId("orders-id");
		metadata.setFingerprint(fingerprint);
		metadata.setVersion("1.0");
		return metadata;
	}

	private RegistryReader reader(ObjectMetadata metadata, Runnable onMetadata) {
		return (RegistryReader) Proxy.newProxyInstance(getClass().getClassLoader(),
				new Class<?>[] { RegistryReader.class }, (proxy, method, args) -> switch (method.getName()) {
					case "packageMetadata" -> {
						if (onMetadata != null) {
							onMetadata.run();
						}
						PackageAddress address = (PackageAddress) args[0];
						asked.add("metadata " + address.getScope() + "/" + address.getStage() + " "
								+ address.getNsUri());
						yield metadata;
					}
					case "schemaRegistry" -> "schema";
					case "content" -> {
						ObjectAddress address = (ObjectAddress) args[0];
						asked.add("content " + address.getScope() + "/" + address.getRegistry() + "/"
								+ address.getStage() + "/" + address.getObjectId());
						yield orders();
					}
					default -> throw new UnsupportedOperationException(method.getName());
				});
	}

	private static EPackage orders() {
		EPackage ePackage = EcoreFactory.eINSTANCE.createEPackage();
		ePackage.setName("orders");
		ePackage.setNsURI(NS_URI);
		ePackage.setNsPrefix("orders");
		EClass order = EcoreFactory.eINSTANCE.createEClass();
		order.setName("Order");
		ePackage.getEClassifiers().add(order);
		return ePackage;
	}
}
