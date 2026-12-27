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

package org.eclipse.fennec.services.models;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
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

/**
 * What a {@link ModelSource} does with a package it reads from somewhere
 * else (#354): check it, write it, keep it.
 *
 * <p>The somewhere else is a {@link Read} - the Model Atlas over REST, or
 * in the same framework through its services. Whatever it answers, the
 * fingerprint of the {@link ModelDocument} is computed here over the
 * package and never taken on trust; a pinned question answered with
 * another version is no answer.
 *
 * <p>A pinned answer is kept: content named by its fingerprint does not
 * change. An unpinned one is asked every time.
 */
public final class PinnedModels {

	private static final Logger LOG = Logger.getLogger(PinnedModels.class.getName());

	/** A package as the source found it, with the version it gives it, if any. */
	public record Found(EPackage ePackage, String version) {
	}

	/**
	 * One read at the source.
	 *
	 * <p>Empty when it has no such package, or not in the pinned version.
	 * A source that cannot answer at all throws; that is logged here and
	 * is no answer either.
	 */
	@FunctionalInterface
	public interface Read {
		Optional<Found> read(String nsURI, String fingerprint);
	}

	private final Read source;
	private final Function<EPackage, String> fingerprints;
	private final String origin;

	/** nsURI + " " + fingerprint. */
	private final Map<String, ModelDocument> pinned = new ConcurrentHashMap<>();

	/**
	 * @param source       where the packages come from
	 * @param fingerprints the fingerprint of a package, as the broker computes it
	 * @param origin       what a document says it came from, e.g. {@code atlas demo/release}
	 */
	public PinnedModels(Read source, Function<EPackage, String> fingerprints, String origin) {
		this.source = source;
		this.fingerprints = fingerprints;
		this.origin = origin;
	}

	/** The origin documents from this source carry. */
	public String origin() {
		return origin;
	}

	/** The model the source holds under this nsURI, in this version when one is named. */
	public Optional<ModelDocument> resolve(String nsURI, String fingerprint) {
		if (nsURI == null || nsURI.isBlank()) {
			return Optional.empty();
		}
		if (fingerprint != null) {
			ModelDocument known = pinned.get(nsURI + " " + fingerprint);
			if (known != null) {
				return Optional.of(known);
			}
		}
		Optional<Found> answer;
		try {
			answer = source.read(nsURI, fingerprint);
		} catch (RuntimeException unreachable) {
			LOG.log(Level.WARNING, "[DDSR] the " + origin + " could not answer for " + nsURI + ": "
					+ unreachable.getMessage(), unreachable);
			return Optional.empty();
		}
		if (answer == null || answer.isEmpty() || answer.get().ePackage() == null) {
			return Optional.empty();
		}
		EPackage ePackage = answer.get().ePackage();
		String computed = fingerprints.apply(ePackage);
		if (computed == null || computed.isBlank()) {
			LOG.warning(() -> "[DDSR] no fingerprint could be computed for " + nsURI + " from the " + origin);
			return Optional.empty();
		}
		if (fingerprint != null && !fingerprint.equals(computed)) {
			LOG.warning(() -> "[DDSR] the " + origin + " answered " + nsURI + " at " + fingerprint + " with "
					+ computed);
			return Optional.empty();
		}
		ModelDocument document;
		try {
			String version = answer.get().version();
			document = new ModelDocument(nsURI, computed, ecoreOf(ePackage),
					origin + (version == null || version.isBlank() ? "" : " version " + version));
		} catch (IOException unwritable) {
			LOG.log(Level.WARNING, "[DDSR] the payload model " + nsURI + " from the " + origin
					+ " could not be written", unwritable);
			return Optional.empty();
		}
		pinned.putIfAbsent(nsURI + " " + computed, document);
		return Optional.of(document);
	}

	/**
	 * The Ecore document of a package, written as a copy under its nsURI:
	 * the references inside it become fragments of that one document, and
	 * whoever reads it computes the fingerprint computed here.
	 *
	 * <p>A reference into another package is written with that package's
	 * full nsURI, never relative to this one (#374): EMF would write
	 * {@code ../../types/1.0#//Uint16} for a package on the same host, and
	 * whoever reads the document under another URI would look elsewhere.
	 */
	public static byte[] ecoreOf(EPackage ePackage) throws IOException {
		Resource resource = new EcoreResourceFactoryImpl().createResource(URI.createURI(ePackage.getNsURI()));
		// the handler of a resource is told the document's URI only in a set
		new ResourceSetImpl().getResources().add(resource);
		resource.getContents().add(EcoreUtil.copy(ePackage));
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		resource.save(bytes, Map.of(XMLResource.OPTION_URI_HANDLER, new Absolute()));
		return bytes.toByteArray();
	}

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
}
