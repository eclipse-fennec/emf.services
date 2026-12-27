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

import type { TlsOptions } from '@ddsr/client';
import { randomUUID } from 'node:crypto';
import type { FlavorPlugin } from '@ddsr/client';
import {
  CE_EXTENSION_BEARER_TOKEN, CE_EXTENSION_CORRELATION_ID, DdsrClientError, DdsrTransportError, asDeclared,
  DdsrServiceError, bearerScheme, declaredByCode, demandsAuthentication, leavable, readStructured, toArray,
} from '@ddsr/client';
import type { TokenSupplier } from '@ddsr/client';
import type {
  MessagingFlavor,
  MessagingOperationFlavor,
  ServiceFlavor,
  ServiceOperation,
  ServiceOperationFlavor,
} from '@ddsr/model';
import {
  MqttRpcClientLike,
  connectMessaging,
  decodeBroadcast,
  decodeResponse,
  isAmqpFlavor,
  namedReplyBaseFor,
  sessionReplyChannelFor,
  sessionPrefixFor,
  encodeRequest,
  qosFor,
  replySubtreeFor,
  requestTopicFor,
  separatorFor,
  topicSegment,
} from './mqtt-rpc.js';
import { DEFAULT_CONNECT_TIMEOUT_MS } from './amqp-client.js';
import type { AmqpConnectOptions } from './amqp-client.js';
import { endConnection, shown } from './limits.js';
import { BoundedQueue, DEFAULT_STREAM_BUFFER, SESSION, SESSION_GRANTED, SESSION_LEASE, requestSession } from './messaging-session.js';
import type { StreamBuffer } from './messaging-session.js';

export interface MqttFlavorPluginOptions {
  /**
   * Which protocol this plugin calls over: `MQTT` (the default) or
   * `AMQP`. Nothing but the connection and the spelling of a channel
   * depends on it.
   */
  protocol?: 'MQTT' | 'AMQP';
  /**
   * Broker URL override. Without it the plugin connects to the FIRST
   * entry of the announced MessagingFlavor.brokers list — the provider says
   * where it listens, exactly like RestFlavor.host says where it
   * serves.
   */
  brokerUrl?: string;
  clientId?: string;
  /**
   * How long a call may take from its first message to its answer, in
   * milliseconds; default 10s. For a stream: until it is accepted.
   */
  timeoutMs?: number;
  /** How long the connection to a messaging broker may take, in milliseconds; default 30s. */
  connectTimeoutMs?: number;
  /** Injectable client factory (tests). Defaults to mqtt.js. */
  clientFactory?: (url: string, clientId: string, tls?: TlsOptions, amqp?: AmqpConnectOptions)
    => Promise<MqttRpcClientLike> | MqttRpcClientLike;
  /** Who this node is to a messaging broker that asks; never part of a broker URL. */
  username?: string;
  password?: string;
  /** Which system this is, for the CloudEvents `source` of every call (#101). */
  originLabel?: string;
  /**
   * This node's name on the reply topics — its consumer id, and with a
   * certificate its CN: an MQTT broker that takes the CN as the user can
   * then let only this node read its answers (SECURITY.md §7d, §8).
   * Default: the origin label.
   */
  consumer?: string;
  /** The node's certificate and the authorities it believes, for mqtts:// brokers. */
  tls?: TlsOptions;
  /**
   * How long either side of a stream's session may stay silent before
   * the other ends it, in milliseconds; default 10s. Both sides ping
   * within it, so a slow stream lives on, and one whose caller went
   * away ends at the provider.
   */
  sessionLeaseMs?: number;
  /** What a stream may hold that the caller has not taken yet, and what happens beyond. */
  streamBuffer?: StreamBuffer;
  log?: (message: string) => void;
  /**
   * Where this node's tokens for providers come from (#345), asked per
   * audience of the flavor's bearer scheme — the same supplier the REST
   * plugin takes. The token travels in the envelope of the call. Without
   * one, a call to an operation that demands a caller fails before it is
   * sent.
   */
  tokenSupplier?: TokenSupplier;
}

