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
 * Who calls, over MQTT (#345, podman scenario BM).
 *
 * The Java payment provider serves `GuardedProbe` over MQTT by
 * configuration alone, with an issuer: its flavor then names a bearer
 * scheme, and `echo` asks for the role probe-caller. This consumer looks
 * the contract up and calls `echo` with a token of its own for the
 * flavor's audience, which travels in the envelope of the call — and the
 * provider holds the operation to its requirement, as REST does.
 *
 * EXPECT says what should happen to this client: `served` (it holds the
 * role) or `forbidden` (it does not; the provider answers 403 naming the
 * role and the service is never asked).
 *
 * Output contract (parsed by the harness): `✓`/`✗` lines, then PROBE_OK
 * or PROBE_FAIL <reason>.
 */

import { MqttFlavorPlugin } from '@ddsr/transport-mqtt';
import { DdsrClientImpl, bearerScheme, serviceProxy, toArray } from '@ddsr/client';
import type { ServiceFlavor } from '@ddsr/model';
import { brokerTokens, consumerId, nodeFetch, providerTokens } from './broker-auth';

const BROKER_URL = process.env.BROKER_URL ?? 'http://localhost:8887/ddsr/rest';
const EXPECT = process.env.EXPECT === 'forbidden' ? 'forbidden' : 'served';

function fail(reason: string): never {
  console.log(`PROBE_FAIL ${reason}`);
  process.exit(1);
}

/** What the generator would write for the contract. */
interface GuardedProbe {
  echo(id: string, currency: string, tenant: string): Promise<string>;
}

async function main(): Promise<void> {
  const tokens = providerTokens();
  if (!tokens) fail('no token supplier: the scenario needs DDSR_OAUTH_*');
  const plugin = new MqttFlavorPlugin({
    timeoutMs: 15000, consumer: consumerId('guarded-probe-ts'), tokenSupplier: tokens,
  });
  const client = DdsrClientImpl.create({
    brokerUrl: BROKER_URL,
    flavorPlugins: [plugin],
    consumerId: consumerId('guarded-probe-ts'),
    tokenSupplier: brokerTokens(),
    fetchFn: nodeFetch(),
    reconnectSeconds: 1,
    sessionIntervalSeconds: 0,
  });

  let locator;
  for (let attempt = 0; attempt < 60 && !locator; attempt++) {
    locator = await client.consumer.findOne('GuardedProbe').catch(() => undefined);
    if (!locator) await new Promise(r => setTimeout(r, 500));
  }
  if (!locator) fail('no GuardedProbe over MQTT within 30s');

  const scheme = toArray<ServiceFlavor>(locator.implementation.flavors).map(f => bearerScheme(f)).find(s => s);
  console.log(`  ${scheme ? '✓' : '✗'} flavor-names-bearer: ${scheme ? `issuer ${scheme.issuer}` : 'no bearer scheme'}`);
  if (!scheme) fail('the announced MQTT flavor names no bearer scheme');

  const outcome = await serviceProxy<GuardedProbe>(locator).echo('id-7', 'EUR', 'acme')
    .then(value => ({ value }), (error: unknown) => ({ error: error as Error }));
  if (EXPECT === 'served') {
    const ok = 'value' in outcome && outcome.value === 'id-7|EUR|acme';
    console.log(`  ${ok ? '✓' : '✗'} served-with-the-role: ${'value' in outcome ? outcome.value : outcome.error.message}`);
    if (!ok) fail('a caller with the role was not served');
  } else {
    const message = 'error' in outcome ? outcome.error.message : `answered ${outcome.value}`;
    const ok = 'error' in outcome && /echo needs probe-caller/.test(message);
    console.log(`  ${ok ? '✓' : '✗'} forbidden-without-the-role: ${message}`);
    if (!ok) fail('a caller without the role was not refused with 403');
  }
  await client.close();
  console.log('PROBE_OK');
  process.exit(0);
}

main().catch(error => fail(String(error?.stack ?? error)));
