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

package org.eclipse.fennec.services.rsa.upkeep;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Runs what it is given one after the other and in that order, on the
 * threads that bring it and without a lock.
 *
 * <p>Whoever comes while something runs leaves its task behind and goes on;
 * the thread that is at it does that one too. So news about one endpoint
 * arrive in the order they happened, and code that is not ours never runs
 * while somebody waits for us.
 */
public final class InOrder {

	private static final Logger LOG = Logger.getLogger(InOrder.class.getName());

	private final Queue<Runnable> tasks = new ConcurrentLinkedQueue<>();

	private final AtomicInteger pending = new AtomicInteger();

	/** Puts a task behind the others. Cheap, so it may happen under a lock; {@link #run()} may not. */
	public void add(Runnable task) {
		tasks.add(task);
	}

	/** Does what is there, unless another thread is at it already and will. */
	public void run() {
		if (pending.getAndIncrement() != 0) {
			return;
		}
		int seen = 1; // what this thread has to count off
		do {
			for (Runnable task = tasks.poll(); task != null; task = tasks.poll()) {
				try {
					task.run();
				} catch (RuntimeException | LinkageError failure) {
					LOG.log(Level.WARNING, "[DDSR] delivering news about an endpoint failed", failure);
				}
			}
			seen = pending.addAndGet(-seen);
		} while (seen != 0);
	}
}
