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
package org.eclipse.fennec.services.examples.rsa.load;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.examples.model.ddsrexample.AddressBook;
import org.eclipse.fennec.services.examples.model.ddsrexample.Contact;
import org.eclipse.fennec.services.examples.model.ddsrexample.ContactType;
import org.eclipse.fennec.services.examples.model.ddsrexample.DDSRExampleFactory;
import org.eclipse.fennec.services.examples.model.ddsrexample.Person;
import org.eclipse.fennec.services.examples.rsa.load.api.Workload;
import org.osgi.util.pushstream.PushStream;
import org.osgi.util.pushstream.PushStreamProvider;

/** Answers as cheaply as it can, so that what is measured is the way there and back. */
class WorkloadImpl implements Workload {

	private final Map<Integer, AddressBook> books = new ConcurrentHashMap<>();

	private final PushStreamProvider streams = new PushStreamProvider();

	@Override
	public int add(int left, int right) {
		return left + right;
	}

	@Override
	public Person person(Person person) {
		return EcoreUtil.copy(person);
	}

	@Override
	public AddressBook book(int persons) {
		return EcoreUtil.copy(books.computeIfAbsent(persons, WorkloadImpl::bookOf));
	}

	@Override
	public int size(AddressBook book) {
		return book.getPersons().size();
	}

	@Override
	public PushStream<Integer> numbers(int upTo) {
		return streams.streamOf(IntStream.rangeClosed(1, upTo).boxed());
	}

	static AddressBook bookOf(int persons) {
		AddressBook book = DDSRExampleFactory.eINSTANCE.createAddressBook();
		for (int i = 0; i < persons; i++) {
			book.getPersons().add(personOf(i));
		}
		return book;
	}

	static Person personOf(int number) {
		Person person = DDSRExampleFactory.eINSTANCE.createPerson();
		person.setId("person-" + number);
		person.setFirstName("First " + number);
		person.setLastName("Last <&> " + number);
		Contact mail = DDSRExampleFactory.eINSTANCE.createContact();
		mail.setType(ContactType.EMAIL);
		mail.setValue("person." + number + "@example.org");
		person.getContacts().add(mail);
		return person;
	}
}
