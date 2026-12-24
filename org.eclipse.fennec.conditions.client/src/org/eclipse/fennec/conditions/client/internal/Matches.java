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

package org.eclipse.fennec.conditions.client.internal;

import org.eclipse.fennec.conditions.ConditionsFactory;
import org.eclipse.fennec.conditions.ServiceMatch;

/**
 * An entry of a condition as a configuration writes it:
 * {@code InstallmentPlan;minimum=2;filter=(payment.scheme=card)}. The
 * filter comes last, because it may contain anything.
 */
final class Matches {

	private static final String MINIMUM = "minimum=";

	private static final String FILTER = "filter=";

	private Matches() {
		// no instances
	}

	static ServiceMatch parse(String entry) {
		ServiceMatch match = ConditionsFactory.eINSTANCE.createServiceMatch();
		String rest = entry.strip();
		int end = rest.indexOf(';');
		match.setContract((end < 0 ? rest : rest.substring(0, end)).strip());
		while (end >= 0) {
			rest = rest.substring(end + 1).strip();
			if (rest.startsWith(FILTER)) {
				match.setFilter(rest.substring(FILTER.length()).strip());
				return match;
			}
			end = rest.indexOf(';');
			String part = (end < 0 ? rest : rest.substring(0, end)).strip();
			if (!part.startsWith(MINIMUM)) {
				throw new IllegalArgumentException("'" + part + "' in '" + entry
						+ "' is neither minimum=<number> nor filter=<LDAP filter>");
			}
			try {
				match.setMinimum(Integer.parseInt(part.substring(MINIMUM.length()).strip()));
			} catch (NumberFormatException noNumber) {
				throw new IllegalArgumentException("'" + part + "' in '" + entry + "' has no number", noNumber);
			}
		}
		return match;
	}
}
