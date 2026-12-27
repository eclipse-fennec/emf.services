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

import type {
  Parameter,
  RestExceptionBinding,
  RestFlavor,
  RestOperationFlavor,
  RestParameterBinding,
  ServiceOperation,
} from '@ddsr/model';
import { HttpMethod, ParameterBinding } from '@ddsr/model';
import {
  FailureForCaller, KeysUnavailableError, asDeclared, callerCheckOf, checkCall, decodeInvocation,
  demandsAuthentication, encodeResult, isEObject, literalOf, raisesDeclared, resultRoots, serializeToXmi, statedMode,
  stop, toArray, undeclaredFailure,
} from '@ddsr/client';
import type { CallRefusal, CertificateVerifier, ClientCertificate, JwtVerifier, ServingMode } from '@ddsr/client';
import { RestBroadcast, STREAM_MEDIA_TYPE, framesOf, isAsyncIterable, streams } from './rest-streams.js';
import { bodyIsAnInvocation, boundParameter, isBytes, manyValued, unboundBodyParameter, wireNameOf } from './placement.js';

/**
 * The provider side of a REST flavor, in TypeScript (#154).
 *
 * The inverse of `buildRequest`, and deliberately built from the same
 * statements: where an argument travels is the flavor's, so the side
 * that reads a value back reads it from the same `parameterBindings`
 * the caller wrote it with. Nothing here is written per contract — this
 * is the twin of the Java `RestDispatcher`, and the reason a provider
 * can be an object and a document.
 *
 * What it does not do is HTTP: it takes a request as four plain fields
 * and answers with a status and a body, so it fits a `node:http`
 * server, a test, or anything else that speaks those.
 */

/** A request, reduced to what a dispatch decision needs. */
export interface DispatchRequest {
  method: string;
  /** The path, without scheme and authority; a query string is allowed. */
  url: string;
  headers?: Record<string, string | string[] | undefined>;
  /** The body, already read. */
  body?: string;
  /**
   * The certificate the caller showed on the TLS connection, where the
   * host ended TLS and asked for one — in Node,
   * `request.socket.getPeerCertificate()`. Read in mode `mtls` only.
   */
  clientCertificate?: ClientCertificate;
}

export interface DispatchResult {
  status: number;
  body?: string;
  /**
   * The answer of an operation that streams (#252): Server-Sent Events,
   * one chunk after the other, to be written as they come. A host stops
   * reading them when the connection closes - `writeAnswer` does both -
   * which ends the stream the implementation returned.
   */
  events?: AsyncIterable<string>;
  contentType: string;
  /** Headers the answer needs beyond its content type — `WWW-Authenticate` on a 401. */
  headers?: Record<string, string>;
}

/**
 * An object whose methods are named after the contract's operations.
 * The arguments arrive in the order the contract declares, which is
 * what makes a plain class an implementation.
 */
// `never[]` rather than `unknown[]`: a method declared with the types
// its contract gives it — `charge(amount: number, currency?: string)` —
// is only assignable this way. A target typed with `unknown[]` would
// force every implementation to take unknowns and cast, which is the
// opposite of what a typed contract is for.
export type OperationTarget = Record<string, (...args: never[]) => unknown | Promise<unknown>>;

export interface DispatchOptions {
  /** Where the flavor is mounted, if the request URLs carry a prefix. */
  basePath?: string;
  log?: (message: string) => void;
  /**
   * Checks the bearer token of a call (SECURITY.md §7b), e.g.
   * `createJwtVerifier(...)`. Needed when the flavor names a bearer
   * scheme: a dispatcher that cannot verify what its flavor announces is
   * not built — fail closed.
   */
  verifier?: JwtVerifier;
  /**
   * Names the holder of a client certificate (SECURITY.md §7d), e.g.
   * `createCertificateVerifier(...)`. Needed when the flavor names a
   * client-certificate scheme, or `auth` says `mtls`.
   */
  certificates?: CertificateVerifier;
  /**
   * The mode, when it is not what the flavor implies. `bearer` turns
   * every call without a token away, `bearer-optional` lets one through
   * without a principal for the contract to decide per operation (what a
   * `@PermitAll` operation needs), `none` serves a guarded contract open
   * — the explicit choice of a node for development, said once in the
   * log. `mtls` takes the caller from its client certificate instead,
   * and like a certificate itself it has no optional variant. By
   * default: `mtls` when the flavor offers only a client-certificate
   * scheme, `none` behind a connection scheme, else `bearer` when every
   * operation is guarded, `bearer-optional` otherwise. Any other value is
   * refused: the dispatcher is not built.
   */
  auth?: ServingMode;
}

