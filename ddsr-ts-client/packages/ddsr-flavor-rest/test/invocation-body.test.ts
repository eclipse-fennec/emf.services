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
import { DDSRFactory, ParameterBinding } from '@ddsr/model';
import type { Diagnostic, RestFlavor, ServiceOperation } from '@ddsr/model';
import { buildRequest } from '../src/request-builder';
import { restDispatcher } from '../src/operation-dispatch';

const f = DDSRFactory.eINSTANCE;

/** deleteObject(address, precondition, force): two models in the body (#365). */
function deleteObject(): { operation: ServiceOperation; flavor: RestFlavor } {
  const operation = f.createServiceOperation();
  operation.name = 'deleteObject';
  const opFlavor = f.createRestOperationFlavor();
  opFlavor.name = 'deleteObject';
  opFlavor.method = 'POST';
  opFlavor.path = '/deleteObject';
  opFlavor.returnCodes.push('200');
  opFlavor.produces.push('text/plain');
  opFlavor.consumes.push('application/xml');
  opFlavor.operation = operation;
  const slot = (name: string, binding: ParameterBinding, model: boolean, optional = false) => {
    const p = f.createParameter();
    p.name = name;
    p.index = operation.parameters.size?.() ?? 0;
    if (!model) p.type = 'boolean';
    p.optional = optional;
    operation.parameters.push(p);
    const b = f.createRestParameterBinding();
    b.parameter = p;
    b.binding = binding;
    opFlavor.parameterBindings.push(b);
  };
  slot('address', ParameterBinding.BODY, true);
  slot('precondition', ParameterBinding.BODY, true, true);
  slot('force', ParameterBinding.QUERY, false);
  const flavor = f.createRestFlavor();
  flavor.host = 'http://provider.test:9091';
  flavor.basePath = '/atlas';
  flavor.operationFlavors.push(opFlavor);
  return { operation, flavor };
}

describe('several arguments in the body (#365)', () => {
  it('travel as one ServiceInvocation and arrive by name', async () => {
    const { operation, flavor } = deleteObject();
    const opFlavor = flavor.operationFlavors.get(0);
    const address = f.createDiagnostic();
    address.message = 'the address';

    const request = buildRequest(operation, { address, precondition: undefined, force: true }, flavor, opFlavor);

    expect(request.url).toBe('http://provider.test:9091/atlas/deleteObject?force=true');
    expect(String(request.init.body)).toContain('services:ServiceInvocation');

    let seen: unknown[] = [];
    const dispatch = restDispatcher(flavor, {
      deleteObject: (a: Diagnostic, p: Diagnostic | undefined, force: boolean) => {
        seen = [a.message, p, force];
        return 'deleted';
      },
    });
    const answer = await dispatch({
      method: 'POST', url: '/atlas/deleteObject?force=true', body: String(request.init.body),
    });
    expect(answer?.body).toBe('deleted');
    expect(seen).toEqual(['the address', undefined, true]);
  });
});
