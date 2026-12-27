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

import java.net.URI;
import java.net.URISyntaxException;

/**
 * Where a deployment is reached, taken apart into what a flavor says about
 * it: its host, and the path in front of what the deployment mounts.
 *
 * @param host {@code scheme://host[:port]}
 * @param path the path, without a slash at its end; empty for none
 */
public record PublicUrl(String host, String path) {

	/**
	 * Reads a configured address. Checked where it is read, because an
	 * address that is none would be announced all the same and fail with
	 * every consumer.
	 *
	 * @param setting what it is configured as, for the message
	 * @throws IllegalArgumentException where it is no absolute URL
	 */
	public static PublicUrl of(String configured, String setting) {
		URI url;
		try {
			url = new URI(configured == null ? "" : configured.strip());
		} catch (URISyntaxException malformed) {
			throw new IllegalArgumentException(setting + " is not a URL: '" + configured + "'", malformed);
		}
		if (url.getScheme() == null || url.getRawAuthority() == null) {
			throw new IllegalArgumentException(
					setting + " has to be an absolute URL such as http://host:9091/services, got '" + configured + "'");
		}
		String path = url.getRawPath() == null ? "" : url.getRawPath();
		while (path.endsWith("/")) {
			path = path.substring(0, path.length() - 1);
		}
		return new PublicUrl(url.getScheme() + "://" + url.getRawAuthority(), path);
	}

	/** The path of something mounted at {@code mountPath}, as a consumer sees it. */
	public String pathOf(String mountPath) {
		if (mountPath == null || mountPath.isBlank() || mountPath.equals("/")) {
			return path;
		}
		return path + (mountPath.startsWith("/") ? "" : "/") + mountPath;
	}
}
