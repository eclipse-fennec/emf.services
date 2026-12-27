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

import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { FlavorPlugin } from '../src/api/flavor-plugin';
import { BrokerHttp } from '../src/internal/broker-http';
import { DdsrClientImpl } from '../src/internal/ddsr-client-impl';
import {
  RENEW_BEFORE_SECONDS, clientCredentials, isUnderBroker, providerToken, withBearer, type TokenSupplier,
} from '../src/internal/bearer-token';
import type { ServiceFlavor, ServiceOperation } from '@ddsr/model';

/**
 * The calling half of bearer authentication (SECURITY.md §4), held to
 * the same expectations as the Java `ClientCredentialsTokensTest` and
 * `RestTransportAuthorizationTest`.
 */

interface Seen {
  url: string;
  headers: Headers;
  body?: string;
}

function recordingFetch(seen: Seen[], answer: () => Response): typeof fetch {
  return (async (input: RequestInfo | URL, init?: RequestInit) => {
    seen.push({ url: String(input), headers: new Headers(init?.headers), body: init?.body as string | undefined });
    return answer();
  }) as typeof fetch;
}

function tokenEndpoint(seen: Seen[], state: { issued: number; status: number; expiresIn: number }): typeof fetch {
  return recordingFetch(seen, () => state.status === 200
    ? new Response(JSON.stringify({ access_token: `token-${++state.issued}`, expires_in: state.expiresIn }), { status: 200 })
    : new Response('{"error":"invalid_client"}', { status: state.status }));
}

describe('withBearer', () => {
  it('puts the token on the call and keeps the other headers', async () => {
    const seen: Seen[] = [];
    const wrapped = withBearer(recordingFetch(seen, () => new Response('')), async () => 't0k3n');

    await wrapped('http://broker.test/ddsr/rest/catalog', { headers: { Accept: 'application/xml' } });

    expect(seen[0].headers.get('Authorization')).toBe('Bearer t0k3n');
    expect(seen[0].headers.get('Accept')).toBe('application/xml');
  });

  it('is the plain fetch without a supplier', () => {
    const inner = recordingFetch([], () => new Response(''));
    expect(withBearer(inner, undefined)).toBe(inner);
  });

  it('rides on every broker call of BrokerHttp', async () => {
    const seen: Seen[] = [];
    const broker = new BrokerHttp({
      brokerUrl: 'http://broker.test/ddsr/rest',
      fetchFn: recordingFetch(seen, () => new Response('<xmi:XMI xmlns:xmi="http://www.omg.org/XMI"/>', { status: 200 })),
      tokenSupplier: async () => 't0k3n',
    });

    await broker.getCatalogEntry('Payment').catch(() => undefined);
    await broker.heartbeat('ref-1', 30).catch(() => undefined);

    expect(seen).not.toHaveLength(0);
    expect(seen.every((call) => call.headers.get('Authorization') === 'Bearer t0k3n')).toBe(true);
  });
});

describe('clientCredentials', () => {
  const options = (fetchFn: typeof fetch, now: () => number) => ({
    tokenUri: 'http://idp.test/token', clientId: 'payments-node', clientSecret: 's3cr3t', fetchFn, now,
  });

  it('authenticates with Basic and asks for its scope', async () => {
    const seen: Seen[] = [];
    const state = { issued: 0, status: 200, expiresIn: 300 };
    const tokens = clientCredentials({ ...options(tokenEndpoint(seen, state), () => 0), scope: 'provider consumer' });

    expect(await tokens()).toBe('token-1');
    expect(seen[0].headers.get('Authorization')).toBe(`Basic ${btoa('payments-node:s3cr3t')}`);
    expect(seen[0].body).toBe('grant_type=client_credentials&scope=provider+consumer');
  });

  it('reuses a token until shortly before it expires', async () => {
    const seen: Seen[] = [];
    const state = { issued: 0, status: 200, expiresIn: 300 };
    let now = 0;
    const tokens = clientCredentials(options(tokenEndpoint(seen, state), () => now));

    expect(await tokens()).toBe('token-1');
    now = (300 - RENEW_BEFORE_SECONDS - 1) * 1000;
    expect(await tokens()).toBe('token-1');
    now += 1000;
    expect(await tokens()).toBe('token-2');
  });

  it('lets concurrent callers share one request', async () => {
    const seen: Seen[] = [];
    const state = { issued: 0, status: 200, expiresIn: 300 };
    const tokens = clientCredentials(options(tokenEndpoint(seen, state), () => 0));

    const all = await Promise.all([tokens(), tokens(), tokens()]);

    expect(all).toEqual(['token-1', 'token-1', 'token-1']);
    expect(seen).toHaveLength(1);
  });

  it('keeps one token per audience, the broker\'s apart from a provider\'s', async () => {
    const seen: Seen[] = [];
    const state = { issued: 0, status: 200, expiresIn: 300 };
    const tokens = clientCredentials({ ...options(tokenEndpoint(seen, state), () => 0), scope: 'ddsr-broker' });

    const broker = await tokens();
    const provider = await tokens('payments');

    expect(broker).not.toBe(provider);
    expect(seen.map((call) => call.body)).toEqual([
      'grant_type=client_credentials&scope=ddsr-broker',
      'grant_type=client_credentials&scope=payments',
    ]);
    expect(await tokens('payments')).toBe(provider);
    expect(await tokens()).toBe(broker);
    expect(seen).toHaveLength(2);
  });

  it('reports a refusal with the reason and never the secret', async () => {
    const state = { issued: 0, status: 401, expiresIn: 300 };
    const tokens = clientCredentials(options(tokenEndpoint([], state), () => 0));

    const failure = await tokens().then(() => undefined, (error: Error) => error);

    expect(failure?.message).toContain('401');
    expect(failure?.message).toContain('invalid_client');
    expect(failure?.message).not.toContain('s3cr3t');
  });
});

