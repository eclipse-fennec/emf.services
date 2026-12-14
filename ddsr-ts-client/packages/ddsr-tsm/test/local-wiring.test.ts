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
import { DefaultServiceRegistry } from '@eclipse-daanse/tsm';
import { DDSRFactory } from '@ddsr/model';
import { LocalEndpoints, localKeyOf } from '@ddsr/client';
import { bindLocalEndpoints, publishLocalEndpoint, serveLocally } from '../src/local-wiring';

function implementation() {
  return DDSRFactory.eINSTANCE.createServiceImplementation();
}

describe('local endpoints in a TSM registry (#341)', () => {
  it('a module serving locally stamps its implementation and the client calls it', () => {
    const registry = new DefaultServiceRegistry();
    const endpoints = new LocalEndpoints();
    bindLocalEndpoints(registry, endpoints);
    const served = implementation();
    const service = { charge: () => 1 };

    serveLocally(registry, served, service);

    const key = localKeyOf(served);
    expect(key).toBeDefined();
    expect(endpoints.get(key)?.service).toBe(service);
  });

  it('an endpoint registered before the binding is found as well', () => {
    const registry = new DefaultServiceRegistry();
    publishLocalEndpoint(registry, { key: 'early', service: {} });
    const endpoints = new LocalEndpoints();

    bindLocalEndpoints(registry, endpoints);

    expect(endpoints.keys()).toEqual(['early']);
  });

  it('two endpoints stand side by side', () => {
    const registry = new DefaultServiceRegistry();
    const endpoints = new LocalEndpoints();
    bindLocalEndpoints(registry, endpoints);

    serveLocally(registry, implementation(), {});
    serveLocally(registry, implementation(), {});

    expect(endpoints.keys()).toHaveLength(2);
  });

  it('the endpoint goes with its registration, and everything with the binding', () => {
    const registry = new DefaultServiceRegistry();
    const endpoints = new LocalEndpoints();
    const unbind = bindLocalEndpoints(registry, endpoints);
    const first = implementation();
    const registration = serveLocally(registry, first, {});
    serveLocally(registry, implementation(), {});

    registration.unregister();
    expect(endpoints.get(localKeyOf(first))).toBeUndefined();
    expect(endpoints.keys()).toHaveLength(1);

    unbind();
    expect(endpoints.keys()).toEqual([]);
  });
});
