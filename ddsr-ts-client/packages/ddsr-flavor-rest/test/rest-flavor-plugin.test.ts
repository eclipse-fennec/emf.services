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
import type { RestFlavor, RestOperationFlavor, ServiceOperation } from '@ddsr/model';
import { DdsrServiceError, DdsrTransportError, encodeFailure, encodeResult, newEnvelope, writeStructured } from '@ddsr/client';
import { RestFlavorPlugin } from '../src/rest-flavor-plugin';
import { restDispatcher } from '../src/operation-dispatch';
import { frame } from '../src/rest-streams';

function charge(): { operation: ServiceOperation; flavor: RestFlavor; opFlavor: RestOperationFlavor } {
  const f = DDSRFactory.eINSTANCE;
  const operation = f.createServiceOperation();
  operation.name = 'charge';
  const amount = f.createParameter();
  amount.name = 'amount';
  amount.type = 'double';
  operation.parameters.push(amount);
  const flavor = f.createRestFlavor();
  flavor.name = 'rest';
  flavor.host = 'http://provider.test:9091';
  flavor.basePath = '/payments';
  const opFlavor = f.createRestOperationFlavor();
  opFlavor.name = 'charge';
  opFlavor.method = 'POST';
  opFlavor.path = '/charge';
  opFlavor.operation = operation;
  flavor.operationFlavors.push(opFlavor);
  return { operation, flavor, opFlavor };
}

/** #59: a provider that does not answer is a DdsrTransportError, not a hang. */
describe('RestFlavorPlugin timeouts', () => {
  it('aborts a call that never answers after timeoutMillis', async () => {
    const neverAnswers = ((_url: any, init?: any) => new Promise<Response>((_resolve, reject) => {
      init.signal.addEventListener('abort', () => reject(init.signal.reason));
    })) as typeof fetch;
    const plugin = new RestFlavorPlugin({ fetchFn: neverAnswers, timeoutMillis: 30 });
    const { operation, flavor, opFlavor } = charge();

    const started = Date.now();
    await expect(plugin.invoke(operation, { amount: 1 }, flavor, opFlavor))
      .rejects.toSatisfy((error: unknown) => {
        expect(error).toBeInstanceOf(DdsrTransportError);
        expect((error as Error).message).toContain('timeout');
        return true;
      });
    expect(Date.now() - started).toBeLessThan(2000);
  });

  it('an unreachable peer (fetch rejects) is a transport error too', async () => {
    const refused = (async () => { throw new TypeError('fetch failed'); }) as unknown as typeof fetch;
    const plugin = new RestFlavorPlugin({ fetchFn: refused });
    const { operation, flavor, opFlavor } = charge();

    await expect(plugin.invoke(operation, { amount: 1 }, flavor, opFlavor))
      .rejects.toBeInstanceOf(DdsrTransportError);
  });

  it('an HTTP error answered by the provider is NOT a transport error (no rebind, no retry)', async () => {
    const serverError = (async () => new Response('boom', { status: 500 })) as unknown as typeof fetch;
    const plugin = new RestFlavorPlugin(serverError);
    const { operation, flavor, opFlavor } = charge();

    await expect(plugin.invoke(operation, { amount: 1 }, flavor, opFlavor))
      .rejects.toSatisfy((error: unknown) => {
        expect(error).not.toBeInstanceOf(DdsrTransportError);
        expect((error as Error).message).toContain('500');
        return true;
      });
  });

  it('a status the flavor binds to a declared error is that error', async () => {
    const f = DDSRFactory.eINSTANCE;
    const { operation, flavor, opFlavor } = charge();
    const declined = f.createServiceException();
    declined.name = 'Declined';
    declined.type = 'org.example.Declined';
    const binding = f.createRestExceptionBinding();
    binding.status = 402;
    binding.exception = declined;
    opFlavor.exceptionBindings.push(binding);
    const answers = (async () => new Response('card declined', { status: 402 })) as unknown as typeof fetch;
    const plugin = new RestFlavorPlugin(answers);

    await expect(plugin.invoke(operation, { amount: 1 }, flavor, opFlavor))
      .rejects.toSatisfy((error: unknown) => {
        expect(error).toBeInstanceOf(DdsrServiceError);
        expect(error).not.toBeInstanceOf(DdsrTransportError);
        expect((error as DdsrServiceError).exception.type).toBe('org.example.Declined');
        expect((error as DdsrServiceError).status).toBe(402);
        expect((error as Error).message).toBe('card declined');
        return true;
      });
  });

  it('an unbound status stays a plain error', async () => {
    const answers = (async () => new Response('nope', { status: 409 })) as unknown as typeof fetch;
    const plugin = new RestFlavorPlugin(answers);
    const { operation, flavor, opFlavor } = charge();

    await expect(plugin.invoke(operation, { amount: 1 }, flavor, opFlavor))
      .rejects.toSatisfy((error: unknown) => !(error instanceof DdsrServiceError));
  });

  it('timeoutMillis 0 disables the signal', async () => {
    let seenSignal: unknown = 'unset';
    const answers = (async (_url: any, init?: any) => {
      seenSignal = init?.signal;
      return new Response('<?xml version="1.0"?><x/>', { status: 200, headers: { 'Content-Type': 'application/xml' } });
    }) as typeof fetch;
    const plugin = new RestFlavorPlugin({ fetchFn: answers, timeoutMillis: 0 });
    const { operation, flavor, opFlavor } = charge();

    await plugin.invoke(operation, { amount: 1 }, flavor, opFlavor).catch(() => undefined);
    expect(seenSignal).toBeUndefined();
  });
});

