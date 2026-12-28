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

package org.eclipse.fennec.services.rsa.topology;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;
import org.osgi.service.metatype.annotations.Option;

/**
 * What this topology manager does on its own.
 *
 * <p>{@code promiscuous} — the specification's word — exports every
 * service that asks and imports every endpoint anyone here waits for.
 * {@code manual} does neither: the admin is there, and whoever calls it
 * decides. The TCK is one such caller; it drives exports itself and
 * counts what is left afterwards, so a manager acting alongside it turns
 * every test red.
 */
@ObjectClassDefinition(name = "Fennec Services RSA Topology",
		description = "Whether services are exported and imported automatically, or left to whoever calls the admin.")
public @interface TopologyPolicy {

	String PID = "org.eclipse.fennec.services.rsa.topology";

	String PROMISCUOUS = "promiscuous";

	String MANUAL = "manual";

	@AttributeDefinition(name = "Policy",
			description = "promiscuous: export what asks, import what is waited for. manual: do nothing on your own.",
			options = { @Option(label = "promiscuous", value = PROMISCUOUS),
					@Option(label = "manual", value = MANUAL) })
	String policy() default PROMISCUOUS;

	/**
	 * Whether anything is imported: what somebody here waits for, and the
	 * endpoints a discovery reports. With {@link #policy()} manual, only the
	 * latter are.
	 *
	 * <p>Separate from {@link #policy()} because exporting and importing
	 * are separate decisions, and a deployment often wants one without
	 * the other: a node that only consumes exports nothing, and a test
	 * that drives the admin itself still wants what discovery finds to
	 * arrive.
	 */
	@AttributeDefinition(name = "Import policy",
			description = "promiscuous: import what is waited for and every endpoint a discovery reports. manual: import nothing "
					+ "on your own.",
			options = { @Option(label = "promiscuous", value = PROMISCUOUS),
					@Option(label = "manual", value = MANUAL) })
	String import_policy() default PROMISCUOUS;

	/**
	 * Which interfaces may be imported at all. A service of somebody else
	 * is only as trustworthy as whoever may register at the broker, and a
	 * component inside the application rarely expects one.
	 */
	@AttributeDefinition(name = "Importable interfaces", required = false,
			description = "The interfaces that may be imported: full names, or packages with everything below them "
					+ "as com.acme.api.*. Everything else is served from this framework only. Empty: every interface "
					+ "somebody waits for, with a warning; * says the same without it.")
	String[] import_interfaces() default {};
}