/**
 * Builds the dispatcher for one flavor.
 *
 * Answers `undefined` when no operation of this flavor matches, so a
 * host can fall through to whatever else it serves rather than being
 * told 404 by a component that only knows one contract.
 */
export function restDispatcher(
  flavor: RestFlavor,
  implementation: OperationTarget,
  options: DispatchOptions = {}
): (request: DispatchRequest) => Promise<DispatchResult | undefined> {
  const basePath = (options.basePath ?? flavor.basePath ?? '').replace(/\/+$/, '');
  const log = options.log ?? (() => {});
  const mode = modeOf(flavor, options, log);
  const broadcasts = new Map<string, RestBroadcast>();

  return async (request: DispatchRequest) => {
    const mark = request.url.indexOf('?');
    const rawPath = mark < 0 ? request.url : request.url.slice(0, mark);
    const rawQuery = mark < 0 ? '' : request.url.slice(mark + 1);
    const path = decodePath(rawPath, basePath);
    if (path === undefined) {
      return undefined;
    }
    const match = matchOperation(flavor, request.method, path);
    if (!match) {
      return undefined;
    }
    const operation = match.opFlavor.operation as ServiceOperation | undefined;
    if (!operation?.name) {
      return { status: 500, body: 'the flavor binds no operation', contentType: 'text/plain' };
    }

    // Before the arguments are read: a caller who may not call the
    // operation learns nothing about what it would have accepted.
    if (mode === 'mtls') {
      const refused = certificateRefusal(operation, request.clientCertificate, options.certificates!, log);
      if (refused) {
        return refused;
      }
    } else if (mode !== 'none') {
      const refused = await refusal(operation, request.headers ?? {}, mode, options.verifier!, log);
      if (refused) {
        return refused;
      }
    }

    let args: Record<string, unknown>;
    try {
      args = readArguments(match.opFlavor, operation, match.pathValues,
        new URLSearchParams(rawQuery), request.headers ?? {}, request.body);
    } catch (unreadable) {
      // What the caller sent, not what this side did: 400, as on Java.
      return { status: 400, body: String((unreadable as Error)?.message ?? unreadable), contentType: 'text/plain' };
    }

    const missing = parametersOf(operation).find(p => !p.optional && args[p.name ?? ''] === undefined);
    if (missing) {
      return { status: 400, body: `${missing.name} is required`, contentType: 'text/plain' };
    }

    const method = implementation[operation.name];
    if (typeof method !== 'function') {
      return {
        status: 501,
        body: `the implementation has no operation '${operation.name}'`,
        contentType: 'text/plain',
      };
    }

    try {
      const ordered = parametersOf(operation).map(p => args[p.name ?? '']);
      if (String(operation.returnValue?.delivery ?? '') === 'BROADCAST') {
        // A stream every receiver shares (#252): one source per
        // operation, every connection a receiver of it.
        let broadcast = broadcasts.get(operation.name);
        if (!broadcast) {
          broadcast = new RestBroadcast(operation,
            async () => {
              const values = await (method as (...args: unknown[]) => unknown).apply(implementation, []);
              if (!isAsyncIterable(values)) {
                throw new FailureForCaller(`${operation.name} broadcasts by its contract, and the implementation returned no async iterable`);
              }
              return values;
            },
            String(operation.returnValue?.overflow ?? 'FAIL'), undefined, log);
          broadcasts.set(operation.name, broadcast);
        }
        return { status: 200, contentType: STREAM_MEDIA_TYPE, events: broadcast.receiver() };
      }
      const answer = await (method as (...args: unknown[]) => unknown).apply(implementation, ordered);
      if (streams(operation)) {
        if (!isAsyncIterable(answer)) {
          throw new FailureForCaller(`${operation.name} streams by its contract, and the implementation returned no async iterable`);
        }
        return { status: 200, contentType: STREAM_MEDIA_TYPE, events: framesOf(operation, answer, log) };
      }
      return answerOf(match.opFlavor, operation, answer);
    } catch (failure) {
      // A failing implementation is an answer, not a dropped request:
      // the caller is waiting, and silence would cost it a timeout to
      // learn nothing.
      const declared = declaredStatus(match.opFlavor, failure);
      if (declared !== undefined) {
        log(`${operation.name} failed: ${String(failure)}`);
      }
      return {
        status: declared ?? 500,
        body: declared !== undefined ? String((failure as Error)?.message ?? failure)
          : undeclaredFailure(operation.name, failure, log),
        contentType: 'text/plain',
      };
    }
  };
}

