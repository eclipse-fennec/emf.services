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
package org.eclipse.fennec.services.broker.core.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.ComponentDescription;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.UpdatePolicy;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.eclipse.fennec.services.common.CallOrigin;
import org.eclipse.fennec.services.common.ClientOrigin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** A change is saved, in memory and on disk, or it did not happen. */
class BrokerSavesCompletelyTest extends BrokerTestBase {

	private static void assertOk(Diagnostic answer) {
		assertThat(answer.getSeverity()).as(answer.getMessage()).isNotEqualTo(DiagnosticSeverity.ERROR);
	}

	// ------------------------------------------------------------------
	// the file
	// ------------------------------------------------------------------

	@Test
	@DisplayName("whoever reads the snapshot while it is saved finds a whole document")
	void theSnapshotIsNeverIncomplete() throws Exception {
		for (int i = 0; i < 50; i++) {
			ServiceInterface contract = contract("Contract" + i);
			contract.setDescription("d".repeat(500));
			broker.addCatalogEntry(contract, "test");
		}
		String whole = Files.readString(file);
		AtomicBoolean stop = new AtomicBoolean();
		Thread writer = new Thread(() -> {
			while (!stop.get()) {
				broker.snapshot();
			}
		});
		writer.start();
		try {
			Instant end = Instant.now().plus(Duration.ofSeconds(1));
			while (Instant.now().isBefore(end)) {
				assertThat(Files.readString(file)).isEqualTo(whole);
			}
		} finally {
			stop.set(true);
			writer.join();
		}
	}

	@Test
	@DisplayName("a snapshot that cannot be read is kept, and the next save does not touch it")
	void anUnreadableSnapshotIsKept() throws IOException {
		publish("1.0.0");
		broker.close();
		byte[] whole = Files.readAllBytes(file);
		byte[] half = Arrays.copyOf(whole, whole.length / 2);
		Files.write(file, half);

		broker = open();
		assertOk(broker.addCatalogEntry(contract("Other"), "test"));

		try (var files = Files.list(tmp)) {
			assertThat(files.filter(f -> f.getFileName().toString().startsWith("broker-state.xmi.unreadable-")))
					.singleElement().satisfies(kept -> assertThat(kept).hasBinaryContent(half));
		}
		assertThat(broker.getRegistry().getCatalog()).extracting(ServiceInterface::getName).containsExactly("Other");
	}

	@Test
	void anEmptySnapshotIsUnreadableToo() throws IOException {
		broker.close();
		Files.write(file, new byte[0]);

		broker = open();

		try (var files = Files.list(tmp)) {
			assertThat(files.map(f -> f.getFileName().toString()))
					.anyMatch(name -> name.startsWith("broker-state.xmi.unreadable-"));
		}
	}

	// ------------------------------------------------------------------
	// what the file cannot hold
	// ------------------------------------------------------------------

	@Test
	@DisplayName("a character XML cannot carry is refused, and nobody else notices")
	void unstorableTextIsRefused() throws IOException {
		byte[] before = Files.readAllBytes(file);
		ServiceInterface contract = contract("Poisoned");
		contract.setDescription("\u0001");

		assertThat(broker.addCatalogEntry(contract, "test").getCode())
				.isEqualTo(DdsrDiagnostics.CODE_CATALOG_ENTRY_INVALID);
		ServiceProvider provider = provider("1.0.0");
		provider.getImplementations().get(0).setDescription("\uFFFE");
		assertThat(publish(provider).getCode()).isEqualTo(DdsrDiagnostics.CODE_IMPL_INVALID);
		assertThat(file).hasBinaryContent(before);

		assertOk(publish("1.0.0"));
		ServiceProvider changed = provider("1.0.0");
		changed.getImplementations().get(0).setDescription("\u0001");
		assertThat(modify(changed).getCode()).isEqualTo(DdsrDiagnostics.CODE_IMPL_INVALID);
		ServiceInterface governance = contract("Payment");
		governance.setDeprecationReason("\u0001");
		assertThat(broker.deprecateCatalogEntry(governance, "test").getCode())
				.isEqualTo(DdsrDiagnostics.CODE_CATALOG_ENTRY_INVALID);
		assertOk(broker.addCatalogEntry(contract("Unrelated"), "test"));
	}

	@Test
	void aSuccessorMayStayWhenItsPredecessorComesBack() {
		publish("1.0.0");
		publishReplacing("2.0.0", "1.0.0");

		assertOk(publish("1.0.0"));

		assertThat(references()).hasSize(2);
		assertOk(broker.addCatalogEntry(contract("Unrelated"), "test"));
	}

	@Test
	void aPredecessorCanBeWithdrawn() {
		publish("1.0.0");
		publishReplacing("2.0.0", "1.0.0");

		assertOk(withdraw("1.0.0"));

		assertThat(references()).hasSize(1);
		restart();
		assertThat(references()).hasSize(1);
	}

