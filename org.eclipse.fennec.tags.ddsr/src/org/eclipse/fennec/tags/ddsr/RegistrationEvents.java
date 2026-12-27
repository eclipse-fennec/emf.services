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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.ServiceEventType;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.broker.core.EventSink;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;

/**
 * The broker's registrations, heard as an {@link EventSink} — the
 * in-process side of the {@code BrokerEvents} contract — and handed on to
 * whoever listens.
 *
 * <p>A component of its own, with no references, on purpose: the broker
 * takes every sink while it activates, and a sink that needed the broker's
 * catalog would ask for the very component being activated (a circular
 * reference DS refuses — it showed in the harness, not in a slower start).
 * {@link DdsrTagSubjects} needs the catalog and listens here instead.
 *
 * <p>The listeners work on a thread of this component. The broker's
 * delivery thread only notes the registration: every consumer waits for
 * what is behind it. What arrives while they work is handed on together.
 * More than {@value #MOST_WAITING} waiting, or an event the broker lost,
 * and the listeners are told to look at everything there is instead.
 */
@Component(service = { EventSink.class, RegistrationEvents.class })
public final class RegistrationEvents implements EventSink {

	private static final Logger LOG = Logger.getLogger(RegistrationEvents.class.getName());

	/** How many registrations wait at most to be handed on. */
	static final int MOST_WAITING = 1000;

	/** Whoever wants to know what registers. */
	public interface Listener {

		/** The provider documents of the registrations since the last call, in their order. */
		void registered(List<ServiceProvider> providers);

		/** Registrations were missed: whatever is there now may be new. */
		void missed();
	}

	private final List<Listener> listeners = new CopyOnWriteArrayList<>();

	private final Executor worker;

	/** Guarded by itself, together with the two flags. */
	private final List<ServiceProvider> waiting = new ArrayList<>();

	private boolean missed;

	private boolean scheduled;

	@Activate
	public RegistrationEvents() {
		this(Executors.newSingleThreadExecutor(work -> {
			Thread thread = new Thread(work, "fennec-tags-registrations");
			thread.setDaemon(true);
			return thread;
		}));
	}

	RegistrationEvents(Executor worker) {
		this.worker = worker;
	}

	@Deactivate
	void deactivate() {
		listeners.clear();
		if (worker instanceof ExecutorService service) {
			service.shutdownNow();
		}
	}

	/** Tells the listener about every registration until the answer is closed. */
	public AutoCloseable onRegistered(Listener listener) {
		listeners.add(listener);
		return () -> listeners.remove(listener);
	}

	@Override
	public void publish(ServiceEvent event) {
		if (event == null || event.getType() != ServiceEventType.REGISTERED || event.getReference() == null
				|| !(event.getReference().getProvider() instanceof ServiceProvider provider)) {
			return;
		}
		note(provider);
	}

	@Override
	public void resyncRequired() {
		note(null);
	}

	/** @param provider who registered, {@code null} when that is not known */
	private void note(ServiceProvider provider) {
		synchronized (waiting) {
			if (provider == null || waiting.size() >= MOST_WAITING) {
				missed = true;
				waiting.clear();
			} else if (!missed) {
				waiting.add(provider);
			}
			if (scheduled) {
				return;
			}
			scheduled = true;
		}
		try {
			worker.execute(this::handOn);
		} catch (RejectedExecutionException stopped) {
			LOG.log(Level.FINE, "[Tags] a registration after the end is not handed on", stopped);
		}
	}

	private void handOn() {
		List<ServiceProvider> providers;
		boolean everything;
		synchronized (waiting) {
			providers = List.copyOf(waiting);
			everything = missed;
			waiting.clear();
			missed = false;
			scheduled = false;
		}
		tell(listener -> {
			if (everything) {
				listener.missed();
			} else {
				listener.registered(providers);
			}
		});
	}

	private void tell(Consumer<Listener> what) {
		for (Listener listener : listeners) {
			try {
				what.accept(listener);
			} catch (RuntimeException failure) {
				LOG.log(Level.WARNING, "[Tags] a registration could not be handed on", failure);
			}
		}
	}
}
