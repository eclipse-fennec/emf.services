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

package org.eclipse.fennec.services.provider.messaging;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Flow;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.cloudevents.CloudEventCodec;
import org.eclipse.fennec.services.common.LocalServices;
import org.eclipse.fennec.services.common.ServingModes;
import org.eclipse.fennec.services.common.TokenVerifier;
import org.eclipse.fennec.services.flavor.messaging.MessagingRoute;
import org.eclipse.fennec.services.messaging.LinkSettings;
import org.eclipse.fennec.services.messaging.LinkSettings.Reconnect;
import org.eclipse.fennec.services.messaging.MessagingLink;
import org.eclipse.fennec.services.telemetry.CallTracer;
import org.gecko.messaging.api.annotations.RequireMessaging;
import org.osgi.framework.BundleContext;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.AttributeType;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * The connection behind {@link MessagingDistribution}: one messaging
 * link per broker (and exchange), shared by everything served there.
 *
 * <p>Pooled rather than per export, because a framework exporting five
 * contracts to one broker has one relationship with that broker, not
 * five. Opened on the first export and closed with the last one — a
 * distribution with nothing to serve holds no connection, which is also
 * what keeps a deployment that never exports over messaging from
 * dialling a broker it was merely configured with.
 *
 * <p>Where to connect is not configured here. The flavor says it, and
 * the scheme of its broker URL says which protocol is spoken there.
 * What is configured here is who this node is to a broker — a
 * certificate, or a name and a password — because that is the one thing
 * a flavor must not say: it is announced to everyone.
 */
@Designate(ocd = MessagingDistributionComponent.Config.class)
@Component(service = MessagingDistribution.class, configurationPid = MessagingDistributionComponent.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE)
@RequireMessaging
public class MessagingDistributionComponent implements MessagingDistribution {

	private static final Logger LOG = Logger.getLogger(MessagingDistributionComponent.class.getName());

	/** Required, and empty for a node that shows no broker who it is (#391). */
	public static final String PID = "org.eclipse.fennec.services.provider.messaging.connection";

	@ObjectClassDefinition(name = "Fennec Services Messaging Distribution Connection",
			description = "Who this node is to the messaging brokers its flavors announce (MQTT, AMQP).")
	public @interface Config {

		@AttributeDefinition(name = "MQTT version", required = false,
				description = "Which MQTT this connection speaks to an MQTT broker: 3 (MQTT 3.1.1, the "
						+ "default) or 5. A broker carries messages between the two, so nodes need not "
						+ "agree; 5 adds the broker's flow control (receiveMaximum) on this connection. "
						+ "Needs the MQTT 5 binding in the launch. Means nothing with an amqp:// URL.")
		int mqtt_version() default 3;

		@AttributeDefinition(name = "Reconnect attempts", required = false,
				description = "Failed connect attempts in a row after which this connection gives up on its "
						+ "broker (#297): what it served is withdrawn and the runtime service shows the "
						+ "link as closed. 0 never gives up; less than 0 (the default) leaves the "
						+ "messaging library's own, 100.")
		int reconnect_max_attempts() default -1;

		@AttributeDefinition(name = "Longest reconnect wait (seconds)", required = false,
				description = "The longest wait between two connect attempts; 0 or less (the default) "
						+ "leaves the messaging library's own, 30 s.")
		long reconnect_max_delay_seconds() default -1;

		@AttributeDefinition(name = "User name", required = false,
				description = "The user this node connects to brokers as. Empty: the broker's default. "
						+ "Stated here and never in a broker URL — the URL is what a flavor announces.")
		String username() default "";

		@AttributeDefinition(name = "Password", type = AttributeType.PASSWORD, required = false,
				description = "The user's password.")
		String _password() default "";

		@AttributeDefinition(name = "TLS key store", required = false,
				description = "The certificate and key this node shows brokers announced with a TLS URL "
						+ "(ssl://, amqps://; PKCS12). Over MQTT its CN is the provider's name there — "
						+ "the user an ACL lets read requests and write replies.")
		String tls_keystore() default "";

		@AttributeDefinition(name = "TLS key store password", type = AttributeType.PASSWORD, required = false,
				description = "The password of the key store and of its key.")
		String _tls_keystore_password() default "";

