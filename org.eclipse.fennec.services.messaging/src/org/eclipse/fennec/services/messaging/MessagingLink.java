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

package org.eclipse.fennec.services.messaging;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.Hashtable;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Flow;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.cloudevents.CloudEventCodec;
import org.gecko.messaging.api.Message;
import org.gecko.messaging.api.MessageContext;
import org.gecko.messaging.api.MessageContextBuilder;
import org.gecko.messaging.api.MessagePublisher;
import org.gecko.messaging.api.MessageSubscription;
import org.gecko.messaging.api.MessagingConstants;
import org.gecko.messaging.api.replyto.MessagingSession;
import org.gecko.messaging.api.replyto.ReplyToPublisher;
import org.gecko.messaging.api.replyto.ReplyToSessionHandler;
import org.gecko.messaging.api.util.Flows;
import org.gecko.messaging.api.replyto.ReplyToSubscriptionConstants;
import org.gecko.messaging.api.replyto.SessionEndedException;
import org.eclipse.fennec.services.runtime.LinkDTO;
import org.eclipse.fennec.services.runtime.LinkState;
import org.gecko.messaging.api.runtime.ConnectionEvent;
import org.gecko.messaging.api.runtime.ConnectionListener;
import org.gecko.messaging.api.runtime.ConnectionState;
import org.gecko.messaging.api.runtime.MessageServiceRuntime;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.util.promise.Promise;
import org.osgi.util.pushstream.PushStream;
import org.osgi.util.tracker.ServiceTracker;

/**
 * One connection to one messaging broker.
 *
 * <p>Behind it is a Gecko Messaging instance. The link writes that
 * instance's factory configuration from what its owner knows, selects
 * the instance's services by name and deletes the configuration when it
 * is closed. The instance owns the connection: it reconnects with a
 * backoff of its own and restores every subscription before it says it
 * is connected again — which is what the client library used here before
 * was never reliable at.
 *
 * <p><b>Nothing here waits for the instance to appear.</b> An instance
 * is a component that Declarative Services activates on the thread that
 * delivers configuration events, and a link is usually opened on that
 * very thread — by a component being activated with its own
 * configuration. Waiting there would wait for itself. So
 * {@link #open} returns at once, {@link #subscribe} is a wish that comes
 * true when the instance does, and {@link #onConnected} is how an owner
 * learns that it has. {@link #awaitConnected} is for callers on a thread
 * of their own.
 *
 * <p>What travels is a CloudEvent, and the instance writes it. The link
 * is handed an envelope — the CloudEvents model — and the payload
 * beside it, and the instance, running in structured mode, puts both on
 * the wire as one JSON document and reads them back from one. The
 * owner decides what the event says; how an event looks on a wire is
 * the messaging project's, the same on every protocol it binds.
 *
 * <p><b>A link can give up (#297).</b> The instance stops trying after a
 * number of failed attempts in a row ({@link LinkSettings.Reconnect}) and
 * ends every subscription. The link says so once, SEVERE, and tells its
 * owner through {@link #onGivenUp}; from then on it is dead — it never
 * connects again — and the owner withdraws what it served over it, or
 * opens a new one.
 */
public final class MessagingLink implements AutoCloseable {

	private static final Logger LOG = Logger.getLogger(MessagingLink.class.getName());

	/** What a subscription hands its messages to. */
	public interface Receiver {

		/**
		 * @param topic   the topic the message was published to — the
		 *                concrete one, also under a wildcard filter
		 * @param message the envelope and the payload it carried
		 */
		void received(String topic, CloudEventCodec.Message message);
	}

	/** What a subscription that answers hands its requests to. */
	public interface RequestReceiver {

		/**
		 * @param topic   the topic the request was published to
		 * @param request the envelope and the payload it carried
		 * @param reply   where the answer goes — the address the request
		 *                itself named, with its correlation
		 */
		void received(String topic, CloudEventCodec.Message request, Reply reply);
	}

	/** The way back to whoever sent a request. */
	public interface Reply {

		/**
		 * Answer. Never waits: whoever answers may be on the thread that
		 * delivers the requests after this one.
		 *
		 * @return completes when the broker has the answer; fails with a
		 *         {@link NoReplyAddressException} when the request named no
		 *         reply address, with a {@link NotSentException} when it is
		 *         certain that the answer was not sent, and otherwise with
		 *         why it could not be handed over
		 */
		CompletionStage<Void> send(CloudEventCodec.Message answer);

	}

	/** The message certainly did not leave this node. */
	public static final class NotSentException extends IllegalStateException {

		private static final long serialVersionUID = 1L;

		public NotSentException(String message) {
			super(message);
		}
	}

	/** A request that does not say where its answer goes. */
	public static final class NoReplyAddressException extends IllegalStateException {

		private static final long serialVersionUID = 1L;

		public NoReplyAddressException(String message) {
			super(message);
		}
	}

	/**
	 * Told what becomes of a subscription the link keeps. A broker may
	 * refuse to restore one - its access rules changed - while the
	 * connection stands; the link tries again with every connect and from
	 * time to time.
	 */
	public interface Watcher {

		/** The subscription is gone; nothing arrives until {@link #restored}. */
		void lost(Throwable why);

		/** The subscription is in place again. */
		void restored();
	}

	/** How long a message may wait for the broker, and the broker's confirmation take. */
	private static final long HAND_OVER_MILLIS = 30_000;

	/** How often a subscription the broker refused is tried again. */
	private static final long RETRY_MILLIS = 30_000;

	/** On the configuration of an instance: the framework run it belongs to. */
	static final String FRAMEWORK_PROPERTY = "fennec.framework";

	/**
	 * Runs what follows an answer, a confirmation or an end, for the thread
	 * of the library that brings it: it brings those of everybody else too.
	 */
	private static final Executor ASIDE = task -> Thread.ofVirtual().name("fennec-messaging-aside").start(task);

	private final BundleContext context;

	private final LinkSettings settings;

	private final Outbox outbox = new Outbox(ASIDE, HAND_OVER_MILLIS);

	private final AtomicBoolean retrying = new AtomicBoolean();

	/** {@link #RETRY_MILLIS}, less in a test. */
	volatile long retryMillis = RETRY_MILLIS;

	private final String filter;

	private final Object lock = new Object();

