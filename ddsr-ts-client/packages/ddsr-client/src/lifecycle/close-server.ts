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


import type { Server } from 'node:http';

/** What {@link closeServer} needs of a server: `node:http` and `node:https` servers both have it. */
export type ClosableServer = Pick<Server, 'close' | 'closeAllConnections' | 'closeIdleConnections'>;

/** How long {@link closeServer} lets calls in flight finish before it cuts them off. */
export const DEFAULT_CLOSE_GRACE_MS = 2000;

/**
 * Stops an HTTP server a provider served from, once it has withdrawn
 * (FR-P3): no new connection is accepted, idle keep-alive connections
 * are closed at once, and what is still open after `graceMs` is cut off.
 *
 * `server.close()` alone waits for every connection that is not idle,
 * and a caller's keep-alive connection that has just been answered may
 * not count as idle yet — the server then stays open until the caller's
 * keep-alive timeout, longer than a container runtime waits before it
 * kills the process (#356).
 */
export function closeServer(server: ClosableServer, graceMs: number = DEFAULT_CLOSE_GRACE_MS): Promise<void> {
  return new Promise<void>((resolve, reject) => {
    const cutOff = setTimeout(() => server.closeAllConnections(), graceMs);
    cutOff.unref();
    server.close(error => {
      clearTimeout(cutOff);
      // Not running is what was wanted.
      if (error && (error as NodeJS.ErrnoException).code !== 'ERR_SERVER_NOT_RUNNING') {
        reject(error);
      } else {
        resolve();
      }
    });
    server.closeIdleConnections();
  });
}
