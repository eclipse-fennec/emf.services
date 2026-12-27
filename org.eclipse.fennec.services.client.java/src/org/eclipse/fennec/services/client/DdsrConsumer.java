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

package org.eclipse.fennec.services.client;

import java.util.List;
import java.util.Optional;

import org.eclipse.fennec.services.FlavorKind;

/**
 * Consumer-side facade. The consumer enumerates available services
 * and (post-Increment-3) subscribes to lifecycle events.
 *
 * <p>{@link ServiceLocator} bundles a reference with its owning
 * implementation and transport flavor, so the consumer has the full
 * URL / topic mapping in hand and can invoke without an additional
 * roundtrip.
 */
public interface DdsrConsumer {

	/**
	 * How this consumer names itself to the broker: what its session and
	 * its lookups carry. Configured, or made up for this run.
	 */
	String consumerId();

	/**
	 * Look up all references for {@code interfaceName}, optionally
	 * narrowed by an LDAP {@code filter} (currently passed through to
	 * the broker; broker support is no-op as of writing).
	 *
	 * <p>The consumer's installed flavor plugins determine what gets
	 * returned: a REST-only client gets only REST-flavored implementations.
	 *
	 * <p>Returns an empty list (never null) if nothing matches.
	 *
	 * <p>A locator follows its service for as long as somebody holds it
	 * or a proxy made from it.
	 */
	List<ServiceLocator> find(String interfaceName, String filter);

	/**
	 * Says that this consumer no longer uses a reference.
	 *
	 * <p>A lookup makes the client claim the references it found, and the
	 * session it renews carries those claims. A claim is what a
	 * {@code DEPRECATE_AND_DRAIN} handover waits for: the predecessor
	 * stays alive until the last consumer has let go. This is how to let
	 * go.
	 *
	 * <p>Not calling it is safe and simply means the claim lasts until
	 * the service disappears; the cost is a handover that waits for a
	 * consumer which has in truth already moved on.
	 *
	 * @param referenceId the id of the reference, as
	 *        {@link ServiceLocator#reference()} reports it
	 */
	void release(String referenceId);

	/**
	 * Subscribes to lifecycle events for {@code interfaceName}.
	 * <p>
	 * The stream is opened on the first listener and closed with the
	 * last; a lookup counts as one that stays, because the locators it
	 * found follow their service. Delivery needs an event transport to be installed
	 * ({@link EventSource}); without one, registration is accepted but
	 * nothing arrives — a client that cannot stream should not fail, it
	 * should just not notify.
	 *
	 * @param interfaceName the {@code ServiceInterface.name} to watch
	 * @param filter        reserved for an LDAP filter; not evaluated yet
	 * @param listener      receives the events
	 * @return a handle; closing it removes the listener
	 */
	AutoCloseable addServiceListener(String interfaceName, String filter, DdsrServiceListener listener);

	/**
	 * Removes a listener registered with
	 * {@link #addServiceListener}. Equivalent to closing the handle that
	 * call returned; both exist because the model describes
	 * add/remove and callers sometimes have only the listener at hand.
	 */
	void removeServiceListener(DdsrServiceListener listener);

	/**
	 * Like {@link #findFirst(String, String)}, for a contract that is only
	 * served over one flavor, as what the broker itself offers: finds it
	 * although this consumer does not name that flavor. Holds for this
	 * contract from here on, also when the locator binds anew. An invoker
	 * for the flavor has to be there.
	 */
	Optional<ServiceLocator> findFirst(String interfaceName, String filter, FlavorKind servedOver);

	/**
	 * Convenience for "give me one if any" — returns the first locator
	 * from {@link #find} or empty.
	 */
	default Optional<ServiceLocator> findFirst(String interfaceName, String filter) {
		List<ServiceLocator> hits = find(interfaceName, filter);
		return hits.isEmpty() ? Optional.empty() : Optional.of(hits.get(0));
	}
}
