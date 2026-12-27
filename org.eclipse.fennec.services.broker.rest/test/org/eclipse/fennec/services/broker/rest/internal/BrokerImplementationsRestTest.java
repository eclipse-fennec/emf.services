/**
 * Copyright (c) 2026 Data In Motion and others.
 * All rights reserved.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Data In Motion - initial API and implementation
 */
package org.eclipse.fennec.services.broker.rest.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.fennec.services.broker.rest.internal.RestTestSupport.payment;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.broker.core.BrokerImplementations;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.eclipse.fennec.services.invocation.ServiceMethods;
import org.eclipse.fennec.services.xmi.codec.XmiCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The implementations contract's REST face: what its document says is what this object takes. */
class BrokerImplementationsRestTest {

	private final List<Object> asked = new ArrayList<>();

	private final BrokerImplementationsRest service = new BrokerImplementationsRest();

	@BeforeEach
	void setUp() {
		service.broker = (BrokerImplementations) Proxy.newProxyInstance(getClass().getClassLoader(),
				new Class<?>[] { BrokerImplementations.class }, (proxy, method, args) -> {
					asked.add(method.getName());
					Collections.addAll(asked, args);
					return ServicesFactory.eINSTANCE.createDiagnostic();
				});
	}

	@Test
	@DisplayName("every operation of the document is found with the arguments it names")
	void theDocumentFitsTheService() throws IOException, NoSuchMethodException {
		ServiceInterface contract;
		try (InputStream in = Files.newInputStream(Path.of("resources", "broker-implementations-api.xmi"))) {
			contract = (ServiceInterface) XmiCodec.readBundle(in, new RestTestSupport.ResourceSets()).roots().get(1);
		}
		for (ServiceOperation operation : contract.getOperations()) {
			Method method = ServiceMethods.require(service, operation.getName(), operation.getParameters().size());
			assertThat(method.getParameterTypes()[0]).as(operation.getName()).isEqualTo(ServiceProvider.class);
		}
	}

	@Test
	void theIntervalReachesTheBrokerAndMayBeAbsent() {
		ServiceProvider provider = RestTestSupport.provider("payments", payment());

		service.publishImplementation(provider, 30);
		service.publishImplementation(provider, null);

		assertThat(asked).containsExactly(
				"publishImplementation", provider, provider.getImplementations().get(0), 30,
				"publishImplementation", provider, provider.getImplementations().get(0), 0);
	}

	@Test
	void aDocumentWithoutExactlyOneImplementationIsRefused() {
		ServiceProvider empty = ServicesFactory.eINSTANCE.createServiceProvider();

		for (Diagnostic refused : List.of(service.publishImplementation(null, 30),
				service.publishImplementation(empty, 30), service.modifyImplementation(empty),
				service.withdrawImplementation(empty))) {
			assertThat(refused.getCode()).isEqualTo(DdsrDiagnostics.CODE_MALFORMED_REQUEST);
		}
		assertThat(asked).isEmpty();
	}
}
