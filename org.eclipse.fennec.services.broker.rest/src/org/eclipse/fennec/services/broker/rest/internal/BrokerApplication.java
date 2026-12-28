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
package org.eclipse.fennec.services.broker.rest.internal;

import org.eclipse.fennec.services.security.rest.SecurityNames;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.jakartars.whiteboard.propertytypes.JakartarsApplicationBase;
import org.osgi.service.jakartars.whiteboard.propertytypes.JakartarsName;

import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Application;

/**
 * The broker's replacement for the whiteboard's default application:
 * where the hand-written resources — events, consumers, registry —
 * live, now with an authentication mode of its own (SECURITY.md §7a).
 *
 * <p>A replacement rather than a named application of its own, because
 * the default application is where a plain {@code @JakartarsResource}
 * lands and where the server-span filter of telemetry.rest looks for
 * it. Taking its name keeps both, and every path stays where it was.
 *
 * <p>The class says nothing about authentication; the configuration
 * does. Declarative Services copies a component's configuration onto
 * the service it registers, so {@code fennec.auth} and the extension
 * selector that requires the matching filter arrive as properties of
 * this application — from the same placeholder as the three generic
 * broker contracts, so the four cannot disagree.
 *
 * <p>Required configuration: without one there is no application, and
 * the resources, which require an authentication filter, are not
 * served at all.
 *
 * <p>It is there only once the filter of its mode is (the reference
 * {@code authentication}, never used for anything else, with
 * {@code authentication.target} from the configuration). The extension
 * selector alone would keep it from being served without the filter, but
 * not from taking the place of the whiteboard's built-in default: that
 * one is then withdrawn while the HTTP service is still starting, and
 * Felix HTTP can end its start on a servlet withdrawn at that moment and
 * answer 404 to everything from then on (#396). As it is, the built-in
 * default stays until this application takes over its path. It states no
 * mode, so the resources stay down there. Fail closed both ways.
 */
@Component(service = Application.class,
		configurationPid = "org.eclipse.fennec.services.broker.rest.application",
		configurationPolicy = ConfigurationPolicy.REQUIRE,
		reference = @Reference(name = BrokerApplication.AUTHENTICATION, service = ContainerRequestFilter.class,
				target = SecurityNames.SELECT_ANY_AUTH))
@JakartarsApplicationBase("/")
@JakartarsName(".default")
public class BrokerApplication extends Application {

	/** The filter of this application's mode, waited for and never injected. */
	static final String AUTHENTICATION = "authentication";
}
