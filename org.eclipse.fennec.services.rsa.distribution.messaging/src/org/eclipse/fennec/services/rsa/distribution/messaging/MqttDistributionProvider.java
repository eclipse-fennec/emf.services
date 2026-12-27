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

import java.util.Hashtable;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.MessagingFlavor;
import org.eclipse.fennec.services.MessagingOperationFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.common.FennecNode;
import org.eclipse.fennec.services.common.SecurityRequirements;
import org.eclipse.fennec.services.messaging.LinkSettings;
import org.eclipse.fennec.services.provider.messaging.BearerSchemes;
import org.eclipse.fennec.services.provider.messaging.MessagingDistribution;
import org.eclipse.fennec.services.rsa.spi.ExportedEndpoint;
import org.eclipse.fennec.services.rsa.spi.FlavorDistribution;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceRegistration;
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
 * Exports a service over MQTT.
 *
 * <p>The second implementation of {@link FlavorDistribution}, and the
 * reason that interface exists: the RSA core did not change for it, and
 * neither did the REST one. Three steps, the same three: the contract
 * is derived from the exported interface, a flavor is built saying
 * which topics answer for it, and the generic MQTT distribution
 * subscribes them and invokes the service.
 *
 * <p>It does not announce anything. Telling others is discovery's job,
 * and a deployment may serve over MQTT while announcing over REST —
 * which is the pairing that proves the two halves are actually
 * separate.
 */
@Designate(ocd = MqttDistributionProvider.Config.class)
// ddsr.rsa.flavor is how an admin's configuration points at this one:
// distribution.target. A deployment says which transport it exports
// over; it is not decided by whoever happens to be registered.
//
// Registers itself rather than letting DS do it, and only once the
// broker it was configured with is connected. An admin whose
// configuration points here is satisfied by this service, and exports
// as soon as it is — so offering the service is saying "an export made
// now is listening when it returns". A connection comes up on its own
// time; presence is how the rest of the node learns that it has.
@Component(service = {},
		configurationPid = "org.eclipse.fennec.services.rsa.distribution.mqtt",
		configurationPolicy = ConfigurationPolicy.REQUIRE)
public class MqttDistributionProvider implements FlavorDistribution {

	/** What an admin's {@code distribution.target} selects this provider by. */
	static final String FLAVOR_PROPERTY = "ddsr.rsa.flavor";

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

	private static final Logger LOG = Logger.getLogger(MqttDistributionProvider.class.getName());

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

		@AttributeDefinition(name = "Token issuer",
				description = "The issuer of the bearer tokens this node's verifier accepts (#347). With it, this "
						+ "distribution promises the intent fennec.bearer: a contract that demands a caller is "
						+ "served with a bearer scheme, each call carries a token in its envelope and is held to "
						+ "the operation's roles. Without it, such contracts are not exported. Empty means none.")
		String issuer() default "";

		@AttributeDefinition(name = "Token audiences",
				description = "The audiences a token for this node must carry one of — what a consumer asks "
						+ "its identity provider for.")
		String[] audiences() default {};

		@AttributeDefinition(name = "JWKS URI", description = "Where the issuer's signing keys are fetched.")
		String jwks_uri() default "";