	/** What the owner wants subscribed, whether or not it is yet. */
	private final List<Subscribed> wanted = new CopyOnWriteArrayList<>();

	private final List<Consumer<Boolean>> listeners = new CopyOnWriteArrayList<>();

	/** Told when the instance gives up on its broker (#297). */
	private final List<Consumer<Throwable>> givenUpListeners = new CopyOnWriteArrayList<>();

	/**
	 * Listeners run here, not on the instance's event thread: the
	 * instance asks its listeners not to block, and what an owner does
	 * on a connect — subscribe, announce, read a snapshot — does.
	 */
	private final ExecutorService callbacks;

	private Configuration configuration;

	private ServiceRegistration<ConnectionListener> listenerRegistration;

	private ServiceTracker<MessageServiceRuntime, Instance> tracker;

	private volatile Instance instance;

	private boolean connected;

	private boolean everConnected;

	private volatile boolean closed;

	/**
	 * What was handed to the broker last. A broker that refuses a message
	 * as too large often does not say so - it drops the connection
	 * (Moquette does, above 8092 bytes by default), and without this the
	 * loss of the connection names no cause at all.
	 */
	private final AtomicReference<Published> lastPublished = new AtomicReference<>();

	/** How soon after a publish a lost connection is laid at its door. */
	private static final long SUSPECT_WITHIN_NANOS = TimeUnit.SECONDS.toNanos(5);

	private record Published(String topic, int bytes, long atNanos) {
	}

	/** The instance gave up on its broker; why. Final: it never connects again. */
	private Throwable givenUp;

	/** This link as the runtime services list it (#297). */
	private ServiceRegistration<LinkState> stateRegistration;

	private MessagingLink(BundleContext context, LinkSettings settings) {
		this.context = context;
		this.settings = settings;
		this.filter = "(" + MessagingConstants.MESSAGING_NAME_PROPERTY + "=" + settings.name() + ")";
		this.callbacks = Executors.newSingleThreadExecutor(task -> {
			Thread thread = new Thread(task, "fennec-messaging-" + settings.name());
			thread.setDaemon(true);
			return thread;
		});
	}

	/**
	 * Open a link. Returns at once; the connection follows.
	 *
	 * @throws IllegalStateException    without Configuration Admin, or
	 *                                  when the configuration cannot be
	 *                                  written
	 * @throws IllegalArgumentException for a URL no binding speaks to
	 */
	public static MessagingLink open(BundleContext context, LinkSettings settings) {
		String factoryPid = settings.factoryPid();
		MessagingLink link = new MessagingLink(context, settings);
		link.start(factoryPid);
		return link;
	}

	private void start(String factoryPid) {
		// Listening before the instance exists: it tells a listener the
		// state it is in when it finds it, so nothing is missed.
		Hashtable<String, Object> target = new Hashtable<>();
		target.put(MessagingConstants.MESSAGING_TARGET_PROPERTY, filter);
		listenerRegistration = context.registerService(ConnectionListener.class, this::connectionChanged,
				target);
		try {
			tracker = new ServiceTracker<>(context,
					context.createFilter("(&(objectClass=" + MessageServiceRuntime.class.getName() + ")"
							+ filter + ")"),
					null) {

				@Override
				public Instance addingService(ServiceReference<MessageServiceRuntime> reference) {
					return bind();
				}

				@Override
				public void removedService(ServiceReference<MessageServiceRuntime> reference,
						Instance gone) {
					unbind(gone);
				}
			};
		} catch (InvalidSyntaxException unnameable) {
			listenerRegistration.unregister();
			throw new IllegalArgumentException("'" + settings.name() + "' cannot name a messaging instance",
					unnameable);
		}
		tracker.open();
		// Listed by the runtime services while it is open (#297).
		stateRegistration = context.registerService(LinkState.class, this::link, stateProperties());

		ServiceReference<ConfigurationAdmin> admin = context.getServiceReference(ConfigurationAdmin.class);
		if (admin == null) {
			close();
			throw new IllegalStateException("a messaging link needs Configuration Admin, and there is none");
		}
		try {
			ConfigurationAdmin configurations = context.getService(admin);
			Hashtable<String, Object> instanceConfiguration = settings.configuration();
			String framework = context.getProperty(Constants.FRAMEWORK_UUID);
			if (framework != null) {
				clearLeftovers(configurations, framework);
				instanceConfiguration.put(FRAMEWORK_PROPERTY, framework);
			}
			configuration = configurations.getFactoryConfiguration(factoryPid, settings.name(), "?");
			configuration.update(instanceConfiguration);
		} catch (IOException | InvalidSyntaxException | RuntimeException unwritable) {
			close();
			throw new IllegalStateException("could not configure the messaging instance for " + settings,
					unwritable);
		} finally {
			context.ungetService(admin);
		}
	}

	/**
	 * Deletes the instances of an earlier run. A configuration outlives a
	 * framework that was killed, and with it the connection of a link nobody
	 * has any more.
	 */
	private static void clearLeftovers(ConfigurationAdmin configurations, String framework)
			throws IOException, InvalidSyntaxException {
		Configuration[] marked = configurations.listConfigurations("(&(" + FRAMEWORK_PROPERTY + "=*)(!("
				+ FRAMEWORK_PROPERTY + "=" + framework + ")))");
		if (marked == null) {
			return;
		}
		for (Configuration left : marked) {
			try {
				left.delete();
			} catch (IllegalStateException alreadyGone) {
				// another link was faster
			}
		}
	}

	/**
	 * Subscribe to a topic filter.
	 *
	 * <p>With the link connected, the subscription is in place on the
	 * broker when this returns. Without, it is made with the next
	 * connect. Either way it survives every connection loss after that.
	 *
	 * @return closing it ends the subscription. Idempotent.
	 * @throws IllegalStateException when the broker refuses it
	 */
	public AutoCloseable subscribe(String topicFilter, int qos, Receiver receiver) {
		return subscribe(topicFilter, qos, receiver, null);
	}

	/** The same, with somebody told when the broker takes the subscription away. */
	public AutoCloseable subscribe(String topicFilter, int qos, Receiver receiver, Watcher watcher) {
		Subscribed subscribed = new Subscribed(topicFilter, qos, (instance, message) -> {
			CloudEventCodec.Message carried = Envelopes.fromMessage(message);
			if (carried != null) {
				receiver.received(message.getContext().getChannel(), carried);
			}
		});
		subscribed.watcher = watcher;
		return want(subscribed);
	}

