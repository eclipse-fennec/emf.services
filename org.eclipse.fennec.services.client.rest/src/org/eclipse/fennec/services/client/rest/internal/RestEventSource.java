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

package org.eclipse.fennec.services.client.rest.internal;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.ServiceInvocationResult;
import org.eclipse.fennec.services.broker.core.EventDocument;
import org.eclipse.fennec.services.client.EventSource;
import org.eclipse.fennec.services.cloudevents.CloudEventCodec;
import org.eclipse.fennec.services.cloudevents.CloudEvents;
import org.eclipse.fennec.services.flavor.rest.RestStreams;
import org.eclipse.fennec.services.invocation.Invocations;
import org.eclipse.fennec.services.xmi.codec.XmiBundle;
import org.eclipse.fennec.services.xmi.codec.XmiCodec;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.core.Response.Status.Family;

/**
 * The REST flavor's {@link EventSource}: subscribes to the broker's
 * {@code /events} stream over HTTP-SSE and hands decoded
 * {@link ServiceEvent}s to the SDK.
 * <p>
 * One implementation of a transport-agnostic interface — an MQTT source
 * would sit beside this class and change nothing in
 * {@code client.java}.
 */
// ddsr.event.transport is what a deployment points at when it wants
// this one rather than another: eventSource.target in the client's
// configuration. Without a target the client binds whatever is there,
// and SSE is what is there in every launch that has a client at all.
@Component(service = EventSource.class, configurationPid = "org.eclipse.fennec.services.client.rest.events",
		configurationPolicy = ConfigurationPolicy.REQUIRE, property = "ddsr.event.transport=rest")
@Designate(ocd = RestEventSource.Config.class)
public final class RestEventSource implements EventSource {

	private static final Logger LOG = Logger.getLogger(RestEventSource.class.getName());

	/** How long a close waits on the drain before leaving it to the daemon thread. */
	private static final long CLOSE_GRACE_MILLIS = 250;

	@ObjectClassDefinition(name = "DDSR REST Event Source",
			description = "Subscription to the broker's SSE event stream")
	public @interface Config {

		@AttributeDefinition(
				name = "Supported flavors",
				description = "Comma-separated flavor kinds this consumer can speak. Narrows the stream "
						+ "server-side (FR-Sync-Filtering). Empty means no filter.")
		String flavors() default "REST";

		@AttributeDefinition(
				name = "Reconnect delay (seconds)",
				description = "How long the client waits before retrying a dropped stream.")
		int reconnect_seconds() default 3;
	}

	@Reference(name = "transport")
	private RestTransport transport;

	// Package-private so a test can stand a source up without a broker,
	// a transport or an OSGi runtime — the reading of an event is worth
	// exercising on its own, the same way the MQTT source's is.
	@Reference(target = "(emf.name=services)")
	ComponentServiceObjects<ResourceSet> rsObjects;

	String flavors;

	private int reconnectSeconds;

	@Activate
	void activate(Config config) {
		this.flavors = config.flavors();
		this.reconnectSeconds = config.reconnect_seconds();
		LOG.info("[DDSR-Client] RestEventSource activated, flavors=" + flavors);
	}

	/**
	 * A changed configuration is taken, not died of (#107): being
	 * destroyed and rebuilt would close every open stream, and
	 * Configuration Admin delivers the same configuration more than once
	 * while a framework starts. Streams already open keep the flavors
	 * they subscribed with; a new value applies to the next one.
	 */
	@Modified
	void modified(Config config) {
		if (!config.flavors().equals(this.flavors)) {
			LOG.info("[DDSR-Client] RestEventSource now subscribes with flavors=" + config.flavors()
					+ "; streams already open keep theirs");
		}
		this.flavors = config.flavors();
		this.reconnectSeconds = config.reconnect_seconds();
	}

	@Override
	public AutoCloseable open(Handler handler) {
		return open(handler, null);
	}

	/**
	 * Opens the stream, naming the consumer when there is one.
	 *
	 * <p>The name buys one thing: the broker can tie this connection to
	 * that consumer's session, so losing the connection shortens the
	 * session's deadline instead of waiting out the full expiry
	 * (ACQUISITION.md §4). Leaving it out changes nothing else.
	 */
	@Override
	public AutoCloseable open(Handler handler, String consumerId) {
		WebTarget target = transport.target().path("events");
		if (consumerId != null && !consumerId.isBlank()) {
			target = target.queryParam("consumerId", consumerId);
		}
		return open(target, handler);
	}

