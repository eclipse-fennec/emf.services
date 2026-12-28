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

package org.eclipse.fennec.services.rsa.distribution.messaging;

import java.util.Locale;
import java.util.Map;

import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.provider.messaging.MessagingDistribution;
import org.osgi.framework.BundleContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * Exports a service over AMQP: what {@link MessagingExports} does, on routing
 * keys of an exchange.
 */
@Designate(ocd = AmqpDistributionProvider.Config.class)
@Component(service = {},
		configurationPid = "org.eclipse.fennec.services.rsa.distribution.amqp",
		configurationPolicy = ConfigurationPolicy.REQUIRE)
public class AmqpDistributionProvider extends MessagingExports {

	/** The RSA configuration type a service asks for to be exported this way. */
	public static final String CONFIG_TYPE = "fennec.amqp";

	/**
	 * The configuration-type properties on the endpoint description:
	 * where a consumer without our model publishes calls.
	 */
	public static final String ROUTING_KEY_PROPERTY = CONFIG_TYPE + ".routingKey";

	/** The broker the calls arrive on. */
	public static final String BROKER_PROPERTY = CONFIG_TYPE + ".broker";

	/** The exchange they are published to. */
	public static final String EXCHANGE_PROPERTY = CONFIG_TYPE + ".exchange";

	@ObjectClassDefinition(name = "Fennec Services RSA AMQP Distribution",
			description = "Which broker services exported over AMQP listen on, and under which routing keys.")
	public @interface Config {

		@AttributeDefinition(name = "Broker URL",
				description = "The AMQP broker this deployment serves on, e.g. amqp://localhost:5672 or "
						+ "amqps://…, with the virtual host as its path. It is announced with every export, "
						+ "because a consumer dials what the flavor says — so it carries no user and no "
						+ "password; those belong to the connection (…provider.messaging.connection).")
		String broker_url();

		@AttributeDefinition(name = "Exchange",
				description = "The topic exchange calls are published to. The default exists on every "
						+ "AMQP 0-9-1 broker.")
		String exchange() default "amq.topic";

		@AttributeDefinition(name = "Routing key prefix",
				description = "Calls arrive under <prefix>.<provider>.<contract>.<operation>.")
		String routing_prefix() default "ddsr.rpc";

		@AttributeDefinition(name = "Content type", required = false,
				description = "What calls and answers of exported services are encoded in, e.g. "
						+ "application/json or application/x-protobuf. An exported interface has no contract "
						+ "document to say it, so the deployment may; empty is XMI. The launch needs a resource "
						+ "factory registered for that content type — emf.codec for JSON — and so does every "
						+ "consumer, which reads the encoding off the announced flavor.")
		String content_type() default "";

		@AttributeDefinition(required = false, name = "Token issuer",
				description = "The issuer of the bearer tokens this node's verifier accepts (#347). With it, this "
						+ "distribution promises the intent fennec.bearer: a contract that demands a caller is "
						+ "served with a bearer scheme, each call carries a token in its envelope and is held to "
						+ "the operation's roles. Without it, such contracts are not exported. Empty means none.")
		String issuer() default "";

		@AttributeDefinition(required = false, name = "Token audiences",
				description = "The audiences a token for this node must carry one of — what a consumer asks "
						+ "its identity provider for.")
		String[] audiences() default {};

		@AttributeDefinition(required = false, name = "JWKS URI", description = "Where the issuer's signing keys are fetched.")
		String jwks_uri() default "";

		@AttributeDefinition(name = "Scope claim",
				description = "Where the verifier reads scopes from: 'scope', or 'realm_access.roles' for roles.")
		String scope_claim() default "scope";
	}

	@Reference(name = "distribution")
	private MessagingDistribution distribution;

	private volatile Config config;

	public AmqpDistributionProvider() {
		super(FlavorKind.AMQP, CONFIG_TYPE);
	}

	@Activate
	void activate(BundleContext context, Config config, Map<String, Object> configuration) {
		this.config = config;
		start(context, distribution, configuration);
	}

	/**
	 * A changed configuration is taken, not died of — the same lesson as
	 * on the REST side (#107): destroying this component mid-export
	 * hands out service objects that are already dead.
	 */
	@Modified
	void modified(Config config) {
		Settings before = settings();
		String prefixBefore = prefix();
		this.config = config;
		changed(before, prefixBefore);
	}

	@Deactivate
	void deactivate() {
		stop();
	}

	@Override
	Settings settings() {
		Config now = config;
		return new Settings(now.broker_url(), now.content_type(), now.issuer(), now.audiences(), now.jwks_uri(),
				now.scope_claim());
	}

	@Override
	String exchange() {
		String exchange = config.exchange();
		return exchange == null || exchange.isBlank() ? "amq.topic" : exchange;
	}

	@Override
	String prefix() {
		return prefixOf(config.routing_prefix(), ".", "ddsr.rpc");
	}

	@Override
	Place placeOf(String provider, ServiceInterface contract) {
		String routingKey = prefix() + "." + segment(provider) + "."
				+ segment(contract.getName().toLowerCase(Locale.ROOT));
		return new Place(routingKey, null, exchange(),
				Map.of(ROUTING_KEY_PROPERTY, routingKey, EXCHANGE_PROPERTY, exchange()));
	}

	/** A name as one segment of a routing key: no separator, no wildcard. */
	static String segment(String name) {
		return name.replaceAll("[.*#\\s]", "_");
	}
}
