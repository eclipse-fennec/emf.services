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


import { describe, expect, it } from 'vitest';
import { DDSRFactory } from '@ddsr/model';
import type { Diagnostic, ServiceFlavor, ServiceInterface, ServiceOperation } from '@ddsr/model';
import type { CallSpan, CallTracer, TraceCarrier } from '@ddsr/telemetry';
import { LocalCalls, callerIdentity } from '../src/local/local-calls';
import { LOCAL_PROPERTY, LocalEndpoints, localKeyOf, stampLocal, type LocalEndpoint } from '../src/local/local-endpoints';
import { DdsrClientError, DdsrServiceError, DdsrTransportError } from '../src/api/errors';
import { ServiceLocatorImpl } from '../src/proxy/service-locator-impl';
import type { FlavorPlugin } from '../src/api/flavor-plugin';
import { DdsrProviderImpl } from '../src/internal/provider-impl';
import { BrokerHttp } from '../src/internal/broker-http';
import { propertyOf } from '../src/properties';
import { toArray } from '../src/internal/emf-util';
import { OK_DIAGNOSTIC_XMI, errorDiagnosticXmi, fakeFetch, lookupResultXmi, paymentProvider } from './fixtures';

const f = DDSRFactory.eINSTANCE;

function operationOf(contract: ServiceInterface, name: string): ServiceOperation {
  return toArray<ServiceOperation>(contract.operations).find(op => op.name === name)!;
}

/** The Payment fixture, served here under the key `k1` by the given object. */
function served(service: object, endpoints = new LocalEndpoints()) {
  const fixture = paymentProvider('payments-ts');
  const endpoint: LocalEndpoint = { key: 'k1', service };
  stampLocal(fixture.implementation, endpoint.key);
  endpoints.add(endpoint);
  const flavors = toArray<ServiceFlavor>(fixture.implementation.flavors);
  return { ...fixture, endpoints, endpoint, flavors };
}

function guard(operation: ServiceOperation, flavor: ServiceFlavor, ...scopes: string[]): void {
  const requirement = f.createSecurityRequirement();
  requirement.authenticated = true;
  requirement.scopes.push(...scopes);
  operation.security = requirement;
  const scheme = f.createBearerTokenScheme();
  scheme.issuer = 'http://localhost:18080/realms/fennec';
  scheme.audiences.push('payments');
  flavor.securitySchemes.push(scheme);
}

interface Recorded { kind: 'calling' | 'serving'; name: string; attributes: Record<string, string>; parent?: string; failed?: unknown; ended: boolean }

/** A tracer that writes a context on the way out and reads it on the way in, like a W3C propagator. */
function recordingTracer(): { tracer: CallTracer; spans: Recorded[] } {
  const spans: Recorded[] = [];
  const span = (recorded: Recorded): CallSpan => {
    spans.push(recorded);
    const handle: CallSpan = {
      attribute(name, value) { if (value !== undefined) recorded.attributes[name] = value; return handle; },
      failed(error) { recorded.failed = error; },
      end() { recorded.ended = true; },
    };
    return handle;
  };
  return {
    spans,
    tracer: {
      calling(name: string, outbound: TraceCarrier) {
        outbound.set('traceparent', `trace-of-${name}`);
        return span({ kind: 'calling', name, attributes: {}, ended: false });
      },
      serving(name: string, inbound: TraceCarrier) {
        return span({ kind: 'serving', name, attributes: {}, parent: inbound.get('traceparent'), ended: false });
      },
    },
  };
}

