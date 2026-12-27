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

package org.eclipse.fennec.services.provider.rest;

import java.util.Set;

/**
 * What a deployment says of one served contract: what it spends on its
 * callers, and which failures it tells them. Every number that is zero
 * means the default, which no ordinary use reaches.
 *
 * @param maxBodyBytes  how much of a request body is read before the call is
 *                      refused with 413; zero or less for the default
 * @param bodySeconds   how long a request body may take to arrive before the
 *                      call is refused with 408; negative for no limit
 * @param answerSeconds how long a service that answers later may take before
 *                      the caller is told 504; negative for no limit
 * @param maxStreams    how many streams may be open at once before the next
 *                      is refused with 503; negative for no limit
 * @param readable      the exception classes whose message reaches the caller
 *                      though the contract does not declare them
 */
public record Limits(long maxBodyBytes, int bodySeconds, int answerSeconds, int maxStreams, Set<String> readable) {

	static final int BODY_SECONDS = 60;

	static final int ANSWER_SECONDS = 600;

	static final int MAX_STREAMS = 10_000;

	/** What applies where a deployment says nothing. */
	public static final Limits DEFAULT = new Limits(0, 0, 0, 0);

	public Limits(long maxBodyBytes, int bodySeconds, int answerSeconds, int maxStreams) {
		this(maxBodyBytes, bodySeconds, answerSeconds, maxStreams, Set.of());
	}

	public Limits {
		bodySeconds = bodySeconds == 0 ? BODY_SECONDS : bodySeconds;
		answerSeconds = answerSeconds == 0 ? ANSWER_SECONDS : answerSeconds;
		maxStreams = maxStreams == 0 ? MAX_STREAMS : maxStreams;
		readable = Set.copyOf(readable);
	}
}
