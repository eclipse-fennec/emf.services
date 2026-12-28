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
 * Exports a service over MQTT: what {@link MessagingExports} does, on topics.
 */
@Designate(ocd = MqttDistributionProvider.Config.class)
@Component(service = {},
		configurationPid = "org.eclipse.fennec.services.rsa.distribution.mqtt",
		configurationPolicy = ConfigurationPolicy.REQUIRE)
public class MqttDistributionProvider extends MessagingExports {

	/** The RSA configuration type a service asks for to be exported this way. */
	public static final String CONFIG_TYPE = "fennec.mqtt";

	/**
	 * The one configuration-type property on the endpoint description:
	 * the topic base a consumer publishes calls under. The specification
	 * wants at least one property prefixed with the type's name, so that
	 * a consumer without our model still finds the address.
	 */
	public static final String TOPIC_PROPERTY = CONFIG_TYPE + ".topic";

	/** Where the calls arrive: the broker, for a consumer that has no model. */
	public static final String BROKER_PROPERTY = CONFIG_TYPE + ".broker";

	@ObjectClassDefinition(name = "Fennec Services RSA MQTT Distribution",
			description = "Which broker services exported over MQTT listen on, and under which topics.")
	public @interface Config {

		@AttributeDefinition(name = "Broker URL",
				description = "The MQTT broker this deployment serves on, e.g. tcp://localhost:1883. It is "
						+ "announced with every export, because a consumer dials what the flavor says.")
		String broker_url();

		@AttributeDefinition(name = "Topic prefix",
				description = "Calls arrive under <prefix>/req/<provider>/<contract>/<operation> and answers "
						+ "go to <prefix>/res/<provider>/<contract>/<consumer>/<call>. Two trees, so a broker "
						+ "ACL can say who may ask and who may hear: a provider subscribes req and publishes "
						+ "res, a consumer does the opposite and only under its own name.")
		String topic_prefix() default "ddsr/rpc";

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

	public MqttDistributionProvider() {
		super(FlavorKind.MQTT, CONFIG_TYPE);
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
		return null;
	}

	@Override
	String prefix() {
		return prefixOf(config.topic_prefix(), "/", "ddsr/rpc");
	}

	/**
	 * Requests and answers in SEPARATE trees, not one under the other. A
	 * broker ACL is written per subtree, and the two directions are not the
	 * same permission: everyone may ask a provider, nobody else may read what
	 * it answered. Nesting the answers under the request topic would make
	 * those one rule.
	 */
	@Override
	Place placeOf(String provider, ServiceInterface contract) {
		// A name with a wildcard in it would listen to the calls of others.
		String where = provider.replaceAll("[+#]", "_") + "/" + contract.getName().toLowerCase(Locale.ROOT);
		String requestTopic = prefix() + "/req/" + where;
		return new Place(requestTopic, prefix() + "/res/" + where, null, Map.of(TOPIC_PROPERTY, requestTopic));
	}
}
