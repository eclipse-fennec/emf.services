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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.eclipse.fennec.services.BearerTokenScheme;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.MessagingFlavor;
import org.eclipse.fennec.services.MessagingOperationFlavor;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.provider.messaging.MessagingDistribution;
import org.eclipse.fennec.services.rsa.spi.ExportedEndpoint;
import org.eclipse.fennec.services.rsa.spi.FlavorDistribution;
import org.junit.jupiter.api.Test;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceRegistration;

/**
 * What an export over MQTT and over AMQP says of itself, and when the two
 * providers offer to make one.
 */
class MessagingDistributionProviderTest {

	private static final String UUID = "0123456789abcdef";

	/** Remembers what it was asked for, and says when the broker is there. */
	private static final class Broker implements MessagingDistribution {

		final List<String> served = new ArrayList<>();

		String heldBroker;

		String heldExchange;

		Runnable connected;

		Consumer<Throwable> givenUp;

		boolean let;

		int closed;

		@Override
		public Served serve(ServiceFlavor flavor, Object service, String name) {
			served.add(name);
			return new Served() {

				@Override
				public List<String> channels() {
					return List.of();
				}

				@Override
				public void whenListening(Runnable listening) {
					listening.run();
				}

				@Override
				public void whenGivenUp(Consumer<Throwable> gone) {
					// it never does
				}

				@Override
				public void close() {
					closed++;
				}
			};
		}

		@Override
		public Served serve(ServiceFlavor flavor, Supplier<Object> service, String name) {
			throw new AssertionError("an export serves the object it was handed");
		}

		@Override
		public AutoCloseable hold(String brokerUrl, String exchange, Runnable whenConnected,
				Consumer<Throwable> whenGivenUp) {
			this.heldBroker = brokerUrl;
			this.heldExchange = exchange;
			this.connected = whenConnected;
			this.givenUp = whenGivenUp;
			return () -> let = true;
		}
	}

	/** The services offered through it now. */
	private static final class Framework {

		final List<Dictionary<String, ?>> offered = new ArrayList<>();

		@SuppressWarnings("unchecked")
		BundleContext context() {
			return proxy(BundleContext.class, (method, args) -> switch (method) {
			case "getProperty" -> Constants.FRAMEWORK_UUID.equals(args[0]) ? UUID : null;
			case "registerService" -> {
				Dictionary<String, ?> properties = (Dictionary<String, ?>) args[2];
				offered.add(properties);
				yield proxy(ServiceRegistration.class, (called, none) -> {
					if (!"unregister".equals(called) || !offered.remove(properties)) {
						throw new IllegalStateException(called);
					}
					return null;
				});
			}
			default -> throw new UnsupportedOperationException(method);
			});
		}
	}

	private interface Answer {

		Object to(String method, Object[] args);
	}

