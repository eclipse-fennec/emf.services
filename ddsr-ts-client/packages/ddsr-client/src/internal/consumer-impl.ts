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
  ServiceImplementation,
  ServiceInterface,
  ServiceReference,
  ServiceProvider,
  ServiceFlavor,
  LocalServiceRegistry,
  ServiceEvent,
} from '@ddsr/model';
import type { DdsrConsumer } from '../api/ddsr-consumer.js';
import type { ServiceLocator } from '../api/service-locator.js';
import type { FlavorPlugin } from '../api/flavor-plugin.js';
import type { LocalCalls } from '../local/local-calls.js';
import type { DdsrServiceListener } from '../api/service-listener.js';
import { ServiceLocatorImpl } from '../proxy/service-locator-impl.js';
import type { LocatorTracking, ResolvedRegistration } from '../proxy/service-locator-impl.js';
import { serviceProxy } from '../proxy/service-proxy.js';
import { ServiceListenerRegistry } from './service-listener-registry.js';
import type { BrokerHttp } from './broker-http.js';
import { fingerprint as contractFingerprint } from '../fingerprint/service-description-fingerprint.js';
import { ensureModels } from '../models/payload-models.js';
import { eClassName, toArray } from './emf-util.js';
import { implementationFingerprint } from '../fingerprint/service-implementation-fingerprint.js';
import { propertyOf } from '../properties.js';

/**
 * DdsrConsumer implementation. Lookups go directly against the broker
 * REST API (BrokerHttp); invocation of found services goes through the
 * FlavorPlugin pipeline. Listener registration and the snapshot-on-
 * reconnect refresh mirror the Java client's ConsumerImpl:
 * find() stays pull-through (no local cache); only the reference-id →
 * interface-names map is retained for event routing.
 */
export class DdsrConsumerImpl implements DdsrConsumer {
  private readonly broker: BrokerHttp;
  private readonly flavorPlugins: FlavorPlugin[];
  private readonly supportedFlavors: string[];
  private readonly consumerId: string | undefined;
  readonly listeners: ServiceListenerRegistry;
  /** UPDATE_POLICY.md §3: rebind to the successor on UPGRADE_AVAILABLE instead of waiting for the retire. */
  private readonly greedyRebind: boolean;
  /** Calls to services this runtime serves itself (#341); none when switched off. */
  private readonly local: LocalCalls | undefined;
  /** Tracked locators by the reference id they are bound to (#57). */
  private readonly trackedByReference = new Map<string, Set<WeakRef<ServiceLocatorImpl>>>();
  /** The one weak reference of each tracked locator, and where it is filed. */
  private readonly filed = new WeakMap<ServiceLocatorImpl, Filed>();
  /** A locator nobody holds any more needs no events; its entry goes with it. */
  private readonly dropped = new FinalizationRegistry<Filed>(filed => this.unfile(filed));
  /** Lookups under way, and the references that ended while they were. */
  private lookups = 0;
  private readonly endedMeanwhile = new Set<string>();
  /** What was already said about payload models, so that it is said once. */
  private readonly saidOfModels = new Set<string>();
  /** Interfaces for which the internal tracking listener is registered. */
  private readonly trackedInterfaces = new Set<string>();
  private readonly trackingListener: DdsrServiceListener = (event) => this.onTrackedEvent(event);

  constructor(
    broker: BrokerHttp,
    flavorPlugins: FlavorPlugin[],
    supportedFlavors: string[],
    listeners: ServiceListenerRegistry,
    consumerId?: string,
    greedyRebind = false,
    local?: LocalCalls
  ) {
    this.broker = broker;
    this.flavorPlugins = flavorPlugins;
    this.supportedFlavors = supportedFlavors;
    this.listeners = listeners;
    this.consumerId = consumerId;
    this.greedyRebind = greedyRebind;
    this.local = local;
  }

  /**
   * @param fingerprint contract addressing (ACQUISITION.md §11.2): when
   *   set, the broker only returns implementations whose catalog
   *   contract hashes to exactly this sd1 value — compatibility by
   *   identity, no range semantics.
   */
  async find(interfaceName: string, filter?: string, fingerprint?: string): Promise<ServiceLocator[]> {
    const flavors = this.supportedFlavors.length > 0 ? this.supportedFlavors.join(',') : undefined;
    const locators = await this.lookup(interfaceName, filter, flavors, fingerprint);
    for (const locator of locators) this.track(locator);
    await this.fetchModels(locators);
    return locators;
  }

