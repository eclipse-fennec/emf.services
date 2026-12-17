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
import type { RestFlavor, ServiceOperation } from '@ddsr/model';
import { asDeclared, decodeInvocation, encodeInvocation } from '@ddsr/client';
import { buildRequest } from '../src/request-builder';
import { restDispatcher } from '../src/operation-dispatch';

const f = DDSRFactory.eINSTANCE;

/** RobotVacuumService.selectAreas(List<Long> areas), where #361 was found. */
function selectAreas(): { operation: ServiceOperation; flavor: RestFlavor } {
  const operation = f.createServiceOperation();
  operation.name = 'selectAreas';
  const areas = f.createParameter();
  areas.name = 'areas';
  areas.type = 'long';
  areas.upperBound = -1;
  areas.index = 0;
  operation.parameters.push(areas);
  const contract = f.createServiceInterface();
  contract.name = 'RobotVacuum';
  contract.operations.push(operation);

  const flavor = f.createRestFlavor();
  flavor.host = 'http://provider.test:9091';
  flavor.basePath = '/vacuum';
  const opFlavor = f.createRestOperationFlavor();
  opFlavor.name = 'selectAreas';
  opFlavor.method = 'GET';
  opFlavor.path = '/areas';
  opFlavor.returnCodes.push('200');
  opFlavor.produces.push('text/plain');
  opFlavor.operation = operation;
  const binding = f.createRestParameterBinding();
  binding.parameter = areas;
  binding.binding = ParameterBinding.QUERY;
  opFlavor.parameterBindings.push(binding);
  flavor.operationFlavors.push(opFlavor);
  return { operation, flavor };
}

describe('a list of primitive values (#361)', () => {
  it('travels in a message as one text per value and arrives as numbers', () => {
    const { operation } = selectAreas();

    const document = encodeInvocation(operation, { areas: [10003, 7] });

    expect(document).toContain('services:ValueListProperty');
    expect(document).toContain('type="long"');
    expect(document).not.toContain('[10003');
    expect(decodeInvocation(document).args.areas).toEqual([10003, 7]);
  });

  it('keeps a repeated value (#362)', () => {
    const { operation } = selectAreas();

    const document = encodeInvocation(operation, { areas: [7, 7] });

    expect(decodeInvocation(document).args.areas).toEqual([7, 7]);
  });

  it('reads numbers as numbers without a declared type (#362)', () => {
    const operation = f.createServiceOperation();
    operation.name = 'anything';

    const document = encodeInvocation(operation, { areas: [true, false] });

    expect(decodeInvocation(document).args.areas).toEqual([true, false]);
  });

  it('reads an answer of texts as its declared type', () => {
    expect(asDeclared(['1', '2'], 'long')).toEqual([1, 2]);
    expect(asDeclared(['true', 'false'], 'boolean')).toEqual([true, false]);
    expect(asDeclared(['a'], 'string')).toEqual(['a']);
    expect(asDeclared('1', 'long')).toBe('1');
  });

  it('carries null in its position (#362)', () => {
    const { operation } = selectAreas();

    const document = encodeInvocation(operation, { areas: [1, null, 3] });

    expect(decodeInvocation(document).args.areas).toEqual([1, null, 3]);
  });

  it('travels over REST as the query parameter repeated', async () => {
    const { operation, flavor } = selectAreas();
    const opFlavor = flavor.operationFlavors.get(0);

    const request = buildRequest(operation, { areas: [10003, 7] }, flavor, opFlavor);
    expect(request.url).toBe('http://provider.test:9091/vacuum/areas?areas=10003&areas=7');

    const dispatch = restDispatcher(flavor, { selectAreas: (areas: number[]) => areas.reduce((a, b) => a + b, 0) });
    const answer = await dispatch({ method: 'GET', url: '/vacuum/areas?areas=10003&areas=7' });
    expect(answer?.body).toBe('10010');
  });
});
