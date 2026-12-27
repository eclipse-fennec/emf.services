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

package org.eclipse.fennec.services.flavor.rest;

import java.util.Map;
import java.util.Optional;

import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;

/**
 * Which operation of a flavor serves a request, and what the path
 * template captured.
 *
 * <p>The counterpart of {@link RestPlacement}: a consumer builds a URL
 * from method and path, a provider reads the operation back out of one.
 * Both from the same flavor, so a route that a consumer can address is
 * one a provider answers.
 *
 * <p>More specific paths win. {@code /persons/{id}} and {@code /persons}
 * both match {@code GET /persons/42} in the sense that the first has a
 * variable where the second has nothing, so matching counts literal
 * segments rather than taking the first hit — otherwise the declaration
 * order in a document would decide what an endpoint does.
 */
public final class RestRoute {

	private final RestOperationFlavor operationFlavor;
	private final Map<String, String> pathVariables;

	RestRoute(RestOperationFlavor operationFlavor, Map<String, String> pathVariables) {
		this.operationFlavor = operationFlavor;
		this.pathVariables = pathVariables;
	}

	public RestOperationFlavor operationFlavor() {
		return operationFlavor;
	}

	/** What the {@code {name}} segments of the matched path captured, decoded; none is empty. */
	public Map<String, String> pathVariables() {
		return pathVariables;
	}

	/**
	 * The operation of this flavor that answers {@code httpMethod path},
	 * with the path taken relative to the flavor's own mount point. Whoever
	 * asks more than once compiles the flavor's {@link RestRoutes} first.
	 */
	public static Optional<RestRoute> match(RestFlavor flavor, String httpMethod, String rawPath) {
		return RestRoutes.of(flavor).match(httpMethod, rawPath);
	}
}
