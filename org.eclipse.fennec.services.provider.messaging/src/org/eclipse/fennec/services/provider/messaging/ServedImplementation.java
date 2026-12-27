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
package org.eclipse.fennec.services.provider.messaging;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;

/**
 * The service behind a contract, found by its filter and kept in use.
 *
 * <p>One object per service, taken when the first call needs it and given
 * back when the service goes or the contract is no longer served — as a
 * reference of a component would. Calls share it: a prototype per call would
 * have to be given back when the call is over, and an answer that comes later
 * or a stream has no such moment here. A service another one ranks above
 * stays in use until it goes itself, so a call or a stream it is busy with
 * ends in peace.
 *
 * <p>Taking a service, and giving it back, may run foreign code; neither is
 * done under a lock.
 */
final class ServedImplementation implements AutoCloseable {

	private record Held(ServiceObjects<Object> objects, Object service) {

		void release() {
			try {
				objects.ungetService(service);
			} catch (RuntimeException alreadyGone) {
				// The framework, or the service, got there first.
			}
		}
	}

	private final BundleContext context;

	private final String filter;

	/** The component id of whoever serves; it is no implementation itself. */
	private final Object self;

	private final Runnable changed;

	private final ServiceListener listener = this::serviceChanged;

	private final Map<ServiceReference<?>, Held> held = new HashMap<>();

	/** What a call gets; looked for again after every change. */
	private ServiceReference<Object> best;

	/** Counts the changes, so that a search a change overtook is not kept. */
	private long changes;

	private boolean closed;

	/**
	 * @param changed told, on the thread of a service event, that another
	 *                service may stand behind the contract now
	 * @throws IllegalStateException for a filter that is none
	 */
	ServedImplementation(BundleContext context, String filter, Object self, Runnable changed) {
		this.context = context;
		this.filter = filter;
		this.self = self;
		this.changed = changed;
		try {
			context.addServiceListener(listener, filter);
		} catch (InvalidSyntaxException malformed) {
			throw new IllegalStateException("service filter is not a filter: " + filter, malformed);
		}
	}

	/** The service, or {@code null} when nothing implements the contract now. */
	Object current() {
		ServiceReference<Object> reference;
		long seen;
		synchronized (this) {
			if (closed) {
				return null;
			}
			reference = best;
			seen = changes;
		}
		if (reference == null) {
			reference = find();
			if (reference == null) {
				return null;
			}
			synchronized (this) {
				if (seen == changes) {
					best = reference;
				}
			}
		}
		synchronized (this) {
			Held there = held.get(reference);
			if (there != null) {
				return there.service();
			}
		}
		return take(reference);
	}

	private Object take(ServiceReference<Object> reference) {
		ServiceObjects<Object> objects = context.getServiceObjects(reference);
		Object service = objects == null ? null : objects.getService();
		if (service == null) {
			return null;
		}
		Held taken = new Held(objects, service);
		Held there;
		synchronized (this) {
			there = held.get(reference);
			if (there == null && !closed && reference.getBundle() != null) {
				held.put(reference, taken);
				return service;
			}
		}
		// Another call was faster, or the service went meanwhile.
		taken.release();
		return there == null ? null : there.service();
	}

	/** The highest ranked service that matches and is no transport of the contract itself. */
	@SuppressWarnings("unchecked")
	private ServiceReference<Object> find() {
		ServiceReference<?>[] candidates;
		try {
			candidates = context.getServiceReferences((String) null, filter);
		} catch (InvalidSyntaxException malformed) {
			throw new IllegalStateException("service filter is not a filter: " + filter, malformed);
		}
		ServiceReference<?> found = null;
		for (ServiceReference<?> candidate : candidates == null ? new ServiceReference<?>[0] : candidates) {
			// Another transport of the same contract is not an implementation
			// of it: DS copies `ddsr.contract` from a distribution's
			// configuration onto the service it registers, so without this the
			// two generic distributions serve each other.
			if (candidate.getProperty("ddsr.distribution") != null
					|| self != null && self.equals(candidate.getProperty("component.id"))) {
				continue;
			}
			if (found == null || candidate.compareTo(found) > 0) {
				found = candidate;
			}
		}
		return (ServiceReference<Object>) found;
	}

	private void serviceChanged(ServiceEvent event) {
		Held gone = null;
		synchronized (this) {
			changes++;
			best = null;
			if (event.getType() == ServiceEvent.UNREGISTERING) {
				gone = held.remove(event.getServiceReference());
			}
		}
		if (gone != null) {
			gone.release();
		}
		changed.run();
	}

	/** Gives everything back. A call still on its way finds no service any more. */
	@Override
	public void close() {
		try {
			context.removeServiceListener(listener);
		} catch (IllegalStateException stopped) {
			// removed with the bundle
		}
		List<Held> all;
		synchronized (this) {
			closed = true;
			best = null;
			all = List.copyOf(held.values());
			held.clear();
		}
		all.forEach(Held::release);
	}
}
