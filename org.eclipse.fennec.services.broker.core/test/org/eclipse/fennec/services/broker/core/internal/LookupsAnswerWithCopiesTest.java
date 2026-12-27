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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.StringProperty;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What a lookup answers belongs to whoever asked, not to the registry. */
class LookupsAnswerWithCopiesTest extends BrokerTestBase {

	@Test
	@DisplayName("a lookup beside a modification finds the implementation before it or after it")
	void aLookupNeverSeesHalfAModification() throws Exception {
		publish(withProperties(0));
		AtomicBoolean stop = new AtomicBoolean();
		Thread modifier = new Thread(() -> {
			for (int i = 1; !stop.get(); i++) {
				modify(withProperties(i));
			}
		});
		modifier.start();
		try {
			for (int i = 0; i < 2_000; i++) {
				ServiceReference found = reference();
				ServiceImplementation implementation = broker.getImplementationForReference(found);
				assertThat(implementation.getFlavors()).hasSize(1);
				assertThat(implementation.getProperties()).hasSize(50);
				assertThat(((StringProperty) implementation.getProperties().get(0)).getValue())
						.isEqualTo(((StringProperty) implementation.getProperties().get(49)).getValue());
				assertThat(EcoreUtil.copy(found).getProperties()).hasSizeGreaterThan(50);
			}
		} finally {
			stop.set(true);
			modifier.join();
		}
	}

	private static ServiceProvider withProperties(int value) {
		ServiceProvider provider = provider("1.0.0");
		for (int i = 0; i < 50; i++) {
			StringProperty property = ServicesFactory.eINSTANCE.createStringProperty();
			property.setName("p" + i);
			property.setValue("v" + value);
			provider.getImplementations().get(0).getProperties().add(property);
		}
		return provider;
	}

	@Test
	@DisplayName("a provider in an answer carries only what was found, and nothing leads back into the registry")
	void aProviderCarriesOnlyWhatWasFound() {
		publish("1.0.0");
		publishReplacing("2.0.0", "1.0.0");

		List<ServiceReference> found = broker.getServiceReferences("Payment", null, null);

		assertThat(found).hasSize(1);
		ServiceProvider provider = found.get(0).getProvider();
		assertThat(provider.getImplementations()).extracting(ServiceImplementation::getVersion)
				.containsExactly("2.0.0");
		assertThat(provider.getImplementations().get(0).getReplaces()).isNull();
		EcoreUtil.CrossReferencer.find(List.of(found.get(0), provider,
				provider.getImplementations().get(0).getServiceInterfaces().get(0))).keySet()
				.forEach(target -> assertThat(target.eResource()).as("%s", target).isNull());
	}

	@Test
	void implementationsOfOneProviderShareItAndTheirContract() {
		publish("1.0.0");
		publish("2.0.0");

		List<ServiceReference> found = references();

		assertThat(found.get(0).getProvider()).isSameAs(found.get(1).getProvider());
		assertThat(contractOf(found.get(0))).isSameAs(contractOf(found.get(1)));
	}

	private static ServiceInterface contractOf(ServiceReference reference) {
		return reference.getRegistration().getImplementation().getServiceInterfaces().get(0);
	}

	@Test
	void aReferenceAnswersWhileItIsRegistered() {
		publish("1.0.0");
		ServiceReference held = reference();
		assertThat(broker.getImplementationForReference(held).getVersion()).isEqualTo("1.0.0");

		withdraw("1.0.0");

		assertThat(broker.getImplementationForReference(held)).isNull();
	}

	@Test
	@DisplayName("a contract is a copy with its successor, and the type of a slot stays the address it is")
	void aContractIsACopy() {
		ServiceInterface typed = contract("Typed");
		EClass elsewhere = EcoreFactory.eINSTANCE.createEClass();
		((InternalEObject) elsewhere).eSetProxyURI(URI.createURI("http://example.org/model#//Thing"));
		Parameter result = ServicesFactory.eINSTANCE.createParameter();
		result.setName("result");
		result.setEType(elsewhere);
		typed.getOperations().get(0).setReturnValue(result);
		broker.addCatalogEntry(typed, "test");
		ServiceInterface governance = contract("Payment");
		governance.setReplacedBy(contract("Typed"));
		governance.getReplacedBy().getOperations().clear();
		broker.deprecateCatalogEntry(governance, "test");

		ServiceInterface found = broker.getCatalogEntry("Payment", null);

		assertThat(found.eResource()).isNull();
		assertThat(found.getReplacedBy().getName()).isEqualTo("Typed");
		assertThat(found.getReplacedBy().eResource()).isNull();
		EObject type = (EObject) broker.getCatalogEntry("Typed", null).getOperations().get(0).getReturnValue()
				.eGet(ServicesPackage.Literals.PARAMETER__ETYPE, false);
		assertThat(((InternalEObject) type).eProxyURI()).hasToString("http://example.org/model#//Thing");
	}
}
