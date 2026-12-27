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

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.impl.EPackageRegistryImpl;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.XMIResource;
import org.eclipse.emf.ecore.xmi.XMLResource;

/**
 * A resource set for models that hold references somebody else wrote.
 *
 * <p>It opens only the files it was made for. A reference to anything
 * else is resolved when a registered package or a resource already in the
 * set answers it, and otherwise stays the unresolved reference it is:
 * nothing is fetched, nothing is thrown, and no resource is left behind
 * for it. An ordinary resource set opens whatever a reference names, at
 * the moment somebody happens to look at it.
 *
 * <p>Its XMI resources read with the same guards as a document from the
 * wire.
 */
public final class ConfinedResourceSet extends ResourceSetImpl {

	/**
	 * A stored document holds documents that came over the wire, so it may
	 * nest deeper than one of them.
	 */
	private static final int MAX_DEPTH = 2 * GuardedResource.MAX_DEPTH;

	private final Set<URI> own;

	/** @param own the files that may be opened by their URI */
	public ConfinedResourceSet(URI... own) {
		this.own = Arrays.stream(own).collect(Collectors.toUnmodifiableSet());
		setPackageRegistry(new EPackageRegistryImpl(EPackage.Registry.INSTANCE));
		getResourceFactoryRegistry().getExtensionToFactoryMap().put(Resource.Factory.Registry.DEFAULT_EXTENSION,
				(Resource.Factory) ConfinedResourceSet::guarded);
	}

	private static XMIResource guarded(URI uri) {
		XMIResource resource = new GuardedResource(uri, MAX_DEPTH);
		resource.getDefaultLoadOptions().put(XMLResource.OPTION_PARSER_FEATURES, WireParsers.FEATURES);
		resource.getDefaultLoadOptions().put(XMLResource.OPTION_USE_PARSER_POOL, WireParsers.unshared());
		return resource;
	}

	@Override
	public Resource getResource(URI uri, boolean loadOnDemand) {
		return super.getResource(uri, loadOnDemand && own.contains(uri));
	}
}
