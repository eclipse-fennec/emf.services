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
 * Scripted TS consumer for the cross-language harness (FR-P4).
 * Asserts against a running broker + Payment provider:
 *
 *  1. discovery: find('Payment') yields a locator (with retry)
 *  2. FR-P6: the broker's ddsr.fingerprint equals the locally computed
 *     sd1 hash of the received description (and, since the description
 *     is the shared golden Payment contract, the golden hash itself)
 *  3. FR-P5: all eight property types arrive TYPED with the agreed values
 *  4. invocation: getBalance/charge return numbers over the wire
 *  5. FR-P3: after PROBE_READY the harness stops the provider; the
 *     UNREGISTERING event must arrive, and its receive time is printed
 *     so the harness can order it against the provider's exit.
 *
 * Output contract (parsed by the harness): lines PROBE_READY,
 * UNREGISTERING_AT <epoch-ms>, PROBE_OK / PROBE_FAIL <reason>.
 */

import { RestFlavorPlugin } from '@ddsr/flavor-rest';
import { MqttFlavorPlugin } from '@ddsr/transport-mqtt';
import type { MessagingFlavor, MessagingOperationFlavor, ServiceOperation } from '@ddsr/model';
import {
  BrokerHttp,
  DdsrClientImpl,
  FINGERPRINT_PROPERTY,
  PRINCIPAL_ISSUER_PROPERTY,
  PRINCIPAL_SUBJECT_PROPERTY,
  fingerprint,
  knowsModel,
  propertiesOf,
  propertyOf,
  toArray,
} from '@ddsr/client';
import { brokerTokens, consumerId, nodeFetch, nodeTls } from './broker-auth';

const BROKER_URL = process.env.BROKER_URL ?? 'http://localhost:8887/ddsr/rest';
const EXPECTED_LANG = process.env.EXPECT_LANG ?? 'java';
// When set, the provider announces an MessagingFlavor and the probe invokes
// over it (A2 Etappe 2) — the value is unused beyond being truthy, the
// broker address comes from the ANNOUNCED flavor.
const EXPECT_MQTT = process.env.EXPECT_MQTT === '1';
// When set, the Java provider also published the BindingProbe contract and
// the probe checks that its three arguments arrive where the flavor says
// (#74) — in the path, in the query and in a header.
const EXPECT_BINDINGS = process.env.EXPECT_BINDINGS === '1';
// When set, a Java provider serves BindingProbe over MQTT — from a
// factory configuration and a model document, with no transport code
// anywhere (#25). The probe calls it over topics and checks that the
// three arguments come back in the contract's order.
const EXPECT_MQTT_PROBE = process.env.EXPECT_MQTT_PROBE === '1';
// The same over AMQP (#138): the Java provider serves BindingProbe from
// a configuration whose messaging broker is an amqp:// one, and this
// consumer calls it with the same plugin built for AMQP.
const EXPECT_AMQP_PROBE = process.env.EXPECT_AMQP_PROBE === '1';
// The account the broker has to name on the provider's reference: the
// client it published as, or empty for a broker that verifies nobody.
const EXPECT_ACCOUNT = process.env.EXPECT_ACCOUNT;
const GOLDEN = 'sd1:baafb26e152b76e0e6e713bb86a5e418c2d014d855b24df4d938a517c59807c0';

const failures: string[] = [];
function check(name: string, condition: boolean, detail: string): void {
  console.log(`  ${condition ? '✓' : '✗'} ${name}: ${detail}`);
  if (!condition) failures.push(`${name}: ${detail}`);
}

function fail(reason: string): never {
  console.log(`PROBE_FAIL ${reason}`);
  process.exit(1);
}

