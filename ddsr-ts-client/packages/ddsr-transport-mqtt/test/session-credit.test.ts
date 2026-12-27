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

import { afterEach, describe, expect, it, vi } from 'vitest';
import { newEnvelope, readStructured, writeStructured } from '@ddsr/client';
import { encodeControl, readSessionMessage, requestSession, respondSession } from '../src/messaging-session';
import type { StreamBuffer } from '../src/messaging-session';
import type { MqttRpcClientLike } from '../src/mqtt-rpc';

// The credit of a session, one end here and the other played by the test:
// a new end sends totals (replysessiongranted) beside the increments, an
// old one knows increments only, and both have to work together.

const ID = 's-1';
type Extensions = Record<string, string | undefined>;

/** A connection that only remembers what was sent. */
function wire() {
  const sent: Array<{ topic: string; kind?: string; extensions: Extensions }> = [];
  const client: MqttRpcClientLike = {
    on: () => undefined,
    subscribeAsync: async () => undefined,
    unsubscribeAsync: async () => undefined,
    publishAsync: async (topic, payload) => {
      const { extensions } = readStructured(payload as Uint8Array).attributes;
      sent.push({ topic, kind: extensions.replysession, extensions });
    },
    endAsync: async () => undefined,
  };
  const credits = () => sent.filter(one => ['ready', 'credit', 'ping'].includes(one.kind ?? '')).map(one =>
    [one.kind, one.extensions.replysessioncredit, one.extensions.replysessiongranted]);
  return { client, sent, credits, values: () => sent.filter(one => one.kind === undefined).length };
}

const value = (id = ID): Uint8Array => {
  const envelope = newEnvelope('value', '/test');
  envelope.extensions.correlationid = id;
  return writeStructured(envelope);
};
const settle = async (): Promise<void> => {
  for (let i = 0; i < 5; i++) await new Promise(resolve => setImmediate(resolve));
};

/** The responding end; the test is the requester. */
async function responder(knowsTotals: boolean) {
  const line = wire();
  let deliver!: (payload: Uint8Array) => void;
  let left = false;
  await respondSession({
    client: line.client, sessionId: ID, replyTo: 'mine', askedLease: 10_000, owner: 'p', source: '/p', qos: 1, knowsTotals,
    start: async () => (async function* () {
      try { for (let i = 1; i <= 50; i++) yield i; } finally { left = true; }
    })(),
    value: () => value(), failure: () => value(),
    listen: (_channel, listener) => { deliver = listener; }, unlisten: () => undefined, log: () => undefined,
  });
  return {
    ...line,
    left: () => left,
    message: () => deliver(value()),
    say: async (kind: 'ready' | 'credit' | 'ping' | 'close', extensions: Record<string, string> = {}) => {
      deliver(encodeControl(ID, '/c', kind, extensions));
      await settle();
      return line.values();
    },
  };
}

/** The requesting end; the test is the responder and has accepted. */
async function requester(accept: Record<string, string>, buffer: StreamBuffer, lease = 10_000) {
  const line = wire();
  let id = '';
  let deliver!: (payload: Uint8Array) => void;
  const values = requestSession({
    client: line.client, requestTopic: 'x/read', qos: 1, owner: 'c', source: '/c', providerChannelPrefix: 'x/session',
    timeoutMs: 1_000, leaseMs: lease, buffer, describe: 'the stream',
    open: sessionId => encodeControl(sessionId, '/c', 'open'),
    register: (sessionId, listener) => { id = sessionId; deliver = listener; }, unregister: () => undefined,
  });
  const first = values.next();
  await vi.waitFor(() => expect(line.sent.map(one => one.kind)).toEqual(['open']));
  const say = (kind: 'accept' | 'ping' | 'close', extensions: Record<string, string> = {}) =>
    deliver(encodeControl(id, '/p', kind, extensions));
  say('accept', { replysessionchannel: 'x/session/1', replysessionlease: String(lease), ...accept });
  await vi.waitFor(() => expect(line.sent.some(one => one.kind === 'ready')).toBe(true));
  return { ...line, values, first, say, send: () => deliver(value(id)) };
}

