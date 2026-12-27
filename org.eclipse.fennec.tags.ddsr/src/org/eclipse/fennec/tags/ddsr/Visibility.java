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

package org.eclipse.fennec.tags.ddsr;

import java.util.LinkedHashSet;
import java.util.Set;

import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.tags.service.TagService;
import org.eclipse.fennec.tags.service.TagSubjects.Subject;

/**
 * What a caller of the facade under one tag may see (#279): a
 * registration is visible when its implementation or its contract carries
 * a tag at or under the path — whatever the origin, administrator,
 * provider or rule. The broker's own consumer contracts are always
 * visible: they are how the caller reaches the facade at all.
 *
 * <p>Judged by the document at hand, not by a name: two versions of an
 * implementation may carry different tags, and each is seen where its own
 * are.
 */
final class Visibility {

	/** The broker contracts a consumer needs to find the facade itself. */
	static final Set<String> INFRASTRUCTURE = Set.of("BrokerLookup", "BrokerEvents", "BrokerCatalog");

	private final TagService tags;

	private final String tag;

	private Visibility(TagService tags, String tag) {
		this.tags = tags;
		this.tag = tag;
	}

	static Visibility under(TagService tags, String tag) {
		return new Visibility(tags, tag);
	}

	/** Whether a contract, and everything that implements it, is visible. */
	boolean contract(ServiceInterface contract) {
		return contract.getName() != null && (INFRASTRUCTURE.contains(contract.getName())
				|| tags.carries(tag, DdsrTagSubjects.subject(contract)));
	}

	/**
	 * The contracts an implementation is visible for, of those it serves;
	 * empty when it is not visible at all.
	 */
	Set<ServiceInterface> contractsOf(ServiceImplementation implementation) {
		Set<ServiceInterface> visible = new LinkedHashSet<>();
		for (ServiceInterface contract : implementation.getServiceInterfaces()) {
			Subject subject = DdsrTagSubjects.subject(implementation, contract);
			if (contract(contract) || subject != null && tags.carries(tag, subject)) {
				visible.add(contract);
			}
		}
		return visible;
	}
}
