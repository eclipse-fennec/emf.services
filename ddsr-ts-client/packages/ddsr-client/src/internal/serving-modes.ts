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
 * Whether a contract that demands a caller may be served, and who checks —
 * the twin of the Java `ServingModes` (SECURITY.md §7b), asked by the REST
 * dispatcher and by the messaging operation server alike.
 *
 * Open is only what says so: the mode `none`, or a connection scheme on
 * the flavor, which names somebody in front of the node.
 */
import type { ServiceFlavor, ServiceOperationFlavor } from '@ddsr/model';
import { eClassName, toArray } from './emf-util.js';
import { apiKeyScheme, bearerScheme, demandsAuthentication, mutualTlsScheme } from './security-requirements.js';

/** Every mode there is. */
export const SERVING_MODES = ['bearer', 'bearer-optional', 'mtls', 'none'] as const;

export type ServingMode = typeof SERVING_MODES[number];

/**
 * Who holds a call to the contract's requirements: nobody has to, this node
 * from the token or from the certificate, or whatever is in front of it.
 */
export type CallerCheck = 'nobody' | 'token' | 'certificate' | 'connection';

/** The mode a configuration states, undefined when it states none; throws for a value that is no mode. */
export function statedMode(contract: string, stated: unknown): ServingMode | undefined {
  if (stated === undefined || stated === null || (typeof stated === 'string' && stated.trim() === '')) {
    return undefined;
  }
  const mode = SERVING_MODES.find(known => known === stated);
  if (!mode) {
    throw new Error(`${contract} is not served: its mode is '${String(stated)}', which is no mode — it is one of`
      + ` ${SERVING_MODES.join(', ')}`);
  }
  return mode;
}

/**
 * Who checks the callers of what this flavor serves, from the schemes it
 * offers; throws when the contract demands a caller and no scheme is one
 * this node can rely on.
 *
 * @param seesCertificates whether this transport shows the node the
 *   caller's certificate: HTTP does, behind a messaging broker only the
 *   broker sees it
 */
export function callerCheckOf(contract: string, flavor: ServiceFlavor, seesCertificates: boolean): CallerCheck {
  if (bearerScheme(flavor)) {
    return 'token';
  }
  const certificates = !!mutualTlsScheme(flavor);
  if (certificates && seesCertificates) {
    return 'certificate';
  }
  if (toArray(flavor.securitySchemes).some(scheme => eClassName(scheme) === 'ConnectionScheme')) {
    return 'connection';
  }
  if (!toArray<ServiceOperationFlavor>(flavor.operationFlavors).some(served => demandsAuthentication(served.operation))) {
    return 'nobody';
  }
  let why = 'its flavor offers no scheme to prove it with';
  if (certificates) {
    why = 'its flavor offers only client certificates, which this transport does not show the node — where the'
      + ' messaging broker checks them, a connection scheme says so';
  } else if (apiKeyScheme(flavor)) {
    // An API key describes an endpoint outside Fennec Services (#299).
    why = 'its flavor offers only an API key, which a Fennec Services node does not check';
  }
  throw new Error(`${contract} demands authentication, and this node cannot check it: ${why} — not served`);
}
