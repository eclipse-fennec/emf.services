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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.eclipse.fennec.services.client.DdsrClient;
import org.eclipse.fennec.services.client.DdsrProvider;
import org.eclipse.fennec.services.client.Registration;
import org.eclipse.fennec.services.broker.core.ContractAddressing;
import org.eclipse.fennec.services.common.RetryLaterException;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Filter;
import org.osgi.framework.FrameworkUtil;

/**
 * Announcing is its own component: it has what it needs or it is not
 * there, so it announces when it comes up and withdraws when it goes.
 */
class ContractAnnouncementTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	private final BrokerCatalog catalog = mock(BrokerCatalog.class);
	private final DdsrClient client = mock(DdsrClient.class);
	private final DdsrProvider provider = mock(DdsrProvider.class);
	private final Registration registration = mock(Registration.class);

	@Test
	void comingUpAnnouncesWhereTheDeploymentIsReachable() {
		ServiceImplementation implementation = implementation();
		when(catalog.addCatalogEntry(any(), any())).thenReturn(ok());
		when(client.provider()).thenReturn(provider);
		when(provider.publish(any(), any())).thenReturn(registration);
		ContractAnnouncement announcement = announcement(implementation);

		announcement.activate();

		verify(provider, timeout(5_000)).publish((ServiceProvider) implementation.eContainer(), implementation);
		verify(catalog).addCatalogEntry(implementation.getServiceInterfaces().get(0), "PersonStore-distribution");
		RestFlavor flavor = (RestFlavor) implementation.getFlavors().get(0);
		assertThat(flavor.getHost()).as("the deployment's address, not the document's").isEqualTo("http://node:9091");
		assertThat(flavor.getBasePath()).isEqualTo("/payments/persons");
		ServiceInterface contract = implementation.getServiceInterfaces().get(0);
		assertThat(contract.eResource().getURI())
				.as("the contract is referenced by its catalog entry, not carried a second time — named exactly by its "
						+ "fingerprint, since versions of a contract coexist (#301)")
				.hasToString("http://broker:8887/ddsr/rest/catalog/PersonStore?fingerprint="
						+ ContractAddressing.fingerprint(contract));
	}

	@Test
	void goingDownWithdraws() {
		when(catalog.addCatalogEntry(any(), any())).thenReturn(ok());
		when(client.provider()).thenReturn(provider);
		when(provider.publish(any(), any())).thenReturn(registration);
		ContractAnnouncement announcement = announcement(implementation());
		announcement.activate();
		verify(provider, timeout(5_000)).publish(any(), any());

		announcement.deactivate();

		verify(registration).withdraw();
	}

	@Test
	void aFrameworkThatStopsAnnouncesNothing() {
		when(catalog.addCatalogEntry(any(), any())).thenReturn(ok());
		when(client.provider()).thenReturn(provider);
		ContractAnnouncement announcement = announcement(implementation());
		announcement.stopping = () -> true;

		announcement.activate();
		announcement.deactivate();

		verify(catalog, never()).addCatalogEntry(any(), any());
		verify(provider, never()).publish(any(), any());
	}

	@Test
	void aBrokerThatRefusesLeavesTheEndpointServing() {
		Diagnostic refused = F.createDiagnostic();
		refused.setSeverity(DiagnosticSeverity.ERROR);
		refused.setCode(500);
		when(catalog.addCatalogEntry(any(), any())).thenReturn(refused);
		ContractAnnouncement announcement = announcement(implementation());

		assertThatCode(announcement::activate).as("not being discovered is no reason to fail").doesNotThrowAnyException();
		verify(catalog, timeout(5_000)).addCatalogEntry(any(), any());
		verify(client, never()).provider();
		assertThatCode(announcement::deactivate).as("nothing was announced, so nothing is withdrawn")
				.doesNotThrowAnyException();
	}

	@Test
	void aPublishThatFailedIsTriedAgainUntilItSucceeds() {
		// #304: a provider started before its broker
		ServiceImplementation implementation = implementation();
		when(catalog.addCatalogEntry(any(), any())).thenThrow(new IllegalStateException("connection refused"))
				.thenThrow(new IllegalStateException("connection refused")).thenReturn(ok());
		when(client.provider()).thenReturn(provider);
		when(provider.publish(any(), any())).thenReturn(registration);
		ContractAnnouncement announcement = announcement(implementation);
		announcement.firstWait = 10;

		announcement.activate();

		verify(provider, timeout(5_000)).publish((ServiceProvider) implementation.eContainer(), implementation);
		verify(catalog, times(3)).addCatalogEntry(any(), any());
		assertThat(((RestFlavor) implementation.getFlavors().get(0)).getBasePath())
				.as("the deployment is written once, however often it is tried").isEqualTo("/payments/persons");
		announcement.deactivate();
		verify(registration).withdraw();
	}

	@Test
	void aRefusedContractIsAskedAgainAtTheLongestInterval() throws InterruptedException {
		Diagnostic refused = F.createDiagnostic();
		refused.setSeverity(DiagnosticSeverity.ERROR);
		refused.setCode(500);
		when(catalog.addCatalogEntry(any(), any())).thenReturn(refused, refused, ok());
		when(client.provider()).thenReturn(provider);
		when(provider.publish(any(), any())).thenReturn(registration);
		ContractAnnouncement announcement = announcement(implementation());
		announcement.firstWait = 10;
		announcement.longestWait = 200;

		announcement.activate();
		verify(catalog, timeout(5_000)).addCatalogEntry(any(), any());
		Thread.sleep(100);

		verify(catalog, times(1).description("not at the short interval")).addCatalogEntry(any(), any());
		verify(provider, timeout(5_000)).publish(any(), any());
		announcement.deactivate();
	}

	@Test
	void aBrokerThatIsNotReadyYetIsAskedAgainWhenItSaid() {
		// #389: neither doubling nor the interval of a refusal
		when(catalog.addCatalogEntry(any(), any())).thenThrow(new RetryLaterException("not yet", Duration.ZERO))
				.thenThrow(new RetryLaterException("not yet", Duration.ZERO))
				.thenThrow(new RetryLaterException("not yet", Duration.ZERO)).thenReturn(ok());
		when(client.provider()).thenReturn(provider);
		when(provider.publish(any(), any())).thenReturn(registration);
		ContractAnnouncement announcement = announcement(implementation());
		announcement.firstWait = 60_000;
		announcement.longestWait = 60_000;
		announcement.askedWait = 10;

		announcement.activate();

		verify(provider, timeout(5_000)).publish(any(), any());
		verify(catalog, times(4)).addCatalogEntry(any(), any());
		announcement.deactivate();
	}

	@Test
	void goingDownStopsTrying() throws InterruptedException {
		when(catalog.addCatalogEntry(any(), any())).thenThrow(new IllegalStateException("connection refused"));
		ContractAnnouncement announcement = announcement(implementation());
		announcement.firstWait = 10;
		announcement.activate();
		verify(catalog, timeout(5_000).atLeast(2)).addCatalogEntry(any(), any());

		announcement.deactivate();
		clearInvocations(catalog);
		Thread.sleep(100);

		verify(catalog, never()).addCatalogEntry(any(), any());
		verify(client, never()).provider();
	}

	@Test
	void aBrokerThatDoesNotAnswerHoldsUpNobody() {
		CountDownLatch answer = new CountDownLatch(1);
		when(catalog.addCatalogEntry(any(), any())).thenAnswer(call -> {
			answer.await(20, TimeUnit.SECONDS);
			return ok();
		});
		when(client.provider()).thenReturn(provider);
		when(provider.publish(any(), any())).thenReturn(registration);
		ContractAnnouncement announcement = announcement(implementation());

		assertTimeoutPreemptively(Duration.ofSeconds(5), announcement::activate);

		answer.countDown();
		verify(provider, timeout(5_000)).publish(any(), any());
		announcement.deactivate();
	}

	@Test
	void whatIsPublishedWhileGoingDownIsWithdrawn() throws InterruptedException {
		CountDownLatch onItsWay = new CountDownLatch(1);
		CountDownLatch answer = new CountDownLatch(1);
		when(catalog.addCatalogEntry(any(), any())).thenReturn(ok());
		when(client.provider()).thenReturn(provider);
		when(provider.publish(any(), any())).thenAnswer(call -> {
			onItsWay.countDown();
			answer.await(20, TimeUnit.SECONDS);
			return registration;
		});
		ContractAnnouncement announcement = announcement(implementation());
		announcement.patience = 10;
		announcement.activate();
		assertThat(onItsWay.await(5, TimeUnit.SECONDS)).isTrue();

		announcement.deactivate();
		verify(registration, never()).withdraw();
		answer.countDown();

		verify(registration, timeout(5_000)).withdraw();
	}

	@Test
	void aNewReasonIsSaidAloudAndARepeatedOneIsNot() {
		when(catalog.addCatalogEntry(any(), any())).thenThrow(new IllegalStateException("connection refused"))
				.thenThrow(new IllegalStateException("connection refused"))
				.thenThrow(new IllegalStateException("not allowed")).thenReturn(ok());

		assertThat(warningsOfOneLife()).hasSize(2);
	}

	@Test
	void aRefusedWithdrawIsNotReportedAsDone() {
		Diagnostic refused = F.createDiagnostic();
		refused.setSeverity(DiagnosticSeverity.ERROR);
		refused.setMessage("not yours");
		when(registration.withdraw()).thenReturn(refused);
		when(catalog.addCatalogEntry(any(), any())).thenReturn(ok());

		assertThat(warningsOfOneLife()).singleElement().asString().contains("not yours");
	}

	/** Comes up, publishes, goes down; answers what was logged as a warning meanwhile. */
	private List<String> warningsOfOneLife() {
		List<String> warnings = new CopyOnWriteArrayList<>();
		Handler capture = new Handler() {

			@Override
			public void publish(LogRecord record) {
				if (record.getLevel() == Level.WARNING) {
					warnings.add(record.getMessage());
				}
			}

			@Override
			public void flush() {
				// nothing is buffered
			}

			@Override
			public void close() {
				// nothing is held
			}
		};
		when(client.provider()).thenReturn(provider);
		when(provider.publish(any(), any())).thenReturn(registration);
		ContractAnnouncement announcement = announcement(implementation());
		announcement.firstWait = 10;
		Logger logger = Logger.getLogger(ContractAnnouncement.class.getName());
		logger.addHandler(capture);
		try {
			announcement.activate();
			verify(provider, timeout(5_000)).publish(any(), any());
			announcement.deactivate();
		} finally {
			logger.removeHandler(capture);
		}
		return warnings;
	}

	@Test
	void theConditionIsNotMistakenForAnImplementationOfTheContract() {
		// A dispatcher looks the implementation up with (ddsr.contract=<name>).
		// The condition names the contract too — under another key, or the
		// dispatcher would invoke the contract's operations on it.
		ServedContract served = new ServedContract("pid", "x", "", implementation(), new ResourceSetImpl(),
				() -> "");

		assertThat(served.properties(true).get("ddsr.contract")).isNull();
		assertThat(served.properties(true).get(ServedContract.CONTRACT)).isEqualTo("PersonStore");
		assertThat(served.properties(true).get(ServedContract.PUBLISH)).isEqualTo("true");
		assertThat(served.properties(false).get(ServedContract.PUBLISH)).isEqualTo("false");
	}

	private ContractAnnouncement announcement(ServiceImplementation implementation) {
		ResourceSet resourceSet = new ResourceSetImpl();
		resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap().put("*", new XMIResourceFactoryImpl());

		ContractAnnouncement announcement = new ContractAnnouncement();
		announcement.served = new ServedContract("pid", "PersonStore-distribution", "http://broker:8887/ddsr/rest/",
				implementation, resourceSet, () -> {
					// What a transport does here: write where this
					// deployment is reachable into the flavor.
					RestFlavor flavor = (RestFlavor) implementation.getFlavors().get(0);
					flavor.setHost("http://node:9091");
					flavor.setBasePath("/payments" + flavor.getBasePath());
					return "at http://node:9091/payments/persons";
				});
		announcement.client = client;
		announcement.catalog = catalog;
		return announcement;
	}

	@Test
	void theAnnouncementWaitsForThisDistributionAndForPublish() throws Exception {
		String target = ServedContract.announceTarget("org.eclipse.fennec.services.provider.rest~persons");
		Filter filter = FrameworkUtil.createFilter(target);

		assertThat(filter.matches(Map.of(ServedContract.DISTRIBUTION,
				"org.eclipse.fennec.services.provider.rest~persons", ServedContract.PUBLISH, "true"))).isTrue();
		assertThat(filter.matches(Map.of(ServedContract.DISTRIBUTION,
				"org.eclipse.fennec.services.provider.rest~persons", ServedContract.PUBLISH, "false")))
				.as("served, but not yet listed by a whiteboard — or not asked to announce").isFalse();
		assertThat(filter.matches(Map.of(ServedContract.DISTRIBUTION,
				"org.eclipse.fennec.services.provider.rest~payment", ServedContract.PUBLISH, "true")))
				.as("another contract of the same node").isFalse();
		assertThat(FrameworkUtil.createFilter(ServedContract.announceTarget("a(b)*c\\d")).matches(
				Map.of(ServedContract.DISTRIBUTION, "a(b)*c\\d", ServedContract.PUBLISH, "true")))
				.as("a PID is taken literally").isTrue();
	}

	private static Diagnostic ok() {
		Diagnostic ok = F.createDiagnostic();
		ok.setSeverity(DiagnosticSeverity.OK);
		return ok;
	}

	private static ServiceImplementation implementation() {
		ServiceInterface contract = F.createServiceInterface();
		contract.setName("PersonStore");
		RestFlavor flavor = F.createRestFlavor();
		flavor.setBasePath("/persons");
		ServiceImplementation implementation = F.createServiceImplementation();
		implementation.setName("persons-rest");
		implementation.getServiceInterfaces().add(contract);
		implementation.getFlavors().add(flavor);
		ServiceProvider provider = F.createServiceProvider();
		provider.setName("persons");
		provider.getImplementations().add(implementation);
		return implementation;
	}
}
