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
 * Harness scenario CO (#388): conditions from TypeScript. Follows one an
 * administrator defines ('shop') and one of its own ('payment-there'),
 * and prints every status, until it is told to stop.
 *
 *   BROKER_URL=http://localhost:8897/ddsr/rest pnpm exec tsx conditions-probe.ts
 */

import { RestFlavorPlugin } from '@ddsr/flavor-rest';
import { DdsrClientImpl } from '@ddsr/client';
import { RemoteConditions } from '@ddsr/conditions';
import type { ConditionListener } from '@ddsr/conditions';
import { ConditionsFactory } from '@ddsr/conditions-model';
import { brokerTokens, consumerId, nodeFetch } from './broker-auth';

const client = DdsrClientImpl.create({
  brokerUrl: process.env.BROKER_URL ?? 'http://localhost:8887/ddsr/rest',
  flavorPlugins: [new RestFlavorPlugin({ tokenSupplier: brokerTokens(), fetchFn: nodeFetch() })],
  consumerId: consumerId('conditions-probe'),
  tokenSupplier: brokerTokens(),
  fetchFn: nodeFetch(),
});
const conditions = RemoteConditions.of(client);

const printed = (id: string): ConditionListener => ({
  changed: status =>
    console.log(`${id}: ${status.removed ? 'removed' : status.satisfied ? 'satisfied' : 'not satisfied'}`),
  unknown: () => console.log(`${id}: unknown`),
});

const own = ConditionsFactory.eINSTANCE.createConditionDefinition();
own.id = 'payment-there';
const payment = ConditionsFactory.eINSTANCE.createServiceMatch();
payment.contract = 'Payment';
own.matchAll.push(payment);

conditions.follow(['shop'], printed);
conditions.report('probe-ready').set(true, 'the probe runs');
conditions.declare(own, printed('payment-there'));

process.once('SIGTERM', () => {
  void (async () => {
    await conditions.close();
    await client.close();
    // No process.exit: a stream left open would keep the process here.
    console.log('PROBE_DONE');
  })();
});
