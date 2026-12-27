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
  ServiceReference,
  ServiceImplementation,
  ServiceInterface,
  ServiceFlavor,
  RestFlavor,
  ServiceOperation,
} from '@ddsr/model';
import { FlavorKind } from '@ddsr/model';
import type { ServiceLocator } from '../api/service-locator.js';
import type { FlavorPlugin } from '../api/flavor-plugin.js';
import type { LocatorState, TrackedServiceLocator } from '../api/service-locator.js';
import { DdsrServiceUnavailableError, DdsrTransportError } from '../api/errors.js';
import type { ServiceEvent, ServiceProvider } from '@ddsr/model';
import { toArray } from '../internal/emf-util.js';
import { invokeOperation } from './invocation-handler.js';
import type { LocalCalls } from '../local/local-calls.js';

/**
 * Concrete ServiceLocator. Holds all the metadata needed for invocation
 * and delegates invoke() through the FlavorPlugin pipeline.
 */
/** One live registration as the consumer resolves it: reference plus its implementation and flavors. */
export interface ResolvedRegistration {
  reference: ServiceReference;
  implementation: ServiceImplementation;
  serviceInterface: ServiceInterface;
  flavors: ServiceFlavor[];
}

/** How a tracked locator gets back to the broker: the consumer that created it. */
export interface LocatorTracking {
  interfaceName: string;
  filter: string | undefined;
  resolve(interfaceName: string, filter: string | undefined): Promise<ResolvedRegistration[]>;
  /** Called after a rebind changed the bound reference id, so the tracker can re-key. */
  onRebound?(locator: ServiceLocatorImpl): void;
}

export class ServiceLocatorImpl implements TrackedServiceLocator {
  reference: ServiceReference;
  implementation: ServiceImplementation;
  serviceInterface: ServiceInterface;
  private _flavors: ServiceFlavor[];
  private readonly _plugins: FlavorPlugin[];
  private readonly tracking: LocatorTracking | undefined;
  private readonly local: LocalCalls | undefined;
  private _state: LocatorState = 'LIVE';

  constructor(
    reference: ServiceReference,
    implementation: ServiceImplementation,
    serviceInterface: ServiceInterface,
    flavors: ServiceFlavor[],
    plugins: FlavorPlugin[],
    tracking?: LocatorTracking,
    local?: LocalCalls
  ) {
    this.reference = reference;
    this.implementation = implementation;
    this.serviceInterface = serviceInterface;
    this._flavors = flavors;
    this._plugins = plugins;
    this.tracking = tracking;
    this.local = local;
  }

  get state(): LocatorState {
    return this._state;
  }

  get interfaceName(): string {
    return this.tracking?.interfaceName ?? this.serviceInterface.name ?? '';
  }

  get filter(): string | undefined {
    return this.tracking?.filter;
  }

  restFlavor(): RestFlavor | undefined {
    return this._flavors.find(f =>
      f.kind === FlavorKind.REST ||
      (f as any).eClass?.()?.getName?.() === 'RestFlavor'
    ) as RestFlavor | undefined;
  }

  flavors(): ServiceFlavor[] {
    return [...this._flavors];
  }

  /** Called by the consumer's tracker when an event names this locator's reference. */
  onEvent(event: ServiceEvent, greedy: boolean): void {
    switch (event.type) {
      case 'MODIFIED': {
        const fresh = selfContainedImplementation(event.reference);
        if (fresh && event.reference) {
          this.reference = event.reference;
          this.implementation = fresh;
          this._flavors = toArray<ServiceFlavor>(fresh.flavors);
          this._state = 'LIVE';
        } else {
          this._state = 'MODIFIED';
        }
        break;
      }
      case 'UNREGISTERING':
        this._state = event.reasonCode === 'COLDIFIED' ? 'STALE' : 'REBIND';
        break;
      case 'RETIRED':
        this._state = 'REBIND';
        break;
      case 'UPGRADE_AVAILABLE':
        if (greedy) this._state = 'REBIND';
        break;
      default:
        break;
    }
  }

  async rebind(excludeCurrent: boolean): Promise<boolean> {
    if (!this.tracking) return this._state === 'LIVE';
    const currentId = this.reference.id;
    const candidates = await this.tracking.resolve(this.tracking.interfaceName, this.tracking.filter);
    // Another call moved this locator while the lookup was under way.
    if (this.reference.id !== currentId) return this._state === 'LIVE';
    let chosen: ResolvedRegistration | undefined;
    if (!excludeCurrent && currentId) {
      chosen = candidates.find(c => c.reference.id === currentId);
    }
    chosen ??= candidates.find(c => !currentId || c.reference.id !== currentId);
    if (!chosen) return false;
    this.reference = chosen.reference;
    this.implementation = chosen.implementation;
    this.serviceInterface = chosen.serviceInterface;
    this._flavors = chosen.flavors;
    this._state = 'LIVE';
    if (currentId !== this.reference.id) {
      console.info(`[ddsr] ${this.tracking.interfaceName}: rebound ${currentId} -> ${this.reference.id}`);
      this.tracking.onRebound?.(this);
    }
    return true;
  }

  /**
   * Binds to another registration than the one a call just failed on.
   * Calls that failed on it together move once: the second finds the
   * locator elsewhere already and stays there. A lookup that fails leaves
   * everything as it is - the failure of the call is what matters.
   */
  private async leave(referenceId: string | undefined): Promise<boolean> {
    if (this.reference.id !== referenceId) return this._state === 'LIVE';
    try {
      return await this.rebind(true);
    } catch (error) {
      console.warn(`[ddsr] ${this.interfaceName}: no other registration could be looked up: ${String(error)}`);
      return false;
    }
  }

  private async ensureBound(): Promise<void> {
    if (this._state === 'LIVE' || !this.tracking) return;
    const was = this._state;
    if (!(await this.rebind(was === 'REBIND'))) {
      throw new DdsrServiceUnavailableError(this.interfaceName, this.reference.id, was === 'STALE');
    }
  }

  async invoke(operationName: string, params?: Record<string, unknown>): Promise<unknown> {
    await this.ensureBound();
    const used = this.reference.id;
    try {
      return await this.invokeBound(operationName, params ?? {});
    } catch (error) {
      // #59: the registered provider did not answer. Bind away from it in
      // any case, so the next call reaches another; make this one again
      // only when it cannot be carried out twice, and exactly once.
      if (!(error instanceof DdsrTransportError) || !this.tracking || !(await this.leave(used)) || !error.repeatable) {
        throw error;
      }
      return this.invokeBound(operationName, params ?? {});
    }
  }

  private invokeBound(operationName: string, params: Record<string, unknown>): Promise<unknown> {
    // #341: a service this runtime serves itself is called here, before
    // any flavor the implementation announces.
    const operation = toArray<ServiceOperation>(this.serviceInterface.operations).find(op => op.name === operationName);
    if (operation && this.local?.reaches(this.implementation, this._flavors, operation)) {
      return this.local.invoke(this.implementation, this._flavors, operation, params);
    }
    return invokeOperation(operationName, params, this.serviceInterface, this._flavors, this._plugins);
  }
}

function selfContainedImplementation(reference: ServiceReference | undefined): ServiceImplementation | undefined {
  const provider = reference?.provider as ServiceProvider | undefined;
  const implementations = toArray<ServiceImplementation>(provider?.implementations);
  return implementations.length === 1 ? implementations[0] : undefined;
}
