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

import { createHash } from 'node:crypto';
import type { ConditionDefinition, ServiceMatch } from '@ddsr/conditions-model';

/** Scheme tag, prefixed to every fingerprint. */
export const CONDITION_FINGERPRINT_SCHEME = 'cd1';

/**
 * Whether two definitions say the same: to be compared with
 * `ConditionState.fingerprint`. The twin of ConditionFingerprint in Java,
 * whose documentation has the canonical form.
 */
export function conditionFingerprint(definition: ConditionDefinition): string {
  const hash = createHash('sha256').update(conditionCanonicalForm(definition), 'utf8').digest('hex');
  return `${CONDITION_FINGERPRINT_SCHEME}:${hash}`;
}

/** The text the fingerprint is taken of, for finding out why two differ. */
export function conditionCanonicalForm(definition: ConditionDefinition): string {
  const lines = [
    ...[...definition.matchAll].map(entry => `  all|${match(entry)}`),
    ...[...definition.matchNone].map(entry => `  none|${match(entry)}`),
    ...[...definition.properties].map(entry => `  p|${escaped(entry.name)}|value=${escaped(entry.value)}`),
    ...[...definition.expressions].map(entry => `  x|${escaped(entry.name)}|expression=${escaped(entry.expression)}`),
    ...[...definition.reports].map(entry => `  r|${escaped(entry.name)}${[...entry.reporters]
      .map(by => `|by=${escaped(by.subject)}|of=${escaped(by.issuer)}`).sort().join('')}`),
    ...[...definition.conditions].map(entry => `  c|${escaped(entry.id)}`),
  ];
  // Without a comparator: by UTF-16 code units, as Java sorts strings.
  lines.sort();
  return [`C|holdSeconds=${definition.holdSeconds ?? 0}`, ...lines].join('\n');
}

function match(entry: ServiceMatch): string {
  const filter = entry.filter?.trim() ? entry.filter : '';
  return `${escaped(entry.contract)}|filter=${escaped(filter)}|minimum=${entry.minimum ?? 1}`;
}

function escaped(text: string | undefined): string {
  return (text ?? '').replaceAll('\\', '\\\\').replaceAll('|', '\\|').replaceAll('\n', '\\n').replaceAll('\r', '\\r');
}