/** One receiver of a broadcast. */
interface BroadcastReceiver {
  deliver(payload: Uint8Array): void;
  fail(error: Error): void;
}

/** One connection to a messaging broker, and what is subscribed on it. */
interface Connection {
  readonly opening: Promise<MqttRpcClientLike>;
  client?: MqttRpcClientLike;
  /** Set once the plugin closed it: nothing may begin to wait on it. */
  closed?: Error;
  /** Gives up a connection that is still being made. */
  giveUp(error: Error): void;
  /** The reply subtrees listened on. */
  readonly subscribed: Map<string, Promise<unknown>>;
  /** The broadcasts received now, by channel: every receiver of each (#252). */
  readonly broadcasts: Map<string, { subscribing: Promise<unknown>; receivers: Set<BroadcastReceiver> }>;
}

/** A call or a stream that waits for messages. */
interface Waiting {
  deliver(payload: Uint8Array): void;
  fail(error: Error): void;
}

/**
 * MQTT FlavorPlugin: translates ServiceOperation invocations into the
 * request/response convention of mqtt-rpc.ts — subscribe the
 * per-request reply topic FIRST, publish the call as a CloudEvent,
 * await exactly the answer that correlates with it, unsubscribe.
 * The invocation path is peer-to-peer between consumer and provider
 * over the MQTT broker the flavor announces; the DDSR broker is not
 * involved (Discovery/Acquisition only — ACQUISITION.md §1).
 */
export class MqttFlavorPlugin implements FlavorPlugin {
  /**
   * The flavor kind this plugin announces and calls: `MQTT` unless it
   * was built for `AMQP`. One kind per plugin, as the SPI has it - a
   * lookup is filtered by the kinds a consumer says it speaks, so a
   * node that speaks both registers the plugin twice.
   */
  readonly flavorKind: 'MQTT' | 'AMQP';
  /** A session of the messaging library carries a stream, over MQTT and AMQP alike. */
  readonly carriesStreams = true;

  private readonly options: MqttFlavorPluginOptions;
  private readonly log: (message: string) => void;
  /** By URL and, over AMQP, the exchange. */
  private readonly connections = new Map<string, Connection>();
  /** The calls waiting for their answer and the streams open now, by the id their messages carry. */
  private readonly waiting = new Map<string, Waiting>();

  constructor(options: MqttFlavorPluginOptions = {}) {
    this.options = options;
    this.flavorKind = options.protocol ?? 'MQTT';
    this.log = options.log ?? ((m) => console.error(`[ddsr-mqtt-rpc] ${m}`));
  }

  /**
   * The token a call carries in its envelope (#345): one of the audience
   * the flavor's bearer scheme names, or none without a scheme — then the
   * messaging broker checks, on the connection. A guarded operation without
   * a supplier fails here, saying why; the twin of the Java
   * MessagingServiceInvoker.bearerFor.
   */
  private async bearerFor(flavor: ServiceFlavor, operation: ServiceOperation): Promise<string | undefined> {
    const scheme = bearerScheme(flavor);
    // A broadcast sends nothing: a receiver subscribes, and only the
    // messaging broker's ACL stands between it and the channel.
    if (!scheme || String(operation.returnValue?.delivery ?? '') === 'BROADCAST') {
      return undefined;
    }
    const token = this.options.tokenSupplier
      ? await this.options.tokenSupplier(toArray<string>(scheme.audiences)[0])
      : undefined;
    if (!token && demandsAuthentication(operation)) {
      throw new DdsrClientError(`'${operation.name}' needs a bearer token of ${scheme.issuer}, and this node`
        + ' has no token supplier for providers');
    }
    return token || undefined;
  }

