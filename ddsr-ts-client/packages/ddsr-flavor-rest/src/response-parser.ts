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

import type { ServiceOperation } from '@ddsr/model';
import {
  DdsrClientError, asDeclared, decodeResult, deserializeFromXmi, isEObject, resultValues,
} from '@ddsr/client';
import { isBytes, manyValued } from './placement.js';
import { readable } from './request-builder.js';

/**
 * The answer of a call as the value its contract declares.
 *
 * No content is no value - an empty list where the contract declares
 * several. XML is a document: a model object, several of them in order,
 * or a `ServiceInvocationResult` that carries several plain values. Text
 * becomes the declared type, as it does over messaging.
 *
 * @param text the body, already read
 */
export function parseResponse(contentType: string, text: string, operation?: ServiceOperation): unknown {
  const returned = operation?.returnValue;
  const many = manyValued(returned);
  if (text.trim() === '') {
    // No bytes come as a document, so this is none at all.
    if (many) return isBytes(returned) ? undefined : [];
    // An empty text is an answer only where a text is declared.
    return text !== '' || contentType.startsWith('text/') && returned?.type === 'string' ? text : undefined;
  }
  if (!readable(contentType)) {
    throw new DdsrClientError(`${operation?.name ?? 'the call'} was answered in ${contentType}, which this client`
      + ' cannot read; it reads XML, JSON and text');
  }
  if (contentType.includes('xml')) {
    const read = deserializeFromXmi(text);
    const roots = Array.isArray(read) ? read : [read];
    if (roots[0].eClass().getName() === 'ServiceInvocationResult' && !isTypedAsResult(returned?.eType)) {
      const result = decodeResult(text);
      if (result.error !== undefined) throw new DdsrClientError(`${operation?.name} failed: ${result.error}`);
      return asDeclared(result.value, returned?.type);
    }
    // Many values (#302): every root of the return type, in order.
    return many ? resultValues(roots, returned?.eType) : read;
  }
  if (contentType.includes('json')) return JSON.parse(text);
  return many ? text : asDeclared(text, returned?.type);
}

function isTypedAsResult(eType: unknown): boolean {
  return isEObject(eType)
    && (eType as unknown as { getName?: () => string | null }).getName?.() === 'ServiceInvocationResult';
}
