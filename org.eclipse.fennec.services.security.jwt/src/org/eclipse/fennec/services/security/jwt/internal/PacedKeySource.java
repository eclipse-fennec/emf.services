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
package org.eclipse.fennec.services.security.jwt.internal;

import java.io.IOException;
import java.time.Duration;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.JWKSetCacheRefreshEvaluator;
import com.nimbusds.jose.jwk.source.JWKSetSource;
import com.nimbusds.jose.jwk.source.JWKSetUnavailableException;
import com.nimbusds.jose.proc.SecurityContext;

/**
 * How often the issuer is asked for its signing keys (#389).
 *
 * <p>A token naming an unknown key makes the verifier ask again, because
 * the issuer may have changed its keys. Anyone can write such a token, so
 * asking is limited: {@value #FETCHES} successful fetches in 30 seconds.
 *
 * <p>Nimbus has such a limit too, but counts failed fetches as well. A node
 * that starts before its issuer spends them within its first two calls, and
 * then turns every token away for the rest of the 30 seconds, long after the
 * issuer is there. Here a failed fetch only makes the next one wait a second.
 *
 * <p>Elapsed time is measured, not the clock read: on a device without a
 * battery-backed clock the time jumps once it is set.
 */
final class PacedKeySource implements JWKSetSource<SecurityContext> {

	/** The issuer's keys were fetched a moment ago, and the one asked for was not among them. */
	static final class JustFetchedException extends KeySourceException {
		private static final long serialVersionUID = 1L;

		JustFetchedException() {
			super("the token names a signing key the issuer did not have a moment ago");
		}
	}

	private static final Logger LOG = Logger.getLogger(PacedKeySource.class.getName());

	static final int FETCHES = 2;
	static final Duration WINDOW = Duration.ofSeconds(30);
	static final Duration PAUSE_AFTER_FAILURE = Duration.ofSeconds(1);

	private final JWKSetSource<SecurityContext> issuer;
	private final LongSupplier nanos;

	private long windowStart;
	private int fetched;
	private long failedAt;
	private KeySourceException failure;

	PacedKeySource(JWKSetSource<SecurityContext> issuer, LongSupplier nanos) {
		this.issuer = issuer;
		this.nanos = nanos;
	}

	@Override
	public JWKSet getJWKSet(JWKSetCacheRefreshEvaluator evaluator, long currentTime, SecurityContext context)
			throws KeySourceException {
		mayAsk();
		try {
			JWKSet keys = issuer.getJWKSet(evaluator, currentTime, context);
			succeeded();
			return keys;
		} catch (KeySourceException e) {
			failed(e);
			throw e;
		}
	}

	private synchronized void mayAsk() throws KeySourceException {
		long now = nanos.getAsLong();
		if (failure != null && now - failedAt < PAUSE_AFTER_FAILURE.toNanos()) {
			throw new JWKSetUnavailableException(failure.getMessage(), failure);
		}
		if (fetched >= FETCHES && now - windowStart < WINDOW.toNanos()) {
			throw new JustFetchedException();
		}
	}

	private synchronized void succeeded() {
		long now = nanos.getAsLong();
		if (fetched == 0 || now - windowStart >= WINDOW.toNanos()) {
			windowStart = now;
			fetched = 0;
		}
		fetched++;
		if (failure != null) {
			failure = null;
			LOG.info("[DDSR] the issuer's signing keys are there, tokens are verified again");
		}
	}

	private synchronized void failed(KeySourceException e) {
		if (failure == null) {
			LOG.warning("[DDSR] no token can be verified until the issuer's signing keys are there: " + e.getMessage());
		}
		failure = e;
		failedAt = nanos.getAsLong();
	}

	@Override
	public void close() throws IOException {
		issuer.close();
	}
}
