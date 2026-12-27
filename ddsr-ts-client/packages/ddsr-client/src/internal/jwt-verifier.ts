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

/**
 * The serving half of bearer authentication in TypeScript — the twin of
 * the Java `NimbusJwtVerifier` (SECURITY.md §7a), so a TypeScript provider
 * can hold a call to its contract's requirements like a Java one does.
 *
 * Deliberately without a dependency: RS256 is pinned and checked with
 * WebCrypto, which Node and every browser carry, and the issuer's keys
 * are fetched from its JWKS and kept for five minutes, as a set: a key the
 * issuer withdrew is gone with the next one. A token that names a key this
 * verifier has not seen triggers a fresh fetch, so a key rotation is
 * followed — at the pace of the Java `PacedKeySource`, because anybody can
 * write such a token.
 */

/** Who is calling, as the verifier established it. */
export interface VerifiedPrincipal {
  readonly subject: string;
  readonly issuer: string;
  /** The scopes — or roles, read from `realm_access.roles` — the token carried. */
  readonly scopes: readonly string[];
}

export interface JwtVerifierOptions {
  /** The expected `iss`, exactly. */
  issuer: string;
  /** Where the issuer's signing keys are fetched. */
  jwksUri: string;
  /** The audiences a token must carry one of — this node's own. */
  audiences: string[];
  /** Dot path of the scopes: `scope` (OAuth, space-separated) or e.g. `realm_access.roles`. Default `scope`. */
  scopeClaim?: string;
  /** Which claim names the caller: `sub`, or `azp` for Keycloak client credentials. Default `sub`. */
  subjectClaim?: string;
  /** Tolerance on `exp` and `nbf`, in seconds. Default 30. */
  clockSkewSeconds?: number;
  /** Injectable transport seam (tests). */
  fetchFn?: typeof fetch;
  /** Injectable clock in milliseconds (tests). */
  now?: () => number;
  /**
   * Injectable elapsed time in milliseconds (tests), which paces the
   * fetches: a clock may jump, on a device without a battery for it say.
   */
  elapsed?: () => number;
}

/** How long a key set is used before it is fetched again. */
export const KEYS_KEPT_MILLIS = 5 * 60_000;
/** Successful fetches allowed in a window: the first, and one for a key it did not have. */
const FETCHES = 2;
const WINDOW_MILLIS = 30_000;
/** A failed fetch only makes the next one wait this long. */
const PAUSE_AFTER_FAILURE_MILLIS = 1_000;
const FETCH_TIMEOUT_MILLIS = 5_000;

/** The `typ` values of an access token: RFC 7519's, and RFC 9068's in both spellings. */
const TOKEN_TYPES = ['jwt', 'at+jwt', 'application/at+jwt'];

interface SigningKey {
  readonly kid: string | undefined;
  readonly key: CryptoKey;
}

/** A token that does not verify; the reason is for the log, never for the caller. */
export class TokenRejectedError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'TokenRejectedError';
  }
}

/**
 * The token could not be judged: the issuer's signing keys are not to be
 * had right now. It may well be good, so a serving path answers 503, not
 * 401 (#389). Still a rejection, because the call must not be made.
 */
export class KeysUnavailableError extends TokenRejectedError {
  constructor(message: string) {
    super(message);
    this.name = 'KeysUnavailableError';
  }
}

export interface JwtVerifier {
  verify(compactJwt: string): Promise<VerifiedPrincipal>;
}

