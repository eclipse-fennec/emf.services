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

package org.eclipse.fennec.conditions.ddsr;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.broker.core.EventSink;
import org.osgi.service.component.annotations.Component;

/**
 * Says that the registry changed, heard as one of the broker's event
 * sinks.
 *
 * <p>A component of its own, with no references: the broker takes every
 * sink while it activates, and a sink that needed the broker's catalog
 * would be a circle DS refuses.
 */
@Component(service = { EventSink.class, RegistryChanges.class })
public final class RegistryChanges implements EventSink {

	private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

	AutoCloseable onChange(Runnable changed) {
		listeners.add(changed);
		return () -> listeners.remove(changed);
	}

	@Override
	public void publish(ServiceEvent event) {
		listeners.forEach(Runnable::run);
	}
}
