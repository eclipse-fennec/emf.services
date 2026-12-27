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

import type {
  Diagnostic,
  LocalServiceRegistry,
  ServiceImplementation,
  ServiceInterface,
  ServiceProvider,
  ServiceReference,
} from '@ddsr/model';
import { DDSRFactory } from '@ddsr/model';
import type { DdsrProvider, PublishOptions } from '../api/ddsr-provider.js';
import { LocalEndpoints, newLocalKey, sharedLocalEndpoints, stampLocal, type LocalEndpoint } from '../local/local-endpoints.js';
import type { Registration } from '../api/registration.js';
import { DdsrClientError } from '../api/errors.js';
import { BrokerHttp, isError } from './broker-http.js';
import { eClassName, toArray } from './emf-util.js';
import { fingerprint as sd1 } from '../fingerprint/service-description-fingerprint.js';
import { implementationFingerprint } from '../fingerprint/service-implementation-fingerprint.js';
import { propertyValue } from '../properties.js';

/**
 * DdsrProvider implementation over the broker REST API — the TS mirror
 * of the Java client's ProviderImpl:
 *
 * - publish() sends the ServiceProvider with its ServiceInterface stubs
 *   as multi-root XMI (the broker requires exactly one provider root
 *   with exactly one implementation), then does a second roundtrip to
 *   discover the broker-assigned ServiceReference (the publish response
 *   is only a Diagnostic).
 * - withdraw() is idempotent and blocks until the broker has confirmed
 *   the unregistration — i.e. until consumers were informed (FR-P3).
 */
export class DdsrProviderImpl implements DdsrProvider {
  private readonly broker: BrokerHttp;
  private readonly registrations = new Map<string, RegistrationImpl>();
  private readonly endpoints: LocalEndpoints;
  /** Seconds between two heartbeats, as promised to the broker; 0 for a provider that sends none. */
  private readonly heartbeatSeconds: number;

  constructor(
    broker: BrokerHttp,
    endpoints: LocalEndpoints = sharedLocalEndpoints(),
    heartbeatSeconds = 0
  ) {
    this.broker = broker;
    this.endpoints = endpoints;
    this.heartbeatSeconds = heartbeatSeconds;
  }

  /** What this provider published and has not withdrawn, for the runtime snapshot (#167). */
  published(): RegistrationImpl[] {
    return [...this.registrations.values()];
  }

  async publish(
    provider: ServiceProvider,
    implementation: ServiceImplementation,
    options: PublishOptions = {}
  ): Promise<Registration> {
    const implementations = toArray<ServiceImplementation>(provider.implementations);
    if (!implementations.includes(implementation)) {
      throw new DdsrClientError(
        'implementation must be contained in provider.implementations'
      );
    }
    if (implementations.length !== 1) {
      throw new DdsrClientError(
        `the broker accepts exactly one implementation per publish, got ${implementations.length}`
      );
    }
    const stubs = interfaceStubs(implementation);
    if (stubs.length === 0) {
      throw new DdsrClientError('implementation references no ServiceInterface');
    }
    // #341: what this runtime serves is offered under a fresh key before
    // the broker hears of it, so the key is on the implementation every
    // consumer finds; nobody knows the key before that.
    const endpoint: LocalEndpoint | undefined = options.serves
      ? { key: newLocalKey(), service: options.serves }
      : undefined;
    if (endpoint) {
      stampLocal(implementation, endpoint.key);
      this.endpoints.add(endpoint);
    }
    let published: Published;
    try {
      published = await this.publishInternal(provider, implementation, stubs);
    } catch (failure) {
      if (endpoint) this.endpoints.remove(endpoint);
      throw failure;
    }
    // Withdrawn at the broker first, then no longer offered here — the
    // order a network endpoint keeps too (FR-P3).
    const registration = new RegistrationImpl(
      this.broker, provider, implementation, stubs, published.reference, published.diagnostic,
      r => {
        this.registrations.delete(r.reference.id ?? '');
        if (endpoint) this.endpoints.remove(endpoint);
      });
    // Before the timer knows the handle, so only one of them beats.
    if (published.reused && this.heartbeatSeconds > 0) await this.reportBack(registration);
    this.registrations.set(registration.reference.id ?? '', registration);
    return registration;
  }

