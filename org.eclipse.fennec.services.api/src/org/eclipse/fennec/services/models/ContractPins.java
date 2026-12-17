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

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.fennec.services.ModelReference;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;

/**
 * A contract is pinned when it is made (#359).
 *
 * <p>A contract pins each package its slots are typed with by nsURI and
 * {@code fp1}, and the pins are part of its sd1. So whoever makes a
 * contract pins it right away: then its address is the same before and
 * after it is published, and a copy of it is the same contract. The
 * fingerprint is known before anything is sent - every {@code EPackage}
 * service carries it as {@code emf.fingerprint}, generated ones from
 * their configurator and dynamic ones from emf.osgi - and the broker
 * computes the same value when the package is handed in.
 */
public final class ContractPins {

	/** The service property of an EPackage service that names its nsURI. */
	public static final String NS_URI_PROPERTY = "emf.nsURI";

	/** The service property of an EPackage service that carries its fingerprint. */
	public static final String FINGERPRINT_PROPERTY = "emf.fingerprint";

	private ContractPins() {
	}

	/**
	 * Pins every package of the contract that it does not pin yet.
	 *
	 * @param fingerprintOf the fingerprint of a package by its nsURI, or
	 *                      empty when it is not known; such a package
	 *                      stays unpinned
	 * @return the contract, for chaining
	 */
	public static ServiceInterface pin(ServiceInterface contract, Function<String, Optional<String>> fingerprintOf) {
		for (String nsURI : packagesOf(contract).keySet()) {
			if (pinOf(contract, nsURI).isEmpty()) {
				fingerprintOf.apply(nsURI).ifPresent(fingerprint -> {
					ModelReference model = ServicesFactory.eINSTANCE.createModelReference();
					model.setNsURI(nsURI);
					model.setFingerprint(fingerprint);
					contract.getModels().add(model);
				});
			}
		}
		return contract;
	}

	/** The fingerprint the contract pins a package with, if it pins it. */
	public static Optional<String> pinOf(ServiceInterface contract, String nsURI) {
		return contract.getModels().stream()
				.filter(model -> nsURI.equals(model.getNsURI()))
				.map(ModelReference::getFingerprint)
				.findFirst();
	}

	/**
	 * The fingerprints of the packages registered as {@code EPackage}
	 * services in this framework, read from {@code emf.fingerprint}.
	 */
	public static Function<String, Optional<String>> registered(BundleContext context) {
		return nsURI -> {
			Collection<ServiceReference<EPackage>> references;
			try {
				references = context.getServiceReferences(EPackage.class,
						"(" + NS_URI_PROPERTY + "=" + escape(nsURI) + ")");
			} catch (InvalidSyntaxException | IllegalStateException unusable) {
				return Optional.empty();
			}
			return references.stream()
					.map(reference -> reference.getProperty(FINGERPRINT_PROPERTY))
					.filter(String.class::isInstance)
					.map(String.class::cast)
					.findFirst();
		};
	}

	/**
	 * The packages the contract's slots are typed with and this side has,
	 * by nsURI: the root package of each, Ecore's and the registry's own
	 * left out - they are on every node.
	 */
	public static Map<String, EPackage> packagesOf(ServiceInterface contract) {
		Map<String, EPackage> packages = new LinkedHashMap<>();
		for (ServiceOperation operation : contract.getOperations()) {
			add(packages, operation.getReturnValue());
			for (Parameter parameter : operation.getParameters()) {
				add(packages, parameter);
			}
		}
		return packages;
	}

	private static void add(Map<String, EPackage> packages, Parameter slot) {
		EClassifier type = slot == null ? null : slot.getEType();
		if (type == null || type.eIsProxy() || type.getEPackage() == null) {
			return;
		}
		EPackage ePackage = type.getEPackage();
		while (ePackage.getESuperPackage() != null) {
			ePackage = ePackage.getESuperPackage();
		}
		if (ePackage.getNsURI() != null && !EcorePackage.eNS_URI.equals(ePackage.getNsURI())
				&& !ServicesPackage.eNS_URI.equals(ePackage.getNsURI())) {
			packages.putIfAbsent(ePackage.getNsURI(), ePackage);
		}
	}

	private static String escape(String value) {
		StringBuilder escaped = new StringBuilder();
		for (char c : value.toCharArray()) {
			if (c == '\\' || c == '(' || c == ')' || c == '*') {
				escaped.append('\\');
			}
			escaped.append(c);
		}
		return escaped.toString();
	}
}