	/**
	 * The buffer a subscription holds what it has not handed on yet in,
	 * and what happens when it is full: the Gecko Messaging
	 * per-subscription buffer ({@code bufferSize}, {@code queuePolicy}).
	 *
	 * @param size   the messages it holds at most; zero or less for the
	 *               instance's own size
	 * @param policy {@code BLOCK}, {@code DISCARD_OLDEST} or {@code FAIL}
	 */
	public record Buffer(int size, String policy) {
	}

	/**
	 * Subscribe to a topic filter through a buffer of its own (#252): what
	 * the receiver has not taken yet waits there, and when it is full the
	 * policy decides — wait, drop the oldest, or end the subscription.
	 * The receiver may hold up delivery as long as it likes; that is what
	 * fills the buffer.
	 *
	 * <p>A subscription that ends on its own — {@code FAIL} on a full
	 * buffer, a refusal of the broker — is not made again: {@code ended} is
	 * told why, once. It is also told when the link is closed or gives up,
	 * so whoever receives always learns of an end it did not ask for.
	 *
	 * @return closing it ends the subscription. Idempotent.
	 * @throws IllegalStateException when the broker refuses it
	 */
	public AutoCloseable subscribe(String topicFilter, int qos, Buffer buffer, Receiver receiver,
			Consumer<Throwable> ended) {
		Subscribed subscribed = new Subscribed(topicFilter, qos, (instance, message) -> {
			CloudEventCodec.Message carried = Envelopes.fromMessage(message);
			if (carried != null) {
				receiver.received(message.getContext().getChannel(), carried);
			}
		});
		subscribed.buffer = buffer;
		subscribed.onEnded = failure -> {
			wanted.remove(subscribed);
			ASIDE.execute(() -> ended.accept(failure));
		};
		return want(subscribed);
	}

	/**
	 * Subscribe to requests: messages that say where their answer goes.
	 *
	 * <p>The receiver is handed a way back that already knows the reply
	 * address and the correlation, wherever the request carried them —
	 * in properties of the protocol where it has them, in the envelope
	 * where it has not. That difference ends here.
	 *
	 * @return closing it ends the subscription. Idempotent.
	 * @throws IllegalStateException when the broker refuses it
	 */
	public AutoCloseable serve(String topicFilter, int qos, RequestReceiver receiver) {
		return serve(topicFilter, qos, receiver, null);
	}

	/** The same, with somebody told when the broker takes the subscription away. */
	public AutoCloseable serve(String topicFilter, int qos, RequestReceiver receiver, Watcher watcher) {
		Subscribed subscribed = new Subscribed(topicFilter, qos, (instance, message) -> {
			CloudEventCodec.Message carried = Envelopes.fromMessage(message);
			if (carried == null) {
				return;
			}
			MessageContext request = message.getContext();
			receiver.received(request.getChannel(), carried, answer -> {
				String reply = request.getReplyToChannel();
				if (reply == null) {
					return CompletableFuture.failedFuture(new NoReplyAddressException(
							"the request on " + request.getChannel() + " named no reply address"));
				}
				// The correlation the requester waits for: the one its
				// request carried, when it carried one. A requester that
				// correlates by the request's own id sent none, and then
				// the answer's envelope — which names that id — says it.
				return handOver(instance, reply, answer, qos, request.getCorrelationId());
			});
		});
		subscribed.watcher = watcher;
		return want(subscribed);
	}

	/**
	 * Publish a request and be told its answer.
	 *
	 * <p>For a call whose flavor names no place for answers. The
	 * instance subscribes a reply channel of its own before the request
	 * goes out, names it in the request and takes the one answer that
	 * correlates — by the id of the request's envelope, which is what
	 * this project correlates by on every wire.
	 *
	 * @return completes with the answer, never on a thread of the
	 *         messaging instance; fails with a {@link TimeoutException}
	 *         when no answer came in time, with a {@link NotSentException}
	 *         when the request certainly was not sent, and with an
	 *         {@link UnsupportedOperationException} when the instance offers
	 *         no request and reply
	 */
	public CompletionStage<CloudEventCodec.Message> requestLater(String topic, CloudEventCodec.Message message,
			int qos, long timeoutMillis) {
		Instance current = instance;
		if (current == null || !isConnected()) {
			return CompletableFuture
					.failedFuture(new NotSentException("no connection to " + settings.address() + " yet"));
		}
		if (current.requests == null) {
			return CompletableFuture.failedFuture(new UnsupportedOperationException(
					"the connection to " + settings.address() + " offers no request and reply"));
		}
		try {
			MessageContextBuilder builder = current.builders.getService();
			Message request;
			try {
				builder.extensionEntry(MessagingConstants.EXTENSION_REPLY_TIMEOUT, timeoutMillis);
				request = Envelopes.toMessage(builder, topic, message, qos, message.attributes().getEventId());
			} finally {
				current.builders.ungetService(builder);
			}
			published(topic, message);
			return stageOf(current.requests.publishWithReply(request)).thenApplyAsync(answered -> {
				CloudEventCodec.Message answer = Envelopes.fromMessage(answered);
				if (answer == null) {
					throw new IllegalStateException("the answer on " + topic + " is no CloudEvent");
				}
				return answer;
			}, ASIDE);
		} catch (RuntimeException unsendable) {
			return CompletableFuture.failedFuture(unsendable);
		}
	}

	/**
	 * How a session's messages end with a reason of the application: the
	 * failure a {@link SessionReceiver}'s publisher ends with to send one
	 * last message - a Diagnostic, say - and end the session with the
	 * reason (org.gecko.messaging#32). The requester receives the message,
	 * then the session fails with the reason. Any other failure reaches
	 * the requester only as the library's fixed reason.
	 */
	public static final class SessionEnd extends RuntimeException {

		private static final long serialVersionUID = 1L;

		private final transient CloudEventCodec.Message last;

		private final String reason;

		/**
		 * @param last   the message the requester receives last
		 * @param reason short and without internals, e.g. a code
		 */
		public SessionEnd(CloudEventCodec.Message last, String reason) {
			super("the session ended: " + reason);
			this.last = last;
			this.reason = reason;
		}

