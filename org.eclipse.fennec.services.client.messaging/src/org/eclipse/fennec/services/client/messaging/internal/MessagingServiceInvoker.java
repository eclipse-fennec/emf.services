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

package org.eclipse.fennec.services.client.messaging.internal;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.Delivery;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.MessagingFlavor;
import org.eclipse.fennec.services.ServiceException;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceInvocation;
import org.eclipse.fennec.services.ServiceInvocationResult;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.client.DdsrServiceException;
import org.eclipse.fennec.services.client.ServiceInvoker;
import org.eclipse.fennec.services.client.ServiceLocator;
import org.eclipse.fennec.services.cloudevents.CloudEventCodec;
import org.eclipse.fennec.services.cloudevents.CloudEvents;
import org.eclipse.fennec.services.common.ClientOrigin;
import org.eclipse.fennec.services.common.DeclaredErrors;
import org.eclipse.fennec.services.common.ProviderTokens;
import org.eclipse.fennec.services.common.ProviderTokens.NoTokenException;
import org.eclipse.fennec.services.common.TlsContexts;
import org.eclipse.fennec.services.common.TokenSupplier;
import org.eclipse.fennec.services.flavor.messaging.MessagingFlavors;
import org.eclipse.fennec.services.flavor.messaging.MessagingRoute;
import org.eclipse.fennec.services.invocation.Flows;
import org.eclipse.fennec.services.invocation.Invocations;
import org.eclipse.fennec.services.messaging.LinkSettings;
import org.eclipse.fennec.services.messaging.LinkSettings.Reconnect;
import org.eclipse.fennec.services.messaging.MessagingLink;
import org.eclipse.fennec.services.messaging.MessagingLink.NotSentException;
import org.eclipse.fennec.services.runtime.LinkDTO;
import org.eclipse.fennec.services.runtime.LinkState;
import org.eclipse.fennec.services.telemetry.CallSpan;
import org.eclipse.fennec.services.telemetry.CallTracer;
import org.eclipse.fennec.services.telemetry.TraceCarrier;
import org.eclipse.fennec.services.xmi.codec.XmiBundle;
import org.eclipse.fennec.services.xmi.codec.XmiCodec;
import org.eclipse.fennec.services.xmi.codec.XmiCodecException;
import org.gecko.messaging.api.annotations.RequireMessaging;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.AttributeType;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

import io.cloudevents.model.ce.CloudEvent;

/**
 * Calls a service over a messaging broker: the consumer half of the
 * convention whose provider half is {@code provider.messaging}.
 *
 * <p>One invoker for every flavor that travels over messaging,
 * whichever protocol its broker speaks. Over messaging the API is the
 * same: publish the call to a channel, receive the one answer that
 * correlates with it. Which channel, which broker, what encoding — all
 * of that is read from the flavor as a {@link MessagingRoute} and is
 * not this class's business. One thing the flavor says does change
 * what happens here: where the answer goes.
 * <ul>
 * <li>The flavor names a place for answers: this consumer listens on a
 * subtree of its own name there, and each call names its own channel
 * in it. The subtree is subscribed first and the call published
 * second, and the first step is not a detail — a broker fast enough to
 * answer before the subscription exists would deliver the answer to
 * nobody. That the subtree carries the consumer's name is what lets a
 * broker's ACL keep two consumers' answers apart.</li>
 * <li>The flavor names none: the connection provides a reply channel
 * only it reads, names it in the request and matches the answer.</li>
 * </ul>
 *
 * <p>Where to dial is the service's own statement — the broker its
 * flavor announces — so this invoker needs no address of its own. What
 * it is configured with is how long to wait and who this node is to a
 * broker, neither of which a flavor can say. Which protocols it can
 * speak is decided by the bindings the launch carries.
 *
 * <p>Synchronous, like the REST invoker and for the same reason: the
 * proxy the SDK hands out has Java methods that return values.
 */
@Designate(ocd = MessagingServiceInvoker.Config.class)
@Component(service = ServiceInvoker.class,
		configurationPid = MessagingServiceInvoker.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE,
		property = { ServiceInvoker.FLAVOR_PROPERTY + "=MQTT", ServiceInvoker.FLAVOR_PROPERTY + "=AMQP" })
@RequireMessaging
public class MessagingServiceInvoker implements ServiceInvoker {

	private static final Logger LOG = Logger.getLogger(MessagingServiceInvoker.class.getName());

	static final String PID = "org.eclipse.fennec.services.client.messaging.invoker";

	/** What the names of this invoker's connections begin with. */
	private static final String LINK_NAME = "fennec.services.invoker.";

	@ObjectClassDefinition(name = "Fennec Services Messaging Invoker",
			description = "How this runtime calls services announced over a messaging broker (MQTT, AMQP).")
	public @interface Config {

		@AttributeDefinition(name = "Reply timeout (seconds)",
				description = "How long a call waits for its answer before failing. The call was sent, "
						+ "so the proxy does not repeat it: the locator binds to another provider "
						+ "for the next call, and the caller learns that this one may have been carried out.")
		int reply_timeout_seconds() default 10;

		@AttributeDefinition(name = "Connect timeout (seconds)", required = false,
				description = "How long a call waits for the connection to the messaging broker before "
						+ "its answer is waited for. The first call to a broker opens that connection, and "
						+ "creating it and connecting can take longer than an answer may (#286); it is "
						+ "waited for on its own, so the reply timeout stays the time an answer may take.")
		int connect_timeout_seconds() default 30;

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
						+ "Stated here and never in a broker URL — the URL is what a flavor announces. Shown "
						+ "only to the brokers of credentials.brokers.")
		String username() default "";

