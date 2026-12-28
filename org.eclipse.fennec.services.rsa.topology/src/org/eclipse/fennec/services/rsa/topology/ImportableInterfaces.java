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

import java.util.Arrays;
import java.util.List;

/**
 * The interfaces a deployment says a node may import.
 *
 * <p>{@link RemoteInterfaces} keeps the parts of a node local. It cannot
 * know the application: an interface that is only for its inside looks the
 * same as one somebody else is meant to offer. The deployment knows, and
 * says it here.
 *
 * @param stated full names, or packages with everything below them as
 *            {@code com.acme.api.*}; empty when nothing is said, and then
 *            every interface may be imported
 */
record ImportableInterfaces(List<String> stated) {

	/** Nothing said: everything somebody waits for. */
	static final ImportableInterfaces ALL = new ImportableInterfaces(List.of());

	static ImportableInterfaces of(String[] stated) {
		return stated == null ? ALL
				: new ImportableInterfaces(
						Arrays.stream(stated).map(String::strip).filter(entry -> !entry.isEmpty()).distinct().toList());
	}

	boolean unlimited() {
		return stated.isEmpty();
	}

	boolean allows(String interfaceName) {
		return unlimited() || stated.stream().anyMatch(entry -> covers(entry, interfaceName));
	}

	private static boolean covers(String entry, String interfaceName) {
		return "*".equals(entry)
				|| (entry.endsWith(".*") ? interfaceName.startsWith(entry.substring(0, entry.length() - 1))
						: interfaceName.equals(entry));
	}

	/** What is stated and never imported all the same, because it belongs to every node itself. */
	List<String> neverRemote() {
		return stated.stream().filter(entry -> !entry.endsWith("*") && !RemoteInterfaces.mayBeRemote(entry)).toList();
	}
}
