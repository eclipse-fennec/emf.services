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

package org.eclipse.fennec.services.rsa.internal;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.eclipse.fennec.services.rsa.spi.FlavorDistribution;
import org.eclipse.fennec.services.rsa.spi.ServiceDiscovery;
import org.osgi.framework.ServiceReference;

/**
 * The endpoints that are up, each of them once, however many
 * registrations hold it.
 *
 * <p>Exporting the same service twice under the same interface over the
 * same transport must not mount it twice: two applications on one path is
 * a conflict, and two announcements of one identity look to the broker like
 * a restart that did not happen. So the second export joins the first, and
 * the endpoint stays up until the last registration lets go. The
 * specification allows sharing and no longer requires it.
 *
 * <p>An endpoint is being opened, open, or being taken down. The lock
 * guards only that note. Opening and taking down serve, register and call the
 * broker, which may take long and may run code of anybody, so they happen
 * outside of it. Whoever asks for an endpoint in between waits for the
 * outcome: for the one being opened to join it, for the one being taken down
 * to open it anew.
 */
final class SharedExports {

	/** What makes two exports the same endpoint; two nodes in one framework never share one. */
	record Key(ServiceReference<?> reference, String exportedAs, FlavorDistribution distribution,
			ServiceDiscovery discovery) {
	}

	private static final class Slot {
		/** The thread that is opening or taking down, {@code null} while the endpoint is open. */
		Thread worker = Thread.currentThread();
		LiveExport live;
		int users;
	}

	/** Guarded by itself. */
	private final Map<Key, Slot> slots = new HashMap<>();

	private final long patienceNanos;

	SharedExports() {
		this(TimeUnit.SECONDS.toNanos(60));
	}

	SharedExports(long patienceNanos) {
		this.patienceNanos = patienceNanos;
	}

	/**
	 * The endpoint for {@code key}: the one already up, or a new one from
	 * {@code open}. An {@code open} that fails leaves nothing behind, and the
	 * next in line tries for itself.
	 *
	 * @throws IllegalStateException when the endpoint does not leave its
	 *         transition in time, or when that transition is this thread's
	 */
	LiveExport acquire(Key key, Supplier<LiveExport> open) {
		Slot mine = new Slot();
		synchronized (slots) {
			long deadline = System.nanoTime() + patienceNanos;
			for (Slot found = slots.get(key); found != null; found = slots.get(key)) {
				if (found.worker == null) {
					found.users++;
					return found.live;
				}
				awaitChange(key, found, deadline);
			}
			slots.put(key, mine);
		}
		LiveExport opened = null;
		try {
			opened = open.get();
			return opened;
		} finally {
			synchronized (slots) {
				if (opened == null) {
					slots.remove(key, mine);
				} else {
					mine.live = opened;
					mine.users = 1;
					mine.worker = null;
				}
				slots.notifyAll();
			}
		}
	}

	/** One registration less. The last one takes the endpoint down. */
	void release(Key key, LiveExport live) {
		Slot mine;
		synchronized (slots) {
			mine = slots.get(key);
			if (mine == null || mine.live != live || --mine.users > 0) {
				return;
			}
			mine.worker = Thread.currentThread();
		}
		try {
			live.takeDown();
		} finally {
			synchronized (slots) {
				slots.remove(key, mine);
				slots.notifyAll();
			}
		}
	}

	private void awaitChange(Key key, Slot slot, long deadline) {
		if (slot.worker == Thread.currentThread()) {
			throw new IllegalStateException(key.exportedAs() + " is being exported or withdrawn by this very thread");
		}
		long left = deadline - System.nanoTime();
		if (left <= 0) {
			throw new IllegalStateException(key.exportedAs() + " is still being exported or withdrawn");
		}
		try {
			slots.wait(TimeUnit.NANOSECONDS.toMillis(left) + 1);
		} catch (InterruptedException stopping) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("interrupted while " + key.exportedAs()
					+ " was being exported or withdrawn", stopping);
		}
	}
}