		@AttributeDefinition(name = "TLS trust store", required = false,
				description = "The authorities whose broker certificates this node believes (PKCS12). "
						+ "Empty: the JVM's.")
		String tls_truststore() default "";

		@AttributeDefinition(name = "TLS trust store password", type = AttributeType.PASSWORD, required = false,
				description = "The password of the trust store.")
		String _tls_truststore_password() default "";

		@AttributeDefinition(name = "Largest call", required = false,
				description = "How many bytes the document of a call may have. Zero leaves the default of "
						+ "one megabyte per message; a larger value also raises what this node's "
						+ "connection accepts and sends. The messaging broker has a limit of its own.")
		long max_body_bytes() default 0;

		@AttributeDefinition(name = "Open streams", required = false,
				description = "How many streams (operations that answer with many values) this node sends at "
						+ "once over all its messaging connections. One more is refused, and its caller told "
						+ "so. Zero or less for no limit.")
		int max_open_streams() default 256;

		@AttributeDefinition(name = "Failures the caller may read", required = false,
				description = "Exception classes, by their full name, whose message reaches the caller though the "
						+ "contract does not declare them. Only the class itself counts, not one derived from it. "
						+ "Name one only when its messages are written for whoever calls; the contract is the "
						+ "better place to say so. Empty: a caller is told a number, the reason is in the log.")
		String[] failures_told() default {};
	}

	/** Opens a connection; a test puts its own here. */
	interface Links {

		MessagingLink open(BundleContext context, LinkSettings settings);
	}

	private final Links links;

	/** The streams being sent now. */
	private final AtomicInteger openStreams = new AtomicInteger();

	public MessagingDistributionComponent() {
		this(MessagingLink::open);
	}

	MessagingDistributionComponent(Links links) {
		this.links = links;
	}

	private volatile BundleContext context;

	/** Who this node is to a broker. */
	private volatile Config config;

	@Activate
	void activate(BundleContext context, Config config) {
		this.context = context;
		this.config = config;
	}

	@Reference(target = "(emf.name=services)")
	private ComponentServiceObjects<ResourceSet> resourceSets;

	/**
	 * Whoever is watching calls, if anyone is (#126). Read per call
	 * through {@link CallTracer#deferred}, because an export outlives
	 * the telemetry bundle in both directions.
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
	 * Who verifies the bearer token a call carries (#345), if this node has
	 * one. Optional and dynamic: a node that serves only open contracts, or
	 * only under the messaging broker's ACL, installs none; one that serves
	 * a flavor naming a bearer scheme without it refuses every call that
	 * demands a caller instead of letting it through. Read per call.
	 */
	private final AtomicReference<TokenVerifier> verifier = new AtomicReference<>();

	@Reference(name = "verifier", cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC,
			target = LocalServices.TARGET)
	void setVerifier(TokenVerifier verifier) {
		this.verifier.set(verifier);
	}

	void unsetVerifier(TokenVerifier verifier) {
		this.verifier.compareAndSet(verifier, null);
	}

	/** One connection per broker and exchange, and how many exports hold it. */
	private final Map<String, Connection> connections = new LinkedHashMap<>();

	/** Guarded by {@link #connections}: this component is going, nothing is opened any more. */
	private boolean closed;

	/** How long the receivers' last message may take when a contract is no longer served. */
	private static final long GOODBYE_MILLIS = 2_000;

	/** Sources of broadcasts are asked here: what they do then is their own affair. */
	private static final Executor SOURCES = task -> Thread.ofVirtual().name("fennec-messaging-broadcast").start(task);

	@Override
	public Served serve(ServiceFlavor flavor, Object service, String name) {
		return serve(flavor, () -> service, name);
	}

