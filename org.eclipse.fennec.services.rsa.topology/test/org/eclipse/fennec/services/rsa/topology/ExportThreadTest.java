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

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import org.eclipse.fennec.services.common.RetryLaterException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.ServiceReference;
import org.osgi.service.remoteserviceadmin.EndpointDescription;
import org.osgi.service.remoteserviceadmin.ExportReference;
import org.osgi.service.remoteserviceadmin.ExportRegistration;
import org.osgi.service.remoteserviceadmin.ImportReference;
import org.osgi.service.remoteserviceadmin.ImportRegistration;
import org.osgi.service.remoteserviceadmin.RemoteServiceAdmin;

/**
 * Where an export runs, and what a failed one leaves behind (#164).
 *
 * <p>A service that asked to be exported before the REST admin existed
 * was never exported. The admin arrived on the Jakarta REST whiteboard's
 * update thread, the topology exported right there, and the export
 * waited for the whiteboard to deploy — on the thread that was waiting.
 * After ten seconds it gave up, and the failed registration counted as
 * taken, so nothing ever asked again.
 */
class ExportThreadTest {

	/** A registration the way an admin hands one back. */
	private static final class Registration implements ExportRegistration {

		private final Throwable exception;
		final AtomicInteger closed = new AtomicInteger();

		Registration(Throwable exception) {
			this.exception = exception;
		}

		@Override
		public ExportReference getExportReference() {
			return null;
		}

		@Override
		public void close() {
			closed.incrementAndGet();
		}

		@Override
		public Throwable getException() {
			return exception;
		}

		@Override
		public EndpointDescription update(Map<String, ?> properties) {
			return null;
		}
	}

	/** An admin that answers whatever the test tells it to, and counts. */
	private static class ScriptedAdmin implements RemoteServiceAdmin {

		final AtomicInteger exportCalls = new AtomicInteger();
		final List<Registration> handedOut = new ArrayList<>();
		volatile Supplier<Registration> answer = () -> new Registration(null);

		@Override
		public Collection<ExportRegistration> exportService(ServiceReference<?> reference, Map<String, ?> properties) {
			exportCalls.incrementAndGet();
			Registration registration = answer.get();
			handedOut.add(registration);
			return List.of(registration);
		}

		@Override
		public ImportRegistration importService(EndpointDescription endpoint) {
			return null;
		}

		@Override
		public Collection<ExportReference> getExportedServices() {
			return List.of();
		}

		@Override
		public Collection<ImportReference> getImportedEndpoints() {
			return List.of();
		}
	}

	private static final Map<String, Object> REST = Map.of("remote.configs.supported", "fennec.rest");

	@Test
	@DisplayName("an admin arriving on a thread its export waits for does not wait for itself")
	void theArrivingThreadIsNotTheExportingThread() throws InterruptedException {
		ExportEverythingAsked topology = new ExportEverythingAsked();
		ServiceReference<Object> asked = Fakes.serviceReference();
		topology.addingService(asked);
		topology.settle();

		// The whiteboard in miniature: the export can only finish once the
		// thread that announced the admin has gone on with its own work.
		CountDownLatch whiteboardMovedOn = new CountDownLatch(1);
		ScriptedAdmin admin = new ScriptedAdmin();
		admin.answer = () -> {
			try {
				return whiteboardMovedOn.await(5, TimeUnit.SECONDS) ? new Registration(null)
						: new Registration(new IllegalStateException("not deployed within 5 s"));
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
				return new Registration(interrupted);
			}
		};

		long before = System.nanoTime();
		topology.addAdmin(admin, REST);
		long blockedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - before);
		whiteboardMovedOn.countDown();
		topology.settle();

