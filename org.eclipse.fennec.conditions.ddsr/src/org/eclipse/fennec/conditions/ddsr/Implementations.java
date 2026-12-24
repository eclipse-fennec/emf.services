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

package org.eclipse.fennec.conditions.ddsr;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;

/** What a filter and an expression see of an implementation. */
final class Implementations {

	static final String PROVIDER_NAME = "ddsr.provider.name";

	static final String IMPLEMENTATION_NAME = "ddsr.implementation.name";

	private Implementations() {
	}

	/** Its properties, and who provides it — the names a tag rule uses too. */
	static Map<String, Object> propertiesOf(ServiceImplementation implementation) {
		Map<String, Object> properties = new LinkedHashMap<>();
		if (implementation.eContainer() instanceof ServiceProvider provider && provider.getName() != null) {
			properties.put(PROVIDER_NAME, provider.getName());
		}
		if (implementation.getName() != null) {
			properties.put(IMPLEMENTATION_NAME, implementation.getName());
		}
		for (Property property : List.copyOf(implementation.getProperties())) {
			EStructuralFeature feature = property.eClass().getEStructuralFeature("value");
			Object value = feature == null ? null : property.eGet(feature);
			if (property.getName() != null && value != null) {
				properties.put(property.getName(), value);
			}
		}
		return properties;
	}

	static boolean offers(ServiceImplementation implementation, String contract) {
		return implementation.getServiceInterfaces().stream()
				.anyMatch(served -> contract.equals(served.getName()));
	}
}
