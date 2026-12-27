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

import type { FlavorPlugin, TokenSupplier } from '@ddsr/client';
import {
  CE_EXTENSION_CORRELATION_ID, CE_HEADER_PREFIX, CE_TYPE_INVOKE, DdsrClientError, DdsrServiceError,
  DdsrTransportError, apiKeyScheme, atOwnBroker, bearerScheme, demandsAuthentication, describing, isUnderBroker, leavable,
  newEnvelope, providerToken, toArray, toHeaders,
} from '@ddsr/client';
import type {
  ServiceFlavor,
  ServiceOperationFlavor,
  ServiceOperation,
  RestExceptionBinding,
  RestFlavor,
  RestOperationFlavor,
} from '@ddsr/model';
import { FlavorKind } from '@ddsr/model';
import { buildRequest } from './request-builder.js';
import { parseResponse } from './response-parser.js';
import { NO_TRACER, carrierOver, type CallSpan, type CallTracer } from '@ddsr/telemetry';
import { DEFAULT_MAX_EVENT_SIZE, STREAM_MEDIA_TYPE, eventsOf, streams, valuesOf } from './rest-streams.js';

/**
 * REST FlavorPlugin — translates ServiceOperation invocations into
 * fetch() calls based on RestFlavor and RestOperationFlavor metadata.
 *
 * Used for both broker communication and provider service calls.
 */
/** Construction options; a bare fetch function is still accepted for compatibility. */
export interface RestFlavorPluginOptions {
  fetchFn?: typeof fetch;
  /**
   * Per-invocation timeout in milliseconds (#59). A registered provider
   * that no longer answers surfaces as a DdsrTransportError instead of
   * a hang, and the tracked locator rebinds. 0 = none. Default 10000. For
   * a stream it is how long the first answer may take, and how long the
   * connection may be silent afterwards - at least 15 seconds there,
   * because a provider with nothing to say sends a sign every five.
   */
  timeoutMillis?: number;
  /**
   * The largest event of a stream this side reads, in characters; default
   * 16 Mi. A stream that brings a larger one fails.
   */
  maxEventSize?: number;
  /**
   * Which system this is, for the CloudEvents `source` of every call
   * (#101). The same identity the origin header carries, worn twice
   * because the readers are different: the header is read by this
   * registry, the attribute by anything that reads CloudEvents.
   */
  originLabel?: string;
  log?: (message: string) => void;
  /**
   * Whoever is watching calls (#146). The invocation is the half a
   * cross-language trace hangs on: the context written here is what a
   * Java provider reads back out.
   */
  tracer?: CallTracer;
  /**
   * The origin token of the runtime this plugin belongs to (#125), for
   * the `X-DDSR-Origin` header of an invocation and for the span. The
   * Java client puts it on every call through one filter; here the
   * broker calls get it from the client and an invocation from this.
   */
  origin?: string;
  /**
   * Where this node's tokens come from (SECURITY.md §6), e.g. the same
   * `clientCredentials(...)` the client shows the broker. Asked per call
   * for the audience the target's bearer scheme names — never the
   * broker's token: a provider must not receive one it could replay.
   */
  tokenSupplier?: TokenSupplier;
  /**
   * The API keys this node presents to endpoints whose flavor offers an
   * `ApiKeyScheme` (#299), asked by host (`scheme://host[:port]`) and the
   * scheme's name; undefined when it holds none. Used when no bearer token
   * is. The twin of Java's ApiKeySupplier.
   */
  apiKeys?: ApiKeySupplier;
}

/** The key this node presents to one endpoint, or undefined (#299). */
export type ApiKeySupplier = (host: string, scheme: string) => string | undefined | Promise<string | undefined>;

/** An API key and where it travels. */
interface PlacedKey {
  in: string;
  name: string;
  value: string;
}

export class RestFlavorPlugin implements FlavorPlugin {
  readonly flavorKind = 'REST';
  /** A stream comes back as Server-Sent Events (#252). */
  readonly carriesStreams = true;
  private readonly fetchFn: typeof fetch;
  private readonly timeoutMillis: number;
  private readonly maxEventSize: number;
  private readonly source: string;
  private readonly log: (message: string) => void;
  private readonly tracer: CallTracer;
  private readonly origin: string | undefined;
  private readonly tokenSupplier: TokenSupplier | undefined;
  /** The brokers of the clients this plugin belongs to, and the token each is shown. */
  private readonly brokers = new Map<string, TokenSupplier | undefined>();
  private readonly apiKeys: ApiKeySupplier | undefined;

