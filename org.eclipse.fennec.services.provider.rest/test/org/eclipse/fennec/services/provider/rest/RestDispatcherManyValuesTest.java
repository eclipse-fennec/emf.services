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


package org.eclipse.fennec.services.provider.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.fennec.services.ParameterBinding;
import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.RestParameterBinding;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceInvocation;
import org.eclipse.fennec.services.ServiceInvocationResult;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.derive.JavaContracts;
import org.eclipse.fennec.services.flavor.rest.RestPlacement;
import org.eclipse.fennec.services.invocation.Invocations;
import org.eclipse.fennec.services.xmi.codec.XmiBundle;
import org.eclipse.fennec.services.xmi.codec.XmiCodec;
import org.junit.jupiter.api.Test;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/** Values that are several without being models, over REST: bytes, lists of bytes, lists of text. */
class RestDispatcherManyValuesTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	private static final byte[] KEY = { 0, 1, -1, 127, -128 };

	public interface Vault {

		byte[] turned(byte[] key);

		String register(Long node, byte[] key, byte[] pin);

		List<byte[]> cancel(List<byte[]> ids);

		List<String> names();

		long[] numbers();
	}

	private static final class Echo implements Vault {

		@Override
		public byte[] turned(byte[] key) {
			return key;
		}

		@Override
		public String register(Long node, byte[] key, byte[] pin) {
			return node + " " + Arrays.toString(key) + " " + Arrays.toString(pin);
		}

		@Override
		public List<byte[]> cancel(List<byte[]> ids) {
			return ids;
		}

		@Override
		public List<String> names() {
			return List.of("a", "a, b");
		}

		@Override
		public long[] numbers() {
			return new long[] { 7, Long.MAX_VALUE };
		}
	}

	private final RestDispatcherBodyTest.ResourceSetObjects resourceSets = new RestDispatcherBodyTest.ResourceSetObjects();

	private static RestFlavor flavor(ParameterBinding where) {
		EDataType octets = EcoreFactory.eINSTANCE.createEDataType();
		octets.setName("Octets");
		octets.setInstanceClass(byte[].class);
		EPackage model = EcoreFactory.eINSTANCE.createEPackage();
		model.setNsURI("urn:octets");
		model.getEClassifiers().add(octets);
		new ResourceImpl(URI.createURI(model.getNsURI())).getContents().add(model);
		ServiceInterface contract = JavaContracts.contractOf(Vault.class, "1.0.0",
				type -> type == byte[].class ? octets : null);
		RestFlavor flavor = F.createRestFlavor();
		flavor.setBasePath("/vault");
		for (ServiceOperation operation : contract.getOperations()) {
			RestOperationFlavor placed = F.createRestOperationFlavor();
			placed.setName(operation.getName());
			placed.setOperation(operation);
			placed.setMethod(HttpMethod.POST);
			placed.setPath("/" + operation.getName());
			placed.getProduces().add("text/plain");
			for (Parameter parameter : operation.getParameters()) {
				RestParameterBinding binding = F.createRestParameterBinding();
				binding.setParameter(parameter);
				binding.setBinding(where);
				placed.getParameterBindings().add(binding);
			}
			flavor.getOperationFlavors().add(placed);
		}
		return flavor;
	}

	private static RestOperationFlavor operation(RestFlavor flavor, String name) {
		return flavor.getOperationFlavors().stream().map(RestOperationFlavor.class::cast)
				.filter(each -> name.equals(each.getName())).findFirst().orElseThrow();
	}

	/** A call as a consumer places it and a provider reads it. */
	private Response call(RestFlavor flavor, String name, Map<String, Object> arguments) throws IOException {
		RestOperationFlavor operation = operation(flavor, name);
		Map<String, Object> written = new HashMap<>(arguments);
		operation.getOperation().getParameters().forEach(parameter -> written.computeIfPresent(parameter.getName(),
				(any, value) -> Invocations.asWritten(value, parameter)));
		RestPlacement placement = RestPlacement.of(operation, written);
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		if (placement.bodyIsInvocation()) {
			XmiCodec.write(body, resourceSets, Invocations.roots((ServiceInvocation) placement.body().orElseThrow()));
		}
		RestDispatcher dispatcher = new RestDispatcher(flavor, () -> new RestDispatcherBodyTest.OneService(new Echo()),
				"Vault", resourceSets);
		return dispatcher.dispatch("POST", "/" + name, parameter -> {
			Object value = placement.query().get(parameter);
			return value == null ? List.of() : value instanceof List<?> several
					? several.stream().map(String::valueOf).toList() : List.of(String.valueOf(value));
		}, header -> null, new ByteArrayInputStream(body.toByteArray()));
	}

	private static Map<String, Object> one(String name, Object value) {
		Map<String, Object> arguments = new HashMap<>();
		arguments.put(name, value);
		return arguments;
	}

	/** The answer after a trip over the wire. */
	private Object answered(RestFlavor flavor, String name, Response response) throws IOException {
		assertThat(response.getStatus()).as(() -> String.valueOf(response.getEntity())).isEqualTo(200);
		assertThat(response.getMediaType()).isEqualTo(MediaType.APPLICATION_XML_TYPE);
		ByteArrayOutputStream document = new ByteArrayOutputStream();
		XmiCodec.write(document, resourceSets, ((XmiBundle) response.getEntity()).roots());
		ServiceInvocationResult result = (ServiceInvocationResult) XmiCodec
				.read(new ByteArrayInputStream(document.toByteArray()), resourceSets);
		return Invocations.asDeclared(Invocations.valueOf(result),
				operation(flavor, name).getOperation().getReturnValue());
	}

	private static String key(RestFlavor flavor, String operation) {
		return operation(flavor, operation).getOperation().getParameters().get(0).getName();
	}

	@Test
	void bytesGoInAndComeOut() throws IOException {
		RestFlavor flavor = flavor(ParameterBinding.QUERY);
		String key = key(flavor, "turned");

		assertThat(answered(flavor, "turned", call(flavor, "turned", one(key, KEY))))
				.isEqualTo(List.of((byte) 0, (byte) 1, (byte) -1, (byte) 127, (byte) -128));
		assertThat(answered(flavor, "turned", call(flavor, "turned", one(key, new byte[0])))).isEqualTo(List.of());
		assertThat(call(flavor, "turned", one(key, null)).getStatus()).as("none at all").isEqualTo(204);
	}

	@Test
	void bytesTravelBesideOtherArguments() throws IOException {
		for (ParameterBinding where : List.of(ParameterBinding.QUERY, ParameterBinding.BODY)) {
			RestFlavor flavor = flavor(where);
			List<Parameter> parameters = operation(flavor, "register").getOperation().getParameters();
			Map<String, Object> arguments = one(parameters.get(0).getName(), 7L);
			arguments.put(parameters.get(1).getName(), new byte[] { 1, -1 });
			arguments.put(parameters.get(2).getName(), new byte[0]);

			assertThat(call(flavor, "register", arguments).getEntity()).isEqualTo("7 [1, -1] []");

			arguments.put(parameters.get(2).getName(), null);
			assertThat(call(flavor, "register", arguments).getEntity()).isEqualTo("7 [1, -1] null");
		}
	}

	@Test
	void aListOfBytesGoesInAndComesOut() throws IOException {
		RestFlavor flavor = flavor(ParameterBinding.QUERY);

		List<?> ids = (List<?>) answered(flavor, "cancel",
				call(flavor, "cancel", one(key(flavor, "cancel"), List.of(KEY, new byte[0]))));

		assertThat(ids).hasSize(2);
		assertThat((byte[]) ids.get(0)).isEqualTo(KEY);
		assertThat((byte[]) ids.get(1)).isEmpty();
	}

	@Test
	void severalPlainValuesAreOneDocument() throws IOException {
		RestFlavor flavor = flavor(ParameterBinding.QUERY);

		assertThat(answered(flavor, "names", call(flavor, "names", Map.of()))).isEqualTo(List.of("a", "a, b"));
		assertThat(answered(flavor, "numbers", call(flavor, "numbers", Map.of())))
				.isEqualTo(List.of(7L, Long.MAX_VALUE));
	}

	@Test
	void severalValuesDoNotFitWhereOneIsExpected() {
		RestFlavor flavor = flavor(ParameterBinding.HEADER);

		assertThatThrownBy(() -> call(flavor, "turned", one(key(flavor, "turned"), KEY)))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("HEADER");
	}
}
