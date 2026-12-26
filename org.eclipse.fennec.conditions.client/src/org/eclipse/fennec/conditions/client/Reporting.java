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

package org.eclipse.fennec.conditions.client;

import org.osgi.annotation.versioning.ProviderType;

/** Something this node reports to the conditions that expect it (#408). */
@ProviderType
public interface Reporting extends AutoCloseable {

	/**
	 * What is said from now on. Returns at once, and may be called as often
	 * as the caller looks; the same again is sent only when it is due.
	 *
	 * @param reason in words, for whoever looks at the state; may be null
	 */
	void set(boolean fulfilled, String reason);

	/**
	 * Ends repeating it, so what was said last lapses. Whoever wants it to
	 * end at once says {@code set(false, …)} first and stays a moment.
	 */
	@Override
	void close();
}
