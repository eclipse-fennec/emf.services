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
package org.eclipse.fennec.services.security.oauth.internal;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Hashtable;
import java.util.Dictionary;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.logging.Logger;

import org.eclipse.fennec.services.common.FennecNode;
import org.eclipse.fennec.services.common.RetryLaterException;
import org.eclipse.fennec.services.common.TokenSupplier;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.AttributeType;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonException;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;

/**
 * A node's bearer token, by the OAuth 2.0 client-credentials grant
 * (RFC 6749 §4.4) — the way SECURITY.md §1 says a peer is identified:
 * as a client with a service account, not as a user.
 *
 * <p>The token is fetched on first use, kept, and fetched again shortly
 * before it expires; a call never waits for a token it could have
 * reused. The client authenticates with HTTP Basic, which every
 * identity provider accepts and which keeps the secret out of a body
 * that might be logged.
 *
 * <p>Like the verifier it pairs with, it registers its service itself
 * and only when a token endpoint is configured. A node's configuration
 * can therefore carry it unconditionally, filled from the environment
 * ({@code DDSR_OAUTH_*}): against an open broker the variables stay
 * empty and the node shows no token.
 */
@Component(name = ClientCredentialsTokens.PID, configurationPolicy = ConfigurationPolicy.REQUIRE, service = {},
		immediate = true)
@Designate(ocd = ClientCredentialsTokens.Config.class)
public class ClientCredentialsTokens implements TokenSupplier {

	public static final String PID = "org.eclipse.fennec.services.security.oauth";

	@ObjectClassDefinition(name = "Fennec Services OAuth client credentials",
			description = "Obtains the bearer token a node shows the broker.")
	public @interface Config {

		@AttributeDefinition(required = false, name = "Token URI",
				description = "The identity provider's token endpoint, e.g. "
						+ "http://keycloak:8080/realms/fennec/protocol/openid-connect/token. Empty means "
						+ "this node shows no token.")
		String token_uri() default "";

		@AttributeDefinition(required = false, name = "Client id", description = "The node's client id — its identity.")
		String client_id() default "";

		@AttributeDefinition(required = false, name = "Client secret", type = AttributeType.PASSWORD,
				description = "The client's secret. Never logged.")
		String _client_secret() default "";

		@AttributeDefinition(required = false, name = "Scope",
				description = "Space-separated scopes to ask for; empty asks for the client's defaults. A "
						+ "provider that announces one of them as its audience is not shown a token: it is "
						+ "the broker's.")
		String scope() default "";
	}

	/** When asking again is worth it while the issuer is not there (#389). */
	static final Duration ISSUER_PAUSE = Duration.ofSeconds(1);

	/** How long before its expiry a token is replaced, so no call leaves with one about to lapse. */
	static final Duration RENEW_BEFORE = Duration.ofSeconds(30);

	private static final Logger LOG = Logger.getLogger(ClientCredentialsTokens.class.getName());

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

	private final Clock clock;

	private URI tokenUri;

	private String authorization;

	private String scope;

	/** One token per scope asked for — the configured one for the broker, one per provider audience. */
	private final Map<String, Held> held = new ConcurrentHashMap<>();

	/** The requests on their way, one per scope; whoever needs the same token waits for it, nobody else does. */
	private final Map<String, CompletableFuture<Held>> asked = new ConcurrentHashMap<>();

	/** What the last token for the broker was good for, where no scope is configured to say it. */
	private volatile Set<String> brokerAudiences = Set.of();

	private record Held(String token, Instant renewAt, Instant expiresAt) {
	}

	private ServiceRegistration<TokenSupplier> registration;

	public ClientCredentialsTokens() {
		this(Clock.systemUTC());
	}

	ClientCredentialsTokens(Clock clock) {
		this.clock = clock;
	}

	@Activate
	void activate(BundleContext context, Config config, Map<String, Object> configuration) {
		if (config.token_uri().isBlank()) {
			LOG.info("[DDSR] no token endpoint configured — this node shows no bearer token");
			return;
		}
		configure(config);
		Dictionary<String, Object> properties = new Hashtable<>();
		properties.put(TokenSupplier.KIND, TokenSupplier.KIND_OAUTH);
		String node = FennecNode.of(configuration);
		if (node != null) {
			properties.put(FennecNode.PROPERTY, node);
		}
		registration = context.registerService(TokenSupplier.class, this, properties);
		LOG.info("[DDSR] bearer tokens for client '" + config.client_id() + "' from " + tokenUri);
	}

	/** Package-visible so a test can configure without a framework. */
	void configure(Config config) {
		if (config.client_id().isBlank() || config._client_secret().isBlank()) {
			throw new IllegalArgumentException("token endpoint " + config.token_uri()
					+ " is configured, but client.id and .client.secret are needed as well");
		}
		this.tokenUri = URI.create(config.token_uri());
		this.authorization = "Basic " + Base64.getEncoder().encodeToString(
				(form(config.client_id()) + ":" + form(config._client_secret())).getBytes(StandardCharsets.UTF_8));
		this.scope = config.scope().trim();
	}

	@Deactivate
	void deactivate() {
		if (registration != null) {
			registration.unregister();
			registration = null;
		}
	}

	@Override
	public String token() {
		String token = tokenFor(scope);
		if (scope.isEmpty()) {
			brokerAudiences = audiencesOf(token);
		}
		return token;
	}

	/**
	 * A token for one target: the scope of the audience's name, which the
	 * identity provider maps to that audience (Keycloak: an optional
	 * client scope with an audience mapper). The broker's own token is
	 * asked for the same way, with the configured scope, so neither
	 * carries the other's audience.
	 */
	@Override
	public String token(String audience) {
		if (audience == null || audience.isBlank()) {
			throw new IllegalStateException("no bearer token: a token for a provider is asked for by its audience, "
					+ "and none was named");
		}
		return tokenFor(audience.strip());
	}

