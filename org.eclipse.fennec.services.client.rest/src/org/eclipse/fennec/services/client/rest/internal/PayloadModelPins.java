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

package org.eclipse.fennec.services.client.rest.internal;

import java.io.IOException;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.fennec.services.ModelReference;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.models.ContractPins;
import org.eclipse.fennec.services.models.PinnedModels;

/**
 * A provider's half of payload models (#256): before a contract goes to
 * the broker, every package its slots are typed with is handed in, and
 * every other package it pins that this node has (#466).
 *
 * <p>The others are the packages no slot names: a slot typed
 * {@code EObject}, or with a common supertype, carries objects of
 * packages only the provider knows, and it lists them in the contract's
 * {@code models}. One this node does not have is left to the broker,
 * which takes the contract if it knows the model already.
 *
 * <p>A contract is pinned when it is made (#359, {@link ContractPins}),
 * so here a pin is checked, not written: the broker's fingerprint must be
 * the one the contract pins, or the contract describes a model the broker
 * does not have - that is refused before the contract is sent. Only a
 * package the contract does not pin at all (a hand-written document) is
 * pinned here, with the broker's fingerprint, as before. A package is
 * handed in even when it is pinned, so a broker that restarted has it
 * again. A broker that takes no models (one older than #256) leaves the
 * contract as it was.
 */
final class PayloadModelPins {

	private static final Logger LOG = Logger.getLogger(PayloadModelPins.class.getName());

	private PayloadModelPins() {
	}

	/**
	 * @param here   the package this node has under an nsURI, or
	 *               {@code null}
	 * @param handIn hands one Ecore document to the broker and answers its
	 *               fingerprint, or empty when the broker takes no models
	 * @return why the contract cannot go, or empty when it can
	 */
	static Optional<String> pin(ServiceInterface contract, Function<String, EPackage> here,
			Function<byte[], Optional<String>> handIn) {
		for (EPackage ePackage : packagesOf(contract, here)) {
			byte[] ecore;
			try {
				ecore = ecoreOf(ePackage);
			} catch (IOException | RuntimeException unwritable) {
				LOG.log(Level.WARNING, "[DDSR-Client] the payload model " + ePackage.getNsURI()
						+ " could not be written; the contract goes without it", unwritable);
				continue;
			}
			Optional<String> fingerprint = handIn.apply(ecore);
			if (fingerprint.isEmpty()) {
				return Optional.empty();
			}
			Optional<String> pinned = ContractPins.pinOf(contract, ePackage.getNsURI());
			if (pinned.isPresent() && !pinned.get().equals(fingerprint.get())) {
				return Optional.of(contract.getName() + " pins " + ePackage.getNsURI() + " at " + pinned.get()
						+ ", but the package this node has is " + fingerprint.get());
			}
			if (pinned.isEmpty()) {
				// This package only: the fingerprint says nothing about another one.
				ContractPins.pin(contract,
						nsURI -> nsURI.equals(ePackage.getNsURI()) ? fingerprint : Optional.empty());
			}
		}
		return Optional.empty();
	}

	/** The packages of the slots, then those the contract pins beside them and this node has. */
	private static Collection<EPackage> packagesOf(ServiceInterface contract, Function<String, EPackage> here) {
		Map<String, EPackage> packages = ContractPins.packagesOf(contract);
		for (ModelReference model : contract.getModels()) {
			String nsURI = model.getNsURI();
			if (nsURI == null || nsURI.isBlank() || model.getFingerprint() == null || packages.containsKey(nsURI)
					|| EcorePackage.eNS_URI.equals(nsURI) || ServicesPackage.eNS_URI.equals(nsURI)) {
				continue;
			}
			EPackage ePackage = here.apply(nsURI);
			// A pin carries a root package with everything in it; a nested
			// one has no document of its own.
			if (ePackage != null && ePackage.getESuperPackage() == null) {
				packages.put(nsURI, ePackage);
			}
		}
		return packages.values();
	}

	/**
	 * A package as the Ecore document that defines it.
	 *
	 * <p>A copy, written into a resource under the package's nsURI - the
	 * URI a generated package lives under. The copy's references may
	 * still point at the original classes; under the same URI they are
	 * written as fragments ({@code #//Contact}) and read back as
	 * references inside the document, as in the .ecore the package was
	 * generated from. The broker then computes exactly the fingerprint
	 * fennec EMF generated. Under another URI it would hash proxies and
	 * get another one; and the package's own resource cannot simply be
	 * saved - under OSGi it is a plain resource that saves nothing.
	 *
	 * <p>A reference into another package is written with that package's
	 * full nsURI, never relative to this one (#374): EMF would write
	 * {@code ../../types/1.0#//Uint16} for a package on the same host, the
	 * broker reads the document under another URI, the proxy then points
	 * elsewhere, and fp1 - which keys a proxy by its URI - comes out
	 * different from the generated fingerprint.
	 */
	static byte[] ecoreOf(EPackage ePackage) throws IOException {
		return PinnedModels.ecoreOf(ePackage);
	}
}
