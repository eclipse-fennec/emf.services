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

import type { Parameter, RestOperationFlavor, RestParameterBinding, ServiceOperation } from '@ddsr/model';
import { ParameterBinding } from '@ddsr/model';
import { isEObject, toArray } from '@ddsr/client';

/**
 * Where an argument travels - the rules both ends of a REST call share,
 * so what the caller writes is what the provider reads. The twin of the
 * Java `RestPlacement`.
 */

/**
 * The parameter a binding refers to. It can arrive as an unresolved
 * proxy: the flavor travels in the lookup envelope while the contract
 * stays behind its catalog URL, so the reference is a cross-document one
 * and its fragment is positional (`…#//@operations.N/@parameters.M`).
 * Resolving it by position against the operation at hand keeps the
 * binding readable without fetching the contract.
 */
export function boundParameter(
  binding: RestParameterBinding, operation: ServiceOperation | undefined,
): Parameter | undefined {
  const parameters = toArray<Parameter>(operation?.parameters);
  const bound = binding.parameter as
    (Parameter & { eProxyURI?: () => { toString(): string } | null }) | undefined;
  if (bound?.name) return parameters.find(p => p.name === bound.name) ?? bound;
  const position = /@parameters\.(\d+)$/.exec(bound?.eProxyURI?.()?.toString() ?? '');
  return position ? parameters[Number(position[1])] : undefined;
}

/** The name an argument has on the wire. */
export function wireNameOf(binding: RestParameterBinding, name: string): string {
  return binding.wireName && binding.wireName.trim().length > 0 ? binding.wireName : name;
}

/** Whether a declared upper bound says more than one value. */
export function manyValued(slot: { upperBound?: unknown } | null | undefined): boolean {
  const raw = slot?.upperBound;
  if (raw === undefined || raw === null || raw === '') return false;
  const bound = Number(raw);
  return Number.isFinite(bound) && bound !== 1;
}

/**
 * Whether a slot is a byte array: many values of type `byte`. No bytes
 * and none at all are different there, which REST has to keep apart: one
 * empty value in the query, a document as the answer.
 */
export function isBytes(slot: Parameter | null | undefined): boolean {
  return manyValued(slot) && !slot?.eType && slot?.type?.toLowerCase() === 'byte';
}

/** Whether a slot is typed by a class, so its values are model objects; its type may be a proxy. */
function holdsModels(slot: Parameter | undefined): boolean {
  const eType: unknown = slot?.eType;
  return isEObject(eType) && eType.eClass()?.getName() === 'EClass';
}

function isBody(binding: RestParameterBinding): boolean {
  return binding.binding === undefined || binding.binding === null || binding.binding === ParameterBinding.BODY;
}

/**
 * The parameter that is the body though no binding says so: the only one
 * without a binding that takes a model, where no binding claims the body.
 */
export function unboundBodyParameter(
  opFlavor: RestOperationFlavor, operation: ServiceOperation | undefined,
): Parameter | undefined {
  const bindings = toArray<RestParameterBinding>(opFlavor.parameterBindings);
  if (bindings.some(isBody)) return undefined;
  const bound = bindings.map(binding => boundParameter(binding, operation)?.name);
  const models = toArray<Parameter>(operation?.parameters).filter(p => holdsModels(p) && !bound.includes(p.name));
  return models.length === 1 ? models[0] : undefined;
}

/**
 * Whether the body of this operation is a ServiceInvocation document, the
 * shape a call has over messaging: when the flavor binds more than one
 * parameter to BODY (#365), or one that holds several model objects.
 */
export function bodyIsAnInvocation(
  opFlavor: RestOperationFlavor, operation = opFlavor.operation as ServiceOperation | undefined,
): boolean {
  const inBody = toArray<RestParameterBinding>(opFlavor.parameterBindings).filter(isBody);
  if (inBody.length > 1) return true;
  const only = inBody.length === 1 ? boundParameter(inBody[0], operation) : unboundBodyParameter(opFlavor, operation);
  return manyValued(only) && holdsModels(only);
}
