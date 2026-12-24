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

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.ServiceOperation;

/**
 * The one decision every path that serves a call makes (#346): does the
 * operation demand a caller, is there one, and does it hold what the
 * operation names?
 *
 * <p>How the caller was established is not decided here. That depends on
 * where the credential travels — a JAX-RS filter reads a header or the TLS
 * session, the LOCAL invoker asks the node's own {@link CallerIdentity},
 * messaging reads the envelope — and each path turns its credential into
 * a verified {@link Principal}, or into none. The guard sees only that
 * principal or its absence, never a header or a certificate; and each
 * path turns a {@link Refusal} into its own form: a status over REST, an
 * exception in process, a {@code Diagnostic} over messaging.
 *
 * <p>The rule the decision rests on is {@link SecurityRequirements}:
 * the operation's own requirement, else its interface's, and every scope
 * it names is needed.
 */
public final class CallGuard {

	/** No verified caller where one is needed. */
	public static final int UNAUTHENTICATED = 401;

	/** A verified caller without every scope the operation names. */
	public static final int FORBIDDEN = 403;

	/** Whether there is a verified caller cannot be told right now; the same call may go through later. */
	public static final int UNAVAILABLE = 503;

	private CallGuard() {
		// no instances
	}

	/**
	 * Why a call is not made.
	 *
	 * @param status  {@link #UNAUTHENTICATED}, {@link #FORBIDDEN} or
	 *                {@link #UNAVAILABLE}, the numbers REST answers with and
	 *                the other paths name
	 * @param what    what was called — an operation's name, or a path
	 * @param missing for {@link #FORBIDDEN}, the scopes the caller lacks;
	 *                public in the contract, so they may be told
	 */
	public record Refusal(int status, String what, List<String> missing) {

		public Refusal {
			missing = List.copyOf(missing);
		}

		/** Whether the call lacks a caller, rather than a caller lacking scopes. */
		public boolean unauthenticated() {
			return status == UNAUTHENTICATED;
		}

		/** What may be said to the caller: {@code <what> needs a, b}, or that a caller is needed. */
		public String reason() {
			if (status == UNAVAILABLE) {
				return what + " cannot verify its callers right now";
			}
			return unauthenticated() ? what + " needs a verified caller" : what + " needs " + String.join(", ", missing);
		}
	}

	/**
	 * The operation's requirement held against the caller.
	 *
	 * @param operation the operation called
	 * @param caller    the verified principal of the call, or {@code null}
	 * @return empty when the call may go on
	 */
	public static Optional<Refusal> check(ServiceOperation operation, Principal caller) {
		if (!SecurityRequirements.demandsAuthentication(operation)) {
			return Optional.empty();
		}
		SecurityRequirement requirement = SecurityRequirements.effective(operation);
		return check(operation.getName(), requirement == null ? List.of() : requirement.getScopes(),
				caller == null ? null : caller.getScopes());
	}

	/**
	 * The same decision where the requirement is not read from a contract —
	 * the Jakarta annotations on a resource method. A caller is always
	 * needed here; whether one is needed at all is the caller's question.
	 *
	 * @param what     what was called, for the reason
	 * @param required the scopes needed, all of them; empty for any verified caller
	 * @param held     the scopes the verified caller holds, {@code null} for no caller
	 * @return empty when the call may go on
	 */
	public static Optional<Refusal> check(String what, Collection<String> required, Collection<String> held) {
		if (held == null) {
			return Optional.of(new Refusal(UNAUTHENTICATED, what, List.of()));
		}
		List<String> missing = required.stream().filter(scope -> !held.contains(scope)).toList();
		return missing.isEmpty() ? Optional.empty() : Optional.of(new Refusal(FORBIDDEN, what, missing));
	}

	/** A call that may throw what the service throws. */
	@FunctionalInterface
	public interface Call<T, E extends Exception> {
		T call() throws E;
	}

	/**
	 * Makes the call as {@code caller}: {@link CallPrincipal} is bound for
	 * its duration and the previous principal of the thread restored after,
	 * so a call made from within a call does not end its caller's identity.
	 */
	public static <T, E extends Exception> T as(Principal caller, Call<T, E> call) throws E {
		Principal before = CallPrincipal.current();
		CallPrincipal.set(caller);
		try {
			return call.call();
		} finally {
			CallPrincipal.set(before);
		}
	}
}