describe('LocalCalls (#341)', () => {
  it('reaches an implementation whose key is served here, and no other', () => {
    const { implementation, flavors, endpoints, serviceInterface } = served({});
    const calls = new LocalCalls({ endpoints });
    const charge = operationOf(serviceInterface, 'charge');

    expect(calls.reaches(implementation, flavors, charge)).toBe(true);
    stampLocal(implementation, 'served-elsewhere');
    expect(calls.reaches(implementation, flavors, charge)).toBe(false);
  });

  it('leaves a guarded operation to the wire without an identity to show', () => {
    const { implementation, flavors, endpoints, serviceInterface } = served({});
    const charge = operationOf(serviceInterface, 'charge');
    guard(charge, flavors[0], 'payment-writer');

    expect(new LocalCalls({ endpoints }).reaches(implementation, flavors, charge)).toBe(false);
    const identity = async () => ({ subject: 'node', issuer: 'i', scopes: ['payment-writer'] });
    expect(new LocalCalls({ endpoints, identity }).reaches(implementation, flavors, charge)).toBe(true);
  });

  it('calls the service with the arguments in the order of the contract', async () => {
    const seen: unknown[][] = [];
    const { implementation, flavors, endpoints, serviceInterface } = served({
      charge(amount: number, accountId?: string) { seen.push([amount, accountId]); return 990; },
    });

    const answer = await new LocalCalls({ endpoints })
      .invoke(implementation, flavors, operationOf(serviceInterface, 'charge'), { accountId: 'a-1', amount: 10 });

    expect(answer).toBe(990);
    expect(seen).toEqual([[10, 'a-1']]);
  });

  it('copies model objects in and out, as a transport would', async () => {
    let received: unknown;
    const kept = f.createDiagnostic();
    kept.message = 'kept by the service';
    const { implementation, flavors, endpoints, serviceInterface } = served({
      getBalance(accountId: unknown) { received = accountId; return kept; },
    });
    const sent = f.createDiagnostic();
    sent.message = 'sent by the caller';

    const answer = await new LocalCalls({ endpoints })
      .invoke(implementation, flavors, operationOf(serviceInterface, 'getBalance'), { accountId: sent }) as Diagnostic;

    expect(received).not.toBe(sent);
    expect((received as Diagnostic).message).toBe('sent by the caller');
    expect(answer).not.toBe(kept);
    expect(answer.message).toBe('kept by the service');
  });

  it('traces one call as a calling and a serving span sharing its context', async () => {
    const { tracer, spans } = recordingTracer();
    const { implementation, flavors, endpoints, serviceInterface } = served({ getBalance: () => 1000 });

    await new LocalCalls({ endpoints, tracer })
      .invoke(implementation, flavors, operationOf(serviceInterface, 'getBalance'), {});

    expect(spans.map(s => s.kind)).toEqual(['calling', 'serving']);
    expect(spans.every(s => s.name === 'Payment/getBalance' && s.ended)).toBe(true);
    expect(spans.every(s => s.attributes['fennec.flavor'] === 'LOCAL')).toBe(true);
    expect(spans[1].parent).toBe('trace-of-Payment/getBalance');
  });

  it('checks the roles of this runtime before the service is asked', async () => {
    let called = false;
    const { implementation, flavors, endpoints, serviceInterface } = served({ charge: () => { called = true; return 1; } });
    const charge = operationOf(serviceInterface, 'charge');
    guard(charge, flavors[0], 'payment-writer', 'payment-auditor');
    const audiences: (string | undefined)[] = [];
    const identity = async (audience: string | undefined) => {
      audiences.push(audience);
      return { subject: 'node', issuer: 'i', scopes: ['payment-writer'] };
    };

    const failure = await new LocalCalls({ endpoints, identity })
      .invoke(implementation, flavors, charge, { amount: 1 }).catch((e: unknown) => e);

    expect(failure).toBeInstanceOf(DdsrClientError);
    expect((failure as Error).message).toBe('403 charge needs payment-auditor');
    expect(audiences).toEqual(['payments']);
    expect(called).toBe(false);
  });

  it('takes its identity from its own token, checked by its own verifier', async () => {
    const asked: (string | undefined)[] = [];
    const identity = callerIdentity(
      async (audience) => { asked.push(audience); return 'token-of-payments'; },
      { verify: async (token) => ({ subject: token, issuer: 'i', scopes: ['payment-writer'] }) });
    const { implementation, flavors, endpoints, serviceInterface } = served({ charge: () => 5 });
    const charge = operationOf(serviceInterface, 'charge');
    guard(charge, flavors[0], 'payment-writer');

    expect(await new LocalCalls({ endpoints, identity }).invoke(implementation, flavors, charge, { amount: 1 })).toBe(5);
    expect(asked).toEqual(['payments']);
  });

  it('fails as a 401 when the identity does not verify', async () => {
    const { implementation, flavors, endpoints, serviceInterface } = served({ charge: () => 5 });
    const charge = operationOf(serviceInterface, 'charge');
    guard(charge, flavors[0], 'payment-writer');
    const identity = async () => { throw new Error('expired'); };

    const failure = await new LocalCalls({ endpoints, identity })
      .invoke(implementation, flavors, charge, { amount: 1 }).catch((e: unknown) => e);

    expect((failure as Error).message).toMatch(/^401 charge/);
  });

  it('hands a declared error over as DdsrServiceError', async () => {
    class InsufficientFunds extends Error {}
    const { implementation, flavors, endpoints, serviceInterface } = served({
      charge() { throw new InsufficientFunds('only 3 left'); },
    });
    const charge = operationOf(serviceInterface, 'charge');
    const exception = f.createServiceException();
    exception.name = 'InsufficientFunds';
    exception.type = 'payments.InsufficientFunds';
    charge.exceptions.push(exception);

    const failure = await new LocalCalls({ endpoints })
      .invoke(implementation, flavors, charge, { amount: 1 }).catch((e: unknown) => e);

    expect(failure).toBeInstanceOf(DdsrServiceError);
    expect((failure as DdsrServiceError).exception).toBe(exception);
    expect((failure as Error).message).toBe('only 3 left');
  });

  it('hands a stream over value by value, copied', async () => {
    const value = f.createDiagnostic();
    value.message = 'one';
    const { implementation, flavors, endpoints, serviceInterface } = served({
      async *getBalance() { yield value; yield value; },
    });
    const operation = operationOf(serviceInterface, 'getBalance');
    const returned = f.createParameter();
    returned.name = 'result';
    returned.upperBound = -1;
    returned.delivery = 'STREAM' as never;
    operation.returnValue = returned;

    const answer = await new LocalCalls({ endpoints }).invoke(implementation, flavors, operation, {});
    const values: Diagnostic[] = [];
    for await (const each of answer as AsyncIterable<Diagnostic>) values.push(each);

    expect(values.map(v => v.message)).toEqual(['one', 'one']);
    expect(values[0]).not.toBe(value);
  });

  it('is a transport failure when the endpoint went away during the call', async () => {
    const { implementation, flavors, endpoints, endpoint, serviceInterface } = served({ getBalance: () => 1 });
    const calls = new LocalCalls({ endpoints });
    endpoints.remove(endpoint);

    const failure = await calls.invoke(implementation, flavors, operationOf(serviceInterface, 'getBalance'), {})
      .catch((e: unknown) => e);

    expect(failure).toBeInstanceOf(DdsrTransportError);
  });

  it('is what a locator asks first, and the wire again once the endpoint is gone', async () => {
    const { implementation, flavors, endpoints, endpoint, serviceInterface } = served({ getBalance: () => 'local' });
    const overTheWire: FlavorPlugin = {
      flavorKind: 'REST',
      canHandle: () => true,
      invoke: async () => 'remote',
    };
    const reference = f.createServiceReference();
    reference.id = 'ref-1';
    const locator = new ServiceLocatorImpl(reference, implementation, serviceInterface, flavors, [overTheWire],
      undefined, new LocalCalls({ endpoints }));
    flavors[0].operationFlavors.push(Object.assign(f.createRestOperationFlavor(), {
      name: 'getBalance', path: '/balance', operation: operationOf(serviceInterface, 'getBalance'),
    }));

    expect(await locator.invoke('getBalance')).toBe('local');
    endpoints.remove(endpoint);
    expect(await locator.invoke('getBalance')).toBe('remote');
  });
});