/**
 * How this flavor is guarded, decided once — the twin of the Java
 * ServedSecurity: what is configured, else what the flavor's schemes say
 * (`callerCheckOf`), and never built without what it needs to check.
 */
function modeOf(flavor: RestFlavor, options: DispatchOptions, log: (m: string) => void): ServingMode {
  const name = flavor.name ?? 'the contract';
  const operations = toArray<RestOperationFlavor>(flavor.operationFlavors).map(of => of.operation as ServiceOperation | undefined);
  const guarded = operations.filter(op => demandsAuthentication(op)).length;
  let mode = statedMode(name, options.auth);
  if (mode === 'none' && guarded > 0) {
    log(`${name} demands authentication but is served in mode none — its requirements are passed over`);
  }
  if (!mode) {
    const check = callerCheckOf(name, flavor, true);
    if (check === 'connection' && guarded > 0) {
      log(`${name} is served behind a connection scheme — whatever is in front checks`);
    }
    mode = check === 'certificate' ? 'mtls'
      : check !== 'token' ? 'none'
      : guarded === operations.length && guarded > 0 ? 'bearer' : 'bearer-optional';
  }
  if (mode === 'mtls' && !options.certificates) {
    throw new Error(`${name} is served by client certificate, and the dispatcher has no certificate verifier — not served`);
  }
  if (mode.startsWith('bearer') && !options.verifier) {
    throw new Error(`${name} is served to bearers of a token, and the dispatcher has no verifier — not served`);
  }
  return mode;
}

/**
 * The contract's requirement for this operation, held against the
 * verified caller: 401 without a valid token where one is needed, 403
 * naming the scopes (roles) the caller lacks. A token that is there and
 * does not verify is 401 in both bearer modes.
 */
async function refusal(operation: ServiceOperation, headers: Record<string, string | string[] | undefined>,
  mode: ServingMode, verifier: JwtVerifier, log: (m: string) => void): Promise<DispatchResult | undefined> {
  const unauthorized: DispatchResult = {
    status: 401, contentType: 'text/plain', headers: { 'WWW-Authenticate': 'Bearer' },
  };
  const header = headerValue(headers, 'authorization');
  let scopes: readonly string[] | undefined;
  if (header !== undefined) {
    if (!/^bearer\s+\S+/i.test(header)) {
      return unauthorized;
    }
    try {
      scopes = (await verifier.verify(header.replace(/^bearer\s+/i, '').trim())).scopes;
    } catch (rejected) {
      // The reason is for the log, never for the caller.
      if (rejected instanceof KeysUnavailableError) {
        // Nothing is wrong with the token as far as this node can tell.
        log(`503 ${operation.name}: ${rejected.message}`);
        return { status: 503, contentType: 'text/plain', headers: { 'Retry-After': '1' } };
      }
      log(`401 ${operation.name}: ${String((rejected as Error)?.message ?? rejected)}`);
      return unauthorized;
    }
  } else if (mode === 'bearer') {
    return unauthorized;
  }
  const refused = checkCall(operation, scopes);
  return refused?.status === 401 ? unauthorized : answer(refused);
}

/**
 * The same, for a caller that proves itself by certificate: none, or one
 * this node does not accept, is 401 for every operation — a certificate
 * belongs to the connection, so there is no optional variant — and the
 * roles the node maps to its CN are held against the requirement.
 */
function certificateRefusal(operation: ServiceOperation, certificate: ClientCertificate | undefined,
  verifier: CertificateVerifier, log: (m: string) => void): DispatchResult | undefined {
  const unauthorized: DispatchResult = { status: 401, contentType: 'text/plain' };
  if (!certificate) {
    log(`401 ${operation.name}: no client certificate`);
    return unauthorized;
  }
  let scopes: readonly string[];
  try {
    scopes = verifier.verify(certificate).scopes;
  } catch (rejected) {
    log(`401 ${operation.name}: ${String((rejected as Error)?.message ?? rejected)}`);
    return unauthorized;
  }
  return answer(checkCall(operation, scopes));
}

