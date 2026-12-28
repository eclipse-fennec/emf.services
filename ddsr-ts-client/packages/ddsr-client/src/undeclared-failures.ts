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
 * What a caller is told of a failure the contract does not declare - the
 * twin of UndeclaredFailures in the Java api bundle: that the provider
 * failed, and a number under which its log says why. The text of such a
 * failure was written for whoever runs the provider; it names addresses,
 * files and answers of other systems. An error the contract declares keeps
 * its message (declared-errors.ts).
 */
import { oneLine } from './log-text.js';

/** A failure of the serving side itself whose message is meant for the caller. */
export class FailureForCaller extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'FailureForCaller';
  }
}

/** Logs the failure and says what the caller is told of it. */
export function undeclaredFailure(
  what: string, failure: unknown, log: (message: string) => void = message => console.warn(message),
): string {
  if (failure instanceof FailureForCaller) {
    return failure.message;
  }
  const number = crypto.randomUUID().slice(0, 8);
  log(oneLine(`${what} failed (${number}): ${String(failure)}`));
  return `${what} failed at the provider (${number} in its log)`;
}
