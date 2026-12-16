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

import java.lang.reflect.Array;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import org.eclipse.emf.common.util.BasicEList;
import org.eclipse.emf.common.util.EList;

/**
 * A value as the Java signature that receives it asks for (#361).
 *
 * <p>The wire knows a value and, for a slot with {@code upperBound} other
 * than 1, a list of values. Java knows {@code long}, {@code Long},
 * {@code List<Long>}, {@code Set<Long>}, {@code long[]} — five ways of
 * saying what the contract says once. What arrives is whatever the
 * transport could read: a number of another width, a number as text, a
 * list of texts, an array where a list is asked for. This is the one place
 * that turns it into the signature's type, for a provider's method
 * parameters and a proxy's return value alike.
 *
 * <p>Only what can be converted without guessing is: numbers between
 * widths, text into numbers and booleans, arrays and collections into one
 * another with each element converted. Anything else is left as it is,
 * and the call that cannot take it says so in its own words.
 */
public final class JavaValues {

	private JavaValues() {
	}

	/**
	 * The value, as {@code target} asks for it.
	 *
	 * @param value  what arrived
	 * @param target the type of the parameter or return value, generic
	 *               where the signature is
	 * @return the converted value, or {@code value} itself when nothing
	 *         converts it
	 */
	public static Object fit(Object value, Type target) {
		if (value == null || target == null) {
			return value;
		}
		Class<?> raw = rawOf(target);
		if (raw.isArray()) {
			return asArray(value, raw.getComponentType(), componentOf(target));
		}
		if (Collection.class.isAssignableFrom(raw) && isSeveral(value)) {
			return asCollection(value, raw, elementOf(target));
		}
		return scalar(value, raw);
	}

	/** Whether a value is several values: a collection or an array (no text, no bytes). */
	public static boolean isSeveral(Object value) {
		return value instanceof Collection<?>
				|| value != null && value.getClass().isArray() && !(value instanceof byte[]) && !(value instanceof char[]);
	}

	/** The values of a collection or an array, in order. */
	public static List<Object> elementsOf(Object several) {
		List<Object> elements = new ArrayList<>();
		if (several instanceof Collection<?> collection) {
			elements.addAll(collection);
		} else if (several != null && several.getClass().isArray()) {
			int length = Array.getLength(several);
			for (int i = 0; i < length; i++) {
				elements.add(Array.get(several, i));
			}
		}
		return elements;
	}

	private static Object asArray(Object value, Class<?> component, Type componentType) {
		if (component.isInstance(value) && !isSeveral(value)) {
			// One value where an array is asked for: an array of one.
			Object array = Array.newInstance(component, 1);
			Array.set(array, 0, value);
			return array;
		}
		if (!isSeveral(value)) {
			return value;
		}
		List<Object> elements = elementsOf(value);
		Object array = Array.newInstance(component, elements.size());
		for (int i = 0; i < elements.size(); i++) {
			Object element = fit(elements.get(i), componentType);
			if (component.isPrimitive() && element == null) {
				// No null in a long[]: left to the call to refuse.
				return value;
			}
			try {
				Array.set(array, i, element);
			} catch (IllegalArgumentException unfit) {
				return value;
			}
		}
		return array;
	}

	private static Object asCollection(Object value, Class<?> raw, Type elementType) {
		Collection<Object> collection;
		if (SortedSet.class.isAssignableFrom(raw)) {
			collection = new TreeSet<>();
		} else if (Set.class.isAssignableFrom(raw)) {
			collection = new LinkedHashSet<>();
		} else if (EList.class.isAssignableFrom(raw)) {
			// What generated EMF code takes its many-valued parameters as
			// (#368); an ArrayList is no EList.
			collection = new BasicEList<>();
		} else {
			collection = new ArrayList<>();
		}
		if (!raw.isInstance(collection)) {
			// A concrete collection class of its own: left as it arrived,
			// for the call to take or refuse.
			return value;
		}
		for (Object element : elementsOf(value)) {
			collection.add(fit(element, elementType));
		}
		return collection;
	}

	private static Object scalar(Object value, Class<?> raw) {
		Class<?> boxed = boxOf(raw);
		if (boxed.isInstance(value)) {
			return value;
		}
		if (boxed == String.class) {
			return value instanceof Number || value instanceof Boolean ? String.valueOf(value) : value;
		}
		if (boxed == Boolean.class) {
			return value instanceof String text ? Boolean.valueOf(text.trim()) : value;
		}
		Number number = numberOf(value);
		if (number == null) {
			return value;
		}
		if (boxed == Long.class) {
			return number.longValue();
		}
		if (boxed == Integer.class) {
			return number.intValue();
		}
		if (boxed == Short.class) {
			return number.shortValue();
		}
		if (boxed == Byte.class) {
			return number.byteValue();
		}
		if (boxed == Double.class) {
			return number.doubleValue();
		}
		if (boxed == Float.class) {
			return number.floatValue();
		}
		return value;
	}

	private static Number numberOf(Object value) {
		if (value instanceof Number number) {
			return number;
		}
		if (value instanceof String text) {
			String trimmed = text.trim();
			try {
				return Long.valueOf(trimmed);
			} catch (NumberFormatException notWhole) {
				try {
					return Double.valueOf(trimmed);
				} catch (NumberFormatException notANumber) {
					return null;
				}
			}
		}
		return null;
	}

	private static Class<?> rawOf(Type type) {
		if (type instanceof Class<?> c) {
			return c;
		}
		if (type instanceof ParameterizedType parameterized) {
			return rawOf(parameterized.getRawType());
		}
		if (type instanceof GenericArrayType array) {
			return Array.newInstance(rawOf(array.getGenericComponentType()), 0).getClass();
		}
		if (type instanceof WildcardType wildcard && wildcard.getUpperBounds().length > 0) {
			return rawOf(wildcard.getUpperBounds()[0]);
		}
		return Object.class;
	}

	private static Type componentOf(Type type) {
		if (type instanceof GenericArrayType array) {
			return array.getGenericComponentType();
		}
		return rawOf(type).getComponentType();
	}

	private static Type elementOf(Type type) {
		if (type instanceof ParameterizedType parameterized && parameterized.getActualTypeArguments().length == 1) {
			return parameterized.getActualTypeArguments()[0];
		}
		return Object.class;
	}

	private static Class<?> boxOf(Class<?> type) {
		if (!type.isPrimitive()) {
			return type;
		}
		if (type == long.class) {
			return Long.class;
		}
		if (type == int.class) {
			return Integer.class;
		}
		if (type == short.class) {
			return Short.class;
		}
		if (type == byte.class) {
			return Byte.class;
		}
		if (type == double.class) {
			return Double.class;
		}
		if (type == float.class) {
			return Float.class;
		}
		if (type == boolean.class) {
			return Boolean.class;
		}
		if (type == char.class) {
			return Character.class;
		}
		return type;
	}
}
