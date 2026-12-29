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

import { createServer, Socket } from 'node:net';
import type { AddressInfo } from 'node:net';
import { describe, expect, it, vi } from 'vitest';
import { DDSRFactory } from '@ddsr/model';
import type { MessagingFlavor, ServiceOperation } from '@ddsr/model';
import { DdsrTransportError, newEnvelope, readStructured, writeStructured } from '@ddsr/client';
import { AmqpClient, connectAmqp } from '../src/amqp-client';
import { MqttEventSource } from '../src/mqtt-event-source';
import { MqttFlavorPlugin } from '../src/mqtt-flavor-plugin';
import type { MqttFlavorPluginOptions } from '../src/mqtt-flavor-plugin';
import { MqttOperationServer } from '../src/mqtt-operation-server';
import { connectMqtt, encodeBroadcast, encodeRequest } from '../src/mqtt-rpc';
import type { MqttRpcClientLike } from '../src/mqtt-rpc';

// What happens to calls, streams and events when a messaging broker is
// away, slow or one of several, and when somebody leaves or closes.

const f = DDSRFactory.eINSTANCE;
const quiet = { log: () => undefined };
const A = 'tcp://a:1883';
const B = 'tcp://b:1883';

function flavorOf(delivery: 'VALUE' | 'STREAM' | 'BROADCAST', broker = A, type = 'int'): { flavor: MessagingFlavor; op: ServiceOperation } {
  const op = f.createServiceOperation();
  op.name = 'read';
  const result = f.createParameter();
  result.name = 'result';
  result.type = type;
  if (delivery !== 'VALUE') {
    result.upperBound = -1;
    result.delivery = delivery;
  }
  op.returnValue = result;
  const flavor = f.createMessagingFlavor();
  flavor.kind = 'MQTT';
  flavor.brokers.push(broker);
  flavor.channel = 'x';
  const operationFlavor = f.createMessagingOperationFlavor();
  operationFlavor.name = 'read';
  operationFlavor.operation = op;
  flavor.operationFlavors.push(operationFlavor);
  return { flavor, op };
}

/** One messaging broker per URL, routing exact topics and one trailing `+`. */
class Net {
  readonly brokers = new Map<string, Set<{ topics: Set<string>; heard: Array<(topic: string, payload: Uint8Array) => void> }>>();
  readonly said: string[] = [];

  readonly connect = (url: string): MqttRpcClientLike => {
    const me = { topics: new Set<string>(), heard: [] as Array<(topic: string, payload: Uint8Array) => void> };
    const peers = this.brokers.get(url) ?? new Set();
    this.brokers.set(url, peers.add(me));
    return {
      on: (_event, listener) => me.heard.push(listener),
      subscribeAsync: async topic => me.topics.add(topic),
      unsubscribeAsync: async topic => me.topics.delete(topic),
      publishAsync: async (topic, payload) => {
        const bytes = typeof payload === 'string' ? new TextEncoder().encode(payload) : payload;
        this.said.push(readStructured(bytes).attributes.extensions.replysession ?? 'message');
        queueMicrotask(() => {
          for (const peer of peers) {
            const hears = [...peer.topics].some(filter => filter === topic
              || (filter.endsWith('/+') && topic.startsWith(filter.slice(0, -1)) && !topic.slice(filter.length - 1).includes('/')));
            if (hears) for (const listener of peer.heard) listener(topic, bytes);
          }
        });
      },
      endAsync: async () => { peers.delete(me); },
    };
  };

  listeners(url: string, topic: string): number {
    return [...this.brokers.get(url) ?? []].filter(peer => peer.topics.has(topic)).length;
  }
}

/** An MQTT client whose broker is away: nothing it is asked to do gets done. */
const away = (parts: Partial<MqttRpcClientLike> = {}): MqttRpcClientLike => ({
  on: () => undefined,
  subscribeAsync: async () => undefined,
  unsubscribeAsync: () => new Promise(() => undefined),
  publishAsync: () => new Promise(() => undefined),
  endAsync: async () => undefined,
  ...parts,
});

const call = (plugin: MqttFlavorPlugin, one: { flavor: MessagingFlavor; op: ServiceOperation }): Promise<unknown> =>
  plugin.invoke(one.op, {}, one.flavor, one.flavor.operationFlavors[0]);
const valuesOf = async (plugin: MqttFlavorPlugin, one: { flavor: MessagingFlavor; op: ServiceOperation }) =>
  (await call(plugin, one) as AsyncIterable<unknown>)[Symbol.asyncIterator]();
