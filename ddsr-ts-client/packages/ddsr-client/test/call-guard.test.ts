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
import { DDSRFactory } from '@ddsr/model';
import type { ServiceOperation } from '@ddsr/model';
import { checkCall, checkScopes } from '../src/internal/call-guard';

const f = DDSRFactory.eINSTANCE;

function operation(authenticated: boolean | undefined, ...scopes: string[]): ServiceOperation {
  const contract = f.createServiceInterface();
  contract.name = 'Payment';
  const op = f.createServiceOperation();
  op.name = 'charge';
  if (authenticated !== undefined) {
    const requirement = f.createSecurityRequirement();
    requirement.authenticated = authenticated;
    requirement.scopes.push(...scopes);
    op.security = requirement;
  }
  contract.operations.push(op);
  return op;
}

describe('the one decision every serving path makes (#346)', () => {
  it('asks nobody for an open operation', () => {
    expect(checkCall(operation(undefined), undefined)).toBeUndefined();
  });

  it('is 401 without a caller where one is needed', () => {
    expect(checkCall(operation(true, 'payment-writer'), undefined))
      .toMatchObject({ status: 401, missing: [] });
  });

  it('is 403 naming the scopes the caller lacks', () => {
    const refused = checkCall(operation(true, 'payment-writer', 'auditor'), ['payment-writer']);
    expect(refused).toMatchObject({ status: 403, missing: ['auditor'], reason: 'charge needs auditor' });
  });

  it('lets a caller with every scope go on', () => {
    expect(checkCall(operation(true, 'payment-writer', 'auditor'), ['auditor', 'payment-writer'])).toBeUndefined();
  });

  it('takes any verified caller when only authentication is asked for', () => {
    expect(checkCall(operation(true), [])).toBeUndefined();
    expect(checkCall(operation(true), undefined)?.status).toBe(401);
  });

  it('always needs a caller where the scopes come from elsewhere', () => {
    expect(checkScopes('/ledger', [], undefined)?.status).toBe(401);
    expect(checkScopes('/ledger', [], [])).toBeUndefined();
    expect(checkScopes('/ledger', ['a', 'b'], ['b'])?.reason).toBe('/ledger needs a');
  });
});
