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
import { DDSRFactory, DDSRPackage, ParameterBinding } from '@ddsr/model';
import type { Parameter, RestFlavor, RestOperationFlavor, ServiceOperation, ServiceProvider } from '@ddsr/model';
import { DdsrClientError, DdsrTransportError } from '@ddsr/client';
import { restDispatcher, writeAnswer } from '../src/operation-dispatch';
import type { AnswerSink, DispatchRequest, OperationTarget } from '../src/operation-dispatch';
import { RestFlavorPlugin } from '../src/rest-flavor-plugin';
import type { RestFlavorPluginOptions } from '../src/rest-flavor-plugin';
import { eventsOf } from '../src/rest-streams';

const f = DDSRFactory.eINSTANCE;

interface Slot { name?: string; type?: string; model?: boolean; many?: boolean; at?: ParameterBinding; optional?: boolean;
  defaultValue?: string; delivery?: 'STREAM' | 'BROADCAST' }

function slot(said: Slot): Parameter {
  const parameter = f.createParameter();
  parameter.name = said.name ?? 'result';
  if (said.type) parameter.type = said.type;
  if (said.model) parameter.eType = DDSRPackage.eINSTANCE.getEClassifier('ServiceProvider') as never;
  if (said.many) parameter.upperBound = -1;
  if (said.optional) parameter.optional = true;
  if (said.defaultValue) parameter.defaultValue = said.defaultValue;
  if (said.delivery) parameter.delivery = said.delivery;
  return parameter;
}

/** One contract operation at `/s/<path>`, with its parameters where they are said to travel. */
function serving(path: string, parameters: Slot[], result?: Slot, method = 'POST'):
    { operation: ServiceOperation; flavor: RestFlavor; opFlavor: RestOperationFlavor } {
  const operation = f.createServiceOperation();
  operation.name = 'ask';
  if (result) operation.returnValue = slot(result);
  const flavor = f.createRestFlavor();
  flavor.name = 'rest';
  flavor.host = 'http://provider.test';
  flavor.basePath = '/s';
  const opFlavor = f.createRestOperationFlavor();
  opFlavor.name = 'ask';
  opFlavor.method = method as never;
  opFlavor.path = path;
  opFlavor.operation = operation;
  for (const said of parameters) {
    const parameter = slot(said);
    operation.parameters.push(parameter);
    if (said.at !== undefined) {
      const binding = f.createRestParameterBinding();
      binding.parameter = parameter;
      binding.binding = said.at;
      opFlavor.parameterBindings.push(binding);
    }
  }
  flavor.operationFlavors.push(opFlavor);
  return { operation, flavor, opFlavor };
}

/** A fetch that asks the dispatcher of the same flavor. */
function through(flavor: RestFlavor, target: OperationTarget, seen: DispatchRequest[] = []): typeof fetch {
  const dispatch = restDispatcher(flavor, target);
  return (async (url: string, init: RequestInit) => {
    const request = { method: init.method!, url: new URL(url).pathname + new URL(url).search,
      headers: init.headers as Record<string, string>, body: init.body as string | undefined };
    seen.push(request);
    const answer = (await dispatch(request))!;
    return new Response(answer.status === 204 ? null : answer.body,
      { status: answer.status, headers: { 'Content-Type': answer.contentType } });
  }) as unknown as typeof fetch;
}

function call(parts: ReturnType<typeof serving>, args: Record<string, unknown>, options: RestFlavorPluginOptions):
    Promise<unknown> {
  return new RestFlavorPlugin(options).invoke(parts.operation, args, parts.flavor, parts.opFlavor);
}

const answering = (body: BodyInit | null, init: ResponseInit) =>
  ({ fetchFn: (async () => new Response(body, init)) as unknown as typeof fetch });

function provider(name: string): ServiceProvider {
  const made = f.createServiceProvider();
  made.name = name;
  return made;
}

