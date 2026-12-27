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

import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Logger;

import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.cloudevents.CloudEventCodec;
import org.eclipse.fennec.services.cloudevents.CloudEvents;

/**
 * One receiver of a stream every receiver shares (#252): a subscription to
 * the operation's channel through a buffer of its own. A value is handed
 * on only when the subscriber has asked for one; until then delivery
 * waits, the buffer fills, and its policy decides — which is the
 * contract's overflow policy, what this receiver may lose. The source
 * never learns of it.
 *
 * <p>A buffer that fails ends the stream with an error that says so. The
 * end of the broadcast completes it, a value holding a Diagnostic fails
 * it, cancelling closes the subscription.
 */
final class BroadcastReceiver implements Flow.Subscription {

	private static final Logger LOG = Logger.getLogger(BroadcastReceiver.class.getName());

	/** What a broadcast message is to the subscriber. */
	interface Decoder {

		/** The value; throws what a value that holds a Diagnostic is. */
		Object value(CloudEventCodec.Message message) throws Exception;
	}

	/** Opens the subscription that hands messages to {@link #received}. */
	interface Subscribe {

		AutoCloseable open(BroadcastReceiver receiver) throws Exception;
	}

	private final Flow.Subscriber<? super Object> subscriber;

	private final Decoder decoder;

	private final String describe;

	/** Not a monitor: many receivers wait here at once, each on a virtual thread. */
	private final ReentrantLock lock = new ReentrantLock();

	private final Condition asked = lock.newCondition();

	private final AtomicBoolean running = new AtomicBoolean(true);

	private final AtomicBoolean ended = new AtomicBoolean();

	private long demand;

	private volatile AutoCloseable subscription;

	BroadcastReceiver(Flow.Subscriber<? super Object> subscriber, Decoder decoder, String describe) {
		this.subscriber = subscriber;
		this.decoder = decoder;
		this.describe = describe;
	}

	/** Hands the subscriber this subscription and opens the subscription to the channel. */
	void start(Subscribe subscribe) {
		subscriber.onSubscribe(this);
		try {
			AutoCloseable opened = subscribe.open(this);
			subscription = opened;
			if (!running.get()) {
				closeQuietly(opened);
			}
		} catch (Exception refused) {
			fail(refused instanceof DdsrException failure ? failure
					: DdsrException.transport("cannot receive " + describe + ": " + refused.getMessage(), refused));
		}
	}

	@Override
	public void request(long n) {
		if (n <= 0) {
			fail(new IllegalArgumentException("a subscriber asks for at least one value, not " + n));
			cancel();
			return;
		}
		lock.lock();
		try {
			demand = demand + n < 0 ? Long.MAX_VALUE : demand + n;
			asked.signalAll();
		} finally {
			lock.unlock();
		}
	}

	@Override
	public void cancel() {
		if (running.compareAndSet(true, false)) {
			lock.lock();
			try {
				asked.signalAll();
			} finally {
				lock.unlock();
			}
			closeQuietly(subscription);
		}
	}

	/** One message of the channel, on the subscription's delivery thread; waits for demand. */
	void received(CloudEventCodec.Message message) {
		if (!running.get() || ended.get()) {
			return;
		}
		String type = message.attributes().getType();
		if (CloudEvents.TYPE_BROADCAST_END.equals(type)) {
			if (ended.compareAndSet(false, true)) {
				subscriber.onComplete();
			}
			cancel();
			return;
		}
		if (!CloudEvents.TYPE_BROADCAST.equals(type)) {
			LOG.fine(() -> "[DDSR-MSG] " + describe + " carried a '" + type + "', which is no value of it");
			return;
		}
		Object value;
		try {
			value = decoder.value(message);
		} catch (Exception failed) {
			fail(failed instanceof DdsrException failure ? failure
					: new DdsrException("a value of " + describe + " could not be read: " + failed.getMessage(), failed));
			cancel();
			return;
		}
		if (awaitDemand()) {
			subscriber.onNext(value);
		}
	}

	/**
	 * The subscription ended without this receiver asking: its buffer filled
	 * and the policy fails, the broker refused it, or the connection is gone.
	 */
	void interrupted(Throwable why) {
		boolean fellBehind = String.valueOf(why.getMessage()).contains("buffer");
		fail(DdsrException.transport(fellBehind
				? describe + " fell behind: its buffer was full and the contract says a receiver that falls"
						+ " behind fails — " + why.getMessage()
				: describe + " ended: " + why.getMessage(), why));
		cancel();
	}

	private boolean awaitDemand() {
		lock.lock();
		try {
			while (demand == 0 && running.get()) {
				asked.await();
			}
			if (!running.get()) {
				return false;
			}
			demand--;
			return true;
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			return false;
		} finally {
			lock.unlock();
		}
	}

	private void fail(Throwable failure) {
		if (ended.compareAndSet(false, true) && running.get()) {
			subscriber.onError(failure);
		}
	}

	private static void closeQuietly(AutoCloseable closeable) {
		if (closeable != null) {
			try {
				closeable.close();
			} catch (Exception ignored) {
				// closing is all that was wanted
			}
		}
	}
}
