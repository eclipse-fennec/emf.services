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

package org.eclipse.fennec.services.provider.rest;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;

import org.eclipse.fennec.services.ServicesFactory;
import org.junit.jupiter.api.Test;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.jakartars.runtime.JakartarsServiceRuntime;
import org.osgi.service.jakartars.runtime.dto.ApplicationDTO;
import org.osgi.service.jakartars.runtime.dto.FailedApplicationDTO;
import org.osgi.service.jakartars.runtime.dto.RuntimeDTO;

import jakarta.ws.rs.core.Application;

/** Served means that this very application is, not one of the same name. */
class RestDistributionComponentTest {

	@Test
	@SuppressWarnings("unchecked")
	void aRefusedApplicationIsNotServedBecauseAnotherHasItsName() throws Exception {
		ServiceReference<Application> reference = mock(ServiceReference.class);
		when(reference.getProperty(Constants.SERVICE_ID)).thenReturn(2L);
		ServiceRegistration<Application> registration = mock(ServiceRegistration.class);
		when(registration.getReference()).thenReturn(reference);
		BundleContext context = mock(BundleContext.class);
		when(context.registerService(any(Class.class), any(Application.class), any())).thenReturn(registration);
		ApplicationDTO other = new ApplicationDTO();
		other.name = "shop:Payment";
		other.serviceId = 1;
		FailedApplicationDTO refused = new FailedApplicationDTO();
		refused.name = "shop:Payment";
		refused.serviceId = 2;
		RuntimeDTO dto = new RuntimeDTO();
		dto.applicationDTOs = new ApplicationDTO[] { other };
		dto.failedApplicationDTOs = new FailedApplicationDTO[] { refused };
		JakartarsServiceRuntime runtime = mock(JakartarsServiceRuntime.class);
		when(runtime.getRuntimeDTO()).thenReturn(dto);
		RestDistributionComponent distribution = new RestDistributionComponent();
		distribution.activate(context);
		Field field = RestDistributionComponent.class.getDeclaredField("runtime");
		field.setAccessible(true);
		field.set(distribution, runtime);

		assertThatIllegalStateException().isThrownBy(
				() -> distribution.serve(ServicesFactory.eINSTANCE.createRestFlavor(), new Object(), "shop:Payment"))
				.withMessageContaining("refused the application shop:Payment");
		verify(registration).unregister();
	}
}
