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
 * The calling half of bearer authentication (SECURITY.md §4), the twin
 * of the Java `TokenSupplier` and its client-credentials implementation.
 *
 * A token goes to the broker and nowhere else: `withBearer` wraps only
 * the broker's own fetch (BrokerHttp, the event stream), never the one a
 * flavor plugin invokes providers with. A token minted for the broker's
 * audience must not reach a provider, where it could be replayed.
 */

import type { ServiceFlavor, ServiceOperation } from '@ddsr/model';
import { DdsrClientError } from '../api/errors.js';
import { toArray } from './emf-util.js';
import { apiKeyScheme, bearerScheme, demandsAuthentication } from './security-requirements.js';

/**
 * Where a node gets its tokens; called on every call. Without an
 * audience it answers the broker's token; with one, a token of that
 * target (SECURITY.md §1) — a provider must not receive a token it could
 * replay against the broker. A supplier with one fixed token has the
 * broker's: do not give it to a flavor plugin.
 */
export interface TokenSupplier {
  (audience?: string): Promise<string>;
  /**
   * The audiences the token for the broker is asked for with, or carries:
   * no provider is shown a token of one of them, whatever it announces
   * (`providerToken`).
   */
  brokerAudiences?: () => readonly string[];
}

/**
 * The token a call to a provider carries — the one rule every flavor
 * plugin asks, the twin of the Java `ProviderTokens` (SECURITY.md §7b).
 *
 * What a provider announces is its own statement, so it does not decide
 * alone what this node hands over: a token is asked for only for an
 * audience the provider names, never for the one this node shows its
 * broker. An audience is one name; one with white space in it would ask
 * the identity provider for several scopes. A guarded operation there is
 * no token for fails here, before anything is sent; an open one is called
 * without a token.
 */
export async function providerToken(flavor: ServiceFlavor, operation: ServiceOperation,
  tokens: TokenSupplier | undefined): Promise<string | undefined> {
  const scheme = bearerScheme(flavor);
  if (!scheme) {
    return undefined;
  }
  // An API key is another way in, so no token is no failure there.
  const demanded = demandsAuthentication(operation) && !apiKeyScheme(flavor);
  const announced = toArray<string>(scheme.audiences).map(audience => audience?.trim()).filter(audience => audience);
  const brokers = tokens?.brokerAudiences?.() ?? [];
  const audience = announced.find(name => !/\s/.test(name) && !brokers.includes(name));
  const token = tokens && audience ? await tokens(audience) : undefined;
  if (token) {
    return token;
  }
  if (!demanded) {
    if (!audience && brokers.length > 0) {
      sayWithheld(flavor, scheme.issuer, announced);
    }
    return undefined;
  }
  if (!tokens || audience) {
    throw new DdsrClientError(`'${operation.name}' needs a bearer token of ${scheme.issuer}, and this node has no`
      + ' token supplier for providers');
  }
  if (announced.length === 0) {
    throw new DdsrClientError(`'${operation.name}' is not called: the provider announces a bearer scheme of`
      + ` ${scheme.issuer} that names no audience, so no token can be asked for that is good only there — the`
      + ' provider has to name the audience it verifies (audiences)');
  }
  throw new DdsrClientError(`'${operation.name}' is not called: the provider announces ${announced.join(', ')} as its`
    + ` audience, and this node shows a token of ${brokers.join(', ')} to its own broker. The provider has to name`
    + ' one audience of its own (audiences); a contract served beside the broker is called with the broker\'s token'
    + ' when the path of its address is under the one of the client\'s brokerUrl');
}

/** What was said already; no more of it than a node has providers of this kind. */
const said = new Set<string>();
const MOST_SAID = 256;

/** The provider sees an anonymous caller, and nobody there can tell why. */
function sayWithheld(flavor: ServiceFlavor, issuer: string | undefined, announced: readonly string[]): void {
  const provider = (flavor.eContainer?.() as { name?: string } | null | undefined)?.name ?? flavor.name;
  const key = `${provider} ${issuer} ${announced.join(',')}`;
  if (said.size >= MOST_SAID || said.has(key)) {
    return;
  }
  said.add(key);
  console.warn(`[DDSR] calls to ${provider} carry no token: it announces a bearer scheme of ${issuer}`
    + (announced.length === 0 ? ' without an audience' : ` with no audience of its own (${announced.join(', ')})`)
    + ', so its operations that demand no caller see an anonymous one');
}

/**
 * Where a call goes: to the announced address, but for a contract that
 * asks for the token of this node's own broker, and for no other, to that
 * broker itself. A broker announces its public address, and a node beside
 * it may use another one; the token must not follow whatever address a
 * document names. The twin of the Java `RestTransport.addressOf`.
 */
export function atOwnBroker(url: string, flavor: ServiceFlavor, brokerUrl: string,
  tokens: TokenSupplier | undefined): string {
  const audiences = toArray<string>(bearerScheme(flavor)?.audiences).map(audience => audience?.trim());
  const brokers = tokens?.brokerAudiences?.() ?? [];
  if (audiences.length === 0 || !audiences.every(audience => brokers.includes(audience))) {
    return url;
  }
  try {
    const announced = new URL(url);
    const here = new URL(brokerUrl).origin + announced.pathname + announced.search;
    return isUnderBroker(here, brokerUrl) ? here : url;
  } catch {
    return url;
  }
}

