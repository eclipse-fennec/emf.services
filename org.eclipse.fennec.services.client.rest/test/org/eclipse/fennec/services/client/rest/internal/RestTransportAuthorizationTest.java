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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.net.URI;
import java.util.Set;

import org.eclipse.fennec.services.BearerTokenScheme;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.common.TokenSupplier;
import org.junit.jupiter.api.Test;

import jakarta.ws.rs.client.ClientRequestContext;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;

/**
 * The broker's token goes to the broker and nowhere else (SECURITY.md
 * §4): the same client carries service invocations, and a provider that
 * received the token could replay it.
 */
class RestTransportAuthorizationTest {

	/** A node that shows no token, as NoTokens in client.java is. */
	private static final TokenSupplier NO_TOKENS = () -> null;

	private static final URI BROKER = URI.create("http://broker.test:8887/ddsr/rest");

	@Test
	void aCallToTheBrokerCarriesTheToken() throws Exception {
		MultivaluedMap<String, Object> headers = call(transport(() -> "t0k3n"), "http://broker.test:8887/ddsr/rest/catalog/");

		assertThat(headers.getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer t0k3n");
	}

	@Test
	void theEventStreamIsACallToTheBrokerToo() throws Exception {
		MultivaluedMap<String, Object> headers = call(transport(() -> "t0k3n"), "http://broker.test:8887/ddsr/rest/events");

		assertThat(headers.getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer t0k3n");
	}

	@Test
	void aCallToAProviderDoesNot() throws Exception {
		RestTransport transport = transport(() -> "t0k3n");

		assertThat(call(transport, "http://payments.test:9091/payments/charge").containsKey(HttpHeaders.AUTHORIZATION))
				.as("another host").isFalse();
		assertThat(call(transport, "http://broker.test:9091/ddsr/rest/catalog").containsKey(HttpHeaders.AUTHORIZATION))
				.as("same host, another port").isFalse();
		assertThat(call(transport, "http://broker.test:8887/ddsr/restless").containsKey(HttpHeaders.AUTHORIZATION))
				.as("a path that only starts with the broker's").isFalse();
		assertThat(call(transport, "https://broker.test:8887/ddsr/rest/catalog").containsKey(HttpHeaders.AUTHORIZATION))
				.as("another scheme").isFalse();
		assertThat(call(transport, "http://broker.test:8887/ddsr/rest/../../other/app").containsKey(HttpHeaders.AUTHORIZATION))
				.as("a path that leaves the broker's again").isFalse();
		assertThat(call(transport, "http://broker.test:8887/ddsr/rest/%2e%2e/other").containsKey(HttpHeaders.AUTHORIZATION))
				.as("the same, encoded").isFalse();
	}

	@Test
	void anEndpointBesideTheBrokerIsTheBrokers() throws Exception {
		RestTransport transport = transport(() -> "t0k3n");

		assertThat(transport.isBroker("http://broker.test:8887/ddsr/rest/conditions/{id}")).isTrue();
		assertThat(transport.isBroker("http://payments.test:9091/ddsr/rest/conditions/{id}")).isFalse();
		assertThat(transport.isBroker("not a url")).isFalse();
	}

	@Test
	void whatAsksForTheBrokersTokenIsCalledAtTheNodesOwnBroker() throws Exception {
		RestTransport transport = transport(new TokenSupplier() {
			@Override
			public String token() {
				return "t0k3n";
			}

			@Override
			public Set<String> brokerAudiences() {
				return Set.of("ddsr-broker");
			}
		});

		assertThat(transport.addressOf(asking("ddsr-broker"), "https://gateway.test/ddsr/rest/conditions/{id}?a=b"))
				.as("announced under the broker's public address")
				.isEqualTo("http://broker.test:8887/ddsr/rest/conditions/{id}?a=b");
		assertThat(transport.addressOf(asking("ddsr-broker"), "http://payments.test:9091/payments"))
				.as("no path of the broker's").isEqualTo("http://payments.test:9091/payments");
		assertThat(transport.addressOf(asking("ddsr-broker"), "http://payments.test/ddsr/rest/../x"))
				.isEqualTo("http://payments.test/ddsr/rest/../x");
		assertThat(transport.addressOf(asking("payments"), "http://payments.test/ddsr/rest/payments"))
				.as("a provider with an audience of its own").isEqualTo("http://payments.test/ddsr/rest/payments");
		assertThat(transport.addressOf(ServicesFactory.eINSTANCE.createRestFlavor(), "http://payments.test/ddsr/rest/x"))
				.as("an open provider").isEqualTo("http://payments.test/ddsr/rest/x");
	}

	private static RestFlavor asking(String audience) {
		BearerTokenScheme scheme = ServicesFactory.eINSTANCE.createBearerTokenScheme();
		scheme.getAudiences().add(audience);
		RestFlavor flavor = ServicesFactory.eINSTANCE.createRestFlavor();
		flavor.getSecuritySchemes().add(scheme);
		return flavor;
	}

	@Test
	void aNodeThatProvesItselfByCertificateShowsTheBrokerNoToken() throws Exception {
		// Discovery over the node's certificate, calls over tokens: the
		// configuration targets the supplier without tokens for the
		// broker and the real one for the providers.
		RestTransport transport = transport(NO_TOKENS);

		assertThat(call(transport, "http://broker.test:8887/ddsr/rest/catalog/").containsKey(HttpHeaders.AUTHORIZATION))
				.isFalse();
	}

	@Test
	void aNodeConfiguredWithoutTokensAddsNothing() throws Exception {
		RestTransport transport = transport(NO_TOKENS);

		assertThat(call(transport, "http://broker.test:8887/ddsr/rest/catalog/").containsKey(HttpHeaders.AUTHORIZATION))
				.isFalse();
	}

	@Test
	void aSupplierThatCannotDeliverFailsTheCallHere() throws Exception {
		RestTransport transport = transport(() -> {
			throw new IllegalStateException("token endpoint unreachable");
		});

		assertThatThrownBy(() -> call(transport, "http://broker.test:8887/ddsr/rest/catalog/"))
				.hasMessageContaining("token endpoint unreachable");
	}

	private static MultivaluedMap<String, Object> call(RestTransport transport, String uri) {
		MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
		ClientRequestContext request = mock(ClientRequestContext.class);
		when(request.getUri()).thenReturn(URI.create(uri));
		when(request.getHeaders()).thenReturn(headers);
		transport.authorize(request);
		return headers;
	}

	private static RestTransport transport(TokenSupplier tokens) throws Exception {
		RestTransport transport = new RestTransport();
		set(transport, "baseUrl", BROKER);
		set(transport, "brokerTokens", tokens);
		set(transport, "providerTokens", NO_TOKENS);
		return transport;
	}

	private static void set(RestTransport transport, String field, Object value) throws Exception {
		Field declared = RestTransport.class.getDeclaredField(field);
		declared.setAccessible(true);
		declared.set(transport, value);
	}
}
