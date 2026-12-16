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
  CE_EXTENSION_BEARER_TOKEN, CE_EXTENSION_CORRELATION_ID, DdsrClientError, asDeclared, DdsrServiceError, bearerScheme, declaredByCode,
  demandsAuthentication, readStructured, toArray,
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
import type { AmqpConnectOptions } from './amqp-client.js';
import { BoundedQueue, DEFAULT_STREAM_BUFFER, SESSION, SESSION_LEASE, requestSession } from './messaging-session.js';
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
  /** Reply wait in milliseconds; default 10s. */
  timeoutMs?: number;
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
  private readonly clientsByUrl = new Map<string, Promise<MqttRpcClientLike>>();
  private readonly pending = new Map<string, (payload: Uint8Array) => void>();
  /** The broadcasts received now, by channel: every receiver of each (#252). */
  private readonly broadcasts = new Map<string, Set<(payload: Uint8Array) => void>>();

  /** The sessions of the streams open now, by their id: every message of theirs, as it arrives. */
  private readonly streams = new Map<string, (payload: Uint8Array) => void>();
  private readonly subscribed = new Set<string>();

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
    const client = await this.clientFor(mqttFlavor);

    const requestTopic = requestTopicFor(mqttFlavor, mqttOp);
    const qos = qosFor(mqttFlavor, mqttOp);
    const timeoutMs = this.options.timeoutMs ?? 10_000;
    // The reply topic is chosen before the request exists, because the
    // request has to carry it — and it sits under THIS consumer's
    // subtree, so a broker can be told who may read what. An id alone
    // separates by obscurity, which is not a separation a deployment
    // can enforce.
    const consumer = topicSegment(this.options.consumer ?? this.options.originLabel ?? 'ts');
    const subtree = replySubtreeFor(mqttFlavor, mqttOp, consumer);
    const source = `/consumer/${this.options.originLabel ?? 'ts'}`;
    const provisional = randomUUID();
    const replyTo = `${subtree}${separatorFor(mqttFlavor)}${provisional}`;
    const token = await this.bearerFor(flavor, operation);
    const carrying: Record<string, string> = token ? { [CE_EXTENSION_BEARER_TOKEN]: token } : {};
    const request = encodeRequest(operation, params, replyTo, source, mqttOp, carrying);

    // Subscribed once for every call this consumer will make on this
    // subtree; which answer belongs to which call is the envelope's
    // business, not the topic's.
    if (String(operation.returnValue?.delivery ?? '') === 'BROADCAST') {
      // A stream every receiver shares (#252): nothing is sent, the
      // operation's channel is subscribed to when the first value is
      // asked for.
      return this.broadcastOf(operation, client, requestTopic, qos);
    }
    await this.listenOn(client, subtree, separatorFor(mqttFlavor), qos);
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
          { ...carrying, [CE_EXTENSION_CORRELATION_ID]: sessionId, [SESSION]: 'open', [SESSION_LEASE]: String(lease) })
          .payload,
        register: (sessionId, deliver) => { this.streams.set(sessionId, deliver); },
        unregister: sessionId => { this.streams.delete(sessionId); },
        describe: `the stream of ${operation.name} via ${requestTopic}`,
      }));
    }
    try {
      const answer = new Promise<Uint8Array>((resolve, reject) => {
        this.pending.set(request.id, resolve);
        setTimeout(() => {
          if (this.pending.delete(request.id)) {
            reject(new Error(
              `MQTT call timed out after ${timeoutMs}ms: ${operation.name} via ${requestTopic}`));
          }
        }, timeoutMs).unref?.();
      });
      await client.publishAsync(requestTopic, request.payload, { qos, retain: false });
      const payload = await answer;
      const response = decodeResponse(payload);
      if (response.error !== undefined) {
        // MQTT has no status to bind an error to, and needs none: the
        // answer carries the Diagnostic, and its code is the declared
        // error it is - what the REST plugin reads off the status.
        const declared = declaredByCode(operation, response.code);
        if (declared) throw new DdsrServiceError(response.error, declared);
        throw new Error(`MQTT call failed: ${operation.name} — ${response.error}`);
      }
      return asDeclared(response.value, operation.returnValue?.type);
    } finally {
      // The subscription stays: it is the consumer's inbox, not this
      // call's. What goes is the expectation of an answer.
      this.pending.delete(request.id);
    }
  }

  /** The messages of a session as the values they carry; one holding a Diagnostic is the failure it ended with. */
  private async *valuesOf(operation: ServiceOperation, messages: AsyncGenerator<Uint8Array>): AsyncGenerator<unknown> {
    for await (const payload of messages) {
      const response = decodeResponse(payload);
      if (response.error !== undefined) {
        const declared = declaredByCode(operation, response.code);
        if (declared) throw new DdsrServiceError(response.error, declared);
        throw new Error(`MQTT call failed: ${operation.name} — ${response.error}`);
      }
      yield response.value;
    }
  }

  /**
   * One receiver of a broadcast: what arrives waits in a buffer of this
   * receiver, as large as `streamBuffer` says, and the contract's overflow
   * policy decides when it is full - `DISCARD_OLDEST` drops the oldest,
   * `FAIL` ends the stream once what it holds is taken. `BLOCK` cannot be
   * done here (an mqtt.js or amqplib subscription cannot be held up on
   * its own), so it fails too: nothing is lost unnoticed.
   */
  private async *broadcastOf(
    operation: ServiceOperation, client: MqttRpcClientLike, channel: string, qos: 0 | 1 | 2,
  ): AsyncGenerator<unknown> {
    const contract = String(operation.returnValue?.overflow ?? 'FAIL');
    const size = this.options.streamBuffer?.size ?? DEFAULT_STREAM_BUFFER.size;
    const queue = new BoundedQueue<Uint8Array>(size, contract === 'DISCARD_OLDEST' ? 'DISCARD_OLDEST' : 'FAIL');
    let overflowed = false;
    let wake: (() => void) | undefined;
    const deliver = (payload: Uint8Array) => {
      if (!queue.push(payload)) overflowed = true;
      const waiting = wake;
      wake = undefined;
      waiting?.();
    };
    let receivers = this.broadcasts.get(channel);
    const first = !receivers;
    if (!receivers) {
      receivers = new Set();
      this.broadcasts.set(channel, receivers);
    }
    receivers.add(deliver);
    try {
      if (first) await client.subscribeAsync(channel, { qos });
      while (true) {
        while (queue.length === 0 && !overflowed) {
          await new Promise<void>(resolve => { wake = resolve; });
        }
        const payload = queue.shift();
        if (payload === undefined) {
          throw new Error(`the broadcast of ${operation.name} on ${channel} fell behind: its buffer of ${size}`
            + ' values was full and the contract says a receiver that falls behind fails');
        }
        const message = decodeBroadcast(payload);
        if (!message) continue;
        if (message.end) return;
        if (message.error !== undefined) {
          const declared = declaredByCode(operation, message.code);
          if (declared) throw new DdsrServiceError(message.error, declared);
          throw new Error(`the broadcast of ${operation.name} failed: ${message.error}`);
        }
        yield message.value;
      }
    } finally {
      receivers.delete(deliver);
      if (receivers.size === 0) {
        this.broadcasts.delete(channel);
        await client.unsubscribeAsync(channel).catch(() => undefined);
      }
    }
  }

  /** One subscription per reply subtree, taken the first time it is needed. */
  private async listenOn(
    client: MqttRpcClientLike, subtree: string, separator: string, qos: 0 | 1 | 2,
  ): Promise<void> {
    if (this.subscribed.has(subtree)) return;
    this.subscribed.add(subtree);
    try {
      // One level, where a call answered once is answered; a session's
      // channel lies a level deeper and is subscribed by the session, so
      // no message matches two subscriptions of this connection.
      await client.subscribeAsync(`${subtree}${separator}${separator === '.' ? '*' : '+'}`, { qos });
    } catch (error) {
      this.subscribed.delete(subtree);
      throw error;
    }
  }

  /** Closes every broker connection this plugin opened. */
  async close(): Promise<void> {
    this.subscribed.clear();
    for (const clientPromise of this.clientsByUrl.values()) {
      const client = await clientPromise.catch(() => undefined);
      await client?.endAsync().catch(() => undefined);
    }
    this.clientsByUrl.clear();
  }

  private clientFor(flavor: MessagingFlavor): Promise<MqttRpcClientLike> {
    const brokers = toArray<string>(flavor.brokers);
    const url = this.options.brokerUrl ?? brokers[0];
    if (!url) {
      throw new Error('MessagingFlavor announces no brokers and the plugin has no brokerUrl override');
    }
    let clientPromise = this.clientsByUrl.get(url);
    if (!clientPromise) {
      const factory = this.options.clientFactory ?? connectMessaging;
      clientPromise = Promise.resolve(
        factory(url, this.options.clientId ?? `ddsr-rpc-${randomUUID().slice(0, 8)}`, this.options.tls,
          { exchange: flavor.exchange || undefined, username: this.options.username, password: this.options.password })
      ).then(client => {
        client.on('message', (topic, payload) => this.onMessage(topic, payload));
        return client;
      });
      this.clientsByUrl.set(url, clientPromise);
    }
    return clientPromise;
  }

  private onMessage(topic: string, payload: Uint8Array): void {
    const receivers = this.broadcasts.get(topic);
    if (receivers) {
      for (const deliver of receivers) deliver(payload);
      return;
    }
    try {
      // A session's control messages carry no result: by the correlation
      // first, decoded as an answer only where one is awaited.
      const correlationId = readStructured(payload).attributes.extensions[CE_EXTENSION_CORRELATION_ID];
      const stream = correlationId ? this.streams.get(correlationId) : undefined;
      if (stream) {
        stream(payload);
        return;
      }
      const response = decodeResponse(payload);
      const waiter = this.pending.get(response.correlationId);
      if (waiter) {
        this.pending.delete(response.correlationId);
        waiter(payload);
      }
      // No waiter: a late answer after timeout/unsubscribe — drop it.
    } catch (error) {
      this.log(`undecodable rpc response skipped: ${String(error)}`);
    }
  }
}