	/** Reads one target. Package-private so a test can hand it one without a transport. */
	AutoCloseable open(WebTarget target, Handler handler) {
		StreamReader reader = new StreamReader(target, handler);
		streams.add(reader);
		reader.start();
		return reader;
	}

	/**
	 * Every stream this source opened is closed with it.
	 *
	 * <p>A reader is a thread, and a thread outlives the component that
	 * started it unless something stops it. On shutdown the bundles go in
	 * whatever order the framework picked: if this one goes before the
	 * consumer that holds the subscription, the reader keeps pumping and
	 * decodes the next event against service objects that are already
	 * dead — 30 warnings per framework in the RSA TCK, and nothing in
	 * them saying the framework was simply on its way out (#107).
	 */
	@Deactivate
	void deactivate() {
		for (StreamReader reader : List.copyOf(streams)) {
			reader.close();
		}
		streams.clear();
	}

	/**
	 * Reads the stream with a plain JAX-RS client and parses SSE itself.
	 * <p>
	 * The obvious route, {@code jakarta.ws.rs.sse.SseEventSource}, does not
	 * work here: it finds its implementation through a ServiceLoader
	 * lookup, and {@code jakarta.ws.rs-api} declares no
	 * {@code osgi.serviceloader} requirement, so SPI-Fly never weaves it
	 * and the lookup fails with "Provider for
	 * jakarta.ws.rs.sse.SseEventSource.Builder cannot be found" — even
	 * though jersey-media-sse is in the runtime. The server side is
	 * unaffected because the whiteboard wires SSE explicitly.
	 * <p>
	 * Parsing it ourselves costs little — SSE is a line protocol — removes
	 * that fragility, and buys precise reconnect semantics: we know
	 * exactly when a connection was (re-)established and can say so,
	 * which FR-Sync-Reconnect needs in order to trigger a fresh snapshot.
	 */
	/** The streams handed out and not yet closed. */
	private final Set<StreamReader> streams = ConcurrentHashMap.newKeySet();

	private final class StreamReader implements AutoCloseable, Runnable {

		private final WebTarget target;

		private final Handler handler;

		private final AtomicBoolean running = new AtomicBoolean(true);

		private volatile Thread thread;

		private volatile InputStream open;

		StreamReader(WebTarget target, Handler handler) {
			this.target = target;
			this.handler = handler;
		}

		void start() {
			thread = new Thread(this, "ddsr-event-stream");
			thread.setDaemon(true);
			thread.start();
		}

		@Override
		public void run() {
			while (running.get()) {
				try (Response response = target.request(MediaType.SERVER_SENT_EVENTS).get()) {
					if (response.getStatus() == Status.NO_CONTENT.getStatusCode()) {
						// The server's way of saying "stop" (WHATWG
						// EventSource), and the only one a server has:
						// every other answer is reconnected to, which is
						// what FR-Sync-Reconnect wants of a broker that is
						// briefly away. Jersey's SseEventSource had the same
						// gap until eclipse-ee4j/jersey#6119 (#171).
						LOG.info("[DDSR-Client] the broker answered " + target.getUri()
								+ " with 204 — not reconnecting until the stream is asked for again");
						stop();
						handler.onStreamEnded();
						return;
					}
					if (Family.familyOf(response.getStatus()) != Family.SUCCESSFUL) {
						throw new IllegalStateException("event stream request failed: HTTP " + response.getStatus());
					}
					InputStream in = response.readEntity(InputStream.class);
					this.open = in;
					LOG.info("[DDSR-Client] subscribed to " + target.getUri());
					handler.onStreamEstablished();
					pump(in);
					// Reaching here means end of stream without an error —
					// the server closed it. Worth saying, because otherwise
					// a reconnect looks like nothing happened at all.
					if (running.get()) {
						LOG.info("[DDSR-Client] event stream closed by the broker, reconnecting in "
								+ reconnectSeconds + "s");
					}
				} catch (Exception failure) {
					if (running.get()) {
						LOG.warning("[DDSR-Client] event stream dropped, retrying in "
								+ reconnectSeconds + "s: " + failure);
					}
				}
				if (!running.get()) {
					return;
				}
				try {
					TimeUnit.SECONDS.sleep(reconnectSeconds);
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
					return;
				}
			}
		}