/**
 * Binary mode (#101): the attributes ride as ce-* headers and the body
 * stays exactly the payload it was — which is why the envelope cost
 * nothing over HTTP and must keep costing nothing.
 */
describe('RestFlavorPlugin envelope', () => {
  function recordingFetch(): { fetchFn: typeof fetch; seen: () => Record<string, string> } {
    let headers: Record<string, string> = {};
    const fetchFn = (async (_url: any, init?: any) => {
      headers = { ...(init?.headers ?? {}) };
      return new Response('990.0', { status: 200, headers: { 'Content-Type': 'text/plain' } });
    }) as unknown as typeof fetch;
    return { fetchFn, seen: () => headers };
  }

  it('sends the call as a CloudEvent in binary mode', async () => {
    const { fetchFn, seen } = recordingFetch();
    const plugin = new RestFlavorPlugin({ fetchFn, originLabel: 'probe' });
    const { operation, flavor, opFlavor } = charge();

    await plugin.invoke(operation, { amount: 10 }, flavor, opFlavor);

    const headers = seen();
    expect(headers['ce-specversion']).toBe('1.0');
    expect(headers['ce-type']).toBe('org.eclipse.fennec.services.invoke');
    expect(headers['ce-source']).toBe('/consumer/probe');
    expect(headers['ce-subject']).toBe('charge');
    expect(headers['ce-id']).toBeTruthy();
    expect(headers['ce-datacontenttype'])
      .toBeUndefined();
    expect(headers.Accept)
      .toBe('application/xml');
  });

  it('lets a contract-bound header win over the envelope', async () => {
    const { fetchFn, seen } = recordingFetch();
    const plugin = new RestFlavorPlugin({ fetchFn });
    const f = DDSRFactory.eINSTANCE;
    const { operation, flavor, opFlavor } = charge();
    const binding = f.createRestParameterBinding();
    binding.parameter = operation.parameters[0];
    binding.binding = 'HEADER';
    binding.wireName = 'ce-subject';
    opFlavor.parameterBindings.push(binding);

    await plugin.invoke(operation, { amount: 7 }, flavor, opFlavor);

    expect(seen()['ce-subject'])
      .toBe('7');
  });

  it('notices an answer that correlates with a different call', async () => {
    const wrongAnswer = (async () => new Response('990.0', {
      status: 200,
      headers: { 'Content-Type': 'text/plain', 'ce-correlationid': 'somebody-elses-call' },
    })) as unknown as typeof fetch;
    const complaints: string[] = [];
    const plugin = new RestFlavorPlugin({ fetchFn: wrongAnswer, log: (m) => complaints.push(m) });
    const { operation, flavor, opFlavor } = charge();

    await plugin.invoke(operation, { amount: 1 }, flavor, opFlavor);

    expect(complaints).toHaveLength(1);
    expect(complaints[0]).toContain('somebody-elses-call');
  });
});

