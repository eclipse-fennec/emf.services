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

/** A stream that says once when it is over: ended, failed, or left by its subscriber. */
final class UntilOver {

	private UntilOver() {
	}

	/**
	 * @param over run once per subscription, after the subscriber was told
	 *             or after its cancel went through; must be safe to repeat
	 */
	static <T> Flow.Publisher<T> of(Flow.Publisher<T> stream, Runnable over) {
		return subscriber -> stream.subscribe(new Flow.Subscriber<T>() {

			@Override
			public void onSubscribe(Flow.Subscription subscription) {
				subscriber.onSubscribe(new Flow.Subscription() {

					@Override
					public void request(long n) {
						subscription.request(n);
					}

					@Override
					public void cancel() {
						try {
							subscription.cancel();
						} finally {
							over.run();
						}
					}
				});
			}

			@Override
			public void onNext(T value) {
				subscriber.onNext(value);
			}

			@Override
			public void onError(Throwable failure) {
				try {
					subscriber.onError(failure);
				} finally {
					over.run();
				}
			}

			@Override
			public void onComplete() {
				try {
					subscriber.onComplete();
				} finally {
					over.run();
				}
			}
		});
	}
}
