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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.ModelReference;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.eclipse.fennec.services.models.ModelDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** One caller cannot fill the broker, and what nobody uses makes room. */
class BrokerTakesALimitedAmountTest extends BrokerTestBase {

	private static final BrokerLimits LIMITS = new BrokerLimits(0, 5, 3, 5 * 4096, 3 * 4096);

	/** The base has one contract in the catalog already. */
	@Override
	DdsrBrokerImpl open() {
		DdsrBrokerImpl opened = new DdsrBrokerImpl(new BrokerSettings(file, 0, 0, 0, 0, 0, 0, null, LIMITS),
				new InMemoryLookupBackend(), sink);
		sink.deliveredBy(opened);
		return opened;
	}

	@Nested
	class Contracts {

		private void accepted(Diagnostic answer) {
			assertThat(DdsrDiagnostics.isError(answer)).as(answer.getMessage()).isFalse();
		}

		private void refused(Diagnostic answer, String setting) {
			assertThat(answer.getCode()).isEqualTo(DdsrDiagnostics.CODE_CATALOG_ENTRY_INVALID);
			assertThat(answer.getMessage()).contains(setting);
		}

		private Diagnostic add(String subject, String name) {
			return as(subject, () -> broker.addCatalogEntry(contract(name), subject));
		}

		@Test
		@DisplayName("a principal has a limit, over a restart too, and gets room back with a removal")
		void perPrincipal() {
			accepted(add("a", "A1"));
			accepted(add("a", "A2"));
			accepted(add("a", "A3"));
			restart();

			refused(add("a", "A4"), "catalog.principal.max.contracts");
			accepted(add("a", "A3"));
			accepted(add("b", "B1"));

			broker.removeCatalogEntry(contract("A1"), "admin");
			accepted(add("a", "A4"));
		}

		@Test
		void inAll() {
			accepted(add("a", "A1"));
			accepted(add("a", "A2"));
			accepted(add("b", "B1"));
			accepted(add("b", "B2"));

			refused(add("c", "C1"), "catalog.max.contracts");
			refused(broker.addCatalogEntry(contract("Nobody"), null), "catalog.max.contracts");
		}
	}

	@Test
	@DisplayName("a contract whose name has no place in a path is refused: nobody could read or remove it")
	void aNameThatCannotBeAddressed() {
		for (String name : List.of("", " ", ".", "..", "a/b", "a\\b", "a%2Fb")) {
			Diagnostic answer = broker.addCatalogEntry(contract(name), "a");
			assertThat(answer.getCode()).as("'%s'", name).isEqualTo(DdsrDiagnostics.CODE_CATALOG_ENTRY_INVALID);
		}
		assertThat(DdsrDiagnostics.isError(broker.addCatalogEntry(contract("org.a b?c#d"), "a"))).isFalse();
	}

	@Nested
	class Models {

		private final AtomicLong nanos = new AtomicLong();

		private Path directory;

		private EmbeddedModelStore store;

		@BeforeEach
		void open() {
			directory = tmp.resolve("models");
			store = new EmbeddedModelStore(ePackage -> "fp1:" + ePackage.getName(), directory,
					new SteadyClock(Instant.now(), nanos::get));
			store.limitedBy(LIMITS, () -> broker.modelsInUse());
		}

		private void anHourLater() {
			nanos.addAndGet(Duration.ofMinutes(61).toNanos());
		}

		private ModelDocument handIn(String subject, String name, String refersTo) {
			String reference = refersTo == null ? ""
					: "<eClassifiers xsi:type=\"ecore:EClass\" name=\"C\" eSuperTypes=\"http://example.org/" + refersTo
							+ "#//C\"/>";
			byte[] ecore = ("<ecore:EPackage xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\""
					+ " xmlns:ecore=\"http://www.eclipse.org/emf/2002/Ecore\" name=\"" + name
					+ "\" nsURI=\"http://example.org/" + name + "\" nsPrefix=\"p\">" + reference
					+ "</ecore:EPackage>").getBytes(StandardCharsets.UTF_8);
			return as(subject, () -> store.store(ecore));
		}

		private boolean has(String name) {
			return store.resolve("http://example.org/" + name, null).isPresent();
		}

		private void pin(String name) {
			ServiceInterface contract = contract("Uses" + name);
			ModelReference model = ServicesFactory.eINSTANCE.createModelReference();
			model.setNsURI("http://example.org/" + name);
			model.setFingerprint("fp1:" + name);
			contract.getModels().add(model);
			assertThat(DdsrDiagnostics.isError(broker.addCatalogEntry(contract, "test"))).isFalse();
		}

		@Test
		@DisplayName("what no contract uses goes, what one uses stays with everything it refers to")
		void unusedModelsMakeRoom() throws IOException {
			handIn("a", "base", null);
			handIn("a", "used", "base");
			handIn("a", "unused", null);
			pin("used");
			anHourLater();

			handIn("a", "next", null);

			assertThat(List.of(has("base"), has("used"), has("next"))).containsOnly(true);
			assertThat(has("unused")).isFalse();
			try (var files = Files.list(directory)) {
				assertThat(files).hasSize(3);
			}
		}

		@Test
		void aModelWaitsAnHourForItsContract() {
			handIn("a", "m1", null);
			handIn("a", "m2", null);
			handIn("a", "m3", null);

			assertThatThrownBy(() -> handIn("a", "m4", null)).isInstanceOf(IllegalArgumentException.class)
					.hasMessageContaining("models.principal.max.bytes");
			assertThat(handIn("a", "m1", null)).as("nothing new").isNotNull();
			assertThat(handIn("b", "m4", null)).isNotNull();
			assertThat(handIn("b", "m5", null)).isNotNull();
			assertThatThrownBy(() -> handIn("b", "m6", null)).hasMessageContaining("models.total.max.bytes");
		}

		@Test
		@DisplayName("the version handed in last is still the last one after a restart")
		void theOrderSurvivesARestart() throws IOException {
			EmbeddedModelStore versions = versions();
			byte[] first = version("first");
			ModelDocument one = versions.store(first);
			versions.store(version("second"));
			try (var files = Files.list(directory)) {
				for (Path file : files.toList()) {
					Files.setLastModifiedTime(file, FileTime.fromMillis(1_000));
				}
			}
			versions.store(first);

			assertThat(versions().resolve("http://example.org/v", null)).map(ModelDocument::fingerprint)
					.contains(one.fingerprint());
		}

		private EmbeddedModelStore versions() {
			return new EmbeddedModelStore(ePackage -> "fp1:" + ePackage.getName(), directory);
		}

		private byte[] version(String name) {
			return ("<ecore:EPackage xmlns:ecore=\"http://www.eclipse.org/emf/2002/Ecore\" name=\"" + name
					+ "\" nsURI=\"http://example.org/v\" nsPrefix=\"v\"/>").getBytes(StandardCharsets.UTF_8);
		}
	}
}
