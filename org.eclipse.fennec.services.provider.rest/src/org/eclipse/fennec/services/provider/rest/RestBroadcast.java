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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.util.concurrent.Flow;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.OverflowPolicy;
import org.eclipse.fennec.services.flavor.rest.RestStreams;
import org.eclipse.fennec.services.invocation.Flows;
import org.eclipse.fennec.services.invocation.SharedStream;

import jakarta.ws.rs.core.StreamingOutput;

/**
 * A stream every receiver shares, over REST (#252): the provider is the
 * distribution point. The service is called once, when the first receiver
 * comes, and every value goes to every open connection — at the source's
 * pace. Each connection has a buffer of its own, and the contract's
 * overflow policy says what happens when it is full: {@code DISCARD_OLDEST}
 * drops the oldest value of that connection, {@code FAIL} ends that
 * connection with an {@code error} event, {@code BLOCK} holds the source
 * until there is room — over REST the provider is the receiver's buffer,
 * so waiting there is waiting at the source. When the last receiver goes,
 * the service's stream is cancelled: over REST nobody listens to a
 * broadcast without a connection.
 *
 * <p>Who shares which run of the service's stream is {@link SharedStream}'s;
 * a connection is written by {@link SseStream}. What is left here is that a
 * value is encoded once, however many receive it.
 */
final class RestBroadcast {

	private static final Logger LOG = Logger.getLogger(RestBroadcast.class.getName());

	/** How many values a connection holds that it has not written yet. */
	static final int BUFFER = 256;

	private final SharedStream<Object> shared;

	private final SseStream.Encoder encoder;

	private final OpenStreams streams;

	/**
	 * @param source calls the service, once per run of the broadcast
	 * @param streams the open streams of the contract this broadcast belongs to
	 */
	RestBroadcast(Supplier<Flow.Publisher<Object>> source, SseStream.Encoder encoder, OverflowPolicy policy, int size,
			String describe, OpenStreams streams) {
		this.streams = streams;
		this.encoder = new SseStream.Encoder() {

			@Override
			public String value(Object value) throws Exception {
				return encoder.value(value);
			}

			@Override
			public byte[] frame(Object encoded) {
				return (byte[]) encoded;
			}

			@Override
			public String failure(Throwable failure) throws Exception {
				return encoder.failure(failure);
			}
		};
		this.shared = new SharedStream<>(() -> Flows.map(source.get(), value -> frame(encoder, value, describe)), policy,
				size > 0 ? size : BUFFER, describe);
	}

	/**
	 * The next event, as it goes to every connection. A value that cannot be
	 * written ends the broadcast with an {@code error}, as over messaging:
	 * left out, the receivers would miss it and not know.
	 */
	private static Object frame(SseStream.Encoder encoder, Object value, String describe) {
		try {
			return RestStreams.frame(RestStreams.VALUE, encoder.value(value)).getBytes(UTF_8);
		} catch (Exception unwritable) {
			LOG.log(Level.WARNING, "[DDSR-REST] a value of " + describe + " could not be written", unwritable);
			throw new IllegalStateException(
					"a value of " + describe + " could not be written: " + unwritable.getMessage(), unwritable);
		}
	}

	/** One more receiver: the body of its answer. */
	StreamingOutput receiver() {
		return receiver(() -> {
		}, () -> {
		});
	}

	/**
	 * One more receiver, and who to tell when it comes and when it goes —
	 * the service, where it wants to know ({@code BroadcastReceivers}).
	 */
	StreamingOutput receiver(Runnable joined, Runnable left) {
		return out -> {
			joined.run();
			// One value at a time: what waits, waits in the receiver's buffer,
			// where the policy counts it.
			new SseStream(shared::subscribe, encoder, left, streams, 1).write(out);
		};
	}
}
