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
import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;

import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.xmi.codec.XmiBundle;
import org.eclipse.fennec.services.xmi.codec.WireBody;
import org.eclipse.fennec.services.xmi.codec.XmiCodec;
import org.eclipse.fennec.services.xmi.codec.XmiCodecException;
import org.osgi.service.component.ComponentServiceObjects;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.ext.MessageBodyReader;
import jakarta.ws.rs.ext.Provider;

/**
 * Multi-root counterpart to {@link XmiMessageBodyReader}. Lets a
 * client deserialise a response that contains multiple top-level
 * EObjects (envelope + sibling roots) into an {@link XmiBundle}.
 */
@Provider
@Consumes({ MediaType.APPLICATION_XML, MediaType.WILDCARD })
public class XmiBundleMessageBodyReader implements MessageBodyReader<XmiBundle> {

	private final ComponentServiceObjects<ResourceSet> rsObjects;

	private final long maxBytes;

	public XmiBundleMessageBodyReader(ComponentServiceObjects<ResourceSet> rsObjects) {
		this(rsObjects, 0);
	}

	/** @param maxBytes the largest document read; not positive is the default ({@link WireBody#MAX_BYTES}) */
	public XmiBundleMessageBodyReader(ComponentServiceObjects<ResourceSet> rsObjects, long maxBytes) {
		this.rsObjects = rsObjects;
		this.maxBytes = maxBytes;
	}

	@Override
	public boolean isReadable(Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType) {
		return XmiBundle.class.isAssignableFrom(type)
				&& XmiCodec.canDecode(rsObjects, XmiMessageBodyReader.contentTypeOf(mediaType));
	}

	@Override
	public XmiBundle readFrom(Class<XmiBundle> type, Type genericType, Annotation[] annotations, MediaType mediaType,
			MultivaluedMap<String, String> httpHeaders, InputStream entityStream)
			throws IOException, WebApplicationException {
		try {
			return XmiCodec.readBundle(entityStream, rsObjects, XmiMessageBodyReader.contentTypeOf(mediaType),
					maxBytes);
		} catch (XmiCodecException refusal) {
			throw XmiHttpErrors.toHttp(refusal);
		}
	}
}
