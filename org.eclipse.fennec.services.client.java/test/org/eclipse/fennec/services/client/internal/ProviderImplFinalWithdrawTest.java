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

package org.eclipse.fennec.services.client.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.eclipse.fennec.services.broker.core.BrokerImplementations;
import org.eclipse.fennec.services.broker.core.BrokerLookup;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A registration that was withdrawn stays withdrawn: neither a broker that
 * did not take the withdraw nor a heartbeat that was on its way brings it
 * back.
 */
class ProviderImplFinalWithdrawTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	private final BrokerImplementations implementations = mock(BrokerImplementations.class);

	private final BrokerLookup lookup = mock(BrokerLookup.class);

	private final BrokerCatalog catalog = mock(BrokerCatalog.class);

	private final ServiceProvider me = provider();

	private final ServiceImplementation implementation = me.getImplementations().get(0);

	/** What the broker holds. */
	private final List<ServiceReference> held = new ArrayList<>();

	private int published;

	private final ProviderImpl provider = new ProviderImpl(implementations, lookup, catalog, 30);

	@BeforeEach
	void aBroker() {
		when(lookup.getServiceReferences(any(), any(), any())).thenAnswer(call -> List.copyOf(held));
		when(implementations.publishImplementation(any(), any(), anyInt())).thenAnswer(call -> {
			published++;
			hold("ref-" + published);
			return DdsrDiagnostics.ok("published");
		});
		when(implementations.heartbeat(anyString(), anyLong())).thenAnswer(call -> held.stream()
				.anyMatch(reference -> reference.getId().equals(call.getArgument(0)))
						? DdsrDiagnostics.ok("alive") : notPublished());
	}

	@Test
	@DisplayName("a withdraw the broker did not take is sent again, and nothing keeps the registration alive")
	void aFailedWithdrawIsTriedAgain() {
		when(implementations.withdrawImplementation(any(), any())).thenReturn(DdsrDiagnostics.error(503, "busy"))
				.thenReturn(DdsrDiagnostics.error(503, "busy")).thenAnswer(call -> {
					held.clear();
					return DdsrDiagnostics.ok("withdrawn");
				});
		RegistrationImpl registration = (RegistrationImpl) provider.publish(me, implementation);

		registration.withdraw();
		provider.heartbeatAll(30);

		verify(implementations, never()).heartbeat(anyString(), anyLong());
		assertThat(registration.isWithdrawn()).as("the broker still holds it").isFalse();

		provider.heartbeatAll(30);

		assertThat(registration.isWithdrawn()).isTrue();
		assertThat(provider.liveRegistrationCount()).isZero();
		assertThat(published).isEqualTo(1);
	}

	@Test
	@DisplayName("a broker that no longer has it answers the withdraw as well")
	void notThereIsWithdrawn() {
		when(implementations.withdrawImplementation(any(), any())).thenReturn(notPublished());
		RegistrationImpl registration = (RegistrationImpl) provider.publish(me, implementation);

		registration.withdraw();

		assertThat(registration.isWithdrawn()).isTrue();
	}

	@Test
	@DisplayName("a withdraw while a heartbeat is on its way is not undone by it")
	void aHeartbeatOnItsWayDoesNotPublishAgain() {
		when(implementations.withdrawImplementation(any(), any())).thenAnswer(call -> {
			held.clear();
			return DdsrDiagnostics.ok("withdrawn");
		});
		RegistrationImpl registration = (RegistrationImpl) provider.publish(me, implementation);
		when(implementations.heartbeat(anyString(), anyLong())).thenAnswer(call -> {
			CompletableFuture.runAsync(registration::withdraw).get(5, TimeUnit.SECONDS);
			return notPublished();
		});

		provider.heartbeatAll(30);

		assertThat(held).isEmpty();
		assertThat(published).isEqualTo(1);
	}

	@Test
	@DisplayName("published again, the old withdraw no longer takes it away")
	void aNewPublicationEndsTheOldWithdraw() {
		when(implementations.withdrawImplementation(any(), any())).thenReturn(DdsrDiagnostics.error(503, "busy"));
		RegistrationImpl old = (RegistrationImpl) provider.publish(me, implementation);
		old.withdraw();

		provider.publish(me, implementation);
		provider.heartbeatAll(30);

		verify(implementations, times(1)).withdrawImplementation(any(), any());
		assertThat(old.isWithdrawn()).isTrue();
		assertThat(provider.liveRegistrationCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("a broker that lost its catalog as well gets the contract back")
	void theContractIsEnteredAgain() {
		provider.publish(me, implementation);
		held.clear();
		boolean[] known = new boolean[1];
		when(catalog.addCatalogEntry(any(), any())).thenAnswer(call -> {
			known[0] = true;
			return DdsrDiagnostics.ok("added");
		});
		when(implementations.publishImplementation(any(), any(), anyInt())).thenAnswer(call -> {
			if (!known[0]) {
				return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_INTERFACE_NOT_IN_CATALOG, "no such contract");
			}
			hold("ref-again");
			return DdsrDiagnostics.ok("published");
		});

		assertThat(provider.heartbeatAll(30)).isEqualTo(1);

		verify(catalog).addCatalogEntry(implementation.getServiceInterfaces().get(0), null);
	}

	private void hold(String id) {
		ServiceReference reference = F.createServiceReference();
		reference.setId(id);
		reference.setProvider(me);
		held.clear();
		held.add(reference);
	}

	private static Diagnostic notPublished() {
		return DdsrDiagnostics.error(DdsrDiagnostics.CODE_IMPL_NOT_PUBLISHED, "not published");
	}

	private static ServiceProvider provider() {
		ServiceInterface contract = F.createServiceInterface();
		contract.setName("Payment");
		ServiceImplementation implementation = F.createServiceImplementation();
		implementation.setName("payments-rest");
		implementation.setImplementationId("test:payments");
		implementation.getServiceInterfaces().add(contract);
		ServiceProvider provider = F.createServiceProvider();
		provider.setName("payments");
		provider.getImplementations().add(implementation);
		return provider;
	}
}
