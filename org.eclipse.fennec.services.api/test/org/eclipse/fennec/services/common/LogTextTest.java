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

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LogTextTest {

	@Test
	void whatACallerSendsStaysOnOneLine() {
		assertThat(LogText.oneLine("a\r\nb\tc\u001b[31md\u0085e\u2028f")).isEqualTo("a__b_c_[31md_e_f");
		assertThat(LogText.oneLine("Grüße, 日本 – fine")).isEqualTo("Grüße, 日本 – fine");
		assertThat(LogText.oneLine(null)).isNull();
	}

	@Test
	void whoCallsIsNamedOnOneLine() {
		assertThat(CallOrigin.requestor("me\nINFO: somebody else")).isEqualTo("me_INFO: somebody else");
	}
}
