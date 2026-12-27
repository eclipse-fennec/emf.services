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

/**
 * Closing a connection somebody else is reading. The JDK reads what is left
 * of a body when it is closed, under a lock the reading thread holds for as
 * long as it waits for the next byte — so whoever closes waits with it.
 */
final class Connections {

	private Connections() {
	}

	/**
	 * Closes them one after the other on a thread of its own.
	 *
	 * @return the thread, for a caller that gives it a moment
	 */
	static Thread closeElsewhere(AutoCloseable... connections) {
		Thread closer = new Thread(() -> closeQuietly(connections), "ddsr-stream-closer");
		closer.setDaemon(true);
		closer.start();
		return closer;
	}

	static void closeQuietly(AutoCloseable... connections) {
		for (AutoCloseable connection : connections) {
			try {
				connection.close();
			} catch (Exception ignored) {
				// closing is all that was wanted
			}
		}
	}
}