		@AttributeDefinition(name = "Scope claim",
				description = "Where the verifier reads scopes from: 'scope', or 'realm_access.roles' for roles.")
		String scope_claim() default "scope";
	}

	@Reference(name = "distribution")
	private MessagingDistribution distribution;

	private String node;

	private volatile Config config;

	/** This framework's short name in identities nobody named themselves. */
	private String frameworkTag;

	/** The connection to the configured broker, held from activation on. */
	private AutoCloseable connection;

	private ServiceRegistration<FlavorDistribution> registration;

	private boolean active;

	@Activate
	void activate(BundleContext context, Config config, Map<String, Object> configuration) {
		this.config = config;
		this.node = FennecNode.of(configuration);
		String uuid = context.getProperty(Constants.FRAMEWORK_UUID);
		this.frameworkTag = uuid == null || uuid.length() < 8 ? "local" : uuid.substring(0, 8);
		synchronized (this) {
			active = true;
		}
		String broker = config.broker_url();
		this.connection = distribution.hold(broker, null, () -> offer(context, broker),
				cause -> withdraw(broker, cause));
	}

	/** Registered without the lock: an admin that waits for this exports on the same thread. */
	private void offer(BundleContext context, String broker) {
		synchronized (this) {
			if (!active || registration != null) {
				return;
			}
		}
		Hashtable<String, Object> properties = new Hashtable<>();
		properties.put(FLAVOR_PROPERTY, CONFIG_TYPE);
		if (node != null) {
			properties.put(FennecNode.PROPERTY, node);
		}
		ServiceRegistration<FlavorDistribution> offered = context.registerService(FlavorDistribution.class, this,
				properties);
		boolean late;
		synchronized (this) {
			late = !active;
			if (!late) {
				registration = offered;
			}
		}
		if (late) {
			// Deactivated meanwhile, and that found nothing to take back.
			unregister(offered);
			return;
		}
		LOG.info("[DDSR] MQTT distribution ready — exports answer on " + LinkSettings.address(broker)
				+ " under " + topicPrefix());
	}

	/**
	 * The connection gave up on its broker (#297): this distribution is
	 * no longer offered, and Remote Service Admin takes back what was
	 * exported over it. It stays held until the component goes; a
	 * restart of the node, or of this configuration, brings it back.
	 */
	private void withdraw(String broker, Throwable cause) {
		ServiceRegistration<FlavorDistribution> offered;
		synchronized (this) {
			offered = registration;
			registration = null;
		}
		if (offered != null) {
			LOG.severe("[DDSR] MQTT distribution withdrawn: its connection gave up on " + LinkSettings.address(broker) + " (" + cause + ")");
			unregister(offered);
		}
	}

	private static void unregister(ServiceRegistration<FlavorDistribution> offered) {
		try {
			offered.unregister();
		} catch (IllegalStateException alreadyGone) {
			// The framework got there first.
		}
	}

	@Deactivate
	void deactivate() {
		ServiceRegistration<FlavorDistribution> offered;
		synchronized (this) {
			active = false;
			offered = registration;
			registration = null;
		}
		if (offered != null) {
			unregister(offered);
		}
		if (connection != null) {
			try {
				connection.close();
			} catch (Exception alreadyGone) {
				// Going down anyway.
			}
			connection = null;
		}
	}

	/**
	 * A changed configuration is taken, not died of — the same lesson as
	 * on the REST side (#107): destroying this component mid-export
	 * hands out service objects that are already dead.
	 *
	 * <p>Topics already subscribed keep answering where they were
	 * announced; a new prefix or broker applies to what is exported from
	 * now on.
	 */
	@Modified
	void modified(Config config) {
		if (!config.broker_url().equals(this.config.broker_url())
				|| !config.topic_prefix().equals(this.config.topic_prefix())) {
			LOG.info("[DDSR] MQTT distribution now says " + LinkSettings.address(config.broker_url()) + " / "
					+ config.topic_prefix() + "; what is already served keeps its topics");
		}
		this.config = config;
	}

	/** A messaging broker delivers many answers to one call. */
	@Override
	public boolean carriesStreams() {
		return true;
	}

	@Override
	public String[] supportedConfigs() {
		return new String[] { CONFIG_TYPE };
	}

	/** {@code osgi.basic} and {@code osgi.async}, and {@code fennec.bearer} once there is an issuer to name (#347). */
	@Override
	public String[] supportedIntents() {
		return config.issuer().isBlank() ? new String[] { "osgi.basic", ASYNC_INTENT }
				: new String[] { "osgi.basic", ASYNC_INTENT, BEARER_INTENT };
	}

	@Override
	public FlavorKind flavor() {
		return FlavorKind.MQTT;
	}

	@Override
	public ExportedEndpoint export(Object service, ServiceInterface contract, Map<String, ?> properties) {
		if (contract == null) {
			throw new IllegalArgumentException("an MQTT export needs the contract to serve");
		}
		String provider = providerNameFor(properties);
		// Under the provider, not the contract alone: two services
		// exporting the same interface in one framework are two
		// endpoints, and two subscriptions on one topic would be both of
		// them answering every call.
		// A name with a wildcard in it would listen to the calls of others.
		String where = provider.replaceAll("[+#]", "_") + "/" + contract.getName().toLowerCase(Locale.ROOT);
		// Requests and answers in SEPARATE trees, not one under the
		// other. A broker ACL is written per subtree, and the two
		// directions are not the same permission: everyone may ask a
		// provider, nobody else may read what it answered. Nesting the
		// answers under the request topic would make those one rule.
		String requestTopic = topicPrefix() + "/req/" + where;
		String responseTopic = topicPrefix() + "/res/" + where;
		MessagingFlavor flavor = flavorFor(contract, requestTopic, responseTopic, brokerFor(properties),
				config.content_type());

		// How a caller proves itself, said in the flavor and only for a
		// contract that asks (#347): the token travels in the envelope of
		// each call and the dispatcher holds the operation to its roles.
		// Without an issuer a guarded contract gets no scheme, and serving
		// it refuses (fail closed).
		if (SecurityRequirements.demandsAuthentication(contract)) {
			BearerSchemes.announce(flavor, config.issuer(), config.audiences(), config.jwks_uri(),
					config.scope_claim());
		}
		MessagingDistribution.Served served = distribution.serve(flavor, service,
				provider + ":" + contract.getName());

		ServiceImplementation implementation = implementationOf(contract, flavor, provider);
		LOG.info("[DDSR] exported " + contract.getName() + " over MQTT on "
				+ LinkSettings.address(flavor.getBrokers().get(0))
				+ " under " + requestTopic);
		return new MqttEndpoint(contract, implementation, served, requestTopic);
	}

	/** A flavor whose topics say where each operation answers. */
	private static MessagingFlavor flavorFor(ServiceInterface contract, String requestTopic,
			String responseTopic, String broker, String contentType) {
		MessagingFlavor flavor = ServicesFactory.eINSTANCE.createMessagingFlavor();
		flavor.setName(contract.getName() + "-mqtt");
		flavor.setKind(FlavorKind.MQTT);
		flavor.getBrokers().add(broker);
		flavor.setChannel(requestTopic);
		flavor.setReplyChannel(responseTopic);
		for (ServiceOperation operation : contract.getOperations()) {
			MessagingOperationFlavor operationFlavor = ServicesFactory.eINSTANCE.createMessagingOperationFlavor();
			operationFlavor.setName(operation.getName());
			operationFlavor.setOperation(operation);
			// The encoding only where the deployment named one. On this
			// wire the whole call is one document, and what it is written
			// in is the flavor's default (XMI) unless somebody says
			// otherwise — an exported interface has no contract document
			// to say it, so here it is the configuration's to say.
			if (contentType != null && !contentType.isBlank()) {
				operationFlavor.getConsumes().add(contentType.strip());
				operationFlavor.getProduces().add(contentType.strip());
			}
			flavor.getOperationFlavors().add(operationFlavor);
		}
		return flavor;
	}

	private String topicPrefix() {
		String prefix = config.topic_prefix();
		if (prefix == null || prefix.isBlank()) {
			return "ddsr/rpc";
		}
		return prefix.endsWith("/") ? prefix.substring(0, prefix.length() - 1) : prefix;
	}

	/**
	 * The configured broker, unless the exporter named one for this
	 * service. An exporter that says something unusable is refused
	 * before anything is subscribed, so a refusal leaves nothing behind.
	 */
	private String brokerFor(Map<String, ?> properties) {
		Object asked = properties == null ? null : properties.get(BROKER_PROPERTY);
		if (asked == null) {
			return config.broker_url();
		}
		if (!(asked instanceof String url) || url.isBlank()) {
			throw new IllegalArgumentException(BROKER_PROPERTY + " has to be a broker URL, got " + asked);
		}
		return url;
	}

	/**
	 * Who the endpoint says it is. An exporter that names itself with
	 * {@code ddsr.provider.name} is taken at its word; one that does not
	 * gets a name from this framework and the service's id, so that two
	 * frameworks exporting the same interface do not look to the broker
	 * like one provider restarting.
	 */
	private String providerNameFor(Map<String, ?> properties) {
		Object named = properties == null ? null : properties.get("ddsr.provider.name");
		if (named != null && !named.toString().isBlank()) {
			return named.toString();
		}
		Object serviceId = properties == null ? null : properties.get(Constants.SERVICE_ID);
		return "rsa-" + frameworkTag + (serviceId == null ? "" : "-" + serviceId);
	}

	private static ServiceImplementation implementationOf(ServiceInterface contract, MessagingFlavor flavor,
			String provider) {
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		// Named after the flavor too (#349): a node exporting one service over
		// several flavors announces one implementation per flavor, and under
		// one name the broker took the second for a restart of the first —
		// each evicted the other, again and again.
		implementation.setName(provider + "-" + contract.getName() + "-mqtt");
		implementation.setVersion(contract.getVersion());
		implementation.setImplementationId(provider + ":" + contract.getName() + ":" + contract.getVersion() + ":mqtt");
		implementation.getServiceInterfaces().add(contract);
		implementation.getFlavors().add(flavor);
		return implementation;
	}

	private static final class MqttEndpoint implements ExportedEndpoint {

		private final ServiceInterface contract;

		private final ServiceImplementation implementation;

		private final MessagingDistribution.Served served;

		private final String requestTopic;

		private final AtomicBoolean open = new AtomicBoolean(true);

		MqttEndpoint(ServiceInterface contract, ServiceImplementation implementation,
				MessagingDistribution.Served served, String requestTopic) {
			this.contract = contract;
			this.implementation = implementation;
			this.served = served;
			this.requestTopic = requestTopic;
		}

		@Override
		public ServiceInterface contract() {
			return contract;
		}

		@Override
		public ServiceImplementation implementation() {
			return implementation;
		}

		@Override
		public Map<String, Object> properties() {
			MessagingFlavor flavor = (MessagingFlavor) implementation.getFlavors().get(0);
			return Map.of(TOPIC_PROPERTY, requestTopic, BROKER_PROPERTY, flavor.getBrokers().get(0));
		}

		@Override
		public void close() {
			if (open.compareAndSet(true, false)) {
				served.close();
			}
		}
	}
}
