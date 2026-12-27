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

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.client.EventSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** An open event stream follows the configuration of its transport. */
class RestEventSourceMovesTest {

	private RealHttp http;

	private final BlockingQueue<String> connects = new LinkedBlockingQueue<>();

	private final CountDownLatch over = new CountDownLatch(1);

	@BeforeEach
	void up() throws IOException {
		http = new RealHttp();
		for (String broker : new String[] { "/broker", "/other" }) {
			http.serve(broker + "/events", exchange -> {
				connects.add(broker + "?" + exchange.getRequestURI().getRawQuery());
				exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
				exchange.sendResponseHeaders(200, 0);
				try {
					// The broker's keepalive, only faster.
					while (!over.await(50, TimeUnit.MILLISECONDS)) {
						exchange.getResponseBody().write(": keepalive\n\n".getBytes(UTF_8));
						exchange.getResponseBody().flush();
					}
				} catch (InterruptedException stopped) {
					Thread.currentThread().interrupt();
				} finally {
					exchange.close();
				}
			});
		}
	}

	@AfterEach
	void down() {
		over.countDown();
		http.close();
	}

	@Test
	void aChangedBrokerUrlIsConnectedToAtOnce() throws Exception {
		RestTransport transport = http.transport(Map.of());
		RestEventSource source = new RestEventSource();
		RealHttp.set(source, "transport", transport);
		source.activate(new RestEventSource.Config() {

			@Override
			public Class<RestEventSource.Config> annotationType() {
				return RestEventSource.Config.class;
			}

			@Override
			public String flavors() {
				return "REST";
			}

			@Override
			public int reconnect_seconds() {
				return 60;
			}
		});
		EventSource.Handler handler = new EventSource.Handler() {

			@Override
			public void onEvent(ServiceEvent event) {
			}

			@Override
			public void onStreamEstablished() {
			}
		};

		try (AutoCloseable stream = source.open(handler, "a+b")) {
			assertThat(connects.poll(5, TimeUnit.SECONDS)).isEqualTo("/broker?consumerId=a%2Bb");

			transport.modified(http.config(Map.of("broker_url", http.url("/other"))));

			assertThat(connects.poll(10, TimeUnit.SECONDS)).isEqualTo("/other?consumerId=a%2Bb");
		} finally {
			source.deactivate();
		}
	}
}
