/**
 * Copyright (c) 2026 Data In Motion and others.
 * All rights reserved.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Data In Motion - initial API and implementation
 */
package org.eclipse.fennec.services.client.rest.internal;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.BufferedReader;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.eclipse.fennec.services.xmi.codec.WireBody;

/**
 * The subset of the SSE wire format the broker emits, parsed line by
 * line: {@code data:} lines accumulate (joined with a newline, exactly
 * one optional leading space belongs to the framing), a blank line
 * flushes the accumulated payload, every other line — {@code event:},
 * {@code id:}, {@code retry:} and {@code :} comments such as the
 * broker's keepalive — is ignored. The event name is not needed: the
 * broker sends exactly one kind of event on this stream. Mirror of the
 * TypeScript {@code sse-parser.ts}; pinned by {@code SseFramesTest}.
 */
final class SseFrames {

	private SseFrames() {
	}

	/**
	 * How many bytes one event may have on the way to a document of this
	 * size: a CloudEvents message holds it as base64, or as a JSON string
	 * with every quote and line end escaped.
	 *
	 * @param maxBodyBytes {@code max.body.bytes}, 0 for the default
	 */
	static long eventBytes(long maxBodyBytes) {
		return Math.multiplyExact(Math.min(WireBody.effective(maxBodyBytes), Integer.MAX_VALUE), 4L) + 65_536;
	}

	/**
	 * {@link #pumpEvents(BufferedReader, BooleanSupplier, BiConsumer)} over
	 * a connection, where no event may be larger than this: an event is held
	 * in memory until it is complete, and the other side may never complete
	 * it.
	 */
	static void pumpEvents(InputStream in, long maxEventBytes, BooleanSupplier running,
			BiConsumer<String, String> onEvent) throws IOException {
		OneEvent bounded = new OneEvent(in, maxEventBytes);
		pumpEvents(new BufferedReader(new InputStreamReader(bounded, UTF_8)), running, onEvent, bounded);
	}

	/** Counts what arrived since the last complete event. */
	private static final class OneEvent extends FilterInputStream implements Runnable {

		private final long maxBytes;

		private long taken;

		OneEvent(InputStream in, long maxBytes) {
			super(in);
			this.maxBytes = maxBytes;
		}

		@Override
		public int read(byte[] buffer, int offset, int length) throws IOException {
			int read = super.read(buffer, offset, length);
			if (read > 0 && (taken += read) > maxBytes) {
				throw new IOException("an event of the stream is larger than " + maxBytes
						+ " bytes — max.body.bytes of " + RestTransport.PID + " allows more");
			}
			return read;
		}

		/** Nothing is held any more. */
		@Override
		public void run() {
			taken = 0;
		}
	}

	/**
	 * Pumps until the reader ends or {@code running} turns false,
	 * handing every complete payload to {@code onData}.
	 */
	static void pump(BufferedReader lines, BooleanSupplier running, Consumer<String> onData) throws IOException {
		pumpEvents(lines, running, (event, data) -> {
			if (!data.isEmpty()) {
				onData.accept(data);
			}
		});
	}

	/**
	 * The same, with the event's name — {@code message} where the frame
	 * names none, as SSE has it — for a stream whose events say what they
	 * are (#252). An event with a name and no data is handed over too: a
	 * stream's {@code end} carries nothing.
	 */
	static void pumpEvents(BufferedReader lines, BooleanSupplier running, BiConsumer<String, String> onEvent)
			throws IOException {
		pumpEvents(lines, running, onEvent, () -> {
		});
	}

	private static void pumpEvents(BufferedReader lines, BooleanSupplier running, BiConsumer<String, String> onEvent,
			Runnable nothingHeld) throws IOException {
		StringBuilder data = new StringBuilder();
		String event = null;
		boolean dataSeen = false;
		String line;
		while (running.getAsBoolean() && (line = lines.readLine()) != null) {
			if (!dataSeen || line.isEmpty()) {
				nothingHeld.run();
			}
			if (line.isEmpty()) {
				if (dataSeen || event != null) {
					onEvent.accept(event == null ? "message" : event, data.toString());
				}
				data.setLength(0);
				event = null;
				dataSeen = false;
				continue;
			}
			if (line.startsWith("event:")) {
				event = line.substring("event:".length()).trim();
				continue;
			}
			if (line.startsWith("data:")) {
				String value = line.substring("data:".length());
				if (value.startsWith(" ")) {
					value = value.substring(1);
				}
				if (dataSeen) {
					data.append('\n');
				}
				data.append(value);
				dataSeen = true;
			}
		}
	}
}