const failureOf = (work: Promise<unknown>): Promise<DdsrTransportError> =>
  work.then(value => { throw new Error(`no failure but ${String(value)}`); }, error => error);

async function serve(net: Net, one: { flavor: MessagingFlavor }, read: () => unknown, url = A): Promise<MqttOperationServer> {
  const server = new MqttOperationServer(one.flavor, { read }, { ...quiet, clientFactory: () => net.connect(url) });
  await server.start();
  return server;
}

describe('a call over messaging', () => {
  it('ends at its limit when the broker takes nothing, and nothing is left unhandled', async () => {
    const plugin = new MqttFlavorPlugin({ ...quiet, timeoutMs: 20, clientFactory: () => away() });
    const failure = await failureOf(call(plugin, flavorOf('VALUE')));
    expect(failure).toBeInstanceOf(DdsrTransportError);
    expect(failure.message).toMatch(/timed out after 20ms.*may have been carried out/);
    expect(failure.repeatable).toBe(false);
  });

  it('that never got as far as being sent may be made again', async () => {
    const publishAsync = vi.fn(async () => undefined);
    let subscribed!: () => void;
    const plugin = new MqttFlavorPlugin({ ...quiet, timeoutMs: 20, clientFactory: () => away({
      publishAsync, subscribeAsync: () => new Promise<void>(resolve => { subscribed = resolve; }) }) });
    expect((await failureOf(call(plugin, flavorOf('VALUE')))).repeatable).toBe(true);
    // Not sent afterwards either, when nobody waits any more.
    subscribed();
    await new Promise(resolve => setImmediate(resolve));
    expect(publishAsync).not.toHaveBeenCalled();
  });

  it('tries the connection again after one that failed', async () => {
    const net = new Net();
    const one = flavorOf('VALUE');
    await serve(net, one, () => 7);
    let refused = true;
    const plugin = new MqttFlavorPlugin({ ...quiet, clientFactory: url => {
      if (refused) return Promise.reject(new Error('ECONNREFUSED'));
      return net.connect(url);
    } });
    const failure = await failureOf(call(plugin, one));
    expect(failure.message).toMatch(/no connection to tcp:\/\/a:1883: ECONNREFUSED/);
    expect(failure.repeatable).toBe(true);
    refused = false;
    expect(await call(plugin, one)).toBe(7);
  });

  it('listens for answers on each messaging broker it calls over', async () => {
    const net = new Net();
    const one = flavorOf('VALUE', A);
    const other = flavorOf('VALUE', B);
    await serve(net, one, () => 1, A);
    await serve(net, other, () => 2, B);
    const plugin = new MqttFlavorPlugin({ ...quiet, clientFactory: net.connect });
    expect(await call(plugin, one)).toBe(1);
    expect(await call(plugin, other)).toBe(2);
  });

  it('uses the exchange its flavor names, on one broker as well', async () => {
    const exchanges: unknown[] = [];
    const plugin = new MqttFlavorPlugin({ ...quiet, timeoutMs: 5, clientFactory: (_url, _id, _tls, amqp) => {
      exchanges.push(amqp?.exchange);
      return away();
    } });
    for (const exchange of ['one', 'two', 'one']) {
      const next = flavorOf('VALUE');
      next.flavor.exchange = exchange;
      await failureOf(call(plugin, next));
    }
    expect(exchanges).toEqual(['one', 'two']);
  });

  it('gets the value in the type its contract declares', async () => {
    const net = new Net();
    const one = flavorOf('VALUE', A, 'long');
    await serve(net, one, () => 9007199254740993n);
    const plugin = new MqttFlavorPlugin({ ...quiet, clientFactory: net.connect });
    // Refused where a number cannot hold it, rather than rounded.
    await expect(call(plugin, one)).rejects.toThrow(/beyond what a JavaScript number holds/);
  });

  it('that cannot be read is answered, without the reason', async () => {
    const net = new Net();
    const one = flavorOf('VALUE');
    await serve(net, one, () => 1);
    const caller = net.connect(A);
    const answers: Uint8Array[] = [];
    caller.on('message', (_topic, payload) => answers.push(payload));
    await caller.subscribeAsync('mine');
    const envelope = newEnvelope('org.eclipse.fennec.services.invoke', '/c', 'application/xml');
    envelope.extensions.replyto = 'mine';
    await caller.publishAsync('x/read', writeStructured(envelope, '<nonsense'));
    await vi.waitFor(() => expect(answers).toHaveLength(1));
    const text = new TextDecoder().decode(answers[0]);
    expect(text).toContain('could not be read');
    expect(text).toContain(envelope.id);
    expect(text).not.toContain('nonsense');
  });
});

