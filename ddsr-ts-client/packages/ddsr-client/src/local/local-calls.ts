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


import { EcoreUtil } from '@emfts/core';
import type { EObject } from '@emfts/core';
import type { Parameter, ServiceFlavor, ServiceImplementation, ServiceOperation } from '@ddsr/model';
import { NO_TRACER, carrierOver, type CallTracer } from '@ddsr/telemetry';
import { DdsrClientError, DdsrServiceError, DdsrTransportError } from '../api/errors.js';
import { declaredRaisedBy } from '../declared-errors.js';
import { bearerScheme, demandsAuthentication } from '../internal/security-requirements.js';
import { checkCall } from '../internal/call-guard.js';
import type { TokenSupplier } from '../internal/bearer-token.js';
import type { JwtVerifier, VerifiedPrincipal } from '../internal/jwt-verifier.js';
import { toArray } from '../internal/emf-util.js';
import { isEObject } from '../xmi/result-document.js';
import { LocalEndpoints, localKeyOf, sharedLocalEndpoints, type LocalEndpoint } from './local-endpoints.js';

/** The flavor a local call names in its spans — never one a consumer announces to the broker. */
export const LOCAL_FLAVOR = 'LOCAL';

/**
 * Who this runtime is when it calls a guarded operation it serves itself:
 * the principal of its own token for the audience the provider's bearer
 * scheme names. Rejects when there is no token or it does not verify.
 */
export type CallerIdentity = (audience: string | undefined) => Promise<VerifiedPrincipal>;

/**
 * The identity of a runtime that holds a token supplier and a verifier —
 * the twin of the Java TokenCallerIdentity: the token it would show the
 * provider, checked by the verifier the provider would check it with.
 */
export function callerIdentity(tokens: TokenSupplier, verifier: JwtVerifier): CallerIdentity {
  return async (audience) => {
    if (!audience?.trim()) {
      throw new Error('the provider names no audience a token could be asked for');
    }
    // The token stays in this runtime, so the broker's own audience is no
    // exception here: a contract served beside the broker names it.
    return verifier.verify(await tokens(audience));
  };
}

export interface LocalCallsOptions {
  /** The endpoints to call; by default the ones of this realm (`sharedLocalEndpoints`). */
  endpoints?: LocalEndpoints;
  /** Who this runtime is; without one a guarded operation goes over the wire. */
  identity?: CallerIdentity;
  tracer?: CallTracer;
}

/**
 * Calls a service this runtime serves itself, without leaving the process
 * (#341, the twin of the Java LocalServiceInvoker of #340). What a
 * transport would do on the way stays: the caller's roles are checked, the
 * call is traced as a calling and a serving span sharing one context,
 * model objects are copied in and out, a declared error arrives as
 * DdsrServiceError, and an endpoint that vanished is a transport failure,
 * so the locator rebinds.
 */
export class LocalCalls {
  readonly endpoints: LocalEndpoints;
  private readonly identity: CallerIdentity | undefined;
  private readonly tracer: CallTracer;

  constructor(options: LocalCallsOptions = {}) {
    this.endpoints = options.endpoints ?? sharedLocalEndpoints();
    this.identity = options.identity;
    this.tracer = options.tracer ?? NO_TRACER;
  }

  /**
   * Whether the operation is called here: the implementation's key is
   * served in this runtime, and for a guarded operation the
   * implementation names a bearer scheme and this runtime has an identity
   * to show — without them the call goes over the wire as before.
   */
  reaches(implementation: ServiceImplementation, flavors: ServiceFlavor[], operation: ServiceOperation): boolean {
    if (!this.endpoints.get(localKeyOf(implementation))) {
      return false;
    }
    return !demandsAuthentication(operation) || (!!this.identity && flavors.some(flavor => bearerScheme(flavor)));
  }