	@Test
	@DisplayName("a component description travels with its implementation, also when it is published again")
	void aDescribedImplementationIsPublishedTwice() {
		assertOk(publishDescribed());
		assertOk(publishDescribed());

		assertThat(broker.liveRegistry().getProviders().get(0).getDescriptions()).hasSize(1);
		assertOk(withdraw("1.0.0"));
		assertOk(broker.removeCatalogEntry(contract("Payment"), "test"));
	}

	private Diagnostic publishDescribed() {
		ServiceProvider provider = provider("1.0.0");
		ComponentDescription description = ServicesFactory.eINSTANCE.createComponentDescription();
		description.setName("payment");
		description.setImplementationId("org.example.payment");
		description.getServiceInterfaces().add(provider.getImplementations().get(0).getServiceInterfaces().get(0));
		provider.getDescriptions().add(description);
		provider.getImplementations().get(0).setComponentDescription(description);
		return publish(provider);
	}

	@Test
	void theContractThatReplacesAnotherIsTheOneInTheCatalog() {
		broker.addCatalogEntry(contract("Payment2"), "test");
		ServiceInterface governance = contract("Payment");
		governance.setReplacedBy(contract("Payment2"));

		assertOk(broker.deprecateCatalogEntry(governance, "test"));

		List<ServiceInterface> catalog = broker.liveRegistry().getCatalog();
		assertThat(catalog.get(0).getReplacedBy()).isSameAs(catalog.get(1));
		assertOk(broker.removeCatalogEntry(contract("Payment2"), "test"));
		governance.setReplacedBy(contract("Nobody"));
		assertThat(broker.deprecateCatalogEntry(governance, "test").getCode())
				.isEqualTo(DdsrDiagnostics.CODE_CATALOG_ENTRY_NOT_FOUND);
	}

	// ------------------------------------------------------------------
	// a save that fails
	// ------------------------------------------------------------------

	@Test
	@DisplayName("a publish that is not saved leaves the registration it would have replaced, leases and all")
	void aFailedRepublishKeepsTheOldRegistration() throws Exception {
		publish("0.9.0");
		publish("1.0.0");
		ServiceReference held = references().get(1);
		broker.heartbeat(held.getId(), 30);
		broker.putSession(session("consumer"), List.of(held.getId()));
		publishReplacing("2.0.0", "1.0.0");
		sink.clear();
		ServiceProvider sent = provider("1.0.0");

		try (AutoCloseable restored = unwritable()) {
			assertThat(publish(sent).getCode()).isEqualTo(DdsrDiagnostics.CODE_PERSISTENCE_FAILED);
		}

		assertThat(references()).extracting(ServiceReference::getId).contains(held.getId()).hasSize(3);
		assertThat(broker.liveRegistry().getProviders().get(0).getImplementations())
				.extracting(implementation -> implementation.getVersion())
				.containsExactly("0.9.0", "1.0.0", "2.0.0");
		assertThat(broker.liveRegistry().getImplementations().get(2).getReplaces())
				.isSameAs(broker.liveRegistry().getImplementations().get(1));
		assertThat(broker.getSession("consumer").orElseThrow().acquiredReferenceIds()).containsExactly(held.getId());
		assertThat(broker.providerLeaseCount()).isEqualTo(1);
		assertThat(broker.getServiceReferences("Payment", null, null)).as("still draining").hasSize(2);
		assertThat(sink.signatures()).isEmpty();
		assertThat(sent.getImplementations()).as("the caller can try again").hasSize(1);
		assertOk(publish(sent));
		assertThat(references()).hasSize(3);
	}

	@Test
	void aFailedFirstPublishLeavesNoProvider() throws Exception {
		try (AutoCloseable restored = unwritable()) {
			assertThat(publish("1.0.0").getCode()).isEqualTo(DdsrDiagnostics.CODE_PERSISTENCE_FAILED);
		}

		assertThat(broker.liveRegistry().getProviders()).isEmpty();
		assertThat(references()).isEmpty();
	}

	@Test
	void aLostProviderIsRetiredWhenThatCanBeSaved() throws Exception {
		publish("1.0.0");
		broker.heartbeat(reference().getId(), 1);
		sink.clear();
		Instant later = Instant.now().plusSeconds(60);

		try (AutoCloseable restored = unwritable()) {
			assertThat(broker.retireLostProviders(later)).isZero();
		}

		assertThat(references()).hasSize(1);
		assertThat(sink.signatures()).isEmpty();
		assertThat(broker.retireLostProviders(later)).isEqualTo(1);
		assertThat(sink.signatures()).hasSize(2);
		assertThat(broker.liveRegistry().getProviders()).as("nothing is left of it").isEmpty();
	}

