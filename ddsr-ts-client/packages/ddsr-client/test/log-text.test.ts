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

import { describe, expect, it } from 'vitest';
import { oneLine, undeclaredFailure } from '../src/index.js';

describe('what a caller sends, in the log', () => {
  it('stays on one line', () => {
    expect(oneLine('a\r\nb\tc\u001b[31md\u0085e\u2028f')).toBe('a__b_c_[31md_e_f');
    expect(oneLine('Grüße, 日本 – fine')).toBe('Grüße, 日本 – fine');
  });

  it('is one line in the reason of a failure as well', () => {
    const said: string[] = [];
    undeclaredFailure('Shop/buy', new Error('no such item: x\nINFO: a line of its own'), line => said.push(line));
    expect(said).toHaveLength(1);
    expect(said[0]).toContain('no such item: x_INFO: a line of its own');
  });
});
