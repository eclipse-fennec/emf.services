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

package org.eclipse.fennec.conditions.fingerprint;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionExpression;
import org.eclipse.fennec.conditions.ConditionProperty;
import org.eclipse.fennec.conditions.ExpectedCondition;
import org.eclipse.fennec.conditions.ExpectedReport;
import org.eclipse.fennec.conditions.ServiceMatch;

/**
 * Whether two definitions say the same: {@code cd1:} and the SHA-256 of a
 * canonical form, equal in Java and TypeScript.
 *
 * <pre>
 * C|holdSeconds=&lt;n&gt;
 *   all|&lt;contract&gt;|filter=&lt;filter&gt;|minimum=&lt;n&gt;
 *   c|&lt;id&gt;
 *   none|&lt;contract&gt;|filter=&lt;filter&gt;|minimum=&lt;n&gt;
 *   p|&lt;name&gt;|value=&lt;value&gt;
 *   r|&lt;name&gt;[|by=&lt;subject&gt;|of=&lt;issuer&gt;]...
 *   x|&lt;name&gt;|expression=&lt;expression&gt;
 * </pre>
 *
 * The lines after the first are sorted by their UTF-16 code units, joined
 * with {@code \n}, without one at the end. In every text {@code \ | LF CR}
 * are written as {@code \\ \| \n \r}; an unset text is empty, and so is a
 * blank filter. The reporters within a line are sorted the same way. Left
 * out are the id, which stands beside the fingerprint, and the description,
 * which decides nothing. The tag freezes the algorithm: another one gets
 * another tag.
 */
public final class ConditionFingerprint {

	/** Scheme tag, prefixed to every fingerprint. */
	public static final String SCHEME = "cd1";

	private ConditionFingerprint() {
	}

	/** The fingerprint of a definition, or {@code null} for none. */
	public static String fingerprint(ConditionDefinition definition) {
		if (definition == null) {
			return null;
		}
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256")
					.digest(canonicalForm(definition).getBytes(StandardCharsets.UTF_8));
			return SCHEME + ":" + HexFormat.of().formatHex(hash);
		} catch (NoSuchAlgorithmException impossible) {
			// Every JRE has it.
			throw new IllegalStateException("SHA-256 unavailable", impossible);
		}
	}

	/** The text the fingerprint is taken of, for finding out why two differ. */
	public static String canonicalForm(ConditionDefinition definition) {
		List<String> lines = new ArrayList<>();
		for (ServiceMatch match : definition.getMatchAll()) {
			lines.add("  all|" + match(match));
		}
		for (ServiceMatch match : definition.getMatchNone()) {
			lines.add("  none|" + match(match));
		}
		for (ConditionProperty property : definition.getProperties()) {
			lines.add("  p|" + escaped(property.getName()) + "|value=" + escaped(property.getValue()));
		}
		for (ConditionExpression expression : definition.getExpressions()) {
			lines.add("  x|" + escaped(expression.getName()) + "|expression=" + escaped(expression.getExpression()));
		}
		for (ExpectedReport report : definition.getReports()) {
			lines.add("  r|" + escaped(report.getName()) + report.getReporters().stream()
					.map(by -> "|by=" + escaped(by.getSubject()) + "|of=" + escaped(by.getIssuer())).sorted()
					.collect(Collectors.joining()));
		}
		for (ExpectedCondition expected : definition.getConditions()) {
			lines.add("  c|" + escaped(expected.getId()));
		}
		Collections.sort(lines);
		lines.add(0, "C|holdSeconds=" + definition.getHoldSeconds());
		return String.join("\n", lines);
	}

	private static String match(ServiceMatch match) {
		String filter = match.getFilter();
		return escaped(match.getContract()) + "|filter=" + (filter == null || filter.isBlank() ? "" : escaped(filter))
				+ "|minimum=" + match.getMinimum();
	}

	private static String escaped(String text) {
		return text == null ? ""
				: text.replace("\\", "\\\\").replace("|", "\\|").replace("\n", "\\n").replace("\r", "\\r");
	}
}
