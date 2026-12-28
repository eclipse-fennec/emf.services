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

package org.eclipse.fennec.services.client.announce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.MalformedURLException;
import java.net.URL;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServicesFactory;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;

/** Where the document of a served contract is read from, and what is said when it is nowhere. */
class ServedDocumentTest {

	private final BundleContext context = mock(BundleContext.class);

	private final ResourceSet resourceSet = mock(ResourceSet.class);

	private final ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();

	private void documentAt(String place) {
		ServiceProvider provider = ServicesFactory.eINSTANCE.createServiceProvider();
		provider.getImplementations().add(implementation);
		Resource document = new ResourceImpl();
		document.getContents().add(provider);
		when(resourceSet.getResource(eq(URI.createURI(place)), anyBoolean()))
				.thenReturn(document);
	}

	private void bundles(String... names) {
		Bundle[] bundles = new Bundle[names.length];
		for (int i = 0; i < names.length; i++) {
			bundles[i] = mock(Bundle.class);
			when(bundles[i].getSymbolicName()).thenReturn(names[i]);
		}
		when(context.getBundles()).thenReturn(bundles);
	}

	@Test
	@SuppressWarnings("deprecation")
	void aBundleCarriesIt() throws MalformedURLException {
		// A bundle without a symbolic name is an old one, and no reason to fail.
		bundles(null, "example");
		when(context.getBundles()[1].getEntry("model/a.xmi")).thenReturn(new URL("file:/bundle/model/a.xmi"));
		documentAt("file:/bundle/model/a.xmi");

		assertThat(ServedDocument.read(context, "example", "model/a.xmi", "", resourceSet)).isSameAs(implementation);
	}

	@Test
	void aUrlPointsAtIt() {
		documentAt("file:/var/lib/a.xmi");

		assertThat(ServedDocument.read(context, "", "", " file:/var/lib/a.xmi ", resourceSet))
				.isSameAs(implementation);
	}

	@Test
	void aPlaceIsSaidOnceAndHasToBeThere() {
		bundles("example");
		when(resourceSet.getResource(any(), anyBoolean())).thenReturn(null);

		assertThatIllegalStateException().isThrownBy(() -> ServedDocument.read(context, "example", "a", "file:/a",
				resourceSet)).withMessageContaining("not both");
		assertThatIllegalStateException().isThrownBy(() -> ServedDocument.read(context, null, "", null, resourceSet))
				.withMessageContaining("neither is set");
		assertThatIllegalStateException().isThrownBy(() -> ServedDocument.read(context, "other", "a", "", resourceSet))
				.withMessageContaining("no bundle other");
		assertThatIllegalStateException()
				.isThrownBy(() -> ServedDocument.read(context, "example", "a", "", resourceSet))
				.withMessageContaining("carries no entry a");
	}
}
