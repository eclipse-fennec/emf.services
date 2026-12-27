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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.flavor.rest.RestPlacement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.Response;

/** What the HTTP client may not do on its own: send a POST again, or follow a redirect. */
class RestTransportSendsOnceTest {

	private RealHttp http;

	@BeforeEach
	void up() throws IOException {
		http = new RealHttp();
	}

	@AfterEach
	void down() {
		http.close();
	}

	private Response send(RestTransport transport, String url, HttpMethod method) {
		return RestServiceInvoker.send(transport.targetFor(url), method,
				RestPlacement.of(ServicesFactory.eINSTANCE.createRestOperationFlavor(), Map.of()), "text/plain",
				"text/plain", Map.of(), null);
	}

	/** Takes requests, and closes each connection instead of answering. */
	private static final class NeverAnswers implements AutoCloseable {

		private final ServerSocket socket = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());

		private final List<String> requests = new CopyOnWriteArrayList<>();

		NeverAnswers() throws IOException {
			Thread thread = new Thread(() -> {
				while (!socket.isClosed()) {
					try (Socket connection = socket.accept()) {
						String request = head(connection.getInputStream());
						requests.add(request.substring(0, request.indexOf("\r\n")));
						// The rest of the request, so that closing is an end and no reset.
						connection.setSoTimeout(200);
						connection.getInputStream().readAllBytes();
					} catch (IOException done) {
						// read, or closed
					}
				}
			}, "never-answers");
			thread.setDaemon(true);
			thread.start();
		}

		private static String head(InputStream in) throws IOException {
			StringBuilder head = new StringBuilder();
			while (head.indexOf("\r\n\r\n") < 0) {
				head.append(new String(new byte[] { (byte) in.read() }, UTF_8));
			}
			return head.toString();
		}

		String url() {
			return "http://127.0.0.1:" + socket.getLocalPort() + "/pay";
		}

		@Override
		public void close() throws IOException {
			socket.close();
		}
	}

	@Test
	void aPostWithoutAnswerIsSentOnce() throws IOException {
		try (NeverAnswers provider = new NeverAnswers()) {
			RestTransport transport = http.transport(Map.of());

			assertThatThrownBy(() -> transport.targetFor(provider.url()).request().post(Entity.text("amount=100")))
					.isInstanceOf(ProcessingException.class);
			assertThat(provider.requests).as("with a body").containsExactly("POST /pay HTTP/1.1");

			assertThatThrownBy(() -> send(transport, provider.url(), HttpMethod.POST))
					.isInstanceOf(ProcessingException.class);
			assertThat(provider.requests).as("and without one").hasSize(2);
		}
	}

	@Test
	void theSettingIsReadAsTheJdkReadsIt() {
		assertThat(RestTransport.jdkRepeatsPost(null)).isTrue();
		assertThat(RestTransport.jdkRepeatsPost("true")).isTrue();
		assertThat(RestTransport.jdkRepeatsPost("false")).isFalse();
		assertThat(RestTransport.jdkRepeatsPost("")).isFalse();
	}

	@Test
	void aPostArrivesWithItsBodyAndIsAnsweredWhateverTheStatus() {
		List<String> bodies = new CopyOnWriteArrayList<>();
		http.serve("/pay", exchange -> {
			bodies.add(new String(exchange.getRequestBody().readAllBytes(), UTF_8));
			byte[] answer = "no".getBytes(UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "text/plain");
			exchange.sendResponseHeaders(bodies.size() == 1 ? 200 : bodies.size() == 2 ? 409 : 401, answer.length);
			exchange.getResponseBody().write(answer);
			exchange.close();
		});
		RestTransport transport = http.transport(Map.of());

		try (Response taken = transport.targetFor(http.url("/pay")).request().post(Entity.text("amount=100"))) {
			assertThat(taken.getStatus()).isEqualTo(200);
			assertThat(taken.readEntity(String.class)).isEqualTo("no");
		}
		try (Response conflict = transport.targetFor(http.url("/pay")).request().post(Entity.text("amount=100"))) {
			assertThat(conflict.getStatus()).isEqualTo(409);
			assertThat(conflict.readEntity(String.class)).as("the reason of a refusal").isEqualTo("no");
		}
		try (Response refused = transport.targetFor(http.url("/pay")).request().post(Entity.text("amount=100"))) {
			// Its reason is lost: for a body that was streamed the JDK drops
			// that of a 401, and of no other status.
			assertThat(refused.getStatus()).isEqualTo(401);
		}
		assertThat(bodies).containsExactly("amount=100", "amount=100", "amount=100");
	}

	@Test
	void aRedirectIsAFailureAndIsNotFollowed() {
		List<String> elsewhere = new CopyOnWriteArrayList<>();
		http.serve("/elsewhere", exchange -> {
			elsewhere.add(exchange.getRequestMethod());
			exchange.sendResponseHeaders(204, -1);
			exchange.close();
		});
		http.serve("/moved", exchange -> {
			exchange.getResponseHeaders().add("Location", http.url("/elsewhere"));
			exchange.sendResponseHeaders(302, -1);
			exchange.close();
		});
		RestTransport transport = http.transport(Map.of());

		for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST, HttpMethod.DELETE)) {
			Response answer = send(transport, http.url("/moved"), method);
			assertThatThrownBy(() -> RestServiceInvoker.readResponse(answer, null)).isInstanceOf(DdsrException.class)
					.hasMessageContaining("HTTP 302");
		}
		assertThat(elsewhere).isEmpty();
	}
}