describe('the responder', () => {
  it('new requester: sends up to the total, however often and in whatever message it is told', async () => {
    const { say, sent } = await responder(true);
    expect(sent[0].extensions.replysessiongranted).toBe('256');
    // The total counts; the increment beside it does not.
    expect(await say('ready', { replysessioncredit: '40', replysessiongranted: '2' })).toBe(2);
    expect(await say('credit', { replysessioncredit: '40', replysessiongranted: '3' })).toBe(3);
    expect(await say('credit', { replysessioncredit: '40', replysessiongranted: '3' })).toBe(3);
    // A credit that was lost is made up for by the ping after it.
    expect(await say('ping', { replysessiongranted: '7' })).toBe(7);
    // An older message that comes late takes nothing back.
    expect(await say('ping', { replysessiongranted: '4' })).toBe(7);
    expect(await say('ping', { replysessiongranted: '8' })).toBe(8);
    await say('close');
  });

  it('old requester: adds what it is granted, and says nothing of totals', async () => {
    const { say, sent, message, left } = await responder(false);
    expect(sent[0].kind).toBe('accept');
    expect(await say('ready', { replysessioncredit: '2' })).toBe(2);
    expect(await say('ping')).toBe(2);
    expect(await say('credit', { replysessioncredit: '3' })).toBe(5);
    // Nor is it held to a limit it was never told.
    for (let i = 0; i < 300; i++) message();
    await settle();
    expect(left()).toBe(false);
    expect(sent.some(one => 'replysessiongranted' in one.extensions || 'replyerror' in one.extensions)).toBe(false);
    await say('close');
  });

  it('a requester that discards is sent everything', async () => {
    const { say, left } = await responder(true);
    expect(await say('ready')).toBe(50);
    expect(left()).toBe(true);
  });

  it.each([
    [{ replysessiongranted: '0' }], [{ replysessiongranted: '-1' }], [{ replysessioncredit: '0' }], [{ replysessioncredit: '-5' }],
  ])('%j never sets a limit', async nothing => {
    const free = await responder(true);
    expect(await free.say('ready', nothing)).toBe(50);
    const limited = await responder(true);
    expect(await limited.say('ready', { replysessiongranted: '2' })).toBe(2);
    expect(await limited.say('credit', nothing)).toBe(2);
    await limited.say('close');
  });

  it('ends the session of a requester that sends more than it was granted', async () => {
    const { say, sent, message, left } = await responder(true);
    await say('ready', { replysessiongranted: '1' });
    for (let i = 0; i < 256; i++) message();
    await settle();
    expect(left()).toBe(false);
    message();
    await settle();
    expect(left()).toBe(true);
    expect(sent.at(-1)!.extensions).toMatchObject({ replysession: 'close', replyerror: 'more messages than granted' });
  });
});

describe('the requester', () => {
  afterEach(() => { vi.useRealTimers(); });

  it('new responder: tells the increment and the total, a ping the total only', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'] });
    const { send, values, first, credits, say } = await requester({ replysessiongranted: '256' }, { size: 4 }, 3_000);
    expect(credits()).toEqual([['ready', '4', '4']]);
    send();
    await first;
    vi.advanceTimersByTime(1_000);
    expect(credits().at(-1)).toEqual(['ping', undefined, '5']);
    // Half the window since the ping, all three since the ready.
    for (let i = 0; i < 2; i++) { send(); await values.next(); }
    expect(credits().slice(2)).toEqual([['credit', '3', '7']]);
    say('ping');
    await values.return!();
  });

  it('old responder: the increments add up to what was taken, whatever the pings said', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'] });
    const { send, values, first, credits, say } = await requester({}, { size: 4 }, 3_000);
    // One value per ping: counted since the ping, no credit would ever be due.
    let next = first;
    for (let i = 0; i < 8; i++) {
      send();
      await next;
      say('ping');
      vi.advanceTimersByTime(1_000);
      next = values.next();
    }
    const granted = credits().filter(([kind]) => kind !== 'ping').map(([, increment]) => Number(increment));
    expect(granted).toEqual([4, 2, 2, 2, 2]);
    await values.return!();
  });

  it('that discards grants nothing in any message', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'] });
    const { send, values, first, credits } = await requester({ replysessiongranted: '256' }, { size: 2, policy: 'DISCARD_OLDEST' }, 3_000);
    for (let i = 0; i < 6; i++) send();
    await first;
    await values.next();
    vi.advanceTimersByTime(1_000);
    expect(credits()).toEqual([['ready', undefined, undefined], ['ping', undefined, undefined]]);
    await values.return!();
  });

  it('a responder that discards names no total, and the stream runs as with any other', async () => {
    const { send, values, first, say, credits } = await requester({}, { size: 4 });
    send();
    expect((await first).done).toBe(false);
    expect(credits()[0]).toEqual(['ready', '4', '4']);
    say('close', { replysessioncount: '1' });
    expect((await values.next()).done).toBe(true);
  });
});

describe('the total in a message', () => {
  it.each([['5', 5], [' 5 ', 5], ['0', 0], ['-3', 0], ['many', undefined], ['', undefined], ['1.5', undefined]])(
    '%j is read as %j', (text, total) => {
      expect(readSessionMessage(encodeControl(ID, '/c', 'ping', { replysessiongranted: text })).granted).toBe(total);
    });
});
