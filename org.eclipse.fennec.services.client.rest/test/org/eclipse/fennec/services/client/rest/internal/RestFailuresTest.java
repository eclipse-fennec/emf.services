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
import java.net.ConnectException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;

import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.client.DdsrException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import jakarta.ws.rs.ProcessingException;

/** Which unanswered HTTP call may be made again. */
class RestFailuresTest {

	private static DdsrException failed(HttpMethod method, IOException cause) {
		return RestFailures.unanswered("invoking pay", method, new ProcessingException(cause));
	}

	@ParameterizedTest
	@EnumSource(HttpMethod.class)
	void whatNeverFoundAConnectionMayBeMadeAgain(HttpMethod method) {
		for (IOException noConnection : new IOException[] { new ConnectException("Connection refused"),
				new UnknownHostException("gone"), new SocketTimeoutException("Connect timed out"),
				new HttpConnectTimeoutException("HTTP connect timed out") }) {
			DdsrException failure = failed(method, noConnection);
			assertThat(failure.isRepeatable()).as(noConnection.toString()).isTrue();
			assertThat(failure).hasMessageNotContaining("carried out");
		}
	}

	@Test
	void aPostThatWasSentMayNot() {
		for (IOException broken : new IOException[] { new SocketTimeoutException("Read timed out"),
				new SocketException("Connection reset"), new SocketException("Unexpected end of file from server") }) {
			DdsrException failure = failed(HttpMethod.POST, broken);
			assertThat(failure.isTransportFailure()).isTrue();
			assertThat(failure.isRepeatable()).as(broken.toString()).isFalse();
			assertThat(failure).hasMessageContaining("may have been carried out");
		}
	}

	@ParameterizedTest
	@EnumSource(value = HttpMethod.class, names = { "GET", "HEAD", "PUT", "DELETE" })
	void theseMethodsMeanTheSameTwice(HttpMethod method) {
		assertThat(failed(method, new SocketTimeoutException("Read timed out")).isRepeatable()).isTrue();
	}
}
