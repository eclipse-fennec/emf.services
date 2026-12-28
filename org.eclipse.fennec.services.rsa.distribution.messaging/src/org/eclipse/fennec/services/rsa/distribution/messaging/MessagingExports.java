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
import java.util.Map;
import java.util.logging.Logger;

import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.MessagingFlavor;
import org.eclipse.fennec.services.MessagingOperationFlavor;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.common.BearerSchemes;
import org.eclipse.fennec.services.common.FennecNode;
import org.eclipse.fennec.services.common.SecurityRequirements;
import org.eclipse.fennec.services.messaging.LinkSettings;
import org.eclipse.fennec.services.provider.messaging.MessagingDistribution;
import org.eclipse.fennec.services.rsa.spi.ExportedEndpoint;
import org.eclipse.fennec.services.rsa.spi.FlavorDistribution;
import org.eclipse.fennec.services.rsa.spi.ServedEndpoint;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;

/**
 * Exports a service over a messaging broker. Three steps, the same as over
 * REST: the contract is derived from the exported interface, a flavor is
 * built saying which channels answer for it, and the generic messaging
 * distribution subscribes them and invokes the service. MQTT and AMQP differ
 * in how a channel is written, and that is all their providers say.
 *
 * <p>It does not announce anything. Telling others is discovery's job, and a
 * deployment may serve over a messaging broker while announcing over REST.
 *
 * <p>Registers itself rather than letting DS do it, and only once the
 * broker it was configured with is connected. An admin whose configuration
 * points here is satisfied by this service, and exports as soon as it is —
 * so offering the service is saying "an export made now is listening when it
 * returns". A connection comes up on its own time; presence is how the rest
 * of the node learns that it has.
 */
abstract class MessagingExports implements FlavorDistribution {

	/** What an admin's {@code distribution.target} selects a provider by. */
	static final String FLAVOR_PROPERTY = "ddsr.rsa.flavor";

	private static final Logger LOG = Logger.getLogger(MessagingExports.class.getName());

	/** What both configurations say. */
	record Settings(String broker, String contentType, String issuer, String[] audiences, String jwksUri,
			String scopeClaim) {
	}

	/**
	 * Where one contract is called.
	 *
	 * @param replyChannel where answers go, or {@code null} to leave it to the
	 *                     caller's connection
	 * @param exchange     where the protocol has exchanges, or {@code null}
	 * @param described    what the endpoint description says of it, next to
	 *                     the broker
	 */
	record Place(String channel, String replyChannel, String exchange, Map<String, Object> described) {
	}

	private final FlavorKind kind;

	private final String configType;

	private BundleContext context;

	private MessagingDistribution distribution;

	private String node;

	/** The connection to the configured broker, held from activation on. */
	private AutoCloseable connection;

	private ServiceRegistration<FlavorDistribution> registration;

	private boolean active;

	MessagingExports(FlavorKind kind, String configType) {
		this.kind = kind;
		this.configType = configType;
	}

	/** The configuration as it is now. */
	abstract Settings settings();

	/** The exchange calls are published to, or {@code null} where the protocol has none. */
	abstract String exchange();

	/** Below which every channel of this provider is, for the log. */
	abstract String prefix();

	/** Where the calls of a contract arrive. */
	abstract Place placeOf(String provider, ServiceInterface contract);

	void start(BundleContext context, MessagingDistribution distribution, Map<String, Object> configuration) {
		this.context = context;
		this.distribution = distribution;
		this.node = FennecNode.of(configuration);
		synchronized (this) {
			active = true;
		}
		String broker = settings().broker();
		this.connection = distribution.hold(broker, exchange(), () -> offer(broker), cause -> withdraw(broker, cause));
	}

	/** Registered without the lock: an admin that waits for this exports on the same thread. */
	private void offer(String broker) {
		synchronized (this) {
			if (!active || registration != null) {
				return;
			}
		}
		Hashtable<String, Object> properties = new Hashtable<>();
		properties.put(FLAVOR_PROPERTY, configType);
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
		LOG.info("[DDSR] " + kind + " distribution ready — exports answer on " + LinkSettings.address(broker)
				+ (exchange() == null ? "" : " (" + exchange() + ")") + " under " + prefix());
	}

	/**
	 * The connection gave up on its broker (#297): this distribution is
	 * no longer offered, and Remote Service Admin takes back what was
	 * exported over it. It stays held until the component goes; a
	 * restart of the node, or of this configuration, brings it back.
	 */
	private void withdraw(String broker, Throwable cause) {
		ServiceRegistration<FlavorDistribution> offered = takeBack();
		if (offered != null) {
			LOG.severe("[DDSR] " + kind + " distribution withdrawn: its connection gave up on "
					+ LinkSettings.address(broker) + " (" + cause + ")");
			unregister(offered);
		}
	}

	private synchronized ServiceRegistration<FlavorDistribution> takeBack() {
		ServiceRegistration<FlavorDistribution> offered = registration;
		registration = null;
		return offered;
	}