  constructor(fetchFnOrOptions?: typeof fetch | RestFlavorPluginOptions) {
    const options: RestFlavorPluginOptions =
      typeof fetchFnOrOptions === 'function' ? { fetchFn: fetchFnOrOptions } : (fetchFnOrOptions ?? {});
    this.fetchFn = options.fetchFn ?? globalThis.fetch.bind(globalThis);
    this.timeoutMillis = options.timeoutMillis ?? 10_000;
    this.maxEventSize = options.maxEventSize ?? DEFAULT_MAX_EVENT_SIZE;
    this.source = `/consumer/${options.originLabel ?? 'ts'}`;
    this.log = options.log ?? ((m) => console.error(`[ddsr-rest] ${m}`));
    this.tracer = options.tracer ?? NO_TRACER;
    this.origin = options.origin;
    this.tokenSupplier = options.tokenSupplier;
    this.apiKeys = options.apiKeys;
  }

  callsBroker(brokerUrl: string, tokens: TokenSupplier | undefined): void {
    this.brokers.set(brokerUrl, tokens);
  }

  /** The announced address, or for what asks for the token of an own broker that broker's (`atOwnBroker`). */
  private addressOf(flavor: ServiceFlavor, url: string): string {
    for (const brokerUrl of this.brokers.keys()) {
      if (isUnderBroker(url, brokerUrl)) return url;
    }
    for (const [brokerUrl, tokens] of this.brokers) {
      for (const supplier of [tokens, this.tokenSupplier]) {
        const here = atOwnBroker(url, flavor, brokerUrl, supplier);
        if (here !== url) return here;
      }
    }
    return url;
  }

  /**
   * The token a call to this target carries: the broker's for what the
   * broker serves itself, by address, and for a provider what
   * `providerToken` decides — the twin of the Java RestServiceInvoker.
   */
  private async bearerFor(flavor: ServiceFlavor, operation: ServiceOperation, url: string): Promise<string | undefined> {
    if (!bearerScheme(flavor)) {
      return undefined;
    }
    for (const [brokerUrl, tokens] of this.brokers) {
      if (isUnderBroker(url, brokerUrl)) {
        return tokens?.();
      }
    }
    return providerToken(flavor, operation, this.tokenSupplier);
  }

  /**
   * The API key a call to this target presents, when its flavor offers an
   * API-key scheme and no bearer token is used: the one configured for the
   * host and scheme. A guarded operation without one fails here, saying
   * why — the twin of the Java RestServiceInvoker.apiKeyFor.
   */
  private async apiKeyFor(flavor: ServiceFlavor, operation: ServiceOperation, url: string): Promise<PlacedKey | undefined> {
    const scheme = apiKeyScheme(flavor);
    if (!scheme) {
      return undefined;
    }
    const host = new URL(url).origin;
    const value = this.apiKeys ? await this.apiKeys(host, scheme.name) : undefined;
    if (value === undefined || value === null) {
      if (demandsAuthentication(operation)) {
        throw new DdsrClientError(
          `'${operation.name}' needs an API key (scheme ${scheme.name}) for ${host}, and this node holds none — give the plugin apiKeys`);
      }
      return undefined;
    }
    // HEADER is the default literal and may be absent from a document
    const location = scheme.in ? String(scheme.in) : 'HEADER';
    return { in: location, name: scheme.parameterName, value };
  }

  private streamOf(operation: ServiceOperation, restOpFlavor: RestOperationFlavor, url: string,
    init: RequestInit): AsyncIterable<unknown> {
    const connection = new AbortController();
    return leavable(
      streamValues(this.fetchFn, this.timeoutMillis, this.maxEventSize, operation, restOpFlavor, url, init, connection),
      () => connection.abort());
  }

  canHandle(flavor: ServiceFlavor): boolean {
    return (
      flavor.kind === FlavorKind.REST ||
      (flavor as any).eClass?.()?.getName?.() === 'RestFlavor'
    );
  }

