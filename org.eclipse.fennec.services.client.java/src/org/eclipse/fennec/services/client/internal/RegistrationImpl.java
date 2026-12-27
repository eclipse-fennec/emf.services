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

package org.eclipse.fennec.services.client.internal;

import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;
import org.eclipse.fennec.services.client.Registration;

final class RegistrationImpl implements Registration {

	private final ProviderImpl owner;
	private final ServiceProvider provider;
	private final ServiceImplementation implementation;
	private ServiceReference reference;
	private Diagnostic publishDiagnostic;

	private boolean withdrawn;

	/** Asked to withdraw. From then on nothing keeps it alive or publishes it again, whether the broker heard or not. */
	private volatile boolean withdrawing;

	/**
	 * Held while something is sent that changes what the broker holds for
	 * this registration: a withdraw and a publish must not overtake each
	 * other. Not for a heartbeat, and nothing here waits for it to read.
	 */
	private final Object exchange = new Object();

	RegistrationImpl(ProviderImpl owner, ServiceProvider provider, ServiceImplementation implementation,
			ServiceReference reference, Diagnostic publishDiagnostic) {
		this.owner = owner;
		this.provider = provider;
		this.implementation = implementation;
		this.reference = reference;
		this.publishDiagnostic = publishDiagnostic;
	}

	@Override
	public synchronized ServiceReference reference() {
		return reference;
	}

	ServiceProvider provider() {
		return provider;
	}

	synchronized boolean isWithdrawn() {
		return withdrawn;
	}

	/** Whether it still is to be withdrawn: asked for, and the broker has not taken it. */
	boolean isWithdrawing() {
		return withdrawing && !isWithdrawn();
	}

	/** Runs unless this is withdrawn or about to be; a withdraw waits for it. */
	void unlessWithdrawing(Runnable publish) {
		synchronized (exchange) {
			if (!withdrawing) {
				publish.run();
			}
		}
	}

	/** Another registration of the same implementation takes its place, so there is nothing to withdraw any more. */
	void giveUp() {
		withdrawing = true;
		synchronized (exchange) {
			withdrawn();
		}
	}

	private synchronized void withdrawn() {
		withdrawn = true;
		owner.forget(this);
	}

	/**
	 * Carries the handle over to a fresh broker reference after the
	 * heartbeat found the old one gone and published again (#52). The
	 * application keeps its {@link Registration}; only what it points at
	 * moves.
	 */
	synchronized void rebind(ServiceReference fresh, Diagnostic diagnostic) {
		this.reference = fresh;
		if (diagnostic != null) {
			this.publishDiagnostic = diagnostic;
		}
	}

	@Override
	public ServiceImplementation implementation() {
		return implementation;
	}

	@Override
	public synchronized Diagnostic diagnostic() {
		return publishDiagnostic;
	}

	@Override
	public Diagnostic update() {
		synchronized (exchange) {
			return owner.modifyInternal(provider, implementation);
		}
	}

	@Override
	public Diagnostic withdraw() {
		withdrawing = true;
		synchronized (exchange) {
			if (isWithdrawn()) {
				// idempotent — return a synthetic OK.
				return owner.synthOk();
			}
			Diagnostic d = owner.withdrawInternal(provider, implementation);
			if (d.getSeverity() != DiagnosticSeverity.ERROR && d.getSeverity() != DiagnosticSeverity.CANCEL
					// Not there: that is what was asked for.
					|| d.getCode() == DdsrDiagnostics.CODE_IMPL_NOT_PUBLISHED) {
				withdrawn();
			}
			return d;
		}
	}
}