	/**
	 * The configured scopes. Without any the identity provider decides what
	 * the broker's token is good for, and the token says it.
	 */
	@Override
	public Set<String> brokerAudiences() {
		return scope.isEmpty() ? brokerAudiences : Set.copyOf(Arrays.asList(scope.split("\\s+")));
	}

	/** The {@code aud} of a JWT; none for a token this node cannot read. */
	private static Set<String> audiencesOf(String token) {
		String[] parts = token.split("\\.");
		if (parts.length != 3) {
			return Set.of();
		}
		String claims;
		try {
			claims = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
		} catch (IllegalArgumentException opaque) {
			return Set.of();
		}
		try (JsonReader json = Json.createReader(new StringReader(claims))) {
			JsonValue audience = json.readObject().get("aud");
			Set<String> audiences = new HashSet<>();
			for (JsonValue each : audience instanceof JsonArray several ? several : List.of(audience == null
					? JsonValue.NULL : audience)) {
				if (each instanceof JsonString name) {
					audiences.add(name.getString());
				}
			}
			return audiences;
		} catch (JsonException opaque) {
			return Set.of();
		}
	}

	/**
	 * The token held for a scope, or a new one. The identity provider is
	 * asked without a lock: a slow answer for one scope holds up nobody who
	 * needs another, nor anybody whose token is still good.
	 */
	private String tokenFor(String scope) {
		while (true) {
			Held current = held.get(scope);
			if (current != null && clock.instant().isBefore(current.renewAt())) {
				return current.token();
			}
			CompletableFuture<Held> mine = new CompletableFuture<>();
			CompletableFuture<Held> running = asked.putIfAbsent(scope, mine);
			if (running == null) {
				return ask(scope, current, mine).token();
			}
			if (current != null && clock.instant().isBefore(current.expiresAt())) {
				return current.token();
			}
			Held answered = await(running);
			if (answered != null) {
				return answered.token();
			}
		}
	}

	/** Asks, and tells whoever waits: the token, the failure, or nothing when this thread was interrupted. */
	private Held ask(String scope, Held known, CompletableFuture<Held> waiting) {
		try {
			// Somebody else may have been done between the look and the turn.
			Held latest = held.get(scope);
			if (latest == null || latest == known) {
				latest = fetch(scope);
				Instant now = clock.instant();
				held.values().removeIf(old -> !now.isBefore(old.expiresAt()));
				held.put(scope, latest);
			}
			waiting.complete(latest);
			return latest;
		} catch (RuntimeException failed) {
			if (Thread.currentThread().isInterrupted()) {
				waiting.complete(null);
			}
			waiting.completeExceptionally(failed);
			throw failed;
		} finally {
			asked.remove(scope, waiting);
			// Whatever ended this without a word must not leave anybody waiting.
			waiting.complete(null);
		}
	}

	private Held await(CompletableFuture<Held> running) {
		try {
			return running.get();
		} catch (ExecutionException failed) {
			if (failed.getCause() instanceof RuntimeException reason) {
				throw reason;
			}
			throw new IllegalStateException("no bearer token: " + failed.getCause(), failed.getCause());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("no bearer token: interrupted while waiting for " + tokenUri, e);
		}
	}

	private Held fetch(String scope) {
		String body = "grant_type=client_credentials" + (scope.isEmpty() ? "" : "&scope=" + form(scope));
		HttpRequest request = HttpRequest.newBuilder(tokenUri)
				.timeout(Duration.ofSeconds(10))
				.header("Authorization", authorization)
				.header("Content-Type", "application/x-www-form-urlencoded")
				.header("Accept", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body))
				.build();
		HttpResponse<String> response;
		try {
			response = http.send(request, HttpResponse.BodyHandlers.ofString());
		} catch (IOException e) {
			throw new RetryLaterException("no bearer token: " + tokenUri + " is not reachable (" + e + ")",
					ISSUER_PAUSE, e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("no bearer token: interrupted while asking " + tokenUri, e);
		}
		if (response.statusCode() >= 500 || response.statusCode() == 404) {
			// Still starting, or behind a gateway or in a server that is
			// there before it, which may as well answer 404 (#401). Nothing
			// was said about this client: a refusal is a 400 or a 401.
			throw new RetryLaterException("no bearer token: " + tokenUri + " answered " + response.statusCode(),
					ISSUER_PAUSE);
		}
		if (response.statusCode() != 200) {
			// The body of a refusal names the reason (invalid_client,
			// unauthorized_client) and never the secret.
			throw new IllegalStateException("no bearer token: " + tokenUri + " answered " + response.statusCode()
					+ " " + response.body());
		}
		JsonObject answer;
		try (JsonReader json = Json.createReader(new StringReader(response.body()))) {
			answer = json.readObject();
		}
		String token = answer.getString("access_token", null);
		if (token == null || token.isBlank()) {
			throw new IllegalStateException("no bearer token: " + tokenUri + " answered without an access_token");
		}
		long lifetime = answer.getJsonNumber("expires_in") == null ? 60 : answer.getJsonNumber("expires_in").longValue();
		Instant now = clock.instant();
		// Renew RENEW_BEFORE ahead, or half-way for a short-lived token.
		Duration margin = lifetime > 2 * RENEW_BEFORE.toSeconds() ? RENEW_BEFORE : Duration.ofSeconds(lifetime / 2);
		LOG.fine(() -> "[DDSR] bearer token for '" + scope + "' renewed, valid for " + lifetime + " s");
		Instant expiresAt = now.plusSeconds(lifetime);
		return new Held(token, expiresAt.minus(margin), expiresAt);
	}

	private static String form(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}
}
