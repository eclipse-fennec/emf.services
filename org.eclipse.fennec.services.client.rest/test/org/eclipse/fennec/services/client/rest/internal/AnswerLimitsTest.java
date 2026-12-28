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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.throwable;
import static org.assertj.core.api.InstanceOfAssertFactories.type;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.client.DdsrException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import jakarta.ws.rs.core.Response;

/** An answer has a size and a time it may take, and the caller sets both. */
@Timeout(60)
class AnswerLimitsTest {

	private RealHttp http;

	private final CountDownLatch over = new CountDownLatch(1);

	@BeforeEach
	void up() throws IOException {
		http = new RealHttp();
	}

	@AfterEach
	void down() {
		over.countDown();
		http.close();
	}

	/** Answers with this many bytes of the type, or as many as somebody reads. */
	private void answers(String path, int status, String type, long bytes) {
		http.serve(path, exchange -> {
			exchange.getResponseHeaders().add("Content-Type", type);
			exchange.sendResponseHeaders(status, 0);
			byte[] chunk = "x".repeat(8192).getBytes();
			try (OutputStream out = exchange.getResponseBody()) {
				for (long sent = 0; sent < bytes; sent += chunk.length) {
					out.write(chunk);
				}
			}
		});
	}

	private static RestOperationFlavor by(HttpMethod method) {
		RestOperationFlavor flavor = ServicesFactory.eINSTANCE.createRestOperationFlavor();
		flavor.setMethod(method);
		return flavor;
	}

	private Response get(Map<String, Object> settings, String path) {
		return http.transport(settings).targetFor(http.url(path)).request().get();
	}

	@Test
	void anAnswerLargerThanConfiguredIsAFailureThatNamesTheSetting() {
		answers("/large", 200, "text/plain", Long.MAX_VALUE);

		Response answer = get(Map.of("max_body_bytes", 100_000L), "/large");

		assertThatThrownBy(() -> RestServiceInvoker.readResponse(answer, by(HttpMethod.GET)))
				.isInstanceOf(DdsrException.class).hasMessageContaining("100000 bytes")
				.hasMessageContaining("max.body.bytes")
				.asInstanceOf(type(DdsrException.class)).extracting(DdsrException::isTransportFailure)
				.as("the provider answered").isEqualTo(false);
	}

	@Test
	void withoutASettingThereIsALimitAllTheSame() {
		answers("/endless", 200, "text/plain", Long.MAX_VALUE);
		answers("/long", 200, "text/plain", 3 * 1024 * 1024);
		RestTransport transport = http.transport(Map.of());

		assertThatThrownBy(() -> RestServiceInvoker
				.readResponse(transport.targetFor(http.url("/endless")).request().get(), by(HttpMethod.GET)))
				.hasMessageContaining("max.body.bytes");
		assertThat((String) RestServiceInvoker
				.readResponse(transport.targetFor(http.url("/long")).request().get(), by(HttpMethod.GET)))
				.as("a long text is no attack").hasSize(3 * 1024 * 1024);
	}

	@Test
	void aFailureKeepsItsStatusWhenItsReasonIsTooLarge() {
		answers("/failed", 500, "text/plain", Long.MAX_VALUE);

		assertThatThrownBy(() -> RestServiceInvoker
				.readResponse(get(Map.of("max_body_bytes", 1000L), "/failed"), by(HttpMethod.GET)))
				.hasMessageStartingWith("HTTP 500").hasMessageContaining("max.body.bytes");
	}

	@Test
	void aModelThatIsTooLargeOrBreaksOffIsNotCalledMalformed() throws Exception {
		String head = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><xmi:XMI xmi:version=\"2.0\""
				+ " xmlns:xmi=\"http://www.omg.org/XMI\" xmlns:services=\"http://eclipse.org/fennec/services/1.0\">";
		String one = "<services:ServiceProvider name=\"p\"/>";
		http.serve("/model", exchange -> {
			exchange.getResponseHeaders().add("Content-Type", "application/xml");
			exchange.sendResponseHeaders(200, 0);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write((head + one.repeat(10_000) + "</xmi:XMI>").getBytes());
			}
		});
		assertThatThrownBy(() -> RestServiceInvoker
				.readResponse(get(Map.of("max_body_bytes", 100_000L), "/model"), by(HttpMethod.GET)))
				.isInstanceOf(DdsrException.class).hasMessageContaining("100000 bytes")
				.hasMessageContaining("max.body.bytes");
		try (ServerSocket half = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			Thread.ofVirtual().start(() -> {
				try (Socket caller = half.accept()) {
					caller.getInputStream().read(new byte[8192]);
					String sent = head + one.repeat(100);
					caller.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: application/xml\r\n"
							+ "Transfer-Encoding: chunked\r\n\r\n" + Integer.toHexString(sent.length()) + "\r\n" + sent
							+ "\r\n").getBytes());
				} catch (IOException gone) {
					// the caller is, and the assertion says so
				}
			});
			Response answer = http.transport(Map.of())
					.targetFor("http://127.0.0.1:" + half.getLocalPort() + "/half").request().get();
			assertThatThrownBy(() -> RestServiceInvoker.readResponse(answer, by(HttpMethod.GET)))
					.hasMessageContaining("broke off")
					.asInstanceOf(type(DdsrException.class)).extracting(DdsrException::isTransportFailure)
					.as("another provider may answer").isEqualTo(true);
		}
	}

	@Test
	void anAnswerThatTricklesIsGivenUp() {
		http.serve("/slow", exchange -> {
			exchange.getResponseHeaders().add("Content-Type", "text/plain");
			exchange.sendResponseHeaders(200, 0);
			try (OutputStream out = exchange.getResponseBody()) {
				while (over.getCount() > 0) {
					out.write('x');
					out.flush();
					Thread.onSpinWait();
				}
			}
		});

		assertThatThrownBy(() -> RestServiceInvoker.readResponse(
				get(Map.of("answer_timeout_millis", 300L, "max_body_bytes", Long.MAX_VALUE), "/slow"),
				by(HttpMethod.POST)))
				.hasMessageContaining("answer.timeout.millis").hasMessageContaining("may have been carried out")
				.asInstanceOf(throwable(DdsrException.class)).extracting(DdsrException::isTransportFailure)
				.isEqualTo(true);
	}
}