/**
 * The answer to a refusal of the guard every serving path shares (#346):
 * here only ever 403 naming the scopes (roles) the caller lacks, since a
 * missing caller was answered before.
 */
function answer(refused: CallRefusal | undefined): DispatchResult | undefined {
  return refused ? { status: refused.status, body: refused.reason, contentType: 'text/plain' } : undefined;
}

/**
 * The status the flavor binds to the declared error this failure is, if
 * it is one - the twin of RestDispatcher.failed(). The contract names an
 * error symbolically, so the match is by name - the rule every transport
 * shares (raisesDeclared in @ddsr/client).
 */
function declaredStatus(opFlavor: RestOperationFlavor, failure: unknown): number | undefined {
  const binding = toArray<RestExceptionBinding>(opFlavor.exceptionBindings)
    .find(entry => raisesDeclared(failure, entry.exception));
  return binding ? Number(binding.status) : undefined;
}

/** The path below the mount point, or undefined when the request is elsewhere. */
function decodePath(rawPath: string, basePath: string): string | undefined {
  const path = rawPath.startsWith('//') ? rawPath.slice(1) : rawPath;
  if (basePath === '') {
    return path;
  }
  if (path === basePath) {
    return '';
  }
  return path.startsWith(`${basePath}/`) ? path.slice(basePath.length) : undefined;
}

interface Match {
  opFlavor: RestOperationFlavor;
  /** By the name in the template, as they stand in the URL. */
  pathValues: Record<string, string>;
}

/**
 * Which operation a method and a path mean.
 *
 * Templates are matched segment by segment, with `{name}` taking one
 * segment — the same rule the consumer fills them by. A literal
 * segment wins nothing special: a flavor whose two operations could
 * both match one request is a flavor with a problem, and the first
 * declared one answers.
 */
function matchOperation(flavor: RestFlavor, method: string, path: string): Match | undefined {
  const wanted = method.toUpperCase();
  for (const opFlavor of toArray<RestOperationFlavor>(flavor.operationFlavors)) {
    if (httpMethodString(opFlavor.method) !== wanted) {
      continue;
    }
    const pathValues = matchTemplate(opFlavor.path ?? '', path);
    if (pathValues) {
      return { opFlavor, pathValues };
    }
  }
  return undefined;
}

function matchTemplate(template: string, path: string): Record<string, string> | undefined {
  const wanted = segmentsOf(template);
  const got = segmentsOf(path);
  if (wanted.length !== got.length) {
    return undefined;
  }
  const values: Record<string, string> = {};
  for (let i = 0; i < wanted.length; i++) {
    const segment = wanted[i];
    if (segment.startsWith('{') && segment.endsWith('}')) {
      values[segment.slice(1, -1)] = got[i];
      continue;
    }
    if (segment !== got[i]) {
      return undefined;
    }
  }
  return values;
}

function segmentsOf(path: string): string[] {
  return path.split('/').filter(segment => segment.length > 0);
}

/**
 * Every argument, read from where the flavor says it travels.
 *
 * A parameter without a binding keeps the older convention — a query
 * parameter, or the body when it is the only one of them that takes a
 * model, or the only one at all, and a body arrived. That mirrors what the consumer
 * does with an undeclared parameter, so the two stay symmetric even
 * where the model says nothing.
 */
