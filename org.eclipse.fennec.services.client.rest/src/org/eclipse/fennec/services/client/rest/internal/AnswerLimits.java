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

package org.eclipse.fennec.services.client.rest.internal;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import org.eclipse.fennec.services.xmi.codec.UnreadBodyException;
import org.eclipse.fennec.services.xmi.codec.WireBody;

import jakarta.ws.rs.client.ClientRequestContext;
import jakarta.ws.rs.client.ClientResponseContext;
import jakarta.ws.rs.client.ClientResponseFilter;
import jakarta.ws.rs.core.MediaType;

/**
 * How large an answer may be, and how long reading it may take. Whoever is
 * called decides neither: a read timeout alone starts again with every byte
 * that arrives.
 *
 * <p>On the shared client, so that it holds for the broker and every
 * provider and no call can forget it. An event stream is left out; it lasts
 * as long as it lasts, and {@link SseFrames} bounds its events.
 */
final class AnswerLimits implements ClientResponseFilter {

	/** Request property: the bytes this one call accepts, whatever is configured. */
	static final String MAX_BYTES = "fennec.answer.max.bytes";

	/**
	 * What a text may have where nothing is configured. It becomes one
	 * String, not a tree of objects many times its size, so it may be larger
	 * than a document.
	 */
	static final long TEXT_BYTES = 16L * WireBody.MAX_BYTES;

	private final long configuredBytes;

	private final long millis;

	/**
	 * @param configuredBytes {@code max.body.bytes}, 0 for the defaults
	 * @param millis how long reading one answer may take, 0 for ever
	 */
	AnswerLimits(long configuredBytes, long millis) {
		this.configuredBytes = configuredBytes;
		this.millis = millis;
	}

	@Override
	public void filter(ClientRequestContext request, ClientResponseContext response) {
		MediaType type = response.getMediaType();
		if (type != null && MediaType.SERVER_SENT_EVENTS_TYPE.isCompatible(type)
				|| response.getEntityStream() == null) {
			return;
		}
		long bytes = request.getProperty(MAX_BYTES) instanceof Long asked ? asked
				: configuredBytes > 0 ? configuredBytes : isText(type) ? TEXT_BYTES : WireBody.MAX_BYTES;
		response.setEntityStream(new Limited(response.getEntityStream(), bytes, millis,
				request.getMethod() + " " + request.getUri().getPath()));
	}

	private static boolean isText(MediaType type) {
		if (type == null) {
			return false;
		}
		String subtype = type.getSubtype().toLowerCase(Locale.ROOT);
		return "text".equalsIgnoreCase(type.getType()) && !"xml".equals(subtype) || subtype.equals("json")
				|| subtype.endsWith("+json");
	}

	/**
	 * An answer that could not be read to its end. Unchecked, because what
	 * reads the stream makes "malformed document" of an {@link IOException},
	 * and that is not what happened.
	 */
	static final class Unread extends UnreadBodyException {

		private static final long serialVersionUID = 1L;

		private final boolean tooLarge;

		Unread(String message, Throwable cause, boolean tooLarge) {
			super(message, cause);
			this.tooLarge = tooLarge;
		}

		/** Whether it was given up for its size; otherwise the connection did not bring all of it. */
		boolean tooLarge() {
			return tooLarge;
		}
	}

	private static final class Limited extends FilterInputStream {

		private final long maxBytes;

		private final long started = System.nanoTime();

		private final long millis;

		private final String call;

		private long taken;

		Limited(InputStream in, long maxBytes, long millis, String call) {
			super(in);
			this.maxBytes = maxBytes;
			this.millis = millis;
			this.call = call;
		}

		@Override
		public int read() throws IOException {
			byte[] one = new byte[1];
			return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
		}

		@Override
		public int read(byte[] buffer, int offset, int length) throws IOException {
			int read;
			try {
				read = super.read(buffer, offset, length);
			} catch (IOException broken) {
				throw new Unread("the answer to " + call + " broke off: " + broken.getMessage(), broken, false);
			}
			if (read > 0 && (taken += read) > maxBytes) {
				throw new Unread("the answer to " + call + " is larger than " + maxBytes
						+ " bytes — max.body.bytes of " + RestTransport.PID + " allows more", null, true);
			}
			if (read >= 0 && millis > 0 && System.nanoTime() - started > TimeUnit.MILLISECONDS.toNanos(millis)) {
				throw new Unread("the answer to " + call + " was not complete after " + millis
						+ " ms — answer.timeout.millis of " + RestTransport.PID + " allows more", null, false);
			}
			return read;
		}

		@Override
		public long skip(long n) throws IOException {
			// Read, not skipped: what is skipped was sent as well.
			byte[] skipped = new byte[(int) Math.min(Math.max(n, 0), 8192)];
			return skipped.length == 0 ? 0 : Math.max(0, read(skipped, 0, skipped.length));
		}

		@Override
		public boolean markSupported() {
			return false;
		}
	}
}
