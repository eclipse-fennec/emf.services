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

package org.eclipse.fennec.services.provider.rest;

import java.util.concurrent.Flow;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.common.UndeclaredFailures;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;

/**
 * Where the service behind a contract comes from: asked per call, so that
 * one that comes and goes is followed without bookkeeping in the
 * dispatcher.
 */
@FunctionalInterface
interface Implementations extends Supplier<ServiceObjects<Object>> {

	/**
	 * Says when a service found here goes: for what outlasts a call.
	 * Here nothing ever goes; who looks services up says otherwise.
	 *
	 * @param gone run on the thread that takes the service away; must not
	 *             wait, and may be run twice. At once where it is gone already
	 * @return stops watching
	 */
	default Runnable whenGone(ServiceReference<?> reference, Runnable gone) {
		return () -> {
		};
	}

	/**
	 * The same stream, failing when the service it comes from goes. A
	 * service that leaves rarely ends the streams it handed out, and whoever
	 * receives one would wait for values nobody sends any more.
	 *
	 * <p>The failure may come from another thread than the values. Both
	 * readers of a stream here ({@link SseStream} and the runs of a
	 * {@link org.eclipse.fennec.services.invocation.SharedStream}) take it
	 * that way.
	 */
	default <T> Flow.Publisher<T> whileThere(ServiceReference<?> reference, Flow.Publisher<T> values, String describe) {
		if (reference == null) {
			return values;
		}
		return subscriber -> {
			Watched<T> watched = new Watched<>(subscriber, describe);
			watched.stopsWatching(whenGone(reference, watched::gone));
			values.subscribe(watched);
		};
	}

	/** A subscriber that hears one end only: the stream's or its service's. */
	final class Watched<T> implements Flow.Subscriber<T> {

		private static final Logger LOG = Logger.getLogger(Implementations.class.getName());

		private final Flow.Subscriber<? super T> subscriber;

		private final String describe;

		private Flow.Subscription upstream;

		private Runnable stopWatching;

		private boolean over;

		Watched(Flow.Subscriber<? super T> subscriber, String describe) {
			this.subscriber = subscriber;
			this.describe = describe;
		}

		void stopsWatching(Runnable stop) {
			synchronized (this) {
				if (!over) {
					stopWatching = stop;
					return;
				}
			}
			stop.run();
		}

		@Override
		public void onSubscribe(Flow.Subscription subscription) {
			boolean late;
			synchronized (this) {
				upstream = subscription;
				late = over;
			}
			if (late) {
				// The service went before its stream had begun.
				subscription.cancel();
				return;
			}
			subscriber.onSubscribe(new Flow.Subscription() {

				@Override
				public void request(long n) {
					subscription.request(n);
				}

				@Override
				public void cancel() {
					end();
					subscription.cancel();
				}
			});
		}

		void gone() {
			if (!end()) {
				return;
			}
			subscriber.onError(new UndeclaredFailures.ForTheCaller(describe + " ended: the service behind it is gone"));
			Flow.Subscription left;
			synchronized (this) {
				left = upstream;
			}
			if (left == null) {
				return;
			}
			try {
				left.cancel();
			} catch (RuntimeException failed) {
				LOG.log(Level.FINE, "[DDSR-REST] a service that is gone failed on the end of its stream", failed);
			}
		}

		@Override
		public void onNext(T value) {
			synchronized (this) {
				if (over) {
					return;
				}
			}
			subscriber.onNext(value);
		}

		@Override
		public void onError(Throwable failure) {
			if (end()) {
				subscriber.onError(failure);
			}
		}

		@Override
		public void onComplete() {
			if (end()) {
				subscriber.onComplete();
			}
		}

		/** Whether this is the end: only the first one is. */
		private boolean end() {
			Runnable stop;
			synchronized (this) {
				if (over) {
					return false;
				}
				over = true;
				stop = stopWatching;
			}
			if (stop != null) {
				stop.run();
			}
			return true;
		}
	}
}
