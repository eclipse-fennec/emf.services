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

package org.eclipse.fennec.services.rsa.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.emf.common.util.URI;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.broker.core.ContractAddressing;
import org.eclipse.fennec.services.client.DdsrClient;
import org.eclipse.fennec.services.client.DdsrConsumer;
import org.eclipse.fennec.services.client.DdsrProvider;
import org.eclipse.fennec.services.client.Registration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * How an announcement names the contract it offers (#338).
 *
 * <p>After an interface changed, the broker holds the old and the new
 * contract under one name. An announcement that named its contract by
 * name alone was refused as ambiguous (203), and the service stayed
 * unexported until the broker's state was thrown away.
 */
class AnnouncementsTest {

	@Test
	@DisplayName("the contract is parked under its catalog URL with its sd1 fingerprint")
	void theContractIsNamedByItsFingerprint() {
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		contract.setName("AppStore");
		contract.setVersion("1.0.0");
		ServiceOperation configure = ServicesFactory.eINSTANCE.createServiceOperation();
		configure.setName("configure");
		contract.getOperations().add(configure);
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		implementation.setName("portal");
		implementation.setVersion("1.0.0");
		implementation.getServiceInterfaces().add(contract);

		AtomicReference<ServiceImplementation> published = new AtomicReference<>();
		Announcements.publish(client(published), new FreshResourceSets(), "http://broker/ddsr/rest/", contract,
				implementation, "portal");

		ServiceInterface named = published.get().getServiceInterfaces().get(0);
		URI where = named.eResource().getURI();
		assertThat(where.trimQuery()).hasToString("http://broker/ddsr/rest/catalog/AppStore");
		assertThat(URI.decode(where.query())).isEqualTo("fingerprint=" + ContractAddressing.fingerprint(contract));
	}

	private static DdsrClient client(AtomicReference<ServiceImplementation> published) {
		DdsrProvider provider = (self, implementation) -> {
			published.set(implementation);
			return new Registration() {
				@Override
				public ServiceReference reference() {
					return null;
				}

				@Override
				public ServiceImplementation implementation() {
					return implementation;
				}

				@Override
				public Diagnostic diagnostic() {
					return null;
				}

				@Override
				public Diagnostic withdraw() {
					return null;
				}

				@Override
				public Diagnostic update() {
					return null;
				}
			};
		};
		return new DdsrClient() {
			@Override
			public DdsrProvider provider() {
				return provider;
			}

			@Override
			public DdsrConsumer consumer() {
				throw new UnsupportedOperationException();
			}

			@Override
			public void close() {
			}
		};
	}
}
