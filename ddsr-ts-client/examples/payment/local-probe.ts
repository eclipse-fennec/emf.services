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
 * Harness probe for #341: one Node process serves a contract and consumes
 * it itself. The provider part offers its service through a TSM registry
 * (`serveLocally`), the client takes the registry's endpoints
 * (`bindLocalEndpoints`), and a call never reaches the HTTP endpoint the
 * implementation still announces — until the endpoint leaves the
 * registry, when the same locator goes over the wire.
 */
import { createServer } from 'node:http';
import { DefaultServiceRegistry } from '@eclipse-daanse/tsm';
import type { RestFlavor } from '@ddsr/model';
import { RestFlavorPlugin, restDispatcher } from '@ddsr/flavor-rest';
import { DdsrClientImpl, LocalCalls, LocalEndpoints, localKeyOf, toArray } from '@ddsr/client';
import { bindLocalEndpoints, serveLocally } from '@ddsr/tsm';
import type { CallSpan, CallTracer, TraceCarrier } from '@ddsr/telemetry';
import { loadPaymentProvider } from './payment-api';
import { brokerTokens, consumerId, nodeFetch } from './broker-auth';

const BROKER_URL = process.env.BROKER_URL ?? 'http://localhost:8887/ddsr/rest';
const SERVICE_URL = process.env.SERVICE_URL ?? 'http://localhost:9094/local';
const CONTRACT = 'PaymentLocal';

const failures: string[] = [];
function check(name: string, condition: boolean, detail: string): void {
  console.log(`  ${condition ? '✓' : '✗'} ${name}: ${detail}`);
  if (!condition) failures.push(`${name}: ${detail}`);
}

/** Remembers which flavor each span named, and what context a serving span was handed. */
interface Seen { kind: string; flavor?: string; parent?: string }
function recordingTracer(seen: Seen[]): CallTracer {
  const span = (recorded: Seen): CallSpan => {
    seen.push(recorded);
    const handle: CallSpan = {
      attribute(name, value) { if (name === 'fennec.flavor') recorded.flavor = value; return handle; },
      failed() {},
      end() {},
    };
    return handle;
  };
  let next = 0;
  return {
    calling(_name: string, outbound: TraceCarrier) {
      outbound.set('traceparent', `call-${++next}`);
      return span({ kind: 'calling' });
    },
    serving(_name: string, inbound: TraceCarrier) {
      return span({ kind: 'serving', parent: inbound.get('traceparent') });
    },
  };
}

async function main(): Promise<void> {
  const seen: Seen[] = [];
  const tracer = recordingTracer(seen);
  const endpoints = new LocalEndpoints();
  const client = DdsrClientImpl.create({
    brokerUrl: BROKER_URL,
    flavorPlugins: [new RestFlavorPlugin({ tracer, fetchFn: nodeFetch() })],
    requestor: 'local-probe',
    consumerId: consumerId('local-ts'),
    tokenSupplier: brokerTokens(),
    fetchFn: nodeFetch(),
    local: new LocalCalls({ endpoints, tracer }),
  });
  const registry = new DefaultServiceRegistry();
  const unbind = bindLocalEndpoints(registry, endpoints);

  const { provider, implementation, serviceInterface } = loadPaymentProvider('local-ts', SERVICE_URL);
  serviceInterface.name = CONTRACT;
  await client.catalog.ensureEntry(serviceInterface);

  let balance = 100;
  const payments = {
    charge(amount: number): number { balance -= amount; return balance; },
    getBalance(): number { return balance; },
  };
  // The network endpoint the implementation announces — served for real,
  // so that a call that reaches it is counted rather than refused.
  let overHttp = 0;
  const dispatch = restDispatcher(
    toArray<RestFlavor>(implementation.flavors).find(f => (f as { eClass?: () => { name?: string } }).eClass?.()?.name === 'RestFlavor')!,
    payments, { basePath: new URL(SERVICE_URL).pathname });
  const server = createServer((request, response) => {
    overHttp++;
    const chunks: Buffer[] = [];
    request.on('data', chunk => chunks.push(chunk as Buffer));
    request.on('end', () => {
      void dispatch({
        method: request.method ?? 'GET',
        url: request.url ?? '/',
        headers: request.headers,
        body: chunks.length > 0 ? Buffer.concat(chunks).toString('utf8') : undefined,
      }).then(answer => {
        response.writeHead(answer?.status ?? 404, { 'Content-Type': answer?.contentType ?? 'text/plain' });
        response.end(answer?.body ?? 'not found');
      });
    });
  });
  await new Promise<void>(resolve => server.listen(Number(new URL(SERVICE_URL).port), resolve));

  // The provider module: offered in the registry, then published.
  const offered = serveLocally(registry, implementation, payments);
  const registration = await client.provider.publish(provider, implementation);
  const key = localKeyOf(implementation);

  try {
    const locator = await client.consumer.findOne(CONTRACT);
    check('found-with-its-key', locator !== undefined && localKeyOf(locator.implementation) === key,
      `the broker's implementation carries fennec.local=${locator ? localKeyOf(locator.implementation) : '-'}`);
    if (!locator) return;

    const charged = Number(await locator.invoke('charge', { amount: 30 }));
    check('called-in-process', charged === 70 && balance === 70, `charge(30) = ${charged}, the service holds ${balance}`);
    check('http-endpoint-not-hit', overHttp === 0, `${overHttp} request(s) reached ${SERVICE_URL}`);
    const calling = seen.find(s => s.kind === 'calling');
    const serving = seen.find(s => s.kind === 'serving');
    check('traced-as-local', calling?.flavor === 'LOCAL' && serving?.flavor === 'LOCAL' && serving.parent === 'call-1',
      `calling ${calling?.flavor ?? '-'}, serving ${serving?.flavor ?? '-'} under ${serving?.parent ?? '-'}`);

    // The module goes: the same locator goes over the wire.
    offered.unregister();
    seen.length = 0;
    const remote = Number(await locator.invoke('getBalance', { accountId: 'a' }));
    check('over-the-wire-once-the-endpoint-left', remote === 70 && overHttp === 1
      && seen.some(s => s.kind === 'calling' && s.flavor === 'REST'),
      `getBalance = ${remote}, ${overHttp} request(s) over HTTP, span flavor ${seen.find(s => s.kind === 'calling')?.flavor ?? '-'}`);
  } finally {
    unbind();
    await registration.withdraw();
    await new Promise<void>(resolve => server.close(() => resolve()));
    await client.catalog.removeEntry(CONTRACT);
    await client.close();
  }
  if (failures.length > 0) {
    console.log(`PROBE_FAIL ${failures.join('; ')}`);
    process.exit(1);
  }
  console.log('PROBE_OK');
}

main().catch(error => {
  console.log(`PROBE_FAIL ${String(error)}`);
  process.exit(1);
});
