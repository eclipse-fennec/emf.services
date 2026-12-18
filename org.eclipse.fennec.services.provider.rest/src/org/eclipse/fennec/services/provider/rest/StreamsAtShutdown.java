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

import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.Constants;
import org.osgi.framework.SynchronousBundleListener;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;

/**
 * Ends the open streams when the framework begins to stop (#378): the
 * system bundle says {@code STOPPING} before any bundle is stopped, so
 * the streams are over before the HTTP whiteboard waits for them.
 */
@Component(service = {}, immediate = true)
public final class StreamsAtShutdown {

	private final BundleContext context;

	private final SynchronousBundleListener stopping = event -> {
		if (event.getType() == BundleEvent.STOPPING
				&& event.getBundle().getBundleId() == Constants.SYSTEM_BUNDLE_ID) {
			OpenStreams.endAll();
		}
	};

	@Activate
	public StreamsAtShutdown(BundleContext context) {
		this.context = context;
		context.addBundleListener(stopping);
	}

	@Deactivate
	void deactivate() {
		try {
			context.removeBundleListener(stopping);
		} catch (IllegalStateException stopped) {
			// the bundle is stopping; its listeners go with it
		}
		// This bundle stops: its streams must not outlive it.
		OpenStreams.endAll();
	}
}
