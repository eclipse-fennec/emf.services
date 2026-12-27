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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The connections of the invoker, one per broker, shared by the calls that
 * go there — and exchanged without disturbing them (#391).
 *
 * <p>A connection belongs to the configuration it was opened with, its
 * <em>era</em>. When a new configuration arrives the era ends: calls from
 * then on get a connection of the new one, and a connection of the old one
 * is closed once the last call or stream that uses it is through. That is
 * why whoever takes a connection says when it is done with it.
 *
 * @param <L> what a connection is
 */
final class SharedLinks<L> {

	/** A connection in use, until it is closed; closing twice is once. */
	interface Use<L> extends AutoCloseable {

		L link();

		@Override
		void close();

		/**
		 * Done with a connection that is of no use, because its broker was
		 * never there: it is closed when nobody else waits for it any more.
		 */
		void abandon();
	}

	private record Key(Object era, String address) {
	}

	private static final class Entry<L> {

		private final Key key;

		private final L link;

		private int users;

		/** Of no use to those who had it so far. */
		private boolean abandoned;

		Entry(Key key, L link) {
			this.key = key;
			this.link = link;
		}
	}

	private final Map<Key, Entry<L>> entries = new HashMap<>();

	/** Closes a connection nobody needs any more; now or a little later, that is its business. */
	private final Consumer<L> whenUnused;

	private Object current;

	private boolean closed;

	/**
	 * @param whenUnused called, outside any lock, for a connection of a past
	 *                   era whose last user is done — possibly on a thread
	 *                   of that very connection
	 */
	SharedLinks(Consumer<L> whenUnused) {
		this.whenUnused = whenUnused;
	}

	/** Begins an era: connections of the one before are closed when their last user is done. */
	void begin(Object era) {
		List<L> unused = new ArrayList<>();
		synchronized (entries) {
			current = era;
			entries.values().removeIf(entry -> {
				boolean over = entry.key.era() != era && entry.users == 0;
				if (over) {
					unused.add(entry.link);
				}
				return over;
			});
		}
		unused.forEach(whenUnused);
	}

	/**
	 * The connection to this address in this era, opened when there is
	 * none. The era is the caller's and may have ended since the call
	 * began; such a call still gets the connection it was prepared for.
	 *
	 * <p>Opened outside the lock: opening registers a service listener,
	 * which lets the framework run anybody's code, and a call made there
	 * takes a connection as well. Of two that are opened at once the later
	 * one is closed again.
	 *
	 * @throws IllegalStateException after {@link #closeAll}
	 */
	Use<L> take(Object era, String address, Supplier<L> open) {
		Key key = new Key(era, address);
		Use<L> there = use(key, null);
		if (there != null) {
			return there;
		}
		L opened = open.get();
		Use<L> use;
		try {
			use = use(key, opened);
		} catch (IllegalStateException closing) {
			whenUnused.accept(opened);
			throw closing;
		}
		if (use.link() != opened) {
			whenUnused.accept(opened);
		}
		return use;
	}

	/** The connection that is there, else the opened one if there is any. */
	private Use<L> use(Key key, L opened) {
		synchronized (entries) {
			if (closed) {
				throw new IllegalStateException("this invoker is closed");
			}
			Entry<L> entry = entries.get(key);
			if (entry == null) {
				if (opened == null) {
					return null;
				}
				entry = new Entry<>(key, opened);
				entries.put(key, entry);
			}
			entry.users++;
			entry.abandoned = false;
			return new Taken(entry);
		}
	}

	/**
	 * Takes a connection out that is of no use, however many still use it.
	 *
	 * @return whether it was there; then it is the caller's to close
	 */
	boolean remove(L link) {
		synchronized (entries) {
			return entries.values().removeIf(entry -> entry.link == link);
		}
	}

	/** Takes out every connection, of any era; they are the caller's to close. None is opened after this. */
	List<L> closeAll() {
		synchronized (entries) {
			closed = true;
			List<L> all = entries.values().stream().map(entry -> entry.link).toList();
			entries.clear();
			return all;
		}
	}

	private final class Taken implements Use<L> {

		private final Entry<L> entry;

		private boolean done;

		Taken(Entry<L> entry) {
			this.entry = entry;
		}

		@Override
		public L link() {
			return entry.link;
		}

		@Override
		public void close() {
			done(false);
		}

		@Override
		public void abandon() {
			done(true);
		}

		private void done(boolean useless) {
			synchronized (entries) {
				if (done) {
					return;
				}
				done = true;
				entry.users--;
				entry.abandoned |= useless;
				if (entry.users > 0 || entry.key.era() == current && !entry.abandoned || !entries.remove(entry.key, entry)) {
					return;
				}
			}
			whenUnused.accept(entry.link);
		}
	}
}
