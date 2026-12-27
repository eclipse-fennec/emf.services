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

package org.eclipse.fennec.services.client.internal;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The locators in use, by the reference each is bound to, so that an event
 * finds the ones it concerns (#57).
 *
 * <p>In use means that somebody holds it. A locator is what a lookup
 * returns, a caller may look up as often as it calls, and nobody gives a
 * locator back; so this holds none of them itself.
 */
final class TrackedLocators {

	private static final class Tracked extends WeakReference<ServiceLocatorImpl> {

		private final String referenceId;

		Tracked(ServiceLocatorImpl locator, String referenceId, ReferenceQueue<ServiceLocatorImpl> gone) {
			super(locator, gone);
			this.referenceId = referenceId;
		}
	}

	private final Map<String, List<Tracked>> byReference = new HashMap<>();

	private final ReferenceQueue<ServiceLocatorImpl> gone = new ReferenceQueue<>();

	/** The locator is bound to this reference now, and to the previous one, if any, no more. */
	synchronized void bound(ServiceLocatorImpl locator, String referenceId, String previousId) {
		for (Object dropped = gone.poll(); dropped != null; dropped = gone.poll()) {
			Tracked tracked = (Tracked) dropped;
			remove(tracked.referenceId, tracked);
		}
		for (String id : new String[] { previousId, referenceId }) {
			byReference.getOrDefault(id, List.of()).stream().filter(tracked -> tracked.refersTo(locator)).findFirst()
					.ifPresent(tracked -> remove(id, tracked));
		}
		if (referenceId != null) {
			byReference.computeIfAbsent(referenceId, id -> new ArrayList<>())
					.add(new Tracked(locator, referenceId, gone));
		}
	}

	private void remove(String referenceId, Tracked tracked) {
		List<Tracked> bound = byReference.get(referenceId);
		if (bound != null && bound.remove(tracked) && bound.isEmpty()) {
			byReference.remove(referenceId);
		}
	}

	/** The locators bound to this reference. */
	synchronized List<ServiceLocatorImpl> boundTo(String referenceId) {
		return held(byReference.getOrDefault(referenceId, List.of()));
	}

	/** Every locator in use. */
	synchronized List<ServiceLocatorImpl> all() {
		List<ServiceLocatorImpl> all = new ArrayList<>();
		byReference.values().forEach(bound -> all.addAll(held(bound)));
		return all;
	}

	private static List<ServiceLocatorImpl> held(List<Tracked> bound) {
		List<ServiceLocatorImpl> held = new ArrayList<>(bound.size());
		for (Tracked tracked : bound) {
			ServiceLocatorImpl locator = tracked.get();
			if (locator != null) {
				held.add(locator);
			}
		}
		return held;
	}
}
