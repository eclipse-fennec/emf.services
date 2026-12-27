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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.impl.EFactoryImpl;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceInvocationResult;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ValueListProperty;
import org.eclipse.fennec.services.derive.JavaContracts;
import org.eclipse.fennec.services.fingerprint.ServiceDescriptionFingerprint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * What a value is after it travelled: the one that was sent, or a refusal.
 */
class TravellingValuesTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	private static final byte[] KEY = { 0, 1, -1, 127, -128, -84, -19 };

	public interface Vault {

		byte[] turned(byte[] key);

		void register(Long node, byte[] key, byte[] pin, String name);

		List<byte[]> cancel(List<byte[]> ids);
	}

	// ---- bytes ---------------------------------------------------------

	/** What EMF generates for a data type of {@code byte[]}: the conversion it inherits deserialises. */
	private static final class GeneratedLike extends EFactoryImpl {

		@Override
		public Object createFromString(EDataType type, String literal) {
			return createFromString(literal);
		}

		@Override
		public String convertToString(EDataType type, Object value) {
			return convertToString(value);
		}
	}

	private static EDataType octets(boolean generated) {
		EDataType octets = EcoreFactory.eINSTANCE.createEDataType();
		octets.setName("Octets");
		octets.setInstanceClass(byte[].class);
		EPackage model = EcoreFactory.eINSTANCE.createEPackage();
		model.setName("m");
		model.setNsURI("urn:octets");
		model.getEClassifiers().add(octets);
		if (generated) {
			model.setEFactoryInstance(new GeneratedLike());
		}
		return octets;
	}

	private static ServiceInterface vault(EDataType octets) {
		return JavaContracts.contractOf(Vault.class, "1.0.0",
				type -> type == byte[].class ? (EClassifier) octets : null);
	}

	private static ServiceOperation operation(ServiceInterface contract, String name) {
		return contract.getOperations().stream().filter(o -> name.equals(o.getName())).findFirst().orElseThrow();
	}

	/** One argument as the method of a provider gets it. */
	private static Object arrived(ServiceOperation operation, Object value) throws NoSuchMethodException {
		Parameter parameter = operation.getParameters().get(0);
		Map<String, Object> arguments = new HashMap<>();
		arguments.put(parameter.getName(), value);
		Object read = Invocations.asDeclared(Invocations.argumentsOf(Invocations.invocation(operation, arguments))
				.get(parameter.getName()), parameter);
		Method method = ServiceMethods.require(new Vault() {

			@Override
			public byte[] turned(byte[] key) {
				return key;
			}

			@Override
			public void register(Long node, byte[] key, byte[] pin, String name) {
				// only its signature is asked for
			}

			@Override
			public List<byte[]> cancel(List<byte[]> ids) {
				return ids;
			}
		}, operation.getName(), 1);
		return ServiceMethods.arguments(method, Arrays.asList(read))[0];
	}

	@Test
	void bytesArriveAsTheBytesTheyWere() throws Exception {
		ServiceOperation turned = operation(vault(octets(true)), "turned");

		assertThat((byte[]) arrived(turned, KEY)).isEqualTo(KEY);
		assertThat((byte[]) arrived(turned, new byte[0])).isEmpty();
		assertThat(arrived(turned, null)).isNull();
	}

	@Test
	void bytesAreManyValuesOfTypeByte() {
		Parameter returned = operation(vault(octets(true)), "turned").getReturnValue();

		for (Property property : List.of(Invocations.result(new byte[] { 1, -1 }, returned).getValue(),
				Invocations.property("key", new byte[] { 1, -1 }, null))) {
			assertThat(property).isInstanceOfSatisfying(ValueListProperty.class, list -> {
				assertThat(list.getType()).isEqualTo("byte");
				assertThat(list.getValue()).containsExactly("1", "-1");
			});
		}
	}

	@Test
	void aTextWhereBytesAreDeclaredIsRefusedAndNotRepeated() {
		Parameter key = operation(vault(octets(true)), "turned").getParameters().get(0);

		assertThatThrownBy(() -> Invocations.asDeclared("[B@1f2a", key)).isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("type byte").hasMessageNotContaining("1f2a");
	}

	@Test
	void aListOfBytesArrivesWithEachOfItsElements() throws Exception {
		for (boolean generated : new boolean[] { true, false }) {
			ServiceOperation cancel = operation(vault(octets(generated)), "cancel");

			List<?> arrived = (List<?>) arrived(cancel, Arrays.asList(KEY, new byte[0], null));

			assertThat(arrived).hasSize(3);
			assertThat((byte[]) arrived.get(0)).isEqualTo(KEY);
			assertThat((byte[]) arrived.get(1)).isEmpty();
			assertThat(arrived.get(2)).isNull();
			assertThat((List<?>) arrived(cancel, List.of())).isEmpty();
			assertThat(arrived(cancel, null)).isNull();
		}
	}

	/** Nodes that are older than this code read and write exactly this. */
	@Test
	void theLiteralOfAnElementIsTheOneEmfWrites() {
		EDataType octets = octets(true);
		Parameter ids = operation(vault(octets), "cancel").getParameters().get(0);
		byte[] one = { 1, -1 };

		assertThat(Invocations.asWritten(List.of(one), ids))
				.isEqualTo(List.of("ACED0005757200025B42ACF317F8060854E00200007870" + "00000002" + "01FF"))
				.isEqualTo(List.of(octets.getEPackage().getEFactoryInstance().convertToString(octets, one)));
	}

	@Test
	void aListOfBytesWithoutADataTypeIsRefused() {
		assertThatThrownBy(() -> Invocations.property("ids", List.of(KEY), null))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("data type");
	}

	/** An installation is updated node by node: the contract of bytes stays the one it was. */
	@Test
	void theContractOfBytesIsUnchanged() {
		ServiceInterface vault = vault(octets(true));

		Parameter key = operation(vault, "turned").getParameters().get(0);
		assertThat(key.getType()).isEqualTo("byte");
		assertThat(key.getUpperBound()).isEqualTo(-1);
		assertThat(key.getEType()).isNull();
		Parameter ids = operation(vault, "cancel").getParameters().get(0);
		assertThat(ids.getEType().getName()).isEqualTo("Octets");
		assertThat(ids.getUpperBound()).isEqualTo(-1);
		assertThat(ServiceDescriptionFingerprint.canonicalForm(vault)).contains("lower=1|upper=-1");
	}

	// ---- who decides how a text is read --------------------------------

	private static String serialised(Object value) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
			out.writeObject(value);
		}
		return HexFormat.of().withUpperCase().formatHex(bytes.toByteArray());
	}

	private static Parameter slot(EClassifier type) {
		Parameter slot = F.createParameter();
		slot.setName("slot");
		slot.setEType(type);
		return slot;
	}

	@Test
	void theDataTypeInADocumentDoesNotReadItsValues() throws IOException {
		String literal = serialised(new HashMap<>());
		ValueListProperty list = F.createValueListProperty();
		list.setEType(EcorePackage.Literals.EJAVA_OBJECT);
		list.getValue().add(literal);
		ServiceInvocationResult result = F.createServiceInvocationResult();
		result.setValue(list);

		assertThat(Invocations.valueOf(result)).isEqualTo(List.of(literal));
	}

	@Test
	void nothingIsDeserialisedForADataTypeOfTheContract() throws IOException {
		String map = serialised(new HashMap<>());

		for (EClassifier type : List.of(EcorePackage.Literals.EJAVA_OBJECT, octets(true), octets(false))) {
			assertThatThrownBy(() -> Invocations.asDeclared(map, slot(type)))
					.isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining(map).hasNoCause();
		}
		assertThatThrownBy(() -> Invocations.asDeclared("java.lang.String", slot(EcorePackage.Literals.EJAVA_CLASS)))
				.hasMessageContaining("never read");
		String ints = serialised(new int[] { 1 });
		assertThatThrownBy(() -> Invocations.asDeclared(ints, slot(octets(true))))
				.as("an array, but none of this type").isInstanceOf(IllegalArgumentException.class);
	}

	// ---- cost ----------------------------------------------------------

	@Test
	@Timeout(10)
	void aLongListOfNothingCostsWhatItsSizeSays() {
		Property list = Invocations.property("list", Collections.nCopies(250_000, null), "string");

		assertThat((List<?>) Invocations.value(list)).hasSize(250_000).containsOnlyNulls();
	}

	// ---- numbers -------------------------------------------------------

	private static Object carried(Object value, String type) {
		return Invocations.value(Invocations.property("n", value, type));
	}

	@Test
	void aNumberArrivesExactlyOrNotAtAll() {
		assertThat(carried("9007199254740993", "long")).isEqualTo(9007199254740993L);
		assertThat(carried(3.0, "int")).isEqualTo(3);
		assertThat(carried(List.of("9007199254740993"), "long")).isEqualTo(List.of(9007199254740993L));

		assertThatThrownBy(() -> carried(3_000_000_000L, "int")).isInstanceOf(IllegalArgumentException.class)
				.hasMessageNotContaining("3000000000");
		assertThatThrownBy(() -> carried(1.5, "long")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> carried("yes", "boolean")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> carried(List.of(200), "byte")).isInstanceOf(IllegalArgumentException.class);
	}

	// ---- defaults ------------------------------------------------------

	@Test
	void aParameterLeftOutHasItsDefault() {
		Parameter times = F.createParameter();
		times.setName("times");
		times.setType("int");
		times.setDefaultValue("3");

		assertThat(Invocations.orDefault(null, times)).isEqualTo(3);
		assertThat(Invocations.orDefault(5, times)).isEqualTo(5);
		assertThat(Invocations.orDefault(null, slot(EcorePackage.Literals.EINT))).isNull();
	}
}