  /**
   * Tells the broker that the provider of a registration it kept is there
   * again. Reusing one is only a lookup, and after a restart the broker
   * waits two intervals and no longer: the next regular heartbeat may come
   * too late.
   */
  private async reportBack(registration: RegistrationImpl): Promise<void> {
    try {
      await this.heartbeat(registration, this.heartbeatSeconds);
    } catch (error) {
      console.warn(
        `[ddsr] heartbeat for '${registration.implementation.implementationId}' failed, ` +
        `retrying next interval: ${String(error)}`);
    }
  }

  /** The publish protocol without the handle: what the broker assigned and what it said. */
  private async publishInternal(
    provider: ServiceProvider,
    implementation: ServiceImplementation,
    stubs: ServiceInterface[]
  ): Promise<Published> {
    // Idempotent reconnect (ACQUISITION.md §11.1): if the broker still
    // holds an identical registration — im1 match — reuse it instead of
    // re-publishing. Consumers then see no UNREGISTERING/REGISTERED
    // churn for a provider that merely restarted.
    const held = await this.brokerHeldReference(provider, implementation, stubs[0].name);
    if (held?.identical) {
      console.info(
        `[ddsr] publish skipped for '${implementation.implementationId}': ` +
        `broker already holds an identical registration (im1 match), reusing ${held.reference.id}`
      );
      return { reference: held.reference, diagnostic: synthAlreadyPublished(), reused: true };
    }
    if (held?.sameContract) {
      // Row 2 of the reconnect check (FINGERPRINTS.md): same contract,
      // drifted endpoint/properties — modify in place, the broker keeps
      // the reference id and the leases and emits MODIFIED (#55).
      const modified = await this.broker.modifyImplementation(provider, stubs);
      if (!isError(modified)) {
        const refreshed =
          (await this.discoverReference(provider, implementation, stubs[0].name)) ?? held.reference;
        return { reference: refreshed, diagnostic: modified, reused: false };
      }
      console.info(
        `[ddsr] modify of '${implementation.implementationId}' refused ` +
        `([${modified.code}] ${modified.message ?? ''}) — publishing instead`
      );
    }

    const diagnostic = await this.broker.publishImplementation(provider, stubs, this.heartbeatSeconds);
    if (isError(diagnostic)) {
      throw new DdsrClientError(
        `publish failed: [${diagnostic.code}] ${diagnostic.message ?? 'unknown error'}`,
        diagnostic
      );
    }
    if (diagnostic.severity === 'WARNING') {
      console.warn(`[ddsr] publish warning: ${diagnostic.message}`);
    }

    const reference =
      (await this.discoverReference(provider, implementation, stubs[0].name))
      ?? pendingReference(implementation);
    return { reference, diagnostic, reused: false };
  }

  registrationOf(referenceId: string): Registration | undefined {
    return this.registrations.get(referenceId);
  }

  /**
   * Provider liveness (#52, UPDATE_POLICY.md §4): one heartbeat per live
   * registration, promising the next in `intervalSeconds`. A registration
   * the broker no longer knows (404 / code 212 — broker restart, cold
   * cache, retired for an earlier silence) is published again through the
   * regular publish protocol and the handle rebound to the fresh
   * reference, so the application's Registration stays valid. Best-effort:
   * failures are logged, never thrown.
   *
   * @returns the number of registrations the broker acknowledged
   */
  async heartbeatAll(intervalSeconds: number): Promise<number> {
    let acknowledged = 0;
    for (const registration of [...this.registrations.values()]) {
      if (registration.isLeaving()) continue;
      try {
        if (await this.heartbeat(registration, intervalSeconds)) acknowledged++;
      } catch (error) {
        console.warn(
          `[ddsr] heartbeat for '${registration.implementation.implementationId}' failed, ` +
          `retrying next interval: ${String(error)}`);
      }
    }
    return acknowledged;
  }