	@Test
	void aReplacedOneIsRetiredWhenThatCanBeSaved() throws Exception {
		publish("1.0.0");
		publishReplacing("2.0.0", "1.0.0");
		sink.clear();

		try (AutoCloseable restored = unwritable()) {
			assertThat(broker.advanceUpdatePolicies(Instant.now())).isZero();
		}

		assertThat(sink.signatures()).isEmpty();
		assertThat(broker.advanceUpdatePolicies(Instant.now())).isEqualTo(1);
		assertThat(references()).hasSize(1);
	}

	@Test
	void anIdleRegistrationIsParkedWhenThatCanBeSaved() throws Exception {
		publish("1.0.0");
		sink.clear();
		Instant later = Instant.now().plusSeconds(60);

		try (AutoCloseable restored = unwritable()) {
			assertThat(broker.coldifyIdle(later)).isZero();
		}

		assertThat(broker.coldCount()).isZero();
		assertThat(sink.signatures()).isEmpty();
		assertThat(broker.coldifyIdle(later)).isEqualTo(1);
		assertThat(broker.liveRegistry().getProviders()).isEmpty();
		assertThat(references()).as("the lookup wakes it").hasSize(1);
	}

	@Test
	@DisplayName("a parked registration that cannot be saved back stays parked")
	void aRehydrationIsTriedAgain() throws Exception {
		publish("1.0.0");
		broker.coldifyIdle(Instant.now().plusSeconds(60));

		try (AutoCloseable restored = unwritable()) {
			assertThat(references()).isEmpty();
		}

		assertThat(broker.coldCount()).isEqualTo(1);
		assertThat(references()).hasSize(1);
	}

	@Test
	void aColdFileThatCannotBeReadIsKept() throws IOException {
		publish("1.0.0");
		broker.coldifyIdle(Instant.now().plusSeconds(60));
		broker.close();
		var cold = tmp.resolve("broker-state.xmi.cold");
		try (var files = Files.list(cold)) {
			Files.writeString(files.findFirst().orElseThrow(), "<half");
		}

		broker = open();

		assertThat(broker.coldCount()).isZero();
		try (var files = Files.list(cold)) {
			assertThat(files.map(f -> f.getFileName().toString())).singleElement()
					.asString().contains(".xmi.unreadable-");
		}
	}

	@Test
	void aModificationReachesEverythingButTheContract() {
		publish("1.0.0");

		assertOk(modify(changed()));

		assertChanged(broker.liveRegistry().getImplementations().get(0));
		restart();
		assertChanged(broker.liveRegistry().getImplementations().get(0));
	}

	private static void assertChanged(ServiceImplementation live) {
		assertThat(live.getDescription()).isEqualTo("changed");
		assertThat(live.getImplementationId()).isEqualTo("org.example.changed");
		assertThat(live.getUpdatePolicy()).isEqualTo(UpdatePolicy.HARD_CUTOVER);
		assertThat(live.getCutoverGraceMillis()).isEqualTo(4711);
		assertThat(live.getTags()).containsExactly("changed");
		assertThat(live.getProperties()).extracting(Property::getName).containsExactly("changed");
		assertThat(live.getFlavors()).extracting(ServiceFlavor::getName).containsExactly("changed");
	}

	private static ServiceProvider changed() {
		ServiceProvider provider = provider("1.0.0");
		ServiceImplementation implementation = provider.getImplementations().get(0);
		implementation.setDescription("changed");
		implementation.setImplementationId("org.example.changed");
		implementation.setUpdatePolicy(UpdatePolicy.HARD_CUTOVER);
		implementation.setCutoverGraceMillis(4711);
		implementation.getTags().add("changed");
		StringProperty property = ServicesFactory.eINSTANCE.createStringProperty();
		property.setName("changed");
		property.setValue("yes");
		implementation.getProperties().add(property);
		implementation.getFlavors().get(0).setName("changed");
		return provider;
	}

	@Test
	void aModificationThatCannotBeSavedDidNotHappen() throws Exception {
		publish("1.0.0");
		ServiceImplementation live = broker.liveRegistry().getImplementations().get(0);
		ServiceImplementation before = EcoreUtil.copy(live);
		ServiceReference shown = reference();
		sink.clear();
		CallOrigin.set(ClientOrigin.parse("somebody-else"));

		try (AutoCloseable restored = unwritable()) {
			Diagnostic answer = as("late-owner", () -> modify(changed()));
			assertThat(answer.getCode()).isEqualTo(DdsrDiagnostics.CODE_PERSISTENCE_FAILED);
		} finally {
			CallOrigin.clear();
		}

		assertThat(broker.liveRegistry().getImplementations().get(0)).isSameAs(live);
		assertThat(EcoreUtil.equals(live, before)).as("the implementation is as it was").isTrue();
		assertThat(EcoreUtil.equals(reference().getProperties(), shown.getProperties()))
				.as("so is what a lookup shows").isTrue();
		assertThat(sink.signatures()).isEmpty();
		assertOk(as("another-owner", () -> modify(changed())));
	}
}
