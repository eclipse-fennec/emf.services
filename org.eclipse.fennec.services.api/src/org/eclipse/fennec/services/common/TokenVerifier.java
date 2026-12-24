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

package org.eclipse.fennec.services.common;

import org.eclipse.fennec.services.Principal;

/**
 * A bearer token in, the verified principal out (#345) — for a path that
 * receives a token where no JAX-RS filter stands in front of it: a call
 * that arrives over messaging carries its token in the envelope.
 *
 * <p>The seam lives here, not in the security bundle, so a node that
 * serves only open contracts does not need that bundle: a distribution
 * binds whatever implementation is registered, and without one refuses
 * every call that demands a caller rather than letting it through. The
 * decision on the principal is {@link CallGuard}'s.
 */
public interface TokenVerifier {

	/**
	 * Verifies a compact JWT and says who it stands for.
	 *
	 * @param token the token as it arrived, without a {@code Bearer} prefix
	 * @return the verified principal, with the scopes the token carried
	 * @throws IllegalArgumentException when the token is not accepted; the
	 *         message is for the log, never for the caller
	 * @throws IllegalStateException when the token cannot be judged now, for
	 *         one because the issuer's signing keys are not to be had; the
	 *         call is refused as {@link CallGuard#UNAVAILABLE}
	 */
	Principal verify(String token);
}
