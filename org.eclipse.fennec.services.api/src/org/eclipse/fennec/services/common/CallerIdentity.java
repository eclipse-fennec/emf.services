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
 * This node as a caller: the verified principal a call from here would
 * arrive with at a provider (#340).
 *
 * <p>Over the network a node shows a token for the provider's audience,
 * and the provider verifies it. A call to a service in the same framework
 * skips the network but not the check: it asks this for the principal and
 * holds the operation's requirement against it, exactly as the provider
 * would.
 *
 * <p>Registered only where a node has both a token source and a verifier
 * — on an open node there is none, and a call that demands a caller is
 * then made over the network as before.
 */
public interface CallerIdentity {

	/**
	 * The principal this node is for {@code audience}, verified.
	 *
	 * @param audience the audience of the provider's bearer scheme, or
	 *                 {@code null} when it names none
	 * @throws IllegalStateException when no token could be had or the
	 *         token did not verify
	 */
	Principal principal(String audience);
}