  async invoke(
    operation: ServiceOperation,
    params: Record<string, unknown>,
    flavor: ServiceFlavor,
    operationFlavor: ServiceOperationFlavor
  ): Promise<unknown> {
    const restFlavor = flavor as RestFlavor;
    const restOpFlavor = operationFlavor as RestOperationFlavor;
    const request = buildRequest(operation, params, restFlavor, restOpFlavor);
    // A stream (Parameter.delivery) comes back as Server-Sent Events,
    // sent when the first value is asked for (#252).
    const streamed = streams(operation);
    request.url = this.addressOf(flavor, request.url);
    const bearer = await this.bearerFor(flavor, operation, request.url);
    const key = bearer ? undefined : await this.apiKeyFor(flavor, operation, request.url);
    if (key?.in === 'QUERY') {
      const url = new URL(request.url);
      url.searchParams.append(key.name, key.value);
      request.url = url.toString();
    }
    // Binary mode (#101): the attributes as ce-* headers, the body
    // untouched. The envelope goes in FIRST, so a contract that binds a
    // parameter to a header wins over it — the call is what the
    // contract says, the envelope is what carries it.
    const envelope = newEnvelope(CE_TYPE_INVOKE, this.source);
    envelope.subject = operation.name ?? undefined;
    // A call whose body is a model object says what schema it adheres
    // to; one without a body names none.
    describing(envelope, request.body);
    // The trace context travels as the W3C header, which is what an
    // instrumented provider reads — in any language. Written after the
    // span exists, because what travels must name THIS call.
    const context: Record<string, string> = {};
    const span = this.tracer.calling(spanNameOf(operation), carrierOver(context));
    span
      .attribute('rpc.system', 'fennec.services')
      .attribute('rpc.method', operation.name ?? undefined)
      .attribute('server.address', request.url)
      .attribute('fennec.flavor', 'REST')
      .attribute('fennec.origin', this.origin);
    const init: RequestInit = {
      ...request.init,
      // Never followed: the arguments and the key of this call are for
      // this provider, not for wherever it points to.
      redirect: 'manual',
      headers: {
        ...toHeaders(envelope),
        ...(this.origin ? { 'X-DDSR-Origin': this.origin } : {}),
        ...(request.init.headers as Record<string, string>),
        ...context,
        ...(bearer ? { Authorization: `Bearer ${bearer}` } : {}),
        ...(key?.in === 'HEADER' ? { [key.name]: key.value } : {}),
        ...(key?.in === 'COOKIE' ? { Cookie: `${key.name}=${encodeURIComponent(key.value)}` } : {}),
      },
      ...(this.timeoutMillis > 0 && !streamed ? { signal: AbortSignal.timeout(this.timeoutMillis) } : {}),
    };
    if (streamed) {
      span.end();
      return this.streamOf(operation, restOpFlavor, request.url, init);
    }
    try {
      return await this.answerTo(operation, restOpFlavor, request.url, init, envelope.id, span);
    } catch (error) {
      span.failed(error instanceof DdsrTransportError ? error.cause ?? error : error);
      throw error;
    } finally {
      span.end();
    }
  }

  private async answerTo(operation: ServiceOperation, restOpFlavor: RestOperationFlavor, url: string,
    init: RequestInit, callId: string, span: CallSpan): Promise<unknown> {
    let response: Response;
    let body: string;
    try {
      response = await this.fetchFn(url, init);
      span.attribute('http.response.status_code', String(response.status));
      // The time limit covers the body too: a provider that begins to
      // answer and goes silent is as gone as one that never did.
      body = await response.text();
    } catch (error) {
      // fetch rejects (TypeError) when the peer is unreachable, and with an
      // AbortError/TimeoutError when the signal fires: the provider is
      // registered but not answering (#59).
      throw unanswered(operation, url, init, error);
    }

    // An answer says which call it answers. Over HTTP the connection
    // already said it, so a mismatch cannot normally happen — which is
    // why it is worth a line if it ever does.
    const correlation = response.headers.get(`${CE_HEADER_PREFIX}${CE_EXTENSION_CORRELATION_ID}`);
    if (correlation && correlation !== callId) {
      this.log(`the answer to ${operation.name} correlates with ${correlation},`
        + ` not with the request ${callId}`);
    }

    if (!response.ok) throw refusedCall(operation, restOpFlavor, url, response, body);
    return parseResponse(response.headers.get('Content-Type') ?? '', body, operation);
  }
}

/** A stream may be silent for three of the provider's signs of life before it counts as dead. */
const LEAST_IDLE_MILLIS = 15_000;

/**
 * What a status other than 2xx means. One the flavor binds to a declared
 * error is that error: the provider side answers a raised
 * ServiceException with exactly this status (RestDispatcher.failed), and
 * the body is its message.
 */
