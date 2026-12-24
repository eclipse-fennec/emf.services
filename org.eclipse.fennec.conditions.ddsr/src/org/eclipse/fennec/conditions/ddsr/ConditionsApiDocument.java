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

import java.net.URL;

import org.eclipse.fennec.services.broker.core.BrokerApiDocument;
import org.osgi.framework.BundleContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;

/** Offers the {@code Conditions} contract to the broker for announcement, so a lookup finds it. */
@Component(service = BrokerApiDocument.class)
public final class ConditionsApiDocument implements BrokerApiDocument {

	private final URL document;

	@Activate
	public ConditionsApiDocument(BundleContext context) {
		this.document = context.getBundle().getEntry("conditions-api.xmi");
	}

	@Override
	public URL document() {
		return document;
	}
}