  /** Every locator this consumer tracks, for the runtime snapshot (#167). */
  tracked(): ServiceLocatorImpl[] {
    const all: ServiceLocatorImpl[] = [];
    for (const set of this.trackedByReference.values()) all.push(...held(set));
    return all;
  }

  /** How this consumer names itself to the broker, when it does. */
  identity(): string | undefined {
    return this.consumerId;
  }

  /** The transports this consumer told the broker it speaks. */
  flavorsSpoken(): string[] {
    return [...this.supportedFlavors];
  }

  // ------------------------------------------------------------------
  // Locator tracking (#57): locators follow their service
  // ------------------------------------------------------------------

  /**
   * Raw resolution for a rebinding locator — the same lookup as find(),
   * no new locators. The fingerprint the locator was found with stays the
   * condition: a rebind must not land on a different contract of the same
   * name (#271).
   */
  private async resolve(
    interfaceName: string, filter: string | undefined, fingerprint?: string
  ): Promise<ResolvedRegistration[]> {
    const flavors = this.supportedFlavors.length > 0 ? this.supportedFlavors.join(',') : undefined;
    return (await this.lookup(interfaceName, filter, flavors, fingerprint)).map(l => ({
      reference: l.reference,
      implementation: l.implementation,
      serviceInterface: l.serviceInterface,
      flavors: l.flavors(),
    }));
  }

  private track(locator: ServiceLocatorImpl): void {
    this.rekey(locator);
    const interfaceName = locator.interfaceName;
    // Interest in the interface keeps the event stream open and puts the
    // interface into the reconnect snapshot: one internal listener per interface.
    if (interfaceName && !this.trackedInterfaces.has(interfaceName)) {
      this.trackedInterfaces.add(interfaceName);
      this.listeners.add(interfaceName, undefined, this.trackingListener);
    }
  }

  /**
   * One lookup. A reference that ended while it was under way is left out:
   * its event may overtake the answer, and nothing would say again that it
   * is gone.
   */
  private async lookup(
    interfaceName: string, filter: string | undefined, flavors: string | undefined, fingerprint: string | undefined
  ): Promise<ServiceLocatorImpl[]> {
    this.lookups++;
    try {
      const roots = await this.broker.getReferences(interfaceName, filter, flavors, this.consumerId, fingerprint);
      return this.parseLocators(roots, interfaceName, filter, fingerprint);
    } finally {
      this.lookups--;
      if (this.lookups === 0) this.endedMeanwhile.clear();
    }
  }

  /**
   * The payload models the contracts pin, fetched before anybody calls:
   * without the package a payload of it cannot be read (#256). One that
   * cannot be had is said once, and does not stand in the way of the
   * operations that do not need it - as in Java.
   */
  private async fetchModels(
    found: { serviceInterface: ServiceInterface; reference: ServiceReference }[]
  ): Promise<void> {
    for (const { serviceInterface: contract, reference } of found) {
      try {
        await ensureModels(contract, this.broker, reference.id ?? undefined);
      } catch (error) {
        const said = `${contract.name}: ${String((error as Error)?.message ?? error)}`;
        if (this.saidOfModels.has(said)) continue;
        this.saidOfModels.add(said);
        console.warn(`[ddsr] ${said}`);
      }
    }
  }

  private rekey(locator: ServiceLocatorImpl): void {
    let filed = this.filed.get(locator);
    if (!filed) {
      filed = { ref: new WeakRef(locator), under: undefined };
      this.filed.set(locator, filed);
      this.dropped.register(locator, filed);
    }
    this.unfile(filed);
    const id = locator.reference.id;
    if (!id) return;
    let set = this.trackedByReference.get(id);
    if (!set) {
      set = new Set();
      this.trackedByReference.set(id, set);
    }
    set.add(filed.ref);
    filed.under = id;
  }

  private unfile(filed: Filed): void {
    if (!filed.under) return;
    const set = this.trackedByReference.get(filed.under);
    set?.delete(filed.ref);
    if (set?.size === 0) this.trackedByReference.delete(filed.under);
    filed.under = undefined;
  }

  private onTrackedEvent(event: ServiceEvent): void {
    const id = event.reference?.id;
    if (!id) return;
    if (this.lookups > 0 && (event.type === 'UNREGISTERING' || event.type === 'RETIRED')) {
      this.endedMeanwhile.add(id);
    }
    for (const locator of held(this.trackedByReference.get(id) ?? [])) {
      locator.onEvent(event, this.greedyRebind);
    }
  }

