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

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.logging.Logger;
import java.util.concurrent.atomic.AtomicReference;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;

import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.common.ClientOrigin;
import org.eclipse.fennec.services.common.LocalServices;
import org.eclipse.fennec.services.common.ProviderTokens;
import org.eclipse.fennec.services.common.TlsContexts;
import org.eclipse.fennec.services.common.ApiKeySupplier;
import org.eclipse.fennec.services.common.TokenSupplier;
import org.eclipse.fennec.services.telemetry.CallSpan;
import org.eclipse.fennec.services.telemetry.CallTracer;
import org.eclipse.fennec.services.telemetry.TraceCarrier;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiBundleMessageBodyReader;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiBundleMessageBodyWriter;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiMessageBodyReader;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiMessageBodyWriter;
import org.osgi.framework.BundleContext;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferenceScope;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.AttributeType;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.ClientRequestContext;
import jakarta.ws.rs.client.ClientRequestFilter;
import jakarta.ws.rs.client.Invocation;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Shared Jakarta REST {@link Client} for the three proxy components.
 * The {@link ClientBuilder} comes from the OSGi service registry —
 * org.eclipse.osgitech.rest.client registers it backed by Jersey, so
 * we don't have to fiddle with the thread-context classloader to make
 * the JAX-RS SPI lookup work inside OSGi.
 *
 * <p>The four shared MBR/MBW providers are registered on the client
 * as plain instances. They are plain classes (#381), so this transport
 * needs no Jakarta REST whiteboard; a server launch registers the same
 * classes as whiteboard extensions through
 * {@code xmi.codec.jakartars.whiteboard}.
 *
 * <p><b>Configured, or not there.</b> Which token supplier this
 * transport binds is the target of a static reference, and a static
 * reference whose target changes takes the component down and up
 * again — with every proxy, the client and discovery above it. A
 * transport that started on its defaults and was then told its real
 * target did exactly that on every node configured at runtime (an RSA
 * role writes its configurations after the framework is up). So it
 * waits for its configuration: there is one transport, built once,
 * for the setup the node was given.
 */
@Component(
		service = RestTransport.class,
		configurationPid = RestTransport.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE,
		immediate = true)
@Designate(ocd = RestTransport.Config.class)
public final class RestTransport {

	/** Shared by every part of the REST client, so that each exists once per node (#397). */
	static final String PID = "org.eclipse.fennec.services.client.rest";

	@ObjectClassDefinition(name = "DDSR REST Client Transport",
			description = "HTTP target for the BrokerCatalog/Implementations/Lookup REST proxies")
	public @interface Config {

		@AttributeDefinition(
				name = "Broker URL",
				description = "Base URL of the broker REST endpoint, e.g. http://localhost:8887/ddsr/rest")
		String broker_url() default "http://localhost:8887/ddsr/rest";

		@AttributeDefinition(
				name = "Connect timeout (ms)",
				description = "TCP connect timeout for broker and service calls (#59). 0 = transport default.",
				required = false)
		long connect_timeout_millis() default 3000;

		@AttributeDefinition(
				name = "Read timeout (ms)",
				description = "Time to wait for a response after the request was sent (#59). A registered "
						+ "provider that no longer answers surfaces as a transport failure instead of a hang. "
						+ "0 = transport default.",
				required = false)
		long read_timeout_millis() default 10000;

		@AttributeDefinition(name = "Answer timeout (ms)", required = false,
				description = "How long reading one answer may take in all, once its status is there. The read "
						+ "timeout starts again with every byte, so without this an answer sent byte by byte holds "
						+ "its caller for ever. Not for event streams. 0 = no limit.")
		long answer_timeout_millis() default 120000;

		@AttributeDefinition(name = "Largest answer (bytes)", required = false,
				description = "The largest answer of the broker or a provider this node reads; a larger one is a "
						+ "failure. 0 = 1 MiB for a document, 16 MiB for text. Also bounds one value of a stream.")
		long max_body_bytes() default 0;

		@AttributeDefinition(
				name = "Origin label",
				description = "Which system this is, for the X-DDSR-Origin header every call carries (#125): "
						+ "a deployment name such as payments-prod-eu. The other half of the origin is the "
						+ "framework UUID and is taken from the runtime. Deliberately not a host name — name "
						+ "the system, not the machine.",
				required = false)
		String origin_label() default "";

		@AttributeDefinition(name = "Tokens for the broker", required = false,
				description = "Which token supplier this node shows the broker a token of, as the target of "
						+ "the reference: (fennec.tokens=oauth) for the client-credentials supplier, "
						+ "(fennec.tokens=none) for a node that shows none — against an open broker, or "
						+ "one it proves itself to by certificate (the TLS key store below).")
		String broker_tokens_target() default NO_TOKENS;

		@AttributeDefinition(name = "Tokens for providers", required = false,
				description = "Which token supplier calls to providers take their tokens from, asked per "
						+ "audience: (fennec.tokens=oauth) or (fennec.tokens=none).")
		String provider_tokens_target() default NO_TOKENS;

		@AttributeDefinition(name = "TLS key store", required = false,
				description = "The certificate and key this node shows to a server that asks for one (mode "
						+ "mtls, SECURITY.md §7d). Empty: it shows none.")
		String tls_keystore() default "";

		@AttributeDefinition(name = "TLS key store password", type = AttributeType.PASSWORD, required = false,
				description = "The password of the key store and of its key.")
		String _tls_keystore_password() default "";

		@AttributeDefinition(name = "TLS key store type", required = false, description = "PKCS12 or JKS.")
		String tls_keystore_type() default "PKCS12";

		@AttributeDefinition(name = "TLS trust store", required = false,
				description = "The authorities whose server certificates this node believes. Empty: the JVM's "
						+ "own.")
		String tls_truststore() default "";

		@AttributeDefinition(name = "TLS trust store password", type = AttributeType.PASSWORD, required = false,
				description = "The password of the trust store.")
		String _tls_truststore_password() default "";

		@AttributeDefinition(name = "TLS trust store type", required = false, description = "PKCS12 or JKS.")
		String tls_truststore_type() default "PKCS12";
	}

	@Reference(target = "(emf.name=services)")
	private ComponentServiceObjects<ResourceSet> rsObjects;

	/**
	 * A builder of its own for every client that is built. A plain
	 * reference hands every component of this bundle the same instance,
	 * and with it the filters of the first node: the second one would
	 * call under the first one's name and with its token (#397).
	 */
	@Reference(scope = ReferenceScope.PROTOTYPE_REQUIRED)
	private ComponentServiceObjects<ClientBuilder> clientBuilders;

	/**
	 * Whoever is watching calls, if anyone is (#126). Optional and
	 * dynamic, like everywhere else this seam is used.
	 */
	private final AtomicReference<CallTracer> tracer = new AtomicReference<>();

	@Reference(name = "tracer", cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC)
	void setTracer(CallTracer tracer) {
		this.tracer.set(tracer);
	}

	void unsetTracer(CallTracer tracer) {
		// Only the one that is bound: a replacement is set before the one
		// it replaces is unset.
		this.tracer.compareAndSet(tracer, null);
	}

	/**
	 * The API keys this node presents to endpoints that ask for one (#299).
	 * Optional, dynamic and as many as configured: a key is configuration
	 * of one endpoint and comes and goes with it; a call that needs one it
	 * does not find fails saying so, before it is sent.
	 */
	private final List<ApiKeySupplier> apiKeys = new CopyOnWriteArrayList<>();

	@Reference(name = "apiKeys", cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC,
			target = LocalServices.TARGET)
	void addApiKey(ApiKeySupplier supplier) {
		apiKeys.add(supplier);
	}

	void removeApiKey(ApiKeySupplier supplier) {
		apiKeys.remove(supplier);
	}

	/**
	 * @param host where the call goes, {@code scheme://host[:port]}
	 * @param scheme the API-key scheme's name in the endpoint's flavor
	 * @return the key of the supplier that names them most exactly, or
	 *         {@code null}; one that is not from our configuration names
	 *         exactly what it answers for
	 */
	String apiKey(String host, String scheme) {
		String found = null;
		int best = -1;
		for (ApiKeySupplier supplier : apiKeys) {
			int exactness = supplier instanceof ConfiguredApiKey configured ? configured.exactness() : 3;
			String key = exactness > best ? supplier.key(host, scheme) : null;
			if (key != null) {
				found = key;
				best = exactness;
			}
		}
		return found;
	}

	/** The target that selects the supplier of a node without tokens. */
	static final String NO_TOKENS = "(" + TokenSupplier.KIND + "=" + TokenSupplier.KIND_NONE + ")";

	/**
	 * Where the bearer token for the broker comes from (SECURITY.md §4).
	 * Mandatory and static, and which supplier it is the configuration
	 * says with {@code broker.tokens.target}: a node configured to show
	 * a token does not exist as a transport before its supplier does, so
	 * nothing behind it — the proxies, the client, a publisher — can
	 * call the broker without one. A node that shows none targets the
	 * supplier that has none.
	 */
	@Reference(name = "broker.tokens", target = NO_TOKENS)
	private TokenSupplier brokerTokens;

	/**
	 * Where the tokens for calls to providers come from, asked per
	 * audience. A reference of its own because the two differ on a node
	 * that proves itself to the broker by certificate: no token for the
	 * broker, tokens for the providers.
	 */
	@Reference(name = "provider.tokens", target = NO_TOKENS)
	private TokenSupplier providerTokens;

	private static final Logger LOG = Logger.getLogger(RestTransport.class.getName());

	/**
	 * Jersey's names for what the standard client API has no word for. Set as
	 * plain properties, which every other client ignores — SJRWS follows no
	 * redirect and repeats no POST to begin with.
	 */
	private static final String JERSEY_FOLLOW_REDIRECTS = "jersey.config.client.followRedirects";

	private static final String JERSEY_ENTITY_PROCESSING = "jersey.config.client.request.entity.processing";

	private volatile URI baseUrl;
	private volatile Client client;
	private volatile Config config;

	/** Clients that were replaced and may still be reading an answer. */
	private final Set<Client> replaced = ConcurrentHashMap.newKeySet();

	/** Told that the broker or the way to it is another one now. */
	private final List<Runnable> onChange = new CopyOnWriteArrayList<>();

	/**
	 * Who this runtime is, for every call it makes (#125). Fixed at
	 * activation: the framework half cannot change while the framework
	 * lives, and a label that changes mid-session would make the audit
	 * trail of one session read like two.
	 */
	private volatile ClientOrigin origin;

	@Activate
	void activate(BundleContext context, Config config) {
		this.config = config;
		this.baseUrl = URI.create(config.broker_url());
		this.origin = ClientOrigin.of(config.origin_label(),
				context.getProperty(ClientOrigin.FRAMEWORK_UUID));
		this.client = build(config);
		LOG.info("[DDSR-Client] origin " + origin.token());
	}

	/**
	 * A changed configuration is taken, not died of.
	 *
	 * <p>This transport sits under every broker proxy, which sit under
	 * the client, which sits under discovery. Letting the component
	 * runtime destroy and rebuild it takes that whole column down with
	 * it — and Configuration Admin delivers the same configuration more
	 * than once while a framework starts, so it happened for no reason
	 * at all (#107). An identical configuration now changes nothing.
	 *
	 * <p>Changed timeouts, limits or certificates do need a new client.
	 * The old one is closed when the calls it carries have had their time,
	 * and event streams connect again over the new one. A configuration no
	 * client can be built from — a key store that is not readable — leaves
	 * everything as it was, and the exception says so in the log.
	 */
	@Modified
	void modified(Config config) {
		URI url = URI.create(config.broker_url());
		boolean clientChanged = !clientSettings(config).equals(clientSettings(this.config));
		boolean brokerChanged = !url.equals(baseUrl);
		Client next = clientChanged ? build(config) : client;
		this.baseUrl = url;
		// The runtime half stays; only the deployment's name for itself
		// is configuration. The filter reads the field, so a new label
		// takes effect without rebuilding the client.
		this.origin = ClientOrigin.of(config.origin_label(), origin.runtimeId());
		this.config = config;
		if (clientChanged) {
			LOG.info("[DDSR-Client] REST transport timeouts, limits or TLS changed — a new client is used from now on");
			Client previous = this.client;
			this.client = next;
			closeLater(previous, config);
		}
		if (clientChanged || brokerChanged) {
			onChange.forEach(Runnable::run);
		}
	}

	/** Closes a client nobody gets any more, once no call begun with it can still be waited for. */
	private void closeLater(Client previous, Config config) {
		replaced.add(previous);
		long millis = Math.max(0, config.connect_timeout_millis()) + Math.max(0, config.read_timeout_millis())
				+ (config.answer_timeout_millis() > 0 ? config.answer_timeout_millis() : 120_000);
		CompletableFuture.delayedExecutor(millis, TimeUnit.MILLISECONDS).execute(() -> {
			if (replaced.remove(previous)) {
				previous.close();
			}
		});
	}

	/**
	 * Says when the broker, or the client that reaches it, was replaced: a
	 * stream that is open is still read from the old one.
	 *
	 * @return takes the listener out again
	 */
	AutoCloseable onChange(Runnable listener) {
		onChange.add(listener);
		return () -> onChange.remove(listener);
	}

	private Client build(Config config) {
		ClientBuilder clientBuilder = clientBuilders.getService();
		try {
			return build(clientBuilder, config);
		} finally {
			clientBuilders.ungetService(clientBuilder);
		}
	}

	private Client build(ClientBuilder clientBuilder, Config config) {
		if (config.connect_timeout_millis() > 0) {
			clientBuilder.connectTimeout(config.connect_timeout_millis(), TimeUnit.MILLISECONDS);
		}
		if (config.read_timeout_millis() > 0) {
			clientBuilder.readTimeout(config.read_timeout_millis(), TimeUnit.MILLISECONDS);
		}
		// One context for everything this client calls: the broker, its
		// event stream and the providers. The certificate is the node's
		// identity, not the broker's audience, so unlike the broker's
		// token it may go wherever the node calls.
		SSLContext tls = TlsContexts.of(config.tls_keystore(), config._tls_keystore_password(),
				config.tls_keystore_type(), config.tls_truststore(), config._tls_truststore_password(),
				config.tls_truststore_type());
		if (tls != null) {
			// Jersey uses this context only for a connection that still
			// carries the JVM's default factory, compared by identity. The JVM
			// creates that one on first use without a lock, so two first calls
			// at once could see two of them, and one went out with neither our
			// certificate nor our authorities (#390). Created here, there is one.
			HttpsURLConnection.getDefaultSSLSocketFactory();
			clientBuilder.sslContext(tls);
			LOG.info("[DDSR-Client] TLS: " + (config.tls_keystore().isBlank() ? "no client certificate"
					: "client certificate from " + config.tls_keystore())
					+ (config.tls_truststore().isBlank() ? ", the JVM's authorities" : ", authorities from "
							+ config.tls_truststore()));
		}
		return clientBuilder
				.register(new XmiMessageBodyReader(rsObjects, config.max_body_bytes()))
				.register(new XmiMessageBodyWriter(rsObjects))
				.register(new XmiBundleMessageBodyReader(rsObjects, config.max_body_bytes()))
				.register(new XmiBundleMessageBodyWriter(rsObjects))
				// #125 asks for the origin on EVERY call, and this is the
				// only place that is true by construction: a filter on the
				// shared client cannot be forgotten by a new proxy, and a
				// per-call header can. It rides on service invocations too,
				// not only on broker traffic — "which system told which
				// system what" is the question, and the answer is worth
				// nothing if it stops at the registry's door.
				.register((ClientRequestFilter) request ->
						request.getHeaders().putSingle(ClientOrigin.HEADER, origin.token()))
				.register((ClientRequestFilter) this::authorize)
				.register((ClientRequestFilter) RestTransport::sendOnce)
				.register(new AnswerLimits(config.max_body_bytes(), config.answer_timeout_millis()))
				// A flavor names the address of its service. Whoever answers
				// there with another one gets no call, and no credentials, sent
				// after it: a 3xx is a failure like any other.
				.property(JERSEY_FOLLOW_REDIRECTS, Boolean.FALSE)
				.build();
	}

	/** The JDK's own switch for what {@link #sendOnce} is about; it reads it once, at its first request. */
	private static final String JDK_REPEATS_POST = "sun.net.http.retryPost";

	/** Whether the {@code HttpURLConnection} of this JVM sends a POST again by itself. */
	static boolean jdkRepeatsPost(String setting) {
		return setting == null || Boolean.parseBoolean(setting);
	}

	/**
	 * A POST goes out once. The {@code HttpURLConnection} under Jersey sends
	 * it a second time by itself when the connection ends without an answer,
	 * and the provider then carries it out twice. A JVM started with
	 * {@code -Dsun.net.http.retryPost=false} does not. In every other one the
	 * body is streamed instead of held, and one without a body gets an empty
	 * one: that is not repeated either. It has a price: before each POST on a
	 * connection used before the JDK tries for a millisecond or two whether
	 * it is still open, and of a 401 only the status is left.
	 */
	private static void sendOnce(ClientRequestContext request) {
		if (!HttpMethod.POST.equals(request.getMethod()) || !jdkRepeatsPost(System.getProperty(JDK_REPEATS_POST))) {
			return;
		}
		if (!request.hasEntity()) {
			request.setEntity(new byte[0], null, MediaType.APPLICATION_OCTET_STREAM_TYPE);
		}
		request.setProperty(JERSEY_ENTITY_PROCESSING, "CHUNKED");
	}

	/** What a client is built from, for telling a changed configuration from a repeated one. */
	private static List<Object> clientSettings(Config config) {
		return List.of(config.connect_timeout_millis(), config.read_timeout_millis(), config.answer_timeout_millis(),
				config.max_body_bytes(), config.tls_keystore(), config._tls_keystore_password(), config.tls_keystore_type(),
				config.tls_truststore(), config._tls_truststore_password(), config.tls_truststore_type());
	}

	/**
	 * The bearer token, on calls to the broker and on nothing else.
	 *
	 * <p>The same client carries service invocations to providers, and
	 * a token minted for the broker's audience must not travel there —
	 * a provider holding it could replay it against the broker. So the
	 * header goes by address: under the broker URL, or not at all.
	 * Tokens for providers are a matter of the contract's own
	 * requirement (slice 3), not of this filter.
	 */
	void authorize(ClientRequestContext request) {
		URI broker = baseUrl;
		if (broker == null || !isUnder(request.getUri(), broker)) {
			return;
		}
		// Null from the supplier of a node that shows none: against an
		// open broker, or one it proves itself to by certificate.
		String token = brokerTokens.token();
		if (token != null) {
			request.getHeaders().putSingle(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		}
	}

	/** The token a call to a provider carries, by the rule of {@link ProviderTokens}. */
	String providerToken(ServiceFlavor flavor, ServiceOperation operation) {
		return ProviderTokens.tokenFor(flavor, operation, providerTokens, "REST transport");
	}

	/**
	 * Where a call goes: to the announced address, but for a contract that
	 * asks for the token of this node's own broker to that broker itself.
	 *
	 * <p>A broker announces what it serves under its public address, and a
	 * node beside it may use another one ({@code broker.url}). The token must
	 * not follow whatever address a document names, so the call goes to the
	 * broker this node knows, with the announced path. Whoever else announces
	 * the broker's audience gets neither the call nor the token.
	 */
	String addressOf(ServiceFlavor flavor, String announced) {
		URI broker = baseUrl;
		if (broker == null || isBroker(announced)
				|| !ProviderTokens.asksForTheBrokersToken(flavor, brokerTokens)
						&& !ProviderTokens.asksForTheBrokersToken(flavor, providerTokens)) {
			return announced;
		}
		int authority = announced.indexOf("://");
		int path = authority < 0 ? -1 : announced.indexOf('/', authority + 3);
		if (path < 0) {
			return announced;
		}
		String here = broker.getScheme() + "://" + broker.getRawAuthority() + announced.substring(path);
		return isBroker(here) ? here : announced;
	}

	/** Whether an endpoint, path templates included, is served by this node's own broker. */
	boolean isBroker(String url) {
		try {
			return isUnder(URI.create(url.replaceAll("\\{[^}]*\\}", "x")), baseUrl);
		} catch (IllegalArgumentException unreadable) {
			return false;
		}
	}

	/**
	 * Same scheme, host and port, and a path at or below the broker's. A
	 * path that climbs is not under anything: where it ends is decided by
	 * whoever resolves it.
	 */
	static boolean isUnder(URI target, URI broker) {
		if (target == null || broker == null || !Objects.equals(target.getScheme(), broker.getScheme())
				|| !Objects.equals(target.getHost(), broker.getHost()) || target.getPort() != broker.getPort()) {
			return false;
		}
		String base = broker.getPath() == null ? "" : broker.getPath().replaceFirst("/+$", "");
		String path = target.getPath() == null ? "" : target.getPath();
		return (path.equals(base) || path.startsWith(base + "/")) && !List.of(path.split("/")).contains("..");
	}

	/**
	 * Who this runtime is, as the URI reference a CloudEvents
	 * {@code source} has to be (#101). The same identity the origin
	 * header carries — one answer to "who is calling", worn twice
	 * because the two readers are different: the header is read by this
	 * registry, the attribute by anything that reads CloudEvents.
	 */
	String originReference() {
		return "/consumer/" + (origin != null ? origin.token() : ClientOrigin.ANONYMOUS);
	}

	@Deactivate
	void deactivate() {
		if (client != null) {
			client.close();
			client = null;
		}
		for (Client previous : replaced) {
			if (replaced.remove(previous)) {
				previous.close();
			}
		}
	}

	/**
	 * The origin token this client stamps on every request, for the
	 * places that also have to name a requestor in the body of the
	 * protocol rather than only in a header.
	 */
	String originToken() {
		return origin.token();
	}

	/**
	 * One call to the broker, traced (#126).
	 *
	 * <p>Here rather than in a client filter, and that took a try: a
	 * filter pair cannot close a span for a request that never reaches
	 * a response — a refused connection is exactly the call worth
	 * seeing, and it is the one a filter would lose. Here the span is
	 * closed by try-with-resources whatever happens.
	 *
	 * <p>Here rather than in each proxy, for the reason the origin
	 * header gives two methods up: what has to be true of every call
	 * belongs where every call passes, not where twelve call sites can
	 * each forget it.
	 *
	 * @param operation what the broker calls this, as
	 *        {@code Contract/operation} — the same name its own
	 *        dispatcher gives the serving half, so the two halves read
	 *        as one call
	 * @param request   the prepared request, before the verb
	 * @param verb      what to do with it: {@code b -> b.post(entity)}
	 */
	<T> T send(String operation, Invocation.Builder request, Function<Invocation.Builder, T> verb) {
		Map<String, String> context = new LinkedHashMap<>();
		try (CallSpan span = tracer().calling(operation, TraceCarrier.over(context))) {
			Invocation.Builder traced = request;
			for (Map.Entry<String, String> field : context.entrySet()) {
				traced = traced.header(field.getKey(), field.getValue());
			}
			span.attribute("rpc.system", "fennec.services")
					.attribute("server.address", baseUrl == null ? null : baseUrl.toString())
					.attribute("fennec.flavor", "REST")
					// Who is calling (#125). The same identity the origin
					// header carries, on the span as well, so a trace
					// answers "which system told which system what" and
					// not only "what happened".
					.attribute(ClientOrigin.ATTRIBUTE, origin == null ? null : origin.token());
			try {
				T answer = verb.apply(traced);
				if (answer instanceof Response response) {
					span.attribute("http.response.status_code", String.valueOf(response.getStatus()));
				}
				return answer;
			} catch (RuntimeException failed) {
				// Connection refused, a timeout, a body that would not
				// read: the proxies let these through as they always
				// have, and the span says what the caller will find out
				// by catching.
				span.failed(failed);
				throw failed;
			}
		}
	}

	private CallTracer tracer() {
		CallTracer bound = tracer.get();
		return bound == null ? CallTracer.NONE : bound;
	}

	WebTarget target() {
		return client.target(baseUrl);
	}

	/** Build a target for an absolute URL (e.g. the one a ServiceLocator
	 *  resolves from a RestFlavor.host + opPath). The configured
	 *  base URL is only relevant for proxy calls against the
	 *  ddsr-broker itself; other services may live on different hosts. */
	WebTarget targetFor(URI absoluteUrl) {
		return client.target(absoluteUrl);
	}

	/**
	 * A target from the endpoint as the flavor states it — path templates
	 * included, which {@link URI} could not carry. The caller closes them
	 * with {@code resolveTemplate}.
	 */
	WebTarget targetFor(String absoluteUrl) {
		return client.target(absoluteUrl);
	}

	/** {@code max.body.bytes} as configured, for what is not read as an answer's entity; 0 is the default. */
	long maxBodyBytes() {
		return config.max_body_bytes();
	}

	/** Where a document read outside a response's entity providers is read into. */
	ComponentServiceObjects<ResourceSet> resourceSets() {
		return rsObjects;
	}

	URI baseUrl() {
		return baseUrl;
	}
}
