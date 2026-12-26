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

import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.common.CallOrigin;
import org.eclipse.fennec.services.common.CallPrincipal;

import jakarta.ws.rs.container.AsyncResponse;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;

/**
 * Hands an answer to Jakarta REST: a stream on a thread of its own,
 * everything else on the thread that took the request.
 *
 * <p>The Jakarta REST whiteboard holds a read lock for as long as it
 * serves a request, and needs the write lock to reload an application —
 * which it does with every application whenever something changes on the
 * whiteboard. A stream written on the request thread kept that lock for as
 * long as it was open: the reload waited for its end, every later request
 * waited for the reload, and the whiteboard's one update thread was stuck
 * (#417). Answered asynchronously, the request is over for the whiteboard
 * as soon as the stream is under way. It also no longer occupies one of the
 * HTTP server's threads.
 */
public final class StreamAnswers {

	private static final Logger LOG = Logger.getLogger(StreamAnswers.class.getName());

	private StreamAnswers() {
	}

	/**
	 * @param answer what a {@link RestDispatcher} answered
	 * @param response the suspended response of the request it answers
	 */
	public static void send(Response answer, AsyncResponse response) {
		if (!(answer.getEntity() instanceof StreamingOutput)) {
			response.resume(answer);
			return;
		}
		Thread.ofVirtual().name("fennec-rest-answer").start(() -> stream(answer, response));
		// The response filters run where the answer is written. What they
		// clear there is still bound here, on a thread of the server's pool.
		CallPrincipal.clear();
		CallOrigin.clear();
	}

	private static void stream(Response answer, AsyncResponse response) {
		try {
			response.resume(answer);
		} catch (RuntimeException reloaded) {
			// The stream is over. The application it began under may have been
			// reloaded since, and Jersey then has nothing left to clean up with.
			LOG.log(Level.FINE, "[DDSR] cleaning up after a stream failed", reloaded);
		}
	}
}