  private async heartbeat(registration: RegistrationImpl, intervalSeconds: number): Promise<boolean> {
    const stubs = interfaceStubs(registration.implementation);
    let referenceId = registration.reference.id;
    if (!referenceId || referenceId.startsWith('pending:')) {
      // Discovery after the publish failed back then — try again first.
      const found = await this.discoverReference(registration.provider, registration.implementation, stubs[0]?.name);
      if (!found?.id || registration.isLeaving()) return false;
      this.rekey(registration, found, registration.diagnostic());
      referenceId = found.id;
    }
    const diagnostic = await this.broker.heartbeat(referenceId, intervalSeconds);
    if (!isError(diagnostic)) return true;
    if (diagnostic.code !== CODE_IMPL_NOT_PUBLISHED) {
      console.warn(`[ddsr] heartbeat for ${referenceId} refused: [${diagnostic.code}] ${diagnostic.message ?? ''}`);
      return false;
    }
    // Withdrawn while the broker was asked: gone is what it wanted to be.
    if (registration.isLeaving()) return false;
    // The broker does not hold us any more — publish again and carry the
    // handle over to the new reference. A withdrawal waits for this, or
    // it would be overtaken and the service listed again.
    console.warn(
      `[ddsr] broker no longer holds registration ${referenceId} of ` +
      `'${registration.implementation.implementationId}' — publishing again`);
    const republished = await registration.duringRepublish(async () => {
      const published = await this.publishInternal(registration.provider, registration.implementation, stubs);
      this.rekey(registration, published.reference, published.diagnostic);
      return published;
    });
    if (registration.isLeaving()) return false;
    const fresh = republished.reference.id;
    if (!fresh || fresh.startsWith('pending:')) return false;
    console.info(`[ddsr] republished '${registration.implementation.implementationId}' as ${fresh} (was ${referenceId})`);
    return !isError(await this.broker.heartbeat(fresh, intervalSeconds));
  }

  private rekey(registration: RegistrationImpl, reference: ServiceReference, diagnostic: Diagnostic): void {
    this.registrations.delete(registration.reference.id ?? '');
    registration.rebind(reference, diagnostic);
    this.registrations.set(reference.id ?? '', registration);
  }

  /**
   * Withdraw every live registration, awaiting the broker's
   * confirmations. Part of the client shutdown path (D2/FR-P3).
   */
  async withdrawAll(): Promise<void> {
    const open = [...this.registrations.values()].filter(r => !r.isWithdrawn());
    const failures: string[] = [];
    for (const registration of open) {
      try {
        const answer = await registration.withdraw();
        if (isError(answer)) {
          console.warn(`[ddsr] withdrawing '${registration.implementation.implementationId}' refused: `
            + `[${answer.code}] ${answer.message ?? ''}`);
        }
      } catch (error) {
        failures.push(String(error));
      }
    }
    if (failures.length > 0) {
      throw new DdsrClientError(`withdraw on close failed: ${failures.join('; ')}`);
    }
  }

  /**
   * The three-valued reconnect check (TS mirror of the Java client's
   * brokerHeldReference): a reference the broker already holds counts
   * as OURS, unchanged, exactly when its provider name matches and its
   * `ddsr.impl.fingerprint` decoration equals the locally computed im1
   * — im1 composes implementationId, endpoints and the sd1 contract
   * tokens, so an exact match can only be this implementation. Any
   * drift returns undefined (publish; the broker retires the old
   * entry), with the drift direction logged: sd1 equal → endpoint/
   * property drift, sd1 different → contract drift (warning).
   */
  private async brokerHeldReference(
    provider: ServiceProvider,
    implementation: ServiceImplementation,
    interfaceName: string | undefined
  ): Promise<HeldReference | undefined> {
    if (!interfaceName || !provider.name) return undefined;
    const localIm1 = implementationFingerprint(implementation);
    let drifted: ServiceReference | undefined;
    try {
      for (const root of await this.broker.getReferences(interfaceName)) {
        if (eClassName(root) !== 'LocalServiceRegistry') continue;
        const registry = root as LocalServiceRegistry;
        for (const reference of toArray<ServiceReference>(registry.references)) {
          if (reference.provider?.name !== provider.name) continue;
          // Same provider name, but a different implementation identity
          // (another version, e.g. a successor published with replaces) is
          // not OUR registration — never modify it, publish alongside.
          if (!isOf(reference, implementation)) continue;
          if (stringProperty(reference, 'ddsr.impl.fingerprint') === localIm1) {
            return { reference, identical: true, sameContract: true };
          }
          drifted ??= reference;
        }
      }
    } catch {
      // unreachable broker — publish normally, the transport reports it
      return undefined;
    }
    if (!drifted) return undefined;
    const sameContract = sd1Match(drifted, implementation);
    if (sameContract) {
      console.info(
        `[ddsr] modifying '${implementation.implementationId}' in place: broker holds ` +
        `${drifted.id} with same contract (sd1) but drifted endpoint/properties (im1)`
      );
    } else {
      console.warn(
        `[ddsr] re-publishing '${implementation.implementationId}': broker holds ` +
        `${drifted.id} with a DIFFERENT contract (sd1 drift) — catalog and local model disagree`
      );
    }
    return { reference: drifted, identical: false, sameContract };
  }