  /** Test hook: number of locators currently tracked. */
  trackedLocatorCount(): number {
    return this.tracked().length;
  }

  async findOne(interfaceName: string, filter?: string, fingerprint?: string): Promise<ServiceLocator | undefined> {
    const locators = await this.find(interfaceName, filter, fingerprint);
    return locators[0];
  }

  /**
   * A flavor plugin arrived after the client was built — from a module
   * that loaded later, or a registry that discovered it.
   *
   * The plugin list is read on every find() rather than frozen at
   * construction, so a late arrival takes effect at once; what has to
   * come with it is `supportedFlavors`, which goes to the broker as the
   * filter deciding which implementations are worth returning. Left
   * behind, the broker would keep answering against the old set and the
   * new transport would never see a service to talk to.
   *
   * The mirror of ProviderImpl's late transport binding, and named after
   * it: the arrival of a capability has to be acted on, because a
   * consumer may already be waiting on it.
   */
  flavorAvailable(plugin: FlavorPlugin): void {
    if (this.flavorPlugins.includes(plugin)) return;
    this.flavorPlugins.push(plugin);
    if (plugin.flavorKind && !this.supportedFlavors.includes(plugin.flavorKind)) {
      this.supportedFlavors.push(plugin.flavorKind);
    }
  }

  /**
   * The plugin is gone — its module was unloaded, or its registration
   * withdrawn. Its kind stops being offered to the broker unless another
   * plugin still handles it.
   */
  flavorUnavailable(plugin: FlavorPlugin): void {
    const at = this.flavorPlugins.indexOf(plugin);
    if (at < 0) return;
    this.flavorPlugins.splice(at, 1);

    const stillHandled = this.flavorPlugins.some(p => p.flavorKind === plugin.flavorKind);
    if (!stillHandled) {
      const kindAt = this.supportedFlavors.indexOf(plugin.flavorKind);
      if (kindAt >= 0) this.supportedFlavors.splice(kindAt, 1);
    }
  }

  addServiceListener(
    interfaceName: string,
    filter: string | undefined,
    listener: DdsrServiceListener
  ): () => void {
    return this.listeners.add(interfaceName, filter, listener);
  }

  release(referenceId: string): void {
    this.listeners.forgetReference(referenceId);
  }

  removeServiceListener(listener: DdsrServiceListener): void {
    this.listeners.remove(listener);
  }

  /**
   * FR-Sync-Reconnect: reads every subscribed interface again and tells
   * the listeners what they missed — the twin of the Java client.
   *
   * The broker replays nothing, so a listener waiting for an
   * implementation would never hear one that arrived while the stream was
   * down. The snapshot is compared with what this consumer knew, and the
   * difference is delivered as events: REGISTERED for a reference that is
   * new, UNREGISTERING with reason RESYNCED for one no longer listed
   * (#271). Resolving creates no locators — nobody holds them. A failing
   * lookup is logged per interface and does not stop the others.
   */
  async refreshFromSnapshot(): Promise<void> {
    for (const interfaceName of this.listeners.subscribedInterfaces()) {
      const known = new Set(this.listeners.referencesFor(interfaceName));
      let current: ResolvedRegistration[];
      try {
        current = await this.resolve(interfaceName, undefined);
      } catch (error) {
        console.error(`[ddsr] snapshot refresh for '${interfaceName}' failed: ${String(error)}`);
        continue;
      }
      const listed = new Set<string>();
      for (const registration of current) {
        const id = registration.reference.id;
        if (!id) continue;
        listed.add(id);
        if (!known.has(id) || this.listeners.isUntold(id)) {
          this.listeners.onEvent(missedEvent('REGISTERED', registration.reference));
        }
      }
      for (const id of known) {
        if (!listed.has(id)) {
          this.listeners.onEvent(missedEvent('UNREGISTERING', { id } as ServiceReference, 'RESYNCED'));
        }
      }
    }
  }

  async getService<T>(interfaceName: string, filter?: string): Promise<T | undefined> {
    const locator = await this.findOne(interfaceName, filter);
    if (!locator) return undefined;
    return serviceProxy<T>(locator);
  }

