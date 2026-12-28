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

package org.eclipse.fennec.services.rsa.config;

import java.util.List;
import java.util.Map;

import org.eclipse.fennec.services.rsa.config.RsaSettings.CallTimes;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.AttributeType;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * A node that serves services and announces them: one configuration
 * instead of nine.
 *
 * <p>The nine were not independent. The client's broker URL and the
 * discovery's broker URL had to be the same, because discovery talks to
 * the broker through that very client. The distribution's public URL
 * had to agree with the HTTP port and the context path, in three
 * places. The model registry's name was boilerplate that could not be
 * anything else. Stating a fact twice means it can disagree with
 * itself, and nothing said so until a consumer dialled an address
 * nobody served.
 *
 * <p>So this states each fact once and derives the rest. What a
 * deployment still decides is here; what follows from a decision is in
 * {@link Derivation}.
 */
@Designate(ocd = RsaProvider.Config.class)
@Component(name = RsaProvider.PID, configurationPid = RsaProvider.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE, immediate = true)
public class RsaProvider extends NodeConfiguration {

	public static final String PID = "org.eclipse.fennec.services.rsa.provider";

	@ObjectClassDefinition(name = "Fennec Services RSA Provider Role",
			description = "Everything a node that exports services has to decide. The individual "
					+ "configurations for the client, the transports, the registry, the admin and the "
					+ "topology manager are derived from this one.")
	public @interface Config {

		@AttributeDefinition(name = "Broker URL",
				description = "Where the DDSR broker is. The client and the discovery both use it, "
						+ "because discovery talks to the broker through that very client.")
		String broker_url() default "http://localhost:8887/ddsr/rest";

		@AttributeDefinition(name = "HTTP port",
				description = "The port this node serves its endpoints on.")
		int http_port() default 8080;

		@AttributeDefinition(name = "HTTP host",
				description = "The interface to bind.")
		String http_host() default "0.0.0.0";

		@AttributeDefinition(name = "Context path",
				description = "The servlet context this node's endpoints live under.")
		String context_path() default "services";

		@AttributeDefinition(name = "Manage the HTTP stack",
				description = "Whether this node writes the HTTP runtime and whiteboard configurations. "
						+ "Turn it off where something else already owns them; then state the public URL.")
		boolean manage_http() default true;

		@AttributeDefinition(name = "HTTP id",
				description = "Ties the whiteboard to the HTTP runtime this node writes. Only matters "
						+ "where several HTTP runtimes exist in one framework.")
		String http_id() default "ddsrHttp";

		@AttributeDefinition(required = false, name = "Public URL",
				description = "The address consumers should dial. Leave empty to derive it from the port "
						+ "and the context path, which is right unless something sits in front of this node.")
		String public_url() default "";

		@AttributeDefinition(required = false, name = "Public host",
				description = "The host name to derive the public URL from. Leave empty for localhost.")
		String public_host() default "";

		@AttributeDefinition(name = "Registry name",
				description = "What this node's local service registry is called.")
		String registry_name() default "rsa-provider";

		@AttributeDefinition(name = "Default version",
				description = "The version a contract gets when it names none.")
		String default_version() default "1.0.0";

		@AttributeDefinition(name = "Flavor",
				description = "The RSA configuration type this node speaks, unless the export flavors, the "
						+ "import flavors or the discovery flavor below say otherwise. One admin is configured "
						+ "per flavor, which is what makes another one another configuration rather than a "
						+ "change to the admin.")
		String flavor() default "fennec.rest";

		@AttributeDefinition(name = "Export policy",
				description = "promiscuous exports everything that asks; manual exports nothing on its own.")
		String policy() default "promiscuous";

		@AttributeDefinition(name = "Import policy",
				description = "promiscuous imports everything anyone waits for; manual imports nothing.")
		String import_policy() default "promiscuous";

		@AttributeDefinition(name = "Importable interfaces", required = false,
				description = "The interfaces this node may import: full names, or packages with everything below "
						+ "them as com.acme.api.*. Everything else is served from this framework only. Empty: every "
						+ "interface somebody waits for, with a warning; * says the same without it.")
		String[] import_interfaces() default {};