  /**
   * The publish response carries no reference id, so look the interface
   * up and take the reference of this implementation. Never another one:
   * a provider can offer a contract several times, and a heartbeat for
   * the wrong reference is acknowledged while its own goes silent (#412).
   */
  private async discoverReference(
    provider: ServiceProvider,
    implementation: ServiceImplementation,
    interfaceName: string | undefined
  ): Promise<ServiceReference | undefined> {
    if (!interfaceName) return undefined;
    try {
      for (const root of await this.broker.getReferences(interfaceName)) {
        if (eClassName(root) !== 'LocalServiceRegistry') continue;
        for (const reference of toArray<ServiceReference>((root as LocalServiceRegistry).references)) {
          if (reference.id && reference.provider?.name === provider.name && isOf(reference, implementation)) {
            return reference;
          }
        }
      }
    } catch (error) {
      // The publish itself already succeeded; the next heartbeat looks again.
      console.error(`[ddsr] reference discovery after publish failed: ${String(error)}`);
    }
    return undefined;
  }
}

/**
 * Whether a reference of this provider is the one of this implementation;
 * one that says nothing is taken for it. The answer lists every hit of a
 * provider under it, and the reference names its own by im1 only.
 */
function isOf(reference: ServiceReference, implementation: ServiceImplementation): boolean {
  const listed = toArray<ServiceImplementation>(
    (reference.provider as ServiceProvider | undefined)?.implementations);
  if (listed.length === 0) return true;
  const im1 = stringProperty(reference, 'ddsr.impl.fingerprint');
  const theirs = listed.length === 1 ? listed[0]
    : listed.find(candidate => implementationFingerprint(candidate) === im1);
  return theirs !== undefined && theirs.name === implementation.name
    && (theirs.version ?? undefined) === (implementation.version ?? undefined);
}

/** Outcome of the publish protocol; `reused` when the broker held the registration already and was sent nothing. */
interface Published {
  reference: ServiceReference;
  diagnostic: Diagnostic;
  reused: boolean;
}

/** What the broker holds for us: identical (im1 match), same contract but drifted, or a contract drift. */
interface HeldReference {
  reference: ServiceReference;
  identical: boolean;
  sameContract: boolean;
}

function interfaceStubs(implementation: ServiceImplementation): ServiceInterface[] {
  return toArray<ServiceInterface>(implementation.serviceInterfaces);
}

function stringProperty(reference: ServiceReference, name: string): string | undefined {
  for (const property of toArray<{ name?: string }>(reference.properties)) {
    if (property.name === name && eClassName(property) === 'StringProperty') {
      const value = propertyValue(property as never);
      return value === undefined ? undefined : String(value);
    }
  }
  return undefined;
}

/** All local sd1 values equal the broker's decoration on the reference. */
function sd1Match(reference: ServiceReference, implementation: ServiceImplementation): boolean {
  const interfaces = toArray<ServiceInterface>(implementation.serviceInterfaces);
  return interfaces.every(si => {
    const key = interfaces.length === 1 ? 'ddsr.fingerprint' : `ddsr.fingerprint.${si.name}`;
    return stringProperty(reference, key) === sd1(si);
  });
}

/** DdsrDiagnostics.CODE_IMPL_NOT_PUBLISHED — 404 on the wire. */
const CODE_IMPL_NOT_PUBLISHED = 212;

function pendingReference(implementation: ServiceImplementation): ServiceReference {
  const reference = DDSRFactory.eINSTANCE.createServiceReference();
  reference.id = `pending:${implementation.name}`;
  return reference;
}