	@Override
	public Served serve(ServiceFlavor flavor, Supplier<Object> service, String name) {
		if (flavor == null || service == null) {
			throw new IllegalArgumentException("a flavor and the service behind it are both needed");
		}
		MessagingRoute route = MessagingRoute.of(flavor);
		if (route.broker() == null) {
			throw new IllegalArgumentException("an export over " + route.protocol()
					+ " needs a broker to listen on, and " + flavor.getName() + " announces none");
		}
		route.requireServable();
		// A contract that demands a caller is served only under a flavor
		// that says who checks — never open by omission: the messaging
		// broker on the connection (SECURITY.md §2, ConnectionScheme), or
		// this node per call, from the token in the envelope (#345).
		// A certificate is shown to the messaging broker, not to this node.
		ServingModes.checkOf(name == null ? flavor.getName() : name, flavor, false);
		Connection connection = connect(route.broker(), route.exchange());
		MessagingLink link = connection.link;
		MessagingOperationDispatcher dispatcher = new MessagingOperationDispatcher(flavor, service,
				"/provider/" + (name == null ? flavor.getName() : name), resourceSets,
				CallTracer.deferred(tracer::get), config.max_body_bytes(), verifier::get,
				Set.of(config.failures_told()));

		List<String> channels = new ArrayList<>();
		List<AutoCloseable> subscriptions = new ArrayList<>();
		List<BroadcastChannel> broadcasts = new ArrayList<>();
		Interruptions interruptions = new Interruptions();
		try {
			// On a connected link each of these is in place when it
			// returns. On one still coming up it is a wish the link makes
			// true with its first connection — and restores after every
			// later one, which is what keeps an export answering across a
			// broker restart.
			for (String channel : dispatcher.channels()) {
				// The same on every protocol: the connection knows where
				// the answer goes, because it read the request.
				// An operation that answers with a stream is served in the
				// messaging library's sessions, every other one per request.
				if (dispatcher.broadcasts(channel)) {
					// A stream every receiver shares (#252): nobody calls it,
					// the service is asked once and what it sends is published.
					int qos = dispatcher.qosFor(channel);
					BroadcastChannel broadcast = new BroadcastChannel(channel, service,
							source -> dispatcher.broadcast(channel, source), dispatcher::broadcastEnd,
							message -> link.publishLater(channel, message, qos), link::isConnected, SOURCES);
					broadcasts.add(broadcast);
					subscriptions.add(link.onConnected(again -> broadcast.check()));
					channels.add(channel);
					continue;
				}
				subscriptions.add(dispatcher.streams(channel)
						? link.serveSessions(channel, dispatcher.sessionChannelPrefix(channel), dispatcher.qosFor(channel),
								(received, call) -> streaming(dispatcher, received, call))
						: link.serve(channel, dispatcher.qosFor(channel),
								(received, call, reply) -> dispatcher.onRequest(received, call, reply::send),
								interruptions.watching(channel)));
				channels.add(channel);
			}
		} catch (RuntimeException failed) {
			closeQuietly(subscriptions);
			broadcasts.forEach(BroadcastChannel::close);
			release(connection);
			throw new IllegalStateException("could not listen for " + name + " on " + link.url(), failed);
		}
		LOG.info("[DDSR-MSG] serving " + name + " over " + route.protocol() + " on " + link.url() + " — "
				+ channels);
		return new MessagingServed(channels, subscriptions, broadcasts, interruptions, connection);
	}

	/**
	 * The messages of one session, asked of the service when they are asked
	 * for - a session that ends before that costs nothing - and counted while
	 * they are sent.
	 */
	private Flow.Publisher<CloudEventCodec.Message> streaming(MessagingOperationDispatcher dispatcher, String channel,
			CloudEventCodec.Message call) {
		return subscriber -> {
			int limit = config.max_open_streams();
			if (openStreams.incrementAndGet() > limit && limit > 0) {
				openStreams.decrementAndGet();
				LOG.warning("[DDSR-MSG] a stream on " + channel + " refused: " + limit
						+ " are open already (max.open.streams of " + PID + ")");
				dispatcher.refusedSession(call, "too many open streams, try again later").subscribe(subscriber);
				return;
			}
			AtomicBoolean counted = new AtomicBoolean(true);
			dispatcher.onSession(channel, call).subscribe(new Counted(subscriber, () -> {
				if (counted.compareAndSet(true, false)) {
					openStreams.decrementAndGet();
				}
			}));
		};
	}

	/** A subscriber as it is, with somebody told when its stream is over. */
	private record Counted(Flow.Subscriber<? super CloudEventCodec.Message> subscriber, Runnable over)
			implements Flow.Subscriber<CloudEventCodec.Message> {

		@Override
		public void onSubscribe(Flow.Subscription subscription) {
			subscriber.onSubscribe(new Flow.Subscription() {

				@Override
				public void request(long n) {
					subscription.request(n);
				}

				@Override
				public void cancel() {
					over.run();
					subscription.cancel();
				}
			});
		}

		@Override
		public void onNext(CloudEventCodec.Message message) {
			subscriber.onNext(message);
		}

		@Override
		public void onError(Throwable failure) {
			over.run();
			subscriber.onError(failure);
		}

		@Override
		public void onComplete() {
			over.run();
			subscriber.onComplete();
		}
	}

