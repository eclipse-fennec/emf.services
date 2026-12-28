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
// TypeScript 7 has no API for JavaScript any more, the tree comes from 5.
import ts from 'typescript-ast';
import { DDSRFactory } from '@ddsr/model';
import type { ServiceInterface } from '@ddsr/model';
import { serializeToXmi } from '@ddsr/client';
import { emitConsumer, emitModule, emitProvider } from '../src/emit';
import { generate } from '../src/generate';
import { mapEType } from '../src/type-mapping';

// What a catalog says is somebody else's text: it stays text in the
// generated code.
const factory = DDSRFactory.eINSTANCE;
const HOSTILE = 'Pays. */ globalThis.owned = true; /* \r\n rest';

function contract(name = 'Payment', version = '1.0.0'): ServiceInterface {
  const serviceInterface = factory.createServiceInterface();
  serviceInterface.name = name;
  serviceInterface.version = version;
  const operation = factory.createServiceOperation();
  operation.name = 'get-state';
  serviceInterface.operations.push(operation);
  return serviceInterface;
}

/** The generated file, which has to parse, and what it does at its top level. */
function parsed(content: string): string[] {
  const source = ts.createSourceFile('generated.ts', content, ts.ScriptTarget.ES2022);
  expect((source as unknown as { parseDiagnostics: unknown[] }).parseDiagnostics).toEqual([]);
  return source.statements.map(statement => ts.SyntaxKind[statement.kind]);
}

describe('the text of a catalog in the generated code', () => {
  it('stays inside its comment or string', () => {
    const plain = contract();
    const hostile = contract();
    for (const one of [plain, hostile]) {
      const text = one === hostile ? HOSTILE : 'Pays.';
      one.description = text;
      const operation = one.operations[0];
      operation.description = text;
      const parameter = factory.createParameter();
      parameter.name = 'p';
      parameter.type = 'string';
      parameter.description = text;
      parameter.defaultValue = text;
      operation.parameters.push(parameter);
    }
    for (const emit of [emitConsumer, emitProvider, emitModule]) {
      expect(parsed(emit(hostile).content)).toEqual(parsed(emit(plain).content));
    }
    hostile.name = `Payment ${HOSTILE}`;
    expect(parsed(emitModule(hostile).content)).toEqual(parsed(emitModule(plain).content));
  });

  it('keeps the name an operation is called by', () => {
    expect(emitConsumer(contract()).content).toContain("'get-state'(): Promise<void>;");
    expect(emitProvider(contract()).content).toContain("'get-state'(): void | Promise<void>;");
  });

  it('does not import a class whose name is no identifier', () => {
    const mapping = [{ nsURI: 'http://acme.test/1.0', target: '@acme/model' }];
    expect(mapEType('http://acme.test/1.0#//Thing', mapping).modelImport).toBe('Thing');
    expect(mapEType("http://acme.test/1.0#//Thing } from 'x'; run(); import { Y", mapping)).toEqual({ text: 'unknown' });
  });

  it('refuses two contracts that would be one file', async () => {
    const document = serializeToXmi(contract() as never, contract('Payment', '2.0.0') as never);
    await expect(generate({
      source: { xmi: document }, outDir: '/nowhere', dryRun: true,
    })).rejects.toThrow(/more than one contract is written to src\/Payment.ts/);
  });
});
