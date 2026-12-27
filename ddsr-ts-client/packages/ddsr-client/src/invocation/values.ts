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

import { DdsrClientError } from '../api/errors.js';

/**
 * The plain values a contract names, between their JavaScript form and
 * the text they travel as. What does not fit is refused here instead of
 * arriving as something else: a rounded id is a wrong id. No message
 * repeats the value, which may be a secret.
 */

/** The whole-number types and their bounds, as Java has them. */
const WHOLE: Record<string, [bigint, bigint]> = {
  byte: [-(2n ** 7n), 2n ** 7n - 1n],
  short: [-(2n ** 15n), 2n ** 15n - 1n],
  int: [-(2n ** 31n), 2n ** 31n - 1n],
  integer: [-(2n ** 31n), 2n ** 31n - 1n],
  long: [-(2n ** 63n), 2n ** 63n - 1n],
};

function kindOf(declaredType: string | undefined): 'whole' | 'fraction' | 'truth' | 'other' {
  const type = (declaredType ?? '').toLowerCase();
  if (Object.prototype.hasOwnProperty.call(WHOLE, type)) return 'whole';
  if (type === 'double' || type === 'float') return 'fraction';
  if (type === 'boolean' || type === 'bool') return 'truth';
  return 'other';
}

function wholeOf(raw: unknown, declaredType: string): bigint {
  const text = String(raw).trim();
  if (!/^[+-]?\d+$/.test(text)) throw new DdsrClientError(`the value is not a ${declaredType}`);
  const exact = BigInt(text.replace(/^\+/, ''));
  const [least, most] = WHOLE[declaredType.toLowerCase()] ?? WHOLE.long;
  if (exact < least || exact > most) {
    throw new DdsrClientError(`the value is outside the range of a ${declaredType}`);
  }
  return exact;
}

/**
 * A whole number that arrived, as a JavaScript number.
 *
 * @throws DdsrClientError when it is none, is outside its type, or is one
 *   a JavaScript number cannot hold exactly
 */
export function exactInteger(raw: unknown, declaredType: string): number {
  const exact = wholeOf(raw, declaredType);
  const value = Number(exact);
  if (!Number.isSafeInteger(value)) {
    throw new DdsrClientError(`the ${declaredType} is beyond what a JavaScript number holds exactly`
      + ' (2^53 - 1); it is refused rather than rounded');
  }
  return value;
}

/**
 * Text as the value of its declared type; text of a type this side does
 * not know stays text.
 *
 * @throws DdsrClientError when the text is no such value
 */
export function parsedAs(text: string, declaredType: string | undefined): unknown {
  switch (kindOf(declaredType)) {
    case 'whole':
      return exactInteger(text, declaredType!);
    case 'fraction': {
      const value = text.trim() === '' ? NaN : Number(text);
      if (Number.isNaN(value) && text.trim() !== 'NaN') {
        throw new DdsrClientError(`the value is not a ${declaredType}`);
      }
      return value;
    }
    case 'truth': {
      const word = text.trim().toLowerCase();
      if (word !== 'true' && word !== 'false') throw new DdsrClientError(`the value is not a ${declaredType}`);
      return word === 'true';
    }
    default:
      return text;
  }
}

/**
 * A value as the text its declared type travels as.
 *
 * @throws DdsrClientError when the value is not one of that type, or is a
 *   number too large to be exact - pass a `bigint` for a long like that
 */
export function literalOf(value: unknown, declaredType: string | undefined): string {
  switch (kindOf(declaredType)) {
    case 'whole':
      if (typeof value === 'number' && Number.isInteger(value) && !Number.isSafeInteger(value)) {
        throw new DdsrClientError(`the value is beyond what a JavaScript number holds exactly (2^53 - 1);`
          + ` pass a bigint for a ${declaredType} like that`);
      }
      return wholeOf(value, declaredType!).toString();
    case 'fraction':
      return String(typeof value === 'number' ? value : parsedAs(String(value), declaredType));
    case 'truth':
      if (!/^(true|false)$/.test(String(value))) throw new DdsrClientError(`the value is not a ${declaredType}`);
      return String(value);
    default:
      return String(value);
  }
}