  canHandle(flavor: ServiceFlavor): boolean {
    // A MessagingFlavor is one class for every protocol. Which one it
    // travels over is said by its kind, and for a flavor decoded without
    // one by the scheme of its broker - the rule the Java side reads it
    // by. The code behind is the same for both (#138); what a plugin
    // takes is the protocol it was built for and told the broker about.
    const messaging = flavor.kind === 'MQTT' || flavor.kind === 'AMQP'
      || (flavor as { eClass?: () => { name?: string } }).eClass?.()?.name === 'MessagingFlavor';
    return messaging && isAmqpFlavor(flavor as MessagingFlavor) === (this.flavorKind === 'AMQP');
  }

  async invoke(
    operation: ServiceOperation,
    params: Record<string, unknown>,
    flavor: ServiceFlavor,
    operationFlavor: ServiceOperationFlavor
  ): Promise<unknown> {
    const mqttFlavor = flavor as MessagingFlavor;
    const mqttOp = operationFlavor as MessagingOperationFlavor;
    const connection = this.connectionFor(mqttFlavor);
    const client = await connection.opening;

    const requestTopic = requestTopicFor(mqttFlavor, mqttOp);
    const qos = qosFor(mqttFlavor, mqttOp);
    if (String(operation.returnValue?.delivery ?? '') === 'BROADCAST') {
      // A stream every receiver shares (#252): nothing is sent, the
      // operation's channel is subscribed to when the first value is
      // asked for.
      return this.broadcastOf(operation, connection, client, requestTopic, qos);
    }
    const timeoutMs = this.options.timeoutMs ?? 10_000;
    // The reply topic is chosen before the request exists, because the
    // request has to carry it — and it sits under THIS consumer's
    // subtree, so a broker can be told who may read what. An id alone
    // separates by obscurity, which is not a separation a deployment
    // can enforce.
    const consumer = topicSegment(this.options.consumer ?? this.options.originLabel ?? 'ts');
    const subtree = replySubtreeFor(mqttFlavor, mqttOp, consumer);
    const source = `/consumer/${this.options.originLabel ?? 'ts'}`;
    const token = await this.bearerFor(flavor, operation);
    const carrying: Record<string, string> = token ? { [CE_EXTENSION_BEARER_TOKEN]: token } : {};

    if (String(operation.returnValue?.delivery ?? '') === 'STREAM') {
      // A stream (Parameter.delivery): a session of the messaging
      // library, opened when the first value is asked for. The session
      // listens on a channel of its own, not on the subtree above.
      return this.valuesOf(operation, requestSession({
        client,
        requestTopic,
        qos,
        owner: consumer,
        providerChannelPrefix: sessionPrefixFor(mqttFlavor, mqttOp),
        // The consumer's subtree under the reply tree the flavor names,
        // as for a call answered once; without one, a generated channel.
        replyChannel: namedReplyBaseFor(mqttFlavor, mqttOp)
          ? sessionReplyChannelFor(mqttFlavor, subtree, randomUUID()) : undefined,
        source,
        timeoutMs,
        leaseMs: this.options.sessionLeaseMs,
        buffer: this.options.streamBuffer,
        open: (sessionId, replyChannel, lease) => encodeRequest(operation, params, replyChannel, source, mqttOp,
          { ...carrying, [CE_EXTENSION_CORRELATION_ID]: sessionId, [SESSION]: 'open', [SESSION_LEASE]: String(lease),
            [SESSION_GRANTED]: '0' })
          .payload,
        register: (sessionId, deliver, fail) => { 
          this.waiting.set(sessionId, { deliver, fail });
          if (connection.closed) fail(connection.closed);
        },
        unregister: sessionId => { this.waiting.delete(sessionId); },
        describe: `the stream of ${operation.name} via ${requestTopic}`,
      }));
    }
    const replyTo = `${subtree}${separatorFor(mqttFlavor)}${randomUUID()}`;
    const request = encodeRequest(operation, params, replyTo, source, mqttOp, carrying);
    if (connection.closed) throw connection.closed;
    const payload = await this.answerTo(request.id, `${operation.name} via ${requestTopic}`, timeoutMs, async sending => {
      // Subscribed once for every call this consumer will make on this
      // subtree; which answer belongs to which call is the envelope's
      // business, not the topic's.
      await this.listenOn(connection, client, subtree, separatorFor(mqttFlavor), qos);
      if (sending()) await client.publishAsync(requestTopic, request.payload, { qos, retain: false });
    });
    return this.valueOf(operation, payload);
  }