		@AttributeDefinition(name = "Heartbeat seconds",
				description = "How often this node tells the broker it is still there.")
		long provider_heartbeat_seconds() default 30;

		@AttributeDefinition(name = "Session interval seconds",
				description = "The consumer session interval; 0 switches sessions off.")
		long session_interval_seconds() default 0;

		@AttributeDefinition(required = false, name = "Consumer id",
				description = "How this node names itself to the broker. Empty lets the client choose.")
		String consumer_id() default "";

		@AttributeDefinition(name = "Export flavors", required = false,
				description = "Which configuration types this node EXPORTS over, when that is not the flavor "
						+ "above, e.g. fennec.rest, fennec.mqtt (#349). One distribution and one admin each; a "
						+ "service exported over several gets one endpoint per flavor. Serving and announcing "
						+ "are two halves and a deployment may split them — MQTT export with REST discovery, "
						+ "or the reverse.")
		String[] export_flavors() default {};

		@AttributeDefinition(name = "Import flavors", required = false,
				description = "Which configuration types this node IMPORTS and calls over, when that is not "
						+ "the flavor above, e.g. fennec.rest, fennec.mqtt (#349): what its client asks the "
						+ "broker for and waits for an invoker of. Independent of what it exports — a node may "
						+ "serve over REST and call a service offered only over MQTT. Calling over MQTT or AMQP "
						+ "needs the messaging client in the launch, not the bundle that serves over it.")
		String[] import_flavors() default {};

		@AttributeDefinition(required = false, name = "Discovery flavor",
				description = "Which transport this node ANNOUNCES and HEARS over, when that is not the "
						+ "flavor above. The announcement is a publish to the broker either way; what this "
						+ "changes is where the events come from.")
		String discovery_flavor() default "";

		@AttributeDefinition(name = "MQTT broker URL",
				description = "The MQTT broker used by the MQTT flavor, e.g. tcp://localhost:1883 — for "
						+ "serving calls, for hearing events, or both. Ignored by a node that speaks only "
						+ "REST.")
		String mqtt_url() default "tcp://localhost:1883";

		@AttributeDefinition(name = "MQTT version", required = false,
				description = "Which MQTT this node's MQTT connections speak: 3 (MQTT 3.1.1, the default) "
						+ "or 5. Nodes need not agree — a broker carries messages between the two. Needs the "
						+ "MQTT 5 binding in the launch.")
		int mqtt_version() default 3;

		@AttributeDefinition(name = "Reconnect attempts", required = false,
				description = "Failed connect attempts in a row after which a messaging connection of this "
						+ "node gives up on its broker (#297) and what it served is withdrawn. 0 never "
						+ "gives up (a node without an orchestrator to restart it); less than 0 (the "
						+ "default) leaves the messaging library's own, 100.")
		int reconnect_max_attempts() default -1;

		@AttributeDefinition(name = "Longest reconnect wait (seconds)", required = false,
				description = "The longest wait between two connect attempts; 0 or less (the default) "
						+ "leaves the messaging library's own, 30 s.")
		long reconnect_max_delay_seconds() default -1;

		@AttributeDefinition(name = "Reply timeout (seconds)", required = false,
				description = "How long a call over a messaging broker waits for its answer (#394); 0 or "
						+ "less (the default) leaves the invoker's own, 10 s.")
		int reply_timeout_seconds() default 0;

		@AttributeDefinition(name = "Connect timeout (seconds)", required = false,
				description = "How long a call waits for the connection to the messaging broker, which the "
						+ "first call opens; 0 or less (the default) leaves the invoker's own, 30 s.")
		int connect_timeout_seconds() default 0;

		@AttributeDefinition(name = "Broadcast buffer", required = false,
				description = "How many values of a broadcast this node holds before the contract's "
						+ "overflow policy decides; 0 or less (the default) leaves the invoker's own, 256.")
		int broadcast_buffer() default 0;

