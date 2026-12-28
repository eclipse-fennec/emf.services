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
 * A node that only consumes remote services: the same one
 * configuration, minus everything that only a server needs.
 *
 * <p>It has no HTTP stack and no distribution, and it says so: its
 * admin is configured against the distribution that exports nothing,
 * rather than against a reference that happens to find nobody. A node
 * that exports nothing on purpose and a node whose distribution failed
 * to come up should not look the same.
 */
@Designate(ocd = RsaConsumer.Config.class)
@Component(name = RsaConsumer.PID, configurationPid = RsaConsumer.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE, immediate = true)
public class RsaConsumer extends NodeConfiguration {

	public static final String PID = "org.eclipse.fennec.services.rsa.consumer";

	@ObjectClassDefinition(name = "Fennec Services RSA Consumer Role",
			description = "Everything a node that only imports services has to decide. The individual "
					+ "configurations for the client, the discovery, the registry, the admin and the "
					+ "topology manager are derived from this one.")
	public @interface Config {

		@AttributeDefinition(name = "Broker URL",
				description = "Where the DDSR broker is. The client and the discovery both use it.")
		String broker_url() default "http://localhost:8887/ddsr/rest";

		@AttributeDefinition(name = "Registry name",
				description = "What this node's local service registry is called.")
		String registry_name() default "rsa-consumer";

		@AttributeDefinition(name = "Default version",
				description = "The version a contract gets when it names none.")
		String default_version() default "1.0.0";

		@AttributeDefinition(name = "Flavor",
				description = "The RSA configuration type this node speaks.")
		String flavor() default "fennec.rest";

		@AttributeDefinition(name = "Import policy",
				description = "promiscuous imports everything anyone waits for; manual imports nothing.")
		String import_policy() default "promiscuous";

		@AttributeDefinition(name = "Importable interfaces", required = false,
				description = "The interfaces this node may import: full names, or packages with everything below "
						+ "them as com.acme.api.*. Everything else is served from this framework only. Empty: every "
						+ "interface somebody waits for, with a warning; * says the same without it.")
		String[] import_interfaces() default {};

		@AttributeDefinition(name = "Export policy",
				description = "Kept for completeness; a consumer has nothing to export, and its admin "
						+ "points at the distribution that exports nothing.")
		String policy() default "promiscuous";

		@AttributeDefinition(name = "Heartbeat seconds",
				description = "How often this node tells the broker it is still there.")
		long provider_heartbeat_seconds() default 30;

		@AttributeDefinition(name = "Session interval seconds",
				description = "The consumer session interval; 0 switches sessions off.")
		long session_interval_seconds() default 0;

		@AttributeDefinition(required = false, name = "Consumer id",
				description = "How this node names itself to the broker.")
		String consumer_id() default "";

		@AttributeDefinition(name = "Import flavors", required = false,
				description = "Which configuration types this node imports and calls over, when that is not "
						+ "the flavor above, e.g. fennec.rest, fennec.mqtt (#349): one admin each, and the "
						+ "client asks the broker for all of them and waits for an invoker of each.")
		String[] import_flavors() default {};

		@AttributeDefinition(required = false, name = "Discovery flavor",
				description = "Which transport this node ANNOUNCES and HEARS over, when that is not the "
						+ "flavor above. The announcement is a publish to the broker either way; what this "
						+ "changes is where the events come from.")
		String discovery_flavor() default "";

		@AttributeDefinition(name = "MQTT broker URL",
				description = "The MQTT broker used by the MQTT flavor — for calling services announced "
						+ "over it, for hearing events, or both. Ignored by a node that speaks only REST.")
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
				description = "The AMQP broker the broker's events arrive from, for a node that hears "
						+ "over fennec.amqp, e.g. amqp://localhost:5672. Where a call goes is said by the "
						+ "service that is called, not here.")
		String amqp_url() default "amqp://localhost:5672";

		@AttributeDefinition(name = "MQTT topic prefix",
				description = "The prefix calls served over MQTT use. It has to match the providers' own.")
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

		@AttributeDefinition(name = "Largest body", required = false,
				description = "How many bytes an answer may have. Zero leaves the default of one megabyte (text over "
						+ "REST: 16). A smaller limit than that holds for answers over a messaging broker only.")
		long max_body_bytes() default 0;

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
		return false;
	}

	@Override
	List<DerivedConfiguration> plan(RsaSettings settings) {
		return Derivation.forConsumer(settings);
	}

	@Override
	String name() {
		return "RSA consumer";
	}

	static RsaSettings settings(Config config) {
		return new RsaSettings(config.broker_url(), "", "", 0, "", "", false, "",
				config.registry_name(), config.default_version(), config.flavor(),
				config.policy(), config.import_policy(), config.provider_heartbeat_seconds(),
				config.session_interval_seconds(), config.consumer_id(), config.mqtt_url(),
				config.topic_prefix(), "", config.discovery_flavor(),
				new NodeIdentity(config.token_uri(), config.client_id(), config._client_secret(), config.scope(),
						"", "", List.of(), "scope", "sub", config.tls_keystore(), config._tls_keystore_password(),
						config.tls_truststore(), config._tls_truststore_password(),
						RsaSettings.byCertificate(config.broker_authentication())))
				.withAmqpUrl(config.amqp_url()).withMaxBodyBytes(config.max_body_bytes())
				.withMqttVersion(RsaSettings.knownMqttVersion(config.mqtt_version()))
				.withReconnect(config.reconnect_max_attempts(), config.reconnect_max_delay_seconds())
				.withCallTimes(new CallTimes(config.reply_timeout_seconds(), config.connect_timeout_seconds(),
						config.broadcast_buffer()))
				.withImportFlavors(String.join(",", config.import_flavors()))
				.withConditions(List.of(config.conditions()), List.of(config.start_conditions()))
				.withImportInterfaces(List.of(config.import_interfaces()));
	}
}
