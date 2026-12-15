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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.util.Optional;

import org.eclipse.fennec.services.common.DeclaredFailure;
import org.eclipse.fennec.services.models.ModelDocument;
import org.eclipse.fennec.services.models.ModelSource;
import org.eclipse.fennec.services.models.ModelStore;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;

/**
 * The broker's payload models as the contract {@code BrokerModels}
 * (#355), in {@code broker-models-api.xmi}; the generic REST distribution
 * serves it under {@code /models}, where the hand-written resource of
 * #256 used to be.
 *
 * <p>A provider hands a model in to the broker's own store; a consumer
 * fetches from the model source the broker's configuration names
 * ({@code models.target}), which is that store or a Model Atlas. How big a
 * document may be, and that only one beyond the backstop is read at a
 * time, is the dispatcher's business, configured on the distribution.
 */
@Component(service = BrokerModelsRest.class,
		configurationPid = "org.eclipse.fennec.services.broker.core",
		configurationPolicy = ConfigurationPolicy.OPTIONAL,
		property = { "ddsr.contract=BrokerModels",
				"models.target=(" + ModelSource.PROPERTY + "=embedded)" })
public class BrokerModelsRest {

	/** {@code ModelNotReadable} in the contract. */
	static final int NOT_READABLE = 240;

	/** {@code ModelNotFound} in the contract. */
	static final int NOT_FOUND = 241;

	@Reference(target = "(" + ModelSource.PROPERTY + "=embedded)")
	ModelStore store;

	@Reference(name = "models")
	ModelSource source;

	/** {@code handIn}: keeps the package, answers with the fingerprint a contract pins it by. */
	public String handIn(String model) throws DeclaredFailure {
		if (model == null || model.isBlank()) {
			throw new DeclaredFailure(NOT_READABLE, "ModelNotReadable", "the body holds no Ecore document");
		}
		try {
			return store.store(model.getBytes(UTF_8)).fingerprint();
		} catch (IllegalArgumentException unreadable) {
			throw new DeclaredFailure(NOT_READABLE, "ModelNotReadable", unreadable.getMessage());
		}
	}

	/** {@code fetch}: the Ecore of a package, in the pinned version when one is named. */
	public String fetch(String nsURI, String fingerprint) throws DeclaredFailure {
		if (nsURI == null || nsURI.isBlank()) {
			throw new DeclaredFailure(NOT_FOUND, "ModelNotFound", "which model? nsURI is missing");
		}
		String pin = fingerprint == null || fingerprint.isBlank() ? null : fingerprint;
		Optional<ModelDocument> found = source.resolve(nsURI, pin);
		if (found.isEmpty()) {
			throw new DeclaredFailure(NOT_FOUND, "ModelNotFound", "no model " + nsURI + (pin == null ? "" : " at " + pin) + " here");
		}
		return new String(found.get().ecore(), UTF_8);
	}
}
