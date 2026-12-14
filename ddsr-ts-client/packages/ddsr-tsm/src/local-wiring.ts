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
  ObservableServiceRegistry, ServiceRegistration, ServiceRegistry, ServiceRegistryListener,
} from '@eclipse-daanse/tsm';
import type { ServiceImplementation } from '@ddsr/model';
import type { LocalEndpoint, LocalEndpoints } from '@ddsr/client';
import { LOCAL_PROPERTY, newLocalKey, sharedLocalEndpoints, stampLocal } from '@ddsr/client';
import { LocalEndpointService } from './contracts.js';

/**
 * Offer a service a module serves as a local endpoint in the registry
 * (#341). The implementation gets a fresh `fennec.local` key — publish it
 * after this call — and the endpoint lives exactly as long as the
 * registration: when the module goes, its calls go over the wire again,
 * or nowhere.
 */
export function serveLocally(
  registry: ServiceRegistry,
  implementation: ServiceImplementation,
  service: object,
  options: { providedBy?: string } = {}
): ServiceRegistration {
  const endpoint: LocalEndpoint = { key: newLocalKey(), service };
  stampLocal(implementation, endpoint.key);
  return publishLocalEndpoint(registry, endpoint, options);
}

/** Register an endpoint whose key is already stamped on its implementation. */
export function publishLocalEndpoint(
  registry: ServiceRegistry,
  endpoint: LocalEndpoint,
  options: { providedBy?: string } = {}
): ServiceRegistration {
  return registry.register(LocalEndpointService, endpoint, {
    providedBy: options.providedBy ?? `ddsr.local.${endpoint.key}`,
    properties: { [LOCAL_PROPERTY]: endpoint.key },
  });
}

/**
 * Keep a client's local endpoints in step with the registry: every
 * endpoint registered there is called in-process, and one whose
 * registration goes is not. By default the endpoints every client of this
 * realm shares. Returns what undoes the binding, including the endpoints
 * it added.
 */
export function bindLocalEndpoints(
  registry: ServiceRegistry,
  endpoints: LocalEndpoints = sharedLocalEndpoints()
): () => void {
  const added = new Set<LocalEndpoint>();
  // Reconciled against the registry on every event rather than read off
  // the event: when one of two endpoints goes, TSM reports an `updated`
  // for the one that stays and nothing for the one that left
  // (eclipse-daanse/org.eclipse.daanse.tsm#28).
  const reconcile = () => {
    const present = new Set(registry.getServices(LocalEndpointService).filter(endpoint => endpoint?.key));
    for (const endpoint of [...added]) {
      if (!present.has(endpoint)) {
        endpoints.remove(endpoint);
        added.delete(endpoint);
      }
    }
    for (const endpoint of present) {
      if (!added.has(endpoint)) {
        endpoints.add(endpoint);
        added.add(endpoint);
      }
    }
  };
  reconcile();

  const observable = registry as ServiceRegistry & Partial<ObservableServiceRegistry>;
  let listener: ServiceRegistryListener | undefined;
  if (typeof observable.addListener === 'function') {
    listener = {
      onServiceEvent: (event) => {
        if (event.serviceId === LocalEndpointService) reconcile();
      },
    };
    observable.addListener(listener, {});
  }
  return () => {
    if (listener) observable.removeListener?.(listener);
    for (const endpoint of added) endpoints.remove(endpoint);
    added.clear();
  };
}
