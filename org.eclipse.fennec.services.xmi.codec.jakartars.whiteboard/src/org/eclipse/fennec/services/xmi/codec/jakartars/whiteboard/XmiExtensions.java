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
package org.eclipse.fennec.services.xmi.codec.jakartars.whiteboard;

import java.util.ArrayList;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.List;

import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiBundleMessageBodyReader;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiBundleMessageBodyWriter;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiListMessageBodyWriter;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiMessageBodyReader;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiMessageBodyWriter;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.jakartars.whiteboard.JakartarsWhiteboardConstants;
import org.osgi.service.jakartars.whiteboard.annotations.RequireJakartarsWhiteboard;

import jakarta.ws.rs.ext.MessageBodyReader;
import jakarta.ws.rs.ext.MessageBodyWriter;

/**
 * Registers the XMI providers as Jakarta REST whiteboard extensions
 * (#381), for resources the whiteboard serves directly. The providers
 * themselves are plain classes, so that a node that only calls needs no
 * whiteboard; this component is the one place that says it wants one.
 * <p>
 * It registers the provider instances rather than being them: the
 * whiteboard then sees the very classes the applications use in
 * {@code getSingletons}, as it did before the split.
 */
@Component
@RequireJakartarsWhiteboard
public final class XmiExtensions {

	private final List<ServiceRegistration<?>> registrations = new ArrayList<>();

	@Activate
	public XmiExtensions(BundleContext context,
			@Reference(target = "(emf.name=services)") ComponentServiceObjects<ResourceSet> rsObjects) {
		register(context, MessageBodyReader.class, new XmiBundleMessageBodyReader(rsObjects), "ddsr-xmi-bundle-reader");
		register(context, MessageBodyWriter.class, new XmiBundleMessageBodyWriter(rsObjects), "ddsr-xmi-bundle-writer");
		register(context, MessageBodyReader.class, new XmiMessageBodyReader(rsObjects), "ddsr-xmi-reader");
		register(context, MessageBodyWriter.class, new XmiMessageBodyWriter(rsObjects), "ddsr-xmi-writer");
		register(context, MessageBodyWriter.class, new XmiListMessageBodyWriter(rsObjects), "ddsr-xmi-list-writer");
	}

	private <T> void register(BundleContext context, Class<T> type, T provider, String name) {
		Dictionary<String, Object> properties = new Hashtable<>();
		properties.put(JakartarsWhiteboardConstants.JAKARTA_RS_EXTENSION, Boolean.TRUE);
		properties.put(JakartarsWhiteboardConstants.JAKARTA_RS_NAME, name);
		registrations.add(context.registerService(type, provider, properties));
	}

	@Deactivate
	void deactivate() {
		for (ServiceRegistration<?> registration : registrations) {
			try {
				registration.unregister();
			} catch (IllegalStateException alreadyGone) {
				// the framework is stopping
			}
		}
		registrations.clear();
	}
}
