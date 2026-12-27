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

package org.eclipse.fennec.services.security.jwt.internal;

import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.common.LocalServices;
import org.eclipse.fennec.services.common.TokenVerifier;
import org.eclipse.fennec.services.security.jwt.JwtVerifier;
import org.eclipse.fennec.services.security.jwt.JwtVerifier.KeysUnavailableException;
import org.eclipse.fennec.services.security.jwt.JwtVerifier.TokenRejectedException;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;

/**
 * This node's {@link JwtVerifier} behind the neutral seam (#345), for the
 * paths that receive a token without a JAX-RS filter in front of them.
 * There only where the verifier is — which is there only with an issuer.
 */
@Component
public final class JwtTokenVerifier implements TokenVerifier {

	@Reference(target = LocalServices.TARGET)
	JwtVerifier verifier;

	@Override
	public Principal verify(String token) {
		try {
			return verifier.verify(token).model();
		} catch (KeysUnavailableException unavailable) {
			throw new IllegalStateException(unavailable.getMessage(), unavailable);
		} catch (TokenRejectedException rejected) {
			throw new IllegalArgumentException(rejected.getMessage(), rejected);
		}
	}
}
