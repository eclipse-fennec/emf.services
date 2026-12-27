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
 * A DDSR parameter type is a string in the catalog — the contract is
 * language-neutral, so it names types the way both sides can read them.
 * This turns one into TypeScript.
 *
 * Four cases. A name the binding maps is what the binding says it is —
 * its typeMappings are overrides for Parameter.type, and they are asked
 * first, as java-types.mtl asks them (#185). The primitives map as you
 * would expect. A name the services model defines (ServiceInterface,
 * Diagnostic, …) becomes an import from @ddsr/model, because that type
 * exists on this side already. Anything else is a type this generator
 * has never heard of, and it stays `unknown`: a guess would compile and
 * then be wrong at the one place it matters.
 */
const PRIMITIVES: Record<string, string> = {
  string: 'string', String: 'string',
  double: 'number', float: 'number', int: 'number', integer: 'number',
  long: 'number', short: 'number', byte: 'number', number: 'number',
  boolean: 'boolean', bool: 'boolean',
  void: 'void',
  any: 'unknown', object: 'unknown',
};

/** Types the services model owns; imported rather than redeclared. */
const MODEL_TYPES = new Set([
  'ServiceInterface', 'ServiceOperation', 'ServiceProvider', 'ServiceImplementation',
  'ServiceReference', 'ServiceRegistration', 'ServiceEvent', 'ServiceRegistry',
  'LocalServiceRegistry', 'RemoteServiceRegistry', 'Diagnostic', 'Parameter',
  'Property', 'ServiceException', 'ConsumerSession', 'ConsumerCapability',
  'ComponentDescription', 'ComponentConfiguration', 'ServiceFlavor',
]);

export interface MappedType {
  /** The TypeScript type as it appears in the signature. */
  text: string;
  /** The type name to import, if any. */
  modelImport?: string;
  /** The module it is imported from; @ddsr/model when not given. */
  module?: string;
}

export function mapType(
  ddsrType: string | undefined,
  typeMappings: ReadonlyArray<{ neutralType: string; target: string }> = [],
): MappedType {
  const raw = (ddsrType ?? '').trim();
  if (raw === '') return { text: 'unknown' };

  const mapping = typeMappings.find(entry => entry.neutralType === raw);
  if (mapping) return mappedTarget(mapping.target);

  // list<string>, List<Payment>, string[] — a many-valued parameter.
  const list = /^(?:list|List|array|Array)<(.+)>$/.exec(raw) ?? /^(.+)\[\]$/.exec(raw);
  if (list) {
    const element = mapType(list[1], typeMappings);
    return { text: `${element.text}[]`, modelImport: element.modelImport, module: element.module };
  }

  const primitive = PRIMITIVES[raw];
  if (primitive) return { text: primitive };

  // A fully qualified name names the same thing as its last segment:
  // org.eclipse.fennec.services.Diagnostic is our Diagnostic.
  const simple = raw.includes('.') ? raw.slice(raw.lastIndexOf('.') + 1) : raw;
  if (MODEL_TYPES.has(simple)) return { text: simple, modelImport: simple };

  return { text: 'unknown' };
}

/**
 * The target of a typeMapping, "qualified as the target language needs
 * it". In TypeScript that is a name and, where the name has to be
 * imported, the module in front of it: `@acme/money#Money` is `Money`
 * imported from `@acme/money`. A target without a module — `Date`,
 * `Uint8Array`, a type the package declares itself — is written as it
 * stands.
 */
function mappedTarget(target: string): MappedType {
  const hash = target.lastIndexOf('#');
  if (hash < 0) return { text: target };
  const name = target.slice(hash + 1);
  return { text: name, modelImport: name, module: target.slice(0, hash) };
}

const ECORE_NS_URI = 'http://www.eclipse.org/emf/2002/Ecore';
const SERVICES_NS_URI = 'http://eclipse.org/fennec/services/1.0';

/**
 * Ecore's data types, along the instance class java-types.mtl renders
 * them by. Those whose Java class has no faithful TypeScript counterpart
 * (BigDecimal, Date, Object) stay unknown, for the reason mapType gives.
 */
const ECORE_DATA_TYPES: Record<string, string> = {
  EString: 'string', EChar: 'string', ECharacterObject: 'string',
  EBoolean: 'boolean', EBooleanObject: 'boolean',
  EInt: 'number', EIntegerObject: 'number', ELong: 'number', ELongObject: 'number',
  EShort: 'number', EShortObject: 'number', EByte: 'number', EByteObject: 'number',
  EFloat: 'number', EFloatObject: 'number', EDouble: 'number', EDoubleObject: 'number',
};

/**
 * A slot's eType, given as the `<nsURI>#//<Name>` the fingerprint reads.
 * An Ecore data type maps along its instance class, a class of the
 * services model is imported from @ddsr/model, and a class of a metamodel
 * the binding maps is imported from the module it names - what
 * java-types.mtl does with the same packageMappings. Any other metamodel
 * is unknown: only its own code generator knows where its types live.
 */
export function mapEType(
  uri: string | undefined,
  packageMappings: ReadonlyArray<{ nsURI: string; target: string }> = [],
): MappedType {
  if (!uri) return { text: 'unknown' };
  const hash = uri.indexOf('#');
  const nsURI = hash < 0 ? '' : uri.slice(0, hash);
  const name = uri.slice(uri.lastIndexOf('/') + 1);
  if (nsURI === ECORE_NS_URI) return { text: ECORE_DATA_TYPES[name] ?? 'unknown' };
  if (nsURI === SERVICES_NS_URI && MODEL_TYPES.has(name)) return { text: name, modelImport: name };
  const mapped = packageMappings.find(mapping => mapping.nsURI === nsURI);
  // The name comes from the catalog and becomes part of an import.
  if (mapped && name === identifier(name, '')) return { text: name, modelImport: name, module: mapped.target };
  return { text: 'unknown' };
}

/** A name the catalog carries, as a TypeScript identifier. */
export function identifier(name: string | undefined, fallback: string): string {
  const cleaned = (name ?? '').replace(/[^A-Za-z0-9_$]/g, '_');
  if (cleaned === '' || /^[0-9]/.test(cleaned)) return fallback;
  return cleaned;
}
