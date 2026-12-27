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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InvalidClassException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.lang.reflect.Array;
import java.util.HexFormat;
import java.util.Set;

import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.util.EcoreUtil;

/**
 * The literal of a data type whose instance class is an array.
 *
 * <p>For such a type - a {@code byte[]}, say - the code EMF generates
 * writes the hex text of the array in Java's serial form, and reads it by
 * deserialising whatever the text holds. A text from outside must not
 * decide that. The same literal is read here, and only arrays of
 * primitives, their boxed forms and strings can be in it.
 *
 * <p>The codec reads the attributes of a model by the same rule; it has its
 * own copy of this class, because the two bundles do not know each other.
 */
final class ArrayLiterals {

	/** How every serial form starts. */
	private static final String MAGIC = "ACED";

	private static final Set<String> ELEMENTS = Set.of("java.lang.String", "java.lang.Number", "java.lang.Boolean",
			"java.lang.Byte", "java.lang.Short", "java.lang.Integer", "java.lang.Long", "java.lang.Float",
			"java.lang.Double", "java.lang.Character");

	private ArrayLiterals() {
	}

	/** Whether this literal is the serial form of an array, so that EMF must not read it. */
	static boolean isSerial(EDataType type, String literal) {
		return literal != null && literal.regionMatches(true, 0, MAGIC, 0, MAGIC.length()) && writesSerial(type);
	}

	/** Whether the type writes the serial form, or has no form of its own and is given that one. */
	static boolean writesSerial(EDataType type) {
		Class<?> array = type.getInstanceClass();
		if (array == null || !array.isArray()) {
			return false;
		}
		Object empty = Array.newInstance(array.getComponentType(), 0);
		String literal = EcoreUtil.convertToString(type, empty);
		return literal != null && (literal.startsWith(MAGIC) || literal.equals(empty.toString()));
	}

	/** The literal EMF writes for an array where it generated the code, for any array. */
	static String write(Object array) {
		ByteArrayOutputStream serial = new ByteArrayOutputStream();
		try (ObjectOutputStream out = new ObjectOutputStream(serial)) {
			out.writeObject(array);
		} catch (IOException unwritable) {
			throw new IllegalArgumentException("an array of " + array.getClass().getComponentType().getName()
					+ " has no literal", unwritable);
		}
		return HexFormat.of().withUpperCase().formatHex(serial.toByteArray());
	}

	/**
	 * @throws IllegalArgumentException when the text is anything else than
	 *         an array of the type; without the text, which may be a secret
	 */
	static Object read(EDataType type, String literal) {
		Object array;
		try (ObjectInputStream in = new Arrays(HexFormat.of().parseHex(literal))) {
			array = in.readObject();
		} catch (IOException | ClassNotFoundException | RuntimeException unreadable) {
			throw refused(type);
		}
		if (!type.getInstanceClass().isInstance(array)) {
			throw refused(type);
		}
		return array;
	}

	private static IllegalArgumentException refused(EDataType type) {
		return new IllegalArgumentException("the text is no literal of the data type " + type.getName());
	}

	/** Reads arrays of plain values, and loads no other class. */
	private static final class Arrays extends ObjectInputStream {

		Arrays(byte[] serial) throws IOException {
			super(new ByteArrayInputStream(serial));
			// No array is longer than what is there to fill it.
			setObjectInputFilter(info -> info.arrayLength() > serial.length ? ObjectInputFilter.Status.REJECTED
					: ObjectInputFilter.Status.ALLOWED);
		}

		@Override
		protected Class<?> resolveClass(ObjectStreamClass described) throws IOException, ClassNotFoundException {
			String name = described.getName();
			String element = name.substring(name.lastIndexOf('[') + 1);
			boolean primitives = name.startsWith("[") && element.length() == 1;
			boolean objects = name.startsWith("[") && element.startsWith("L")
					&& ELEMENTS.contains(element.substring(1, element.length() - 1));
			if (!primitives && !objects && !ELEMENTS.contains(name)) {
				throw new InvalidClassException("not an array of plain values");
			}
			return super.resolveClass(described);
		}

		@Override
		protected Class<?> resolveProxyClass(String[] interfaces) throws IOException {
			throw new InvalidClassException("not an array of plain values");
		}
	}
}