		@AttributeDefinition(name = "Conditions", required = false,
				description = "The ids of conditions at the broker this node follows (#407): each is an OSGi "
						+ "Condition here while it holds, after fennec.services.ready, which comes with them. "
						+ "Needs the bundle org.eclipse.fennec.conditions.client in the launch. Empty: none.")
		String[] conditions() default {};

		@AttributeDefinition(name = "Start conditions", required = false,
				description = "The same for conditions this node needs for its start only (#414): once such a "
						+ "condition held, it stays here until the node ends. No id is in both lists. Empty: none.")
		String[] start_conditions() default {};

		@AttributeDefinition(name = "AMQP broker URL",
				description = "The AMQP broker a node that serves over fennec.amqp listens on, e.g. "
						+ "amqp://localhost:5672, with the virtual host as its path and without user or "
						+ "password — it is announced with every export.")
		String amqp_url() default "amqp://localhost:5672";

		@AttributeDefinition(required = false, name = "Encoding",
				description = "The content type calls and answers are encoded in where this node serves over "
						+ "a messaging broker (fennec.mqtt, fennec.amqp), e.g. application/json. Empty is "
						+ "XMI. The launch needs a resource factory registered for it — emf.codec for JSON.")
		String encoding() default "";

		@AttributeDefinition(name = "Largest body", required = false,
				description = "How many bytes the body of a call may have before it is refused (413 over REST). Zero "
						+ "leaves the default of one megabyte. Over a messaging broker the broker has a "
						+ "limit of its own.")
		long max_body_bytes() default 0;

		@AttributeDefinition(name = "Time for a request body", required = false,
				description = "How many seconds the body of a call over REST may take to arrive before the call is "
						+ "refused with 408. Zero leaves the default of 60, a negative number sets no limit.")
		int body_timeout_seconds() default 0;

		@AttributeDefinition(name = "Time for a late answer", required = false,
				description = "How many seconds a method that answers later (a Promise, a CompletionStage, a "
						+ "Future) may take over REST before the caller is told 504. Zero leaves the default of "
						+ "600, a negative number sets no limit.")
		int answer_timeout_seconds() default 0;

		@AttributeDefinition(name = "Failures the caller may read", required = false,
				description = "Exception classes, by their full name, whose message reaches the caller though the "
						+ "contract does not declare them. Only the class itself counts, not one derived from it. "
						+ "Name one only when its messages are written for whoever calls; the contract is the "
						+ "better place to say so. Empty: a caller is told a number, the reason is in the log.")
		String[] failures_told() default {};

		@AttributeDefinition(name = "MQTT topic prefix",
				description = "Calls served over MQTT arrive under <prefix>/req/… and are answered under "
						+ "<prefix>/res/…. One prefix per deployment keeps two of them on one broker apart.")
		String topic_prefix() default "ddsr/rpc";

		@AttributeDefinition(required = false, name = "Token URI",
				description = "The identity provider's token endpoint. With it this node calls the broker and "
						+ "the providers it imports with a token of its own (client credentials). Empty means "
						+ "it calls without one.")
		String token_uri() default "";

		@AttributeDefinition(required = false, name = "Client id",
				description = "This node's client id at the identity provider — its identity, and its "
						+ "consumer id unless one is said above.")
		String client_id() default "";

		@AttributeDefinition(required = false, name = "Client secret", type = AttributeType.PASSWORD,
				description = "The client's secret.")
		String _client_secret() default "";

		@AttributeDefinition(required = false, name = "Scope",
				description = "Space-separated scopes to ask for; empty asks for the client's defaults.")
		String scope() default "";

		@AttributeDefinition(required = false, name = "Token issuer",
				description = "The issuer of the tokens this node accepts for what it serves. With it, a "
						+ "contract that demands authentication (@RolesAllowed) is exported; without it, it "
						+ "is not. Empty means this node verifies nothing.")
		String issuer() default "";

		@AttributeDefinition(required = false, name = "JWKS URI", description = "Where the issuer's signing keys are fetched.")
		String jwks_uri() default "";