async function main(): Promise<void> {
  // Which transports this consumer speaks is what the broker filters a
  // lookup by: an implementation announced over MQTT alone is invisible
  // to a REST-only consumer, and rightly so. Scenario J is the case
  // where that matters, so the plugin joins only there.
  const mqttPlugin = EXPECT_MQTT_PROBE || EXPECT_AMQP_PROBE
    ? new MqttFlavorPlugin({
      protocol: EXPECT_AMQP_PROBE ? 'AMQP' : 'MQTT',
      timeoutMs: 15000, tls: nodeTls(), consumer: consumerId('harness-probe-ts'),
    })
    : undefined;
  const client = DdsrClientImpl.create({
    brokerUrl: BROKER_URL,
    flavorPlugins: mqttPlugin ? [new RestFlavorPlugin(), mqttPlugin] : [new RestFlavorPlugin()],
    consumerId: consumerId('harness-probe-ts'),
    tokenSupplier: brokerTokens(),
    fetchFn: nodeFetch(),
    reconnectSeconds: 1,
    sessionIntervalSeconds: 0, // renewed explicitly below, deterministic
  });
  const brokerHttp = new BrokerHttp({ brokerUrl: BROKER_URL, tokenSupplier: brokerTokens(), fetchFn: nodeFetch() });

  let unregistering: number | undefined;
  client.consumer.addServiceListener('Payment', undefined, event => {
    if (event.type === 'UNREGISTERING') {
      unregistering = Date.now();
      console.log(`UNREGISTERING_AT ${unregistering}`);
      console.log(`UNREGISTERING_REASON ${event.reasonCode ?? '-'}`);
    }
  });

  // 1. discovery (retry: provider may still be coming up)
  let locator;
  for (let attempt = 0; attempt < 60 && !locator; attempt++) {
    locator = await client.consumer.findOne('Payment').catch(() => undefined);
    if (!locator) await new Promise(r => setTimeout(r, 500));
  }
  if (!locator) fail('no Payment locator within 30s');
  check('discovery', true, `reference ${locator.reference.id}`);

  // 2. fingerprints
  const brokerFp = propertyOf(locator.reference, FINGERPRINT_PROPERTY);
  const localFp = fingerprint(locator.serviceInterface);
  check('fingerprint-match', brokerFp === localFp, `broker=${brokerFp} local=${localFp}`);
  check('fingerprint-golden', localFp === GOLDEN, `${localFp}`);
  // im1 rides beside the sd1 (ACQUISITION §11.1) — the probe holds no
  // impl model to recompute it, but its presence proves the broker
  // decorates the reconnect anchor across the wire.
  const implFp = propertyOf(locator.reference, 'ddsr.impl.fingerprint');
  check('impl-fingerprint-present', typeof implFp === 'string' && implFp.startsWith('im1:'), `${implFp}`);

  if (EXPECT_ACCOUNT !== undefined) {
    const subject = propertyOf(locator.reference, PRINCIPAL_SUBJECT_PROPERTY);
    const issuer = propertyOf(locator.reference, PRINCIPAL_ISSUER_PROPERTY);
    check('verified-account', EXPECT_ACCOUNT ? subject === EXPECT_ACCOUNT && !!issuer : subject === undefined && issuer === undefined,
      `${subject ?? 'none'} (${issuer ?? 'no issuer'})`);
  }

  // 3. typed properties (the agreed cross-language property set, D8)
  const p = propertiesOf(locator.reference);
  check('prop-lang', p.get('ddsr.provider.lang') === EXPECTED_LANG, `${p.get('ddsr.provider.lang')}`);
  check('prop-int', p.get('service.ranking') === 10, `${JSON.stringify(p.get('service.ranking'))}`);
  check('prop-long', p.get('payments.maxAmountCents') === 5000000000, `${JSON.stringify(p.get('payments.maxAmountCents'))}`);
  check('prop-double', p.get('payments.feeRate') === 0.025, `${JSON.stringify(p.get('payments.feeRate'))}`);
  check('prop-float', p.get('payments.timeoutSeconds') === 1.5, `${JSON.stringify(p.get('payments.timeoutSeconds'))}`);
  check('prop-short', p.get('payments.maxRetries') === 3, `${JSON.stringify(p.get('payments.maxRetries'))}`);
  check('prop-bool', p.get('payments.sandbox') === true, `${JSON.stringify(p.get('payments.sandbox'))}`);
  check('prop-stringlist', JSON.stringify(p.get('payments.tags')) === JSON.stringify(['demo', 'payments']),
    `${JSON.stringify(p.get('payments.tags'))}`);

  // 4. invocation
  const balance = Number(await locator.invoke('getBalance', { accountId: 'harness-account' }));
  check('invoke-getBalance', Number.isFinite(balance), `${balance}`);
  const remaining = Number(await locator.invoke('charge', { amount: 12.5, currency: 'EUR' }));
  check('invoke-charge', Number.isFinite(remaining), `${remaining}`);

  // 4b. mixed bindings (#74): the provider echoes back where each value
  // arrived. Nothing here says path, query or header — the consumer reads
  // that from the published flavor, and the endpoint only answers
  // correctly if both sides read it the same way.
  if (EXPECT_BINDINGS) {
    let echoLocator;
    for (let attempt = 0; attempt < 40 && !echoLocator; attempt++) {
      echoLocator = await client.consumer.findOne('BindingProbe').catch(() => undefined);
      if (!echoLocator) await new Promise(r => setTimeout(r, 500));
    }
    if (!echoLocator) fail('no BindingProbe locator within 20s');
    const echoed = String(await echoLocator.invoke('echo',
      { id: 'acct-42', currency: 'EUR', tenant: 'acme' }));
    check('invoke-mixed-bindings', echoed === 'acct-42|EUR|acme', `${echoed}`);
  }

  // 4c. invocation over the announced MQTT flavor (A2 Etappe 2). The
  // plugin connects to the broker the FLAVOR names — the provider says
  // where it listens; nothing here is configured out of band.
  if (EXPECT_MQTT) {
    const flavors = locator.flavors() as Array<{ eClass?: () => { name?: string } }>;
    const mqttFlavor = flavors.find(f => f.eClass?.()?.name === 'MessagingFlavor') as MessagingFlavor | undefined;
    check('mqtt-flavor-announced', mqttFlavor !== undefined,
      `${flavors.map(f => f.eClass?.()?.name).join(',')}`);
    if (mqttFlavor) {
      const plugin = new MqttFlavorPlugin({ timeoutMs: 15000, tls: nodeTls(), consumer: consumerId('harness-probe-ts') });
      const operations = [...locator.serviceInterface.operations] as ServiceOperation[];
      const getBalanceOp = operations.find(o => o.name === 'getBalance')!;
      const opFlavors = [...mqttFlavor.operationFlavors] as MessagingOperationFlavor[];
      const getBalanceFlavor = opFlavors.find(of => (of.operation?.name ?? of.name) === 'getBalance')!;
      try {
        const viaMqtt = Number(await plugin.invoke(
          getBalanceOp, { accountId: 'harness-account' }, mqttFlavor, getBalanceFlavor));
        check('mqtt-invoke-getBalance', Number.isFinite(viaMqtt), `${viaMqtt}`);
      } catch (error) {
        check('mqtt-invoke-getBalance', false, String(error));
      } finally {
        await plugin.close();
      }
    }
  }

  // 4d. a contract served over MQTT by configuration alone. What is
  // proven here is not the transport — scenario E did that — but that
  // the provider side needed no code: an ordinary OSGi service, a model
  // document and a factory configuration.
  if (EXPECT_MQTT_PROBE || EXPECT_AMQP_PROBE) {
    const over = EXPECT_AMQP_PROBE ? 'amqp' : 'mqtt';
    let probeLocator;
    for (let attempt = 0; attempt < 60 && !probeLocator; attempt++) {
      probeLocator = await client.consumer.findOne('BindingProbe').catch(() => undefined);
      if (!probeLocator) await new Promise(r => setTimeout(r, 500));
    }
    if (!probeLocator) fail('no BindingProbe locator within 30s');
    const probeFlavors = probeLocator.flavors() as Array<{ eClass?: () => { name?: string } }>;
    const probeMqtt = probeFlavors.find(f => f.eClass?.()?.name === 'MessagingFlavor') as MessagingFlavor | undefined;
    check(`${over}-probe-flavor-announced`, probeMqtt !== undefined
        && (!EXPECT_AMQP_PROBE || toArray<string>(probeMqtt.brokers).every(broker => broker.startsWith('amqp'))),
      `${probeFlavors.map(f => f.eClass?.()?.name).join(',')} on ${probeMqtt ? toArray<string>(probeMqtt.brokers).join(',') : '-'}`);
    if (probeMqtt) {
      try {
        // Through the locator, not through a plugin held here: the
        // consumer just calls, and the announced flavor decides which
        // transport carries it.
        const echoed = String(await probeLocator.invoke('echo',
          { id: 'acct-42', currency: 'EUR', tenant: 'acme' }));
        check(`${over}-probe-echo`, echoed === 'acct-42|EUR|acme', `${echoed}`);
      } catch (error) {
        check(`${over}-probe-echo`, false, String(error));
      }
    }
  }

  // 4c. payload models (#256): PersonStore's slots are typed with the
  // example model, which this node does not have. The Java provider handed
  // it to the broker and pinned it with the broker's fingerprint; finding
  // the contract fetched it here, so a payload of it could be read.
  if (EXPECT_BINDINGS) {
    const EXAMPLE_MODEL = 'http://geckoprojects.org/ddsr/example';
    let persons;
    for (let attempt = 0; attempt < 40 && !persons; attempt++) {
      persons = await client.consumer.findOne('PersonStore').catch(() => undefined);
      if (!persons) await new Promise(r => setTimeout(r, 500));
    }
    const pins = persons
      ? toArray<{ nsURI?: string; fingerprint?: string }>((persons.serviceInterface as unknown as { models?: unknown }).models)
      : [];
    const pin = pins.find(model => model.nsURI === EXAMPLE_MODEL);
    check('payload-model-pinned', pin?.fingerprint?.startsWith('fp1:') === true,
      `${EXAMPLE_MODEL} at ${pin?.fingerprint ?? '-'}`);
    check('payload-model-fetched', knowsModel(EXAMPLE_MODEL),
      knowsModel(EXAMPLE_MODEL) ? 'registered from the broker' : 'not known here');
  }

  // 4b. acquisition stage (ACQUISITION §3/§4): after the session PUT the
  // broker must list our lease on the Payment reference; contract
  // addressing must find the impl by its sd1 and reject a foreign hash.
  await client.renewSession();
  const brokerSession = await brokerHttp.getConsumerSession('harness-probe-ts');
  check('session-visible',
    brokerSession !== undefined
      && brokerSession.acquiredReferenceIds.includes(locator.reference.id ?? ''),
    `broker lists ${JSON.stringify(brokerSession?.acquiredReferenceIds)}`);
  const byFingerprint = await client.consumer.find('Payment', undefined, localFp);
  check('lookup-by-fingerprint', byFingerprint.length >= 1, `${byFingerprint.length} hit(s)`);
  const byWrongFingerprint = await client.consumer.find('Payment', undefined,
    'sd1:0000000000000000000000000000000000000000000000000000000000000000');
  check('lookup-wrong-fingerprint-empty', byWrongFingerprint.length === 0,
    `${byWrongFingerprint.length} hit(s)`);

  if (mqttPlugin) await mqttPlugin.close();

  if (failures.length > 0) fail(failures.join(' | '));

  // 5. lifecycle: harness stops the provider after this marker
  console.log('PROBE_READY');
  for (let waited = 0; waited < 60000 && unregistering === undefined; waited += 250) {
    await new Promise(r => setTimeout(r, 250));
  }
  if (unregistering === undefined) fail('no UNREGISTERING within 60s of PROBE_READY');

  await client.close();
  // 5b. FR-P3 shutdown-notify: close() released the session at the broker.
  const gone = await brokerHttp.getConsumerSession('harness-probe-ts');
  if (gone !== undefined) fail('session still present at broker after close()');
  console.log('PROBE_OK');
  process.exit(0);
}

main().catch(error => fail(String(error)));