/**
 * Whether an address is the broker's: same origin and a path at or below
 * the broker's own. `URL` has resolved `..` before this looks.
 */
export function isUnderBroker(target: string, brokerUrl: string): boolean {
  try {
    const url = new URL(target);
    const broker = new URL(brokerUrl);
    const base = broker.pathname.replace(/\/+$/, '');
    return url.origin === broker.origin && (url.pathname === base || url.pathname.startsWith(`${base}/`));
  } catch {
    return false;
  }
}

/** The token on every call through `inner`; without a supplier, `inner` itself. */
export function withBearer(inner: typeof fetch, tokens?: TokenSupplier): typeof fetch {
  if (!tokens) {
    return inner;
  }
  return (async (input: RequestInfo | URL, init?: RequestInit) => {
    const headers = new Headers(init?.headers);
    headers.set('Authorization', `Bearer ${await tokens()}`);
    return inner(input, { ...init, headers });
  }) as typeof fetch;
}

export interface ClientCredentialsOptions {
  /** The identity provider's token endpoint. */
  tokenUri: string;
  /** The node's client id — its identity. */
  clientId: string;
  clientSecret: string;
  /** Space-separated scopes; empty asks for the client's defaults. */
  scope?: string;
  /** Injectable transport seam (tests). */
  fetchFn?: typeof fetch;
  /** Injectable clock in milliseconds (tests). */
  now?: () => number;
}

/** How long before its expiry a token is replaced — the Java supplier's margin. */
export const RENEW_BEFORE_SECONDS = 30;

/** How long the token endpoint may take — the Java supplier's limit. */
const TOKEN_TIMEOUT_MILLIS = 10_000;

/**
 * A node's token by the OAuth 2.0 client-credentials grant: fetched on
 * first use, kept, fetched again shortly before it expires. Concurrent
 * callers share one request. The client authenticates with HTTP Basic,
 * like the Java supplier, and a refusal reports the provider's reason,
 * never the secret.
 */
export function clientCredentials(options: ClientCredentialsOptions): TokenSupplier {
  const fetchFn = options.fetchFn ?? globalThis.fetch.bind(globalThis);
  const now = options.now ?? Date.now;
  const basic = btoa(`${encodeURIComponent(options.clientId)}:${encodeURIComponent(options.clientSecret)}`);
  const scope = options.scope?.trim() ?? '';
  // One token per scope asked for — the configured one for the broker,
  // one per provider audience — like the Java supplier.
  const held = new Map<string, { token: string; renewAt: number }>();
  const pending = new Map<string, Promise<string>>();

  async function fetchToken(scope: string): Promise<string> {
    const body = new URLSearchParams({ grant_type: 'client_credentials' });
    if (scope) {
      body.set('scope', scope);
    }
    let response: Response;
    try {
      response = await fetchFn(options.tokenUri, {
        method: 'POST',
        headers: {
          Authorization: `Basic ${basic}`,
          'Content-Type': 'application/x-www-form-urlencoded',
          Accept: 'application/json',
        },
        body: body.toString(),
        signal: AbortSignal.timeout(TOKEN_TIMEOUT_MILLIS),
      });
    } catch (error) {
      throw new Error(`no bearer token: ${options.tokenUri} is not reachable (${String(error)})`);
    }
    const text = await response.text();
    if (response.status !== 200) {
      throw new Error(`no bearer token: ${options.tokenUri} answered ${response.status} ${text}`);
    }
    const answer = JSON.parse(text) as { access_token?: string; expires_in?: number };
    if (!answer.access_token) {
      throw new Error(`no bearer token: ${options.tokenUri} answered without an access_token`);
    }
    const lifetime = typeof answer.expires_in === 'number' ? answer.expires_in : 60;
    const margin = lifetime > 2 * RENEW_BEFORE_SECONDS ? RENEW_BEFORE_SECONDS : lifetime / 2;
    for (const [name, old] of held) {
      // The broker's stays: it says which audiences are the broker's.
      if (name && old.renewAt <= now()) held.delete(name);
    }
    held.set(scope, { token: answer.access_token, renewAt: now() + (lifetime - margin) * 1000 });
    return answer.access_token;
  }

  // A target's token asks for the scope of the audience's name, which the
  // identity provider maps to that audience (Keycloak: an optional client
  // scope with an audience mapper).
  const supplier: TokenSupplier = (audience?: string) => {
    const wanted = audience?.trim() || scope;
    const current = held.get(wanted);
    if (current !== undefined && now() < current.renewAt) {
      return Promise.resolve(current.token);
    }
    let request = pending.get(wanted);
    if (!request) {
      request = fetchToken(wanted).finally(() => pending.delete(wanted));
      pending.set(wanted, request);
    }
    return request;
  };
  // The configured scopes; without any the identity provider decides what
  // the broker's token is good for, and the token says it.
  supplier.brokerAudiences = () => {
    if (scope) {
      return scope.split(/\s+/);
    }
    const broker = held.get('');
    return broker ? audiencesOf(broker.token) : [];
  };
  return supplier;
}

/** The `aud` of a JWT; none for a token this node cannot read. */
function audiencesOf(token: string): string[] {
  try {
    const claims = JSON.parse(atob((token.split('.')[1] ?? '').replace(/-/g, '+').replace(/_/g, '/'))) as { aud?: unknown };
    return [claims.aud].flat().filter((audience): audience is string => typeof audience === 'string');
  } catch {
    return [];
  }
}
