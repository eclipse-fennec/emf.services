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

package org.eclipse.fennec.services.models;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.junit.jupiter.api.Test;

class PinnedModelsTest {

	@Test
	void aReferenceIntoAnotherPackageIsWrittenWithItsWholeNamespace() throws IOException {
		EPackage units = ePackage("units", "http://example.org/units/1.0", "Quantity");
		EPackage readings = ePackage("readings", "http://example.org/readings/1.0", "Reading");
		((EClass) readings.getEClassifier("Reading")).getESuperTypes().add((EClass) units.getEClassifier("Quantity"));

		String document = new String(PinnedModels.ecoreOf(readings), StandardCharsets.UTF_8);

		assertThat(document).contains("http://example.org/units/1.0#//Quantity").doesNotContain("..");
	}

	private static EPackage ePackage(String name, String nsURI, String className) {
		EPackage ePackage = EcoreFactory.eINSTANCE.createEPackage();
		ePackage.setName(name);
		ePackage.setNsPrefix(name);
		ePackage.setNsURI(nsURI);
		EClass eClass = EcoreFactory.eINSTANCE.createEClass();
		eClass.setName(className);
		ePackage.getEClassifiers().add(eClass);
		new ResourceImpl(URI.createURI(nsURI)).getContents().add(ePackage);
		return ePackage;
	}
}
