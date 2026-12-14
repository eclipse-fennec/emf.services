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


import type { EList } from '@emfts/core';
import type { Property, ServiceImplementation } from '@ddsr/model';
import { propertyOf, props } from '../properties.js';
import { toArray } from '../internal/emf-util.js';
import { newRuntimeId } from '../internal/client-origin.js';

/**
 * The property a provider stamps on an implementation it also serves in
 * this runtime (#340, #341). The same name as on the Java side: the key is
 * random per publication, so only the runtime that stamped it can find an
 * endpoint under it.
 */
export const LOCAL_PROPERTY = 'fennec.local';

/** A service this runtime serves, under the key its implementation carries. */
export interface LocalEndpoint {
  readonly key: string;
  /** The object whose methods are the contract's operations — what `restDispatcher` is given. */
  readonly service: object;
}

/**
 * The endpoints this runtime serves, by key. Providers add to it when they
 * publish with `serves`, the consumer's locators ask it before any flavor
 * plugin.
 */
export class LocalEndpoints {
  private readonly endpoints = new Map<string, LocalEndpoint>();

  add(endpoint: LocalEndpoint): void {
    this.endpoints.set(endpoint.key, endpoint);
  }

  /** Removes the endpoint, if it is still the one held under its key. */
  remove(endpoint: LocalEndpoint): void {
    if (this.endpoints.get(endpoint.key) === endpoint) {
      this.endpoints.delete(endpoint.key);
    }
  }

  get(key: string | undefined): LocalEndpoint | undefined {
    return key ? this.endpoints.get(key) : undefined;
  }

  keys(): string[] {
    return [...this.endpoints.keys()];
  }
}

const SHARED = Symbol.for('org.eclipse.fennec.services.local.endpoints');

/**
 * The endpoints of this JavaScript realm. Kept on `globalThis` under a
 * registered symbol rather than in a module variable, so two copies of this
 * package in one process — two TSM modules that each bundle it — still
 * share them, the way every bundle of an OSGi framework shares its service
 * registry.
 */
export function sharedLocalEndpoints(): LocalEndpoints {
  const holder = globalThis as { [SHARED]?: LocalEndpoints };
  holder[SHARED] ??= new LocalEndpoints();
  return holder[SHARED];
}

/** A fresh key for one publication. */
export function newLocalKey(): string {
  return newRuntimeId();
}

/** Puts the key on the implementation, replacing one it already carries. */
export function stampLocal(implementation: ServiceImplementation, key: string): void {
  const properties = implementation.properties as unknown as EList<Property>;
  const stamp = props.string(LOCAL_PROPERTY, key);
  const at = toArray<Property>(properties).findIndex(p => p.name === LOCAL_PROPERTY);
  if (at >= 0) {
    properties.set(at, stamp);
  } else {
    properties.push(stamp);
  }
}

/** The key an implementation carries, if it carries one. */
export function localKeyOf(implementation: ServiceImplementation | undefined): string | undefined {
  const value = implementation ? propertyOf(implementation, LOCAL_PROPERTY) : undefined;
  return typeof value === 'string' && value !== '' ? value : undefined;
}
