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

import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.fennec.services.ServicesPackage;
import org.osgi.framework.ServiceReference;
import org.osgi.service.component.ComponentServiceObjects;

/** Stands in for the prototype ResourceSet of emf.osgi: a new one per document. */
final class WireSets implements ComponentServiceObjects<ResourceSet> {

	@Override
	public ResourceSet getService() {
		ResourceSet resources = new ResourceSetImpl();
		resources.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
		return resources;
	}

	@Override
	public void ungetService(ResourceSet service) {
		// nothing pooled
	}

	@Override
	public ServiceReference<ResourceSet> getServiceReference() {
		throw new UnsupportedOperationException("not needed for these tests");
	}
}
