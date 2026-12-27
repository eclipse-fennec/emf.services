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
package org.eclipse.fennec.services.provider.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;

/** The service behind a contract is taken once and given back once. */
@SuppressWarnings("unchecked")
class ServedImplementationTest {

	private static final String FILTER = "(ddsr.contract=Payment)";

	private final BundleContext context = mock(BundleContext.class);

	private final AtomicInteger changes = new AtomicInteger();

	private ServedImplementation behind;

	private ServiceListener listener;

	@BeforeEach
	void serve() throws Exception {
		behind = new ServedImplementation(context, FILTER, 7L, changes::incrementAndGet);
		ArgumentCaptor<ServiceListener> captured = ArgumentCaptor.forClass(ServiceListener.class);
		verify(context).addServiceListener(captured.capture(), eq(FILTER));
		listener = captured.getValue();
	}

	private record Offered(ServiceReference<Object> reference, ServiceObjects<Object> objects, Object service) {
	}

	private Offered offered() {
		ServiceReference<Object> reference = mock(ServiceReference.class);
		when(reference.getBundle()).thenReturn(mock(Bundle.class));
		ServiceObjects<Object> objects = mock(ServiceObjects.class);
		Object service = new Object();
		when(objects.getService()).thenReturn(service);
		when(context.getServiceObjects(reference)).thenReturn(objects);
		return new Offered(reference, objects, service);
	}

	private void there(Offered... all) throws Exception {
		ServiceReference<?>[] references = new ServiceReference<?>[all.length];
		for (int i = 0; i < all.length; i++) {
			references[i] = all[i].reference();
		}
		when(context.getServiceReferences((String) eq(null), eq(FILTER))).thenReturn(references);
		listener.serviceChanged(new ServiceEvent(ServiceEvent.REGISTERED, all[all.length - 1].reference()));
	}

	@Test
	void manyCallsTakeTheServiceOnceAndItIsGivenBackAtTheEnd() throws Exception {
		Offered payment = offered();
		there(payment);

		for (int i = 0; i < 50; i++) {
			assertThat(behind.current()).isSameAs(payment.service());
		}
		verify(payment.objects(), times(1)).getService();
		verify(payment.objects(), never()).ungetService(any());

		behind.close();
		verify(payment.objects(), times(1)).ungetService(payment.service());
		assertThat(behind.current()).isNull();
	}

	@Test
	void aServiceThatGoesIsGivenBackAndTheNextOneTaken() throws Exception {
		Offered first = offered();
		there(first);
		behind.current();
		Offered second = offered();
		when(context.getServiceReferences((String) eq(null), eq(FILTER)))
				.thenReturn(new ServiceReference<?>[] { second.reference() });

		listener.serviceChanged(new ServiceEvent(ServiceEvent.UNREGISTERING, first.reference()));

		verify(first.objects()).ungetService(first.service());
		assertThat(behind.current()).isSameAs(second.service());
		assertThat(changes).hasValue(2);
	}

	@Test
	void theHigherRankedServiceIsTakenAndTheOtherKeptForItsCalls() throws Exception {
		Offered low = offered();
		there(low);
		behind.current();
		Offered high = offered();
		when(high.reference().compareTo(low.reference())).thenReturn(1);
		when(low.reference().compareTo(high.reference())).thenReturn(-1);
		there(low, high);

		assertThat(behind.current()).isSameAs(high.service());
		verify(low.objects(), never()).ungetService(any());
	}

	@Test
	void anotherTransportOfTheContractIsNoImplementation() throws Exception {
		Offered transport = offered();
		when(transport.reference().getProperty("ddsr.distribution")).thenReturn("rest");
		Offered itself = offered();
		when(itself.reference().getProperty("component.id")).thenReturn(7L);
		there(transport, itself);

		assertThat(behind.current()).isNull();
	}
}