describe('leaving and closing', () => {
  it('a quiet stream can be left, and its source is told', async () => {
    const net = new Net();
    const one = flavorOf('STREAM');
    let left = false;
    await serve(net, one, () => {
      let first = true;
      return { [Symbol.asyncIterator]: () => ({
        next: () => first ? (first = false, Promise.resolve({ done: false, value: 1 })) : new Promise(() => undefined),
        return: async () => { left = true; return { done: true, value: undefined }; },
      }) };
    });
    const values = await valuesOf(new MqttFlavorPlugin({ ...quiet, clientFactory: net.connect }), one);
    expect(await values.next()).toEqual({ done: false, value: 1 });
    const waiting = values.next();
    await values.return!();
    expect((await waiting).done).toBe(true);
    await vi.waitFor(() => expect(left).toBe(true));
  });

  it('close() ends a call, a stream and a broadcast that wait', async () => {
    const net = new Net();
    const plugin = new MqttFlavorPlugin({ ...quiet, clientFactory: net.connect });
    const stream = flavorOf('STREAM', B);
    await serve(net, stream, async function* () { yield 1; await new Promise(() => undefined); }, B);
    const values = await valuesOf(plugin, stream);
    await values.next();
    const broadcast = (await valuesOf(plugin, flavorOf('BROADCAST'))).next();
    const waiting = [failureOf(call(plugin, flavorOf('VALUE'))), failureOf(values.next()), failureOf(broadcast)];
    await vi.waitFor(() => expect(net.listeners(A, 'x/read')).toBe(1));

    await plugin.close();

    for (const failure of await Promise.all(waiting)) expect(failure.message).toMatch(/plugin was closed/);
    expect(net.said.at(-1)).toBe('close');
  });

  it('close() does not wait for a connection that is still being made, and ends it later', async () => {
    let connected!: (client: MqttRpcClientLike) => void;
    const plugin = new MqttFlavorPlugin({ ...quiet, clientFactory: () => new Promise(resolve => { connected = resolve; }) });
    const failure = failureOf(call(plugin, flavorOf('VALUE')));
    await vi.waitFor(() => expect(connected).toBeDefined());
    await plugin.close();
    expect((await failure).message).toMatch(/plugin was closed/);
    const endAsync = vi.fn(async () => undefined);
    connected(away({ endAsync }));
    await vi.waitFor(() => expect(endAsync).toHaveBeenCalled());
  });

  it('a provider that stops answers what it took, and says that its streams broke off', async () => {
    const net = new Net();
    const one = flavorOf('VALUE');
    let answer!: (value: number) => void;
    const server = await serve(net, one, () => new Promise<number>(resolve => { answer = resolve; }));
    const plugin = new MqttFlavorPlugin({ ...quiet, clientFactory: net.connect });
    const asked = call(plugin, one);
    await vi.waitFor(() => expect(answer).toBeDefined());
    const stopping = server.stop();
    answer(5);
    expect(await asked).toBe(5);
    await stopping;

    const stream = flavorOf('STREAM');
    const streaming = await serve(net, stream, async function* () { yield 1; await new Promise(() => undefined); });
    const values = await valuesOf(plugin, stream);
    await values.next();
    const broken = failureOf(values.next());
    await streaming.stop();
    expect((await broken).message).toMatch(/the provider stopped/);
  });

  it('a cleanup of the service that fails does not end the provider', async () => {
    const net = new Net();
    const said: string[] = [];
    const one = flavorOf('BROADCAST');
    const server = new MqttOperationServer(one.flavor, { read: () => ({ [Symbol.asyncIterator]: () => ({
      next: () => new Promise(() => undefined),
      return: async () => { throw new Error('cleanup failed'); },
    }) }) }, { log: m => said.push(m), clientFactory: () => net.connect(A) });
    await server.start();
    await new Promise(resolve => setImmediate(resolve));
    await server.stop();
    await vi.waitFor(() => expect(said.join()).toContain('cleanup failed'));
  });
});