describe('providerToken', () => {
  const asked: Array<string | undefined> = [];
  const tokens: TokenSupplier = async (audience) => {
    asked.push(audience);
    return `for-${audience}`;
  };
  tokens.brokerAudiences = () => ['ddsr-broker', 'openid'];

  const record = { name: 'record', security: { authenticated: true, scopes: [] } } as unknown as ServiceOperation;
  const version = { name: 'version' } as unknown as ServiceOperation;
  const flavor = (...audiences: string[]): ServiceFlavor =>
    ({ securitySchemes: [{ issuer: 'http://issuer.test', audiences }] }) as unknown as ServiceFlavor;

  beforeEach(() => { asked.length = 0; });

  it('is one of the audience the provider names, never the broker\'s', async () => {
    expect(await providerToken(flavor('ledger'), record, tokens)).toBe('for-ledger');
    expect(await providerToken(flavor('ddsr-broker', 'ledger'), record, tokens)).toBe('for-ledger');
    expect(asked).toEqual(['ledger', 'ledger']);
  });

  it('is not asked for when only the broker\'s audience is announced', async () => {
    await expect(providerToken(flavor('ddsr-broker'), record, tokens)).rejects.toThrow(/audience of its own/);
    expect(await providerToken(flavor('ddsr-broker'), version, tokens)).toBeUndefined();
    expect(asked).toEqual([]);
  });

  it('is said once per provider when an open operation goes without one', async () => {
    const warned = vi.spyOn(console, 'warn').mockImplementation(() => undefined);
    const quiet = { ...flavor(), name: 'quiet-controller' } as unknown as ServiceFlavor;
    await providerToken(quiet, version, tokens);
    await providerToken(quiet, version, tokens);
    await providerToken(flavor('ledger'), version, tokens);
    expect(warned).toHaveBeenCalledTimes(1);
    expect(warned.mock.calls[0]?.[0]).toMatch(/quiet-controller.*without an audience/);
    warned.mockRestore();
  });

  it('is not asked for without an audience, or for one that is several scopes', async () => {
    await expect(providerToken(flavor(), record, tokens)).rejects.toThrow(/names no audience/);
    await expect(providerToken(flavor(' '), record, tokens)).rejects.toThrow(/names no audience/);
    await expect(providerToken(flavor('ledger ddsr-broker'), record, tokens)).rejects.toThrow(/is not called/);
    expect(asked).toEqual([]);
  });

  it('knows the broker\'s audiences from the scope, or from the token the broker was shown', async () => {
    const claims = btoa(JSON.stringify({ aud: ['ddsr-broker', 'account'] })).replace(/=+$/, '');
    const fetchFn = (async () => new Response(JSON.stringify({ access_token: `e30.${claims}.c2ln` }))) as typeof fetch;
    const options = { tokenUri: 'http://idp.test/token', clientId: 'a', clientSecret: 'b', fetchFn };

    expect(clientCredentials({ ...options, scope: 'ddsr-broker  openid' }).brokerAudiences?.())
      .toEqual(['ddsr-broker', 'openid']);
    const defaults = clientCredentials(options);
    expect(defaults.brokerAudiences?.()).toEqual([]);
    await defaults();
    expect(defaults.brokerAudiences?.()).toEqual(['ddsr-broker', 'account']);
  });
});

describe('isUnderBroker', () => {
  it('is the same origin and a path at or below the broker\'s', () => {
    const broker = 'http://broker.test:8887/ddsr/rest';
    expect(isUnderBroker('http://broker.test:8887/ddsr/rest/conditions/a', broker)).toBe(true);
    expect(isUnderBroker('http://broker.test:9091/ddsr/rest/conditions', broker)).toBe(false);
    expect(isUnderBroker('http://broker.test:8887/ddsr/restless', broker)).toBe(false);
    expect(isUnderBroker('http://broker.test:8887/ddsr/rest/../../other', broker)).toBe(false);
    expect(isUnderBroker('http://broker.test:8887/ddsr/rest/%2e%2e/other', broker)).toBe(false);
  });
});

describe('a client', () => {
  it('tells every plugin where its broker is and which token it is shown', async () => {
    const told: unknown[] = [];
    const plugin = (name: string): FlavorPlugin => ({
      flavorKind: name, canHandle: () => false, invoke: async () => undefined,
      callsBroker: (brokerUrl, tokenSupplier) => { told.push([name, brokerUrl, tokenSupplier]); },
    });
    const tokenSupplier: TokenSupplier = async () => 't0k3n';
    const client = DdsrClientImpl.create({
      brokerUrl: 'http://broker.test/ddsr/rest', tokenSupplier, flavorPlugins: [plugin('REST')],
      sessionIntervalSeconds: 0, providerHeartbeatSeconds: 0, fetchFn: async () => new Response(''),
    });
    client.flavorAvailable(plugin('MQTT'));

    expect(told).toEqual([
      ['REST', 'http://broker.test/ddsr/rest', tokenSupplier],
      ['MQTT', 'http://broker.test/ddsr/rest', tokenSupplier],
    ]);
    await client.close();
  });
});
