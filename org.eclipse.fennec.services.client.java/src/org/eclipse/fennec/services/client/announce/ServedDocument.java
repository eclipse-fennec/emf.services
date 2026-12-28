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

import java.net.URL;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;

/**
 * The document a contract is served from: a ServiceProvider whose first
 * implementation is served, and the contract it references. The model stays
 * where the provider keeps it, in a bundle or — for a contract made at
 * runtime (#301) — wherever a URL points.
 */
public final class ServedDocument {

	private ServedDocument() {
	}

	/**
	 * Reads it from where a configuration says: {@code model.url}, or
	 * {@code model.bundle} and {@code model.entry}.
	 *
	 * @param resourceSet to be kept as long as the implementation is used
	 * @throws IllegalStateException when it is said twice or not at all, or
	 *                               when there is nothing in that place
	 */
	public static ServiceImplementation read(BundleContext context, String modelBundle, String modelEntry,
			String modelUrl, ResourceSet resourceSet) {
		boolean fromUrl = modelUrl != null && !modelUrl.isBlank();
		boolean fromBundle = modelBundle != null && !modelBundle.isBlank();
		if (fromUrl == fromBundle) {
			throw new IllegalStateException("say where the document is: model.url, or model.bundle and model.entry — "
					+ (fromUrl ? "not both" : "neither is set"));
		}
		String place = fromUrl ? modelUrl.strip() : entryOf(context, modelBundle, modelEntry);
		Resource document = resourceSet.getResource(URI.createURI(place), true);
		return ((ServiceProvider) document.getContents().get(0)).getImplementations().get(0);
	}

	private static String entryOf(BundleContext context, String modelBundle, String modelEntry) {
		for (Bundle candidate : context.getBundles()) {
			if (modelBundle.equals(candidate.getSymbolicName())) {
				URL entry = candidate.getEntry(modelEntry);
				if (entry == null) {
					throw new IllegalStateException(modelBundle + " carries no entry " + modelEntry);
				}
				return entry.toString();
			}
		}
		throw new IllegalStateException("no bundle " + modelBundle + " to read the model from");
	}
}
