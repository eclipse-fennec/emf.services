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

// Loads every built package with plain Node, the way an application does.
// The tests and the examples run through a translator that also finds a
// module whose import lacks the extension; Node does not.
import { existsSync, readFileSync, readdirSync } from 'node:fs';

const packages = new URL('./packages/', import.meta.url);
let failed = 0;
let loaded = 0;
for (const dir of readdirSync(packages)) {
  const manifest = new URL(`${dir}/package.json`, packages);
  if (!existsSync(manifest)) continue;
  const { name, main, exports: entries } = JSON.parse(readFileSync(manifest, 'utf8'));
  const root = entries?.['.'] ?? entries;
  const entry = (typeof root === 'string' ? root : root?.import ?? root?.default) ?? main;
  if (!entry) continue;
  try {
    await import(new URL(entry, manifest));
    loaded++;
  } catch (error) {
    failed++;
    console.error(`${name} cannot be loaded: ${error.message}`);
  }
}
console.log(`${loaded} package(s) loaded, ${failed} failed`);
process.exit(failed > 0 || loaded === 0 ? 1 : 0);
