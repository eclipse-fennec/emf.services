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
 * The duplex session of Gecko Messaging, spoken from TypeScript.
 *
 * A stream a service returns (Parameter.delivery = STREAM) travels in a
 * session: the call opens it, the responder accepts it on a channel of
 * its own, the requester says it is ready, and the responder sends one
 * message per value until the stream is over - then it closes the
 * session. Either side closes it early, and each keeps the other alive
 * with pings within the session's lease; a side that hears nothing for
 * a lease ends the session. That is how a stream the caller left stops
 * at its source, also when the caller went away without a word.
 *
 * The control messages are CloudEvents like every other message here;
 * what makes them control is the `replysession` extension. The names
 * and the rules are the messaging library's (org.gecko.messaging,
 * SessionClient / SessionResponder), so a Java node and a TypeScript
 * node open sessions with each other in either direction.
 */

import { randomUUID } from 'node:crypto';
import {
  CE_EXTENSION_CORRELATION_ID,
  newEnvelope,
  DdsrTransportError,
  FailureForCaller,
  leavable,
  readStructured,
  stop,
  writeStructured,
} from '@ddsr/client';
import type { MqttRpcClientLike } from './mqtt-rpc.js';

/** The extension that makes a message control: `open`, `accept`, `ready`, `ping` or `close`. */
export const SESSION = 'replysession';
/** Of an `accept`: the channel the requester sends the session's messages to. */
export const SESSION_CHANNEL = 'replysessionchannel';
/** Of an `open` and an `accept`: the lease in milliseconds. */
export const SESSION_LEASE = 'replysessionlease';
/** A responder that failed or refused says so with this, and a short reason. */
export const REPLY_ERROR = 'replyerror';
/**
 * Of a `ready` and a `credit`: the messages the requester grants the
 * responder, first in all, then as many more as it took
 * (org.gecko.messaging#33). A responder sends only within the credit.
 */
export const SESSION_CREDIT = 'replysessioncredit';
/**
 * The application messages the other side may have sent in all since the
 * session began. Unlike the increment above it repairs itself: a message
 * that was lost or came twice changes nothing once the next one is there,
 * and a `ping` carries it too. On an `open` it is 0 and only says that
 * this end knows totals; a value of 0 or less never sets a limit.
 */
export const SESSION_GRANTED = 'replysessiongranted';
/**
 * Of the last message of a session its responder ended with a reason of
 * the application (org.gecko.messaging#32): the reason. The requester
 * delivers the message and then fails the session with that reason.
 */
export const SESSION_REASON = 'replysessionreason';
/**
 * Of the responder's `close`: how many values it sent
 * (org.gecko.messaging#51). A requester that got fewer knows they were
 * lost. A last message with a reason is not counted and carries none.
 */
export const SESSION_COUNT = 'replysessioncount';
/**
 * Where generated reply channels start. A responder answers a request
 * whose reply channel starts here without further configuration.
 */
export const SESSION_REPLY_PREFIX = 'osgi/messaging/reply';

export const DEFAULT_LEASE_MS = 10_000;
const DEFAULT_WINDOW = 256;
const MIN_LEASE_MS = 1_000;
const MAX_LEASE_MS = 300_000;

/** The type of the control messages this side writes; the messaging library reads none. */
const CONTROL_TYPE = 'org.eclipse.fennec.services.session';

/** What a requester is granted for messages of its own. */
const REQUESTER_WINDOW = DEFAULT_WINDOW;

export type SessionKind = 'open' | 'accept' | 'ready' | 'credit' | 'ping' | 'close';

