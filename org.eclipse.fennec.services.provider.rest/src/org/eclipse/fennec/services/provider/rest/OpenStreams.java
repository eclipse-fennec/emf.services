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

	private OpenStreams() {
	}

	/**
	 * A stream is open until the returned handle is closed.
	 *
	 * @param end ends the stream without an {@code end} frame, so that a
	 *            receiver takes it as aborted and connects again
	 */
	static AutoCloseable open(Runnable end) {
		OPEN.add(end);
		return () -> OPEN.remove(end);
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
