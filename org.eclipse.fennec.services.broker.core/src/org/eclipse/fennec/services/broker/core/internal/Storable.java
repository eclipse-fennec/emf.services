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

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.util.EcoreUtil;

/**
 * Whether the snapshot can hold a document, asked before it enters the
 * registry.
 *
 * <p>The registry is one file. A document in it that cannot be written
 * would stop every later change of everybody, so it is refused here, with
 * the reason, to the one who sent it.
 */
final class Storable {

	private Storable() {
		// no instances
	}

	/**
	 * @param entering what is about to become part of the registry, each
	 *                 with everything below it
	 * @return what cannot be written, or empty
	 */
	static Optional<String> problem(Collection<? extends EObject> entering) {
		for (EObject root : entering) {
			List<EObject> elements = new ArrayList<>();
			elements.add(root);
			root.eAllContents().forEachRemaining(elements::add);
			for (EObject element : elements) {
				String problem = problemOf(element, entering);
				if (problem != null) {
					return Optional.of(problem);
				}
			}
		}
		return Optional.empty();
	}

	private static String problemOf(EObject element, Collection<? extends EObject> entering) {
		for (EStructuralFeature feature : element.eClass().getEAllStructuralFeatures()) {
			if (feature.isTransient() || feature.isDerived() || !element.eIsSet(feature)) {
				continue;
			}
			Object value = element.eGet(feature, false);
			for (Object single : value instanceof List<?> many ? many : List.of(value)) {
				if (feature instanceof EAttribute && single instanceof String text && !isXmlText(text)) {
					return element.eClass().getName() + "." + feature.getName()
							+ " holds a character that XML 1.0 cannot carry";
				}
				if (feature instanceof EReference reference && !reference.isContainment()
						&& single instanceof EObject target && !hasPlace(target, entering)) {
					return element.eClass().getName() + "." + feature.getName() + " names a "
							+ target.eClass().getName() + " that is in neither the document nor the registry";
				}
			}
		}
		return null;
	}

	/** A target has an address when it is a proxy, lives in a resource, or enters together with this. */
	private static boolean hasPlace(EObject target, Collection<? extends EObject> entering) {
		if (target.eIsProxy() || target.eResource() != null) {
			return true;
		}
		for (EObject root : entering) {
			if (EcoreUtil.isAncestor(root, target)) {
				return true;
			}
		}
		return false;
	}

	/** Whether every character may stand in an XML 1.0 document. */
	static boolean isXmlText(String text) {
		return text.codePoints().allMatch(c -> c == 0x9 || c == 0xA || c == 0xD || c >= 0x20 && c <= 0xD7FF
				|| c >= 0xE000 && c <= 0xFFFD || c >= 0x10000);
	}
}