function refusedCall(operation: ServiceOperation, restOpFlavor: RestOperationFlavor, url: string,
  response: Response, body: string): Error {
  const declared = toArray<RestExceptionBinding>(restOpFlavor?.exceptionBindings)
    .find(binding => Number(binding.status) === response.status && binding.exception);
  if (declared) {
    return new DdsrServiceError(body || `${declared.exception.name} (${response.status})`,
      declared.exception, response.status);
  }
  if (response.type === 'opaqueredirect' || (response.headers.has('Location') && response.status >= 300
      && response.status < 400)) {
    return new DdsrClientError(`${operation.name} at ${url} was answered with a redirect, and a call does not`
      + ' follow one: the address the provider announces has to be the one it answers at');
  }
  return new Error(`REST call failed: ${response.status} ${response.statusText} — ${url}\n${body}`);
}

/** A call without an answer, and whether it may simply be made again. */
function unanswered(operation: ServiceOperation, url: string, init: RequestInit, error: unknown): DdsrTransportError {
  return new DdsrTransportError(`invoking ${operation.name} at ${url} failed: ${describe(error)}`, error,
    { repeatable: neverSent(error) || /^(GET|HEAD|PUT|DELETE)$/.test(init.method ?? 'GET') });
}

/** Whether the connection itself could not be made, so that the provider got nothing. */
function neverSent(error: unknown): boolean {
  const failure = ((error as Error | undefined)?.cause ?? error) as
    { code?: string; syscall?: string; errors?: unknown[] } | undefined;
  if (Array.isArray(failure?.errors) && failure.errors.length > 0) return failure.errors.every(neverSent);
  return failure?.code === 'UND_ERR_CONNECT_TIMEOUT' || failure?.code === 'ECONNREFUSED'
    || failure?.syscall === 'connect' || failure?.syscall === 'getaddrinfo';
}

/**
 * The values of a stream answered over REST. The request goes out when
 * the first value is asked for; leaving the loop early aborts it, which
 * closes the connection - the provider's sign that nobody listens.
 */
async function* streamValues(
  fetchFn: typeof fetch, timeoutMillis: number, maxEventSize: number, operation: ServiceOperation,
  restOpFlavor: RestOperationFlavor, url: string, init: RequestInit, connection: AbortController,
): AsyncGenerator<unknown> {
  /** Ends the connection when the work takes longer than allowed. */
  const within = async <T>(millis: number, what: string, work: Promise<T>): Promise<T> => {
    const timer = timeoutMillis > 0
      ? setTimeout(() => connection.abort(new Error(`${what} within ${millis}ms`)), millis) : undefined;
    try {
      return await work;
    } finally {
      clearTimeout(timer);
    }
  };
  let response: Response;
  let refusal: string | undefined;
  try {
    [response, refusal] = await within(timeoutMillis, 'no answer', (async () => {
      const answer = await fetchFn(url, {
        ...init,
        headers: { ...(init.headers as Record<string, string>), Accept: STREAM_MEDIA_TYPE },
        signal: connection.signal,
      });
      return [answer, answer.ok ? undefined : await answer.text()] as [Response, string | undefined];
    })());
  } catch (error) {
    throw unanswered(operation, url, init, error);
  }
  try {
    if (refusal !== undefined) throw refusedCall(operation, restOpFlavor, url, response, refusal);
    if (!response.body) {
      throw new DdsrTransportError(`the stream of ${operation.name} came without a body`);
    }
    const idle = Math.max(timeoutMillis, LEAST_IDLE_MILLIS);
    const chunks = async function* (body: AsyncIterable<Uint8Array>): AsyncGenerator<Uint8Array> {
      const reader = body[Symbol.asyncIterator]();
      try {
        for (;;) {
          const next = await within(idle, 'no sign of life', reader.next());
          if (next.done) return;
          yield next.value;
        }
      } catch (error) {
        throw new DdsrTransportError(`the stream of ${operation.name} broke off: ${describe(error)}`, error);
      } finally {
        connection.abort();
      }
    };
    yield* valuesOf(operation, eventsOf(chunks(response.body as unknown as AsyncIterable<Uint8Array>), maxEventSize));
  } finally {
    connection.abort();
  }
}

/**
 * What to call this call in a trace: the contract and the operation,
 * which is what a reader groups by and what the Java side calls the
 * serving half. Never the URL — a path with an id in it is a name
 * nobody can group by.
 */
function spanNameOf(operation: ServiceOperation): string {
  const contract = (operation as { eContainer?: () => unknown }).eContainer?.() as
    { name?: string } | undefined;
  return contract?.name ? `${contract.name}/${operation.name}` : String(operation.name);
}

function describe(error: unknown): string {
  if (error instanceof Error) return error.name === 'TimeoutError' || error.name === 'AbortError'
    ? `timeout after the configured limit (${error.name})`
    : `${error.name}: ${error.message}`;
  return String(error);
}