export function createJwtVerifier(options: JwtVerifierOptions): JwtVerifier {
  if (!options.issuer || !options.jwksUri || options.audiences.filter(a => a).length === 0) {
    throw new Error('a verifier needs an issuer, its JWKS URI and at least one audience');
  }
  const fetchFn = options.fetchFn ?? globalThis.fetch.bind(globalThis);
  const now = options.now ?? Date.now;
  const skew = options.clockSkewSeconds ?? 30;
  const scopePath = (options.scopeClaim ?? 'scope').split('.');
  const subjectClaim = options.subjectClaim ?? 'sub';
  const audiences = new Set(options.audiences.filter(a => a));
  const elapsed = options.elapsed ?? (() => performance.now());
  let held: { keys: SigningKey[]; at: number } | undefined;
  let asking: Promise<SigningKey[]> | undefined;
  let failed: { message: string; at: number } | undefined;
  let windowStart = 0;
  let fetched = 0;

  async function loadKeys(): Promise<SigningKey[]> {
    let set: { keys?: (JsonWebKey & { kid?: string; use?: string; alg?: string })[] };
    try {
      const response = await fetchFn(options.jwksUri,
        { headers: { Accept: 'application/json' }, signal: AbortSignal.timeout(FETCH_TIMEOUT_MILLIS) });
      if (!response.ok) {
        throw new Error(`status ${response.status}`);
      }
      set = await response.json() as typeof set;
      if (!Array.isArray(set?.keys)) {
        throw new Error('no key set');
      }
    } catch (reason) {
      failed = { message: `the issuer's signing keys are not available: ${reasonOf(reason)}`, at: elapsed() };
      throw new KeysUnavailableError(failed.message);
    }
    failed = undefined;
    if (fetched === 0 || elapsed() - windowStart >= WINDOW_MILLIS) {
      windowStart = elapsed();
      fetched = 0;
    }
    fetched++;
    const keys: SigningKey[] = [];
    for (const jwk of set.keys ?? []) {
      if (jwk?.kty !== 'RSA' || (jwk.use && jwk.use !== 'sig') || (jwk.alg && jwk.alg !== 'RS256')) {
        continue;
      }
      const { kid, ...material } = jwk;
      try {
        keys.push({ kid, key: await crypto.subtle.importKey('jwk', { ...material, alg: 'RS256', ext: true },
          { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['verify']) });
      } catch {
        // A key that cannot be read verifies nothing; the others do.
      }
    }
    // The whole set, never added to the last one: a key that is no longer
    // in it was withdrawn.
    held = { keys, at: elapsed() };
    return keys;
  }

  /** The issuer's keys, asked for now: callers share one request, and nobody makes it ask faster than its pace. */
  function askIssuer(): Promise<SigningKey[]> {
    if (asking) {
      return asking;
    }
    if (failed && elapsed() - failed.at < PAUSE_AFTER_FAILURE_MILLIS) {
      return Promise.reject(new KeysUnavailableError(failed.message));
    }
    if (fetched >= FETCHES && elapsed() - windowStart < WINDOW_MILLIS) {
      return Promise.reject(new TokenRejectedError('the token names a signing key the issuer did not have a moment ago'));
    }
    asking = loadKeys().finally(() => {
      asking = undefined;
    });
    return asking;
  }

  /** The keys the token may be signed with: the one it names, or without a name (RFC 7515: optional) any. */
  async function keysFor(kid: string | undefined): Promise<SigningKey[]> {
    const matching = (keys: SigningKey[]) => keys.filter(each => kid === undefined || each.kid === kid);
    let found = held && elapsed() - held.at < KEYS_KEPT_MILLIS ? matching(held.keys) : [];
    if (found.length === 0) {
      found = matching(await askIssuer());
    }
    if (found.length === 0) {
      throw new TokenRejectedError(kid === undefined ? 'the issuer has no signing key' : `no signing key '${kid}' at the issuer`);
    }
    return found;
  }

  return {
    async verify(compactJwt: string): Promise<VerifiedPrincipal> {
      const parts = compactJwt.split('.');
      if (parts.length !== 3) {
        throw new TokenRejectedError('not a JWT');
      }
      const header = decodeJson(parts[0]) as { alg?: unknown; kid?: unknown; typ?: unknown; crit?: unknown };
      // Pinned: `none` and HMAC fail here, before any key is looked at.
      if (header.alg !== 'RS256') {
        throw new TokenRejectedError(`algorithm ${String(header.alg)} is not accepted`);
      }
      if (header.typ !== undefined && !TOKEN_TYPES.includes(String(header.typ).toLowerCase())) {
        throw new TokenRejectedError(`type ${String(header.typ)} is no access token`);
      }
      // What a token calls critical has to be understood, and this
      // verifier understands no extension (RFC 7515 §4.1.11).
      if (header.crit !== undefined) {
        throw new TokenRejectedError('the token names a critical extension this verifier does not know');
      }
      if (header.kid !== undefined && typeof header.kid !== 'string') {
        throw new TokenRejectedError('the token names no key');
      }
      const signed = new TextEncoder().encode(`${parts[0]}.${parts[1]}`);
      const signature = signatureOf(parts[2]!);
      let valid = false;
      for (const { key } of await keysFor(header.kid)) {
        valid ||= await crypto.subtle.verify('RSASSA-PKCS1-v1_5', key, signature, signed);
      }
      if (!valid) {
        throw new TokenRejectedError('the signature does not verify');
      }
      const claims = decodeJson(parts[1]) as Record<string, unknown>;
      if (claims.iss !== options.issuer) {
        throw new TokenRejectedError(`issuer ${String(claims.iss)} is not trusted here`);
      }
      const aud = Array.isArray(claims.aud) ? claims.aud : [claims.aud];
      if (!aud.some(a => typeof a === 'string' && audiences.has(a))) {
        throw new TokenRejectedError(`audience ${JSON.stringify(claims.aud)} is not this node`);
      }
      const seconds = now() / 1000;
      if (typeof claims.exp !== 'number' || claims.exp + skew < seconds) {
        throw new TokenRejectedError('the token has expired');
      }
      if (typeof claims.nbf === 'number' && claims.nbf - skew > seconds) {
        throw new TokenRejectedError('the token is not valid yet');
      }
      // There, as for the Java verifier; when it was issued is no reason to
      // refuse it (RFC 7519 §4.1.6), nbf says from when it counts.
      if (typeof claims.iat !== 'number') {
        throw new TokenRejectedError('the token does not say when it was issued');
      }
      const subject = claims[subjectClaim];
      if (typeof subject !== 'string' || subject === '') {
        throw new TokenRejectedError(`the subject claim '${subjectClaim}' is not a name`);
      }
      return { subject, issuer: options.issuer, scopes: scopesOf(claims, scopePath) };
    },
  };
}

/** `fetch` says only "fetch failed" and keeps the reason, a refused connection say, in `cause`. */
function reasonOf(failed: unknown): string {
  const { message, cause } = failed as { message?: string; cause?: { message?: string; code?: string } };
  const why = cause?.message || cause?.code;
  return `${message ?? String(failed)}${why ? ` (${why})` : ''}`;
}

/** A list is taken as is, a string is split on whitespace, anything else is no scope. */
function scopesOf(claims: Record<string, unknown>, path: string[]): string[] {
  let node: unknown = claims;
  for (const segment of path) {
    node = node && typeof node === 'object' ? (node as Record<string, unknown>)[segment] : undefined;
  }
  if (Array.isArray(node)) {
    return node.filter((s): s is string => typeof s === 'string' && s !== '');
  }
  return typeof node === 'string' ? node.trim().split(/\s+/).filter(s => s) : [];
}

function base64url(segment: string): Uint8Array<ArrayBuffer> {
  const padded = segment.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(segment.length / 4) * 4, '=');
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function signatureOf(segment: string): Uint8Array<ArrayBuffer> {
  try {
    return base64url(segment);
  } catch {
    throw new TokenRejectedError('not a JWT');
  }
}

function decodeJson(segment: string): unknown {
  try {
    const read: unknown = JSON.parse(new TextDecoder().decode(base64url(segment)));
    if (read && typeof read === 'object') {
      return read;
    }
  } catch {
    // said below
  }
  throw new TokenRejectedError('not a JWT');
}
