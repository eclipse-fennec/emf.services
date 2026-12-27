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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.annotation.Annotation;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.xmi.codec.XmiBundle;
import org.junit.jupiter.api.Test;
import org.osgi.framework.ServiceReference;
import org.osgi.service.component.ComponentServiceObjects;

import jakarta.ws.rs.core.MediaType;

/** Several models in one document, in the encoding the contract names. */
class XmiBundleEncodingTest {

	private static final MediaType OTHER = new MediaType("application", "x-other");

	private int savedByTheOther;

	private final ComponentServiceObjects<ResourceSet> rsObjects = new ComponentServiceObjects<>() {

		@Override
		public ResourceSet getService() {
			ResourceSet rs = new ResourceSetImpl();
			rs.getResourceFactoryRegistry().getExtensionToFactoryMap()
					.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());
			rs.getResourceFactoryRegistry().getContentTypeToFactoryMap().put("application/x-other",
					new XMIResourceFactoryImpl() {
						@Override
						public Resource createResource(URI uri) {
							return new XMIResourceImpl(uri) {
								@Override
								public void doSave(OutputStream out, Map<?, ?> options) throws IOException {
									savedByTheOther++;
									super.doSave(out, options);
								}
							};
						}
					});
			rs.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
			return rs;
		}

		@Override
		public void ungetService(ResourceSet service) {
			// nothing to release in a test
		}

		@Override
		public ServiceReference<ResourceSet> getServiceReference() {
			throw new UnsupportedOperationException("not needed for these tests");
		}
	};

	private static ServiceProvider provider(String name) {
		ServiceProvider provider = ServicesFactory.eINSTANCE.createServiceProvider();
		provider.setName(name);
		return provider;
	}

	@Test
	void severalModelsAreWrittenAndReadInAnotherEncoding() throws Exception {
		XmiBundleMessageBodyWriter writer = new XmiBundleMessageBodyWriter(rsObjects);
		XmiBundleMessageBodyReader reader = new XmiBundleMessageBodyReader(rsObjects);
		assertThat(writer.isWriteable(XmiBundle.class, XmiBundle.class, new Annotation[0], OTHER)).isTrue();
		assertThat(reader.isReadable(XmiBundle.class, XmiBundle.class, new Annotation[0], OTHER)).isTrue();

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		writer.writeTo(new XmiBundle(List.of(provider("a"), provider("b"))), XmiBundle.class, XmiBundle.class,
				new Annotation[0], OTHER, null, out);
		List<EObject> read = reader.readFrom(XmiBundle.class, XmiBundle.class, new Annotation[0], OTHER, null,
				new ByteArrayInputStream(out.toByteArray())).roots();

		assertThat(savedByTheOther).isEqualTo(1);
		assertThat(read).extracting(root -> ((ServiceProvider) root).getName()).containsExactly("a", "b");
	}

	@Test
	void anEncodingNobodyWritesIsRefused() {
		XmiBundleMessageBodyWriter writer = new XmiBundleMessageBodyWriter(rsObjects);

		assertThat(writer.isWriteable(XmiBundle.class, XmiBundle.class, new Annotation[0],
				MediaType.TEXT_PLAIN_TYPE)).isFalse();
		assertThat(writer.isWriteable(XmiBundle.class, XmiBundle.class, new Annotation[0],
				MediaType.APPLICATION_XML_TYPE)).isTrue();
	}
}
