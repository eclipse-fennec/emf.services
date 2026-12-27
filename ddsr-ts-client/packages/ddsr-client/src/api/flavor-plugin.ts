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

import type { TokenSupplier } from '../internal/bearer-token.js';
import type { ServiceFlavor, ServiceOperationFlavor, ServiceOperation } from '@ddsr/model';

/**
 * SPI for transport flavor plugins. Each plugin handles one flavor kind
 * (e.g. REST, MQTT) and translates ServiceOperation calls into actual
 * network requests.
 *
 * Plugins are discovered as TSM services under "ddsr.flavor.*".
 */
export interface FlavorPlugin {
  /** The flavor kind this plugin handles, e.g. "REST" or "MQTT". */
  readonly flavorKind: string;

  /** Returns true if this plugin can handle the given flavor instance. */
  canHandle(flavor: ServiceFlavor): boolean;

  /**
   * Whether this transport carries a stream a service returns
   * (Parameter.delivery = STREAM). An operation that streams is called
   * over the first announced flavor whose plugin says so; one without
   * this - REST - is left to the calls answered once (#251).
   */
  readonly carriesStreams?: boolean;

  /**
   * Told by the client it is given to, once per client: calls under
   * `brokerUrl` are the broker's own and carry the token `tokens` gives
   * the broker, or none without it — never a provider's. For a transport
   * the broker serves contracts over; others leave it out.
   */
  callsBroker?(brokerUrl: string, tokens: TokenSupplier | undefined): void;

  /**
   * Invokes a service operation over the transport this plugin provides.
   *
   * @param operation     the ServiceOperation being called
   * @param params        named parameters for the operation
   * @param flavor        the ServiceFlavor (e.g. RestFlavor with basePath)
   * @param operationFlavor the per-operation flavor (e.g. RestOperationFlavor with method + path)
   * @returns the deserialized response
   */
  invoke(
    operation: ServiceOperation,
    params: Record<string, unknown>,
    flavor: ServiceFlavor,
    operationFlavor: ServiceOperationFlavor
  ): Promise<unknown>;
}
