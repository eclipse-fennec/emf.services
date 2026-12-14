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

package org.eclipse.fennec.services.invocation;

import java.util.UUID;

import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.StringProperty;

/**
 * A service this framework serves, as a consumer in the same framework
 * may call it: directly, without a transport (#340).
 *
 * <p>Whoever serves an implementation — the RSA admin, the generic REST or
 * messaging distribution — gives it a key of its own ({@link #newKey()}),
 * stamps it on the implementation it announces ({@link #stamp}) and
 * registers one of these under the same key as service property
 * {@link #PROPERTY}. A consumer finds the key on the implementation a
 * lookup hands it, and a {@code LocalEndpoint} with that key in its own
 * framework means the implementation is served right here.
 *
 * <p>The key is random per export: a match means this framework and this
 * export, never another node that happens to serve the same contract.
 *
 * <p>Registered for as long as the implementation is served, and taken
 * away before the service object is given back.
 */
public interface LocalEndpoint {

	/** The key, as service property of the endpoint and as property of the implementation. */
	String PROPERTY = "fennec.local";

	/**
	 * Makes {@code call} with the object that implements the contract,
	 * held by whoever serves it for the length of the call — one instance
	 * per call where the service is prototype-scoped, as a transport's
	 * dispatcher would get it.
	 *
	 * @throws IllegalStateException when no implementation is there to be
	 *         called right now
	 * @throws ReflectiveOperationException what {@code call} throws: a
	 *         failure of the service arrives as
	 *         {@link java.lang.reflect.InvocationTargetException}
	 */
	Object call(ServiceCall call) throws ReflectiveOperationException;

	/**
	 * One call on the service object, made the way the generic dispatchers
	 * make it: an {@link OperationHandler} by name, anything else through
	 * {@link ServiceMethods}.
	 */
	@FunctionalInterface
	interface ServiceCall {

		Object on(Object service) throws ReflectiveOperationException;
	}

	/** A fresh key for one export. */
	static String newKey() {
		return UUID.randomUUID().toString();
	}

	/** Writes {@code key} onto the implementation, replacing an earlier one. */
	static void stamp(ServiceImplementation implementation, String key) {
		implementation.getProperties().removeIf(property -> PROPERTY.equals(property.getName()));
		StringProperty stamped = ServicesFactory.eINSTANCE.createStringProperty();
		stamped.setName(PROPERTY);
		stamped.setValue(key);
		implementation.getProperties().add(stamped);
	}

	/** The key an implementation carries, or {@code null}. */
	static String keyOf(ServiceImplementation implementation) {
		if (implementation == null) {
			return null;
		}
		for (Property property : implementation.getProperties()) {
			if (PROPERTY.equals(property.getName()) && property instanceof StringProperty stamped) {
				return stamped.getValue();
			}
		}
		return null;
	}
}
