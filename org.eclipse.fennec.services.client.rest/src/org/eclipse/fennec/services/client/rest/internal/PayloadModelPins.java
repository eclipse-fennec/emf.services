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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.emf.ecore.xmi.impl.URIHandlerImpl;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.models.ContractPins;

/**
 * A provider's half of payload models (#256): before a contract goes to
 * the broker, every package its slots are typed with is handed in.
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
	 * @param handIn hands one Ecore document to the broker and answers its
	 *               fingerprint, or empty when the broker takes no models
	 * @return why the contract cannot go, or empty when it can
	 */
	static Optional<String> pin(ServiceInterface contract, Function<byte[], Optional<String>> handIn) {
		for (EPackage ePackage : ContractPins.packagesOf(contract).values()) {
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
				ContractPins.pin(contract, nsURI -> fingerprint);
			}
		}
		return Optional.empty();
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
	/**
	 * A reference inside the document as its fragment, every other one as
	 * it is: nothing relative to the document's URI.
	 */
	private static final class Absolute extends URIHandlerImpl {
		@Override
		public URI deresolve(URI uri) {
			if (baseURI != null && uri.hasFragment() && uri.trimFragment().equals(baseURI)) {
				return URI.createURI("#" + uri.fragment());
			}
			return uri;
		}
	}

	static byte[] ecoreOf(EPackage ePackage) throws IOException {
		Resource resource = new EcoreResourceFactoryImpl().createResource(URI.createURI(ePackage.getNsURI()));
		new ResourceSetImpl().getResources().add(resource);
		resource.getContents().add(EcoreUtil.copy(ePackage));
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		resource.save(out, Map.of(XMLResource.OPTION_URI_HANDLER, new Absolute()));
		return out.toByteArray();
	}
}