		public CloudEventCodec.Message last() {
			return last;
		}

		public String reason() {
			return reason;
		}
	}

	/** What a session handler hands the call that opened a session to. */
	public interface SessionReceiver {

		/**
		 * @param channel the channel the session was opened on
		 * @param call    the envelope and payload of the request that
		 *                opened it
		 * @return the messages to send to the requester, asked for one at
		 *         a time; the session ends when they end, and they are
		 *         cancelled when the session ends first — the requester
		 *         closed it, or went silent for longer than its lease
		 */
		Flow.Publisher<CloudEventCodec.Message> opened(String channel, CloudEventCodec.Message call);
	}

	/**
	 * A request that opens a duplex session of the messaging library,
	 * and the messages the responder sends in it.
	 *
	 * <p>Nothing is published before the publisher has a subscriber. The
	 * session is opened then, and the subscriber is told once the
	 * responder accepted it. Its messages are taken as the subscriber
	 * asks. The publisher completes when the responder ends the session
	 * and fails when the session could not be opened, its lease expired
	 * or the responder failed. A subscriber that cancels closes the
	 * session, and the responder is told — that is how a stream the
	 * caller no longer wants stops at its source.
	 *
	 * <p>The session listens on the reply channel the call names
	 * ({@code replyto} in its envelope) — where the flavor names a reply
	 * tree, the consumer's subtree there, which a broker's ACL holds to
	 * the consumer as for any answer. A call that names none gets a
	 * channel the library generates.
	 *
	 * <p>The responder names the channel this side then writes to; the
	 * library accepts a generated one, and one below
	 * {@code sessionChannelPrefix} - where a provider of this project
	 * listens - for this session (org.gecko.messaging#36). Anything else
	 * ends the session before a message is sent there.
	 *
	 * @param sessionChannelPrefix where the responder's session channels
	 *                             lie, or null for generated ones only
	 * @param window               how many messages the responder may send
	 *                             ahead of what the subscriber took; zero or
	 *                             less for as many as the instance buffers
	 * @param timeoutMillis        how long the responder may take to accept
	 */
	public Flow.Publisher<CloudEventCodec.Message> openSession(String topic, CloudEventCodec.Message message,
			int qos, String sessionChannelPrefix, int window, long timeoutMillis) {
		return subscriber -> {
			Promise<MessagingSession> opening;
			try {
				Instance current = instance;
				if (current == null || !isConnected()) {
					throw new NotSentException("no connection to " + settings.address() + " yet");
				}
				if (current.requests == null) {
					throw new UnsupportedOperationException("the connection to " + settings.address()
							+ " offers no request and reply");
				}
				MessageContextBuilder builder = current.builders.getService();
				Message request;
				try {
					builder.extensionEntry(MessagingConstants.EXTENSION_REPLY_TIMEOUT, timeoutMillis);
					if (window > 0) {
						builder.extensionEntry(MessagingConstants.EXTENSION_SESSION_CREDIT, window);
					}
					if (sessionChannelPrefix != null) {
						// The responder's channel is the prefix, a "/" and an id.
						builder.extensionEntry(MessagingConstants.EXTENSION_SESSION_CHANNEL_ALLOWED,
								sessionChannelPrefix + "/");
					}
					request = Envelopes.toMessage(builder, topic, message, qos, message.attributes().getEventId());
				} finally {
					current.builders.ungetService(builder);
				}
				opening = current.requests.openSession(request);
			} catch (RuntimeException unopenable) {
				MessagingLink.<CloudEventCodec.Message>failed(unopenable).subscribe(subscriber);
				return;
			}
			// The subscriber is the application's: not on the thread that
			// brings the answers of all other calls.
			stageOf(opening).whenCompleteAsync((session, unopened) -> {
				if (unopened != null) {
					MessagingLink.<CloudEventCodec.Message>failed(unopened).subscribe(subscriber);
					return;
				}
				Flow.Publisher<CloudEventCodec.Message> received = Flows.toPublisher(
						session.receive().map(Envelopes::fromMessage).filter(answer -> answer != null));
				received.subscribe(new Flow.Subscriber<CloudEventCodec.Message>() {
					@Override
					public void onSubscribe(Flow.Subscription subscription) {
						subscriber.onSubscribe(new Flow.Subscription() {
							@Override
							public void request(long n) {
								subscription.request(n);
							}

							@Override
							public void cancel() {
								subscription.cancel();
								session.close();
							}
						});
					}

					@Override
					public void onNext(CloudEventCodec.Message answer) {
						subscriber.onNext(answer);
					}

					@Override
					public void onError(Throwable failure) {
						session.close();
						subscriber.onError(failure);
					}

					@Override
					public void onComplete() {
						subscriber.onComplete();
					}
				});
			}, ASIDE);
		};
	}

	/**
	 * Answer the sessions opened on a channel: what a stream a service
	 * returns travels in.
	 *
	 * <p>A handler of the messaging library's whiteboard, bound to this
	 * link's instance. Each session listens for the requester's messages
	 * on a channel below {@code sessionChannelPrefix}, so a broker's ACL
	 * can grant the requester that tree. The library accepts each
	 * session, keeps it alive
	 * with its lease, and sends what the receiver returns once the
	 * requester is ready. Whatever the receiver returns is asked for one
	 * message at a time, within the instance's send window.
	 *
	 * @return closing it stops answering, and ends the sessions open now.
	 *         Idempotent.
	 */
	public AutoCloseable serveSessions(String channel, String sessionChannelPrefix, int qos,
			SessionReceiver receiver) {
		Hashtable<String, Object> properties = new Hashtable<>();
		properties.put(ReplyToSubscriptionConstants.REPLY_TO_SUBSCRIPTION_CHANNEL_PROPERTY, channel);
		properties.put(ReplyToSubscriptionConstants.REPLY_TO_SUBSCRIPTION_SESSION_CHANNEL_PREFIX_PROPERTY,
				sessionChannelPrefix);
		properties.put(MessagingConstants.MESSAGING_TARGET_PROPERTY, filter);
		ReplyToSessionHandler handler = (openRequest, messages, responseBuilders) -> {
			// Nothing comes from the requester yet: a stream argument is not
			// carried (#248). Connected, as the library asks, and dropped.
			messages.forEach(ignored -> {
				// no stream arguments yet
			});
			CloudEventCodec.Message call = Envelopes.fromMessage(openRequest);
			String reply = openRequest.getContext().getReplyToChannel();
			String session = openRequest.getContext().getCorrelationId();
			if (call == null) {
				LOG.warning("[DDSR-MSG] a session on " + channel + " was opened with no CloudEvent; ended");
				return Flows.fromPublisher(MessagingLink.<Message>failed(
						new IllegalArgumentException("a session opened with no CloudEvent")));
			}
			// The application's end, in the library's words: its last message
			// and its reason travel, nothing else of the failure.
			Flow.Publisher<CloudEventCodec.Message> answers = endedAs(receiver.opened(channel, call),
					ended -> new SessionEndedException(ended.reason(),
							Envelopes.toMessage(responseBuilders.get(), reply, ended.last(), qos, session)));
			return Flows.fromPublisher(answers)
					.map(answer -> Envelopes.toMessage(responseBuilders.get(), reply, answer, qos, session));
		};
		ServiceRegistration<ReplyToSessionHandler> registration = context.registerService(ReplyToSessionHandler.class,
				handler, properties);
		AtomicBoolean closedOnce = new AtomicBoolean();
		return () -> {
			if (closedOnce.compareAndSet(false, true)) {
				try {
					registration.unregister();
				} catch (IllegalStateException alreadyGone) {
					// unregistered with the bundle
				}
			}
		};
	}

