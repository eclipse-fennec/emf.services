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

import { createHash } from 'node:crypto';
import type {
  ModelReference, Parameter, Property, ServiceException, ServiceInterface, ServiceOperation, ValueListProperty,
} from '@ddsr/model';
import { eClassName, toArray } from '../internal/emf-util.js';

/**
 * Content-based fingerprint of a ServiceInterface — scheme tag "sd1".
 * The TS mirror of org.gecko.ddsr.fingerprint.ServiceDescriptionFingerprint;
 * the canonical grammar is FROZEN with the tag and documented there. The
 * cross-language golden test pins both implementations to the same
 * fixture files (itest/fixtures/fingerprint) — any divergence between
 * the two implementations is a bug in one of them, never a "dialect".
 *
 * One deliberate porting detail: the emf.ts XMI reader currently yields
 * attribute values as strings, so every numeric/boolean rendering here
 * coerces along the property/parameter TYPE before rendering — the
 * canonical form is computed over model semantics, not reader artifacts.
 *
 * Extension fields (issue #41) — Parameter.eType, lowerBound, upperBound
 * and the return slot that is now a Parameter of its own — are appended
 * to their line ONLY where they say something the old model could not:
 * an eType, or a multiplicity other than "exactly one" (for a
 * single-valued slot `optional` already carries the whole story, so the
 * bounds stay out of the line). A contract written before the model carried types and
 * multiplicity therefore keeps its sd1 value byte for byte, which is why
 * the tag stays "sd1". The return slot's NAME is never rendered: unlike a
 * parameter name it has no wire role (it is not an argument-map key), and
 * emitting it would move the fingerprint of every contract migrated from
 * the old returnType string.
 */
export const FINGERPRINT_SCHEME = 'sd1';

export function fingerprint(serviceInterface: ServiceInterface | undefined): string | undefined {
  if (!serviceInterface) return undefined;
  const hash = createHash('sha256')
    .update(canonicalForm(serviceInterface)!, 'utf8')
    .digest('hex');
  return `${FINGERPRINT_SCHEME}:${hash}`;
}

export function canonicalForm(serviceInterface: ServiceInterface | undefined): string | undefined {
  if (!serviceInterface) return undefined;
  const lines: string[] = [];

  const status = serviceInterface.status || 'ACTIVE';
  lines.push(`I|${esc(serviceInterface.name)}|version=${esc(serviceInterface.version)}|status=${status}`);
  const interfaceSecurity = (serviceInterface as unknown as Record<string, unknown>).security;
  if (interfaceSecurity) lines.push(`  ${securityLine(interfaceSecurity as Record<string, unknown>)}`);
  // The payload models the contract pins (#256), sorted by nsURI and only
  // where there are any - the twin of the Java rendering.
  const models = toArray<ModelReference>((serviceInterface as unknown as { models?: unknown }).models)
    .map(model => ({ name: model.nsURI ?? undefined, fingerprint: model.fingerprint ?? undefined }));
  for (const model of sortByName(models)) {
    lines.push(`  M|${esc(model.name)}|fingerprint=${esc(model.fingerprint)}`);
  }

  const exceptions = sortByName(toArray<ServiceException>(serviceInterface.exceptions));
  for (const ex of exceptions) {
    lines.push(`  X|${esc(ex.name)}|type=${esc(ex.type)}|version=${esc(ex.version)}`);
    for (const property of sortByName(toArray<Property>(ex.properties))) {
      lines.push(`    ${propertyLine(property)}`);
    }
  }

  for (const op of toArray<ServiceOperation>(serviceInterface.operations)) {
    const returnValue = op.returnValue;
    lines.push(
      `  O|${esc(op.name)}|returnType=${esc(returnValue?.type)}` +
      returnExtensions(returnValue)
    );
    const operationSecurity = (op as unknown as Record<string, unknown>).security;
    if (operationSecurity) lines.push(`    ${securityLine(operationSecurity as Record<string, unknown>)}`);
    for (const p of toArray<Parameter>(op.parameters)) {
      lines.push(
        `    p|${esc(p.name)}|type=${esc(p.type)}|index=${intText(p.index)}` +
        `|optional=${boolText(p.optional)}|defaultValue=${esc(p.defaultValue)}` +
        parameterExtensions(p)
      );
    }
    for (const ex of sortByName(toArray<ServiceException>(op.exceptions))) {
      lines.push(`    x|${esc(ex.name)}`);
    }
    // Metadata nothing enforces (#380), last in the block and only where
    // there is any - the twin of the Java rendering.
    for (const property of sortByName(toArray<Property>(op.properties))) {
      lines.push(`    ${propertyLine(property)}`);
    }
  }
  return lines.join('\n');
}

// --------------------------------------------------------------------

/**
 * `|eType=…|lower=…|upper=…` for a parameter — each field only where it
 * deviates from its default. Mirrors the Java side field for field.
 */