		@AttributeDefinition(name = "Brokers for user name and password", required = false,
				description = "The messaging brokers that get the user name and the password: a host, "
						+ "host:port, or a broker URL (a TLS one means TLS only). Which broker a call goes to is "
						+ "what a provider announces, so every other broker is connected to without them. Empty: "
						+ "the brokers this node has connections of its own to, for its events and for what it "
						+ "serves.")
		String[] credentials_brokers() default {};

		@AttributeDefinition(name = "Password", type = AttributeType.PASSWORD, required = false,
				description = "The user's password.")
		String _password() default "";

		@AttributeDefinition(name = "TLS key store", required = false,
				description = "The certificate and key this node shows brokers announced with a TLS URL "
						+ "(ssl://, amqps://; PKCS12). Over MQTT its CN becomes the consumer segment of "
						+ "the reply topics — the name a broker's ACL lets read them.")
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

		@AttributeDefinition(name = "Largest answer", required = false,
				description = "How many bytes the document of an answer may have. Zero leaves the default "
						+ "of one megabyte per message; a larger value also raises what this node's "
						+ "connections accept and send. The messaging broker has a limit of its own.")
		long max_body_bytes() default 0;

		@AttributeDefinition(name = "Broadcast buffer", required = false,
				description = "How many values of a stream every receiver shares (#252) this node holds "
						+ "before the contract's overflow policy decides: wait, drop the oldest, or fail. "
						+ "Zero or less leaves the messaging instance's own size.")
		int broadcast_buffer() default 256;

		@AttributeDefinition(name = "Unread stream values", required = false,
				description = "How many values the streams of one MQTT connection may have waiting unread, "
						+ "together. Stay below what the broker queues for a connection (max_queued_messages of "
						+ "Mosquitto, 1000): it drops what is beyond without a word. Each new stream gets half of "
						+ "what is left, at least one. Zero or less for no limit.")
		int stream_window() default 512;