export class RegistrationImpl implements Registration {
  private readonly broker: BrokerHttp;
  readonly provider: ServiceProvider;
  readonly implementation: ServiceImplementation;
  private readonly stubs: ServiceInterface[];
  /** Mutable on purpose: the heartbeat rebinds the handle after a republish (#52). */
  reference: ServiceReference;
  private publishDiagnostic: Diagnostic;
  private withdrawn = false;
  private inFlight: Promise<Diagnostic> | undefined;
  private republishing: Promise<unknown> | undefined;
  private readonly onWithdrawn: ((registration: RegistrationImpl) => void) | undefined;

  constructor(
    broker: BrokerHttp,
    provider: ServiceProvider,
    implementation: ServiceImplementation,
    stubs: ServiceInterface[],
    reference: ServiceReference,
    publishDiagnostic: Diagnostic,
    onWithdrawn?: (registration: RegistrationImpl) => void
  ) {
    this.broker = broker;
    this.provider = provider;
    this.implementation = implementation;
    this.stubs = stubs;
    this.reference = reference;
    this.publishDiagnostic = publishDiagnostic;
    this.onWithdrawn = onWithdrawn;
  }

  /** Carries the handle over to a fresh broker reference (#52); the application keeps its Registration. */
  rebind(reference: ServiceReference, diagnostic: Diagnostic): void {
    this.reference = reference;
    this.publishDiagnostic = diagnostic;
  }

  /** The diagnostic of the last broker interaction (publish/withdraw). */
  diagnostic(): Diagnostic {
    return this.publishDiagnostic;
  }

  isWithdrawn(): boolean {
    return this.withdrawn;
  }

  /** Withdrawn, or about to be: nothing may publish it again. */
  isLeaving(): boolean {
    return this.withdrawn || this.inFlight !== undefined;
  }

  /** Publishes this registration again; a withdrawal meanwhile comes after it. */
  async duringRepublish<T>(publish: () => Promise<T>): Promise<T> {
    const work = publish();
    this.republishing = work;
    try {
      return await work;
    } finally {
      this.republishing = undefined;
    }
  }

  /** Sends the implementation again, changed in place; the reference stays. */
  async update(): Promise<Diagnostic> {
    const diagnostic = await this.broker.modifyImplementation(this.provider, this.stubs);
    if (!isError(diagnostic)) {
      this.publishDiagnostic = diagnostic;
    }
    return diagnostic;
  }

  /**
   * Idempotent; resolves only after the broker confirmed the
   * unregistration — at that point the UNREGISTERING event has been
   * fanned out to consumers, so the caller may shut its endpoint down.
   * A broker that does not hold the registration any more has nothing to
   * withdraw, which is as good.
   */
  async withdraw(): Promise<Diagnostic> {
    if (this.withdrawn) return synthOk();
    if (this.inFlight) return this.inFlight;
    this.inFlight = (async () => {
      try {
        await this.republishing?.catch(() => undefined);
        const diagnostic = await this.broker.withdrawImplementation(this.provider, this.stubs);
        if (!isError(diagnostic) || diagnostic.code === CODE_IMPL_NOT_PUBLISHED) {
          this.withdrawn = true;
          this.publishDiagnostic = diagnostic;
          this.onWithdrawn?.(this);
        }
        return diagnostic;
      } finally {
        this.inFlight = undefined;
      }
    })();
    return this.inFlight;
  }
}

function synthAlreadyPublished(): Diagnostic {
  const diagnostic = DDSRFactory.eINSTANCE.createDiagnostic();
  diagnostic.severity = 'OK';
  diagnostic.code = 0;
  diagnostic.source = 'org.gecko.ddsr.client.ts';
  diagnostic.message = 'already published — broker holds an identical registration (im1 match)';
  return diagnostic;
}

function synthOk(): Diagnostic {
  const diagnostic = DDSRFactory.eINSTANCE.createDiagnostic();
  diagnostic.severity = 'OK';
  diagnostic.code = 0;
  diagnostic.source = 'org.gecko.ddsr.client.ts';
  diagnostic.message = 'already withdrawn';
  return diagnostic;
}
