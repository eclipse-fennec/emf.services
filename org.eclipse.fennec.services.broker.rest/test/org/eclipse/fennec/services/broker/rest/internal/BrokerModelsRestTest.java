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

package org.eclipse.fennec.services.broker.rest.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.fennec.services.common.DeclaredFailure;
import org.eclipse.fennec.services.models.ModelDocument;
import org.eclipse.fennec.services.models.ModelStore;
import org.junit.jupiter.api.Test;

/**
 * The service behind {@code BrokerModels} (#355). Body limits and the one
 * large body at a time are the dispatcher's and tested there.
 */
class BrokerModelsRestTest {

	/** Keeps what it is handed, with a fingerprint of its own making; refuses what is not "ecore". */
	private static final class FakeStore implements ModelStore {
		final Map<String, ModelDocument> kept = new ConcurrentHashMap<>();

		@Override
		public ModelDocument store(byte[] ecore) {
			String text = new String(ecore, StandardCharsets.UTF_8);
			if (!text.startsWith("ecore:")) {
				throw new IllegalArgumentException("not an Ecore document");
			}
			ModelDocument document = new ModelDocument(text.substring(6), "fp1:" + text.length(), ecore, "embedded");
			kept.put(document.nsURI() + "|" + document.fingerprint(), document);
			return document;
		}

		@Override
		public Optional<ModelDocument> resolve(String nsURI, String fingerprint) {
			return kept.values().stream().filter(d -> d.nsURI().equals(nsURI)
					&& (fingerprint == null || d.fingerprint().equals(fingerprint))).findFirst();
		}
	}

	private final FakeStore store = new FakeStore();

	private BrokerModelsRest models() {
		BrokerModelsRest models = new BrokerModelsRest();
		models.store = store;
		models.source = store;
		return models;
	}

	@Test
	void aModelHandedInIsAnsweredWithTheFingerprintTheBrokerComputed() throws Exception {
		String ecore = "ecore:http://example.org/readings/1.0";

		assertThat(models().handIn(ecore)).isEqualTo("fp1:" + ecore.length());
		assertThat(store.kept).hasSize(1);
	}

	@Test
	void aDocumentThatIsNoModelIsTheDeclaredError() {
		assertThatThrownBy(() -> models().handIn("<nothing/>"))
				.isInstanceOfSatisfying(DeclaredFailure.class,
						refused -> assertThat(refused.code()).isEqualTo(BrokerModelsRest.NOT_READABLE));
		assertThatThrownBy(() -> models().handIn(""))
				.isInstanceOfSatisfying(DeclaredFailure.class,
						refused -> assertThat(refused.code()).isEqualTo(BrokerModelsRest.NOT_READABLE));
	}

	@Test
	void aModelIsFetchedByNsUriAndFingerprint() throws Exception {
		String ecore = "ecore:http://example.org/readings/1.0";
		models().handIn(ecore);

		assertThat(models().fetch("http://example.org/readings/1.0", "fp1:" + ecore.length())).isEqualTo(ecore);
		assertThat(models().fetch("http://example.org/readings/1.0", null)).as("unpinned").isEqualTo(ecore);
	}

	@Test
	void aModelTheSourceDoesNotHoldIsTheDeclaredError() {
		assertThatThrownBy(() -> models().fetch("http://example.org/readings/1.0", "fp1:other"))
				.isInstanceOfSatisfying(DeclaredFailure.class,
						refused -> assertThat(refused.code()).isEqualTo(BrokerModelsRest.NOT_FOUND));
		assertThatThrownBy(() -> models().fetch(null, null)).isInstanceOf(DeclaredFailure.class);
	}
}
