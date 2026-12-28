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

import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;

/**
 * Which service implements a contract that is served from a configuration.
 *
 * <p>By filter rather than by a typed reference on purpose: an
 * implementation registers under whatever interface it has, and a generic
 * transport must not require it to be one its bundle knows.
 */
public final class ServiceBehind {

	/** On the services of a distribution itself, whatever it serves over. */
	private static final String DISTRIBUTION = "ddsr.distribution";

	private ServiceBehind() {
	}

	/**
	 * The service to call now, or {@code null} when nothing implements the
	 * contract.
	 *
	 * @param self the {@code component.id} of whoever serves
	 * @throws IllegalStateException for a filter that is none
	 */
	@SuppressWarnings("unchecked")
	public static ServiceReference<Object> find(BundleContext context, String filter, Object self) {
		try {
			return (ServiceReference<Object>) preferred(context.getServiceReferences((String) null, filter), self);
		} catch (InvalidSyntaxException malformed) {
			throw noFilter(filter, malformed);
		}
	}

	/** What to say of a filter that is none. */
	public static IllegalStateException noFilter(String filter, InvalidSyntaxException malformed) {
		return new IllegalStateException("service filter is not a filter: " + filter, malformed);
	}

	/**
	 * The candidate the framework prefers — the highest
	 * {@code service.ranking}, the oldest among equals — that is an
	 * implementation.
	 *
	 * <p>Declarative Services propagates configuration properties onto the
	 * service it registers, so a configuration that names the contract makes
	 * a distribution match the very filter it looks for an implementation by.
	 * Left alone it would find itself, or another transport of the same
	 * contract, and try to invoke the contract's operations on that — which
	 * fails with a message about a missing method and tells nobody what
	 * actually went wrong.
	 */
	static ServiceReference<?> preferred(ServiceReference<?>[] candidates, Object self) {
		ServiceReference<?> chosen = null;
		for (ServiceReference<?> candidate : candidates == null ? new ServiceReference<?>[0] : candidates) {
			if (candidate.getProperty(DISTRIBUTION) != null
					|| self != null && self.equals(candidate.getProperty("component.id"))) {
				continue;
			}
			// getServiceReferences promises no order.
			if (chosen == null || candidate.compareTo(chosen) > 0) {
				chosen = candidate;
			}
		}
		return chosen;
	}
}