function readArguments(
  opFlavor: RestOperationFlavor,
  operation: ServiceOperation,
  pathValues: Record<string, string>,
  query: URLSearchParams,
  headers: Record<string, string | string[] | undefined>,
  body: string | undefined
): Record<string, unknown> {
  const bindings = toArray<RestParameterBinding>(opFlavor.parameterBindings);
  const parameters = parametersOf(operation);
  const args: Record<string, unknown> = {};
  const unbound: Parameter[] = [];
  // Several BODY arguments arrive as one ServiceInvocation (#365).
  const invocationArgs = bodyIsAnInvocation(opFlavor, operation) && body !== undefined && body !== ''
    ? readInvocation(body)
    : undefined;

  for (const parameter of parameters) {
    const name = parameter.name ?? '';
    const binding = bindings.find(b => boundParameter(b, operation)?.name === name);
    if (!binding) {
      unbound.push(parameter);
      continue;
    }
    const wireName = wireNameOf(binding, name);
    switch (binding.binding) {
      case ParameterBinding.PATH:
        args[name] = coerce(decoded(pathValues[wireName], name), parameter);
        break;
      case ParameterBinding.QUERY:
        args[name] = fromQuery(query, wireName, parameter);
        break;
      case ParameterBinding.HEADER:
        args[name] = coerce(headerValue(headers, wireName), parameter);
        break;
      default:
        args[name] = invocationArgs ? severalWhereDeclared(invocationArgs[name], parameter)
          : body === undefined || body === '' ? undefined : body;
        break;
    }
  }

  const unboundBody = unboundBodyParameter(opFlavor, operation)?.name;
  for (const parameter of unbound) {
    const name = parameter.name ?? '';
    if (name === unboundBody && body !== undefined && body !== '') {
      args[name] = invocationArgs ? severalWhereDeclared(invocationArgs[name], parameter) : body;
      continue;
    }
    if (query.has(name)) {
      args[name] = fromQuery(query, name, parameter);
      continue;
    }
    if (unbound.length === 1 && body !== undefined && body !== '') {
      args[name] = body;
    }
  }
  for (const parameter of parameters) {
    const name = parameter.name ?? '';
    if (args[name] === undefined && parameter.defaultValue !== undefined && parameter.defaultValue !== null) {
      args[name] = coerce(String(parameter.defaultValue), parameter);
    }
  }
  return args;
}

/** The arguments of a body that is a ServiceInvocation. */
function readInvocation(body: string): Record<string, unknown> {
  try {
    return decodeInvocation(body).args;
  } catch (unreadable) {
    throw new Error(`the body is no call that can be read: ${String((unreadable as Error)?.message ?? unreadable)}`);
  }
}

/** One value where several are declared is a list of one. */
function severalWhereDeclared(value: unknown, parameter: Parameter): unknown {
  return value !== undefined && manyValued(parameter) && !Array.isArray(value) ? [value] : value;
}

/** A path segment without its escapes. */
function decoded(segment: string | undefined, name: string): string | undefined {
  try {
    return segment === undefined ? undefined : decodeURIComponent(segment);
  } catch {
    throw new Error(`${name} is not a valid part of a path`);
  }
}

function headerValue(
  headers: Record<string, string | string[] | undefined>,
  name: string
): string | undefined {
  const wanted = name.toLowerCase();
  for (const [key, value] of Object.entries(headers)) {
    if (key.toLowerCase() === wanted) {
      return Array.isArray(value) ? value[0] : value;
    }
  }
  return undefined;
}

/**
 * A query argument: every value of a parameter with `upperBound` other
 * than 1 (the parameter repeated, #361), else the first. Bytes that are
 * absent are none (undefined), and one empty value is no bytes.
 */
function fromQuery(query: URLSearchParams, wireName: string, parameter: Parameter): unknown {
  if (isBytes(parameter)) {
    const all = query.getAll(wireName);
    if (all.length === 0) return coerce(undefined, parameter);
    return all.length === 1 && all[0] === '' ? [] : all.map(one => coerce(one, parameter));
  }
  if (manyValued(parameter)) {
    return query.has(wireName) || parameter.defaultValue == null
      ? query.getAll(wireName).map(one => coerce(one, parameter)) : undefined;
  }
  return coerce(query.get(wireName) ?? undefined, parameter);
}

/**
 * A value in the shape the contract declares; text that is no such value
 * is refused.
 *
 * Only the primitives the contract names — a modelled type stays the
 * text it arrived as, because decoding it needs the resource set the
 * caller has and this module deliberately does not.
 */
function coerce(value: string | undefined, parameter: Parameter): unknown {
  try {
    return asDeclared(value, parameter.type);
  } catch (unreadable) {
    throw new Error(`${parameter.name}: ${(unreadable as Error).message}`);
  }
}

/**
 * What to answer.
 *
 * Several plain values are a `ServiceInvocationResult` document in XML,
 * whatever the flavor produces.
 *
 * No result is 204, and no bytes are not: an operation that returns nothing has nothing to
 * put in a body, and an empty 200 says something was computed. The
 * status of a result is the flavor's first declared success code,
 * because the flavor is where a contract states what it answers.
 */
