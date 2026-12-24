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

import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { ConditionsFactory } from '../src/index.js';

describe('the TypeScript condition model', () => {
  const here = fileURLToPath(new URL('.', import.meta.url));

  it('is the Java one, byte for byte', () => {
    // When this fails: copy org.eclipse.fennec.conditions.model/model/conditions.ecore
    // over model/conditions.ecore, then pnpm --filter @ddsr/conditions-model generate.
    expect(readFileSync(`${here}../model/conditions.ecore`, 'utf8'))
      .toBe(readFileSync(`${here}../../../../org.eclipse.fennec.conditions.model/model/conditions.ecore`, 'utf8'));
  });

  it('needs one implementation and reports at once, unless told otherwise', () => {
    expect(ConditionsFactory.eINSTANCE.createServiceMatch().minimum).toBe(1);
    expect(ConditionsFactory.eINSTANCE.createConditionDefinition().holdSeconds).toBe(0);
  });
});