	private static void unregister(ServiceRegistration<FlavorDistribution> offered) {
		try {
			offered.unregister();
		} catch (IllegalStateException alreadyGone) {
			// The framework got there first.
		}
	}

	void stop() {
		ServiceRegistration<FlavorDistribution> offered;
		synchronized (this) {
			active = false;
			offered = takeBack();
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
	 * Says that a changed configuration was taken. Channels already subscribed
	 * keep answering where they were announced; a new prefix or broker applies
	 * to what is exported from now on.
	 */
	void changed(Settings before, String prefixBefore) {
		if (!settings().broker().equals(before.broker()) || !prefix().equals(prefixBefore)) {
			LOG.info("[DDSR] " + kind + " distribution now says " + LinkSettings.address(settings().broker()) + " / "
					+ prefix() + "; what is already served stays where it is");
		}
	}

	/** A messaging broker delivers many answers to one call. */
	@Override
	public boolean carriesStreams() {
		return true;
	}

	@Override
	public String[] supportedConfigs() {
		return new String[] { configType };
	}

	/** {@code osgi.basic} and {@code osgi.async}, and {@code fennec.bearer} once there is an issuer to name (#347). */
	@Override
	public String[] supportedIntents() {
		return settings().issuer().isBlank() ? new String[] { "osgi.basic", ASYNC_INTENT }
				: new String[] { "osgi.basic", ASYNC_INTENT, BEARER_INTENT };
	}

	@Override
	public FlavorKind flavor() {
		return kind;
	}

	@Override
	public ExportedEndpoint export(Object service, ServiceInterface contract, Map<String, ?> properties) {
		if (contract == null) {
			throw new IllegalArgumentException("an " + kind + " export needs the contract to serve");
		}
		Settings settings = settings();
		String broker = brokerFor(properties, settings);
		// Under the provider, not the contract alone: two services
		// exporting the same interface in one framework are two
		// endpoints, and two subscriptions of one channel would be both
		// of them answering every call.
		String provider = ServedEndpoint.providerNameFor(context, properties);
		Place place = placeOf(provider, contract);
		MessagingFlavor flavor = flavorFor(contract, place, broker, settings.contentType());

		// How a caller proves itself, said in the flavor and only for a
		// contract that asks (#347): the token travels in the envelope of
		// each call and the dispatcher holds the operation to its roles.
		// Without an issuer a guarded contract gets no scheme, and serving
		// it refuses (fail closed).
		if (SecurityRequirements.demandsAuthentication(contract)) {
			BearerSchemes.announce(flavor, settings.issuer(), settings.audiences(), settings.jwksUri(),
					settings.scopeClaim());
		}
		MessagingDistribution.Served served = distribution.serve(flavor, service,
				provider + ":" + contract.getName());

		Hashtable<String, Object> described = new Hashtable<>(place.described());
		described.put(brokerProperty(), broker);
		LOG.info("[DDSR] exported " + contract.getName() + " over " + kind + " on " + LinkSettings.address(broker)
				+ " under " + place.channel()
				+ (settings.contentType().isBlank() ? "" : ", encoded as " + settings.contentType().strip()));
		return new ServedEndpoint(contract, flavor, provider, suffix(), described, served::close);
	}

	/** A flavor whose channels say where each operation answers. */
	private MessagingFlavor flavorFor(ServiceInterface contract, Place place, String broker, String contentType) {
		MessagingFlavor flavor = ServicesFactory.eINSTANCE.createMessagingFlavor();
		flavor.setName(contract.getName() + "-" + suffix());
		flavor.setKind(kind);
		flavor.getBrokers().add(broker);
		flavor.setExchange(place.exchange());
		flavor.setChannel(place.channel());
		flavor.setReplyChannel(place.replyChannel());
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

	/** The flavor in names: {@code mqtt} or {@code amqp}. */
	private String suffix() {
		return configType.substring(configType.indexOf('.') + 1);
	}

	private String brokerProperty() {
		return configType + ".broker";
	}

	/**
	 * The configured broker, unless the exporter named one for this
	 * service. An exporter that says something unusable is refused
	 * before anything is subscribed, so a refusal leaves nothing behind.
	 */
	private String brokerFor(Map<String, ?> properties, Settings settings) {
		Object asked = properties == null ? null : properties.get(brokerProperty());
		if (asked == null) {
			return settings.broker();
		}
		if (!(asked instanceof String url) || url.isBlank()) {
			throw new IllegalArgumentException(brokerProperty() + " has to be a broker URL, got " + asked);
		}
		return url;
	}

	/** A configured prefix without a separator at its end, or the default where none is configured. */
	static String prefixOf(String configured, String separator, String otherwise) {
		if (configured == null || configured.isBlank()) {
			return otherwise;
		}
		return configured.endsWith(separator) ? configured.substring(0, configured.length() - separator.length())
				: configured;
	}
}
