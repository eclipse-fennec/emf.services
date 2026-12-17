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
import static org.assertj.core.api.Assertions.tuple;

import java.util.Optional;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.ModelReference;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.broker.core.ContractAddressing;
import org.junit.jupiter.api.Test;

/** #359: a contract is pinned when it is made. */
class ContractPinsTest {

	private static final String READINGS = "http://example.org/readings/1.0";

	private static EClass reading() {
		EPackage readings = EcoreFactory.eINSTANCE.createEPackage();
		readings.setName("readings");
		readings.setNsURI(READINGS);
		readings.setNsPrefix("readings");
		EClass reading = EcoreFactory.eINSTANCE.createEClass();
		reading.setName("Reading");
		readings.getEClassifiers().add(reading);
		return reading;
	}

	private static ServiceInterface typedWith(EClass... types) {
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		contract.setName("Readings");
		contract.setVersion("1.0.0");
		ServiceOperation operation = ServicesFactory.eINSTANCE.createServiceOperation();
		operation.setName("latest");
		for (EClass type : types) {
			Parameter slot = ServicesFactory.eINSTANCE.createParameter();
			slot.setName("p" + operation.getParameters().size());
			slot.setEType(type);
			operation.getParameters().add(slot);
		}
		contract.getOperations().add(operation);
		return contract;
	}

	@Test
	void eachPayloadModelIsPinnedOnceAndEcoreAndTheRegistryModelNever() {
		EClass reading = reading();
		ServiceInterface contract = typedWith(reading, reading, ServicesPackage.Literals.DIAGNOSTIC,
				EcorePackage.Literals.EOBJECT);

		ContractPins.pin(contract, nsURI -> Optional.of("fp1:" + nsURI.length()));

		assertThat(contract.getModels()).extracting(ModelReference::getNsURI, ModelReference::getFingerprint)
				.containsExactly(tuple(READINGS, "fp1:" + READINGS.length()));
	}

	@Test
	void aPinTheContractCarriesStays() {
		ServiceInterface contract = typedWith(reading());
		ContractPins.pin(contract, nsURI -> Optional.of("fp1:first"));

		ContractPins.pin(contract, nsURI -> Optional.of("fp1:second"));

		assertThat(ContractPins.pinOf(contract, READINGS)).hasValue("fp1:first");
	}

	@Test
	void anUnknownFingerprintLeavesThePackageUnpinned() {
		ServiceInterface contract = typedWith(reading());

		ContractPins.pin(contract, nsURI -> Optional.empty());

		assertThat(contract.getModels()).isEmpty();
	}

	@Test
	void aPinnedContractAndItsCopyHaveOneAddress() {
		ServiceInterface contract = ContractPins.pin(typedWith(reading()), nsURI -> Optional.of("fp1:x"));

		assertThat(ContractAddressing.fingerprint(EcoreUtil.copy(contract)))
				.isEqualTo(ContractAddressing.fingerprint(contract));
	}
}