  async invoke(
    implementation: ServiceImplementation,
    flavors: ServiceFlavor[],
    operation: ServiceOperation,
    params: Record<string, unknown>,
  ): Promise<unknown> {
    const name = spanNameOf(operation);
    const context: Record<string, string> = {};
    const calling = this.tracer.calling(name, carrierOver(context))
      .attribute('rpc.system', 'fennec.services')
      .attribute('rpc.method', operation.name ?? undefined)
      .attribute('fennec.flavor', LOCAL_FLAVOR);
    try {
      const endpoint = this.endpoints.get(localKeyOf(implementation));
      if (!endpoint) {
        throw new DdsrTransportError(`${name} is no longer served in this runtime`, undefined, { repeatable: true });
      }
      if (demandsAuthentication(operation)) {
        await this.authorize(operation, flavors);
      }
      const serving = this.tracer.serving(name, carrierOver(context))
        .attribute('rpc.system', 'fennec.services')
        .attribute('rpc.method', operation.name ?? undefined)
        .attribute('fennec.flavor', LOCAL_FLAVOR);
      try {
        return await dispatch(endpoint, operation, params);
      } catch (failure) {
        serving.failed(failure);
        throw failure;
      } finally {
        serving.end();
      }
    } catch (failure) {
      calling.failed(failure);
      throw failure;
    } finally {
      calling.end();
    }
  }

  /** What a provider's dispatcher answers with 401 or 403, said before the service is asked. */
  private async authorize(operation: ServiceOperation, flavors: ServiceFlavor[]): Promise<void> {
    const scheme = flavors.map(flavor => bearerScheme(flavor)).find(found => found);
    let principal: VerifiedPrincipal;
    try {
      principal = await this.identity!(toArray<string>(scheme?.audiences)[0]);
    } catch (rejected) {
      throw new DdsrClientError(`401 ${operation.name}: this runtime has no identity the provider accepts`
        + ` (${String((rejected as Error)?.message ?? rejected)})`);
    }
    // The decision the provider's dispatcher would make (#346).
    const refused = checkCall(operation, principal.scopes);
    if (refused) {
      throw new DdsrClientError(`${refused.status} ${refused.reason}`);
    }
  }
}

async function dispatch(endpoint: LocalEndpoint, operation: ServiceOperation, params: Record<string, unknown>): Promise<unknown> {
  const method = (endpoint.service as Record<string, unknown>)[operation.name ?? ''];
  if (typeof method !== 'function') {
    throw new DdsrClientError(`the implementation served here has no operation '${operation.name}'`);
  }
  // A broadcast takes no arguments; asked here once per receiver.
  const ordered = toArray<Parameter>(operation.parameters).map(parameter => copied(params[parameter.name ?? '']));
  let answer: unknown;
  try {
    answer = await (method as (...args: unknown[]) => unknown).apply(endpoint.service, ordered);
  } catch (failure) {
    throw failed(operation, failure);
  }
  if (streams(operation)) {
    if (!isAsyncIterable(answer)) {
      throw new DdsrClientError(`${operation.name} streams by its contract, and the implementation returned no async iterable`);
    }
    return copiedStream(operation, answer);
  }
  return copied(answer);
}

/** The values of a stream as a transport would hand them over: copied, a declared error as DdsrServiceError. */
async function* copiedStream(operation: ServiceOperation, values: AsyncIterable<unknown>): AsyncGenerator<unknown> {
  try {
    for await (const value of values) {
      yield copied(value);
    }
  } catch (failure) {
    throw failed(operation, failure);
  }
}

/** A declared error is the error its contract names; anything else fails the call as a provider's 500 would. */
function failed(operation: ServiceOperation, failure: unknown): Error {
  const message = String((failure as Error)?.message ?? failure);
  const declared = declaredRaisedBy(operation, failure);
  if (declared) {
    return new DdsrServiceError(message || String(declared.name), declared);
  }
  return new Error(`${operation.name} failed in the implementation served here: ${message}`, { cause: failure });
}

/** Model objects are copied, so neither side holds the other's — as after a transport. */
function copied(value: unknown): unknown {
  if (isEObject(value)) {
    return EcoreUtil.copy(value as EObject);
  }
  if (Array.isArray(value) && value.some(isEObject)) {
    return value.map(copied);
  }
  return value;
}

function streams(operation: ServiceOperation): boolean {
  const delivery = String(operation.returnValue?.delivery ?? '');
  return delivery === 'STREAM' || delivery === 'BROADCAST';
}

function isAsyncIterable(value: unknown): value is AsyncIterable<unknown> {
  return typeof value === 'object' && value !== null
    && typeof (value as { [Symbol.asyncIterator]?: unknown })[Symbol.asyncIterator] === 'function';
}

function spanNameOf(operation: ServiceOperation): string {
  const contract = (operation as { eContainer?: () => unknown }).eContainer?.() as { name?: string } | undefined;
  return contract?.name ? `${contract.name}/${operation.name}` : String(operation.name);
}
