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
package org.eclipse.fennec.services.examples.rsa.load.api;

import org.eclipse.fennec.services.examples.model.ddsrexample.AddressBook;
import org.eclipse.fennec.services.examples.model.ddsrexample.Person;
import org.osgi.util.pushstream.PushStream;

/** The calls whose cost is measured; none of them does any work of its own. */
public interface Workload {

	/** The smallest call there is: two query parameters, a number back. */
	int add(int left, int right);

	/** One small model object, there and back. */
	Person person(Person person);

	/** A large answer: a book of that many persons, the same one every time. */
	AddressBook book(int persons);

	/** A large argument. @return how many persons arrived */
	int size(AddressBook book);

	/** A stream of the numbers from 1 to {@code upTo}. */
	PushStream<Integer> numbers(int upTo);
}