	/** The same publisher, a {@link SessionEnd} it fails with told as the library's end. */
	private static <T> Flow.Publisher<T> endedAs(Flow.Publisher<T> source,
			Function<SessionEnd, ? extends Throwable> told) {
		return subscriber -> source.subscribe(new Flow.Subscriber<T>() {
			@Override
			public void onSubscribe(Flow.Subscription subscription) {
				subscriber.onSubscribe(subscription);
			}

			@Override
			public void onNext(T element) {
				subscriber.onNext(element);
			}

			@Override
			public void onError(Throwable failure) {
				Throwable other = failure;
				if (failure instanceof SessionEnd ended) {
					try {
						other = told.apply(ended);
					} catch (RuntimeException unsayable) {
						LOG.log(Level.FINE, "[DDSR-MSG] the end of a session could not be written", unsayable);
					}
				}
				subscriber.onError(other);
			}

			@Override
			public void onComplete() {
				subscriber.onComplete();
			}
		});
	}

	/** A publisher that fails at once, for a stream that could not be started. */
	private static <T> Flow.Publisher<T> failed(Throwable failure) {
		return subscriber -> {
			subscriber.onSubscribe(new Flow.Subscription() {
				@Override
				public void request(long n) {
					// nothing will come
				}

				@Override
				public void cancel() {
					// nothing to stop
				}
			});
			subscriber.onError(failure);
		};
	}

	/**
	 * Publish without waiting: the stage completes when the broker has
	 * the message, and fails when the hand-over did — with a
	 * {@link NotSentException} when the message certainly was not sent.
	 * Messages wait for one another when the broker is slow to confirm.
	 */
	public CompletionStage<Void> publishLater(String topic, CloudEventCodec.Message message, int qos) {
		Instance current = instance;
		if (current == null || !isConnected()) {
			return CompletableFuture
					.failedFuture(new NotSentException("no connection to " + settings.address() + " yet"));
		}
		return handOver(current, topic, message, qos, null);
	}

	private CompletionStage<Void> handOver(Instance target, String topic, CloudEventCodec.Message message, int qos,
			String correlation) {
		return outbox.send(message.data() == null ? 0 : message.data().length, () -> {
			published(topic, message);
			return stageOf(target.publisher
					.publish(builder -> Envelopes.toMessage(builder, topic, message, qos, correlation)));
		});
	}

	/**
	 * Be told when the link is connected, once — at once when it is
	 * already. The way to wait for a connection without a thread: what
	 * {@link #awaitConnected} is for a caller that may block.
	 *
	 * @return completes when connected, fails with a
	 *         {@link TimeoutException} when that took too long
	 */
	public CompletionStage<Void> whenConnected(long timeout, TimeUnit unit) {
		CompletableFuture<Void> ready = new CompletableFuture<>();
		AutoCloseable telling = onConnected(again -> ready.complete(null));
		ready.orTimeout(timeout, unit).whenComplete((connected, failure) -> {
			try {
				telling.close();
			} catch (Exception ignored) {
				// Closing a listener registration does not fail.
			}
		});
		return ready;
	}

	/**
	 * A promise of the instance as a stage, failed with the promise's own
	 * failure. Completes on the library's thread: whatever may take time
	 * goes {@link #ASIDE}.
	 */
	private static <T> CompletableFuture<T> stageOf(Promise<T> promise) {
		CompletableFuture<T> stage = new CompletableFuture<>();
		if (promise.isDone()) {
			settle(promise, stage);
		} else {
			promise.onResolve(() -> settle(promise, stage));
		}
		return stage;
	}

	private static <T> void settle(Promise<T> promise, CompletableFuture<T> stage) {
		try {
			Throwable failure = promise.getFailure();
			if (failure != null) {
				stage.completeExceptionally(failure);
			} else {
				stage.complete(promise.getValue());
			}
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			stage.completeExceptionally(interrupted);
		} catch (InvocationTargetException unreadable) {
			stage.completeExceptionally(unreadable.getCause());
		}
	}

	private AutoCloseable want(Subscribed subscribed) {
		synchronized (lock) {
			if (closed) {
				throw new NotSentException("the connection to " + settings.address() + " is closed");
			}
			wanted.add(subscribed);
		}
		Instance current = instance;
		if (current != null) {
			try {
				subscribed.on(current);
			} catch (RuntimeException refused) {
				wanted.remove(subscribed);
				subscribed.off();
				throw refused;
			}
		}
		return () -> {
			wanted.remove(subscribed);
			subscribed.off();
		};
	}

	/** Makes the wishes true that the broker refused, or whose stream ended. */
	private void restore() {
		Instance current = instance;
		if (current == null) {
			return;
		}
		for (Subscribed subscribed : wanted) {
			try {
				subscribed.on(current);
			} catch (RuntimeException refused) {
				LOG.log(Level.FINE, "[DDSR-MSG] still no subscription to " + subscribed.topicFilter + " on "
						+ settings, refused);
				retryLater();
			}
		}
	}