/**
 * The security requirement — the WHAT of security, part of the contract.
 * Renders only where one is declared (the extension rule of the scheme);
 * scopes are a set, so they sort. Java parity: securityLine.
 */
function securityLine(requirement: Record<string, unknown>): string {
  return `sec|authenticated=${boolText(requirement.authenticated)}|scopes=${sortedList(requirement.scopes)}`;
}

/** A list rendered as a set: sorted, `<count>:<e1,e2,…>`. Java parity: sortedList. */
export function sortedList(values: unknown): string {
  const elements = toArray<unknown>(values).map(e => String(e)).sort((a, b) => (a < b ? -1 : a > b ? 1 : 0));
  return listText(elements);
}

function parameterExtensions(p: Parameter): string {
  let out = '';
  const uri = eTypeUri(p.eType);
  if (uri) out += `|eType=${esc(uri)}`;
  out += boundFields(p, 'lower', 'upper');
  out += deliveryField(p, 'delivery', 'overflow');
  return out;
}

/** The same fields for the return slot, under `return…` names. */
function returnExtensions(returnValue: Parameter | undefined): string {
  if (!returnValue) return '';
  let out = '';
  const uri = eTypeUri(returnValue.eType);
  if (uri) out += `|returnEType=${esc(uri)}`;
  out += boundFields(returnValue, 'returnLower', 'returnUpper');
  if (boolText(returnValue.optional) === 'true') out += '|returnOptional=true';
  out += deliveryField(returnValue, 'returnDelivery', 'returnOverflow');
  return out;
}

/**
 * How a slot's value arrives, and ONLY where that changes what is
 * exchanged: a STREAM or a BROADCAST. A broadcast also renders its
 * overflow policy, always, as returnOverflow (#252). VALUE is the default and renders nothing, by the
 * extension rule. PROMISE renders nothing either, on purpose - it says
 * when one value comes and not what it is, so a contract read
 * synchronously and one read as a promise are the same contract. The
 * Java twin is ServiceDescriptionFingerprint.deliveryField.
 */
function deliveryField(slot: Parameter, name: string, overflowName: string): string {
  const delivery = String(slot.delivery ?? '');
  if (delivery === 'STREAM') return `|${name}=STREAM`;
  if (delivery === 'BROADCAST') {
    return `|${name}=BROADCAST|${overflowName}=${String(slot.overflow ?? 'FAIL')}`;
  }
  return '';
}

/**
 * `<nsURI>#//<Name>` for a referenced EClassifier — read from the PROXY
 * URI where the metamodel is not on hand, which is the normal case for a
 * broker holding a foreign provider's contract. Resolving is never
 * required, and a resolved classifier must render identically.
 */
function eTypeUri(eType: unknown): string | undefined {
  if (!eType) return undefined;
  const proxyURI = (eType as { eProxyURI?: () => { toString(): string } | null }).eProxyURI?.();
  if (proxyURI) return proxyURI.toString();
  type Pkg = { getNsURI?: () => string | undefined; getName?: () => string | undefined; getESuperPackage?: () => Pkg | null };
  const classifier = eType as {
    getEPackage?: () => Pkg | null;
    getName?: () => string | undefined;
  };
  const name = classifier.getName?.();
  if (!name) return undefined;
  // A class of a nested package is addressed from its root, as EMF does
  // (`<root nsURI>#//<sub>/<Name>`) - the form a proxy carries, too.
  let pkg = classifier.getEPackage?.() ?? null;
  const path: string[] = [];
  while (pkg?.getESuperPackage?.()) {
    path.unshift(pkg.getName?.() ?? '');
    pkg = pkg.getESuperPackage!();
  }
  const nsURI = pkg?.getNsURI?.();
  return nsURI ? `${nsURI}#//${[...path, name].join('/')}` : name;
}

/**
 * Both bounds, rendered as a pair and ONLY for a multi-valued slot.
 * Where upperBound is 1 the multiplicity is already fully stated by
 * `optional`, and rendering lowerBound as well would be a second, weaker
 * copy of it: the model default is 1, an XMI document that predates the
 * bounds yields nothing, and the two must not hash differently. So a
 * single-valued slot contributes nothing here, whatever it declares.
 */
function boundFields(slot: Parameter, lowerName: string, upperName: string): string {
  const upper = boundOf(slot.upperBound);
  if (upper === 1) return '';
  return `|${lowerName}=${boundOf(slot.lowerBound)}|${upperName}=${upper}`;
}

/** A bound as declared, falling back to the model default 1. */
function boundOf(raw: unknown): number {
  if (raw === undefined || raw === null || raw === '') return 1;
  const value = typeof raw === 'number' ? Math.trunc(raw) : Number.parseInt(String(raw).trim(), 10);
  return Number.isNaN(value) ? 1 : value;
}

