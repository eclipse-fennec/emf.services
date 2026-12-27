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

package org.eclipse.fennec.services.m2t;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.util.List;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.examples.model.ddsrexample.DDSRExampleFactory;
import org.eclipse.fennec.services.examples.model.ddsrexample.Person;
import org.eclipse.fennec.services.m2t.example.PersonDirectory;
import org.eclipse.fennec.services.m2t.example.PersonDirectoryRestResource;
import org.eclipse.fennec.services.xmi.codec.XmiCodec;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiListMessageBodyWriter;
import org.glassfish.jersey.message.internal.OutboundJaxrsResponse;
import org.junit.jupiter.api.Test;
import org.osgi.framework.ServiceReference;
import org.osgi.service.component.ComponentServiceObjects;

import jakarta.ws.rs.core.GenericEntity;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/** The generated resource called, not read: its answer has to be one a writer takes. */
class GeneratedRestResourceTest {

	private static final class Sets implements ComponentServiceObjects<ResourceSet> {

		@Override
		public ResourceSet getService() {
			return new ResourceSetImpl();
		}

		@Override
		public void ungetService(ResourceSet service) {
			// nothing to give back
		}

		@Override
		public ServiceReference<ResourceSet> getServiceReference() {
			return null;
		}
	}

	private static Person person(String id) {
		Person person = DDSRExampleFactory.eINSTANCE.createPerson();
		person.setId(id);
		return person;
	}

	@Test
	void aListOfModelsIsOneDocumentWithARootForEach() throws Exception {
		List<Person> persons = List.of(person("ada"), person("bob"));
		PersonDirectoryRestResource resource = new PersonDirectoryRestResource();
		Field service = PersonDirectoryRestResource.class.getDeclaredField("service");
		service.setAccessible(true);
		service.set(resource, new PersonDirectory() {

			@Override
			public Person get(String id) {
				return null;
			}

			@Override
			public List<Person> list(Integer offset, Integer limit) {
				return persons;
			}
		});
		Sets sets = new Sets();
		XmiListMessageBodyWriter writer = new XmiListMessageBodyWriter(sets);

		Response answer = resource.list(0, 50);

		assertThat(answer.getStatus()).isEqualTo(200);
		// What Jakarta REST asks a writer with: the types of the entity.
		GenericEntity<List<Person>> entity = new GenericEntity<>(persons) { };
		assertThat(((OutboundJaxrsResponse) answer).getContext().getEntityType()).isEqualTo(entity.getType());
		assertThat(writer.isWriteable(answer.getEntity().getClass(), entity.getType(), new Annotation[0],
				MediaType.APPLICATION_XML_TYPE)).isTrue();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		writer.writeTo(persons, answer.getEntity().getClass(), entity.getType(), new Annotation[0],
				MediaType.APPLICATION_XML_TYPE, null, out);
		List<EObject> read = XmiCodec.readBundle(new ByteArrayInputStream(out.toByteArray()), sets).roots();
		assertThat(read).hasSize(2);
		assertThat(EcoreUtil.equals(read, persons)).isTrue();
	}
}