	private void retryLater() {
		if (!retrying.compareAndSet(false, true)) {
			return;
		}
		CompletableFuture.delayedExecutor(retryMillis, TimeUnit.MILLISECONDS, ASIDE).execute(() -> {
			retrying.set(false);
			if (!closed && !hasGivenUp()) {
				restore();
			}
		});
	}

	/**
	 * Publish, and wait for the broker to have it.
	 *
	 * @param message       the envelope and its payload; a payload of
	 *                      null is an event that carries none
	 * @param timeoutMillis how long to wait for the hand-over; zero or
	 *                      less does not wait, and then only a failure
	 *                      that is already known is reported
	 * @throws Exception when the link is not connected, the hand-over
	 *                   failed or did not happen in time
	 */
	public void publish(String topic, CloudEventCodec.Message message, int qos, long timeoutMillis)
			throws Exception {
		Instance current = instance;
		if (current == null) {
			throw new IllegalStateException("no connection to " + settings.address() + " yet");
		}
		published(topic, message);
		Promise<Void> handedOver = current.publisher
				.publish(builder -> Envelopes.toMessage(builder, topic, message, qos, null));
		if (timeoutMillis > 0) {
			await(handedOver, timeoutMillis, topic);
		} else if (handedOver.isDone()) {
			rethrow(handedOver.getFailure());
		}
	}

	/** Wait for a promise of the instance, and fail the way it failed. */
	private void await(Promise<?> settling, long timeoutMillis, String topic) throws Exception {
		CountDownLatch settled = new CountDownLatch(1);
		settling.onResolve(settled::countDown);
		if (!settled.await(timeoutMillis, TimeUnit.MILLISECONDS)) {
			throw new TimeoutException("the broker at " + settings.address() + " did not settle " + topic
					+ " within " + timeoutMillis + " ms");
		}
		rethrow(settling.getFailure());
	}

	/**
	 * Be told about every connect: the first, and each one after a
	 * loss. Told at once when the link is connected already.
	 *
	 * <p>The argument says whether it is a reconnect — messages
	 * published while the link was away did not arrive, and whoever
	 * depends on them reads again.
	 *
	 * @return closing it stops the telling
	 */
	public AutoCloseable onConnected(Consumer<Boolean> listener) {
		boolean now;
		synchronized (lock) {
			listeners.add(listener);
			now = connected;
		}
		if (now) {
			tell(List.of(listener), false);
		}
		return () -> listeners.remove(listener);
	}

	/**
	 * Wait for the connection. Not for a thread that delivers
	 * configuration events — see the class comment.
	 *
	 * @return whether the link is connected
	 */
	public boolean awaitConnected(long timeout, TimeUnit unit) throws InterruptedException {
		long deadline = System.nanoTime() + unit.toNanos(timeout);
		synchronized (lock) {
			while (!connected && !closed && givenUp == null) {
				long remaining = deadline - System.nanoTime();
				if (remaining <= 0) {
					return false;
				}
				TimeUnit.NANOSECONDS.timedWait(lock, remaining);
			}
			return connected;
		}
	}

	/**
	 * Be told when the instance gives up on its broker (#297) — once, with
	 * why. Told at once when it has given up already.
	 *
	 * @return closing it stops the telling
	 */
	public AutoCloseable onGivenUp(Consumer<Throwable> listener) {
		Throwable already;
		synchronized (lock) {
			givenUpListeners.add(listener);
			already = givenUp;
		}
		if (already != null) {
			tellGivenUp(List.of(listener), already);
		}
		return () -> givenUpListeners.remove(listener);
	}

	/** Whether the instance gave up on its broker: the link is dead (#297). */
	public boolean hasGivenUp() {
		synchronized (lock) {
			return givenUp != null;
		}
	}

	/**
	 * Where the link stands, for a runtime service to show (#297):
	 * {@code connecting}, {@code connected}, {@code reconnecting} (lost,
	 * still trying), {@code gave-up} or {@code closed}.
	 */
	public String state() {
		synchronized (lock) {
			if (closed) {
				return "closed";
			}
			if (givenUp != null) {
				return "gave-up";
			}
			if (connected) {
				return "connected";
			}
			return everConnected ? "reconnecting" : "connecting";
		}
	}

	/** This link as a runtime service shows it (#297). */
	public LinkDTO link() {
		LinkDTO dto = new LinkDTO();
		dto.name = settings.name();
		dto.url = settings.address();
		synchronized (lock) {
			dto.cause = givenUp == null ? null : String.valueOf(givenUp);
		}
		dto.state = state();
		return dto;
	}

	private Hashtable<String, Object> stateProperties() {
		Hashtable<String, Object> properties = new Hashtable<>();
		properties.put(LinkState.STATE, state());
		properties.put("osgi.messaging.name", settings.name());
		return properties;
	}

	/** Tells whoever tracks this link that its state changed. */
	private void stateChanged() {
		ServiceRegistration<LinkState> registration = stateRegistration;
		if (registration != null) {
			try {
				registration.setProperties(stateProperties());
			} catch (IllegalStateException gone) {
				// closed meanwhile
			}
		}
	}

	/** Whether the link is connected right now. */
	public boolean isConnected() {
		synchronized (lock) {
			return connected;
		}
	}

	/**
	 * Whether the link has been connected at all — what tells a broker
	 * that is away for a moment from one that was never there.
	 */
	public boolean hasBeenConnected() {
		synchronized (lock) {
			return everConnected;
		}
	}

	/** Where this link goes. */
	public String url() {
		return settings.address();
	}

	/** End the subscriptions, take the instance away. Idempotent. */
	@Override
	public void close() {
		synchronized (lock) {
			if (closed) {
				return;
			}
			closed = true;
			connected = false;
			lock.notifyAll();
		}
		listeners.clear();
		givenUpListeners.clear();
		for (Subscribed subscribed : wanted) {
			subscribed.offWithTheLink();
		}
		wanted.clear();
		outbox.close();
		if (stateRegistration != null) {
			try {
				stateRegistration.unregister();
			} catch (IllegalStateException alreadyGone) {
				// The framework got there first.
			}
			stateRegistration = null;
		}
		if (listenerRegistration != null) {
			try {
				listenerRegistration.unregister();
			} catch (IllegalStateException alreadyGone) {
				// The framework got there first.
			}
		}
		if (tracker != null) {
			tracker.close();
		}
		if (configuration != null) {
			try {
				configuration.delete();
			} catch (IOException | IllegalStateException alreadyGone) {
				// Deleted by someone else, or Configuration Admin is going
				// down with the framework and takes it along.
			}
		}
		callbacks.shutdown();
	}