	/** Which channels of a contract the broker took away, and who wants to know. */
	private static final class Interruptions {

		private final Set<String> lost = new HashSet<>();

		private final List<Runnable> restored = new CopyOnWriteArrayList<>();

		private final List<Consumer<Throwable>> interrupted = new CopyOnWriteArrayList<>();

		synchronized boolean none() {
			return lost.isEmpty();
		}

		private synchronized boolean change(String channel, boolean gone) {
			boolean before = lost.isEmpty();
			if (gone) {
				lost.add(channel);
			} else {
				lost.remove(channel);
			}
			return before != lost.isEmpty();
		}

		MessagingLink.Watcher watching(String channel) {
			return new MessagingLink.Watcher() {

				@Override
				public void lost(Throwable why) {
					if (change(channel, true)) {
						interrupted.forEach(told -> told.accept(why));
					}
				}

				@Override
				public void restored() {
					if (change(channel, false)) {
						restored.forEach(Runnable::run);
					}
				}
			};
		}
	}

	@Override
	public AutoCloseable hold(String brokerUrl, String exchange, Runnable whenConnected,
			Consumer<Throwable> whenGivenUp) {
		if (brokerUrl == null || brokerUrl.isBlank()) {
			throw new IllegalArgumentException("a connection needs a broker to go to");
		}
		Connection connection = connect(brokerUrl, exchange);
		AtomicBoolean told = new AtomicBoolean();
		AutoCloseable connects = connection.link.onConnected(again -> {
			if (told.compareAndSet(false, true)) {
				whenConnected.run();
			}
		});
		AtomicBoolean held = new AtomicBoolean(true);
		AutoCloseable givesUp = connection.link.onGivenUp(cause -> {
			if (held.get()) {
				whenGivenUp.accept(cause);
			}
		});
		return () -> {
			if (held.compareAndSet(true, false)) {
				closeQuietly(List.of(connects, givesUp));
				release(connection);
			}
		};
	}

	private static void closeQuietly(List<AutoCloseable> handles) {
		for (AutoCloseable handle : handles) {
			try {
				handle.close();
			} catch (Exception alreadyGone) {
				// Going down anyway, or never there.
			}
		}
	}

	@Deactivate
	void deactivate() {
		List<Connection> open;
		synchronized (connections) {
			closed = true;
			open = List.copyOf(connections.values());
			connections.clear();
		}
		open.forEach(connection -> connection.link.close());
	}

	/**
	 * The connection to a broker, held once more. Opened and closed without
	 * the lock: both run code of the framework and of whoever listens to it,
	 * and every other export would wait for that.
	 */
	private Connection connect(String url, String exchange) {
		String key = url + " " + (exchange == null || exchange.isBlank() ? "" : exchange);
		Connection there = held(key, null);
		if (there != null) {
			return there;
		}
		Connection opened = new Connection(key, open(url, exchange));
		try {
			there = held(key, opened);
		} catch (IllegalStateException closing) {
			opened.link.close();
			throw closing;
		}
		if (there != opened) {
			opened.link.close();
		}
		return there;
	}

	/** The connection that is there, else the opened one if there is any. */
	private Connection held(String key, Connection opened) {
		synchronized (connections) {
			if (closed) {
				throw new IllegalStateException("this distribution is closed");
			}
			Connection connection = connections.get(key);
			if (connection == null || connection.link.hasGivenUp()) {
				// Dead (#297): whoever holds it is told and lets it go; a new
				// holder gets a new connection.
				if (opened == null) {
					return null;
				}
				connection = opened;
				connections.put(key, connection);
			}
			connection.holders++;
			return connection;
		}
	}

