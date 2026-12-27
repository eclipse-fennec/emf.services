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

import java.util.Objects;

import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;

/**
 * Keeps the service behind a contract in use between calls.
 *
 * <p>A dispatcher takes the implementation for one call and gives it
 * back, which is the right way to use a service one does not own — and
 * the wrong thing to be the only user. Most implementations are delayed
 * Declarative Services components: built when the first bundle takes
 * them, <em>disposed when the last one lets go</em>. With nobody else
 * holding it, every call builds the component and every return disposes
 * of it, and two calls at once race the disposal: the second is handed
 * nothing, or an instance on its way out, and the framework refuses to
 * take back what it no longer counts. The caller saw a 500 for a
 * request that was perfectly good — about one in two hundred under
 * load, and the reason a node that looked up twice at start sometimes
 * never imported anything.
 *
 * <p>So one use is held for as long as the implementation is the one a
 * call would get, and only moved when another service takes its place.
 * A call still takes and returns its own; it just never is the last.
 */
final class HeldImplementation {

	private final BundleContext context;

	private ServiceReference<?> held;

	/** Nobody calls any more: nothing is held from here on. */
	private boolean closed;

	HeldImplementation(BundleContext context) {
		this.context = context;
	}

	/**
	 * The same service objects, with their service now held.
	 *
	 * @param current what a call is about to use, or {@code null} when
	 *                nothing implements the contract right now
	 */
	ServiceObjects<Object> holding(ServiceObjects<Object> current) {
		ServiceReference<?> reference = current == null ? null : current.getServiceReference();
		synchronized (this) {
			if (closed || Objects.equals(reference, held)) {
				return current;
			}
		}
		// Taking a service may activate a component, and giving one back may
		// dispose of it: foreign code, called without this lock.
		ServiceReference<?> taken = take(reference);
		ServiceReference<?> previous;
		synchronized (this) {
			if (closed || Objects.equals(taken, held)) {
				// Another call was faster, or the dispatcher went.
				previous = taken;
			} else {
				previous = held;
				held = taken;
			}
		}
		release(previous);
		return current;
	}

	private ServiceReference<?> take(ServiceReference<?> reference) {
		if (reference == null) {
			return null;
		}
		try {
			// A use of this bundle's own, never handed to anyone: it is
			// there to be counted.
			return context.getService(reference) == null ? null : reference;
		} catch (RuntimeException gone) {
			// The service left between being found and being taken. The
			// call finds that out for itself.
			return null;
		}
	}

	/** Lets go of the service — the dispatcher is going. A call still on its way holds nothing any more. */
	void release() {
		ServiceReference<?> previous;
		synchronized (this) {
			closed = true;
			previous = held;
			held = null;
		}
		release(previous);
	}

	/**
	 * Says when a service is unregistered, on the thread that does it — or at
	 * once, where it is already.
	 *
	 * @return stops watching
	 */
	Runnable whenGone(ServiceReference<?> reference, Runnable gone) {
		ServiceListener listener = event -> {
			if (event.getType() == ServiceEvent.UNREGISTERING && reference.equals(event.getServiceReference())) {
				gone.run();
			}
		};
		try {
			context.addServiceListener(listener, "(" + Constants.SERVICE_ID + "="
					+ reference.getProperty(Constants.SERVICE_ID) + ")");
		} catch (InvalidSyntaxException impossible) {
			throw new IllegalStateException(impossible);
		} catch (IllegalStateException stopping) {
			// This bundle is on its way out, and its streams with it.
			gone.run();
			return () -> {
			};
		}
		if (reference.getBundle() == null) {
			gone.run();
		}
		return () -> {
			try {
				context.removeServiceListener(listener);
			} catch (IllegalStateException stopped) {
				// the framework removed it with the bundle
			}
		};
	}

	private void release(ServiceReference<?> reference) {
		if (reference == null) {
			return;
		}
		try {
			context.ungetService(reference);
		} catch (RuntimeException alreadyGone) {
			// The framework, or the service, got there first.
		}
	}
}
