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

package org.eclipse.fennec.services.xmi.codec;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.xmi.XMLResource;

/**
 * Reads an Ecore somebody else wrote: what a provider hands to the
 * broker, and what a consumer gets from it.
 *
 * <p>The document is read with the guards of one from the wire, into a
 * {@link ConfinedResourceSet}, so that nothing it refers to is ever
 * fetched. A Java class it names is loaded only if it is an ordinary
 * value type (see {@link OutsideTypes}).
 */
public final class EcoreDocuments {

	private EcoreDocuments() {
	}

	/**
	 * The one package a document defines.
	 *
	 * @param uri       what the resource is called in the set; references
	 *                  between packages meet by it
	 * @param resources the set the package is read into
	 * @throws IllegalArgumentException when the document is not readable, is
	 *                                  refused, or defines no package with an
	 *                                  nsURI; the set is then as it was
	 */
	public static EPackage read(byte[] ecore, URI uri, ConfinedResourceSet resources) {
		if (ecore == null || ecore.length == 0) {
			throw new IllegalArgumentException("an empty document defines no package");
		}
		GuardedResource resource = new GuardedResource(uri, GuardedResource.MAX_DEPTH);
		resource.setEncoding("UTF-8");
		resource.getDefaultSaveOptions().put(XMLResource.OPTION_USE_ENCODED_ATTRIBUTE_STYLE, Boolean.TRUE);
		resources.getResources().add(resource);
		boolean read = false;
		try {
			resource.loadGuarded(new ByteArrayInputStream(ecore));
			EPackage ePackage = packageOf(resource);
			read = true;
			return ePackage;
		} catch (IOException unreadable) {
			throw new IllegalArgumentException("not an Ecore document: " + unreadable.getMessage(), unreadable);
		} finally {
			if (!read) {
				resources.getResources().remove(resource);
			}
		}
	}

	private static EPackage packageOf(GuardedResource resource) {
		EObject root = resource.getContents().isEmpty() ? null : resource.getContents().get(0);
		if (!(root instanceof EPackage ePackage)) {
			throw new IllegalArgumentException("the document defines no package");
		}
		if (ePackage.getNsURI() == null || ePackage.getNsURI().isBlank()) {
			throw new IllegalArgumentException("the package " + ePackage.getName() + " names no nsURI");
		}
		return ePackage;
	}
}
