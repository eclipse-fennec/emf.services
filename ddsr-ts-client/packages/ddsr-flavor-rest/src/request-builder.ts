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

import type { Parameter, RestFlavor, RestOperationFlavor, RestParameterBinding, ServiceOperation } from '@ddsr/model';
import { HttpMethod, ParameterBinding } from '@ddsr/model';
import type { EObject } from '@emfts/core';
import { DdsrClientError, encodeInvocation, isEObject, literalOf, serializeToXmi, toArray } from '@ddsr/client';
import { bodyIsAnInvocation, boundParameter, isBytes, unboundBodyParameter, wireNameOf } from './placement.js';

export interface RestRequest {
  url: string;
  init: RequestInit;
  /** The model object that became the body, where one did — what the envelope's `dataschema` describes. */
  body?: EObject;
}

/**
 * Builds a fetch-compatible request from DDSR model metadata.
 *
 * Where an argument travels is the provider's statement: a
 * RestParameterBinding on the operation flavor says it per parameter —
 * PATH into a template segment, QUERY into the query string, HEADER as a
 * request header, BODY into the payload — under `wireName` where one is
 * given (#74). The mirror of the Java RestServiceInvoker, field for field.
 *
 * An argument whose parameter carries no binding keeps the older
 * convention: a single EObject becomes the XMI body, anything else a
 * query parameter. The model names BODY as the default, but there is no
 * encoding for several primitive arguments in one payload, so an
 * undeclared parameter travels the way it always has.
 *
 * @throws DdsrClientError for an argument the flavor has no way to carry:
 *   nothing is left out or changed without a word
 */
export function buildRequest(
  operation: ServiceOperation,
  params: Record<string, unknown>,
  flavor: RestFlavor,
  opFlavor: RestOperationFlavor
): RestRequest {
  const base = (flavor.host ?? '') + flavor.basePath;
  const method = httpMethodString(opFlavor.method);
  const placed = place(params, operation, opFlavor);
  const rest = { ...placed.rest };

  // {name}-style path templates: from the PATH bindings first, then from
  // any undeclared argument of the same name, so a flavor that declares
  // nothing keeps working. An argument used here is not in the query too.
  const path = (opFlavor.path ?? '').replace(/\{([^}]+)\}/g, (_match, key: string) => {
    const value = placed.path[key] ?? rest[key];
    delete rest[key];
    return pathSegment(operation, key, value);
  });

  const headers: Record<string, string> = { 'Accept': acceptOf(opFlavor) };
  for (const [name, value] of Object.entries(placed.header)) {
    if (value !== undefined && value !== null) headers[name] = String(value);
  }

  // The body: one ServiceInvocation document where several arguments are
  // in it, the declared BODY argument, or an undeclared model object.
  if (bodyIsAnInvocation(opFlavor, operation)) {
    const url = appendQueryParams(operation, base + path, { ...placed.query, ...rest });
    headers['Content-Type'] = 'application/xml';
    requireXml(operation, opFlavor);
    return { url, init: { method, headers, body: encodeInvocation(operationOf(operation, opFlavor), placed.body) } };
  }
  let body: EObject | undefined;
  for (const [name, value] of Object.entries(placed.body)) {
    if (value === undefined || value === null) continue;
    if (!isEObject(value)) {
      throw new DdsrClientError(`'${name}' of ${operation.name} is bound to the body, and only a model object can`
        + ' travel there alone; bind it to QUERY, HEADER or PATH');
    }
    body = value;
  }
  const undeclared = Object.keys(rest).filter(name => isEObject(rest[name]));
  if (undeclared.length > (body ? 0 : 1)) {
    throw new DdsrClientError(`${operation.name} got ${undeclared.length} model objects its flavor binds to no place`
      + ` (${undeclared.join(', ')}); a request has one body`);
  }
  if (undeclared.length === 1) {
    body = rest[undeclared[0]] as EObject;
    delete rest[undeclared[0]];
  }
  const url = appendQueryParams(operation, base + path, { ...placed.query, ...rest });
  if (!body) return { url, init: { method, headers } };
  requireXml(operation, opFlavor);
  headers['Content-Type'] = 'application/xml';
  return { url, init: { method, headers, body: serializeToXmi(body) }, body };
}

/**
 * One value as a segment of the path. `.` and `..` cannot be written as
 * one: whatever parses the URL takes them out, and the call would go to
 * another path.
 */
function pathSegment(operation: ServiceOperation, name: string, value: unknown): string {
  if (value === undefined || value === null || value === '') {
    throw new DdsrClientError(`${operation.name} needs a value for '${name}', which is part of its path`);
  }
  const text = String(value);
  if (text === '.' || text === '..') {
    throw new DdsrClientError(`'${text}' cannot be the '${name}' of ${operation.name}: it is part of the path`);
  }
  return encodeURIComponent(text);
}

