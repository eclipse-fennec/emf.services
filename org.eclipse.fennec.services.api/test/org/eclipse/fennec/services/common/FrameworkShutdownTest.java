/**
 * Copyright (c) 2026 Data In Motion and others.
 * All rights reserved.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Data In Motion - initial API and implementation
 */
package org.eclipse.fennec.services.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;

class FrameworkShutdownTest {

	@Test
	@DisplayName("going down is what the system bundle says, from STOPPING on")
	void itFollowsTheSystemBundle() {
		BundleContext context = mock(BundleContext.class);
		Bundle system = mock(Bundle.class);
		when(context.getBundle(0)).thenReturn(system);
		when(system.getState()).thenReturn(Bundle.STARTING, Bundle.ACTIVE, Bundle.STOPPING, Bundle.RESOLVED);

		BooleanSupplier underWay = FrameworkShutdown.isUnderWay(context);

		assertThat(underWay.getAsBoolean()).as("starting").isFalse();
		assertThat(underWay.getAsBoolean()).as("active").isFalse();
		assertThat(underWay.getAsBoolean()).as("stopping").isTrue();
		assertThat(underWay.getAsBoolean()).as("stopped").isTrue();
	}
}