/** A channel of one session, under the generated prefix and the owner's name. */
export function sessionChannelFor(owner: string): string {
  const name = owner.replace(/[/#+.*\s]/g, '_') || 'node';
  return `${SESSION_REPLY_PREFIX}/${name}/${randomUUID()}`;
}

/** A control message of a session. */
export function encodeControl(
  sessionId: string, source: string, kind: SessionKind, extra: Record<string, string> = {},
): Uint8Array {
  const envelope = newEnvelope(CONTROL_TYPE, source);
  envelope.extensions[CE_EXTENSION_CORRELATION_ID] = sessionId;
  envelope.extensions[SESSION] = kind;
  Object.assign(envelope.extensions, extra);
  return writeStructured(envelope);
}

/** What a received message says about the session it belongs to. */
export interface SessionMessage {
  correlationId?: string;
  /** Set for a control message, absent for one of the session's own. */
  kind?: string;
  channel?: string;
  lease?: number;
  /** The credit a `ready` or `credit` grants. */
  credit?: number;
  /** What was granted in all; 0 where the message names no limit, absent from an older end. */
  granted?: number;
  /** The values the responder sent, on its `close`; absent from an older one. */
  count?: number;
  /** The reason a responder ended the session with, on its last message. */
  reason?: string;
  /** A responder that failed or refused. */
  error?: string;
}

export function readSessionMessage(payload: Uint8Array): SessionMessage {
  const extensions = readStructured(payload).attributes.extensions;
  const lease = extensions[SESSION_LEASE] !== undefined ? Number(extensions[SESSION_LEASE]) : undefined;
  const credit = extensions[SESSION_CREDIT] !== undefined ? Number(extensions[SESSION_CREDIT]) : undefined;
  const count = extensions[SESSION_COUNT] !== undefined ? Number(extensions[SESSION_COUNT]) : undefined;
  const granted = extensions[SESSION_GRANTED];
  return {
    granted: granted !== undefined && /^-?\d+$/.test(granted.trim())
      ? Math.min(Number.MAX_SAFE_INTEGER, Math.max(0, Number(granted))) : undefined,
    count: count !== undefined && Number.isSafeInteger(count) && count >= 0 ? count : undefined,
    credit: credit !== undefined && Number.isFinite(credit) && credit > 0 ? Math.floor(credit) : undefined,
    reason: extensions[SESSION_REASON],
    correlationId: extensions[CE_EXTENSION_CORRELATION_ID],
    kind: extensions[SESSION],
    channel: extensions[SESSION_CHANNEL],
    lease: lease !== undefined && Number.isFinite(lease) && lease > 0 ? lease : undefined,
    error: extensions[REPLY_ERROR],
  };
}

/** The lease a responder grants for the one asked for. */
export function grantedLease(asked: number | undefined): number {
  return Math.min(MAX_LEASE_MS, Math.max(MIN_LEASE_MS, asked ?? DEFAULT_LEASE_MS));
}

/**
 * What happens to a value that arrives when the queue of a stream is
 * full: the oldest is dropped (latest wins), or the stream fails.
 * Holding the broker back for one stream is what the messaging library
 * does on the Java side; mqtt.js and amqplib deliver without being asked,
 * and holding back their connection would hold back every other call.
 */
export type OverflowPolicy = 'DISCARD_OLDEST' | 'FAIL';

export interface StreamBuffer {
  /** Values a stream may hold that the caller has not taken yet; default 256. */
  size?: number;
  /** Default `FAIL`: a stream that loses values says so. */
  policy?: OverflowPolicy;
}

export const DEFAULT_STREAM_BUFFER: Required<StreamBuffer> = { size: DEFAULT_WINDOW, policy: 'FAIL' };

/** A queue with a bound and a rule for what does not fit. */
export class BoundedQueue<T> {
  private readonly items: T[] = [];
  /** Values dropped by `DISCARD_OLDEST`. */
  dropped = 0;

  constructor(private readonly size: number, private readonly policy: OverflowPolicy) {
    if (!(size > 0)) throw new Error(`a stream buffer holds at least one value, not ${size}`);
  }

  /** @returns false when the value did not fit and the policy is to fail */
  push(item: T): boolean {
    if (this.items.length >= this.size) {
      if (this.policy === 'FAIL') return false;
      this.items.shift();
      this.dropped++;
    }
    this.items.push(item);
    return true;
  }

  shift(): T | undefined {
    return this.items.shift();
  }

  get length(): number {
    return this.items.length;
  }
}

/** Wakes one waiter, and is ready to be waited on again. */
class Signal {
  private wake: (() => void) | undefined;

  notify(): void {
    const wake = this.wake;
    this.wake = undefined;
    wake?.();
  }

  wait(): Promise<void> {
    return new Promise(resolve => { this.wake = resolve; });
  }
}

export interface RequestedSession {
  client: MqttRpcClientLike;
  /** Where the responder listens: the operation's request channel. */
  requestTopic: string;
  qos: 0 | 1 | 2;
  /** This node's name, for a channel of its own where the flavor names none. */
  owner: string;
  /**
   * Where the provider's messages arrive: the consumer's subtree under
   * the reply tree the flavor names, which a broker's ACL holds to this
   * node. Without it, a channel under the generated prefix.
   */
  replyChannel?: string;
  /** The CloudEvents source of the control messages. */
  source: string;
  /**
   * Where the provider's session channels lie: the channel it names in
   * `accept` must start with this or with the generated prefix, or the
   * session ends before anything is sent there (as the messaging library
   * checks it, org.gecko.messaging#36).
   */
  providerChannelPrefix?: string;
  /** The request that opens the session, for its id and the channel to answer on. */
  open: (sessionId: string, replyChannel: string, lease: number) => Uint8Array;
  /** How long the responder may take to accept. */
  timeoutMs: number;
  leaseMs?: number;
  buffer?: StreamBuffer;
  /**
   * Hands this session every message on the connection that carries its
   * id, and ends it with `fail` when the connection is closed.
   */
  register: (sessionId: string, deliver: (payload: Uint8Array) => void, fail: (error: Error) => void) => void;
  unregister: (sessionId: string) => void;
  /** What a caller is told, for the operation and where it was called. */
  describe: string;
}

/**
 * The requesting side of one session: the payload of every message the
 * responder sends in it, as they are asked for. Nothing is sent before
 * the first one is asked for. Leaving the iteration closes the session,
 * also while a value is waited for, and the responder is told.
 */
export function requestSession(session: RequestedSession): AsyncIterableIterator<Uint8Array> {
  const reader = { leave: (): void => undefined };
  return leavable(sessionMessages(session, reader), () => reader.leave());
}

async function* sessionMessages(session: RequestedSession, reader: { leave: () => void }): AsyncGenerator<Uint8Array> {
  const { client, qos } = session;
  const id = randomUUID();
  const channel = session.replyChannel ?? sessionChannelFor(session.owner);
  const buffer = { ...DEFAULT_STREAM_BUFFER, ...session.buffer };
  const queue = new BoundedQueue<Uint8Array>(buffer.size, buffer.policy);
  const arrived = new Signal();
  let lease = session.leaseMs ?? DEFAULT_LEASE_MS;
  let sendChannel: string | undefined;
  let ended: { error?: Error } | undefined;
  let closedByResponder = false;
  let received = 0;
  // Set by a `close` that names more values than arrived: the rest may
  // still come, until nothing did for the lease.
  let expected: number | undefined;
  let lastSeen = Date.now();
  let lastSent = Date.now();
  let keeper: ReturnType<typeof setInterval> | undefined;

  const end = (error?: Error): void => {
    if (!ended) ended = { error };
    arrived.notify();
  };
  const sendControl = (kind: SessionKind, extra: Record<string, string> = {}): void => {
    // After its close the responder listens no more.
    if (!sendChannel || closedByResponder) return;
    lastSent = Date.now();
    client.publishAsync(sendChannel, encodeControl(id, session.source, kind, extra), { qos, retain: false })
      .catch(() => undefined);
  };
  // The responder sends no more than this side can hold: the buffer when
  // it fails on overflow, no limit when the latest wins anyway - as the
  // messaging library grants it.
  const window = buffer.policy === 'FAIL' ? buffer.size : 0;
  let knowsTotals = false;
  let taken = 0;
  // `taken` when the total was last told, and when the last increment was.
  let toldAt = 0;
  let incrementedAt = 0;
  /** What a `ready`, `credit` or `ping` says about the credit. */
  const grants = (kind: 'ready' | 'credit' | 'ping'): Record<string, string> => {
    if (window === 0) return {};
    toldAt = taken;
    const total = { [SESSION_GRANTED]: String(window + taken) };
    if (kind === 'ping') return total;
    const increment = kind === 'ready' ? window : taken - incrementedAt;
    incrementedAt = taken;
    return { ...total, [SESSION_CREDIT]: String(increment) };
  };
  const took = (): void => {
    if (window === 0) return;
    taken++;
    // A responder that knows no totals learned nothing from a ping: for
    // it only the increments count, or it would wait for one for ever.
    const since = taken - (knowsTotals ? toldAt : incrementedAt);
    if (since >= Math.max(1, Math.floor(window / 2)) && !ended) sendControl('credit', grants('credit'));
  };

  reader.leave = () => end();
  session.register(id, payload => {
    let message: SessionMessage;
    try {
      message = readSessionMessage(payload);
    } catch {
      return;
    }
    if (message.correlationId !== id) return;
    lastSeen = Date.now();
    if (message.error !== undefined) {
      // A refusal or a responder that failed; the library sends no more
      // than a short reason.
      closedByResponder = message.kind === 'close' || message.kind === undefined;
      end(new Error(`the provider ended ${session.describe}: ${message.error}`));
      return;
    }
    if (message.kind === undefined && message.reason !== undefined) {
      // The responder ended the session with a reason of its own: its
      // last message, delivered last, then the end with that reason.
      if (readStructured(payload).data?.length) queue.push(payload);
      closedByResponder = false;
      end(new Error(`the provider ended ${session.describe}: ${message.reason}`));
      return;
    }
    switch (message.kind) {
      case undefined:
        if (!queue.push(payload)) {
          end(new Error(`${session.describe} brought more than ${buffer.size} values the caller had not`
            + ' taken; the stream was given up'));
          return;
        }
        received++;
        if (expected !== undefined && received >= expected) end();
        arrived.notify();
        return;
      case 'accept':
        if (sendChannel || !message.channel) return;
        if (!message.channel.startsWith(`${SESSION_REPLY_PREFIX}/`)
            && !(session.providerChannelPrefix && message.channel.startsWith(`${session.providerChannelPrefix}/`))) {
          // A responder that names a channel elsewhere could direct this
          // side's messages to any channel it may write to.
          end(new Error(`${session.describe}: the provider named a session channel that is not allowed`
            + ` (${message.channel})`));
          return;
        }
        sendChannel = message.channel;
        knowsTotals = message.granted !== undefined;
        // A longer one than the messaging library grants is no lease.
        if (message.lease) lease = Math.min(MAX_LEASE_MS, message.lease);
        arrived.notify();
        return;
      case 'close':
        closedByResponder = true;
        // A caller that keeps only the latest accepts gaps; so does the
        // session of a responder that names no number.
        if (message.count !== undefined && received < message.count && buffer.policy === 'FAIL') {
          expected = message.count;
        } else {
          end();
        }
        return;
      default:
        // ping, or a kind this side does not need
        return;
    }
  }, error => {
    if (ended) return;
    // Told here: whoever holds the iteration may never ask again.
    sendControl('close');
    closedByResponder = true;
    end(error);
  });
  try {
    // One limit for all of it: a messaging broker that is away keeps the
    // subscription and the call waiting as well.
    const unaccepted = setTimeout(() => end(new DdsrTransportError(
      `${session.describe}: the provider did not accept the session within ${session.timeoutMs}ms`)), session.timeoutMs);
    try {
      const opened = (async () => {
        await client.subscribeAsync(channel, { qos });
        if (ended) return;
        await client.publishAsync(session.requestTopic, session.open(id, channel, lease), { qos, retain: false });
        lastSent = Date.now();
      })();
      opened.catch(error => end(error instanceof Error ? error : new Error(String(error))));
      while (!sendChannel && !ended) await arrived.wait();
    } finally {
      clearTimeout(unaccepted);
    }
    // Set by the listener, which the compiler cannot follow.
    const early = ended as { error?: Error } | undefined;
    if (early?.error) throw early.error;
    if (early) return;

    sendControl('ready', grants('ready'));
    const period = Math.max(1, Math.floor(lease / 3));
    keeper = setInterval(() => {
      const now = Date.now();
      if (now - lastSeen > lease) {
        end(new Error(expected !== undefined
          ? `${session.describe}: ${received} of ${expected} values received; the others were lost on the way`
          : `${session.describe}: nothing from the provider within the lease of ${lease}ms`));
        return;
      }
      if (now - lastSent >= period) sendControl('ping', grants('ping'));
    }, period);
    keeper.unref?.();

    for (;;) {
      const next = queue.shift();
      if (next !== undefined) {
        took();
        yield next;
        continue;
      }
      if (ended) {
        if (ended.error) throw ended.error;
        return;
      }
      await arrived.wait();
    }
  } finally {
    if (keeper) clearInterval(keeper);
    if (!closedByResponder) sendControl('close');
    session.unregister(id);
    // Not waited for: with the broker away it would take until it is back.
    client.unsubscribeAsync(channel).catch(() => undefined);
  }
}

export interface RespondedSession {
  client: MqttRpcClientLike;
  /** The id of the session: the correlation of the request that opened it. */
  sessionId: string;
  /** Where the requester listens. */
  replyTo: string;
  /** The lease the requester asked for. */
  askedLease?: number;
  /** Whether the `open` said that the requester knows totals; only then is it granted and held to one. */
  knowsTotals?: boolean;
  owner: string;
  /**
   * Where this side listens for the requester's messages: below the
   * operation's request channel, so a broker's ACL can grant the
   * requester that tree. Without it, a channel under the generated prefix.
   */
  channelPrefix?: string;
  source: string;
  qos: 0 | 1 | 2;
  /** The values to send, asked for when the requester is ready. */
  start: () => Promise<AsyncIterable<unknown>>;
  /** One message of the session for a value. */
  value: (value: unknown) => Uint8Array;
  /**
   * The message that says why the stream broke off, the session's last;
   * it carries `replysessionreason`, which ends the session.
   */
  failure: (error: unknown) => Uint8Array;
  /** Where this side's channel is listened on; the server routes by it. */
  listen: (channel: string, deliver: (payload: Uint8Array) => void) => void;
  unlisten: (channel: string) => void;
  /** This side stops: the requester is told that the stream broke off. */
  stopped?: AbortSignal;
  log: (message: string) => void;
}

/**
 * The responding side of one session: accepted on a channel of its own,
 * sends what `start` yields once the requester is ready, and closes the
 * session when that is over. A requester that closes it, or goes silent
 * for its lease, stops the iteration - and with it the stream it was fed
 * from.
 */
export async function respondSession(session: RespondedSession): Promise<void> {
  const { client, qos, sessionId: id } = session;
  const channel = session.channelPrefix ? `${session.channelPrefix}/${randomUUID()}` : sessionChannelFor(session.owner);
  const lease = grantedLease(session.askedLease);
  let lastSeen = Date.now();
  let lastSent = Date.now();
  let ended = false;
  let started = false;
  /** The values sent, for the `close`. */
  let sent = 0;
  let iterator: AsyncIterator<unknown> | undefined;
  let keeper: ReturnType<typeof setInterval> | undefined;
  // The messages the requester may have been sent in all, once it granted
  // any. A requester that grants none gets as fast as this side goes.
  let limit: number | undefined;
  const granted = new Signal();
  const grant = (message: SessionMessage): void => {
    if (message.granted !== undefined) {
      if (message.granted > 0) limit = Math.max(limit ?? 0, message.granted);
    } else if (message.credit) {
      // An older end: more, on top of what it granted before.
      limit = Math.min(Number.MAX_SAFE_INTEGER, (limit ?? 0) + message.credit);
    }
    granted.notify();
  };
  // The other direction: what the requester may send. Nothing here takes
  // its messages yet (#248), so the first grant is all there is.
  const window: Record<string, string> = session.knowsTotals ? { [SESSION_GRANTED]: String(REQUESTER_WINDOW) } : {};
  let received = 0;

  const publish = async (payload: Uint8Array, to = session.replyTo): Promise<void> => {
    lastSent = Date.now();
    await client.publishAsync(to, payload, { qos, retain: false });
  };
  const control = (kind: SessionKind, extra: Record<string, string> = {}): Promise<void> =>
    publish(encodeControl(id, session.source, kind, extra)).catch(() => undefined);
  const end = async (tell: boolean): Promise<void> => {
    if (ended) return;
    ended = true;
    if (keeper) clearInterval(keeper);
    session.stopped?.removeEventListener('abort', broken);
    session.unlisten(channel);
    client.unsubscribeAsync(channel).catch(() => undefined);
    // Stops the stream at its source; a pending next() returns first.
    stop(iterator, session.log);
    if (tell) await control('close', { [SESSION_COUNT]: String(sent) });
  };

  const broken = (): void => {
    if (ended) return;
    void publish(session.failure(new FailureForCaller('the provider stopped'))).catch(() => undefined);
    void end(false);
  };

  const run = async (): Promise<void> => {
    try {
      iterator = (await session.start())[Symbol.asyncIterator]();
      // The requester may have left while the service was asked.
      if (ended) stop(iterator, session.log);
      while (!ended) {
        if (limit !== undefined) {
          // Holds the handler back while the requester is behind.
          while (sent >= limit && !ended) {
            let timer: ReturnType<typeof setTimeout> | undefined;
            await Promise.race([granted.wait(),
              new Promise<void>(resolve => { timer = setTimeout(resolve, Math.max(1, Math.floor(lease / 3))); })]);
            clearTimeout(timer);
          }
          if (ended) break;
        }
        const next = await iterator.next();
        if (next.done || ended) break;
        await publish(session.value(next.value));
        sent++;
      }
    } catch (error) {
      if (!ended) {
        session.log(`the stream of session ${id} broke off: ${String(error)}`);
        // The reason as the session's last message, a declared error
        // under its code, marked as the end (replysessionreason): the
        // requester delivers it, ends the session with the reason and
        // closes it itself.
        await publish(session.failure(error)).catch(() => undefined);
        await end(false);
        return;
      }
    }
    await end(true);
  };

  session.listen(channel, payload => {
    let message: SessionMessage;
    try {
      message = readSessionMessage(payload);
    } catch {
      return;
    }
    if (message.correlationId !== id) return;
    lastSeen = Date.now();
    if (message.kind === 'credit' || message.kind === 'ping') {
      grant(message);
    } else if (message.kind === 'ready' && !started) {
      started = true;
      grant(message);
      void run();
    } else if (message.kind === 'close') {
      // The requester left: nothing more to tell it.
      void end(false);
    }
    // A message of the requester's own: a stream argument, not carried
    // yet (#248). One with a reason is its last and does not count.
    if (session.knowsTotals && message.kind === undefined && message.reason === undefined
        && ++received > REQUESTER_WINDOW && !ended) {
      session.log(`session ${id}: the requester sent more than the ${REQUESTER_WINDOW} messages granted; ended`);
      void control('close', { [REPLY_ERROR]: 'more messages than granted' });
      void end(false);
    }
  });
  session.stopped?.addEventListener('abort', broken);
  try {
    await client.subscribeAsync(channel, { qos });
  } catch (error) {
    await end(false);
    throw error;
  }
  if (ended) return;
  const period = Math.max(1, Math.floor(lease / 3));
  keeper = setInterval(() => {
    const now = Date.now();
    if (now - lastSeen > lease) {
      session.log(`session ${id}: nothing from the requester within the lease of ${lease}ms; ended`);
      void end(false);
      return;
    }
    if (now - lastSent >= period) void control('ping', window);
  }, period);
  keeper.unref?.();
  await control('accept', { [SESSION_CHANNEL]: channel, [SESSION_LEASE]: String(lease), ...window });
}
