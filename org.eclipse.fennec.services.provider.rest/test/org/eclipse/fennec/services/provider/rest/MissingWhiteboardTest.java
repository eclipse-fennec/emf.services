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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.lang.reflect.Proxy;
import java.util.Hashtable;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.cm.ConfigurationEvent;

/** What a node is told that is to serve over REST and has nothing to serve with. */
class MissingWhiteboardTest {

	private static final String RSA = "org.eclipse.fennec.services.rsa.distribution.rest";

	private static final String GENERIC = "org.eclipse.fennec.services.provider.rest";

	@Test
	@DisplayName("no bundle with a whiteboard: said for the generic distribution and for an RSA node")
	void noBundle() throws Exception {
		Bundle other = bundle("some.bundle", "osgi.service;objectClass=\"x.Y\"", Bundle.ACTIVE);

		assertThat(missing(GENERIC + "~payment", GENERIC, false, other)).contains("no bundle of this framework");
		assertThat(missing(RSA, null, false, other)).contains("no bundle of this framework");
	}

	@Test
	@DisplayName("the bundle is there: it is named, and what it still needs")
	void noConfiguration() throws Exception {
		String whiteboard = "osgi.service;objectClass=\"org.osgi.service.jakartars.runtime.JakartarsServiceRuntime\"";

		assertThat(missing(RSA, null, false, bundle("the.whiteboard", whiteboard, Bundle.ACTIVE)))
				.contains("the.whiteboard is started").contains("needs its configuration");
		assertThat(missing(RSA, null, false, bundle("the.whiteboard", whiteboard, Bundle.RESOLVED)))
				.contains("the.whiteboard is installed but not started");
	}

	@Test
	void nothingIsSaidWhereNothingIsMissing() throws Exception {
		assertThat(missing(RSA, null, true)).isNull();
		assertThat(missing("something.else", null, false)).isNull();
	}

	@Test
	@DisplayName("a changed configuration has no factory PID, unless it is a factory's")
	void theEventOfASingleConfigurationIsTaken() {
		MissingWhiteboard component = new MissingWhiteboard(fake(BundleContext.class, Map.of()),
				fake(ConfigurationAdmin.class, Map.of()));
		try {
			for (String pid : new String[] { "some.other", RSA }) {
				assertThatCode(() -> component.configurationEvent(new ConfigurationEvent(
						fake(ServiceReference.class, Map.of()), ConfigurationEvent.CM_UPDATED, null, pid)))
						.doesNotThrowAnyException();
			}
		} finally {
			component.deactivate();
		}
	}

	private static String missing(String pid, String factoryPid, boolean whiteboard, Bundle... bundles)
			throws Exception {
		Configuration configuration = fake(Configuration.class,
				factoryPid == null ? Map.of("getPid", pid) : Map.of("getPid", pid, "getFactoryPid", factoryPid));
		ServiceReference<?> runtime = fake(ServiceReference.class, Map.of());
		MissingWhiteboard component = new MissingWhiteboard(
				fake(BundleContext.class,
						whiteboard ? Map.of("getServiceReference", runtime) : Map.of("getBundles", bundles)),
				fake(ConfigurationAdmin.class,
						Map.of("listConfigurations", new Configuration[] { configuration })));
		try {
			return component.missing();
		} finally {
			component.deactivate();
		}
	}

	private static Bundle bundle(String name, String provided, int state) {
		return fake(Bundle.class, Map.of("getSymbolicName", name, "getState", state, "getHeaders",
				new Hashtable<>(Map.of("Provide-Capability", provided))));
	}

	private static <T> T fake(Class<T> type, Map<String, Object> answers) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
				(proxy, method, arguments) -> answers.get(method.getName())));
	}
}
