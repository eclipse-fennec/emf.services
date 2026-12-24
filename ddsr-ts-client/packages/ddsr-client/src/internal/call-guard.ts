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
 * The one decision every path that serves a call makes (#346) — the twin
 * of the Java `CallGuard`: does the operation demand a caller, is there
 * one, and does it hold every scope the operation names?
 *
 * How the caller was established is each path's business — a header, a
 * certificate, the runtime's own identity — and arrives here only as the
 * verified scopes, or as none. Each path turns a refusal into its own
 * form: a status over REST, an error in process.
 */
import type { ServiceOperation } from '@ddsr/model';
import { toArray } from './emf-util.js';
import { demandsAuthentication, effectiveRequirement } from './security-requirements.js';

/**
 * Why a call is not made: 401 without a caller, 403 naming the scopes it
 * lacks, 503 when whether there is a verified caller cannot be told now.
 */
export interface CallRefusal {
  readonly status: 401 | 403 | 503;
  /** What was called — an operation's name. */
  readonly what: string;
  /** For 403, the scopes the caller lacks; public in the contract, so they may be told. */
  readonly missing: readonly string[];
  /** What may be said to the caller. */
  readonly reason: string;
}

/**
 * The operation's requirement held against the caller.
 *
 * @param scopes the verified caller's scopes, `undefined` for no caller
 * @returns undefined when the call may go on
 */
export function checkCall(operation: ServiceOperation, scopes: readonly string[] | undefined): CallRefusal | undefined {
  if (!demandsAuthentication(operation)) {
    return undefined;
  }
  return checkScopes(operation.name ?? '', toArray<string>(effectiveRequirement(operation)?.scopes), scopes);
}

/**
 * The same decision where the scopes needed do not come from a contract.
 * A caller is always needed here.
 *
 * @param required every scope needed; empty for any verified caller
 * @param held the verified caller's scopes, `undefined` for no caller
 */
export function checkScopes(what: string, required: readonly string[],
  held: readonly string[] | undefined): CallRefusal | undefined {
  if (held === undefined) {
    return { status: 401, what, missing: [], reason: `${what} needs a verified caller` };
  }
  const missing = required.filter(scope => !held.includes(scope));
  return missing.length > 0
    ? { status: 403, what, missing, reason: `${what} needs ${missing.join(', ')}` }
    : undefined;
}
