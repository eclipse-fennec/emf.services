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
package org.eclipse.fennec.services.client.messaging.internal;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * How many values the streams of one connection may have waiting unread.
 *
 * <p>An MQTT broker counts what a connection has not confirmed, and a value
 * is confirmed when it is taken. Streams whose readers pause would fill that
 * window together, and then the broker holds back everything else for this
 * node as well — the answers to its calls first of all. So the streams share
 * a number smaller than the broker's: each new one gets half of what is left,
 * and at least one.
 */
final class StreamWindow {

	/** What one stream got; closing gives it back, once. */
	interface Share extends AutoCloseable {

		int size();

		@Override
		void close();
	}

	private final Map<Object, Integer> used = new IdentityHashMap<>();

	/**
	 * @param connection what the streams share
	 * @param total      the values of all its streams; zero or less for no
	 *                   limit, and then the share says zero
	 */
	Share share(Object connection, int total) {
		int size;
		if (total <= 0) {
			size = 0;
		} else {
			synchronized (used) {
				int taken = used.getOrDefault(connection, 0);
				size = Math.max(1, (total - taken) / 2);
				used.put(connection, taken + size);
			}
		}
		AtomicBoolean open = new AtomicBoolean(size > 0);
		return new Share() {

			@Override
			public int size() {
				return size;
			}

			@Override
			public void close() {
				if (open.compareAndSet(true, false)) {
					synchronized (used) {
						used.computeIfPresent(connection, (same, taken) -> taken > size ? taken - size : null);
					}
				}
			}
		};
	}
}