  /**
   * Parse the broker's multi-root lookup response (LookupResource
   * shape: one LocalServiceRegistry envelope named "lookup-result"
   * containing references + providers→implementations, plus the
   * referenced ServiceInterfaces as sibling roots).
   */
  private parseLocators(
    roots: unknown[], queriedInterface: string, filter?: string, fingerprint?: string
  ): ServiceLocatorImpl[] {
    const locators: ServiceLocatorImpl[] = [];
    const tracking: LocatorTracking = {
      interfaceName: queriedInterface,
      filter,
      resolve: async (i, f) => {
        const found = await this.resolve(i, f, fingerprint);
        await this.fetchModels(found);
        return found;
      },
      onRebound: locator => this.rekey(locator),
    };
    const interfacesByName = new Map<string, ServiceInterface>();
    for (const root of roots) {
      if (eClassName(root) === 'ServiceInterface') {
        const si = root as ServiceInterface;
        if (si.name) interfacesByName.set(si.name, si);
      }
    }
    const locatorFor = (reference: ServiceReference, impl: ServiceImplementation): ServiceLocatorImpl | undefined => {
      if (reference.id && this.endedMeanwhile.has(reference.id)) return undefined;
      const contracts = toArray<ServiceInterface>(impl.serviceInterfaces).filter(si => !!si?.name);
      const interfaceNames = contracts.map(si => si.name!);
      // The contract asked for: an implementation can offer several, and
      // several versions of one.
      const asked = contracts.filter(si => si.name === queriedInterface);
      let serviceInterface: ServiceInterface | undefined = (asked.length > 1 && fingerprint
        ? asked.find(si => contractFingerprint(si) === fingerprint) : undefined) ?? asked[0] ?? contracts[0];
      if (serviceInterface && toArray(serviceInterface.operations).length === 0) {
        serviceInterface = interfacesByName.get(serviceInterface.name!) ?? serviceInterface;
      }
      serviceInterface ??= interfacesByName.get(queriedInterface) ?? interfacesByName.values().next().value;
      if (!serviceInterface) return undefined;
      if (interfaceNames.length === 0 && serviceInterface.name) interfaceNames.push(serviceInterface.name);
      this.listeners.noteReference(reference.id, interfaceNames);
      return new ServiceLocatorImpl(
        reference, impl, serviceInterface, toArray<ServiceFlavor>(impl.flavors), this.flavorPlugins, tracking, this.local);
    };
    for (const root of roots) {
      if (eClassName(root) !== 'LocalServiceRegistry') continue;
      const registry = root as LocalServiceRegistry;
      const providers = toArray<ServiceProvider>(registry.providers);
      const covered = new Set<ServiceImplementation>();
      // One locator per reference. The model has no reference→implementation
      // pointer; a provider with several (hit) implementations — two
      // versions under one provider name — is disambiguated by the im1
      // decoration the broker put on the reference.
      for (const reference of toArray<ServiceReference>(registry.references)) {
        const provider = reference.provider as ServiceProvider | undefined;
        const candidates = toArray<ServiceImplementation>(provider?.implementations);
        if (candidates.length === 0) continue;
        const im1 = propertyOf(reference, 'ddsr.impl.fingerprint');
        const impl = candidates.length === 1
          ? candidates[0]
          : (candidates.find(c => implementationFingerprint(c) === im1) ?? candidates[0]);
        covered.add(impl);
        const locator = locatorFor(reference, impl);
        if (locator) locators.push(locator);
      }
      // Legacy envelopes without any reference: one stub locator per
      // implementation. With references present, an implementation nobody
      // references is not a hit (the broker prunes those since #58).
      if (toArray<ServiceReference>(registry.references).length === 0) {
        for (const provider of providers) {
          for (const impl of toArray<ServiceImplementation>(provider.implementations)) {
            if (covered.has(impl)) continue;
            const locator = locatorFor(stubReference(impl), impl);
            if (locator) locators.push(locator);
          }
        }
      }
    }
    return locators;
  }
}

/** Where the consumer files a locator: weakly, under the reference it is bound to. */
interface Filed {
  ref: WeakRef<ServiceLocatorImpl>;
  under: string | undefined;
}

/** The locators somebody still holds. */
function held(refs: Iterable<WeakRef<ServiceLocatorImpl>>): ServiceLocatorImpl[] {
  const locators: ServiceLocatorImpl[] = [];
  for (const ref of refs) {
    const locator = ref.deref();
    if (locator) locators.push(locator);
  }
  return locators;
}

function missedEvent(type: 'REGISTERED' | 'UNREGISTERING', reference: ServiceReference, reasonCode?: string): ServiceEvent {
  return { type, reference, timestamp: new Date(), reasonCode } as unknown as ServiceEvent;
}

function stubReference(impl: ServiceImplementation): ServiceReference {
  return { id: `lookup:${impl.name}` } as ServiceReference;
}