/**
 * #146: the call a cross-language trace hangs on. What this side
 * writes is what a Java provider reads back out — the format is W3C,
 * and neither end knows the other's language.
 */
describe('RestFlavorPlugin tracing', () => {
  function watching() {
    const state = { called: undefined as string | undefined, failure: undefined as string | undefined,
      attributes: {} as Record<string, string | undefined>, ended: false };
    const tracer = {
      calling(operation: string, outbound: { set(name: string, value: string): void }) {
        state.called = operation;
        outbound.set('traceparent', '00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01');
        const span: any = {
          attribute(name: string, value?: string) { state.attributes[name] = value; return span; },
          failed(error: unknown) { state.failure = String((error as Error)?.message ?? error); },
          end() { state.ended = true; },
        };
        return span;
      },
      serving() { throw new Error('a consumer calls, it does not serve'); },
    };
    return { state, tracer: tracer as any };
  }

  function recordingFetch(): { fetchFn: typeof fetch; seen: () => Record<string, string> } {
    let headers: Record<string, string> = {};
    const fetchFn = (async (_url: any, init?: any) => {
      headers = { ...(init?.headers ?? {}) };
      return new Response('990.0', { status: 200, headers: { 'Content-Type': 'text/plain' } });
    }) as unknown as typeof fetch;
    return { fetchFn, seen: () => headers };
  }

  it('writes the caller context beside the envelope, and names the contract operation', async () => {
    const { state, tracer } = watching();
    const { fetchFn, seen } = recordingFetch();
    const plugin = new RestFlavorPlugin({ fetchFn, tracer, originLabel: 'ts-consumer' });
    const { operation, flavor, opFlavor } = charge();
    const contract = DDSRFactory.eINSTANCE.createServiceInterface();
    contract.name = 'Payment';
    contract.operations.push(operation);

    await plugin.invoke(operation, { amount: 10 }, flavor, opFlavor);

    expect(seen().traceparent).toBe('00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01');
    expect(seen()['ce-type'])
      .toBe('org.eclipse.fennec.services.invoke');
    expect(state.called).toBe('Payment/charge');
    expect(state.attributes['http.response.status_code']).toBe('200');
    expect(state.ended).toBe(true);
  });

  it('marks a provider that does not answer', async () => {
    const { state, tracer } = watching();
    const refused = (async () => { throw new TypeError('fetch failed'); }) as unknown as typeof fetch;
    const plugin = new RestFlavorPlugin({ fetchFn: refused, tracer });
    const { operation, flavor, opFlavor } = charge();

    await expect(plugin.invoke(operation, { amount: 10 }, flavor, opFlavor))
      .rejects.toBeInstanceOf(DdsrTransportError);

    expect(state.failure).toBe('fetch failed');
    expect(state.ended).toBe(true);
  });
});

/**
 * A provider call carries a token of the provider's audience — never the
 * broker's (SECURITY.md §1, §6); the twin of the Java
 * RestServiceInvokerBearerTest.
 */
