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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps one thing per id the way somebody last asked for it: an import for
 * each endpoint, an announcement for each description.
 *
 * <p>What is wanted and what is there are two notes. {@link #want} and
 * {@link #drop} only change the first; making the second follow is the work,
 * and it is done by one thread at a time per id. Whoever changes a wish while
 * that work runs leaves it to the thread that is at it, which looks again
 * before it stops. So nothing said in between is lost, whether it is a
 * departure, a change or a return, and no lock is held while the work runs,
 * which activates components and calls brokers.
 *
 * <p>Work that fails is repeated until it succeeds or nobody wants it any
 * more. Work that nobody can do now waits for {@link #reconsider()}.
 *
 * @param <D> what is wanted
 * @param <H> what it takes to give it up again
 */
public final class Upkeep<D, H> implements AutoCloseable {

	private static final Logger LOG = Logger.getLogger(Upkeep.class.getName());

	/** The work itself. None of it is called under a lock. */
	public interface Work<D, H> {

		/** @return what holds it, or {@code null} when nobody here can do it for now */
		H open(String id, D wanted) throws Exception;

		/** Say it anew without taking it away. @return {@code false} to have it closed and opened again */
		boolean update(String id, H held, D wanted) throws Exception;

		void close(String id, H held) throws Exception;

		/** Whether what is held still stands; what does not is closed and opened again. */
		default boolean stands(H held) {
			return true;
		}

		/** Whether these two say the same, so that nothing has to be done. */
		default boolean same(D one, D other) {
			return Objects.equals(one, other);
		}

		/** What opening this is called in the log, as the start of a sentence. */
		String describe(String id);
	}

	private enum Step {
		OPEN, UPDATE, CLOSE, NONE
	}

	/** Guarded by itself. */
	private final class Item {
		final String id;
		D wanted;
		D done;
		H held;
		/** A thread is working on it. */
		boolean busy;
		/** Opening is worth a try; not after nobody could, and not during a pause. */
		boolean due;
		Attempts attempts;
		Thread pausing;

		Item(String id) {
			this.id = id;
		}
	}

	private final Map<String, Item> items = new ConcurrentHashMap<>();

	private final Work<D, H> work;

	private final Attempts.Pace pace;

	private volatile boolean closed;

	public Upkeep(Work<D, H> work, Attempts.Pace pace) {
		this.work = work;
		this.pace = pace;
	}

	/** From now on this is wanted, in place of what was wanted before under this id. */
	public void want(String id, D wanted) {
		Item item = change(id, true, found -> {
			if (found.wanted == null || !work.same(found.wanted, wanted)) {
				found.due = true;
			}
			found.wanted = wanted;
		});
		settle(item);
	}

	/** This is not wanted any more. */
	public void drop(String id) {
		Item item = change(id, false, found -> found.wanted = null);
		if (item != null) {
			settle(item);
		}
	}

	/** Somebody came or went who can do the work: look at everything again. */
	public void reconsider() {
		for (Item item : List.copyOf(items.values())) {
			synchronized (item) {
				item.due = true;
			}
			settle(item);
		}
	}

	/** The ids of what is there now. */
	public Set<String> held() {
		Set<String> ids = new TreeSet<>();
		for (Item item : items.values()) {
			synchronized (item) {
				if (item.held != null) {
					ids.add(item.id);
				}
			}
		}
		return ids;
	}

	/** Gives everything up. What is just being opened is closed by the thread that opens it. */
	@Override
	public void close() {
		closed = true;
		for (String id : List.copyOf(items.keySet())) {
			drop(id);
		}
	}

	private Item change(String id, boolean create, Consumer<Item> change) {
		List<Item> changed = new ArrayList<>(1);
		items.compute(id, (key, found) -> {
			Item item = found != null ? found : create && !closed ? new Item(id) : null;
			if (item != null) {
				synchronized (item) {
					change.accept(item);
				}
				changed.add(item);
			}
			return item;
		});
		return changed.isEmpty() ? null : changed.get(0);
	}

	/** Makes what is there follow what is wanted, unless another thread is at it. */
	private void settle(Item item) {
		if (item == null) {
			return;
		}
		synchronized (item) {
			if (item.busy) {
				return;
			}
			item.busy = true;
		}
		while (true) {
			Step step;
			D wanted;
			H held;
			synchronized (item) {
				step = next(item);
				wanted = item.wanted;
				held = item.held;
				if (step == Step.OPEN) {
					item.due = false;
				}
				if (step != Step.OPEN && step != Step.NONE || item.wanted == null) {
					stopPausing(item);
				}
				if (step == Step.NONE) {
					item.busy = false;
				}
			}
			switch (step) {
			case OPEN -> open(item, wanted);
			case UPDATE -> update(item, held, wanted);
			case CLOSE -> close(item, held);
			case NONE -> {
				forgetIfIdle(item);
				return;
			}
			}
		}
	}

	private Step next(Item item) {
		if (item.held != null) {
			if (item.wanted == null || closed || !work.stands(item.held)) {
				return Step.CLOSE;
			}
			return work.same(item.done, item.wanted) ? Step.NONE : Step.UPDATE;
		}
		return item.wanted != null && !closed && item.due ? Step.OPEN : Step.NONE;
	}

	private void open(Item item, D wanted) {
		H held = null;
		Throwable failure = null;
		try {
			held = work.open(item.id, wanted);
		} catch (Exception | LinkageError failed) {
			failure = failed;
		}
		synchronized (item) {
			if (failure == null) {
				item.held = held;
				item.done = wanted;
				item.attempts = null;
				stopPausing(item);
			} else if (item.wanted != null && !closed) {
				if (item.attempts == null) {
					item.attempts = new Attempts();
				}
				pause(item, item.attempts.failed(LOG, work.describe(item.id), failure, pace));
			}
		}
	}

	private void update(Item item, H held, D wanted) {
		boolean done = false;
		try {
			done = work.update(item.id, held, wanted);
		} catch (Exception | LinkageError failure) {
			LOG.log(Level.FINE, failure, () -> "[DDSR] " + item.id + " could not be updated in place");
		}
		if (done) {
			synchronized (item) {
				item.done = wanted;
			}
		} else {
			close(item, held);
		}
	}

	private void close(Item item, H held) {
		synchronized (item) {
			item.held = null;
			item.done = null;
			item.due = true;
		}
		try {
			work.close(item.id, held);
		} catch (Exception | LinkageError failure) {
			LOG.log(Level.WARNING, "[DDSR] giving up " + item.id + " failed", failure);
		}
	}

	private void pause(Item item, long millis) {
		stopPausing(item);
		item.pausing = Thread.ofVirtual().name("fennec-rsa-retry").start(() -> {
			try {
				Thread.sleep(millis);
			} catch (InterruptedException notNeededAnyMore) {
				return;
			}
			synchronized (item) {
				if (item.pausing != Thread.currentThread()) {
					return;
				}
				item.pausing = null;
				item.due = true;
			}
			settle(item);
		});
	}

	private void stopPausing(Item item) {
		if (item.pausing != null) {
			item.pausing.interrupt();
			item.pausing = null;
		}
	}

	private void forgetIfIdle(Item item) {
		items.computeIfPresent(item.id, (id, found) -> {
			synchronized (found) {
				return found == item && !found.busy && found.wanted == null && found.held == null ? null : found;
			}
		});
	}
}
