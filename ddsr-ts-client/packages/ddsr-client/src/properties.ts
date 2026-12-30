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
  BoolProperty,
  DoubleProperty,
  FloatProperty,
  IntProperty,
  LongProperty,
  Property,
  ShortProperty,
  StringListProperty,
  StringProperty,
} from '@ddsr/model';
import { DDSRFactory } from '@ddsr/model';
import { exactInteger, literalOf } from './invocation/values.js';
import { eClassName, toArray } from './internal/emf-util.js';

const factory = DDSRFactory.eINSTANCE;

/**
 * Typed helpers around the DDSR property hierarchy (the model's
 * cross-language replacement for OSGi's Map<String, Object> service
 * properties). Values read from the wire are coerced along the
 * property's TYPE, not along what the XMI reader happened to produce —
 * the emf.ts reader currently yields all attribute values as strings.
 */
export type PropertyValue = string | number | boolean | string[];

/** The broker-computed service-description fingerprint (D6/FR-P6). */
export const FINGERPRINT_PROPERTY = 'ddsr.fingerprint';

/**
 * The subject of the account that registered a service, as the broker
 * verified it; absent when it verified nobody. An account is subject and
 * issuer together. Read both from the reference: the implementation that
 * travels with it is the provider's own document. The twin of Java's
 * BrokerProperties.
 */
export const PRINCIPAL_SUBJECT_PROPERTY = 'ddsr.principal.subject';

/** Who vouches for that subject; absent when the credential names no issuer. */
export const PRINCIPAL_ISSUER_PROPERTY = 'ddsr.principal.issuer';

/**
 * The value of a property along its type.
 *
 * @throws DdsrClientError for a whole number a JavaScript number cannot
 *   hold exactly (beyond 2^53 - 1), rather than a rounded one
 */
export function propertyValue(property: Property): PropertyValue | undefined {
  const raw = (property as { value?: unknown }).value;
  switch (eClassName(property)) {
    case 'StringProperty':
      return raw === undefined || raw === null ? undefined : String(raw);
    case 'IntProperty':
    case 'ShortProperty':
    case 'LongProperty':
      return raw === undefined || raw === null || raw === '' ? 0 : exactInteger(raw, 'long');
    case 'DoubleProperty':
    case 'FloatProperty':
      return raw === undefined || raw === null || raw === '' ? 0 : Number(raw);
    case 'BoolProperty':
      return raw === true || raw === 'true';
    case 'StringListProperty':
      // An empty list is a value ("no entries"), distinct from a
      // missing property — same semantics as OSGi String[] properties.
      // The reader hands the entries over already separated: emf.ts
      // splits the space-separated attribute form itself and falls
      // back to <value> elements for entries the attribute form
      // cannot represent — the same distinction Java EMF makes in
      // XMLSaveImpl.saveDataTypeMany(). Splitting again here would
      // tear a legitimate 'a b' entry apart.
      return toArray<unknown>((property as StringListProperty).value).map(v => String(v));
    default:
      return raw === undefined || raw === null ? undefined : String(raw);
  }
}

/** All properties of a holder (reference, implementation, …) as a Map. */
export function propertiesOf(holder: { properties?: unknown }): Map<string, PropertyValue> {
  const result = new Map<string, PropertyValue>();
  for (const property of toArray<Property>(holder.properties)) {
    const name = property.name;
    if (!name) continue;
    let value: PropertyValue | undefined;
    try {
      value = propertyValue(property);
    } catch {
      // A whole number a JavaScript number cannot hold: its text, which
      // is exact. One such property must not hide the others.
      value = String((property as { value?: unknown }).value);
    }
    if (value !== undefined) result.set(name, value);
  }
  return result;
}

/** One property value by name, or undefined. */
export function propertyOf(holder: { properties?: unknown }, name: string): PropertyValue | undefined {
  for (const property of toArray<Property>(holder.properties)) {
    if (property.name === name) return propertyValue(property);
  }
  return undefined;
}

/** Builders for all eight property types. */
export const props = {
  string(name: string, value: string): StringProperty {
    const p = factory.createStringProperty();
    p.name = name;
    p.value = value;
    return p;
  },
  int(name: string, value: number): IntProperty {
    const p = factory.createIntProperty();
    p.name = name;
    p.value = value;
    return p;
  },
  /** A 64-bit number; a `bigint` where a number does not hold it exactly. */
  long(name: string, value: number | bigint): LongProperty {
    const p = factory.createLongProperty();
    p.name = name;
    // The generated model says number; the writer takes a bigint as well.
    const exact = BigInt(literalOf(value, 'long'));
    p.value = (Number.isSafeInteger(Number(exact)) ? Number(exact) : exact) as number;
    return p;
  },
  double(name: string, value: number): DoubleProperty {
    const p = factory.createDoubleProperty();
    p.name = name;
    p.value = value;
    return p;
  },
  float(name: string, value: number): FloatProperty {
    const p = factory.createFloatProperty();
    p.name = name;
    p.value = value;
    return p;
  },
  short(name: string, value: number): ShortProperty {
    const p = factory.createShortProperty();
    p.name = name;
    p.value = value;
    return p;
  },
  bool(name: string, value: boolean): BoolProperty {
    const p = factory.createBoolProperty();
    p.name = name;
    p.value = value;
    return p;
  },
  stringList(name: string, values: string[]): StringListProperty {
    const p = factory.createStringListProperty();
    p.name = name;
    // Entries may carry whitespace and may be empty: the writer picks
    // the <value>-element form whenever the compact attribute form
    // would not read back identically.
    for (const value of values) {
      p.value.push(value);
    }
    return p;
  },
};