describe('RestFlavorPlugin bearer', () => {
  function guarded(): ReturnType<typeof charge> {
    const fixture = charge();
    const f = DDSRFactory.eINSTANCE;
    const requirement = f.createSecurityRequirement();
    requirement.authenticated = true;
    requirement.scopes.push('payment-writer');
    fixture.operation.security = requirement;
    const scheme = f.createBearerTokenScheme();
    scheme.issuer = 'http://localhost:18080/realms/fennec';
    scheme.audiences.push('payments');
    fixture.flavor.securitySchemes.push(scheme);
    return fixture;
  }

  function recording(): { fetchFn: typeof fetch; seen: () => Record<string, string> } {
    let headers: Record<string, string> = {};
    const fetchFn = (async (_url: any, init?: any) => {
      headers = { ...(init?.headers ?? {}) };
      return new Response('990.0', { status: 200, headers: { 'Content-Type': 'text/plain' } });
    }) as unknown as typeof fetch;
    return { fetchFn, seen: () => headers };
  }

  it('asks for a token of the audience the scheme names', async () => {
    const asked: (string | undefined)[] = [];
    const { fetchFn, seen } = recording();
    const plugin = new RestFlavorPlugin({
      fetchFn,
      tokenSupplier: async (audience?: string) => {
        asked.push(audience);
        return `token-for-${audience}`;
      },
    });
    const { operation, flavor, opFlavor } = guarded();

    await plugin.invoke(operation, { amount: 10 }, flavor, opFlavor);

    expect(asked).toEqual(['payments']);
    expect(seen().Authorization).toBe('Bearer token-for-payments');
  });

  it('shows the broker\'s own contracts the broker\'s token, by address', async () => {
    const { fetchFn, seen } = recording();
    const providers = Object.assign(async (audience?: string) => `token-for-${audience}`,
      { brokerAudiences: () => ['payments'] });
    const plugin = new RestFlavorPlugin({ fetchFn, tokenSupplier: providers });
    const { operation, flavor, opFlavor } = guarded();

    await expect(plugin.invoke(operation, { amount: 10 }, flavor, opFlavor)).rejects.toThrow(/audience of its own/);
    plugin.callsBroker(`${flavor.host}/elsewhere`, async () => 'broker-token');
    await expect(plugin.invoke(operation, { amount: 10 }, flavor, opFlavor)).rejects.toThrow(/audience of its own/);

    plugin.callsBroker(flavor.host, async () => 'broker-token');
    await plugin.invoke(operation, { amount: 10 }, flavor, opFlavor);
    expect(seen().Authorization).toBe('Bearer broker-token');
  });

  it('calls what asks for the broker\'s token at the client\'s own broker, wherever it is announced', async () => {
    let called = '';
    const fetchFn = (async (url: string) => {
      called = String(url);
      return new Response('990.0', { status: 200, headers: { 'Content-Type': 'text/plain' } });
    }) as unknown as typeof fetch;
    const tokens = Object.assign(async () => 'broker-token', { brokerAudiences: () => ['payments'] });
    const plugin = new RestFlavorPlugin({ fetchFn });
    const { operation, flavor, opFlavor } = guarded();
    const announced = new URL(flavor.host + (flavor.basePath ?? ''));

    plugin.callsBroker(`http://inside.test:8887${announced.pathname}`, tokens);
    await plugin.invoke(operation, { amount: 10 }, flavor, opFlavor);

    expect(new URL(called).origin).toBe('http://inside.test:8887');
    expect(new URL(called).pathname.startsWith(announced.pathname)).toBe(true);
  });

  it('calls a target without a scheme without a token', async () => {
    const { fetchFn, seen } = recording();
    const plugin = new RestFlavorPlugin({ fetchFn, tokenSupplier: async () => 'broker-token' });
    const { operation, flavor, opFlavor } = charge();

    await plugin.invoke(operation, { amount: 10 }, flavor, opFlavor);

    expect(seen().Authorization).toBeUndefined();
  });

  it('fails a guarded call without a supplier, saying why', async () => {
    const { fetchFn } = recording();
    const plugin = new RestFlavorPlugin({ fetchFn });
    const { operation, flavor, opFlavor } = guarded();

    await expect(plugin.invoke(operation, { amount: 10 }, flavor, opFlavor))
      .rejects.toThrow(/no token supplier/);
  });
});