describe('DdsrProviderImpl publishing what it serves (#341)', () => {
  const BROKER = 'http://broker.test/ddsr/rest';

  it('stamps a fresh key, offers the object under it and stops after the withdrawal', async () => {
    const { fetchFn } = fakeFetch([
      { method: 'POST', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
      { method: 'DELETE', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
      { urlIncludes: '/references', body: lookupResultXmi('payments-ts', 'ref-1') },
    ]);
    const endpoints = new LocalEndpoints();
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }), endpoints);
    const fixture = paymentProvider('payments-ts');
    const service = { getBalance: () => 1 };

    const registration = await provider.publish(fixture.provider, fixture.implementation, { serves: service });

    const key = localKeyOf(fixture.implementation);
    expect(key).toBeDefined();
    expect(propertyOf(fixture.implementation, LOCAL_PROPERTY)).toBe(key);
    expect(endpoints.get(key)?.service).toBe(service);

    await registration.withdraw();
    expect(endpoints.get(key)).toBeUndefined();
  });

  it('offers nothing when the broker refuses the publication', async () => {
    const { fetchFn } = fakeFetch([
      { method: 'POST', urlIncludes: '/implementations', body: errorDiagnosticXmi(203, 'ambiguous') },
      { urlIncludes: '/references', body: lookupResultXmi('payments-ts', 'ref-1') },
    ]);
    const endpoints = new LocalEndpoints();
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }), endpoints);
    const fixture = paymentProvider('payments-ts');

    await expect(provider.publish(fixture.provider, fixture.implementation, { serves: {} })).rejects.toThrow();
    expect(endpoints.keys()).toEqual([]);
  });

  it('offers nothing without an object to serve', async () => {
    const { fetchFn } = fakeFetch([
      { method: 'POST', urlIncludes: '/implementations', body: OK_DIAGNOSTIC_XMI },
      { urlIncludes: '/references', body: lookupResultXmi('payments-ts', 'ref-1') },
    ]);
    const endpoints = new LocalEndpoints();
    const provider = new DdsrProviderImpl(new BrokerHttp({ brokerUrl: BROKER, fetchFn }), endpoints);
    const fixture = paymentProvider('payments-ts');

    await provider.publish(fixture.provider, fixture.implementation);
    expect(localKeyOf(fixture.implementation)).toBeUndefined();
    expect(endpoints.keys()).toEqual([]);
  });
});
