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

import { describe, expect, it, vi } from 'vitest';
import { DdsrProviderImpl } from '../src/internal/provider-impl';
import { BrokerHttp } from '../src/internal/broker-http';
import { DdsrClientError } from '../src/api/errors';
import { implementationFingerprint } from '../src/fingerprint/service-implementation-fingerprint';
import { fingerprint as sd1 } from '../src/fingerprint/service-description-fingerprint';
import {
  OK_DIAGNOSTIC_XMI,
  errorDiagnosticXmi,
  fakeFetch,
  lookupResultXmi,
  paymentProvider,
} from './fixtures';

const BROKER = 'http://broker.test/ddsr/rest';

const emptyRegistry = '<?xml version="1.0" encoding="UTF-8"?><services:LocalServiceRegistry xmi:version="2.0" '
  + 'xmlns:xmi="http://www.omg.org/XMI" xmlns:services="http://eclipse.org/fennec/services/1.0" name="lookup-result"/>';

describe('DdsrProviderImpl', () => {
  it('publish returns a registration with the broker-assigned reference', async () => {
    const { fetchFn, requests } = fakeFetch([
      { method: 'POST', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
      { urlIncludes: '/references', body: lookupResultXmi('payments-ts', 'ref-77') },
    ]);
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }));
    const fixture = paymentProvider('payments-ts');

    const registration = await provider.publish(fixture.provider, fixture.implementation);

    expect(registration.reference.id).toBe('ref-77');
    expect(registration.diagnostic().severity).toBe('OK');
    expect(provider.registrationOf('ref-77')).toBe(registration);
    // reconnect pre-check + publish roundtrip + discovery roundtrip
    // (the fake's held reference carries no im1 decoration, so the
    // pre-check reports drift and the publish goes through)
    expect(requests.map(r => r.method)).toEqual(['GET', 'POST', 'GET']);
  });

  it('publish is idempotent on reconnect — im1 match skips the roundtrip', async () => {
    const fixture = paymentProvider('payments-ts');
    const localIm1 = implementationFingerprint(fixture.implementation)!;
    // the broker-held reference advertises exactly our im1
    const heldXmi = lookupResultXmi('payments-ts', 'ref-held').replace(
      '<properties xsi:type="services:StringProperty" name="ddsr.fingerprint"',
      `<properties xsi:type="services:StringProperty" name="ddsr.impl.fingerprint" value="${localIm1}"/>` +
      '<properties xsi:type="services:StringProperty" name="ddsr.fingerprint"'
    );
    const { fetchFn, requests } = fakeFetch([
      { urlIncludes: '/references', body: heldXmi },
    ]);
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }));

    const registration = await provider.publish(fixture.provider, fixture.implementation);

    expect(registration.reference.id).toBe('ref-held');
    expect(registration.diagnostic().message).toContain('im1 match');
    // reconnect pre-check only — no publish POST, no discovery GET
    expect(requests.map(r => r.method)).toEqual(['GET']);
  });

  it.each([200, 500])('a reused registration is reported to the broker at once, answered %i', async status => {
    const fixture = paymentProvider('payments-ts');
    const im1 = implementationFingerprint(fixture.implementation)!;
    const { fetchFn, requests } = fakeFetch([
      { method: 'PUT', urlIncludes: '/heartbeat', status, body: status === 200 ? OK_DIAGNOSTIC_XMI : 'down' },
      { urlIncludes: '/references', body: lookupResultXmi('payments-ts', 'ref-held').replace(
        '</references>',
        `<properties xsi:type="services:StringProperty" name="ddsr.impl.fingerprint" value="${im1}"/></references>`) },
    ]);
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }), undefined, 30);

    const registration = await provider.publish(fixture.provider, fixture.implementation);

    // A restarted broker waits for a sign of life, and a lookup is none.
    expect(requests.filter(r => r.method === 'PUT').map(r => r.url))
      .toEqual([`${BROKER}/references/ref-held/heartbeat?intervalSeconds=30`]);
    expect(requests.some(r => r.method === 'POST')).toBe(false);
    expect(provider.registrationOf('ref-held')).toBe(registration);
  });

  it('reconnect with endpoint drift modifies in place — PUT, no POST (#55)', async () => {
    const fixture = paymentProvider('payments-ts');
    // the broker-held reference carries our exact sd1 but no matching im1:
    // same contract, drifted endpoint/properties → row 2 of the check
    const heldXmi = lookupResultXmi('payments-ts', 'ref-held')
      .replace('sd1:0000000000000000000000000000000000000000000000000000000000000000', sd1(fixture.serviceInterface)!);
    const { fetchFn, requests } = fakeFetch([
      { urlIncludes: '/references', body: heldXmi },
      { method: 'PUT', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
    ]);
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }));

    const registration = await provider.publish(fixture.provider, fixture.implementation);

    // pre-check GET, modify PUT, discovery GET — never a publish POST
    expect(requests.map(r => r.method)).toEqual(['GET', 'PUT', 'GET']);
    expect(requests[1].url).toBe(`${BROKER}/implementations`);
    expect(registration.reference.id).toBe('ref-held');
    expect(registration.diagnostic().severity).toBe('OK');
  });

  it('another version under the same provider name is not ours — plain publish, never a modify', async () => {
    const fixture = paymentProvider('payments-ts');
    fixture.implementation.version = '2.0.0';
    // the broker holds our predecessor: same provider name, same contract, version 1.0.0
    const heldXmi = lookupResultXmi('payments-ts', 'ref-v1')
      .replace('sd1:0000000000000000000000000000000000000000000000000000000000000000', sd1(fixture.serviceInterface)!)
      .replace('<implementations name="payments-ts-rest"', '<implementations name="payments-ts-rest" version="1.0.0"');
    const { fetchFn, requests } = fakeFetch([
      { urlIncludes: '/references', body: heldXmi },
      { method: 'POST', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
    ]);
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }));

    await provider.publish(fixture.provider, fixture.implementation);

    expect(requests.map(r => r.method)).toEqual(['GET', 'POST', 'GET']);
  });

  it('a refused modify falls back to publish', async () => {
    const fixture = paymentProvider('payments-ts');
    const heldXmi = lookupResultXmi('payments-ts', 'ref-held')
      .replace('sd1:0000000000000000000000000000000000000000000000000000000000000000', sd1(fixture.serviceInterface)!);
    const { fetchFn, requests } = fakeFetch([
      { urlIncludes: '/references', body: heldXmi },
      { method: 'PUT', urlIncludes: '/implementations', status: 409, body: errorDiagnosticXmi(214, 'contract changed') },
      { method: 'POST', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
    ]);
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }));

    await provider.publish(fixture.provider, fixture.implementation);

    expect(requests.map(r => r.method)).toEqual(['GET', 'PUT', 'POST', 'GET']);
  });

  it('takes its own reference among several implementations of one contract (#412)', async () => {
    const first = paymentProvider('payments-ts');
    const second = paymentProvider('payments-ts');
    second.implementation.name = 'payments-ts-second';
    second.implementation.implementationId = 'ts:payments-ts:second';
    // As the two were published: the broker computes im1 over what it lists.
    const listed = lookupResultXmi('payments-ts', 'ref-first').replace(/<operationFlavors[^>]*\/>/g, '');
    const im1 = (id: string) => `<properties xsi:type="services:StringProperty" name="ddsr.impl.fingerprint" value="${id}"/>`;
    const own = listed.match(/<implementations[\s\S]*<\/implementations>/)![0];
    const both = listed
      .replace('</references>', `${im1(implementationFingerprint(first.implementation)!)}</references>` +
        `<references id="ref-second" provider="/0/@providers.0">${im1(implementationFingerprint(second.implementation)!)}</references>`)
      .replace(own, own + own.replace('payments-ts-rest', 'payments-ts-second').replace('ts:payments-ts:1.0.0', 'ts:payments-ts:second'));
    let published = false;
    const { fetchFn } = fakeFetch([
      { method: 'POST', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
      { method: 'PUT', urlIncludes: '/heartbeat', body: OK_DIAGNOSTIC_XMI },
      { urlIncludes: '/references', body: both },
    ]);
    const beats: string[] = [];
    const provider = new DdsrProviderImpl(new BrokerHttp({
      brokerUrl: BROKER,
      fetchFn: async (input, init) => {
        const url = String(input);
        if (url.includes('/heartbeat')) beats.push(url.split('/references/')[1].split('/')[0]);
        if (init?.method === 'POST') published = true;
        // Nothing is held before the first publish, so the discovery afterwards is what finds it.
        if (!published && url.includes('/references?')) return fakeFetch([{ urlIncludes: '/references', body: emptyRegistry }]).fetchFn(input, init);
        return fetchFn(input, init);
      },
    }));

    await provider.publish(second.provider, second.implementation);
    await provider.publish(first.provider, first.implementation);

    expect(await provider.heartbeatAll(30)).toBe(2);
    expect(beats).toEqual(['ref-second', 'ref-first']);
  });

  it('update() re-sends the implementation as a PUT and keeps the registration', async () => {
    const { fetchFn, requests } = fakeFetch([
      { method: 'POST', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
      { urlIncludes: '/references', body: lookupResultXmi('payments-ts', 'ref-77') },
      { method: 'PUT', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
    ]);
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }));
    const fixture = paymentProvider('payments-ts');
    const registration = await provider.publish(fixture.provider, fixture.implementation);

    const diagnostic = await registration.update();

    expect(diagnostic.severity).toBe('OK');
    const last = requests[requests.length - 1];
    expect(last.method).toBe('PUT');
    expect(last.url).toBe(`${BROKER}/implementations`);
    expect(last.body).toContain('services:ServiceProvider');
    expect(registration.reference.id).toBe('ref-77');
    expect(provider.registrationOf('ref-77')).toBe(registration);
  });

  it('publish throws a DdsrClientError carrying the diagnostic on ERROR', async () => {
    const { fetchFn } = fakeFetch([
      {
        method: 'POST',
        urlIncludes: '/implementations',
        status: 422,
        body: errorDiagnosticXmi(210, 'interface not in catalog'),
      },
    ]);
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }));
    const fixture = paymentProvider();

    await expect(provider.publish(fixture.provider, fixture.implementation))
      .rejects.toSatisfy((error: unknown) => {
        expect(error).toBeInstanceOf(DdsrClientError);
        expect((error as DdsrClientError).diagnostic?.code).toBe(210);
        return true;
      });
  });

  it('publish validates containment before any network call', async () => {
    const { fetchFn, requests } = fakeFetch([]);
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }));
    const a = paymentProvider('a');
    const b = paymentProvider('b');

    await expect(provider.publish(a.provider, b.implementation)).rejects.toThrow(/contained/);
    expect(requests).toHaveLength(0);
  });

  it('withdraw is idempotent and hits POST /implementations/withdraw once', async () => {
    const { fetchFn, requests } = fakeFetch([
      { method: 'POST', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
      { urlIncludes: '/references', body: lookupResultXmi('payments-ts', 'ref-1') },
      { method: 'POST', urlIncludes: '/implementations/withdraw', body: OK_DIAGNOSTIC_XMI },
    ]);
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }));
    const fixture = paymentProvider('payments-ts');
    const registration = await provider.publish(fixture.provider, fixture.implementation);

    const first = await registration.withdraw();
    const second = await registration.withdraw();

    expect(first.severity).toBe('OK');
    expect(second.severity).toBe('OK');
    expect(requests.filter(r => r.url.endsWith('/withdraw'))).toHaveLength(1);
  });

  it('a failed withdraw does not mark the registration withdrawn', async () => {
    let failWithdraw = true;
    const { fetchFn, requests } = fakeFetch([
      { method: 'POST', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
      { urlIncludes: '/references', body: lookupResultXmi('payments-ts', 'ref-1') },
    ]);
    const routedFetch = (async (input: any, init?: any) => {
      if (String(input).endsWith('/withdraw')) {
        const body = failWithdraw
          ? errorDiagnosticXmi(500, 'persist failed')
          : OK_DIAGNOSTIC_XMI;
        const status = failWithdraw ? 503 : 200;
        failWithdraw = false;
        return new Response(body, { status, headers: { 'Content-Type': 'application/xml' } });
      }
      return fetchFn(input, init);
    }) as typeof fetch;

    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn: routedFetch }));
    const fixture = paymentProvider('payments-ts');
    const registration = await provider.publish(fixture.provider, fixture.implementation);

    const failed = await registration.withdraw();
    expect(failed.severity).toBe('ERROR');
    const retried = await registration.withdraw();
    expect(retried.severity).toBe('OK');
    void requests;
  });

  it('withdrawAll withdraws every live registration', async () => {
    const { fetchFn, requests } = fakeFetch([
      { method: 'POST', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
      { urlIncludes: '/references', body: lookupResultXmi('payments-ts', 'ref-1') },
      { method: 'POST', urlIncludes: '/implementations/withdraw', body: OK_DIAGNOSTIC_XMI },
    ]);
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }));
    const fixture = paymentProvider('payments-ts');
    await provider.publish(fixture.provider, fixture.implementation);

    await provider.withdrawAll();
    expect(requests.filter(r => r.url.endsWith('/withdraw'))).toHaveLength(1);
    // second call is a no-op
    await provider.withdrawAll();
    expect(requests.filter(r => r.url.endsWith('/withdraw'))).toHaveLength(1);
  });
  it('heartbeatAll PUTs /references/{id}/heartbeat for every live registration (#52)', async () => {
    const { fetchFn, requests } = fakeFetch([
      { method: 'POST', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
      { urlIncludes: '/references', body: lookupResultXmi('payments-ts', 'ref-77') },
      { method: 'PUT', urlIncludes: '/heartbeat', body: OK_DIAGNOSTIC_XMI },
    ]);
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }));
    const fixture = paymentProvider('payments-ts');
    await provider.publish(fixture.provider, fixture.implementation);

    expect(await provider.heartbeatAll(30)).toBe(1);

    const heartbeat = requests.find(r => r.method === 'PUT');
    expect(heartbeat?.url).toBe(`${BROKER}/references/ref-77/heartbeat?intervalSeconds=30`);
    expect(heartbeat?.body).toBeUndefined();
  });

  it('a registration the broker lost is published again and the handle follows (#52)', async () => {
    // A stateful broker: `held` is what it lists, a publish assigns `assignNext`.
    const state = { held: 'ref-before-restart' as string | undefined, assignNext: 'ref-before-restart' };
    const methods: string[] = [];
    const fetchFn = (async (input: any, init?: any) => {
      const url = String(input);
      const method = init?.method ?? 'GET';
      methods.push(method);
      const xml = (body: string, status = 200) =>
        new Response(body, { status, headers: { 'Content-Type': 'application/xml' } });
      if (method === 'POST' && url.endsWith('/implementations')) {
        state.held = state.assignNext;
        return xml(OK_DIAGNOSTIC_XMI);
      }
      if (method === 'PUT' && url.includes('/heartbeat')) {
        return state.held && url.includes(`/references/${state.held}/heartbeat`)
          ? xml(OK_DIAGNOSTIC_XMI)
          : xml(errorDiagnosticXmi(212, 'no live registration'), 404);
      }
      if (method === 'GET' && url.includes('/references')) {
        return xml(state.held ? lookupResultXmi('payments-ts', state.held) : '');
      }
      return new Response('no route', { status: 500 });
    }) as typeof fetch;
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }));
    const fixture = paymentProvider('payments-ts');
    const registration = await provider.publish(fixture.provider, fixture.implementation);
    expect(registration.reference.id).toBe('ref-before-restart');
    methods.length = 0;

    // Broker restart: it holds nothing of ours any more and will assign a new id.
    state.held = undefined;
    state.assignNext = 'ref-after-restart';

    expect(await provider.heartbeatAll(30)).toBe(1);

    expect(methods).toEqual(['PUT', 'GET', 'POST', 'GET', 'PUT']);
    expect(registration.reference.id).toBe('ref-after-restart');
    expect(provider.registrationOf('ref-after-restart')).toBe(registration);
    expect(provider.registrationOf('ref-before-restart')).toBeUndefined();
  });

  it('a withdrawn registration stops heartbeating (#52)', async () => {
    const { fetchFn, requests } = fakeFetch([
      { method: 'POST', urlIncludes: '/implementations/withdraw', body: OK_DIAGNOSTIC_XMI },
      { method: 'POST', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
      { urlIncludes: '/references', body: lookupResultXmi('payments-ts', 'ref-77') },
      { method: 'PUT', urlIncludes: '/heartbeat', body: OK_DIAGNOSTIC_XMI },
    ]);
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }));
    const fixture = paymentProvider('payments-ts');
    const registration = await provider.publish(fixture.provider, fixture.implementation);
    await registration.withdraw();

    expect(await provider.heartbeatAll(30)).toBe(0);
    expect(requests.filter(r => r.method === 'PUT')).toHaveLength(0);
    expect(provider.registrationOf('ref-77')).toBeUndefined();
  });

  /** A broker that lists what is published, and lets a test hold back one publish. */
  function statefulBroker() {
    const broker = { held: undefined as string | undefined, next: 'ref-1', posts: [] as string[], hold: undefined as Promise<void> | undefined };
    const fetchFn = (async (input: any, init?: any) => {
      const url = String(input);
      const method = init?.method ?? 'GET';
      const xml = (body: string, status = 200) => new Response(body, { status, headers: { 'Content-Type': 'application/xml' } });
      if (method === 'POST') {
        broker.posts.push(url.slice(BROKER.length));
        if (url.includes('/withdraw')) {
          const known = broker.held !== undefined;
          broker.held = undefined;
          return known ? xml(OK_DIAGNOSTIC_XMI) : xml(errorDiagnosticXmi(212, 'not published'), 404);
        }
        await broker.hold;
        broker.held = broker.next;
        return xml(OK_DIAGNOSTIC_XMI);
      }
      if (url.includes('/heartbeat')) {
        return broker.held && url.includes(`/${broker.held}/`) ? xml(OK_DIAGNOSTIC_XMI) : xml(errorDiagnosticXmi(212, 'gone'), 404);
      }
      return xml(broker.held ? lookupResultXmi('payments-ts', broker.held) : '');
    }) as typeof fetch;
    return { broker, http: new BrokerHttp({ brokerUrl: BROKER, fetchFn }) };
  }

  it('says its heartbeat interval with the publish, and nothing when it sends no heartbeat', async () => {
    for (const [seconds, path] of [[30, '/implementations?heartbeatIntervalSeconds=30'], [0, '/implementations']] as const) {
      const { broker, http } = statefulBroker();
      const fixture = paymentProvider('payments-ts');
      await new DdsrProviderImpl(http, undefined, seconds).publish(fixture.provider, fixture.implementation);
      expect(broker.posts).toEqual([path]);
    }
  });

  it('a withdrawal while a heartbeat publishes again has the last word', async () => {
    const { broker, http } = statefulBroker();
    const provider = new DdsrProviderImpl(http);
    const fixture = paymentProvider('payments-ts');
    const registration = await provider.publish(fixture.provider, fixture.implementation);
    broker.held = undefined; // the broker restarted
    broker.next = 'ref-2';
    let goOn!: () => void;
    broker.hold = new Promise(resolve => { goOn = resolve; });

    const beating = provider.heartbeatAll(30);
    await vi.waitFor(() => expect(broker.posts).toHaveLength(2));
    const withdrawing = registration.withdraw();
    goOn();

    expect((await withdrawing).severity).toBe('OK');
    await beating;
    expect(broker.held).toBeUndefined();
    expect(broker.posts.at(-1)).toBe('/implementations/withdraw');
    expect(provider.published()).toEqual([]);
  });

  it('withdrawing what the broker no longer holds is done, and no heartbeat brings it back', async () => {
    const { broker, http } = statefulBroker();
    const provider = new DdsrProviderImpl(http);
    const fixture = paymentProvider('payments-ts');
    const registration = await provider.publish(fixture.provider, fixture.implementation);
    broker.held = undefined;

    await registration.withdraw();

    expect(await provider.heartbeatAll(30)).toBe(0);
    expect(broker.held).toBeUndefined();
  });
});
