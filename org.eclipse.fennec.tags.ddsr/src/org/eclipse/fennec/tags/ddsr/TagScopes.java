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

package org.eclipse.fennec.tags.ddsr;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.fennec.services.provider.rest.RestDispatcher;
import org.eclipse.fennec.tags.TagChange;
import org.eclipse.fennec.tags.service.TagService;

/**
 * What the facade keeps for each tag: the dispatchers of the broker's
 * contracts and the references shown there.
 *
 * <p>Kept only for paths a tag has, now or from before a rename, so there
 * are never more than there are tags, whatever paths are asked for. A tag
 * that goes takes its own along, and its event streams end.
 *
 * <p>A path no tag has is answered all the same, as a tag that covers
 * nothing: a consumer may start before the administrator makes the tag.
 * Its lookups are answered by a dispatcher that is gone afterwards, its
 * event streams by one that all such paths share and that ends as soon as
 * a tag is made: the consumer connects again and finds what is there now.
 */
final class TagScopes {

	static final String EVENTS = "events";

	/** How many references are remembered per tag; the one not seen for longest goes first. */
	private static final int MOST_SHOWN = 10_000;

	/** Makes the dispatcher of one of the broker's contracts under a tag. */
	interface Builder {

		RestDispatcher build(String api, String tag, Set<String> shown);
	}

	private final class Scope {

		private final String tag;

		private final Set<String> shown = shown();

		private final Map<String, RestDispatcher> dispatchers = new ConcurrentHashMap<>();

		private volatile boolean closed;

		Scope(String tag) {
			this.tag = tag;
		}

		RestDispatcher dispatcher(String api) {
			RestDispatcher known = dispatchers.get(api);
			if (known == null) {
				// Built outside the map: it takes services from the framework.
				RestDispatcher built = builder.build(api, tag, shown);
				RestDispatcher first = dispatchers.putIfAbsent(api, built);
				known = first == null ? built : first;
			}
			if (closed) {
				known.close();
			}
			return known;
		}

		void close() {
			closed = true;
			dispatchers.values().forEach(RestDispatcher::close);
		}
	}

	private final TagService tags;

	private final Builder builder;

	private final Map<String, Scope> scopes = new ConcurrentHashMap<>();

	/** For the paths no tag has. */
	private volatile Scope nowhere = new Scope("");

	private volatile boolean closed;

	TagScopes(TagService tags, Builder builder) {
		this.tags = tags;
		this.builder = builder;
	}

	/** The dispatcher for a request under a path. */
	RestDispatcher dispatcher(String path, String api) {
		String known = tags.known(path);
		if (known != null) {
			Scope scope = scopes.computeIfAbsent(known, Scope::new);
			if (closed) {
				scope.close();
			}
			return scope.dispatcher(api);
		}
		return EVENTS.equals(api) ? nowhere.dispatcher(api) : builder.build(api, path, nowhere.shown);
	}

	/** The tree changed: what is kept for paths that name no tag any more goes. */
	void changed(TagChange change) {
		switch (change.getKind()) {
		case TAG_REMOVED -> letGo();
		case TAG_PUT, TAG_MOVED, REQUEST_ACCEPTED -> {
			letGo();
			Scope before = nowhere;
			nowhere = new Scope("");
			before.close();
		}
		default -> {
			// The tree is the same.
		}
		}
	}

	private void letGo() {
		scopes.forEach((path, scope) -> {
			if (tags.known(path) == null && scopes.remove(path, scope)) {
				scope.close();
			}
		});
	}

	/** The facade goes: the event streams it still writes end with it. */
	void close() {
		closed = true;
		scopes.values().forEach(Scope::close);
		nowhere.close();
	}

	/** How many tags something is kept for. */
	int size() {
		return scopes.size();
	}

	private static Set<String> shown() {
		return Collections.newSetFromMap(Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {

			private static final long serialVersionUID = 1L;

			@Override
			protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
				return size() > MOST_SHOWN;
			}
		}));
	}
}
