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

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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
 * as soon as the first bytes of the stream are out. It also no longer occupies one of the
 * HTTP server's threads.
 */
public final class StreamAnswers {

	private static final Logger LOG = Logger.getLogger(StreamAnswers.class.getName());

	/** How long a request waits for its stream to begin; a caller that reads takes milliseconds. */
	private static final int BEGIN_SECONDS = 10;

	private StreamAnswers() {
	}

	/**
	 * @param answer what a {@link RestDispatcher} answered
	 * @param response the suspended response of the request it answers
	 */
	public static void send(Response answer, AsyncResponse response) {
		if (!(answer.getEntity() instanceof StreamingOutput stream)) {
			response.resume(answer);
			return;
		}
		// The request lasts until the stream has begun. An application that
		// is reloaded between the two has nothing left to begin it with, and
		// the caller would wait for an answer nobody gives.
		CountDownLatch begun = new CountDownLatch(1);
		Response begins = Response.fromResponse(answer)
				.entity((StreamingOutput) out -> stream.write(new Beginning(out, begun))).build();
		Thread.ofVirtual().name("fennec-rest-answer").start(() -> {
			stream(begins, response, begun);
			if (stream instanceof SseStream unwritten) {
				unwritten.abandon();
			}
		});
		try {
			if (!begun.await(BEGIN_SECONDS, TimeUnit.SECONDS)) {
				LOG.warning("[DDSR] a stream has not begun within " + BEGIN_SECONDS + " s");
			}
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
		// The response filters run where the answer is written. What they
		// clear there is still bound here, on a thread of the server's pool.
		CallPrincipal.clear();
		CallOrigin.clear();
	}

	private static void stream(Response answer, AsyncResponse response, CountDownLatch begun) {
		try {
			response.resume(answer);
		} catch (RuntimeException failure) {
			// Once it has begun, the application may have been reloaded, and
			// Jersey then has nothing left to clean up with after the end.
			LOG.log(begun.getCount() == 0 ? Level.FINE : Level.WARNING,
					begun.getCount() == 0 ? "[DDSR] cleaning up after a stream failed"
							: "[DDSR] a stream could not begin",
					failure);
		} finally {
			begun.countDown();
		}
	}

	/** Says when the first bytes are out: every stream flushes a first line at once. */
	private static final class Beginning extends FilterOutputStream {

		private final CountDownLatch begun;

		Beginning(OutputStream out, CountDownLatch begun) {
			super(out);
			this.begun = begun;
		}

		@Override
		public void write(byte[] bytes, int offset, int length) throws IOException {
			out.write(bytes, offset, length);
		}

		@Override
		public void flush() throws IOException {
			out.flush();
			begun.countDown();
		}
	}
}