  /**
   * Sends a call and waits for its answer, both within one limit: a
   * messaging broker that is away keeps the sending waiting too.
   *
   * @param send sends the call; asks `sending()` right before, which says
   *   whether anybody still waits and that from now on it may arrive
   */
  private async answerTo(
    id: string, what: string, timeoutMs: number, send: (sending: () => boolean) => Promise<void>,
  ): Promise<Uint8Array> {
    let sent = false;
    let timer: ReturnType<typeof setTimeout> | undefined;
    try {
      return await new Promise<Uint8Array>((resolve, reject) => {
        this.waiting.set(id, { deliver: resolve, fail: reject });
        timer = setTimeout(() => reject(new DdsrTransportError(
          `${this.flavorKind} call timed out after ${timeoutMs}ms: ${what}`, undefined, { repeatable: !sent })), timeoutMs);
        send(() => {
          if (!this.waiting.has(id)) return false;
          sent = true;
          return true;
        }).catch((error: unknown) => reject(error instanceof DdsrTransportError ? error
          : new DdsrTransportError(`${this.flavorKind} call not sent: ${what} — ${String(error)}`, error,
            { repeatable: !sent })));
      });
    } finally {
      // The subscription stays: it is the consumer's inbox, not this
      // call's. What goes is the expectation of an answer.
      clearTimeout(timer);
      this.waiting.delete(id);
    }
  }

  /** What an answer says: the value, or the failure as the error it is. */
  private valueOf(operation: ServiceOperation, payload: Uint8Array): unknown {
    const response = decodeResponse(payload);
    if (response.error !== undefined) {
      // MQTT has no status to bind an error to, and needs none: the
      // answer carries the Diagnostic, and its code is the declared
      // error it is - what the REST plugin reads off the status.
      const declared = declaredByCode(operation, response.code);
      if (declared) throw new DdsrServiceError(response.error, declared);
      throw new Error(`${this.flavorKind} call failed: ${operation.name} — ${response.error}`);
    }
    return asDeclared(response.value, operation.returnValue?.type);
  }

  /** The messages of a session as the values they carry; one holding a Diagnostic is the failure it ended with. */
  private valuesOf(operation: ServiceOperation, messages: AsyncIterableIterator<Uint8Array>): AsyncIterable<unknown> {
    const values = async function* (valueOf: (payload: Uint8Array) => unknown): AsyncGenerator<unknown> {
      for await (const payload of messages) yield valueOf(payload);
    };
    return leavable(values(payload => this.valueOf(operation, payload)), () => void messages.return?.());
  }

