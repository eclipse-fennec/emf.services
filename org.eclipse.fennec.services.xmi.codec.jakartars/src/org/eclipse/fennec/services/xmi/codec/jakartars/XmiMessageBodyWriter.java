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
import java.lang.reflect.Type;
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
 * Writes any {@link EObject} as a single-root XMI document. A plain
 * provider: a Jakarta REST client or an application registers an
 * instance; the whiteboard picks it up through
 * {@code xmi.codec.jakartars.whiteboard} (#381).
 */
@Provider
// See the reader: XML plus whatever the deployment registered (#100).
@Produces({ MediaType.APPLICATION_XML, MediaType.WILDCARD })
public class XmiMessageBodyWriter implements MessageBodyWriter<EObject> {

	private final ComponentServiceObjects<ResourceSet> rsObjects;

	public XmiMessageBodyWriter(ComponentServiceObjects<ResourceSet> rsObjects) {
		this.rsObjects = rsObjects;
	}

	@Override
	public boolean isWriteable(Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType) {
		return EObject.class.isAssignableFrom(type)
				&& XmiCodec.canDecode(rsObjects, XmiMessageBodyReader.contentTypeOf(mediaType));
	}

	@Override
	public void writeTo(EObject eo, Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType,
			MultivaluedMap<String, Object> httpHeaders, OutputStream entityStream)
			throws IOException, WebApplicationException {
		XmiCodec.write(entityStream, rsObjects, XmiMessageBodyReader.contentTypeOf(mediaType), List.of(eo));
	}
}
