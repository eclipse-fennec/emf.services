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

package org.eclipse.fennec.services.xmi.codec;

/**
 * What the stream of a document says when it gives up: it is larger than
 * its reader takes, too slow, or broken off. That says nothing about the
 * document, so the codec passes it on instead of calling the document
 * malformed. Unchecked, because a parser makes a fault of the document of an
 * {@link java.io.IOException}.
 */
public abstract class UnreadBodyException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	protected UnreadBodyException(String message, Throwable cause) {
		super(message, cause);
	}
}
