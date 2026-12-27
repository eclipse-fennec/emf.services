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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.net.URLEncoder;

import jakarta.ws.rs.client.WebTarget;

/**
 * Values in a URL, so that what arrives is what was passed.
 *
 * <p>The client API reads a query value as part of a template that may be
 * encoded already: braces are a variable, {@code %41} is an {@code A}, and
 * a plus sign stays one, which the other side reads as a space. A value
 * encoded completely beforehand is left alone.
 */
final class UrlValues {

	private UrlValues() {
	}

	/** The parameter with these values, one each; none adds nothing. */
	static WebTarget query(WebTarget target, String name, Object... values) {
		if (values.length == 0) {
			return target;
		}
		Object[] encoded = new Object[values.length];
		for (int i = 0; i < values.length; i++) {
			encoded[i] = encode(String.valueOf(values[i]));
		}
		return target.queryParam(encode(name), encoded);
	}

	/** The value as the next segment of the path; a slash in it does not end the segment. */
	static WebTarget segment(WebTarget target, String value) {
		return target.path("{segment}").resolveTemplate("segment", value);
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, UTF_8).replace("+", "%20");
	}
}
