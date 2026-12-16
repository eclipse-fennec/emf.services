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

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import org.eclipse.emf.common.util.EList;
import org.junit.jupiter.api.Test;

/** #361: a value as the Java signature that receives it asks for. */
class JavaValuesTest {

	interface Vacuum {
		void selectAreas(List<Long> areas);

		void selectSet(Set<Integer> areas);

		void selectArray(long[] areas);

		void selectBoxed(Double[] areas);

		void selectAny(Collection<String> names);

		void one(long area);

		void selectModelled(EList<Long> areas);
	}

	private static Method method(String name) throws NoSuchMethodException {
		for (Method method : Vacuum.class.getMethods()) {
			if (method.getName().equals(name)) {
				return method;
			}
		}
		throw new NoSuchMethodException(name);
	}

	private static Object fitted(String name, Object value) throws NoSuchMethodException {
		return ServiceMethods.arguments(method(name), List.of(value))[0];
	}

	@Test
	void texts_become_the_list_of_numbers_the_signature_declares() throws Exception {
		assertThat(fitted("selectAreas", new String[] { "10003", "7" })).isEqualTo(List.of(10003L, 7L));
	}

	@Test
	void numbers_of_another_width_become_the_declared_width() throws Exception {
		assertThat(fitted("selectAreas", List.of(1, 2))).isEqualTo(List.of(1L, 2L));
		assertThat(fitted("selectSet", List.of("3", "3", "4"))).isEqualTo(Set.of(3, 4));
	}

	@Test
	void a_list_becomes_an_array_where_one_is_asked_for() throws Exception {
		assertThat((long[]) fitted("selectArray", List.of("1", "2"))).containsExactly(1L, 2L);
		assertThat((Double[]) fitted("selectBoxed", new String[] { "1.5" })).containsExactly(1.5);
	}

	@Test
	void an_array_of_texts_becomes_a_collection_of_texts() throws Exception {
		assertThat(fitted("selectAny", new String[] { "a", "b" })).isEqualTo(List.of("a", "b"));
	}

	@Test
	void a_single_value_is_converted_too() throws Exception {
		assertThat(fitted("one", 5)).isEqualTo(5L);
		assertThat(fitted("one", "6")).isEqualTo(6L);
	}

	@Test
	void what_cannot_be_converted_is_left_for_the_call_to_refuse() throws Exception {
		assertThat(fitted("one", "many")).isEqualTo("many");
		assertThat(fitted("selectArray", List.of("x"))).isEqualTo(List.of("x"));
	}

	/**
	 * A method EMF generated takes its many-valued parameter as an EList
	 * (#368). A list that is no EList cannot be passed to it.
	 */
	@Test
	void a_list_becomes_an_elist_where_generated_code_asks_for_one() throws Exception {
		Object fitted = fitted("selectModelled", new String[] { "10003", "7" });

		assertThat(fitted).isInstanceOf(EList.class).isEqualTo(List.of(10003L, 7L));
	}
}
