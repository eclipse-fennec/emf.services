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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.ServiceOperationFlavor;

/**
 * The routes of one flavor, read once and matched for every request.
 *
 * <p>A path is taken as it was sent and split before it is decoded, so a
 * value that contains a slash stays the value of its segment. A segment
 * that stands for a value is never empty: {@code DELETE /persons/} is not
 * {@code DELETE /persons} where {@code DELETE /persons/{id}} exists.
 */
public final class RestRoutes {

	private static final Pattern TEMPLATE_VARIABLE = Pattern.compile("\\{([^}/]+)\\}");

	/** One operation: a pattern for each segment, and the names of what they capture. */
	private record Route(RestOperationFlavor operationFlavor, String method, List<Pattern> segments,
			List<List<String>> names, int literals) {
	}

	private final List<Route> routes = new ArrayList<>();

	private RestRoutes(RestFlavor flavor) {
		for (ServiceOperationFlavor candidate : flavor == null ? List.<ServiceOperationFlavor>of()
				: flavor.getOperationFlavors()) {
			if (candidate instanceof RestOperationFlavor rest) {
				routes.add(compiled(rest));
			}
		}
	}

	public static RestRoutes of(RestFlavor flavor) {
		return new RestRoutes(flavor);
	}

	/**
	 * The operation that answers {@code httpMethod rawPath}.
	 *
	 * @param rawPath the path below the flavor's mount point, still encoded
	 */
	public Optional<RestRoute> match(String httpMethod, String rawPath) {
		if (httpMethod == null) {
			return Optional.empty();
		}
		List<String> requested = new ArrayList<>();
		try {
			for (String segment : segmentsOf(rawPath)) {
				// Not a form: a plus is a plus.
				requested.add(URLDecoder.decode(segment.replace("+", "%2B"), UTF_8));
			}
		} catch (IllegalArgumentException malformed) {
			return Optional.empty();
		}
		boolean trailingSlash = rawPath != null && rawPath.length() > 1 && rawPath.endsWith("/");
		if (trailingSlash && valueIsMissing(httpMethod, requested)) {
			return Optional.empty();
		}
		Route best = null;
		Map<String, String> captured = null;
		for (Route route : routes) {
			if (!route.method().equalsIgnoreCase(httpMethod) || best != null && route.literals() <= best.literals()) {
				continue;
			}
			Map<String, String> variables = capture(route, requested);
			if (variables != null) {
				best = route;
				captured = variables;
			}
		}
		return best == null ? Optional.empty() : Optional.of(new RestRoute(best.operationFlavor(), captured));
	}

	/** Whether the slash at the end is where a route has a value, and there is none. */
	private boolean valueIsMissing(String httpMethod, List<String> requested) {
		List<String> withValue = new ArrayList<>(requested);
		withValue.add("value");
		return routes.stream().anyMatch(route -> route.method().equalsIgnoreCase(httpMethod)
				&& !route.names().isEmpty() && !route.names().get(route.names().size() - 1).isEmpty()
				&& capture(route, withValue) != null);
	}

	private static Route compiled(RestOperationFlavor operationFlavor) {
		HttpMethod method = operationFlavor.getMethod() != null ? operationFlavor.getMethod() : HttpMethod.GET;
		List<Pattern> segments = new ArrayList<>();
		List<List<String>> names = new ArrayList<>();
		int literals = 0;
		for (String segment : segmentsOf(operationFlavor.getPath())) {
			List<String> named = new ArrayList<>();
			StringBuilder regex = new StringBuilder();
			Matcher variables = TEMPLATE_VARIABLE.matcher(segment);
			int at = 0;
			while (variables.find()) {
				regex.append(Pattern.quote(segment.substring(at, variables.start()))).append("(.+)");
				named.add(variables.group(1));
				at = variables.end();
			}
			regex.append(Pattern.quote(segment.substring(at)));
			segments.add(Pattern.compile(regex.toString(), Pattern.DOTALL));
			names.add(named);
			if (!segment.startsWith("{")) {
				literals++;
			}
		}
		return new Route(operationFlavor, method.getLiteral(), segments, names, literals);
	}

	/** {@code null} when the route does not match, the captures otherwise. */
	private static Map<String, String> capture(Route route, List<String> requested) {
		if (route.segments().size() != requested.size()) {
			return null;
		}
		Map<String, String> captured = new LinkedHashMap<>();
		for (int i = 0; i < requested.size(); i++) {
			Matcher match = route.segments().get(i).matcher(requested.get(i));
			if (!match.matches()) {
				return null;
			}
			List<String> names = route.names().get(i);
			for (int group = 0; group < names.size(); group++) {
				captured.put(names.get(group), match.group(group + 1));
			}
		}
		return captured;
	}

	/** The segments of a path without its slash at either end; none for the base itself. */
	private static List<String> segmentsOf(String path) {
		if (path == null || path.isBlank() || "/".equals(path)) {
			return List.of();
		}
		String from = path.startsWith("/") ? path.substring(1) : path;
		return List.of((from.endsWith("/") ? from.substring(0, from.length() - 1) : from).split("/", -1));
	}
}
