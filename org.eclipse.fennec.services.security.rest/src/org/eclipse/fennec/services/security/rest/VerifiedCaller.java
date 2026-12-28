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
package org.eclipse.fennec.services.security.rest;

import java.security.Principal;
import java.util.Objects;

import org.eclipse.fennec.services.common.CallPrincipal;
import org.eclipse.fennec.services.security.jwt.VerifiedPrincipal;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.SecurityContext;

/**
 * A caller a filter has verified, as the rest of a request sees it — the
 * same whether a token or a certificate proved who it is.
 */
public final class VerifiedCaller implements SecurityContext {

	private final VerifiedPrincipal principal;
	private final String scheme;
	private final boolean secure;

	private VerifiedCaller(VerifiedPrincipal principal, String scheme, boolean secure) {
		this.principal = Objects.requireNonNull(principal, "principal");
		this.scheme = scheme;
		this.secure = secure;
	}

	/**
	 * Lets the request go on as this principal. It is handed on three ways,
	 * for three readers: as the request property
	 * {@link SecurityNames#REQUEST_PRINCIPAL} for other filters, as the
	 * {@link SecurityContext} for resources, and on the thread in
	 * {@link CallPrincipal} for code that knows nothing of JAX-RS. The
	 * filter that calls this clears the thread before it verifies and when
	 * the response leaves.
	 *
	 * @param scheme what {@link SecurityContext#getAuthenticationScheme()} answers
	 */
	public static void admit(ContainerRequestContext request, VerifiedPrincipal principal, String scheme) {
		SecurityContext before = request.getSecurityContext();
		request.setProperty(SecurityNames.REQUEST_PRINCIPAL, principal);
		request.setSecurityContext(new VerifiedCaller(principal, scheme, before != null && before.isSecure()));
		CallPrincipal.set(principal.model());
	}

	@Override
	public Principal getUserPrincipal() {
		return principal::subject;
	}

	/** The scopes a token carries, and the roles mapped to a certificate, are the roles. */
	@Override
	public boolean isUserInRole(String role) {
		return principal.hasScope(role);
	}

	@Override
	public boolean isSecure() {
		return secure;
	}

	@Override
	public String getAuthenticationScheme() {
		return scheme;
	}
}
