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

import java.util.Map;

/**
 * Which node of a framework a service is a part of (#397).
 *
 * <p>A framework is one node unless it is told otherwise, and then its
 * client, transports and admins carry no name. Where there are several,
 * each has one, and every part of a node is a factory configuration that
 * says it as {@value #PROPERTY}: the references between the parts select
 * by it. Named and unnamed do not mix, because Declarative Services gives
 * a component either its one configuration or factory configurations.
 */
public final class FennecNode {

	/** The service property that names the node. */
	public static final String PROPERTY = "fennec.node";

	private FennecNode() {
	}

	/** The node a configuration speaks of, or {@code null} where the framework is one node. */
	public static String of(Map<String, ?> properties) {
		Object name = properties.get(PROPERTY);
		return name == null ? null : String.valueOf(name);
	}
}
