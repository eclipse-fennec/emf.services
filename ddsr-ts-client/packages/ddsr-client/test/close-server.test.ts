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


import { createServer, request, type Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { describe, expect, it } from 'vitest';
import { closeServer } from '../src/index.js';

function listening(server: Server): Promise<number> {
  return new Promise(resolve => server.listen(0, '127.0.0.1', () => resolve((server.address() as AddressInfo).port)));
}

describe('closeServer (#356)', () => {
  it('cuts off a call still in flight after the grace period', async () => {
    // A handler that never answers: the connection is never idle.
    const server = createServer(() => { /* left hanging */ });
    const port = await listening(server);
    const caller = request({ port, host: '127.0.0.1', path: '/', agent: false });
    const cutOff = new Promise<string>(resolve => caller.on('error', error => resolve(String(error))));
    caller.end();
    await new Promise(resolve => server.once('request', resolve));

    const started = Date.now();
    await closeServer(server, 100);

    expect(Date.now() - started).toBeLessThan(2000);
    expect(server.listening).toBe(false);
    expect(await cutOff).toMatch(/socket hang up|ECONNRESET/);
  });

  it('closes at once when only an idle keep-alive connection is open', async () => {
    const server = createServer((_, response) => response.end('ok'));
    const port = await listening(server);
    const response = await fetch(`http://127.0.0.1:${port}/`, { keepalive: true });
    await response.text();

    const started = Date.now();
    await closeServer(server, 10_000);

    expect(Date.now() - started).toBeLessThan(1000);
  });

  it('resolves for a server that is not running', async () => {
    await expect(closeServer(createServer(), 10)).resolves.toBeUndefined();
  });
});
