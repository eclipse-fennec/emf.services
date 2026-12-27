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

package org.eclipse.fennec.services.rsa.registry.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.fennec.emf.osgi.eobject.registry.EObjectRegistry;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Which contract an interface is exported with. */
class ServiceModelsComponentTest {

	/** An interface somewhere. */
	public static final class First {
		public interface Greeter {
			String greet(String name);
		}
	}

	/** Another one that is called the same. */
	public static final class Second {
		public interface Greeter {
			long count();
		}
	}

	private final Map<String, EObject> brought = new HashMap<>();

	private final ServiceModelsComponent models = new ServiceModelsComponent();

	@BeforeEach
	void start() throws ReflectiveOperationException {
		ClassLoader loader = getClass().getClassLoader();
		Field contracts = ServiceModelsComponent.class.getDeclaredField("contracts");
		contracts.setAccessible(true);
		contracts.set(models, Proxy.newProxyInstance(loader, new Class<?>[] { EObjectRegistry.class },
				(proxy, method, arguments) -> "get".equals(method.getName())
						? Optional.ofNullable(brought.get(arguments[0]))
						: null));
		models.activate(null, (ServiceModelsComponent.Config) Proxy.newProxyInstance(loader,
				new Class<?>[] { ServiceModelsComponent.Config.class },
				(proxy, method, arguments) -> "default_version".equals(method.getName()) ? "1.0.0" : "local"));
	}

	private ServiceInterface bring(String operation) {
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		contract.setName("Greeter");
		ServiceOperation offered = ServicesFactory.eINSTANCE.createServiceOperation();
		offered.setName(operation);
		contract.getOperations().add(offered);
		brought.put("Greeter", contract);
		return contract;
	}

	@Test
	@DisplayName("two interfaces of one simple name are two contracts")
	void theSimpleNameIsNotTheContract() {
		models.contractFor(First.Greeter.class, Map.of());

		assertThat(models.contractFor(Second.Greeter.class, Map.of()).getOperations())
				.extracting(ServiceOperation::getName).containsExactly("count");
	}

	@Test
	@DisplayName("a contract a bundle brings is taken for the interface it describes, not for a namesake")
	void aBroughtContractMustFit() {
		ServiceInterface contract = bring("greet");

		assertThat(models.contractFor(First.Greeter.class, Map.of())).isSameAs(contract);
		assertThat(models.contractFor(Second.Greeter.class, Map.of())).isNotSameAs(contract);
	}

	@Test
	@DisplayName("a contract the service names is taken as it is")
	void aStatedContractIsTaken() {
		ServiceInterface contract = bring("hail");

		assertThat(models.contractFor(First.Greeter.class, Map.of("ddsr.contract", "Greeter"))).isSameAs(contract);
	}
}