		assertThat(blockedMillis).as("the thread the admin arrived on is given back at once").isLessThan(1_000);
		assertThat(admin.handedOut).singleElement()
				.satisfies(registration -> assertThat(registration.getException()).isNull());
	}

	@Test
	@DisplayName("a failed export is not counted as taken, is closed, and is tried again when the service changes")
	void aFailedRegistrationIsRetried() {
		ExportEverythingAsked topology = new ExportEverythingAsked();
		ScriptedAdmin admin = new ScriptedAdmin();
		admin.answer = () -> new Registration(new IllegalStateException("whiteboard did not deploy"));
		// Not settled in between, on purpose: both events queue up, and
		// both reach this service. A failure must not make the second
		// one ask again.
		topology.addAdmin(admin, REST);

		ServiceReference<Object> asked = Fakes.serviceReference();
		Collection<ExportRegistration> registrations = topology.addingService(asked);
		topology.settle();

		assertThat(admin.exportCalls.get()).as("an admin arriving and a service registering ask once together")
				.isEqualTo(1);
		assertThat(registrations).as("what failed is not what an admin took").isEmpty();
		assertThat(admin.handedOut.get(0).closed.get()).as("and it is closed, not dropped").isEqualTo(1);

		admin.answer = () -> new Registration(null);
		topology.modifiedService(asked, registrations);
		topology.settle();

		assertThat(admin.exportCalls.get()).as("the failure did not keep the claim").isEqualTo(2);
		assertThat(registrations).hasSize(1);
	}

	@Test
	@DisplayName("an admin that throws is asked again when the service changes")
	void aThrowingAdminIsRetried() {
		ExportEverythingAsked topology = new ExportEverythingAsked();
		ScriptedAdmin admin = new ScriptedAdmin();
		admin.answer = () -> {
			throw new IllegalStateException("boom");
		};
		// Not settled in between, on purpose: both events queue up, and
		// both reach this service. A failure must not make the second
		// one ask again.
		topology.addAdmin(admin, REST);

		ServiceReference<Object> asked = Fakes.serviceReference();
		Collection<ExportRegistration> registrations = topology.addingService(asked);
		topology.settle();
		assertThat(registrations).isEmpty();
		assertThat(admin.exportCalls.get()).isEqualTo(1);

		admin.answer = () -> new Registration(null);
		topology.modifiedService(asked, registrations);
		topology.settle();

		assertThat(registrations).hasSize(1);
	}

	@Test
	@DisplayName("a failed export is tried again on its own, with a growing pause, until it works (#338)")
	void aFailedExportIsRetriedOnItsOwn() throws InterruptedException {
		ExportEverythingAsked topology = new ExportEverythingAsked();
		topology.firstRetryMillis = 10;
		topology.longestRetryMillis = 40;
		ScriptedAdmin admin = new ScriptedAdmin();
		// The broker's token issuer is not up yet: the first three answers are 401.
		AtomicInteger refusals = new AtomicInteger(3);
		admin.answer = () -> refusals.getAndDecrement() > 0
				? new Registration(new IllegalStateException("the broker refused a payload model (401)"))
				: new Registration(null);
		topology.addAdmin(admin, REST);

		ServiceReference<Object> asked = Fakes.serviceReference();
		Collection<ExportRegistration> registrations = topology.addingService(asked);

		awaitUntil(() -> !registrations.isEmpty());
		topology.settle();
		assertThat(admin.exportCalls.get()).as("three refusals, then the export").isEqualTo(4);
		assertThat(registrations).hasSize(1);

		Thread.sleep(200);
		topology.settle();
		assertThat(admin.exportCalls.get()).as("an export that worked is not asked again").isEqualTo(4);
	}

	@Test
	@DisplayName("a broker that says when to come back is asked about then, however often it says so")
	void theBrokersOwnTimeIsKept() throws InterruptedException {
		ExportEverythingAsked topology = new ExportEverythingAsked();
		// Doubling would wait minutes for the sixth attempt.
		topology.firstRetryMillis = 60_000;
		topology.longestRetryMillis = 60_000;
		topology.askedRetryMillis = 10;
		ScriptedAdmin admin = new ScriptedAdmin();
		AtomicInteger notYet = new AtomicInteger(5);
		admin.answer = () -> notYet.getAndDecrement() > 0
				? new Registration(new IllegalStateException("export failed",
						new RetryLaterException("not yet", Duration.ZERO)))
				: new Registration(null);
		topology.addAdmin(admin, REST);

		Collection<ExportRegistration> registrations = topology.addingService(Fakes.serviceReference());

		awaitUntil(() -> !registrations.isEmpty());
		topology.settle();
		assertThat(admin.exportCalls.get()).isEqualTo(6);
	}

	@Test
	@DisplayName("after somebody said when to come back, an ordinary failure waits the first pause again (#401)")
	void whatWasExplainedDoesNotMakeThePauseLonger() throws InterruptedException {
		ExportEverythingAsked topology = new ExportEverythingAsked();
		topology.askedRetryMillis = 10;
		topology.firstRetryMillis = 20;
		// Counted with the twelve before it, the thirteenth failure would
		// wait this long.
		topology.longestRetryMillis = 60_000;
		ScriptedAdmin admin = new ScriptedAdmin();
		AtomicInteger asked = new AtomicInteger();
		admin.answer = () -> {
			int attempt = asked.incrementAndGet();
			if (attempt <= 12) {
				return new Registration(new IllegalStateException("export failed",
						new RetryLaterException("not yet", Duration.ZERO)));
			}
			return attempt == 13 ? new Registration(new IllegalStateException("401")) : new Registration(null);
		};
		topology.addAdmin(admin, REST);

		Collection<ExportRegistration> registrations = topology.addingService(Fakes.serviceReference());

		awaitUntil(() -> !registrations.isEmpty());
		topology.settle();
		assertThat(admin.exportCalls.get()).isEqualTo(14);
	}

	@Test
	@DisplayName("a retry still waiting when the service leaves asks nothing")
	void aRetryForAServiceThatLeftAsksNothing() throws InterruptedException {
		ExportEverythingAsked topology = new ExportEverythingAsked();
		topology.firstRetryMillis = 50;
		ScriptedAdmin admin = new ScriptedAdmin();
		admin.answer = () -> new Registration(new IllegalStateException("503"));
		topology.addAdmin(admin, REST);

		ServiceReference<Object> asked = Fakes.serviceReference();
		Collection<ExportRegistration> registrations = topology.addingService(asked);
		topology.settle();
		topology.removedService(asked, registrations);

		Thread.sleep(300);
		topology.settle();
		assertThat(admin.exportCalls.get()).isEqualTo(1);
	}

	/** Waits up to five seconds for something the export thread does later. */
	private static void awaitUntil(BooleanSupplier condition) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while (!condition.getAsBoolean()) {
			assertThat(System.nanoTime()).as("waited five seconds").isLessThan(deadline);
			Thread.sleep(10);
		}
	}

	@Test
	@DisplayName("a service that leaves while its export waits for the export thread is not exported afterwards")
	void aServiceThatLeftWhileWaitingIsClosed() throws InterruptedException {
		ExportEverythingAsked topology = new ExportEverythingAsked();
		ServiceReference<Object> asked = Fakes.serviceReference();

		// Holds the export thread so the service can leave while its
		// export is still queued behind this one.
		CountDownLatch release = new CountDownLatch(1);
		CountDownLatch holding = new CountDownLatch(1);
		ScriptedAdmin admin = new ScriptedAdmin();
		admin.answer = () -> {
			holding.countDown();
			try {
				release.await(5, TimeUnit.SECONDS);
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			}
			return new Registration(null);
		};
		topology.addAdmin(admin, REST);
		Collection<ExportRegistration> registrations = topology.addingService(asked);
		assertThat(holding.await(5, TimeUnit.SECONDS)).isTrue();

		topology.removedService(asked, registrations);
		release.countDown();
		topology.settle();

		assertThat(admin.handedOut).singleElement()
				.satisfies(registration -> assertThat(registration.closed.get())
						.as("an endpoint for a service that is gone is closed").isPositive());
	}

	@Test
	@DisplayName("the exports of an admin that leaves are given up, and one that comes takes the service again")
	void aReturningAdminExportsAgain() {
		ExportEverythingAsked topology = new ExportEverythingAsked();
		ScriptedAdmin first = new ScriptedAdmin();
		topology.addAdmin(first, REST);
		Collection<ExportRegistration> registrations = topology.addingService(Fakes.serviceReference());
		topology.settle();
		assertThat(registrations).hasSize(1);

		topology.removeAdmin(first);
		topology.settle();
		assertThat(registrations).as("nobody exports it any more").isEmpty();
		assertThat(first.handedOut.get(0).closed.get()).isPositive();

		ScriptedAdmin second = new ScriptedAdmin();
		topology.addAdmin(second, REST);
		topology.settle();
		assertThat(registrations).singleElement().isSameAs(second.handedOut.get(0));
	}

	@Test
	@DisplayName("an export that finishes after its admin left is closed")
	void anExportThatOutlivesItsAdminIsClosed() throws InterruptedException {
		ExportEverythingAsked topology = new ExportEverythingAsked();
		CountDownLatch exporting = new CountDownLatch(1);
		CountDownLatch gone = new CountDownLatch(1);
		ScriptedAdmin admin = new ScriptedAdmin();
		admin.answer = () -> {
			exporting.countDown();
			await(gone);
			return new Registration(null);
		};
		topology.addAdmin(admin, REST);
		Collection<ExportRegistration> registrations = topology.addingService(Fakes.serviceReference());
		await(exporting);
		topology.removeAdmin(admin);
		gone.countDown();
		topology.settle();

		assertThat(registrations).isEmpty();
		assertThat(admin.handedOut.get(0).closed.get()).isPositive();
	}

	@Test
	@DisplayName("a service that asks for another transport is withdrawn from the one it had")
	void changedDemandsAreAskedAnew() {
		ExportEverythingAsked topology = new ExportEverythingAsked();
		ScriptedAdmin admin = new ScriptedAdmin();
		topology.addAdmin(admin, REST);
		ServiceReference<Object> asked = Fakes.serviceReference();
		Collection<ExportRegistration> registrations = topology.addingService(asked);
		topology.settle();

		asked.getProperties().put("colour", "red");
		topology.modifiedService(asked, registrations);
		topology.settle();
		assertThat(admin.exportCalls.get()).as("another property is an update").isEqualTo(1);

		asked.getProperties().put("service.exported.configs", "fennec.mqtt");
		topology.modifiedService(asked, registrations);
		topology.settle();
		assertThat(admin.exportCalls.get()).as("another demand is another export").isEqualTo(2);
		assertThat(admin.handedOut.get(0).closed.get()).isPositive();
		assertThat(registrations).singleElement().isSameAs(admin.handedOut.get(1));
	}

	@Test
	@DisplayName("of two interfaces one failed: the other stays up while it is tried again, and is held once")
	void aPartialFailureKeepsWhatWorked() throws InterruptedException {
		ExportEverythingAsked topology = new ExportEverythingAsked();
		topology.firstRetryMillis = 10;
		List<Registration> working = new CopyOnWriteArrayList<>();
		AtomicInteger calls = new AtomicInteger();
		ScriptedAdmin admin = new ScriptedAdmin() {
			@Override
			public Collection<ExportRegistration> exportService(ServiceReference<?> reference,
					Map<String, ?> properties) {
				boolean works = calls.incrementAndGet() > 1;
				Registration good = new Registration(null);
				Registration other = new Registration(works ? null : new IllegalStateException("not yet"));
				working.add(good);
				return List.of(good, other);
			}
		};
		topology.addAdmin(admin, REST);
		Collection<ExportRegistration> registrations = topology.addingService(Fakes.serviceReference());

		awaitUntil(() -> registrations.size() == 2);
		topology.settle();
		assertThat(working.get(0).closed.get()).as("the first hand on it lets go").isPositive();
		assertThat(registrations).hasSize(2).contains(working.get(1));
	}

	@Test
	@DisplayName("a service whose classes do not link does not stop the export of others")
	void aLinkageErrorStopsNothing() {
		ExportEverythingAsked topology = new ExportEverythingAsked();
		ScriptedAdmin admin = new ScriptedAdmin();
		AtomicInteger calls = new AtomicInteger();
		admin.answer = () -> {
			if (calls.incrementAndGet() == 1) {
				throw new NoClassDefFoundError("com/acme/Missing");
			}
			return new Registration(null);
		};
		topology.addAdmin(admin, REST);
		topology.settle();
		Collection<ExportRegistration> broken = topology.addingService(Fakes.serviceReference());
		Collection<ExportRegistration> fine = topology.addingService(Fakes.serviceReference());
		topology.settle();

		assertThat(broken).isEmpty();
		assertThat(fine).hasSize(1);
	}

	private static void await(CountDownLatch latch) {
		try {
			assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
	}
}
