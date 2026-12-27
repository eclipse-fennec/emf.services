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

/** How long a connection that is ended may take to say goodbye. */
const END_LIMIT_MS = 2_000;

/** Waits for work to settle, at most `ms`; says whether it did. How it settled is nobody's business here. */
export async function settledWithin(work: Promise<unknown>, ms: number): Promise<boolean> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const settled = work.then(() => true, () => true);
  try {
    return await Promise.race([settled, new Promise<boolean>(resolve => {
      timer = setTimeout(() => resolve(false), ms);
    })]);
  } finally {
    clearTimeout(timer);
  }
}

/**
 * Ends a connection. What was sent gets a moment to arrive; an mqtt.js
 * client would wait for its acknowledgement for ever, so after that the
 * socket goes.
 */
export async function endConnection(client: { endAsync(force?: boolean): Promise<void> }): Promise<void> {
  if (await settledWithin(client.endAsync(), END_LIMIT_MS)) return;
  (client as { stream?: { destroy?(): void } }).stream?.destroy?.();
}

/** A broker URL as it may be shown: without the user it may name. */
export function shown(url: string): string {
  return url.replace(/\/\/[^/]*@/, '//');
}
