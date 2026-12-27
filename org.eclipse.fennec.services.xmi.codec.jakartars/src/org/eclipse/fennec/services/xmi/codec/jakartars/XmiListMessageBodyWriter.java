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

package org.eclipse.fennec.services.xmi.codec.jakartars;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.Collection;
import java.util.List;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.xmi.codec.XmiCodec;
import org.osgi.service.component.ComponentServiceObjects;

import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.ext.MessageBodyWriter;
import jakarta.ws.rs.ext.Provider;

/**
 * Writes a collection of model objects as one document with a root for
 * each, in order: what a consumer reads several values from (#302).
 *
 * <p>Only one whose element type is known: a method that returns
 * {@code List<Person>}, or a {@code Response} with a
 * {@code GenericEntity<List<Person>>}, as the generated resources answer.
 * A bare list in a {@code Response} does not say what it holds.
 */
@Provider
@Produces({ MediaType.APPLICATION_XML, MediaType.WILDCARD })
public class XmiListMessageBodyWriter implements MessageBodyWriter<Collection<? extends EObject>> {

	private final ComponentServiceObjects<ResourceSet> rsObjects;

	public XmiListMessageBodyWriter(ComponentServiceObjects<ResourceSet> rsObjects) {
		this.rsObjects = rsObjects;
	}

	@Override
	public boolean isWriteable(Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType) {
		return Collection.class.isAssignableFrom(type) && holdsModels(genericType)
				&& XmiCodec.canDecode(rsObjects, XmiMessageBodyReader.contentTypeOf(mediaType));
	}

	private static boolean holdsModels(Type collection) {
		if (!(collection instanceof ParameterizedType named) || named.getActualTypeArguments().length != 1) {
			return false;
		}
		Type element = named.getActualTypeArguments()[0];
		if (element instanceof WildcardType wildcard) {
			element = wildcard.getUpperBounds()[0];
		}
		return element instanceof Class<?> model && EObject.class.isAssignableFrom(model);
	}

	@Override
	public void writeTo(Collection<? extends EObject> values, Class<?> type, Type genericType,
			Annotation[] annotations, MediaType mediaType, MultivaluedMap<String, Object> httpHeaders,
			OutputStream entityStream) throws IOException, WebApplicationException {
		XmiCodec.write(entityStream, rsObjects, XmiMessageBodyReader.contentTypeOf(mediaType), List.copyOf(values));
	}
}
