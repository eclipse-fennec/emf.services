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

package org.eclipse.fennec.services.flavor.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class PublicUrlTest {

	@Test
	void theMountPathIsAppendedWithExactlyOneSlash() {
		assertThat(PublicUrl.of("https://gateway.example/payments/", "public.url"))
				.isEqualTo(new PublicUrl("https://gateway.example", "/payments"));
		assertThat(PublicUrl.of("http://host:9091/payments", "public.url").pathOf("/persons"))
				.isEqualTo("/payments/persons");
		assertThat(PublicUrl.of("http://host:9091/", "public.url").pathOf("persons")).isEqualTo("/persons");
		assertThat(PublicUrl.of("http://host:9091", "public.url").pathOf("/")).isEmpty();
	}

	@Test
	void whatIsNoAddressIsRefusedByTheNameOfItsSetting() {
		for (String none : new String[] { null, "", "host:9091/x", "/payments", "http://a b" }) {
			assertThatIllegalArgumentException().isThrownBy(() -> PublicUrl.of(none, "public.url"))
					.withMessageStartingWith("public.url");
		}
	}
}
