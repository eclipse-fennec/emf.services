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

package org.eclipse.fennec.services.rsa.topology;

import java.util.List;
import java.util.Set;

import org.eclipse.fennec.services.rsa.spi.OsgiProperties;
import org.eclipse.fennec.services.rsa.upkeep.Attempts;
import org.eclipse.fennec.services.rsa.upkeep.Upkeep;
import org.osgi.service.remoteserviceadmin.EndpointDescription;
import org.osgi.service.remoteserviceadmin.ImportRegistration;
import org.osgi.service.remoteserviceadmin.RemoteServiceAdmin;

/**
 * One import per endpoint, by whichever admin takes it.
 *
 * <p>An endpoint nobody can take waits for the next admin: the one that
 * speaks its configuration type is a component like any other and may still
 * be bringing its transports up. An import goes with the admin that made it,
 * so when that one leaves, the endpoint is offered to the others.
 */
final class Imports {

	/** Whose import it is matters as much as the import: it ends with the admin. */
	private record Import(RemoteServiceAdmin admin, ImportRegistration registration) {
	}

	private final List<RemoteServiceAdmin> admins;

	private final Upkeep<EndpointDescription, Import> upkeep;

	/** @param admins the admins there are, kept current by whoever calls {@link #adminsChanged()} */
	Imports(List<RemoteServiceAdmin> admins, Attempts.Pace pace) {
		this.admins = admins;
		this.upkeep = new Upkeep<>(new Importing(), pace);
	}

	/** This endpoint exists, described like this from now on. */
	void want(EndpointDescription endpoint) {
		upkeep.want(endpoint.getId(), endpoint);
	}

	/** This endpoint is gone. */
	void drop(String endpointId) {
		upkeep.drop(endpointId);
	}

	void adminsChanged() {
		upkeep.reconsider();
	}

	/** The endpoints that are imported right now. */
	Set<String> imported() {
		return upkeep.held();
	}

	void close() {
		upkeep.close();
	}

	private final class Importing implements Upkeep.Work<EndpointDescription, Import> {

		@Override
		public Import open(String id, EndpointDescription endpoint) throws Exception {
			for (RemoteServiceAdmin admin : admins) {
				// Whoever speaks this endpoint's configuration type takes
				// it; the others answer null, which is the specification's
				// way of saying "ask someone else".
				ImportRegistration registration = admin.importService(endpoint);
				if (registration == null) {
					continue;
				}
				Throwable failure = registration.getException();
				if (failure == null) {
					return new Import(admin, registration);
				}
				registration.close();
				if (failure instanceof Exception exception) {
					throw exception;
				}
				throw new IllegalStateException(failure);
			}
			return null;
		}

		@Override
		public boolean update(String id, Import held, EndpointDescription endpoint) {
			return held.registration().update(endpoint);
		}

		@Override
		public void close(String id, Import held) {
			held.registration().close();
		}

		@Override
		public boolean stands(Import held) {
			return admins.contains(held.admin());
		}

		@Override
		public boolean same(EndpointDescription one, EndpointDescription other) {
			// Two descriptions of one endpoint are equal by its id alone.
			return OsgiProperties.same(one.getProperties(), other.getProperties());
		}

		@Override
		public String describe(String id) {
			return "importing " + id;
		}
	}
}
