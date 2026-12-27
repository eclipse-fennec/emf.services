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

import java.io.IOException;
import java.io.InputStream;
import java.util.function.LongSupplier;

/**
 * A request body with a deadline: whoever sends a byte now and then keeps a
 * thread of the server, and what was read so far, only until then.
 *
 * <p>Looked at between two reads. A caller that sends nothing at all is
 * ended by the HTTP server's own idle timeout, which the read fails with.
 */
final class TimedBody extends InputStream {

	/** The body took too long. */
	static final class Late extends IOException {

		private static final long serialVersionUID = 1L;

		Late(int seconds) {
			super("the request body did not arrive within " + seconds
					+ " seconds (body.timeout.seconds of the serving side)");
		}
	}

	private final InputStream body;

	private final int seconds;

	private final LongSupplier nanos;

	private final long begun;

	private TimedBody(InputStream body, int seconds, LongSupplier nanos) {
		this.body = body;
		this.seconds = seconds;
		this.nanos = nanos;
		this.begun = nanos.getAsLong();
	}

	/** @param seconds how long the whole body may take from now on; not positive for no limit */
	static InputStream of(InputStream body, int seconds, LongSupplier nanos) {
		return body == null || seconds <= 0 ? body : new TimedBody(body, seconds, nanos);
	}

	@Override
	public int read() throws IOException {
		int read = body.read();
		check();
		return read;
	}

	@Override
	public int read(byte[] bytes, int offset, int length) throws IOException {
		int read = body.read(bytes, offset, length);
		check();
		return read;
	}

	private void check() throws Late {
		if (nanos.getAsLong() - begun > seconds * 1_000_000_000L) {
			throw new Late(seconds);
		}
	}
}
