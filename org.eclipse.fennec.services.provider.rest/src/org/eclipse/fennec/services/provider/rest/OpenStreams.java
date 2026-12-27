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
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * The server-sent-event streams this bundle has open, and the one way to
 * end them all (#378).
 *
 * <p>A stream never ends on its own: it waits for its next value inside a
 * request the HTTP whiteboard counts as running. When the framework stops,
 * the Jakarta REST whiteboard waits for every running request before it
 * tears down - so a broker with connected clients did not stop until they
 * gave up or the process was killed. {@link StreamsAtShutdown} ends them
 * as soon as the framework begins to stop.
 */
final class OpenStreams {

	private static final Logger LOG = Logger.getLogger(OpenStreams.class.getName());

	private static final Set<Runnable> OPEN = ConcurrentHashMap.newKeySet();

	/** The open streams of one served contract, which end when it is withdrawn. */
	private final Set<Runnable> mine = ConcurrentHashMap.newKeySet();

	private final int limit;

	private boolean closed;

	OpenStreams() {
		this(-1);
	}

	/** @param limit how many of this contract may be open; negative for any number */
	OpenStreams(int limit) {
		this.limit = limit;
	}

	/**
	 * Whether no more should be opened. Asked before a stream is answered;
	 * several that ask at once may go a little over the limit.
	 */
	boolean full() {
		return limit >= 0 && mine.size() >= limit;
	}

	/**
	 * A stream is open until the returned handle is closed. One that comes
	 * after {@link #close()} is ended at once.
	 *
	 * @param end ends the stream without an {@code end} frame, so that a
	 *            receiver takes it as aborted and connects again
	 */
	AutoCloseable open(Runnable end) {
		OPEN.add(end);
		boolean late;
		synchronized (this) {
			mine.add(end);
			late = closed;
		}
		if (late) {
			end.run();
		}
		return () -> {
			OPEN.remove(end);
			mine.remove(end);
		};
	}

	/** Ends the streams of this contract: nobody serves it any more. */
	void close() {
		synchronized (this) {
			closed = true;
		}
		for (Runnable end : Set.copyOf(mine)) {
			end.run();
		}
	}

	/** Ends every open stream. */
	static void endAll() {
		if (OPEN.isEmpty()) {
			return;
		}
		LOG.info(() -> "[DDSR-REST] ending " + OPEN.size() + " open streams");
		for (Runnable end : Set.copyOf(OPEN)) {
			end.run();
		}
	}
}
