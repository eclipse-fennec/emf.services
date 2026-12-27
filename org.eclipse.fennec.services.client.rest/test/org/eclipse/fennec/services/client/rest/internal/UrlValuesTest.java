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

package org.eclipse.fennec.services.client.rest.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Map;

import org.junit.jupiter.api.Test;

import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.Response;

/** A value in a URL is only a value, whatever characters it has. */
class UrlValuesTest {

	@Test
	void whatIsPassedInAUrlArrivesAsItIs() throws IOException {
		try (RealHttp http = new RealHttp()) {
			http.serve("/echo", exchange -> {
				exchange.getResponseHeaders().add("X-Query", exchange.getRequestURI().getRawQuery());
				exchange.getResponseHeaders().add("X-Path", exchange.getRequestURI().getRawPath());
				exchange.sendResponseHeaders(204, -1);
				exchange.close();
			});
			WebTarget echo = http.transport(Map.of()).targetFor(http.url("/echo"));

			try (Response answer = UrlValues.query(UrlValues.segment(echo, "a/b%41"), "q&", "1+1={2}", "50%41 ä")
					.request().get()) {
				assertThat(answer.getHeaderString("X-Query")).isEqualTo("q%26=1%2B1%3D%7B2%7D&q%26=50%2541%20%C3%A4");
				assertThat(answer.getHeaderString("X-Path")).isEqualTo("/echo/a%2Fb%2541");
			}
		}
	}
}