describe('a broadcast', () => {
  const receive = async (options: MqttFlavorPluginOptions) => {
    const net = new Net();
    const plugin = new MqttFlavorPlugin({ ...quiet, clientFactory: net.connect, ...options });
    const values = await valuesOf(plugin, flavorOf('BROADCAST'));
    const source = net.connect(A);
    return { net, values, send: (n: number) => source.publishAsync('x/read', encodeBroadcast('/s', n)) };
  };

  it('never goes on after a gap: what is held, then the failure', async () => {
    const { net, values, send } = await receive({ streamBuffer: { size: 2 } });
    const first = values.next();
    await vi.waitFor(() => expect(net.listeners(A, 'x/read')).toBe(1));
    await send(1);
    expect((await first).value).toBe(1);
    for (const n of [2, 3, 4]) await send(n);
    await new Promise(resolve => setImmediate(resolve));
    expect((await values.next()).value).toBe(2);
    await send(5);
    expect((await values.next()).value).toBe(3);
    await expect(values.next()).rejects.toThrow(/fell behind/);
  });

  it('whose subscription is refused fails every receiver, and the next one tries again', async () => {
    let refusals = 0;
    const plugin = new MqttFlavorPlugin({ ...quiet, clientFactory: () => away({
      subscribeAsync: async () => { refusals++; throw new Error('not authorized'); } }) });
    const one = flavorOf('BROADCAST');
    const [a, b] = [await valuesOf(plugin, one), await valuesOf(plugin, one)];
    const both = await Promise.all([failureOf(a.next()), failureOf(b.next())]);
    expect(both.map(e => e.message)).toEqual(['not authorized', 'not authorized']);
    expect(refusals).toBe(1);
    await failureOf((await valuesOf(plugin, one)).next());
    expect(refusals).toBe(2);
  });
});

describe('an AMQP connection', () => {
  const refused = 'amqp://user:secret@127.0.0.1:1';

  it('that cannot be made is given up after its limit, with the reason and without the user', async () => {
    const failure = await failureOf(connectAmqp(refused, 'test', undefined, { connectTimeoutMs: 100 }));
    expect(failure.message).toMatch(/no connection to amqp:\/\/127.0.0.1:1 within 100ms \(connectTimeoutMs\).*ECONNREFUSED/);
  });

  it('that cannot be made does not hold up the close of an event source', async () => {
    const said: string[] = [];
    const subscription = new MqttEventSource({ brokerUrl: refused, log: m => said.push(m) })
      .open({ onEvent: () => undefined, onStreamEstablished: () => undefined });
    await vi.waitFor(() => expect(said.join()).toContain('ECONNREFUSED'), { timeout: 5_000 });
    await subscription.close();
  });

  /** A connection the test makes and whose first queue it may let fail. */
  function byHand(consume: () => Promise<unknown>) {
    const on = new Map<string, (value: never) => void>();
    const bound: string[] = [];
    const closing = new Map<string, () => void>();
    const client = new AmqpClient({
      on: (event: string, listener: (value: never) => void) => on.set(event, listener), close: async () => undefined,
    } as never, 'x');
    const model = { createChannel: async () => ({
      assertQueue: async () => ({ queue: 'q' }),
      bindQueue: async (_queue: string, _exchange: string, pattern: string) => bound.push(pattern),
      consume, publish: () => true, on: (event: string, listener: () => void) => closing.set(event, listener),
    }) };
    return { client, bound, closing, connect: () => on.get('connect')!(model as never) };
  }

  it('binds what is subscribed while it is being set up', async () => {
    let consumed: (() => void) | undefined;
    const { client, bound, connect } = byHand(() => new Promise<void>(resolve => { consumed = resolve; }));
    connect();
    await vi.waitFor(() => expect(consumed).toBeDefined());
    await client.subscribeAsync('reply.me.*');
    consumed!();
    await client.whenReady();
    expect(bound).toEqual(['reply.me.*']);
  });

  it('sets its queue up again after the broker closed the channel', async () => {
    vi.useFakeTimers();
    try {
      const { client, bound, closing, connect } = byHand(async () => undefined);
      connect();
      await client.whenReady();
      await client.subscribeAsync('a');
      closing.get('close')!();
      const failure = await failureOf(client.publishAsync('a', 'x'));
      expect(failure.repeatable).toBe(true);
      await vi.advanceTimersByTimeAsync(1_000);
      expect(bound).toEqual(['a', 'a']);
      await client.publishAsync('a', 'x');
    } finally {
      vi.useRealTimers();
    }
  });
});

