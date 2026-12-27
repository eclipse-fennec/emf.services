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
package org.eclipse.fennec.services.broker.core.internal;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.fennec.services.ModelReference;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.models.ModelDocument;

/**
 * Which payload models are needed: pinned by a contract, or named by one
 * without a pin, which is every version. A consumer fetches what such a
 * model refers to as well, so that counts too ({@link #with}).
 */
final class ModelsInUse {

	/** A reference into another package, as an Ecore document writes it. */
	private static final Pattern REFERENCE = Pattern.compile("[\"\\s]([^\"\\s#]+)#//");

	private final Set<String> pinned = new HashSet<>();

	private final Set<String> anyVersion = new HashSet<>();

	static ModelsInUse of(Collection<ServiceInterface> contracts) {
		ModelsInUse used = new ModelsInUse();
		for (ServiceInterface contract : contracts) {
			Set<String> unpinned = PayloadModels.typedWith(contract);
			for (ModelReference model : contract.getModels()) {
				if (model.getFingerprint() == null || model.getFingerprint().isBlank()) {
					used.anyVersion.add(model.getNsURI());
				} else {
					used.pinned.add(key(model.getNsURI(), model.getFingerprint()));
				}
				unpinned.remove(model.getNsURI());
			}
			used.anyVersion.addAll(unpinned);
		}
		return used;
	}

	static String key(String nsURI, String fingerprint) {
		return nsURI + "|" + fingerprint;
	}

	/** Adds what the used ones of these models refer to, and so on. */
	ModelsInUse with(Collection<ModelDocument> known) {
		List<ModelDocument> open = new ArrayList<>(known);
		List<ModelDocument> next = new ArrayList<>();
		do {
			next.clear();
			open.removeIf(document -> contains(document.nsURI(), document.fingerprint()) && next.add(document));
			for (ModelDocument document : next) {
				Matcher references = REFERENCE.matcher(new String(document.ecore(), StandardCharsets.UTF_8));
				while (references.find()) {
					anyVersion.add(references.group(1).replace("&amp;", "&"));
				}
			}
		} while (!next.isEmpty());
		return this;
	}

	boolean contains(String nsURI, String fingerprint) {
		return anyVersion.contains(nsURI) || pinned.contains(key(nsURI, fingerprint));
	}
}
