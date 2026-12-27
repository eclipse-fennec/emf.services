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

package org.eclipse.fennec.services.invocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.services.DoubleProperty;
import org.eclipse.fennec.services.EObjectListProperty;
import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.IntProperty;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceInvocation;
import org.eclipse.fennec.services.ServiceInvocationResult;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.StringListProperty;
import org.eclipse.fennec.services.ValueListProperty;
import org.eclipse.fennec.services.StringProperty;
import org.junit.jupiter.api.Test;

/**
 * The same cases as the TypeScript {@code invocation.test.ts}: the two
 * sides build the same document, because a call may cross languages.
 */
class InvocationsTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	private ServiceOperation charge() {
		Parameter amount = F.createParameter();
		amount.setName("amount");
		amount.setType("double");
		amount.setIndex(0);
		Parameter times = F.createParameter();
		times.setName("times");
		times.setType("int");
		times.setIndex(1);

		ServiceOperation operation = F.createServiceOperation();
		operation.setName("charge");
		operation.getParameters().add(amount);
		operation.getParameters().add(times);

		ServiceInterface contract = F.createServiceInterface();
		contract.setName("Payment");
		contract.getOperations().add(operation);
		return operation;
	}

	private static Map<String, Object> args(Object... pairs) {
		Map<String, Object> arguments = new LinkedHashMap<>();
		for (int i = 0; i < pairs.length; i += 2) {
			arguments.put(String.valueOf(pairs[i]), pairs[i + 1]);
		}
		return arguments;
	}

	@Test
	void the_call_names_its_operation_and_its_parameters_by_reference() {
		ServiceInvocation invocation = Invocations.invocation(charge(), args("amount", 10.5, "times", 3));

		assertThat(Invocations.operationNameOf(invocation)).isEqualTo("charge");
		assertThat(invocation.getArguments()).hasSize(2);
		assertThat(invocation.getArguments().get(0).getParameter())
			.as("the parameter of the description that travels, not of the contract")
			.isSameAs(invocation.getOperation().getParameters().get(0));
	}

	@Test
	void the_description_travels_as_a_second_root() {
		ServiceInvocation invocation = Invocations.invocation(charge(), args("amount", 1.0));

		assertThat(Invocations.roots(invocation))
			.as("the references have to resolve inside the document")
			.containsExactly(invocation, invocation.getOperation());
	}

	@Test
	void the_contract_it_was_called_on_is_left_alone() {
		ServiceOperation operation = charge();
		ServiceInterface contract = (ServiceInterface) operation.eContainer();

		Invocations.invocation(operation, args("amount", 1.0));

		assertThat(operation.eContainer())
			.as("a call must not cost the caller the contract it just called")
			.isSameAs(contract);
		assertThat(operation.getParameters()).hasSize(2);
	}

	@Test
	void the_values_come_back_under_the_names_they_fill() {
		ServiceInvocation invocation = Invocations.invocation(charge(), args("amount", 10.5, "times", 3));

		assertThat(Invocations.argumentsOf(invocation))
			.containsEntry("amount", 10.5)
			.containsEntry("times", 3);
	}

	@Test
	void an_int_stays_an_int_because_the_contract_said_so() {
		ServiceInvocation invocation = Invocations.invocation(charge(), args("amount", 10, "times", 3));

		assertThat(invocation.getArguments().get(1).getValue())
			.as("a JSON envelope could not have said this")
			.isInstanceOf(IntProperty.class);
		assertThat(invocation.getArguments().get(0).getValue())
			.as("and 10 sent for a double parameter is a double, not an int")
			.isInstanceOf(DoubleProperty.class);
	}

	@Test
	void a_modelled_argument_travels_inside_the_message() {
		ServiceOperation store = F.createServiceOperation();
		store.setName("store");
		Parameter person = F.createParameter();
		person.setName("person");
		store.getParameters().add(person);
		ServiceInterface value = F.createServiceInterface();
		value.setName("Payment");

		ServiceInvocation invocation = Invocations.invocation(store, args("person", value));

		Object travelling = Invocations.argumentsOf(invocation).get("person");
		assertThat(travelling)
			.as("a reference would point at something the receiver does not have")
			.isInstanceOfSatisfying(ServiceInterface.class, copy -> assertThat(copy.getName()).isEqualTo("Payment"));
		assertThat(invocation.getArguments().get(0).getValue().eContents())
			.as("contained, so it is written with the message")
			.containsExactly((ServiceInterface) travelling);
		assertThat(value.eContainer())
			.as("and the caller's own object is free, for the next call too")
			.isNull();
	}

	@Test
	void an_answer_is_a_value_or_a_diagnostic() {
		assertThat(Invocations.valueOf(Invocations.result(990.0))).isEqualTo(990.0);
		assertThat(Invocations.valueOf(Invocations.result(null))).isNull();

		ServiceInvocationResult failed = Invocations.failure("account-1 is not known", 404);
		assertThat(failed.getDiagnostic().getMessage()).isEqualTo("account-1 is not known");
		assertThat(failed.getDiagnostic().getCode()).isEqualTo(404);
		assertThat(Invocations.valueOf(failed))
			.as("a failure has no value, and must not read as one")
			.isNull();
	}

	@Test
	void many_models_travel_in_order_as_one_list_property() {
		ServiceInterface first = F.createServiceInterface();
		first.setName("First");
		ServiceInterface second = F.createServiceInterface();
		second.setName("Second");

		ServiceInvocationResult result = Invocations.result(List.of(first, second));

		assertThat(result.getValue()).isInstanceOf(EObjectListProperty.class);
		assertThat(Invocations.valueOf(result)).asList()
				.extracting(value -> ((ServiceInterface) value).getName()).containsExactly("First", "Second");
		assertThat(first.eContainer()).as("the service's own objects are left alone").isNull();
	}

	@Test
	void an_empty_list_of_models_is_an_empty_list() {
		assertThat(Invocations.valueOf(Invocations.result(List.of()))).asList().isEmpty();
	}

	@Test
	void a_model_that_belongs_to_someone_travels_as_a_copy() {
		ServiceInterface owned = F.createServiceInterface();
		owned.setName("Owned");
		Resource store = new ResourceImpl();
		store.getContents().add(owned);

		Object travelled = Invocations.valueOf(Invocations.result(List.of(owned)));

		assertThat(store.getContents()).as("the owner keeps its object").containsExactly(owned);
		assertThat(travelled).asList().singleElement()
				.isNotSameAs(owned)
				.extracting(value -> ((ServiceInterface) value).getName()).isEqualTo("Owned");
	}

	private static Parameter areas() {
		Parameter areas = F.createParameter();
		areas.setName("areas");
		areas.setType("long");
		areas.setUpperBound(-1);
		return areas;
	}

	private static ServiceOperation selectAreas() {
		ServiceOperation operation = F.createServiceOperation();
		operation.setName("selectAreas");
		operation.getParameters().add(areas());
		return operation;
	}

	@Test
	void a_list_of_numbers_travels_as_one_literal_per_number_with_its_type() {
		ServiceInvocation invocation = Invocations.invocation(selectAreas(), args("areas", List.of(10003L, 7)));

		assertThat(invocation.getArguments().get(0).getValue()).isInstanceOfSatisfying(ValueListProperty.class,
				list -> {
					assertThat(list.getType()).isEqualTo("long");
					assertThat(list.getValue()).as("#361: never \"[10003]\"").containsExactly("10003", "7");
				});
	}

	@Test
	void a_repeated_value_is_kept() {
		ServiceInvocation invocation = Invocations.invocation(selectAreas(), args("areas", List.of(7L, 7L)));

		assertThat(Invocations.argumentsOf(invocation).get("areas")).isEqualTo(List.of(7L, 7L));
	}

	@Test
	void null_travels_in_its_position() {
		ServiceInvocation invocation = Invocations.invocation(selectAreas(),
				args("areas", Arrays.asList(1L, null, 3L)));

		ValueListProperty list = (ValueListProperty) invocation.getArguments().get(0).getValue();
		assertThat(list.getNullAt()).containsExactly(1);
		assertThat(Invocations.argumentsOf(invocation).get("areas")).isEqualTo(Arrays.asList(1L, null, 3L));
	}

	@Test
	void a_receiver_without_a_contract_reads_numbers_as_numbers() {
		ServiceInvocation invocation = Invocations.invocation(selectAreas(), args("areas", List.of(10003L)));

		assertThat(Invocations.argumentsOf(invocation).get("areas")).isEqualTo(List.of(10003L));
	}

	/** Exactly what the TS track writes for {@code selectAreas([7, null, 7])}. */
	private static final String WRITTEN_BY_TS = """
			<?xml version="1.0" encoding="UTF-8"?>
			<xmi:XMI xmlns:xmi="http://www.omg.org/XMI" xmi:version="2.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns:services="http://eclipse.org/fennec/services/1.0">
			  <services:ServiceInvocation operation="/1">
			    <arguments parameter="/1/@parameters.0">
			      <value xsi:type="services:ValueListProperty" name="areas" type="long" nullAt="1">
			        <value>7</value>
			        <value></value>
			        <value>7</value>
			      </value>
			    </arguments>
			  </services:ServiceInvocation>
			  <services:ServiceOperation name="selectAreas">
			    <parameters name="areas" type="long" lowerBound="1" upperBound="1" delivery="VALUE" overflow="FAIL"/>
			  </services:ServiceOperation>
			</xmi:XMI>
			""";

	@Test
	void a_list_the_ts_track_wrote_arrives_with_its_repeat_and_its_null() throws IOException {
		ResourceSet resources = new ResourceSetImpl();
		resources.getResourceFactoryRegistry().getExtensionToFactoryMap()
			.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());
		resources.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
		Resource resource = resources.createResource(URI.createURI("call.xmi"));
		resource.load(new ByteArrayInputStream(WRITTEN_BY_TS.getBytes(StandardCharsets.UTF_8)), null);

		ServiceInvocation invocation = (ServiceInvocation) resource.getContents().get(0);

		assertThat(Invocations.argumentsOf(invocation).get("areas")).isEqualTo(Arrays.asList(7L, null, 7L));
	}

	@Test
	void a_string_list_property_from_an_older_writer_is_still_read() {
		StringListProperty older = F.createStringListProperty();
		older.getValue().addAll(List.of("1", "1"));

		assertThat(Invocations.asDeclared(Invocations.value(older), areas())).isEqualTo(List.of(1L, 1L));
	}

	@Test
	void an_array_travels_like_a_list() {
		ServiceInvocation invocation = Invocations.invocation(selectAreas(), args("areas", new long[] { 1, 2 }));

		assertThat(((ValueListProperty) invocation.getArguments().get(0).getValue()).getValue())
			.containsExactly("1", "2");
	}

	@Test
	void the_receiver_reads_the_list_as_its_declared_type() {
		ServiceInvocation invocation = Invocations.invocation(selectAreas(), args("areas", List.of(10003L)));

		Object arrived = Invocations.argumentsOf(invocation).get("areas");

		assertThat(Invocations.asDeclared(arrived, areas())).isEqualTo(List.of(10003L));
	}

	@Test
	void a_list_without_a_declared_type_takes_the_type_of_its_values() {
		ServiceInvocationResult result = Invocations.result(List.of(1L, 2L));

		assertThat(result.getValue()).isInstanceOfSatisfying(ValueListProperty.class,
				list -> assertThat(list.getType()).isEqualTo("long"));
		assertThat(Invocations.valueOf(result)).isEqualTo(List.of(1L, 2L));
	}

	@Test
	void models_and_values_do_not_mix_in_one_list() {
		assertThatThrownBy(() -> Invocations.result(Arrays.asList(F.createDiagnostic(), 1L)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void a_call_without_an_operation_is_refused() {
		assertThatThrownBy(() -> Invocations.invocation(null, args()))
			.isInstanceOf(IllegalArgumentException.class);
	}

	// -- values typed by an Ecore data type (#368) --

	private static final Date MOMENT = new Date(1_797_422_400_123L);

	private static Parameter slot(String name, EClassifier eType, int upperBound) {
		Parameter slot = F.createParameter();
		slot.setName(name);
		slot.setEType(eType);
		slot.setUpperBound(upperBound);
		return slot;
	}

	private static ServiceOperation operationTaking(Parameter slot) {
		ServiceOperation operation = F.createServiceOperation();
		operation.setName("op");
		operation.getParameters().add(slot);
		return operation;
	}

	/**
	 * A Date has no neutral name, so nothing but its data type knows how
	 * it is written. What Date.toString() says no reader can take back.
	 */
	@Test
	void a_value_of_a_data_type_travels_as_the_literal_of_that_type() {
		Parameter since = slot("since", EcorePackage.eINSTANCE.getEDate(), 1);

		ServiceInvocation invocation = Invocations.invocation(operationTaking(since), args("since", MOMENT));

		assertThat(invocation.getArguments().get(0).getValue()).isInstanceOf(StringProperty.class);
		assertThat(Invocations.argumentsOf(invocation).get("since"))
				.isEqualTo(EcorePackage.eINSTANCE.getEFactoryInstance()
						.convertToString(EcorePackage.eINSTANCE.getEDate(), MOMENT));
	}

	@Test
	void the_receiver_reads_a_literal_as_the_value_of_its_data_type() {
		Parameter since = slot("since", EcorePackage.eINSTANCE.getEDate(), 1);
		ServiceInvocation invocation = Invocations.invocation(operationTaking(since), args("since", MOMENT));

		Object arrived = Invocations.asDeclared(Invocations.argumentsOf(invocation).get("since"), since);

		assertThat(arrived).isEqualTo(MOMENT);
	}

	@Test
	void an_enum_arrives_as_the_enum() {
		Parameter method = slot("method", ServicesPackage.eINSTANCE.getHttpMethod(), 1);
		ServiceInvocation invocation = Invocations.invocation(operationTaking(method),
				args("method", HttpMethod.DELETE));

		assertThat(Invocations.asDeclared(Invocations.argumentsOf(invocation).get("method"), method))
				.isSameAs(HttpMethod.DELETE);
	}

	@Test
	void several_values_of_a_data_type_travel_as_one_literal_each() {
		Parameter days = slot("days", EcorePackage.eINSTANCE.getEDate(), -1);
		Date later = new Date(MOMENT.getTime() + 86_400_000L);

		ServiceInvocation invocation = Invocations.invocation(operationTaking(days),
				args("days", List.of(MOMENT, later)));

		assertThat(invocation.getArguments().get(0).getValue()).isInstanceOfSatisfying(ValueListProperty.class,
				list -> assertThat(list.getEType()).isSameAs(EcorePackage.eINSTANCE.getEDate()));
		assertThat(Invocations.asDeclared(Invocations.argumentsOf(invocation).get("days"), days))
				.isEqualTo(List.of(MOMENT, later));
	}

	@Test
	void an_answer_of_a_data_type_travels_and_arrives_like_an_argument() {
		Parameter returned = slot("result", EcorePackage.eINSTANCE.getEDate(), 1);

		ServiceInvocationResult result = Invocations.result(MOMENT, returned);

		assertThat(result.getValue()).isInstanceOf(StringProperty.class);
		assertThat(Invocations.asDeclared(Invocations.valueOf(result), returned)).isEqualTo(MOMENT);
	}

	/**
	 * A contract may type an int by EInt rather than by the neutral name.
	 * It travelled as an IntProperty before, and still does: only a type
	 * without a property of its own needs its literal.
	 */
	@Test
	void a_data_type_with_a_property_of_its_own_keeps_it() {
		Parameter count = slot("count", EcorePackage.eINSTANCE.getEInt(), 1);

		ServiceInvocation invocation = Invocations.invocation(operationTaking(count), args("count", 3));

		assertThat(invocation.getArguments().get(0).getValue()).isInstanceOf(IntProperty.class);
		assertThat(Invocations.asDeclared(3, count)).isEqualTo(3);
	}
}