describe('an answer over REST is the value its contract declares', () => {
  it.each([
    ['double', 990.5, 990.5], ['int', 7, 7], ['long', 12n, 12], ['boolean', false, false], ['string', '7', '7'],
  ])('a %s', async (type, answer, expected) => {
    const parts = serving('/a', [], { type });
    expect(await call(parts, {}, { fetchFn: through(parts.flavor, { ask: () => answer }) })).toBe(expected);
  });

  it('several plain values, null among them, and bytes', async () => {
    const numbers = serving('/a', [], { type: 'long', many: true });
    expect(await call(numbers, {}, { fetchFn: through(numbers.flavor, { ask: () => [3, null, 3] }) }))
      .toEqual([3, null, 3]);
    const bytes = serving('/a', [], { type: 'byte', many: true });
    expect(await call(bytes, {}, { fetchFn: through(bytes.flavor, { ask: () => new Uint8Array([1, 255]) }) }))
      .toEqual([1, -1]);
  });

  it('no bytes are not the same as none, in both directions', async () => {
    const parts = serving('/a', [{ name: 'key', type: 'byte', many: true, at: ParameterBinding.QUERY, optional: true }],
      { type: 'byte', many: true });
    const echo = { fetchFn: through(parts.flavor, { ask: (key: unknown) => key }) };
    expect(await call(parts, { key: new Uint8Array() }, echo)).toEqual([]);
    expect(await call(parts, {}, echo)).toBeUndefined();
    expect(await call(parts, { key: new Uint8Array([1, 255]) }, echo)).toEqual([1, -1]);
  });

  it('no content is no value, whatever its content type says', async () => {
    const none = { status: 204, headers: { 'Content-Type': 'application/json' } };
    expect(await call(serving('/a', [], { type: 'string' }), {}, answering(null, none))).toBeUndefined();
    expect(await call(serving('/a', [], { type: 'string', many: true }), {},
      answering(null, { status: 204, headers: { 'Content-Type': 'text/plain' } }))).toEqual([]);
  });

  it('text that is no such value, or an encoding nobody here reads, is an error', async () => {
    const parts = serving('/a', [], { type: 'int' });
    await expect(call(parts, {}, answering('many', { headers: { 'Content-Type': 'text/plain' } })))
      .rejects.toThrow(/is not a int/);
    await expect(call(parts, {}, answering('x', { headers: { 'Content-Type': 'application/x-protobuf' } })))
      .rejects.toThrow(/answered in application\/x-protobuf, which this client cannot read/);
  });
});

describe('an argument over REST arrives, or the call is refused', () => {
  it('several model objects bound to the body are one ServiceInvocation', async () => {
    const parts = serving('/a', [{ name: 'them', model: true, many: true, at: ParameterBinding.BODY }], { type: 'string' });
    const names = (them: ServiceProvider[]) => them.map(one => one.name).join();
    const seen: DispatchRequest[] = [];
    const fetchFn = through(parts.flavor, { ask: names as never }, seen);

    expect(await call(parts, { them: [provider('a'), provider('b')] }, { fetchFn })).toBe('a,b');
    expect(await call(parts, { them: provider('c') }, { fetchFn })).toBe('c');
    expect(seen[0].body).toContain('ServiceInvocation');
  });

  it('the only model argument no binding places is the body, one or several', async () => {
    const names = (them: ServiceProvider | ServiceProvider[], why: string) =>
      `${[them].flat().map(one => one.name).join()} ${why}`;
    for (const many of [false, true]) {
      const parts = serving('/a', [{ name: 'them', model: true, many }, { name: 'why', type: 'string' }],
        { type: 'string' });
      const seen: DispatchRequest[] = [];
      const fetchFn = through(parts.flavor, { ask: many ? names as never : (() => 'one') }, seen);
      expect(await call(parts, { them: many ? [provider('a'), provider('b')] : provider('a'), why: 'so' }, { fetchFn }))
        .toBe(many ? 'a,b so' : 'one');
      expect(String(seen[0].body).includes('ServiceInvocation')).toBe(many);
    }
  });

  it('one model object bound to the body stays the document it was', async () => {
    const parts = serving('/a', [{ name: 'it', model: true, at: ParameterBinding.BODY }], { type: 'string' });
    const seen: DispatchRequest[] = [];
    await call(parts, { it: provider('a') }, { fetchFn: through(parts.flavor, { ask: () => 'ok' }, seen) });
    expect(seen[0].body).toContain('<services:ServiceProvider');
  });

  it('a plain value bound to the body is refused, as in Java', async () => {
    const parts = serving('/a', [{ name: 'text', type: 'string', at: ParameterBinding.BODY }]);
    await expect(call(parts, { text: 'x' }, answering('', {}))).rejects.toThrow(/'text' of ask is bound to the body/);
  });

  it('two model objects no binding places are refused', async () => {
    const parts = serving('/a', [{ name: 'a', model: true }, { name: 'b', model: true }]);
    await expect(call(parts, { a: provider('a'), b: provider('b') }, answering('', {}))).rejects.toThrow(/one body/);
  });

  it.each([[undefined, /needs a value for 'id'/], ['', /needs a value/], ['..', /'\.\.' cannot be the 'id'/], ['.', /cannot be/]])(
    'a path value %j is refused', async (id, reason) => {
      const parts = serving('/{id}/b', [{ name: 'id', type: 'string', at: ParameterBinding.PATH }]);
      await expect(call(parts, { id }, answering('', {}))).rejects.toThrow(reason);
    });

  it('a header argument left out is no header', async () => {
    const parts = serving('/a', [{ name: 'who', type: 'string', at: ParameterBinding.HEADER, optional: true }], { type: 'string' });
    const seen: DispatchRequest[] = [];
    await call(parts, { who: undefined }, { fetchFn: through(parts.flavor, { ask: () => 'ok' }, seen) });
    expect(seen[0].headers).not.toHaveProperty('who');
  });

  it('a long beyond what a number holds goes out exactly from a bigint, and not from a number', async () => {
    const parts = serving('/{id}', [{ name: 'id', type: 'long', at: ParameterBinding.PATH }], { type: 'string' });
    const seen: DispatchRequest[] = [];
    const fetchFn = (async (url: string) => { seen.push({ method: 'POST', url }); return new Response('ok'); }) as never;
    await call(parts, { id: 9007199254740993n }, { fetchFn });
    expect(seen[0].url).toBe('http://provider.test/s/9007199254740993');
    await expect(call(parts, { id: 2 ** 53 }, { fetchFn })).rejects.toThrow(/pass a bigint/);
  });

  it('a model for an operation that takes other encodings than XML is refused', async () => {
    const parts = serving('/a', [{ name: 'it', model: true, at: ParameterBinding.BODY }]);
    parts.opFlavor.consumes.push('application/x-protobuf');
    await expect(call(parts, { it: provider('a') }, answering('', {}))).rejects.toThrow(/writes XML only/);
  });
});