// Shared with the im1 mirror (Java: package-private helpers).
export function sortByName<T extends { name?: string }>(items: T[]): T[] {
  // nulls first, then natural (code point) order — same as the Java
  // Comparator.nullsFirst(naturalOrder()) over Java Strings.
  return [...items].sort((a, b) => {
    const an = a.name;
    const bn = b.name;
    if (an == null && bn == null) return 0;
    if (an == null) return -1;
    if (bn == null) return 1;
    return an < bn ? -1 : an > bn ? 1 : 0;
  });
}

export function propertyLine(property: Property): string {
  const raw = (property as { value?: unknown }).value;
  let tag: string;
  let value: string;
  switch (eClassName(property)) {
    case 'StringProperty':
      tag = 'S';
      value = esc(raw == null ? undefined : String(raw));
      break;
    case 'IntProperty':
      tag = 'i';
      value = intText(raw);
      break;
    case 'LongProperty':
      tag = 'l';
      value = intText(raw);
      break;
    case 'DoubleProperty':
      tag = 'd';
      value = `bits:${doubleBits(raw)}`;
      break;
    case 'FloatProperty':
      tag = 'f';
      value = `bits:${floatBits(raw)}`;
      break;
    case 'ShortProperty':
      tag = 's';
      value = intText(raw);
      break;
    case 'BoolProperty':
      tag = 'b';
      value = boolText(raw);
      break;
    case 'StringListProperty': {
      tag = 'SL';
      value = listText(toArray<unknown>(raw).map(String));
      break;
    }
    case 'ValueListProperty': {
      tag = 'VL';
      const list = property as ValueListProperty;
      const eType = eTypeUri(list.eType);
      const nullAt = toArray<unknown>(list.nullAt).map(String);
      value = `${listText(toArray<unknown>(raw).map(String))}|type=${esc(list.type)}`
        + (eType ? `|eType=${esc(eType)}` : '')
        + (nullAt.length > 0 ? `|nullAt=${listText(nullAt)}` : '');
      break;
    }
    case 'EObjectProperty':
      // The class and not the content: there is no text for a model of
      // any kind that both languages would write the same.
      tag = 'O';
      value = esc(classUri(raw));
      break;
    case 'EObjectListProperty':
      tag = 'OL';
      value = listText(toArray<unknown>(raw).map(model => classUri(model) ?? ''));
      break;
    default:
      // Unknown subclass — conservative: visible, hash moves.
      tag = '?';
      value = esc(eClassName(property));
  }
  return `pr|${tag}|${esc(property.name)}|value=${value}`;
}

function classUri(model: unknown): string | undefined {
  return eTypeUri((model as { eClass?: () => unknown } | undefined)?.eClass?.());
}

/**
 * `<count>:<e1,e2,…>` in the order given. The comma stands between two
 * elements once there is text before it, so empty ones at the start have
 * none: `['', 'a']` is `2:a`. Java parity: list.
 */
export function listText(elements: string[]): string {
  let joined = '';
  for (const element of elements) {
    joined += (joined ? ',' : '') + escListElement(element);
  }
  return `${elements.length}:${joined}`;
}

/** Exact decimal text for int/long/short — BigInt keeps 64-bit longs exact. */
function intText(raw: unknown): string {
  if (raw === undefined || raw === null || raw === '') return '0';
  try {
    return BigInt(typeof raw === 'number' ? Math.trunc(raw) : String(raw).trim()).toString();
  } catch {
    return '0';
  }
}

function boolText(raw: unknown): string {
  return raw === true || raw === 'true' ? 'true' : 'false';
}

function doubleBits(raw: unknown): string {
  const view = new DataView(new ArrayBuffer(8));
  view.setFloat64(0, numberOf(raw) + 0); // -0 does not survive a document
  return view.getBigUint64(0).toString(16).padStart(16, '0');
}

function floatBits(raw: unknown): string {
  const view = new DataView(new ArrayBuffer(4));
  view.setFloat32(0, numberOf(raw) + 0);
  return view.getUint32(0).toString(16).padStart(8, '0');
}

function numberOf(raw: unknown): number {
  if (typeof raw === 'number') return raw;
  if (raw === undefined || raw === null || raw === '') return 0;
  const parsed = Number(raw);
  return Number.isNaN(parsed) ? 0 : parsed;
}

export function esc(raw: string | undefined | null): string {
  if (!raw) return '';
  let out = '';
  for (const c of raw) {
    switch (c) {
      case '\\': out += '\\\\'; break;
      case '|': out += '\\|'; break;
      case '\n': out += '\\n'; break;
      case '\r': out += '\\r'; break;
      default: out += c;
    }
  }
  return out;
}

export function escListElement(raw: string): string {
  return esc(raw).replaceAll(',', '\\,');
}
