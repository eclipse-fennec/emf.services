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
 * The literal of a byte array inside a list, the twin of the Java
 * `ArrayLiterals`. A contract types such a slot (`List<byte[]>`) with a
 * data type of its own model, and the code EMF generates for that type
 * has always written the array in Java's serial form, in upper case hex:
 * a fixed head, the length in four bytes, the bytes. Nothing but bytes is
 * read from it here.
 */
const HEAD = 'ACED0005757200025B42ACF317F8060854E00200007870';

function hex(value: number, digits: number): string {
  return value.toString(16).toUpperCase().padStart(digits, '0');
}

export function bytesToLiteral(bytes: Uint8Array): string {
  return HEAD + hex(bytes.length, 8) + Array.from(bytes, one => hex(one, 2)).join('');
}

/** The bytes a literal holds, or `undefined` for a text that is no such literal. */
export function bytesFromLiteral(literal: string): Uint8Array | undefined {
  const start = HEAD.length + 8;
  if (literal.slice(0, HEAD.length).toUpperCase() !== HEAD || !/^[0-9A-Fa-f]*$/.test(literal)) return undefined;
  const length = Number.parseInt(literal.slice(HEAD.length, start), 16);
  if (literal.length !== start + 2 * length) return undefined;
  return Uint8Array.from({ length }, (_, i) => Number.parseInt(literal.slice(start + 2 * i, start + 2 * i + 2), 16));
}