describe('a request nobody can read is the caller\'s error', () => {
  const parts = () => serving('/{id}', [
    { name: 'id', type: 'string', at: ParameterBinding.PATH },
    { name: 'times', type: 'int', at: ParameterBinding.QUERY, defaultValue: '3' },
  ], { type: 'string' }, 'GET');
  const echo = { ask: (id: string, times: number) => `${id}*${times}` };

  it.each(['/s/%zz', '/s/a?times=12abc', '/s/a?times=', '/s/a?times=9999999999'])('%s is a 400', async url => {
    expect((await restDispatcher(parts().flavor, echo)({ method: 'GET', url }))!.status).toBe(400);
  });

  it('a body that is no document is a 400', async () => {
    const several = serving('/a', [{ name: 'them', model: true, many: true, at: ParameterBinding.BODY }]);
    expect((await restDispatcher(several.flavor, { ask: () => 1 })({ method: 'POST', url: '/s/a', body: '<no' }))!.status)
      .toBe(400);
  });

  it('an argument left out is the default the contract declares', async () => {
    const dispatch = restDispatcher(parts().flavor, echo);
    expect((await dispatch({ method: 'GET', url: '/s/a' }))!.body).toBe('a*3');
    expect((await dispatch({ method: 'GET', url: '/s/a?times=5' }))!.body).toBe('a*5');
  });

  it('a value the implementation returns against its contract is a 500', async () => {
    const number = serving('/a', [], { type: 'int' }, 'GET');
    expect((await restDispatcher(number.flavor, { ask: () => 'x' })({ method: 'GET', url: '/s/a' }))!.status).toBe(500);
  });
});