	private void connectionChanged(ConnectionEvent event) {
		if (event.state() == ConnectionState.CLOSED && event.cause() != null) {
			gaveUp(event.cause());
			return;
		}
		boolean now = event.state() == ConnectionState.CONNECTED;
		boolean before;
		synchronized (lock) {
			if (closed || givenUp != null) {
				return;
			}
			before = connected;
			connected = now;
			everConnected |= now;
			lock.notifyAll();
		}
		if (now != before) {
			stateChanged();
		}
		if (now && !before) {
			LOG.info("[DDSR-MSG] " + settings + (event.reconnect() ? " connected again" : " connected"));
			// Before anyone is told: whoever is relies on what it subscribed.
			tell(List.of(again -> restore()), event.reconnect());
			tell(listeners, event.reconnect());
		} else if (!now && before) {
			LOG.warning("[DDSR-MSG] " + settings + " lost its connection"
					+ (event.cause() == null ? "" : ": " + event.cause()) + suspect());
		}
	}

	/** Remembers a message on its way to the broker: where, how large, when. */
	private void published(String topic, CloudEventCodec.Message message) {
		lastPublished.set(new Published(topic, message.data() == null ? 0 : message.data().length,
				System.nanoTime()));
	}

	/**
	 * The publish a lost connection most likely followed, said so that a
	 * broker dropping a client for a message it would not take is not a
	 * mystery; nothing when there was none just before.
	 */
	private String suspect() {
		Published last = lastPublished.get();
		if (last == null || System.nanoTime() - last.atNanos() > SUSPECT_WITHIN_NANOS) {
			return "";
		}
		return " — right after publishing a document of " + last.bytes() + " bytes on " + last.topic()
				+ "; a broker drops a client whose message is larger than it accepts"
				+ " (Moquette: 8092 bytes unless configured otherwise)";
	}

	/**
	 * The instance gave up (#297): said once, SEVERE — a node that is cut
	 * off from its broker must not be cut off quietly — and told to the
	 * owner, which withdraws what is no longer true.
	 */
	private void gaveUp(Throwable cause) {
		synchronized (lock) {
			if (closed || givenUp != null) {
				return;
			}
			givenUp = cause;
			connected = false;
			lock.notifyAll();
		}
		stateChanged();
		LOG.severe("[DDSR-MSG] " + settings + " gave up connecting to its broker: " + cause
				+ " — what it served is withdrawn; it does not try again");
		tellGivenUp(givenUpListeners, cause);
	}

	private void tellGivenUp(Collection<Consumer<Throwable>> whom, Throwable cause) {
		for (Consumer<Throwable> listener : whom) {
			try {
				callbacks.execute(() -> {
					try {
						listener.accept(cause);
					} catch (RuntimeException failed) {
						LOG.log(Level.WARNING, "[DDSR-MSG] a listener of " + settings + " failed", failed);
					}
				});
			} catch (RejectedExecutionException closing) {
				return;
			}
		}
	}

	private void tell(Collection<Consumer<Boolean>> whom, boolean reconnect) {
		for (Consumer<Boolean> listener : whom) {
			try {
				callbacks.execute(() -> {
					try {
						listener.accept(reconnect);
					} catch (RuntimeException failed) {
						LOG.log(Level.WARNING, "[DDSR-MSG] a listener of " + settings + " failed", failed);
					}
				});
			} catch (RejectedExecutionException closing) {
				return;
			}
		}
	}

	/** The instance is there: take its services and make the wishes true. */
	private Instance bind() {
		Instance found;
		try {
			found = Instance.of(context, filter);
		} catch (RuntimeException incomplete) {
			LOG.log(Level.WARNING, "[DDSR-MSG] the messaging instance of " + settings + " is incomplete",
					incomplete);
			return null;
		}
		instance = found;
		for (Subscribed subscribed : wanted) {
			try {
				subscribed.on(found);
			} catch (RuntimeException refused) {
				LOG.log(Level.WARNING, "[DDSR-MSG] could not subscribe " + subscribed.topicFilter + " on "
						+ settings, refused);
				retryLater();
			}
		}
		return found;
	}

	private void unbind(Instance gone) {
		if (instance == gone) {
			instance = null;
		}
		synchronized (lock) {
			connected = false;
		}
		// The instance closed its streams when it stopped. What was
		// subscribed is wanted still, and a next instance gets it.
		for (Subscribed subscribed : wanted) {
			subscribed.forget(gone);
		}
		gone.release(context);
	}

	private static void rethrow(Throwable failure) throws Exception {
		if (failure instanceof Exception exception) {
			throw exception;
		}
		if (failure instanceof Error error) {
			throw error;
		}
		if (failure != null) {
			throw new IllegalStateException(failure);
		}
	}