	private MessagingLink open(String url, String exchange) {
		String id = UUID.randomUUID().toString().substring(0, 8);
		Config who = config;
		try {
			return links.open(context,
					new LinkSettings("fennec.services.provider." + id, url, "ddsr-provider-" + id,
							who.tls_keystore(), who._tls_keystore_password(), who.tls_truststore(),
							who._tls_truststore_password())
							.onExchange(exchange).as(who.username(), who._password())
							.carrying(who.max_body_bytes()).speaking(who.mqtt_version())
							.holding(who.max_open_streams() > 0 ? who.max_open_streams() : Integer.MAX_VALUE)
							.reconnecting(new Reconnect(who.reconnect_max_attempts(),
									who.reconnect_max_delay_seconds())));
		} catch (RuntimeException unreachable) {
			throw new IllegalStateException("cannot connect to the broker at " + LinkSettings.address(url),
					unreachable);
		}
	}

	private void release(Connection connection) {
		synchronized (connections) {
			if (--connection.holders > 0) {
				return;
			}
			connections.remove(connection.key, connection);
		}
		connection.link.close();
	}

	/** One link, and the exports that hold it open. */
	private static final class Connection {

		private final String key;

		private final MessagingLink link;

		private int holders;

		Connection(String key, MessagingLink link) {
			this.key = key;
			this.link = link;
		}
	}

	private final class MessagingServed implements Served {

		private final List<String> channels;

		private final List<AutoCloseable> subscriptions;

		private final List<BroadcastChannel> broadcasts;

		private final Interruptions interruptions;

		private final Connection connection;

		private final List<AutoCloseable> listeners = new ArrayList<>();

		private final AtomicBoolean open = new AtomicBoolean(true);

		MessagingServed(List<String> channels, List<AutoCloseable> subscriptions, List<BroadcastChannel> broadcasts,
				Interruptions interruptions, Connection connection) {
			this.broadcasts = List.copyOf(broadcasts);
			this.interruptions = interruptions;
			this.channels = List.copyOf(channels);
			this.subscriptions = List.copyOf(subscriptions);
			this.connection = connection;
		}

		@Override
		public List<String> channels() {
			return channels;
		}

		@Override
		public void whenListening(Runnable listening) {
			// The link restores its subscriptions before it says it is
			// connected, and makes them at once when it already is: told
			// here means subscribed there.
			AtomicBoolean told = new AtomicBoolean();
			AutoCloseable connects = connection.link.onConnected(again -> {
				if (open.get() && interruptions.none() && told.compareAndSet(false, true)) {
					listening.run();
				}
			});
			interruptions.restored.add(() -> {
				if (open.get()) {
					told.set(true);
					listening.run();
				}
			});
			synchronized (listeners) {
				listeners.add(connects);
			}
		}

		@Override
		public void whenInterrupted(Consumer<Throwable> interrupted) {
			interruptions.interrupted.add(why -> {
				if (open.get()) {
					interrupted.accept(why);
				}
			});
		}

		@Override
		public void serviceChanged() {
			if (open.get()) {
				broadcasts.forEach(BroadcastChannel::check);
			}
		}

		@Override
		public void whenGivenUp(Consumer<Throwable> gone) {
			AutoCloseable telling = connection.link.onGivenUp(cause -> {
				if (open.get()) {
					gone.accept(cause);
				}
			});
			synchronized (listeners) {
				listeners.add(telling);
			}
		}

		@Override
		public void close() {
			if (open.compareAndSet(true, false)) {
				synchronized (listeners) {
					closeQuietly(listeners);
					listeners.clear();
				}
				closeQuietly(subscriptions);
				sayGoodbye(broadcasts);
				release(connection);
			}
		}
	}

	/**
	 * Receivers of a broadcast hear that it is over, which nothing else would
	 * tell them. Waited for a moment, because the connection may go next.
	 */
	private static void sayGoodbye(List<BroadcastChannel> broadcasts) {
		CompletableFuture<?>[] told = broadcasts.stream().map(BroadcastChannel::close)
				.map(CompletionStage::toCompletableFuture).toArray(CompletableFuture[]::new);
		if (told.length == 0) {
			return;
		}
		try {
			CompletableFuture.allOf(told).get(GOODBYE_MILLIS, TimeUnit.MILLISECONDS);
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		} catch (ExecutionException | TimeoutException untold) {
			LOG.fine(() -> "[DDSR-MSG] the end of a broadcast did not reach the broker: " + untold);
		}
	}
}