  /**
   * One receiver of a broadcast: what arrives waits in a buffer of this
   * receiver, as large as `streamBuffer` says, and the contract's overflow
   * policy decides when it is full - `DISCARD_OLDEST` drops the oldest,
   * `FAIL` ends the stream once what it holds is taken. `BLOCK` cannot be
   * done here (an mqtt.js or amqplib subscription cannot be held up on
   * its own), so it fails too: nothing is lost unnoticed.
   */
  private broadcastOf(
    operation: ServiceOperation, connection: Connection, client: MqttRpcClientLike, channel: string, qos: 0 | 1 | 2,
  ): AsyncIterable<unknown> {
    const contract = String(operation.returnValue?.overflow ?? 'FAIL');
    const size = this.options.streamBuffer?.size ?? DEFAULT_STREAM_BUFFER.size;
    const queue = new BoundedQueue<Uint8Array>(size, contract === 'DISCARD_OLDEST' ? 'DISCARD_OLDEST' : 'FAIL');
    let over: { error?: Error } | undefined;
    let wake: (() => void) | undefined;
    const notify = () => {
      const waiting = wake;
      wake = undefined;
      waiting?.();
    };
    const end = (error?: Error) => {
      over ??= { error };
      notify();
    };
    const receiver: BroadcastReceiver = {
      deliver: payload => {
        // Once a value did not fit, none is taken any more: what is held
        // is delivered, then the failure, and never a value after a gap.
        if (over) return;
        if (!queue.push(payload)) {
          end(new Error(`the broadcast of ${operation.name} on ${channel} fell behind: its buffer of ${size}`
            + ' values was full and the contract says a receiver that falls behind fails'));
        }
        notify();
      },
      fail: end,
    };
    const timeoutMs = this.options.timeoutMs ?? 10_000;
    const values = async function* (): AsyncGenerator<unknown> {
      const unheard = setTimeout(() => end(new DdsrTransportError(
        `no subscription to the broadcast of ${operation.name} on ${channel} within ${timeoutMs}ms`)), timeoutMs);
      const leave = receive(connection, client, channel, qos, receiver, () => clearTimeout(unheard));
      try {
        while (true) {
          while (queue.length === 0 && !over) {
            await new Promise<void>(resolve => { wake = resolve; });
          }
          const payload = queue.shift();
          if (payload === undefined) {
            if (over?.error) throw over.error;
            return;
          }
          const message = decodeBroadcast(payload);
          if (!message) continue;
          if (message.end) return;
          if (message.error !== undefined) {
            const declared = declaredByCode(operation, message.code);
            if (declared) throw new DdsrServiceError(message.error, declared);
            throw new Error(`the broadcast of ${operation.name} failed: ${message.error}`);
          }
          yield asDeclared(message.value, operation.returnValue?.type);
        }
      } finally {
        clearTimeout(unheard);
        leave();
      }
    };
    return leavable(values(), () => end());
  }

  /** One subscription per reply subtree, taken the first time it is needed; whoever comes meanwhile waits for it. */
  private async listenOn(
    connection: Connection, client: MqttRpcClientLike, subtree: string, separator: string, qos: 0 | 1 | 2,
  ): Promise<void> {
    let subscribing = connection.subscribed.get(subtree);
    if (!subscribing) {
      // One level, where a call answered once is answered; a session's
      // channel lies a level deeper and is subscribed by the session, so
      // no message matches two subscriptions of this connection.
      subscribing = client.subscribeAsync(`${subtree}${separator}${separator === '.' ? '*' : '+'}`, { qos });
      connection.subscribed.set(subtree, subscribing);
      subscribing.catch(() => connection.subscribed.delete(subtree));
    }
    await subscribing;
  }

  /**
   * Closes every broker connection this plugin opened. What still waits
   * on one - a call, a stream, a broadcast - ends with an error.
   */
  async close(): Promise<void> {
    const closed = new DdsrTransportError(`the ${this.flavorKind} plugin was closed`);
    for (const waiting of [...this.waiting.values()]) waiting.fail(closed);
    const connections = [...this.connections.values()];
    this.connections.clear();
    await Promise.all(connections.map(async connection => {
      for (const { receivers } of connection.broadcasts.values()) {
        for (const receiver of [...receivers]) receiver.fail(closed);
      }
      connection.closed = closed;
      connection.giveUp(closed);
      if (connection.client) await endConnection(connection.client);
    }));
  }

  private connectionFor(flavor: MessagingFlavor): Connection {
    const url = this.options.brokerUrl ?? toArray<string>(flavor.brokers)[0];
    if (!url) {
      throw new Error('MessagingFlavor announces no brokers and the plugin has no brokerUrl override');
    }
    const key = `${url} ${flavor.exchange ?? ''}`;
    const known = this.connections.get(key);
    if (known) return known;
    const connection = this.connect(url, flavor.exchange || undefined);
    this.connections.set(key, connection);
    // One that failed is not kept: the next call tries again.
    connection.opening.catch(() => {
      if (this.connections.get(key) === connection) this.connections.delete(key);
    });
    return connection;
  }

