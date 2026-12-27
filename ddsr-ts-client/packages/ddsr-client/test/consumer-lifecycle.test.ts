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

import { setFlagsFromString } from 'node:v8';
import { runInNewContext } from 'node:vm';
import { describe, expect, it, vi } from 'vitest';
import type { ServiceEvent } from '@ddsr/model';
import { BrokerHttp } from '../src/internal/broker-http';
import { DdsrConsumerImpl } from '../src/internal/consumer-impl';
import { ServiceListenerRegistry } from '../src/internal/service-listener-registry';
import type { DdsrEventSource } from '../src/events/event-source';
import { fingerprint } from '../src/fingerprint/service-description-fingerprint';
import { asRoots, firstOfClass } from '../src/internal/emf-util';
import { deserializeFromXmi } from '../src/xmi/xmi-support';
import { fakeFetch, lookupResultXmi, unregisteringEventXmi } from './fixtures';

const BROKER = 'http://broker.test/ddsr/rest';

function consumerOf(fetchFn: typeof fetch, source?: DdsrEventSource) {
  const listeners = new ServiceListenerRegistry(source, () => undefined);
  return { listeners, consumer: new DdsrConsumerImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }), [], ['REST'], listeners, 'c') };
}

/** An implementation of Payment, and of two versions of a second contract. */
const SEVERAL = lookupResultXmi().replace('serviceInterfaces="/1"', 'serviceInterfaces="/1 /2 /3"').replace('</xmi:XMI>', `
  <services:ServiceInterface name="Plan" version="1.0.0"><operations name="plan"/></services:ServiceInterface>
  <services:ServiceInterface name="Plan" version="2.0.0"><operations name="planLater"/></services:ServiceInterface>
</xmi:XMI>`);

describe('what a consumer holds and what it lets go', () => {
  it('a locator is on the contract that was asked for, in the version that was asked for', async () => {
    const { consumer } = consumerOf(fakeFetch([{ urlIncludes: '/references', body: SEVERAL }]).fetchFn);
    const plan = (await consumer.find('Plan'))[0].serviceInterface;
    expect(plan.version).toBe('1.0.0');
    expect((await consumer.find('Payment'))[0].serviceInterface.name).toBe('Payment');

    const later = asRoots(deserializeFromXmi(SEVERAL)).at(-1) as typeof plan;
    const found = await consumer.find('Plan', undefined, fingerprint(later));
    expect(found[0].serviceInterface.version).toBe('2.0.0');
  });

  it('a locator nobody holds any more is not kept', async () => {
    setFlagsFromString('--expose-gc');
    const collect = runInNewContext('gc') as () => void;
    const { consumer } = consumerOf(fakeFetch([{ urlIncludes: '/references', body: lookupResultXmi() }]).fetchFn);
    const kept = (await consumer.find('Payment'))[0];
    for (let i = 0; i < 20; i++) await consumer.find('Payment');

    await vi.waitFor(() => {
      collect();
      expect(consumer.trackedLocatorCount()).toBe(1);
    }, { timeout: 10_000 });
    expect(consumer.tracked()).toEqual([kept]);
  }, 15_000);

  it('a reference that ended while it was looked up is not handed out', async () => {
    let answer!: (response: Response) => void;
    let asked = 0;
    const fetchFn = (async () => {
      if (asked++ === 0) return new Response(lookupResultXmi('p', 'ref-1'));
      return new Promise<Response>(resolve => { answer = resolve; });
    }) as unknown as typeof fetch;
    const { consumer, listeners } = consumerOf(fetchFn);
    await consumer.find('Payment');

    const looking = consumer.find('Payment');
    await vi.waitFor(() => expect(asked).toBe(2));
    listeners.onEvent(firstOfClass<ServiceEvent>(asRoots(deserializeFromXmi(unregisteringEventXmi('ref-1'))), 'ServiceEvent')!);
    answer(new Response(lookupResultXmi('p', 'ref-1')));

    expect(await looking).toEqual([]);
  });

  it('a lookup under way at close() does not open the event stream again', async () => {
    let answer!: () => void;
    const fetchFn = (() => new Promise<Response>(resolve => {
      answer = () => resolve(new Response(lookupResultXmi()));
    })) as unknown as typeof fetch;
    const open = vi.fn(() => ({ close: async () => undefined }));
    const { consumer, listeners } = consumerOf(fetchFn, { transport: 'test', open });

    const looking = consumer.find('Payment');
    await listeners.close();
    answer();

    expect(await looking).toHaveLength(1);
    expect(open).not.toHaveBeenCalled();
  });

  it('a payload model the broker lacks is said once and does not fail the lookup', async () => {
    const body = lookupResultXmi().replace('<services:ServiceInterface name="Payment" version="1.0.0">',
      '$&<models nsURI="http://example.org/nowhere/1.0" fingerprint="fp1:gone"/>');
    const { consumer } = consumerOf(fakeFetch([
      { urlIncludes: '/references', body }, { urlIncludes: '/models', status: 404 }]).fetchFn);
    const warned = vi.spyOn(console, 'warn').mockImplementation(() => undefined);
    try {
      expect(await consumer.find('Payment')).toHaveLength(1);
      expect(await consumer.find('Payment')).toHaveLength(1);
      expect(warned.mock.calls.flat()).toEqual([expect.stringMatching(/no payload model http:\/\/example.org\/nowhere\/1.0/)]);
    } finally {
      warned.mockRestore();
    }
  });

  it('ending one registration of a listener leaves its others', () => {
    const { consumer, listeners } = consumerOf(fakeFetch([]).fetchFn);
    const listener = () => undefined;
    const end = consumer.addServiceListener('A', undefined, listener);
    consumer.addServiceListener('B', undefined, listener);
    end();
    end();
    expect(listeners.subscribedInterfaces()).toEqual(['B']);
  });
});

describe('a broker that does not answer', () => {
  it('ends the call after the limit, and names the setting', async () => {
    const silent = (() => new Promise<Response>(() => undefined)) as unknown as typeof fetch;
    const broker = new BrokerHttp({ brokerUrl: BROKER, fetchFn: silent, timeoutMillis: 20 });
    await expect(broker.getReferences('Payment')).rejects.toThrow(/within 20ms \(brokerTimeoutMillis\)/);
  });
});