		@AttributeDefinition(name = "Tokens for providers", required = false,
				description = "Which token supplier calls to providers whose flavor names a bearer scheme "
						+ "take their tokens from, asked per audience (#345): (fennec.tokens=oauth) or "
						+ "(fennec.tokens=none). The token travels in the envelope of the call.")
		String provider_tokens_target() default NO_TOKENS;
	}

	/** The supplier of a node that shows no token, the default (it lives in client.java). */
	static final String NO_TOKENS = "(" + TokenSupplier.KIND + "=" + TokenSupplier.KIND_NONE + ")";

	/**
	 * Where the tokens for calls to providers come from (#345). Mandatory
	 * and static, with the target from the configuration, as on the REST
	 * transport: a node configured for tokens does not call before its
	 * supplier is there.
	 */
	@Reference(name = "provider.tokens", target = NO_TOKENS)
	private TokenSupplier providerTokens;

	@Reference(target = "(emf.name=services)")
	private ComponentServiceObjects<ResourceSet> resourceSets;

	/**
	 * Whoever is watching calls, if anyone is (#126). Optional and
	 * dynamic: a deployment without telemetry installs nothing and this
	 * invoker notices nothing.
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

	private CallTracer tracer() {
		CallTracer bound = tracer.get();
		return bound == null ? CallTracer.NONE : bound;
	}

	/**
	 * How long a connection of a past configuration stays after its last
	 * user is done: the end of a session or an acknowledgement may still be
	 * on its way out, and the last user is often a thread of the
	 * connection itself, which must not close it.
	 */
	private static final long LINGER_SECONDS = 2;

	/** One link per broker (and exchange), opened by the first call that goes there. */
	private final SharedLinks<MessagingLink> links = new SharedLinks<>(link -> CompletableFuture
			.delayedExecutor(LINGER_SECONDS, TimeUnit.SECONDS).execute(() -> closeOf(link)));

	/** The subscription for answers in one reply subtree, on the link it was made on. */
	private record InboxKey(MessagingLink link, String subtree) {
	}

	/**
	 * One inbox per link and reply subtree, shared by every call that
	 * uses it — only where the way back is in the envelope.
	 */
	private final Map<InboxKey, CompletableFuture<ReplyInbox>> inboxes = new LinkedHashMap<>();

	private final StreamWindow streams = new StreamWindow();

	/** Brokers a log line said they get no password. */
	private final Set<String> withoutCredentials = ConcurrentHashMap.newKeySet();

	/**
	 * Where a caller is told its answer, and where a subscription is waited
	 * for: never a thread that brings the answers of other calls.
	 */
	private static final Executor ASIDE = task -> Thread.ofVirtual().name("fennec-messaging-call").start(task);

	/** Opens a connection; a test puts its own here. */
	interface Links {

		MessagingLink open(BundleContext context, LinkSettings settings);
	}

	private final Links opening;

	public MessagingServiceInvoker() {
		this(MessagingLink::open);
	}

	MessagingServiceInvoker(Links opening) {
		this.opening = opening;
	}

	/**
	 * A configuration and what follows from it. A call takes it once and
	 * keeps it to its end, so a configuration that arrives meanwhile does
	 * not reach into it.
	 *
	 * @param consumer this runtime's name — the level its answers arrive
	 *                 under, where they arrive on a tree
	 */
	private record Setup(Config config, String consumer) {
	}

	private BundleContext context;

	private String source;

	private volatile Setup setup;

	@Activate
	void activate(BundleContext context, Config config) {
		this.context = context;
		String uuid = context.getProperty(Constants.FRAMEWORK_UUID);
		this.source = "/consumer/" + (uuid == null ? ClientOrigin.ANONYMOUS : uuid);
		configured(config);
	}

	/**
	 * A new configuration while the node runs, a renewed certificate for
	 * instance (#391): the invoker stays registered, and with it the client
	 * that waits for it. The next call opens a connection with the new
	 * settings; calls and streams under way end on the one they began on.
	 * Always a new connection, even when no setting differs, because the
	 * key store behind the same path may be another. One that cannot be
	 * read changes nothing: what worked goes on working.
	 */
	@Modified
	void modified(Config config) {
		try {
			configured(config);
		} catch (IllegalStateException unreadable) {
			LOG.log(Level.SEVERE, "[DDSR-MSG] the new configuration is not taken, the one before stays in use",
					unreadable);
			return;
		}
		LOG.info("[DDSR-MSG] configured anew: the next call to a broker opens a new connection");
	}

	private void configured(Config config) {
		// A node with a certificate is that certificate's CN: its answers
		// arrive under that name, and a broker that takes the CN as the
		// user can let only it read them (SECURITY.md §7d, §8). Without
		// one, the runtime's own id keeps two runtimes' answers apart.
		String name = TlsContexts.commonName(config.tls_keystore(), config._tls_keystore_password(), "PKCS12");
		String uuid = context.getProperty(Constants.FRAMEWORK_UUID);
		Setup next = new Setup(config, name != null ? name : uuid == null ? ClientOrigin.ANONYMOUS : uuid);
		setup = next;
		links.begin(next);
	}

	@Deactivate
	void deactivate() {
		links.closeAll().forEach(this::closeOf);
	}

	/** Closes a link, and fails the calls that wait for an answer on it. */
	private void closeOf(MessagingLink link) {
		List<CompletableFuture<ReplyInbox>> gone = new ArrayList<>();
		synchronized (inboxes) {
			inboxes.entrySet().removeIf(entry -> entry.getKey().link() == link && gone.add(entry.getValue()));
		}
		link.close();
		gone.forEach(inbox -> inbox.thenAccept(
				there -> there.fail(new IllegalStateException("the connection was closed"))));
	}

	/** One call, written and addressed: what both shapes of a call start from. */
	private record Prepared(Setup setup, MessagingRoute route, MessagingRoute.Operation placed, ServiceOperation operation,
			CloudEvent request, byte[] document) {

		Config config() {
			return setup.config();
		}

		String consumer() {
			return setup.consumer();
		}
	}

	private Prepared prepare(ServiceLocator locator, String operationName, Map<String, Object> args) {
		if (locator == null || operationName == null) {
			throw new DdsrException("locator and operationName must not be null");
		}
		Setup now = setup;
		MessagingRoute route = MessagingRoute.of(locator.implementation(), flavor -> speaks(flavor, now.config()));
		if (route == null) {
			throw new DdsrException("this service does not expose a flavor that travels over messaging");
		}
		MessagingRoute.Operation placed = route.operation(operationName);
		if (placed == null) {
			throw new DdsrException("operation '" + operationName + "' has no " + route.protocol()
					+ " flavor on this service");
		}
		ServiceOperation operation = placed.operation();
		if (operation == null) {
			throw new DdsrException("the " + route.protocol() + " flavor for '" + operationName
					+ "' binds no operation");
		}

		CloudEvent request;
		byte[] document;
		try {
			ServiceInvocation invocation = Invocations.invocation(operation,
					args == null ? Map.of() : args);
			document = write(Invocations.roots(invocation), placed.consumes());
			// The envelope says what it carries twice over: the encoding
			// (datacontenttype) and the schema the document adheres to
			// (dataschema) — what a reader needs to pick the resource for
			// it before it has opened it.
			request = CloudEvents.describing(
					MessagingRoute.request(source, operation.getName(), placed.consumes(), null), invocation);
			String token = bearerFor(route, operation);
			if (token != null) {
				request.getExtensions().put(CloudEvents.EXTENSION_BEARER_TOKEN, token);
			}
			if (placed.namesReplyChannel()) {
				// The reply channel has to be known before the call exists,
				// because the call carries it — so the envelope is built
				// first and its own id names the channel it answers on.
				request.getExtensions().put(CloudEvents.EXTENSION_REPLY_TO,
						route.replyChannel(placed, now.consumer(), request.getEventId()));
			}
		} catch (DdsrException refused) {
			throw refused;
		} catch (Exception unwritable) {
			throw new DdsrException("could not write the call to " + operationName + ": "
					+ unwritable.getMessage(), unwritable);
		}
		return new Prepared(now, route, placed, operation, request, document);
	}

	/** Whether the binding for a flavor's protocol is in this framework. */
	private boolean speaks(MessagingFlavor flavor, Config config) {
		String binding = MessagingFlavors.isAmqp(flavor) ? "org.gecko.messaging.amqp"
				: config.mqtt_version() == 5 ? "org.gecko.messaging.mqtt" : "org.gecko.messaging.mqtt3";
		Bundle[] installed = context.getBundles();
		return installed != null
				&& Arrays.stream(installed).anyMatch(bundle -> binding.equals(bundle.getSymbolicName()));
	}

	/**
	 * The token a call carries in its envelope (#345): one of the audience
	 * the flavor's bearer scheme names, or none when it names no scheme —
	 * then the messaging broker checks, on the connection. A guarded
	 * operation there is no token for fails here, saying why, rather than as
	 * a bare 401 from the provider. The rule is {@link ProviderTokens}.
	 */
	String bearerFor(MessagingRoute route, ServiceOperation operation) {
		// A broadcast sends nothing: a receiver subscribes, and only the
		// messaging broker's ACL stands between it and the channel.
		if (operation.getReturnValue() != null && operation.getReturnValue().getDelivery() == Delivery.BROADCAST) {
			return null;
		}
		try {
			return ProviderTokens.tokenFor(route.flavor(), operation, providerTokens, "messaging invoker");
		} catch (NoTokenException refused) {
			throw new DdsrException(refused.getMessage(), refused);
		}
	}

	@Override
	public Object invoke(ServiceLocator locator, String operationName, Map<String, Object> args) {
		Prepared prepared = prepare(locator, operationName, args);
		MessagingRoute route = prepared.route();
		MessagingRoute.Operation placed = prepared.placed();
		ServiceOperation operation = prepared.operation();
		CloudEvent request = prepared.request();
		byte[] document = prepared.document();
		Config config = prepared.config();
		long timeout = TimeUnit.SECONDS.toMillis(config.reply_timeout_seconds());
		// The trace context travels in the envelope's extensions, which is
		// where CloudEvents puts it and the one place every protocol here
		// can carry it (#126). Written before the message is serialised
		// and after the span exists, because what travels must name THIS
		// call. `map()` is a view on the EMap, so writing through it
		// writes the extension.
		try (SharedLinks.Use<MessagingLink> use = linkFor(prepared);
				CallSpan span = tracer().calling(spanNameOf(operation, operationName),
						TraceCarrier.over(request.getExtensions().map()))) {
			span.attribute("rpc.system", "fennec.services")
					.attribute("rpc.method", operationName)
					.attribute("server.address", placed.channel())
					.attribute("fennec.flavor", route.protocol())
					// Who is calling (#125): the same identity the envelope's
					// source carries, which is where it travels on messaging.
					.attribute(ClientOrigin.ATTRIBUTE, source);
			try {
				CloudEventCodec.Message call = new CloudEventCodec.Message(request, document);
				Asked asked = ask(use.link(), prepared, call, timeout);
				try {
					return valueOf(asked.answer().get(), prepared, operationName, true);
				} catch (ExecutionException unanswered) {
					throw failed(asked.why(unwrapped(unanswered.getCause())), operationName, prepared);
				} catch (InterruptedException interrupted) {
					asked.answer().cancel(false);
					throw interrupted;
				}
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
				DdsrException failed = DdsrException.unanswered("waiting for the answer to "
						+ operationName + " was interrupted", interrupted, false);
				span.failed(failed);
				throw failed;
			} catch (DdsrException alreadyOurs) {
				span.failed(alreadyOurs);
				throw alreadyOurs;
			} catch (Exception failed) {
				DdsrException transport = failed(failed, operationName, prepared);
				span.failed(transport);
				throw transport;
			}
		}
	}

	/**
	 * The same call without a thread waiting for it (osgi.async).
	 *
	 * <p>Over a messaging broker a call is two messages, and the second
	 * is delivered: nothing has to wait for it. The connection is told
	 * when it is there, the request is published, and the stage
	 * completes on a thread of its own when the answer is there: whatever
	 * the caller does then holds up no other call. {@code blocking} is
	 * never used — that is the point.
	 *
	 * <p>The span covers handing the call over, not the answer: a scope
	 * is closed on the thread it was opened on. What travels in the
	 * envelope is the trace context of that span all the same, so the
	 * serving side continues the caller's trace.
	 */
	@Override
	public CompletionStage<Object> invokeAsync(ServiceLocator locator, String operationName,
			Map<String, Object> args, Executor blocking) {
		Prepared prepared;
		try {
			prepared = prepare(locator, operationName, args);
		} catch (RuntimeException unpreparable) {
			return CompletableFuture.failedFuture(unpreparable);
		}
		MessagingRoute.Operation placed = prepared.placed();
		CloudEvent request = prepared.request();
		long timeout = TimeUnit.SECONDS.toMillis(prepared.config().reply_timeout_seconds());
		try (CallSpan span = tracer().calling(spanNameOf(prepared.operation(), operationName),
				TraceCarrier.over(request.getExtensions().map()))) {
			span.attribute("rpc.system", "fennec.services")
					.attribute("rpc.method", operationName)
					.attribute("server.address", placed.channel())
					.attribute("fennec.flavor", prepared.route().protocol())
					.attribute(ClientOrigin.ATTRIBUTE, source);
		}
		CloudEventCodec.Message call = new CloudEventCodec.Message(request, prepared.document());
		return linkLater(prepared)
				.thenCompose(use -> answerOn(use, prepared, call, timeout))
				.handleAsync((answer, failure) -> {
					if (failure != null) {
						throw failed(unwrapped(failure), operationName, prepared);
					}
					try {
						return valueOf(answer, prepared, operationName, true);
					} catch (DdsrException alreadyOurs) {
						throw alreadyOurs;
					} catch (Exception unreadable) {
						throw failed(unreadable, operationName, prepared);
					}
				}, ASIDE);
	}

	/** The answer to a call on this link, which is given back when the answer is there or will not come. */
	private CompletionStage<CloudEventCodec.Message> answerOn(SharedLinks.Use<MessagingLink> use, Prepared prepared,
			CloudEventCodec.Message call, long timeout) {
		try {
			Asked asked = ask(use.link(), prepared, call, timeout);
			return asked.answer().handle((answer, failure) -> {
				use.close();
				if (failure != null) {
					throw new CompletionException(asked.why(unwrapped(failure)));
				}
				return answer;
			});
		} catch (RuntimeException refused) {
			use.close();
			throw refused;
		}
	}

	/** A session of the messaging library carries a stream, over MQTT and AMQP alike. */
	@Override
	public boolean carriesStreams() {
		return true;
	}

	/**
	 * A call answered with a stream ({@code Delivery.STREAM}), in a duplex
	 * session of the messaging library.
	 *
	 * <p>The session is opened when the stream has its subscriber, and
	 * each of its messages is one value. A message holding a Diagnostic
	 * is the failure the stream ended with — a declared error is
	 * recognised by its code as in a single answer. A subscriber that
	 * cancels closes the session, and the provider's stream stops; one
	 * that goes away without a word is ended by the provider when the
	 * session's lease runs out. The provider sends no more than the
	 * window of this stream ahead of what was taken, see
	 * {@link StreamWindow}.
	 */
	@Override
	public Flow.Publisher<Object> invokeStream(ServiceLocator locator, String operationName,
			Map<String, Object> args) {
		return subscriber -> {
			Prepared prepared;
			try {
				prepared = prepare(locator, operationName, args);
			} catch (RuntimeException unpreparable) {
				Flows.<Object>failed(unpreparable).subscribe(subscriber);
				return;
			}
			MessagingRoute.Operation placed = prepared.placed();
			if (prepared.operation().getReturnValue() != null
					&& prepared.operation().getReturnValue().getDelivery() == Delivery.BROADCAST) {
				receive(prepared, operationName, subscriber);
				return;
			}
			CloudEvent request = prepared.request();
			long timeout = TimeUnit.SECONDS.toMillis(prepared.config().reply_timeout_seconds());
			try (CallSpan span = tracer().calling(spanNameOf(prepared.operation(), operationName),
					TraceCarrier.over(request.getExtensions().map()))) {
				span.attribute("rpc.system", "fennec.services")
						.attribute("rpc.method", operationName)
						.attribute("server.address", placed.channel())
						.attribute("fennec.flavor", prepared.route().protocol())
						.attribute(ClientOrigin.ATTRIBUTE, source);
			}
			if (placed.namesReplyChannel()) {
				// The session's own channel in this consumer's subtree, a
				// level below the answers to calls answered once.
				request.getExtensions().put(CloudEvents.EXTENSION_REPLY_TO,
						prepared.route().sessionReplyChannel(placed, prepared.consumer(), request.getEventId()));
			}
			CloudEventCodec.Message call = new CloudEventCodec.Message(request, prepared.document());
			linkLater(prepared).whenComplete((use, unreachable) -> {
				Flow.Publisher<CloudEventCodec.Message> answers = unreachable != null
						? Flows.failed(unwrapped(unreachable))
						: session(use, prepared, call, timeout);
				Flow.Publisher<Object> values = Flows.map(answers, answer -> {
					try {
						return valueOf(answer, prepared, operationName, false);
					} catch (RuntimeException alreadyTelling) {
						throw alreadyTelling;
					} catch (Exception unreadable) {
						throw failed(unreadable, operationName, prepared);
					}
				});
				Flows.mapFailure(values, failure -> failed(unwrapped(failure), operationName, prepared))
						.subscribe(subscriber);
			});
		};
	}

	/** The session of one stream, with its share of the connection's window for as long as it lasts. */
	private Flow.Publisher<CloudEventCodec.Message> session(SharedLinks.Use<MessagingLink> use, Prepared prepared,
			CloudEventCodec.Message call, long timeout) {
		MessagingRoute.Operation placed = prepared.placed();
		// AMQP has a window per subscription: a stream nobody reads holds
		// back only itself there.
		StreamWindow.Share share = streams.share(use.link(),
				MessagingFlavors.isAmqp(prepared.route().flavor()) ? 0 : prepared.config().stream_window());
		return Flows.whenEachOver(use.link().openSession(placed.channel(), call, placed.qos(),
				prepared.route().sessionChannelPrefix(placed), share.size(), timeout), () -> {
					share.close();
					use.close();
				});
	}

	/**
	 * A stream every receiver shares (#252): nothing is sent, the channel
	 * of the operation is subscribed to through a buffer of this node,
	 * whose policy is the contract's — what this receiver may lose.
	 */
	private void receive(Prepared prepared, String operationName, Flow.Subscriber<? super Object> subscriber) {
		MessagingRoute.Operation placed = prepared.placed();
		ServiceOperation operation = prepared.operation();
		String channel = placed.channel();
		String describe = "the broadcast of " + operationName + " on " + channel;
		MessagingLink.Buffer buffer = new MessagingLink.Buffer(prepared.config().broadcast_buffer(),
				operation.getReturnValue().getOverflow().getName());
		BroadcastReceiver receiver = new BroadcastReceiver(subscriber, message -> {
			if (message.data() == null) {
				throw new DdsrException("a value of " + describe + " carried no document");
			}
			XmiBundle bundle = XmiCodec.readBundle(new ByteArrayInputStream(message.data()), resourceSets,
					message.attributes().getDatacontenttype(), prepared.config().max_body_bytes());
			for (EObject root : bundle.roots()) {
				if (root instanceof ServiceInvocationResult result) {
					if (result.getDiagnostic() != null) {
						throw failureOf(operation, result.getDiagnostic(), operationName);
					}
					return Invocations.asDeclared(Invocations.valueOf(result), operation.getReturnValue());
				}
			}
			throw new DdsrException("a value of " + describe + " carried no result");
		}, describe);
		linkLater(prepared).whenComplete((use, unreachable) -> receiver.start(opening -> {
			if (unreachable != null) {
				throw failed(unwrapped(unreachable), operationName, prepared);
			}
			try {
				AutoCloseable subscribed = use.link().subscribe(channel, placed.qos(), buffer,
						(topic, message) -> opening.received(message), opening::interrupted);
				return () -> {
					try {
						subscribed.close();
					} finally {
						use.close();
					}
				};
			} catch (RuntimeException refused) {
				use.close();
				throw refused;
			}
		}));
	}

	/** What a failure on the way is to the caller — the same words {@link #invoke} throws. */
	private DdsrException failed(Throwable failure, String operationName, Prepared prepared) {
		if (failure instanceof DdsrException alreadyOurs) {
			return alreadyOurs;
		}
		if (failure instanceof NotSentException) {
			return DdsrException.notSent("calling " + operationName + " over " + prepared.route().protocol()
					+ " failed: " + failure.getMessage(), failure);
		}
		if (failure instanceof TimeoutException) {
			return DdsrException.unanswered("no answer to " + operationName + " on "
					+ prepared.placed().channel() + " within " + prepared.config().reply_timeout_seconds() + "s",
					failure, false);
		}
		return DdsrException.unanswered("calling " + operationName + " over " + prepared.route().protocol()
				+ " failed: " + failure.getMessage(), failure, false);
	}

	private static Throwable unwrapped(Throwable failure) {
		Throwable current = failure;
		while ((current instanceof CompletionException || current instanceof ExecutionException) && current.getCause() != null) {
			current = current.getCause();
		}
		return current;
	}

	/**
	 * A call on its way.
	 *
	 * @param answer the answer; what completes it may be a thread of the
	 *               connection, so nothing slow follows it directly
	 * @param left   whether the call was handed to the connection
	 */
	private record Asked(CompletableFuture<CloudEventCodec.Message> answer, AtomicBoolean left) {

		/** Why there is no answer: a call that ran out of time before it was sent was not sent. */
		Throwable why(Throwable failure) {
			return failure instanceof TimeoutException && left.compareAndSet(false, true)
					? new NotSentException("its reply channel was not subscribed in time")
					: failure;
		}
	}

	/** Sends a call; the time runs for everything together. */
	private Asked ask(MessagingLink link, Prepared prepared, CloudEventCodec.Message call, long timeout) {
		MessagingRoute.Operation placed = prepared.placed();
		if (!placed.namesReplyChannel()) {
			// A little longer than the connection waits itself, so that its
			// timeout, which names the reason, is the one that is reported.
			return new Asked(link.requestLater(placed.channel(), call, placed.qos(), timeout).toCompletableFuture()
					.orTimeout(timeout + 1_000, TimeUnit.MILLISECONDS), new AtomicBoolean(true));
		}
		String id = prepared.request().getEventId();
		Asked asked = new Asked(new CompletableFuture<>(), new AtomicBoolean());
		CompletableFuture<CloudEventCodec.Message> answer = asked.answer();
		inboxFor(link, prepared.route().replySubtree(placed, prepared.consumer()),
				prepared.route().replyFilter(placed, prepared.consumer()), placed.qos())
						.whenComplete((inbox, unsubscribable) -> {
							if (unsubscribable != null) {
								answer.completeExceptionally(unwrapped(unsubscribable));
								return;
							}
							if (answer.isDone() || !asked.left().compareAndSet(false, true)) {
								return;
							}
							inbox.expect(id, answer);
							// The subscription stays: it is this consumer's inbox,
							// not this call's. What goes is the expectation.
							answer.whenComplete((arrived, failure) -> inbox.forget(id));
							link.publishLater(placed.channel(), call, placed.qos()).whenComplete((sent, unsent) -> {
								if (unsent != null) {
									// A request the broker did not take has no
									// answer to wait for.
									answer.completeExceptionally(unwrapped(unsent));
								}
							});
						});
		answer.orTimeout(timeout, TimeUnit.MILLISECONDS);
		return asked;
	}

	/**
	 * The link to the broker this service announces, told when it is
	 * connected — {@link #linkFor} without the waiting.
	 */
	private CompletionStage<SharedLinks.Use<MessagingLink>> linkLater(Prepared prepared) {
		SharedLinks.Use<MessagingLink> use;
		try {
			use = take(prepared);
		} catch (RuntimeException unreachable) {
			return CompletableFuture.failedFuture(unreachable);
		}
		long timeout = prepared.config().connect_timeout_seconds();
		return use.link().whenConnected(timeout, TimeUnit.SECONDS).handleAsync((ready, failure) -> {
			if (failure == null) {
				return use;
			}
			neverThere(use);
			throw DdsrException.notSent("cannot reach the broker at " + LinkSettings.address(prepared.route().broker()) + " within "
					+ timeout + "s" + hint(prepared), null);
		}, ASIDE);
	}

	/** The link to the broker this service announces, connected or not yet; the caller gives it back. */
	private SharedLinks.Use<MessagingLink> take(Prepared prepared) {
		MessagingRoute route = prepared.route();
		if (route.broker() == null) {
			throw new DdsrException("the " + route.protocol()
					+ " flavor of this service announces no broker to call it on");
		}
		try {
			return links.take(prepared.setup(), linkKey(route), () -> open(route, prepared.config()));
		} catch (RuntimeException unreachable) {
			throw DdsrException.notSent("cannot reach the broker at " + LinkSettings.address(route.broker()) + ": "
					+ unreachable.getMessage(), unreachable);
		}
	}

	/**
	 * Gives back a link that did not connect in time. One whose broker was
	 * never there is taken away again, because an announcement naming a
	 * dead address must not leave a connection attempt behind for every
	 * such address a registry ever listed — but not from under another
	 * call that still waits for it.
	 */
	private void neverThere(SharedLinks.Use<MessagingLink> use) {
		if (use.link().hasBeenConnected()) {
			use.close();
		} else {
			use.abandon();
		}
	}

	private static String linkKey(MessagingRoute route) {
		return route.broker() + " " + (route.exchange() == null ? "" : route.exchange());
	}

	private MessagingLink open(MessagingRoute route, Config config) {
		String id = UUID.randomUUID().toString().substring(0, 8);
		boolean known = config.username().isBlank() || showsCredentials(route.broker(), config);
		if (!known && withoutCredentials.add(LinkSettings.address(route.broker()))) {
			LOG.warning("[DDSR-MSG] " + LinkSettings.address(route.broker()) + " gets no user name and password: it is"
					+ " not among this node's own brokers. credentials.brokers of " + PID + " names those that do");
		}
		MessagingLink link = opening.open(context,
				new LinkSettings(LINK_NAME + id, route.broker(), "ddsr-consumer-" + id,
						config.tls_keystore(), config._tls_keystore_password(),
						config.tls_truststore(), config._tls_truststore_password())
						.onExchange(route.exchange()).as(known ? config.username() : "", known ? config._password() : "")
						.carrying(config.max_body_bytes()).speaking(config.mqtt_version())
				.reconnecting(new Reconnect(config.reconnect_max_attempts(), config.reconnect_max_delay_seconds())));
		// Gave up on its broker (#297): one dead link is not a dead invoker
		// — it calls many brokers, one link each. The link goes, so the
		// next call to that broker opens a new one and tries again, and a
		// call meanwhile fails as one to an unreachable broker does.
		link.onGivenUp(cause -> {
			if (links.remove(link)) {
				LOG.warning("[DDSR-MSG] the link to " + LinkSettings.address(route.broker()) + " gave up (" + cause
						+ "); the next call opens a new one");
				closeOf(link);
			}
		});
		return link;
	}

	/**
	 * Whether a broker gets the user name and the password: one the
	 * configuration names, or — when it names none — one this node already
	 * has a connection of its own to, for its events or for what it serves.
	 */
	private boolean showsCredentials(String broker, Config config) {
		CredentialBrokers named = new CredentialBrokers(Arrays.asList(config.credentials_brokers()));
		return (named.isEmpty() ? new CredentialBrokers(ownBrokers()) : named).contains(broker);
	}

	/** The brokers this node connects to because its own configuration says so. */
	private List<String> ownBrokers() {
		List<String> own = new ArrayList<>();
		try {
			for (ServiceReference<LinkState> reference : context.getServiceReferences(LinkState.class, null)) {
				LinkState state = context.getService(reference);
				if (state != null) {
					LinkDTO link = state.link();
					context.ungetService(reference);
					// Never one of this invoker's: those go where flavors say.
					if (link.name != null && !link.name.startsWith(LINK_NAME)) {
						own.add(link.url);
					}
				}
			}
		} catch (InvalidSyntaxException impossible) {
			throw new IllegalStateException(impossible);
		}
		return own;
	}

	/**
	 * What to call this call in a trace: the contract and the operation,
	 * so a reader can group by it. The subject on the envelope is the
	 * operation alone, because that is what the wire has always said and
	 * renaming it would be a wire change for a trace's sake.
	 */
	private static String spanNameOf(ServiceOperation operation, String operationName) {
		if (operation.eContainer() instanceof ServiceInterface contract && contract.getName() != null) {
			return contract.getName() + "/" + operation.getName();
		}
		return operationName;
	}

	/**
	 * The inbox for one reply subtree, subscribed once.
	 *
	 * <p>Once rather than per call, because the subtree is this
	 * consumer's and the correlation in the envelope is what tells the
	 * calls apart. Several calls in flight then cost several entries in
	 * a map instead of several subscribe/unsubscribe round trips.
	 */
	private CompletableFuture<ReplyInbox> inboxFor(MessagingLink link, String subtree, String filter, int qos) {
		// Per link, because the subscription is the link's: on another
		// broker, or on the link that follows this one, it is another.
		InboxKey key = new InboxKey(link, subtree);
		CompletableFuture<ReplyInbox> made = new CompletableFuture<>();
		synchronized (inboxes) {
			CompletableFuture<ReplyInbox> there = inboxes.putIfAbsent(key, made);
			if (there != null) {
				return there;
			}
		}
		// A round trip to the broker, which only the calls that need this
		// inbox wait for.
		ASIDE.execute(() -> {
			ReplyInbox fresh = new ReplyInbox(subtree, filter);
			AtomicReference<AutoCloseable> subscription = new AtomicReference<>();
			try {
				// In place when this returns, because the link is connected
				// — and restored by the link after every loss, so the inbox
				// outlives the connection it was opened on.
				subscription.set(link.subscribe(filter, qos, (topic, received) -> fresh.deliver(received),
						new MessagingLink.Watcher() {

							@Override
							public void lost(Throwable why) {
								// The next call subscribes again.
								forget(key, made);
								fresh.fail(new IllegalStateException("the broker stopped the answers on " + filter
										+ ": " + why.getMessage(), why));
								closeQuietly(subscription.get());
							}

							@Override
							public void restored() {
								// not this inbox any more
							}
						}));
			} catch (RuntimeException unsubscribable) {
				forget(key, made);
				made.completeExceptionally(DdsrException.notSent("could not listen for answers on " + filter
						+ ": " + unsubscribable.getMessage(), unsubscribable));
				return;
			}
			LOG.info("[DDSR-MSG] listening for answers on " + filter);
			made.complete(fresh);
		});
		return made;
	}

	private void forget(InboxKey key, CompletableFuture<ReplyInbox> inbox) {
		synchronized (inboxes) {
			inboxes.remove(key, inbox);
		}
	}

	private static void closeQuietly(AutoCloseable subscription) {
		if (subscription != null) {
			try {
				subscription.close();
			} catch (Exception alreadyClosed) {
				// closing is all that was wanted
			}
		}
	}

	/**
	 * What a failing answer is to the caller.
	 *
	 * <p>A messaging broker has no status to bind an error to, and needs
	 * none: the answer carries the Diagnostic, and its code is the
	 * declared error it is ({@link DeclaredErrors}). Without a declared
	 * error of that code it is a failure nobody announced.
	 */
	static DdsrException failureOf(ServiceOperation operation, Diagnostic diagnostic, String operationName) {
		Optional<ServiceException> declared = DeclaredErrors.byCode(operation, diagnostic.getCode());
		if (declared.isPresent()) {
			return new DdsrServiceException(diagnostic.getMessage() == null
					? declared.get().getName() : diagnostic.getMessage(), declared.get(), diagnostic);
		}
		return new DdsrException(operationName + " failed: " + diagnostic.getMessage());
	}

	/**
	 * What the answer says, or why there is none.
	 *
	 * @param single whether it is the one answer to a call, which names the
	 *               call. The values of a stream name their session, and the
	 *               messaging library sorted them by it.
	 */
	private Object valueOf(CloudEventCodec.Message message, Prepared prepared, String operationName, boolean single)
			throws Exception {
		CloudEvent request = prepared.request();
		ServiceOperation operation = prepared.operation();
		if (!CloudEvents.TYPE_INVOKE_REPLY.equals(message.attributes().getType())) {
			throw new DdsrException("the answer to " + operationName + " is a '" + message.attributes().getType()
					+ "' and not an answer");
		}
		if (message.data() == null) {
			throw new DdsrException("the answer to " + operationName + " carried no document");
		}
		String correlation = MessagingRoute.correlationOf(message.attributes());
		if (single && correlation != null && !correlation.equals(request.getEventId())) {
			// Matched by the inbox or by the protocol, so this should not
			// happen — which is exactly why it is worth saying when it does.
			LOG.warning("[DDSR-MSG] the answer to " + request.getEventId() + " says it correlates with "
					+ correlation);
		}
		XmiBundle bundle;
		try {
			bundle = XmiCodec.readBundle(new ByteArrayInputStream(message.data()), resourceSets,
					message.attributes().getDatacontenttype(), prepared.config().max_body_bytes());
		} catch (XmiCodecException unreadable) {
			// It did answer: no reason to bind away from it (#468).
			throw DdsrException.unreadableAnswer(operationName, unreadable);
		}
		for (EObject root : bundle.roots()) {
			if (root instanceof ServiceInvocationResult result) {
				if (result.getDiagnostic() != null) {
					throw failureOf(operation, result.getDiagnostic(), operationName);
				}
				return Invocations.asDeclared(Invocations.valueOf(result), operation.getReturnValue());
			}
		}
		throw new DdsrException("the answer to " + operationName + " carried no result");
	}

	/**
	 * The link to the broker this service announces, connected.
	 *
	 * <p>Waited for with the connect timeout, not the reply timeout: the
	 * first call pays for creating the link and connecting it, and that
	 * may take longer than an answer may (#286).
	 *
	 * <p>Opened by the first call and kept: the link reconnects on its
	 * own, so a broker that is away for a moment costs the calls made
	 * meanwhile and nothing after.
	 */
	private SharedLinks.Use<MessagingLink> linkFor(Prepared prepared) {
		SharedLinks.Use<MessagingLink> use = take(prepared);
		String url = LinkSettings.address(prepared.route().broker());
		long timeout = prepared.config().connect_timeout_seconds();
		// Waited for outside the lock: the link is a Gecko instance that SCR
		// activates on the thread delivering configuration events, and a
		// call made on that thread (a component opening a stream in its
		// activate) asks for the lock too. Held while waiting, the two wait
		// on each other until the connect timeout - every time.
		try {
			if (use.link().awaitConnected(timeout, TimeUnit.SECONDS)) {
				return use;
			}
		} catch (InterruptedException interrupted) {
			use.close();
			Thread.currentThread().interrupt();
			throw DdsrException.transport("connecting to the broker at " + url + " was interrupted",
					interrupted);
		}
		neverThere(use);
		throw DdsrException.notSent("cannot reach the broker at " + url + " within " + timeout + "s"
				+ hint(prepared), null);
	}

	/** Why a broker may have turned this node away: it was shown no user name. */
	private String hint(Prepared prepared) {
		String address = LinkSettings.address(prepared.route().broker());
		return withoutCredentials.contains(address)
				? "; it was shown no user name and password, as it is not in credentials.brokers of " + PID : "";
	}

	private byte[] write(List<EObject> roots, String contentType) throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		XmiCodec.write(out, resourceSets, contentType, roots);
		return out.toByteArray();
	}
}