  private connect(url: string, exchange: string | undefined): Connection {
    const limit = this.options.connectTimeoutMs ?? DEFAULT_CONNECT_TIMEOUT_MS;
    const factory = this.options.clientFactory ?? connectMessaging;
    let giveUp: (error: Error) => void = () => undefined;
    let over = false;
    const opening = new Promise<MqttRpcClientLike>((resolve, reject) => {
      const failed = (reason: string, cause?: unknown) => giveUp(
        new DdsrTransportError(`no connection to ${shown(url)}${reason}`, cause, { repeatable: true }));
      // A little later than the one of the factory, which knows more.
      const timer = setTimeout(() => failed(` within ${limit}ms (connectTimeoutMs)`), limit + 250);
      giveUp = error => {
        over = true;
        clearTimeout(timer);
        reject(error);
      };
      (async () => factory(url, this.options.clientId ?? `ddsr-rpc-${randomUUID().slice(0, 8)}`, this.options.tls,
        { exchange, username: this.options.username, password: this.options.password, connectTimeoutMs: limit }))()
        .then(client => {
          clearTimeout(timer);
          if (over) {
            void endConnection(client);
            return;
          }
          client.on('message', (topic, payload) => this.onMessage(connection, topic, payload));
          connection.client = client;
          resolve(client);
        }, (error: unknown) => failed(`: ${String((error as Error)?.message ?? error)}`, error));
    });
    const connection: Connection = {
      opening, giveUp: error => giveUp(error), subscribed: new Map(), broadcasts: new Map(),
    };
    return connection;
  }

  private onMessage(connection: Connection, topic: string, payload: Uint8Array): void {
    const broadcast = connection.broadcasts.get(topic);
    if (broadcast) {
      for (const receiver of broadcast.receivers) receiver.deliver(payload);
      return;
    }
    try {
      // Only whose message it is; what it says is read by whoever waits
      // for it, who can then also be told that it is unreadable.
      const correlationId = readStructured(payload).attributes.extensions[CE_EXTENSION_CORRELATION_ID];
      if (!correlationId) {
        this.log(`a message on ${topic} that names no call skipped`);
        return;
      }
      // Nobody waiting: a late answer after a timeout - drop it.
      this.waiting.get(correlationId)?.deliver(payload);
    } catch (error) {
      this.log(`undecodable rpc response skipped: ${String(error)}`);
    }
  }
}

/** Adds a receiver to a broadcast; the first one subscribes, the last one that leaves ends that. */
function receive(
  connection: Connection, client: MqttRpcClientLike, channel: string, qos: 0 | 1 | 2,
  receiver: BroadcastReceiver, heard: () => void,
): () => void {
  let broadcast = connection.broadcasts.get(channel);
  if (!broadcast) {
    broadcast = { subscribing: client.subscribeAsync(channel, { qos }), receivers: new Set() };
    connection.broadcasts.set(channel, broadcast);
  }
  const joined = broadcast;
  joined.receivers.add(receiver);
  if (connection.closed) receiver.fail(connection.closed);
  joined.subscribing.then(heard, (error: unknown) => {
    // Not kept: whoever comes next tries again.
    if (connection.broadcasts.get(channel) === joined) connection.broadcasts.delete(channel);
    receiver.fail(error instanceof Error ? error : new Error(String(error)));
  });
  return () => {
    joined.receivers.delete(receiver);
    if (joined.receivers.size > 0 || connection.broadcasts.get(channel) !== joined) return;
    connection.broadcasts.delete(channel);
    // Not waited for: with the broker away it would take until it is back.
    client.unsubscribeAsync(channel).catch(() => undefined);
  };
}