describe('RestFlavorPlugin API key (#299)', () => {
  function keyed(location?: 'HEADER' | 'QUERY' | 'COOKIE'): ReturnType<typeof charge> {
    const fixture = charge();
    const f = DDSRFactory.eINSTANCE;
    const requirement = f.createSecurityRequirement();
    requirement.authenticated = true;
    fixture.operation.security = requirement;
    const scheme = f.createApiKeyScheme();
    scheme.name = 'api_key';
    scheme.kind = 'API_KEY' as never;
    scheme.parameterName = 'X-API-Key';
    if (location) scheme.in = location as never;
    fixture.flavor.securitySchemes.push(scheme);
    return fixture;
  }

  function recording(): { fetchFn: typeof fetch; seen: () => { url: string; headers: Record<string, string> } } {
    let url = '';
    let headers: Record<string, string> = {};
    const fetchFn = (async (u: any, init?: any) => {
      url = String(u);
      headers = { ...(init?.headers ?? {}) };
      return new Response('990.0', { status: 200, headers: { 'Content-Type': 'text/plain' } });
    }) as unknown as typeof fetch;
    return { fetchFn, seen: () => ({ url, headers }) };
  }

  it('presents the key configured for the host and scheme, in a header by default', async () => {
    const asked: string[] = [];
    const { fetchFn, seen } = recording();
    const plugin = new RestFlavorPlugin({
      fetchFn,
      apiKeys: (host, scheme) => { asked.push(`${host} ${scheme}`); return 'special-key'; },
    });
    const { operation, flavor, opFlavor } = keyed();

    await plugin.invoke(operation, { amount: 10 }, flavor, opFlavor);

    expect(asked).toEqual([`${new URL(seen().url).origin} api_key`]);
    expect(seen().headers['X-API-Key']).toBe('special-key');
    expect(seen().headers.Authorization).toBeUndefined();
  });

  it('puts the key into the query or a cookie when the scheme says so', async () => {
    const query = recording();
    const fixture = keyed('QUERY');
    await new RestFlavorPlugin({ fetchFn: query.fetchFn, apiKeys: () => 'k 1' })
      .invoke(fixture.operation, { amount: 10 }, fixture.flavor, fixture.opFlavor);
    expect(new URL(query.seen().url).searchParams.get('X-API-Key')).toBe('k 1');

    const cookie = recording();
    const c = keyed('COOKIE');
    await new RestFlavorPlugin({ fetchFn: cookie.fetchFn, apiKeys: () => 'k1' })
      .invoke(c.operation, { amount: 10 }, c.flavor, c.opFlavor);
    expect(cookie.seen().headers.Cookie).toBe('X-API-Key=k1');
  });

  it('fails a guarded call without a key, saying why', async () => {
    const { fetchFn } = recording();
    const { operation, flavor, opFlavor } = keyed();

    await expect(new RestFlavorPlugin({ fetchFn, apiKeys: () => undefined })
      .invoke(operation, { amount: 10 }, flavor, opFlavor)).rejects.toThrow(/needs an API key/);
  });
});

// Parameter.delivery = STREAM: many answers to one call, over REST as
// Server-Sent Events (#252).
/** A result document as the CloudEvents message an SSE event carries. */
const ce = (document: string) =>
  new TextDecoder().decode(writeStructured(newEnvelope('org.eclipse.fennec.services.invoke.reply', '/test', 'application/xml'), document));

