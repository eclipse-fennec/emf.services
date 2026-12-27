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

import org.eclipse.fennec.services.Diagnostic;

/**
 * Thrown by the SDK when a broker action is refused (ERROR or CANCEL
 * severity) or when transport fails. The original {@link Diagnostic}
 * — when the broker returned one — is attached.
 */
public class DdsrException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final transient Diagnostic diagnostic;
	private final boolean transportFailure;
	private final boolean repeatable;

	public DdsrException(String message) {
		super(message);
		this.diagnostic = null;
		this.transportFailure = false;
		this.repeatable = false;
	}

	public DdsrException(String message, Throwable cause) {
		super(message, cause);
		this.diagnostic = null;
		this.transportFailure = false;
		this.repeatable = false;
	}

	/** A failure with words of its own, and the Diagnostic it was read from. */
	protected DdsrException(String message, Diagnostic diagnostic) {
		super(message);
		this.diagnostic = diagnostic;
		this.transportFailure = false;
		this.repeatable = false;
	}

	private DdsrException(String message, Throwable cause, boolean transportFailure, boolean repeatable) {
		super(message, cause);
		this.diagnostic = null;
		this.transportFailure = transportFailure;
		this.repeatable = repeatable;
	}

	/**
	 * The transport failed, and nothing is known about the call itself. A
	 * proxy binds to another registration for the next call and does not
	 * repeat this one. Where the transport knows more it says so with
	 * {@link #notSent} or {@link #unanswered}.
	 */
	public static DdsrException transport(String message, Throwable cause) {
		return new DdsrException(message, cause, true, false);
	}

	/**
	 * The call certainly never left this node, or was never handed over:
	 * connection refused, no connection, withdrawn before it was sent. A
	 * proxy makes it again, once, with another registration (#59).
	 */
	public static DdsrException notSent(String message, Throwable cause) {
		return new DdsrException(message, cause, true, true);
	}

	/**
	 * The call was sent and no answer came. The provider may have carried
	 * it out, and the message says so.
	 *
	 * @param repeatable whether carrying it out twice is the same as once,
	 *        as HTTP says of GET, HEAD, PUT and DELETE. Only then a proxy
	 *        makes the call again.
	 */
	public static DdsrException unanswered(String message, Throwable cause, boolean repeatable) {
		return new DdsrException(message + " — the call may have been carried out", cause, true, repeatable);
	}

	/** The provider could not be reached or did not answer, as opposed to an answer that is a failure. */
	public boolean isTransportFailure() {
		return transportFailure;
	}

	/**
	 * Whether the same call may be made again without the risk that it is
	 * carried out twice where that matters. A caller that wants to repeat a
	 * call asks this; a proxy has then done so once already, if there was
	 * another registration.
	 */
	public boolean isRepeatable() {
		return repeatable;
	}

	public DdsrException(Diagnostic diagnostic) {
		super(diagnostic.getMessage() != null
				? diagnostic.getMessage() + " (code=" + diagnostic.getCode() + ")"
				: "broker error (code=" + diagnostic.getCode() + ")");
		this.diagnostic = diagnostic;
		this.transportFailure = false;
		this.repeatable = false;
	}

	/** May be null if no diagnostic was available (e.g. transport failure). */
	public Diagnostic diagnostic() {
		return diagnostic;
	}
}
