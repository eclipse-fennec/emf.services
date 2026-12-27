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
package org.eclipse.fennec.services.broker.core.internal;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.broker.core.EventSink;

/**
 * All event sinks as one: the broker has a single sink, and transports
 * come and go behind it.
 *
 * <p>Each sink is isolated: one that throws — against its contract — must
 * not stop the others from being served. That includes errors: a bundle
 * that is being stopped answers with a {@link LinkageError}.
 */
final class EventSinks implements EventSink {

	private static final Logger LOG = Logger.getLogger(EventSinks.class.getName());

	private final List<EventSink> sinks = new CopyOnWriteArrayList<>();

	void add(EventSink sink) {
		sinks.add(sink);
	}

	void remove(EventSink sink) {
		sinks.remove(sink);
	}

	@Override
	public void publish(ServiceEvent event) {
		each(sink -> sink.publish(event));
	}

	@Override
	public void resyncRequired() {
		each(EventSink::resyncRequired);
	}

	private void each(Consumer<EventSink> call) {
		for (EventSink sink : sinks) {
			try {
				call.accept(sink);
			} catch (Throwable sinkFailure) {
				LOG.log(Level.WARNING, "[DDSR] an event sink failed, the others go on", sinkFailure);
			}
		}
	}
}
