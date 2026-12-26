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

import { describe, expect, it } from 'vitest';
import { ConditionsFactory } from '@ddsr/conditions-model';
import type { ConditionDefinition } from '@ddsr/conditions-model';
import { conditionCanonicalForm, conditionFingerprint } from '../src/index.js';

const factory = ConditionsFactory.eINSTANCE;

function match(contract: string, filter: string | undefined, minimum: number) {
  const entry = factory.createServiceMatch();
  entry.contract = contract;
  if (filter !== undefined) entry.filter = filter;
  entry.minimum = minimum;
  return entry;
}

function shop(): ConditionDefinition {
  const definition = factory.createConditionDefinition();
  definition.id = 'shop';
  definition.holdSeconds = 10;
  definition.matchAll.push(match('Payment', undefined, 1));
  definition.matchAll.push(match('InstallmentPlan', '(|(payment.scheme=card)(region=eu))', 2));
  definition.matchNone.push(match('Maintenance', undefined, 1));
  const label = factory.createConditionProperty();
  label.name = 'label';
  label.value = 'Grüße\nan alle';
  definition.properties.push(label);
  const expression = factory.createConditionExpression();
  expression.name = 'back\\slash';
  expression.expression = 'true';
  definition.expressions.push(expression);
  const store = factory.createExpectedReport();
  store.name = 'store-ready';
  definition.reports.push(store);
  const identity = factory.createExpectedReport();
  identity.name = 'identity-ready';
  for (const issuer of ['https://issuer/realms/shop', 'CN=Our CA,O=Shop']) {
    const reporter = factory.createReporter();
    reporter.subject = 'login';
    reporter.issuer = issuer;
    identity.reporters.push(reporter);
  }
  definition.reports.push(identity);
  for (const id of ['login-ready', 'fennec.services.ready']) {
    const expected = factory.createExpectedCondition();
    expected.id = id;
    definition.conditions.push(expected);
  }
  return definition;
}

/** The Java twin, ConditionFingerprintTest, pins the same form and the same value. */
const FORM = [
  'C|holdSeconds=10',
  '  all|InstallmentPlan|filter=(\\|(payment.scheme=card)(region=eu))|minimum=2',
  '  all|Payment|filter=|minimum=1',
  '  c|fennec.services.ready',
  '  c|login-ready',
  '  none|Maintenance|filter=|minimum=1',
  '  p|label|value=Grüße\\nan alle',
  '  r|identity-ready|by=login|of=CN=Our CA,O=Shop|by=login|of=https://issuer/realms/shop',
  '  r|store-ready',
  '  x|back\\\\slash|expression=true',
].join('\n');
const FINGERPRINT = 'cd1:97737389a3adb35ceb75a02fa3d33b0245c32c9b42df3baf1e89a60a22dbc86d';

describe('the fingerprint of a condition', () => {
  it('is the one Java computes', () => {
    expect(conditionCanonicalForm(shop())).toBe(FORM);
    expect(conditionFingerprint(shop())).toBe(FINGERPRINT);
  });

  it('knows neither the id nor the description, but what decides', () => {
    const other = shop();
    other.id = 'another';
    other.description = 'the same in other words';
    expect(conditionFingerprint(other)).toBe(FINGERPRINT);
    other.holdSeconds = 11;
    expect(conditionFingerprint(other)).not.toBe(FINGERPRINT);
  });
});
