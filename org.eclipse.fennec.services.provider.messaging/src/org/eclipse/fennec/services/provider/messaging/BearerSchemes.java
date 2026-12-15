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

package org.eclipse.fennec.services.provider.messaging;

import org.eclipse.fennec.services.BearerTokenScheme;
import org.eclipse.fennec.services.MessagingFlavor;
import org.eclipse.fennec.services.SecuritySchemeKind;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.common.SecurityRequirements;

/**
 * The bearer scheme a node that serves over messaging checks its callers
 * with (#345), written into the flavor it serves.
 *
 * <p>The issuer a node trusts is a deployment fact: a contract document
 * written once cannot carry it, and an exported interface has no document
 * at all. Both the generic distribution and Remote Service Admin's
 * messaging providers therefore take it from their configuration and say
 * it here — the same scheme in both, so that a caller learns which token
 * to bring and the dispatcher knows that it is to check one.
 */
public final class BearerSchemes {

	private BearerSchemes() {
	}

	/**
	 * Adds a scheme named {@code bearer} for the issuer, unless the issuer
	 * is empty (no scheme: the node checks no tokens) or the flavor names a
	 * bearer scheme already (left as its author wrote it).
	 *
	 * @return whether the flavor names a bearer scheme now
	 */
	public static boolean announce(MessagingFlavor flavor, String issuer, String[] audiences, String jwksUri,
			String scopeClaim) {
		if (SecurityRequirements.bearerScheme(flavor) != null) {
			return true;
		}
		if (issuer == null || issuer.isBlank()) {
			return false;
		}
		BearerTokenScheme bearer = ServicesFactory.eINSTANCE.createBearerTokenScheme();
		bearer.setName("bearer");
		bearer.setKind(SecuritySchemeKind.BEARER_TOKEN);
		bearer.setIssuer(issuer.strip());
		for (String audience : audiences == null ? new String[0] : audiences) {
			if (audience != null && !audience.isBlank()) {
				bearer.getAudiences().add(audience.strip());
			}
		}
		bearer.setJwksUri(jwksUri == null || jwksUri.isBlank() ? null : jwksUri.strip());
		bearer.setScopeClaim(scopeClaim == null || scopeClaim.isBlank() ? null : scopeClaim.strip());
		flavor.getSecuritySchemes().add(bearer);
		return true;
	}
}