	private static <T> T proxy(Class<T> type, Answer answer) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
				(self, method, args) -> switch (method.getName()) {
				case "hashCode" -> System.identityHashCode(self);
				case "equals" -> self == args[0];
				case "toString" -> type.getSimpleName();
				default -> answer.to(method.getName(), args);
				}));
	}

	private static <C extends Annotation> C config(Class<C> type, Map<String, Object> said) {
		return proxy(type, (method, args) -> {
			if (said.containsKey(method)) {
				return said.get(method);
			}
			try {
				return type.getMethod(method).getDefaultValue();
			} catch (NoSuchMethodException impossible) {
				throw new IllegalStateException(impossible);
			}
		});
	}

	private static <P> P bound(P provider, MessagingDistribution distribution) {
		try {
			Field field = provider.getClass().getDeclaredField("distribution");
			field.setAccessible(true);
			field.set(provider, distribution);
			return provider;
		} catch (ReflectiveOperationException broken) {
			throw new IllegalStateException(broken);
		}
	}

	private static MqttDistributionProvider mqtt(Broker broker, Framework framework, Map<String, Object> said) {
		MqttDistributionProvider provider = bound(new MqttDistributionProvider(), broker);
		provider.activate(framework.context(), config(MqttDistributionProvider.Config.class, said), Map.of());
		return provider;
	}

	private static AmqpDistributionProvider amqp(Broker broker, Framework framework, Map<String, Object> said) {
		AmqpDistributionProvider provider = bound(new AmqpDistributionProvider(), broker);
		provider.activate(framework.context(), config(AmqpDistributionProvider.Config.class, said), Map.of());
		return provider;
	}

	private static final Map<String, Object> MQTT = Map.of("broker_url", "tcp://mq:1883");

	private static final Map<String, Object> AMQP = Map.of("broker_url", "amqp://mq:5672");

	private static ServiceInterface ledger(boolean guarded) {
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		contract.setName("Ledger");
		contract.setVersion("1.2.0");
		ServiceOperation book = ServicesFactory.eINSTANCE.createServiceOperation();
		book.setName("book");
		contract.getOperations().add(book);
		if (guarded) {
			SecurityRequirement requirement = ServicesFactory.eINSTANCE.createSecurityRequirement();
			requirement.getScopes().add("teller");
			book.setSecurity(requirement);
		}
		return contract;
	}

	private static MessagingFlavor flavorOf(ExportedEndpoint endpoint) {
		return (MessagingFlavor) endpoint.implementation().getFlavors().get(0);
	}

	@Test
	void anMqttExportNamesTwoTreesOfTopics() {
		Broker broker = new Broker();

		ExportedEndpoint endpoint = mqtt(broker, new Framework(), MQTT).export(new Object(), ledger(false),
				Map.of(Constants.SERVICE_ID, 42L));

		MessagingFlavor flavor = flavorOf(endpoint);
		assertThat(flavor.getName()).isEqualTo("Ledger-mqtt");
		assertThat(flavor.getKind()).isEqualTo(FlavorKind.MQTT);
		assertThat(flavor.getBrokers()).containsExactly("tcp://mq:1883");
		assertThat(flavor.getChannel()).isEqualTo("ddsr/rpc/req/rsa-01234567-42/ledger");
		assertThat(flavor.getReplyChannel()).isEqualTo("ddsr/rpc/res/rsa-01234567-42/ledger");
		assertThat(flavor.getExchange()).isNull();
		assertThat(flavor.getSecuritySchemes()).isEmpty();
		assertThat(flavor.getOperationFlavors()).singleElement()
				.isInstanceOfSatisfying(MessagingOperationFlavor.class, operation -> {
					assertThat(operation.getName()).isEqualTo("book");
					assertThat(operation.getOperation().getName()).isEqualTo("book");
					assertThat(operation.getConsumes()).isEmpty();
					assertThat(operation.getProduces()).isEmpty();
				});
		assertThat(endpoint.implementation().getName()).isEqualTo("rsa-01234567-42-Ledger-mqtt");
		assertThat(endpoint.implementation().getImplementationId()).isEqualTo("rsa-01234567-42:Ledger:1.2.0:mqtt");
		assertThat(endpoint.implementation().getVersion()).isEqualTo("1.2.0");
		assertThat(endpoint.implementation().getServiceInterfaces()).containsExactly(endpoint.contract());
		assertThat(endpoint.properties()).containsOnly(
				Map.entry("fennec.mqtt.topic", "ddsr/rpc/req/rsa-01234567-42/ledger"),
				Map.entry("fennec.mqtt.broker", "tcp://mq:1883"));
		assertThat(broker.served).containsExactly("rsa-01234567-42:Ledger");
	}

	@Test
	void anAmqpExportNamesARoutingKeyAndAnExchange() {
		Broker broker = new Broker();

		ExportedEndpoint endpoint = amqp(broker, new Framework(), AMQP).export(new Object(), ledger(false),
				Map.of(Constants.SERVICE_ID, 42L));

		MessagingFlavor flavor = flavorOf(endpoint);
		assertThat(flavor.getName()).isEqualTo("Ledger-amqp");
		assertThat(flavor.getKind()).isEqualTo(FlavorKind.AMQP);
		assertThat(flavor.getBrokers()).containsExactly("amqp://mq:5672");
		assertThat(flavor.getChannel()).isEqualTo("ddsr.rpc.rsa-01234567-42.ledger");
		assertThat(flavor.getReplyChannel()).isNull();
		assertThat(flavor.getExchange()).isEqualTo("amq.topic");
		assertThat(endpoint.implementation().getName()).isEqualTo("rsa-01234567-42-Ledger-amqp");
		assertThat(endpoint.implementation().getImplementationId()).isEqualTo("rsa-01234567-42:Ledger:1.2.0:amqp");
		assertThat(endpoint.properties()).containsOnly(
				Map.entry("fennec.amqp.routingKey", "ddsr.rpc.rsa-01234567-42.ledger"),
				Map.entry("fennec.amqp.broker", "amqp://mq:5672"),
				Map.entry("fennec.amqp.exchange", "amq.topic"));
		assertThat(broker.served).containsExactly("rsa-01234567-42:Ledger");
	}

	@Test
	void aNameWithSeparatorsOrWildcardsStaysInItsPlace() {
		Map<String, Object> named = Map.of("ddsr.provider.name", "till #1.+");

		assertThat(flavorOf(mqtt(new Broker(), new Framework(), MQTT).export(new Object(), ledger(false), named))
				.getChannel()).isEqualTo("ddsr/rpc/req/till _1._/ledger");
		assertThat(flavorOf(amqp(new Broker(), new Framework(), AMQP).export(new Object(), ledger(false), named))
				.getChannel()).isEqualTo("ddsr.rpc.till__1_+.ledger");
	}

	@Test
	void aPrefixAnEncodingAndAnExchangeAreTheDeployments() {
		MessagingFlavor topics = flavorOf(mqtt(new Broker(), new Framework(), Map.of("broker_url", "tcp://mq:1883",
				"topic_prefix", "plant/", "content_type", " application/json ")).export(new Object(), ledger(false),
						Map.of("ddsr.provider.name", "till")));
		MessagingFlavor keys = flavorOf(amqp(new Broker(), new Framework(), Map.of("broker_url", "amqp://mq:5672",
				"routing_prefix", "plant.", "exchange", "calls")).export(new Object(), ledger(false),
						Map.of("ddsr.provider.name", "till")));

		assertThat(topics.getChannel()).isEqualTo("plant/req/till/ledger");
		assertThat(topics.getOperationFlavors().get(0)).isInstanceOfSatisfying(MessagingOperationFlavor.class,
				operation -> {
					assertThat(operation.getConsumes()).containsExactly("application/json");
					assertThat(operation.getProduces()).containsExactly("application/json");
				});
		assertThat(keys.getChannel()).isEqualTo("plant.till.ledger");
		assertThat(keys.getExchange()).isEqualTo("calls");
	}

	@Test
	void aServiceMayNameItsOwnBroker() {
		FlavorDistribution provider = mqtt(new Broker(), new Framework(), MQTT);

		assertThat(flavorOf(provider.export(new Object(), ledger(false),
				Map.of("fennec.mqtt.broker", "tcp://other:1883"))).getBrokers()).containsExactly("tcp://other:1883");
		assertThat(amqp(new Broker(), new Framework(), AMQP).export(new Object(), ledger(false),
				Map.of("fennec.amqp.broker", "amqp://other:5672")).properties())
				.containsEntry("fennec.amqp.broker", "amqp://other:5672");
		assertThatIllegalArgumentException().isThrownBy(() -> provider.export(new Object(), ledger(false),
				Map.of("fennec.mqtt.broker", 7))).withMessageContaining("fennec.mqtt.broker");
	}

	@Test
	void anIssuerPromisesBearerAndSaysSoOfAGuardedContract() {
		Map<String, Object> issuer = Map.of("broker_url", "tcp://mq:1883", "issuer", "https://id", "audiences",
				new String[] { "till" }, "scope_claim", "realm_access.roles");
		for (FlavorDistribution provider : List.of(mqtt(new Broker(), new Framework(), issuer),
				amqp(new Broker(), new Framework(), issuer))) {
			assertThat(provider.supportedIntents()).containsExactly("osgi.basic", FlavorDistribution.ASYNC_INTENT,
					FlavorDistribution.BEARER_INTENT);
			assertThat(flavorOf(provider.export(new Object(), ledger(true), Map.of())).getSecuritySchemes())
					.singleElement().isInstanceOfSatisfying(BearerTokenScheme.class, scheme -> {
						assertThat(scheme.getIssuer()).isEqualTo("https://id");
						assertThat(scheme.getAudiences()).containsExactly("till");
						assertThat(scheme.getScopeClaim()).isEqualTo("realm_access.roles");
					});
			assertThat(flavorOf(provider.export(new Object(), ledger(false), Map.of())).getSecuritySchemes())
					.isEmpty();
		}
		assertThat(mqtt(new Broker(), new Framework(), MQTT).supportedIntents()).containsExactly("osgi.basic",
				FlavorDistribution.ASYNC_INTENT);
	}

	@Test
	void theProviderIsOfferedWhileItsBrokerIsThere() {
		Broker broker = new Broker();
		Framework framework = new Framework();
		AmqpDistributionProvider provider = amqp(broker, framework, AMQP);

		assertThat(broker.heldBroker).isEqualTo("amqp://mq:5672");
		assertThat(broker.heldExchange).isEqualTo("amq.topic");
		assertThat(framework.offered).isEmpty();
		broker.connected.run();
		broker.connected.run();
		assertThat(framework.offered).singleElement()
				.satisfies(properties -> assertThat(properties.get("ddsr.rsa.flavor")).isEqualTo("fennec.amqp"));
		broker.givenUp.accept(new IllegalStateException("gone"));
		assertThat(framework.offered).isEmpty();
		assertThat(broker.let).isFalse();
		provider.deactivate();
		assertThat(broker.let).isTrue();
	}

	@Test
	void aConnectionThatComesTooLateOffersNothing() {
		Broker broker = new Broker();
		Framework framework = new Framework();
		MqttDistributionProvider provider = mqtt(broker, framework, MQTT);

		provider.deactivate();
		broker.connected.run();

		assertThat(broker.heldExchange).isNull();
		assertThat(framework.offered).isEmpty();
		assertThat(broker.let).isTrue();
	}

	@Test
	void anEndpointEndsOnce() throws Exception {
		Broker broker = new Broker();
		ExportedEndpoint endpoint = mqtt(broker, new Framework(), MQTT).export(new Object(), ledger(false), Map.of());

		endpoint.close();
		endpoint.close();

		assertThat(broker.closed).isEqualTo(1);
	}

	@Test
	void anExportNeedsAContract() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> mqtt(new Broker(), new Framework(), MQTT).export(new Object(), null, Map.of()));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> amqp(new Broker(), new Framework(), AMQP).export(new Object(), null, Map.of()));
	}
}