function answerOf(opFlavor: RestOperationFlavor, operation: ServiceOperation, answer: unknown): DispatchResult {
  const produces = toArray<string>(opFlavor.produces)[0] ?? 'text/plain';
  if (answer === undefined || answer === null || (Array.isArray(answer) && answer.length === 0 && !isBytes(operation.returnValue))) {
    return { status: 204, contentType: produces };
  }
  // A model answer is one document: the value — or the values in order
  // (#302) — followed by what they need in order to be readable (#88).
  const values = Array.isArray(answer) ? answer : [answer];
  const model = values.length > 0 && values.every(isEObject);
  let document = false;
  if (model) {
    const [first, ...rest] = resultRoots(values);
    answer = serializeToXmi(first, ...rest);
  } else if (Array.isArray(answer) || answer instanceof Uint8Array) {
    // Several plain values are the document they are over messaging: a
    // text has no form for them.
    answer = encodeResult(answer, operation.returnValue?.type);
    document = true;
  } else {
    answer = literalOf(answer, operation.returnValue?.type);
  }
  // `returnCodes` is multi-valued: the flavor may declare 200 and 204
  // for one operation, and the first is the one with a body.
  const codes = toArray<string>(opFlavor.returnCodes)
    .flatMap(code => String(code).trim().split(/\s+/))
    .filter(code => code.length > 0);
  const status = codes.length > 0 ? Number.parseInt(codes[0], 10) : 200;
  return {
    status: Number.isFinite(status) ? status : 200,
    body: typeof answer === 'string' ? answer : String(answer),
    contentType: document || (model && !toArray<string>(opFlavor.produces)[0]) ? 'application/xml' : produces,
  };
}

function parametersOf(operation: ServiceOperation): Parameter[] {
  return toArray<Parameter>(operation.parameters)
    .slice()
    .sort((a, b) => (a.index ?? 0) - (b.index ?? 0));
}

function httpMethodString(method: unknown): string {
  if (typeof method === 'string') {
    return method.toUpperCase();
  }
  if (method === HttpMethod.POST) return 'POST';
  if (method === HttpMethod.PUT) return 'PUT';
  if (method === HttpMethod.DELETE) return 'DELETE';
  if (method === HttpMethod.PATCH) return 'PATCH';
  return 'GET';
}

/** How long a stream may stay silent before its connection gets an SSE comment. */
const KEEPALIVE_MILLIS = 5_000;

/** The part of a `node:http` response an answer is written to. */
export interface AnswerSink {
  writeHead(status: number, headers: Record<string, string>): unknown;
  write(chunk: string): boolean;
  end(body?: string): unknown;
  once(event: 'drain' | 'close', listener: () => void): unknown;
}

/**
 * Writes an answer to a `node:http` response: a body at once, a stream
 * event by event - waiting for the connection to take each one, and
 * stopping when it closes, which ends the implementation's stream.
 */
export async function writeAnswer(answer: DispatchResult, response: AnswerSink): Promise<void> {
  response.writeHead(answer.status, { 'Content-Type': answer.contentType, ...(answer.headers ?? {}) });
  if (!answer.events) {
    response.end(answer.body);
    return;
  }
  const events = answer.events[Symbol.asyncIterator]();
  let closed = false;
  let goOn: (() => void) | undefined;
  // One listener for the whole answer. A quiet stream is left here and
  // now; waiting for its next value would keep it running for nobody.
  response.once('close', () => {
    closed = true;
    stop(events);
    goOn?.();
  });
  // The headers at once, and a comment whenever the stream stays quiet:
  // a caller with a read timeout (the Java client's is 10 s) must not take
  // a slow stream for a dead one. The twin of the Java SseStream.
  response.write(': connected\n\n');
  let lastWritten = Date.now();
  const quiet = setInterval(() => {
    if (closed || goOn || Date.now() - lastWritten < KEEPALIVE_MILLIS) return;
    lastWritten = Date.now();
    response.write(': keepalive\n\n');
  }, 1_000);
  try {
    while (!closed) {
      const next = await events.next();
      if (closed || next.done) break;
      lastWritten = Date.now();
      if (!response.write(next.value)) {
        await new Promise<void>(resolve => {
          goOn = resolve;
          response.once('drain', resolve);
        });
        goOn = undefined;
      }
    }
  } finally {
    clearInterval(quiet);
    stop(events);
    response.end();
  }
}