/** The first encoding the provider writes that this side reads; XML where the flavor names none. */
function acceptOf(opFlavor: RestOperationFlavor): string {
  const produces = toArray<string>(opFlavor.produces);
  return produces.find(readable) ?? produces[0] ?? 'application/xml';
}

/** Whether this side can read an answer of a content type; one that names none is text. */
export function readable(contentType: string): boolean {
  return contentType === '' || /xml|json|^text\/|^\*/i.test(contentType);
}

/** A body is written as XML here; an operation that takes other encodings only is refused. */
function requireXml(operation: ServiceOperation, opFlavor: RestOperationFlavor): void {
  const consumes = toArray<string>(opFlavor.consumes);
  if (consumes.length > 0 && !consumes.some(type => /xml|\*/i.test(type))) {
    throw new DdsrClientError(`${operation.name} takes ${consumes.join(', ')}, and this client writes XML only`);
  }
}

/** The operation a call names: the one given, else one of the flavor's name. */
function operationOf(operation: ServiceOperation | undefined, opFlavor: RestOperationFlavor): ServiceOperation {
  if (operation?.name) return operation;
  const flavorOperation = opFlavor.operation as ServiceOperation | undefined;
  if (flavorOperation?.name) return flavorOperation;
  return { name: opFlavor.name, parameters: [] } as unknown as ServiceOperation;
}

interface Placed {
  path: Record<string, unknown>;
  query: Record<string, unknown>;
  header: Record<string, unknown>;
  /** By parameter name; the others by their name on the wire. */
  body: Record<string, unknown>;
  /** Arguments whose parameter carries no binding. */
  rest: Record<string, unknown>;
}

/** Sort the arguments into the places the flavor declares for them. */
function place(params: Record<string, unknown>, operation: ServiceOperation, opFlavor: RestOperationFlavor): Placed {
  const placed: Placed = { path: {}, query: {}, header: {}, body: {}, rest: {} };
  const contract = operationOf(operation, opFlavor);
  const declared = toArray<Parameter>(contract.parameters);
  const bindings = toArray<RestParameterBinding>(opFlavor.parameterBindings)
    .map(binding => ({ binding, name: boundParameter(binding, contract)?.name }));

  const unboundBody = unboundBodyParameter(opFlavor, contract)?.name;

  for (const [name, value] of Object.entries(params)) {
    if (name === unboundBody) {
      placed.body[name] = value;
      continue;
    }
    const parameter = declared.find(p => p.name === name);
    const type = parameter?.type;
    const inQuery = () => {
      const text = asText(value, type);
      return Array.isArray(text) && text.length === 0 && isBytes(parameter) ? [''] : text;
    };
    const binding = bindings.find(b => b.name === name)?.binding;
    if (!binding) {
      placed.rest[name] = isEObject(value) ? value : inQuery();
      continue;
    }
    const wireName = wireNameOf(binding, name);
    switch (binding.binding) {
      case ParameterBinding.PATH: placed.path[wireName] = asText(value, type); break;
      case ParameterBinding.QUERY: placed.query[wireName] = inQuery(); break;
      case ParameterBinding.HEADER: placed.header[wireName] = asText(value, type); break;
      default: placed.body[name] = value; break;
    }
  }
  return placed;
}

/** A plain argument in the text of its declared type, each value of several. */
function asText(value: unknown, type: string | undefined): unknown {
  if (value === undefined || value === null) return undefined;
  if (value instanceof Uint8Array) return Array.from(value, one => String((one << 24) >> 24));
  if (Array.isArray(value)) return value.map(one => (one === undefined || one === null ? one : asText(one, type)));
  if (isEObject(value)) {
    throw new DdsrClientError('a model object travels in the body of a request, not in its path, query or headers');
  }
  return literalOf(value, type ?? (typeof value === 'bigint' ? 'long' : undefined));
}

function httpMethodString(method: HttpMethod): string {
  switch (method) {
    case HttpMethod.GET: return 'GET';
    case HttpMethod.POST: return 'POST';
    case HttpMethod.PUT: return 'PUT';
    case HttpMethod.DELETE: return 'DELETE';
    case HttpMethod.PATCH: return 'PATCH';
    default: return 'GET';
  }
}

function appendQueryParams(operation: ServiceOperation, url: string, params: Record<string, unknown>): string {
  const entries = Object.entries(params).filter(([, v]) => v !== undefined && v !== null);
  if (entries.length === 0) return url;
  // Several values are the parameter repeated, one value each (#361) —
  // what the dispatchers read as a list.
  const qs = entries
    .flatMap(([k, v]) => (Array.isArray(v) ? v : [v]).map(one => {
      if (one === undefined || one === null) {
        throw new DdsrClientError(`'${k}' of ${operation.name} holds an empty value, which a query cannot say`);
      }
      return `${encodeURIComponent(k)}=${encodeURIComponent(String(one))}`;
    }))
    .join('&');
  return url + (url.includes('?') ? '&' : '?') + qs;
}
