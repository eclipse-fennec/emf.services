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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.ByteBuffer;
import java.util.Dictionary;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import org.gecko.messaging.api.Message;
import org.gecko.messaging.api.MessageContext;
import org.gecko.messaging.api.MessageContextBuilder;
import org.gecko.messaging.api.MessagePublisher;
import org.gecko.messaging.api.MessageSubscription;
import org.gecko.messaging.api.cloudevents.CloudEventMessageContext;
import org.gecko.messaging.api.cloudevents.CloudEventMessageContextBuilder;
import org.gecko.messaging.api.replyto.ReplyToPublisher;
import org.gecko.messaging.api.runtime.ConnectionEvent;
import org.gecko.messaging.api.runtime.ConnectionListener;
import org.gecko.messaging.api.runtime.ConnectionState;
import org.gecko.messaging.api.runtime.MessageServiceRuntime;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.Filter;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.util.promise.Deferred;
import org.osgi.util.promise.Promises;
import org.osgi.util.pushstream.PushEvent;
import org.osgi.util.pushstream.PushEventConsumer;
import org.osgi.util.pushstream.PushStreamProvider;

/**
 * A messaging instance as a link sees it: services in a registry, promises
 * and streams — without a broker, and with every settling in a test's hand.
 */
final class FakeInstance {

	final BundleContext context = mock(BundleContext.class);

	final ConfigurationAdmin configurations = mock(ConfigurationAdmin.class);

	/** What was written as configuration of the instance. */
	final List<Dictionary<String, Object>> written = new CopyOnWriteArrayList<>();

	final MessageSubscription subscription = mock(MessageSubscription.class);

	final ReplyToPublisher requests = mock(ReplyToPublisher.class);

	/** One consumer per subscription made. */
	final List<PushEventConsumer<? super Message>> subscribers = new CopyOnWriteArrayList<>();

	/** One per message handed over and not confirmed at once; a test settles it. */
	final List<Deferred<Void>> published = new CopyOnWriteArrayList<>();

	/** What a subscribe is refused with; null for a stream that stays open. */
	volatile RuntimeException refuse;

	/** Whether a message is confirmed at once. */
	volatile boolean confirm = true;

	private ConnectionListener listener;

	@SuppressWarnings("unchecked")
	FakeInstance() throws Exception {
		when(context.getProperty(Constants.FRAMEWORK_UUID)).thenReturn("this-run");
		when(context.createFilter(anyString())).thenReturn(mock(Filter.class));
		ServiceReference<ConfigurationAdmin> admin = mock(ServiceReference.class);
		when(context.getServiceReference(ConfigurationAdmin.class)).thenReturn(admin);
		when(context.getService(admin)).thenReturn(configurations);
		Configuration configuration = mock(Configuration.class);
		doAnswer(call -> written.add(call.getArgument(0))).when(configuration).update(any());
		when(configurations.getFactoryConfiguration(anyString(), anyString(), eq("?"))).thenReturn(configuration);
		when(context.registerService(any(Class.class), any(Object.class), any()))
				.thenReturn(mock(ServiceRegistration.class));

		MessagePublisher publisher = mock(MessagePublisher.class);
		when(publisher.publish(any(Function.class))).thenAnswer(call -> {
			if (confirm) {
				return Promises.resolved(null);
			}
			Deferred<Void> settling = new Deferred<>();
			published.add(settling);
			return settling.getPromise();
		});
		when(subscription.subscribe(any(MessageContext.class))).thenAnswer(call -> {
			RuntimeException refused = refuse;
			if (refused != null) {
				throw refused;
			}
			return new PushStreamProvider().<Message>createStream(consumer -> {
				subscribers.add(consumer);
				return () -> {
				};
			});
		});
		MessageContextBuilder builder = mock(MessageContextBuilder.class, RETURNS_SELF);
		when(builder.adapt(CloudEventMessageContextBuilder.class))
				.thenReturn(mock(CloudEventMessageContextBuilder.class, RETURNS_SELF));
		when(builder.buildContext()).thenReturn(mock(MessageContext.class));
		when(builder.buildMessage()).thenReturn(mock(Message.class));
		ServiceObjects<MessageContextBuilder> builders = mock(ServiceObjects.class);
		when(builders.getService()).thenReturn(builder);

		service(MessagePublisher.class, publisher);
		service(MessageSubscription.class, subscription);
		service(ReplyToPublisher.class, requests);
		when(context.getServiceObjects(service(MessageContextBuilder.class, builder))).thenReturn(builders);
		// What the link's tracker finds when it opens: the instance is there.
		ServiceReference<MessageServiceRuntime> runtime = mock(ServiceReference.class);
		when(context.getServiceReferences((String) eq(null), any())).thenReturn(new ServiceReference[] { runtime });
	}

	@SuppressWarnings("unchecked")
	private <S> ServiceReference<S> service(Class<S> type, S service) throws Exception {
		ServiceReference<S> reference = mock(ServiceReference.class);
		when(context.getServiceReferences(eq(type), any())).thenReturn(List.of(reference));
		when(context.getService(reference)).thenReturn(service);
		return reference;
	}

	/** A link on this instance, connected. */
	MessagingLink connected() {
		MessagingLink link = MessagingLink.open(context, LinkSettings.of("test", "tcp://localhost:1883", "test-id"));
		ArgumentCaptor<ConnectionListener> captured = ArgumentCaptor.forClass(ConnectionListener.class);
		verify(context).registerService(eq(ConnectionListener.class), captured.capture(), any());
		listener = captured.getValue();
		state(ConnectionState.CONNECTED);
		return link;
	}

	void state(ConnectionState state) {
		listener.connectionChanged(new ConnectionEvent("test", null, state, false, false, 0, null));
	}

	/** Ends the subscription made as the n-th; null for an end in order. */
	void end(int n, Throwable failure) throws Exception {
		subscribers.get(n).accept(failure == null ? PushEvent.close() : PushEvent.error(failure));
	}

	void deliver(int n, Message message) throws Exception {
		subscribers.get(n).accept(PushEvent.data(message));
	}

	/** A message as the instance hands it on. */
	static Message message(String channel, String replyTo) {
		CloudEventMessageContext carrying = mock(CloudEventMessageContext.class, Answers.RETURNS_DEEP_STUBS);
		when(carrying.getCloudEvent().getTime()).thenReturn(null);
		when(carrying.getChannel()).thenReturn(channel);
		when(carrying.getReplyToChannel()).thenReturn(replyTo);
		Message message = mock(Message.class);
		when(message.getContext()).thenReturn(carrying);
		when(message.payload()).thenReturn(ByteBuffer.allocate(0));
		return message;
	}

	static void waitFor(BooleanSupplier condition) throws InterruptedException {
		long deadline = System.nanoTime() + 5_000_000_000L;
		while (!condition.getAsBoolean()) {
			if (System.nanoTime() > deadline) {
				throw new AssertionError("did not happen within 5 s");
			}
			Thread.sleep(5);
		}
	}
}
