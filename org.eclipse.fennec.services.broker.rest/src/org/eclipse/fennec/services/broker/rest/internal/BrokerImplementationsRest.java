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
package org.eclipse.fennec.services.broker.rest.internal;

import java.util.function.Function;

import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.broker.core.BrokerImplementations;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;

/**
 * The implementations contract, as a service the generic distribution can
 * serve.
 *
 * <p>In process the broker takes a provider and one of its
 * implementations. On the wire the provider document is all there is, so
 * which implementation is meant is a rule about the document: it carries
 * exactly one. The contract describes the second, like
 * {@link BrokerLookupRest} for lookups.
 */
@Component(service = BrokerImplementationsRest.class, property = "ddsr.contract=BrokerImplementations")
public class BrokerImplementationsRest {

	@Reference
	BrokerImplementations broker;

	/**
	 * @param heartbeatIntervalSeconds how often the provider will report in,
	 *            supervised from now on; {@code null} or 0 for one that does
	 *            not say, and is supervised from its first heartbeat
	 */
	public Diagnostic publishImplementation(ServiceProvider provider, Integer heartbeatIntervalSeconds) {
		return withImplementation(provider, implementation -> broker.publishImplementation(provider, implementation,
				heartbeatIntervalSeconds == null ? 0 : heartbeatIntervalSeconds));
	}

	public Diagnostic modifyImplementation(ServiceProvider provider) {
		return withImplementation(provider, implementation -> broker.modifyImplementation(provider, implementation));
	}

	public Diagnostic withdrawImplementation(ServiceProvider provider) {
		return withImplementation(provider, implementation -> broker.withdrawImplementation(provider, implementation));
	}

	/**
	 * Refused as a Diagnostic rather than thrown: the caller sent
	 * something this broker will not act on, and that is an answer, not
	 * an accident. No contract declares a code for it, so it travels as
	 * the transport's word for "not a request I can carry out".
	 */
	private static Diagnostic withImplementation(ServiceProvider provider,
			Function<ServiceImplementation, Diagnostic> call) {
		if (provider == null || provider.getImplementations().size() != 1) {
			return DdsrDiagnostics.error(DdsrDiagnostics.CODE_MALFORMED_REQUEST,
					"the broker takes exactly one implementation per call, got "
							+ (provider == null ? "no provider" : provider.getImplementations().size()));
		}
		return call.apply(provider.getImplementations().get(0));
	}
}