		@AttributeDefinition(required = false, name = "Audiences",
				description = "What a token for this node must carry one of — usually its own client id.")
		String[] audiences() default {};

		@AttributeDefinition(name = "Scope claim",
				description = "Where scopes are read from: 'scope', or 'realm_access.roles' for roles.")
		String scope_claim() default "scope";

		@AttributeDefinition(name = "Subject claim",
				description = "Which claim names a caller: 'sub', or 'azp' for Keycloak client credentials.")
		String subject_claim() default "sub";

		@AttributeDefinition(name = "Broker authentication", required = false,
				description = "How this node proves itself to the broker: token, or certificate — the key "
						+ "store below, for a broker in mode mtls. With certificate the broker gets no token; "
						+ "calls to providers keep theirs.")
		String broker_authentication() default "token";

		@AttributeDefinition(name = "TLS key store", required = false,
				description = "This node's certificate and key (PKCS12). Its CN should be the client id, so the "
						+ "node is one name for the broker and for the providers it calls.")
		String tls_keystore() default "";

		@AttributeDefinition(name = "TLS key store password", type = AttributeType.PASSWORD, required = false,
				description = "The password of the key store and of its key.")
		String _tls_keystore_password() default "";

		@AttributeDefinition(name = "TLS trust store", required = false,
				description = "The authorities whose server certificates this node believes. Empty: the JVM's.")
		String tls_truststore() default "";

		@AttributeDefinition(name = "TLS trust store password", type = AttributeType.PASSWORD, required = false,
				description = "The password of the trust store.")
		String _tls_truststore_password() default "";

	}

	@Reference
	private ConfigurationAdmin configAdmin;

	@Activate
	void activate(Config config, Map<String, Object> configuration) {
		start(configAdmin, settings(config), configuration);
	}

	@Modified
	void modified(Config config) {
		update(settings(config));
	}

	@Deactivate
	void deactivate() {
		stop();
	}

	@Override
	boolean serves() {
		return true;
	}

	@Override
	List<DerivedConfiguration> plan(RsaSettings settings) {
		return Derivation.forProvider(settings);
	}

	@Override
	String name() {
		return "RSA provider";
	}

	static RsaSettings settings(Config config) {
		return new RsaSettings(config.broker_url(), config.public_url(), config.public_host(),
				config.http_port(), config.http_host(), config.context_path(), config.manage_http(),
				config.http_id(), config.registry_name(), config.default_version(), config.flavor(),
				config.policy(), config.import_policy(), config.provider_heartbeat_seconds(),
				config.session_interval_seconds(), config.consumer_id(), config.mqtt_url(),
				config.topic_prefix(), String.join(",", config.export_flavors()), config.discovery_flavor(),
				new NodeIdentity(config.token_uri(), config.client_id(), config._client_secret(), config.scope(),
						config.issuer(), config.jwks_uri(), List.of(config.audiences()), config.scope_claim(),
						config.subject_claim(), config.tls_keystore(), config._tls_keystore_password(),
						config.tls_truststore(), config._tls_truststore_password(),
						RsaSettings.byCertificate(config.broker_authentication())))
				.withAmqpUrl(config.amqp_url()).withEncoding(config.encoding())
				.withMaxBodyBytes(config.max_body_bytes()).withMqttVersion(RsaSettings.knownMqttVersion(config.mqtt_version()))
				.withReconnect(config.reconnect_max_attempts(), config.reconnect_max_delay_seconds())
				.withCallTimes(new CallTimes(config.reply_timeout_seconds(), config.connect_timeout_seconds(),
						config.broadcast_buffer(), config.body_timeout_seconds(),
						config.answer_timeout_seconds()))
				.withImportFlavors(String.join(",", config.import_flavors()))
				.withConditions(List.of(config.conditions()), List.of(config.start_conditions()))
				.withImportInterfaces(List.of(config.import_interfaces()))
				.withFailuresTold(List.of(config.failures_told()));
	}
}