describe('with the real mqtt.js', () => {
  /** As much of an MQTT 3.1.1 broker as a client needs to connect, subscribe and publish. */
  function miniBroker(port = 0): Promise<{ port: number; stop(): Promise<void> }> {
    const sockets = new Set<Socket>();
    const server = createServer(socket => {
      sockets.add(socket);
      socket.on('error', () => undefined);
      socket.on('data', data => {
        for (let at = 0; at < data.length;) {
          const type = data[at] >> 4;
          let length = 0;
          let shift = 0;
          let i = at + 1;
          do { length |= (data[i] & 127) << shift; shift += 7; } while (data[i++] & 128);
          if (type === 1) socket.write(Buffer.from([0x20, 2, 0, 0]));
          if (type === 8) socket.write(Buffer.from([0x90, 3, data[i], data[i + 1], 0]));
          if (type === 3 && (data[at] & 6) === 2) {
            const id = i + 2 + data.readUInt16BE(i);
            socket.write(Buffer.from([0x40, 2, data[id], data[id + 1]]));
          }
          at = i + length;
        }
      });
    });
    return new Promise(resolve => server.listen(port, '127.0.0.1', () => resolve({
      port: (server.address() as AddressInfo).port,
      stop: () => new Promise<void>(done => {
        server.close(() => done());
        for (const socket of sockets) socket.destroy();
      }),
    })));
  }

  it('calls again once the broker is there, survives its loss, and closes without it', async () => {
    const said = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    try {
      const probe = await miniBroker();
      await probe.stop();
      const one = flavorOf('VALUE', `tcp://127.0.0.1:${probe.port}`);
      const plugin = new MqttFlavorPlugin({ ...quiet, timeoutMs: 200 });
      expect((await failureOf(call(plugin, one))).message).toMatch(/no connection/);
      const broker = await miniBroker(probe.port);
      expect((await failureOf(call(plugin, one))).message).toMatch(/timed out/); // connected, and nobody serves
      await broker.stop();
      expect((await failureOf(call(plugin, one))).message).toMatch(/timed out/);
      await plugin.close();
    } finally {
      said.mockRestore();
    }
  }, 20_000);

  it('sends small packets at once, also after it was away', async () => {
    const said = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const atOnce = vi.spyOn(Socket.prototype, 'setNoDelay');
    try {
      const broker = await miniBroker();
      const client = await connectMqtt(`tcp://127.0.0.1:${broker.port}`, 'at-once');
      expect(atOnce).toHaveBeenCalledWith(true);
      const before = new Set(atOnce.mock.contexts);
      await broker.stop();
      const back = await miniBroker(broker.port);
      await vi.waitFor(() => expect(atOnce.mock.contexts.some(socket => !before.has(socket))).toBe(true), 10_000);
      await client.endAsync(true);
      await back.stop();
    } finally {
      atOnce.mockRestore();
      said.mockRestore();
    }
  }, 20_000);
});

describe('the subscription to the events', () => {
  it('is tried again after it was refused', async () => {
    let tried = 0;
    let established = 0;
    const on = new Map<string, () => void>();
    const source = new MqttEventSource({ brokerUrl: A, ...quiet, resubscribeMs: 5, clientFactory: () => ({
      on: (event: string, listener: () => void) => on.set(event, listener), endAsync: async () => undefined,
      subscribeAsync: async () => { if (++tried < 3) throw new Error('not authorized'); },
    }) as never });
    const subscription = source.open({ onEvent: () => undefined, onStreamEstablished: () => { established++; } });
    await vi.waitFor(() => expect(on.has('connect')).toBe(true));
    on.get('connect')!();
    await vi.waitFor(() => expect(established).toBe(1));
    expect(tried).toBe(3);
    await subscription.close();
  });
});

describe('a session', () => {
  it('whose caller cannot be listened to is not left behind', async () => {
    const net = new Net();
    const one = flavorOf('STREAM');
    const said: string[] = [];
    let asked = false;
    const real = net.connect(A);
    const server = new MqttOperationServer(one.flavor, { read: () => { asked = true; return []; } }, {
      log: m => said.push(m),
      clientFactory: () => ({ ...real, subscribeAsync: async topic => {
        if (topic.includes('/session/')) throw new Error('not authorized');
        return real.subscribeAsync(topic);
      } }),
    });
    await server.start();
    const open = encodeRequest(one.op, {}, 'mine', '/c', {}, { correlationid: 's', replysession: 'open' });
    await net.connect(A).publishAsync('x/read', open.payload);
    await vi.waitFor(() => expect(said.join()).toContain('could not open the session s'));
    expect((server as unknown as { sessions: Map<string, unknown> }).sessions.size).toBe(0);
    expect(asked).toBe(false);
    await server.stop();
  });
});