describe('RestFlavorPlugin and streams', () => {
  const streaming = () => {
    const parts = charge();
    const ticks = DDSRFactory.eINSTANCE.createParameter();
    ticks.name = 'result';
    ticks.type = 'int';
    ticks.upperBound = -1;
    ticks.delivery = 'STREAM';
    parts.operation.returnValue = ticks;
    return parts;
  };
  const sse = (...frames: string[]) => new Response(new ReadableStream({
    start(controller) {
      for (const f of frames) controller.enqueue(new TextEncoder().encode(f));
      controller.close();
    },
  }), { headers: { 'Content-Type': 'text/event-stream' } });

  it('sends nothing before the first value is asked for', async () => {
    let called = false;
    const fetchFn = (async () => { called = true; return sse(frame('end')); }) as unknown as typeof fetch;
    const { operation, flavor, opFlavor } = streaming();
    const values = await new RestFlavorPlugin({ fetchFn }).invoke(operation, { amount: 1 }, flavor, opFlavor);
    expect(called).toBe(false);
    const read = [];
    for await (const value of values as AsyncIterable<unknown>) read.push(value);
    expect(called).toBe(true);
    expect(read).toEqual([]);
  });

  it('reads every value, asking for the stream as Server-Sent Events', async () => {
    let accept: string | undefined;
    const fetchFn = (async (_url: string, init: RequestInit) => {
      accept = (init.headers as Record<string, string>).Accept;
      return sse(frame('value', ce(encodeResult(1))), frame('value', ce(encodeResult(2))), frame('end'));
    }) as unknown as typeof fetch;
    const { operation, flavor, opFlavor } = streaming();
    const values = await new RestFlavorPlugin({ fetchFn }).invoke(operation, { amount: 1 }, flavor, opFlavor);
    const read = [];
    for await (const value of values as AsyncIterable<unknown>) read.push(value);
    expect(read).toEqual([1, 2]);
    expect(accept).toBe('text/event-stream');
  });

  it('a stream that closes without end broke off', async () => {
    const fetchFn = (async () => sse(frame('value', ce(encodeResult(1))))) as unknown as typeof fetch;
    const { operation, flavor, opFlavor } = streaming();
    const values = await new RestFlavorPlugin({ fetchFn }).invoke(operation, { amount: 1 }, flavor, opFlavor);
    const read: unknown[] = [];
    await expect((async () => { for await (const v of values as AsyncIterable<unknown>) read.push(v); })())
      .rejects.toThrow(/broke off/);
    expect(read).toEqual([1]);
  });

  it('an error event fails the stream with what it says', async () => {
    const fetchFn = (async () => sse(frame('error', ce(encodeFailure('the sensor is gone'))))) as unknown as typeof fetch;
    const { operation, flavor, opFlavor } = streaming();
    const values = await new RestFlavorPlugin({ fetchFn }).invoke(operation, { amount: 1 }, flavor, opFlavor);
    await expect((async () => { for await (const _ of values as AsyncIterable<unknown>) { /* none */ } })())
      .rejects.toThrow(/the sensor is gone/);
  });

  it('leaving the loop early closes the connection', async () => {
    let aborted = false;
    const fetchFn = (async (_url: string, init: RequestInit) => {
      init.signal?.addEventListener('abort', () => { aborted = true; });
      return sse(frame('value', ce(encodeResult(1))), frame('value', ce(encodeResult(2))), frame('end'));
    }) as unknown as typeof fetch;
    const { operation, flavor, opFlavor } = streaming();
    const values = await new RestFlavorPlugin({ fetchFn }).invoke(operation, { amount: 1 }, flavor, opFlavor);
    for await (const _ of values as AsyncIterable<unknown>) break;
    expect(aborted).toBe(true);
  });

  it('round-trips through the dispatcher: what it writes, the plugin reads', async () => {
    const { operation, flavor, opFlavor } = streaming();
    let stopped = false;
    const dispatch = restDispatcher(flavor, {
      charge: async function* () {
        try {
          yield 7; yield 8; yield 9;
        } finally {
          stopped = true;
        }
      },
    }, { auth: 'none' });
    const fetchFn = (async () => {
      const answer = await dispatch({ method: 'POST', url: '/payments/charge?amount=1' });
      expect(answer?.contentType).toBe('text/event-stream');
      const frames: string[] = [];
      for await (const f of answer!.events!) frames.push(f);
      return sse(...frames);
    }) as unknown as typeof fetch;
    const values = await new RestFlavorPlugin({ fetchFn }).invoke(operation, { amount: 1 }, flavor, opFlavor);
    const read = [];
    for await (const value of values as AsyncIterable<unknown>) read.push(value);
    expect(read).toEqual([7, 8, 9]);
    expect(stopped).toBe(true);
  });
});
