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

package org.eclipse.fennec.services.common;

/**
 * How a component says that a service it needs has to be one of this
 * framework.
 *
 * <p>A node may import services, and an imported one looks like any other
 * to a reference without a target. For a part that decides who may do what,
 * or that holds a secret, that is not good enough: it is asked for with
 * {@link #TARGET}, whatever a topology manager chose to import.
 */
public final class LocalServices {

	/** Every service except one that was imported from another framework. */
	public static final String TARGET = "(!(service.imported=*))";

	private LocalServices() {
	}
}