describe('a call without an answer', () => {
  it('that got no connection, or may be repeated, says so', async () => {
    const refused = Object.assign(new TypeError('fetch failed'), { cause: { code: 'ECONNREFUSED', syscall: 'connect' } });
    const reset = Object.assign(new TypeError('fetch failed'), { cause: { code: 'ECONNRESET', syscall: 'read' } });
    const failing = (error: Error) => ({ fetchFn: (async () => { throw error; }) as unknown as typeof fetch });
    const outcome = (method: string, error: Error) =>
      call(serving('/a', [], undefined, method), {}, failing(error)).catch(e => e as DdsrTransportError);

    expect(await outcome('POST', refused)).toMatchObject({ repeatable: true });
    expect(await outcome('GET', reset)).toMatchObject({ repeatable: true });
    const lost = await outcome('POST', reset) as DdsrTransportError;
    expect(lost.repeatable).toBe(false);
    expect(lost.message).toMatch(/may have been carried out/);
  });

  it('also when the answer began and never ended', async () => {
    const parts = serving('/a', [], { type: 'string' });
    const fetchFn = (async (_url: string, init: RequestInit) => new Response(new ReadableStream({
      start(controller) {
        controller.enqueue(new TextEncoder().encode('some'));
        init.signal!.addEventListener('abort', () => controller.error(init.signal!.reason));
      },
    }))) as unknown as typeof fetch;
    await expect(call(parts, {}, { fetchFn, timeoutMillis: 20 })).rejects.toBeInstanceOf(DdsrTransportError);
  });

  it('a redirect is not followed, and named', async () => {
    let redirect: unknown;
    const fetchFn = (async (_url: string, init: RequestInit) => {
      redirect = init.redirect;
      return new Response(null, { status: 307, headers: { Location: 'http://elsewhere.test/' } });
    }) as unknown as typeof fetch;
    await expect(call(serving('/a', []), {}, { fetchFn })).rejects.toThrow(/does not follow/);
    expect(redirect).toBe('manual');
  });
});

describe('streams that go quiet, grow or are left', () => {
  const quiet = (signals: AbortSignal[]) => (async (_url: string, init: RequestInit) => {
    signals.push(init.signal!);
    return new Response(new ReadableStream({
      start(controller) { init.signal!.addEventListener('abort', () => controller.error(init.signal!.reason)); },
    }));
  }) as unknown as typeof fetch;

  it('a connection without a sign of life is given up', async () => {
    vi.useFakeTimers();
    try {
      const values = await call(serving('/a', [], { type: 'int', many: true, delivery: 'STREAM' }), {},
        { fetchFn: quiet([]) }) as AsyncIterable<unknown>;
      const failure = values[Symbol.asyncIterator]().next().catch(error => error);
      await vi.advanceTimersByTimeAsync(15_000);
      expect(await failure).toBeInstanceOf(DdsrTransportError);
      expect(String(await failure)).toMatch(/no sign of life within 15000ms/);
    } finally {
      vi.useRealTimers();
    }
  });

  it('an event beyond the limit ends the stream and names the setting', async () => {
    const endless = (async function* () { for (;;) yield new TextEncoder().encode('data: 0123456789'); })();
    await expect(eventsOf(endless, 100).next()).rejects.toThrow(/maxEventSize/);
    const lines = (async function* () { for (;;) yield new TextEncoder().encode('data: 0123456789\n'); })();
    await expect(eventsOf(lines, 100).next()).rejects.toBeInstanceOf(DdsrClientError);
  });

  /** A response that can be closed. */
  function sink(): AnswerSink & { close(): void; ended: Promise<void> } {
    let close!: () => void;
    let end!: () => void;
    return {
      writeHead: () => undefined, write: () => true, end: () => end(),
      once: (event, listener) => { if (event === 'close') close = listener; },
      close: () => close(), ended: new Promise(resolve => { end = resolve; }),
    };
  }

  it('a receiver of a quiet broadcast is gone when its connection closes, and the source with the last', async () => {
    let returned!: () => void;
    const over = new Promise<void>(resolve => { returned = resolve; });
    let asked!: () => void;
    const started = new Promise<void>(resolve => { asked = resolve; });
    const source = {
      [Symbol.asyncIterator]: () => ({
        next: () => { asked(); return new Promise<IteratorResult<number>>(() => undefined); },
        return: async () => { returned(); throw new Error('the cleanup fails'); },
      }),
    };
    const said: string[] = [];
    const parts = serving('/a', [], { type: 'int', many: true, delivery: 'BROADCAST' }, 'GET');
    const dispatch = restDispatcher(parts.flavor, { ask: () => source }, { log: m => said.push(m) });
    const response = sink();
    const written = writeAnswer((await dispatch({ method: 'GET', url: '/s/a' }))!, response);
    await started;

    response.close();

    await over;
    await written;
    await vi.waitFor(() => expect(said.join()).toMatch(/the cleanup fails/));
  });
});