	/** The services of one messaging instance. */
	private record Instance(ServiceReference<MessagePublisher> publisherReference, MessagePublisher publisher,
			ServiceReference<MessageSubscription> subscriptionReference, MessageSubscription subscription,
			ServiceObjects<MessageContextBuilder> builders, ServiceReference<ReplyToPublisher> requestsReference,
			ReplyToPublisher requests) {

		static Instance of(BundleContext context, String filter) {
			try {
				ServiceReference<MessagePublisher> publisher = only(
						context.getServiceReferences(MessagePublisher.class, filter), "publisher");
				ServiceReference<MessageSubscription> subscription = only(
						context.getServiceReferences(MessageSubscription.class, filter), "subscription");
				ServiceReference<MessageContextBuilder> builder = only(
						context.getServiceReferences(MessageContextBuilder.class, filter), "context builder");
				// Only where the protocol has a reply address of its own —
				// the instance offers the service exactly then.
				Collection<ServiceReference<ReplyToPublisher>> requests = context
						.getServiceReferences(ReplyToPublisher.class, filter);
				ServiceReference<ReplyToPublisher> request = requests.isEmpty() ? null
						: requests.iterator().next();
				return new Instance(publisher, context.getService(publisher), subscription,
						context.getService(subscription), context.getServiceObjects(builder), request,
						request == null ? null : context.getService(request));
			} catch (InvalidSyntaxException impossible) {
				throw new IllegalStateException(impossible);
			}
		}

		private static <S> ServiceReference<S> only(Collection<ServiceReference<S>> found, String what) {
			if (found.isEmpty()) {
				throw new IllegalStateException("no " + what);
			}
			return found.iterator().next();
		}

		MessageContext contextFor(String topicFilter, int qos) {
			return contextFor(topicFilter, qos, null);
		}

		MessageContext contextFor(String topicFilter, int qos, Buffer buffer) {
			MessageContextBuilder builder = builders.getService();
			try {
				builder.channel(topicFilter).extensionEntry(MessagingConstants.EXTENSION_QOS, qos);
				if (buffer != null) {
					if (buffer.size() > 0) {
						builder.extensionEntry(MessagingConstants.EXTENSION_BUFFER_SIZE, buffer.size());
					}
					if (buffer.policy() != null) {
						builder.extensionEntry(MessagingConstants.EXTENSION_QUEUE_POLICY, buffer.policy());
					}
				}
				return builder.buildContext();
			} finally {
				builders.ungetService(builder);
			}
		}

		void release(BundleContext context) {
			try {
				context.ungetService(publisherReference);
				context.ungetService(subscriptionReference);
				if (requestsReference != null) {
					context.ungetService(requestsReference);
				}
			} catch (IllegalStateException bundleStopping) {
				// Released with the bundle.
			}
		}
	}

	/** What a subscription does with a message of the instance it is on. */
	private interface Handler {
		void handle(Instance from, Message message);
	}

	/** One wish: a topic filter, and where its messages go. */
	private final class Subscribed {

		private final String topicFilter;

		private final int qos;

		private final Handler handler;

		private Instance on;

		private PushStream<Message> stream;

		private boolean ended;

		/** Whether the watcher was told of a loss and not yet of its end. */
		private boolean lost;

		/** A buffer of its own, or null for the instance's. */
		Buffer buffer;

		/** Told when the subscription ends on its own; null for one that is made again. */
		Consumer<Throwable> onEnded;

		/** Told when a subscription that is made again is gone, and when it is back; or null. */
		Watcher watcher;

		Subscribed(String topicFilter, int qos, Handler handler) {
			this.topicFilter = topicFilter;
			this.qos = qos;
			this.handler = handler;
		}

		/**
		 * Subscribe on this instance, once. The round trip to the broker is
		 * made without this lock: closing never waits for it.
		 */
		void on(Instance target) {
			synchronized (this) {
				if (ended || on == target) {
					return;
				}
				on = target;
			}
			PushStream<Message> opened;
			Promise<Void> running;
			try {
				opened = target.subscription.subscribe(target.contextFor(topicFilter, qos, buffer));
				running = opened.forEach(message -> deliver(target, message));
				Throwable refused = running.isDone() ? failureOf(running) : null;
				if (refused != null) {
					throw new IllegalStateException("the broker at " + settings.address() + " refused "
							+ topicFilter, refused);
				}
			} catch (RuntimeException refused) {
				synchronized (this) {
					if (on == target) {
						on = null;
					}
				}
				throw refused;
			}
			boolean unwanted;
			boolean restored;
			synchronized (this) {
				unwanted = ended || on != target;
				restored = !unwanted && lost;
				if (!unwanted) {
					stream = opened;
					lost = false;
				}
			}
			if (unwanted) {
				close(opened);
				return;
			}
			if (restored) {
				LOG.info("[DDSR-MSG] the subscription to " + topicFilter + " on " + settings + " is in place again");
				tellWatcher(Watcher::restored);
			}
			running.onResolve(() -> over(opened, failureOf(running)));
		}

		/** The stream ended, and nobody here closed it. */
		private void over(PushStream<Message> which, Throwable failure) {
			Consumer<Throwable> tell = null;
			synchronized (this) {
				if (stream != which) {
					return;
				}
				stream = null;
				on = null;
				if (failure != null && onEnded != null) {
					// Not made again: whoever subscribed decides what next.
					tell = onEnded;
					onEnded = null;
					ended = true;
				} else {
					lost = true;
				}
			}
			if (tell != null) {
				tell.accept(failure);
				return;
			}
			if (closed || hasGivenUp()) {
				// Said once, for the whole link.
				return;
			}
			if (failure != null) {
				LOG.severe("[DDSR-MSG] the subscription to " + topicFilter + " on " + settings + " ended: " + failure
						+ " — it is tried again");
			}
			tellWatcher(told -> told.lost(failure == null
					? new IllegalStateException("the subscription to " + topicFilter + " ended") : failure));
			retryLater();
		}

		private void tellWatcher(Consumer<Watcher> what) {
			Watcher told = watcher;
			if (told != null) {
				tell(List.of(again -> what.accept(told)), false);
			}
		}

		synchronized void forget(Instance gone) {
			if (on == gone) {
				on = null;
				stream = null;
			}
		}

		void off() {
			PushStream<Message> open;
			synchronized (this) {
				ended = true;
				open = stream;
				stream = null;
				on = null;
				onEnded = null;
			}
			close(open);
		}

		/** The link goes, and whoever subscribed did not ask for that. */
		void offWithTheLink() {
			Consumer<Throwable> tell;
			synchronized (this) {
				tell = onEnded;
			}
			off();
			if (tell != null) {
				tell.accept(new NotSentException("the connection to " + settings.address() + " was closed"));
			}
		}

		private void close(PushStream<Message> open) {
			if (open != null) {
				try {
					open.close();
				} catch (RuntimeException alreadyClosed) {
					// Closed with its instance.
				}
			}
		}

		private Throwable failureOf(Promise<?> settled) {
			try {
				return settled.getFailure();
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
				return interrupted;
			}
		}

		/**
		 * Never throws: a consumer that fails ends its stream, and one
		 * message that cannot be handled must not take the subscription
		 * down with it.
		 */
		private void deliver(Instance from, Message message) {
			try {
				handler.handle(from, message);
			} catch (RuntimeException failed) {
				LOG.log(Level.WARNING, "[DDSR-MSG] a message on " + topicFilter + " could not be handled",
						failed);
			}
		}
	}
}