		/**
		 * Reads the broadcast's events: every {@code value} is the next
		 * event, {@code end} — the broker lost one — is followed by the
		 * connection closing, and the reconnect is the fresh snapshot.
		 * Comments (the keepalive) are read and ignored.
		 */
		private void pump(InputStream in) throws IOException {
			SseFrames.pumpEvents(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)),
					running::get, (event, data) -> {
						if (RestStreams.VALUE.equals(event)) {
							deliver(handler, data);
						}
					});
		}

		/**
		 * Never closes the stream on the calling thread: the JDK's
		 * ChunkedInputStream.close() drains the remaining body under the
		 * connection's read lock, which the pumping thread holds while
		 * blocked in read — a cross-thread close therefore hangs until
		 * the next byte arrives. During framework shutdown that pinned
		 * the FelixStartLevel thread for the whole waitForStop timeout
		 * and the provider's withdraw never ran (found by the FR-P4
		 * harness). The close is delegated to a bounded daemon thread;
		 * the broker's SSE heartbeat guarantees the reader wakes up and
		 * lets it through within one interval.
		 */
		/** Stops reading on this thread's own account, with nothing open to close. */
		private void stop() {
			streams.remove(this);
			running.set(false);
		}

		@Override
		public void close() {
			streams.remove(this);
			running.set(false);
			Thread t = thread;
			if (t != null) {
				t.interrupt();
			}
			InputStream current = open;
			if (current != null) {
				Thread closer = new Thread(() -> {
					try {
						current.close();
					} catch (IOException ignored) {
						// Best effort; the reader loop exits on its own.
					}
				}, "ddsr-event-stream-closer");
				closer.setDaemon(true);
				closer.start();
				try {
					// A short grace, not a wait for completion: the drain
					// only finishes when the broker's next heartbeat wakes
					// the reader, and nothing here depends on that — the
					// stream stopped delivering the moment running went
					// false. Waiting a full heartbeat interval instead
					// cost two seconds on every client shutdown, which on
					// a framework stop is two seconds of nothing.
					closer.join(CLOSE_GRACE_MILLIS);
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
				}
			}
		}
	}

	/** The flavors this consumer speaks, as configured; none named means all. */
	private Set<FlavorKind> spoken() {
		Set<FlavorKind> kinds = EnumSet.noneOf(FlavorKind.class);
		if (flavors != null) {
			for (String name : flavors.split(",")) {
				try {
					if (!name.isBlank()) {
						kinds.add(FlavorKind.valueOf(name.trim().toUpperCase()));
					}
				} catch (IllegalArgumentException unknown) {
					// a flavor this runtime has never heard of filters nothing
				}
			}
		}
		return kinds;
	}

	void deliver(Handler handler, String payload) {
		if (payload == null || payload.isBlank()) {
			return;
		}
		try {
			// A value of the broadcast (#252): a CloudEvent in structured
			// mode, holding the result whose value is the event — beside it
			// the reference, provider and contracts it is about.
			CloudEventCodec.Message message = CloudEventCodec.readStructured(
					payload.getBytes(StandardCharsets.UTF_8));
			if (!CloudEvents.TYPE_BROADCAST.equals(message.attributes().getType()) || message.data() == null) {
				LOG.fine(() -> "[DDSR-Client] ignoring a '" + message.attributes().getType()
						+ "' message — this stream is read for the broker's events");
				return;
			}
			XmiBundle bundle = XmiCodec.readBundle(new ByteArrayInputStream(message.data()), rsObjects,
					message.attributes().getDatacontenttype());
			for (EObject root : bundle.roots()) {
				if (root instanceof ServiceInvocationResult result
						&& Invocations.valueOf(result) instanceof ServiceEvent serviceEvent) {
					// The events are one stream every receiver shares; what
					// this consumer cannot call, it does not need to hear.
					if (EventDocument.heardBy(serviceEvent, spoken())) {
						handler.onEvent(serviceEvent);
					}
					return;
				}
			}
			LOG.warning("[DDSR-Client] event payload carried no ServiceEvent, ignoring");
		} catch (Exception decodeFailure) {
			// A single undecodable frame must not tear down the stream.
			LOG.log(Level.WARNING, "[DDSR-Client] could not decode an event, skipping", decodeFailure);
		}
	}
}
