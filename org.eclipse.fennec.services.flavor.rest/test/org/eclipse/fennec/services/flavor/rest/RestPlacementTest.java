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

package org.eclipse.fennec.services.flavor.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.ParameterBinding;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.RestParameterBinding;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.ServiceInvocation;
import org.eclipse.fennec.services.invocation.Invocations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;

/**
 * Where an argument travels is the provider's statement, not a guess about
 * its Java type (#74). These tests pin the sorting — the rule both ends of
 * a REST distribution obey, which is why it lives here and not in one of
 * them.
 */
class RestPlacementTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	private static Parameter parameter(ServiceOperation op, String name) {
		Parameter p = F.createParameter();
		p.setName(name);
		p.setType("string");
		p.setIndex(op.getParameters().size());
		op.getParameters().add(p);
		return p;
	}

	private static void bind(RestOperationFlavor flavor, Parameter parameter,
			ParameterBinding where, String wireName) {
		RestParameterBinding binding = F.createRestParameterBinding();
		binding.setParameter(parameter);
		binding.setBinding(where);
		if (wireName != null) {
			binding.setWireName(wireName);
		}
		flavor.getParameterBindings().add(binding);
	}

	private static Map<String, Object> args(Object... nameValue) {
		Map<String, Object> args = new LinkedHashMap<>();
		for (int i = 0; i < nameValue.length; i += 2) {
			args.put((String) nameValue[i], nameValue[i + 1]);
		}
		return args;
	}

	@Test
	void eachBindingSendsItsArgumentToItsOwnPlace() {
		ServiceOperation operation = F.createServiceOperation();
		operation.setName("get");
		Parameter id = parameter(operation, "id");
		Parameter currency = parameter(operation, "currency");
		Parameter tenant = parameter(operation, "tenant");

		RestOperationFlavor flavor = F.createRestOperationFlavor();
		flavor.setOperation(operation);
		bind(flavor, id, ParameterBinding.PATH, null);
		bind(flavor, currency, ParameterBinding.QUERY, null);
		bind(flavor, tenant, ParameterBinding.HEADER, "X-Tenant");

		RestPlacement placement = RestPlacement.of(flavor,
				args("id", "42", "currency", "EUR", "tenant", "acme"));

		// GET /payments/{id}?currency=EUR with a tenant header — the case
		// the binding layer exists for.
		assertThat(placement.path()).containsExactly(Map.entry("id", "42"));
		assertThat(placement.query()).containsExactly(Map.entry("currency", "EUR"));
		assertThat(placement.header()).containsExactly(Map.entry("X-Tenant", "acme"));
	}

	@Test
	void aWireNameRenamesTheArgumentWithoutTouchingTheContract() {
		ServiceOperation operation = F.createServiceOperation();
		operation.setName("list");
		Parameter accountId = parameter(operation, "accountId");

		RestOperationFlavor flavor = F.createRestOperationFlavor();
		flavor.setOperation(operation);
		bind(flavor, accountId, ParameterBinding.QUERY, "account_id");

		RestPlacement placement = RestPlacement.of(flavor, args("accountId", "7"));

		assertThat(placement.query())
				.as("the contract keeps calling it accountId")
				.containsExactly(Map.entry("account_id", "7"));
	}

	@Test
	void anUndeclaredArgumentKeepsTravellingAsAQueryParameter() {
		ServiceOperation operation = F.createServiceOperation();
		operation.setName("charge");
		parameter(operation, "amount");

		RestOperationFlavor flavor = F.createRestOperationFlavor();
		flavor.setOperation(operation);

		RestPlacement placement = RestPlacement.of(flavor, args("amount", 12.5));

		assertThat(placement.body()).isEmpty();
		assertThat(placement.query()).containsExactly(Map.entry("amount", 12.5));
	}

	@Test
	void anUndeclaredEObjectIsStillTheBody() {
		ServiceOperation operation = F.createServiceOperation();
		operation.setName("addCatalogEntry");
		parameter(operation, "serviceInterface");

		RestOperationFlavor flavor = F.createRestOperationFlavor();
		flavor.setOperation(operation);

		RestPlacement placement = RestPlacement.of(flavor,
				args("serviceInterface", F.createServiceInterface()));

		assertThat(placement.body()).isPresent();
		assertThat(placement.query())
				.as("an argument that became the body must not travel twice")
				.isEmpty();
	}

	/** #365: several values in the body are one ServiceInvocation, each as its declared type (here string). */
	@Test
	void severalBodyParametersAreOneInvocation() {
		ServiceOperation operation = F.createServiceOperation();
		operation.setName("charge");
		Parameter amount = parameter(operation, "amount");
		Parameter currency = parameter(operation, "currency");

		RestOperationFlavor flavor = F.createRestOperationFlavor();
		flavor.setOperation(operation);
		bind(flavor, amount, ParameterBinding.BODY, null);
		bind(flavor, currency, ParameterBinding.BODY, null);

		RestPlacement placement = RestPlacement.of(flavor, args("amount", 12.5, "currency", "EUR"));

		assertThat(placement.body()).get().isInstanceOfSatisfying(ServiceInvocation.class,
				invocation -> assertThat(Invocations.argumentsOf(invocation))
						.containsEntry("amount", "12.5").containsEntry("currency", "EUR"));
	}

	private static RestOperationFlavor taking(int upperBound, ParameterBinding where) {
		ServiceOperation operation = F.createServiceOperation();
		operation.setName("store");
		Parameter persons = parameter(operation, "persons");
		persons.setType(null);
		persons.setEType(ServicesPackage.eINSTANCE.getServiceInterface());
		persons.setUpperBound(upperBound);
		parameter(operation, "note");
		RestOperationFlavor flavor = F.createRestOperationFlavor();
		flavor.setOperation(operation);
		if (where != null) {
			bind(flavor, persons, where, null);
		}
		return flavor;
	}

	/** One argument, but several models: they need the document several arguments have. */
	@ParameterizedTest
	@NullSource
	@EnumSource(value = ParameterBinding.class, names = "BODY")
	void aBodyThatTakesSeveralModelsIsAnInvocation(ParameterBinding where) {
		RestOperationFlavor flavor = taking(-1, where);
		assertThat(RestPlacement.bodyIsAnInvocation(flavor)).isTrue();
		ServiceInterface person = F.createServiceInterface();
		person.setName("Ada");

		RestPlacement placement = RestPlacement.of(flavor, args("persons", List.of(person), "note", "n"));

		assertThat(placement.bodyIsInvocation()).isTrue();
		assertThat(placement.body()).get().isInstanceOfSatisfying(ServiceInvocation.class,
				invocation -> assertThat((List<?>) Invocations.argumentsOf(invocation).get("persons"))
						.singleElement().satisfies(sent -> assertThat(EcoreUtil.equals((EObject) sent, person)).isTrue()));
		assertThat(placement.query()).containsExactly(Map.entry("note", "n"));
	}

	/** The wire of every contract with one model in its body, bound or not. */
	@ParameterizedTest
	@NullSource
	@EnumSource(value = ParameterBinding.class, names = "BODY")
	void aBodyThatTakesOneModelIsThatModel(ParameterBinding where) {
		RestOperationFlavor flavor = taking(1, where);
		assertThat(RestPlacement.bodyIsAnInvocation(flavor)).isFalse();
		ServiceInterface person = F.createServiceInterface();

		RestPlacement placement = RestPlacement.of(flavor, args("persons", person, "note", "n"));

		assertThat(placement.body()).containsSame(person);
		assertThat(placement.query()).containsExactly(Map.entry("note", "n"));
		assertThat(RestArguments.bodyParameter(flavor).getName()).as("and is read from there").isEqualTo("persons");
		assertThat(RestArguments.of(flavor, Map.of(), name -> List.of("n"), name -> null, person))
				.containsEntry("persons", person).containsEntry("note", "n");
	}

	@Test
	void aBodyWithoutAValueIsNoneAndAScalarIsItsText() {
		assertThat(RestPlacement.of(taking(1, ParameterBinding.BODY), args("persons", null)).body()).isEmpty();
		assertThat(RestPlacement.of(taking(1, ParameterBinding.BODY), args("persons", 42)).body()).contains("42");
	}
}
