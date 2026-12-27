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
import { DDSRFactory } from '@ddsr/model';
import type { ServiceOperation } from '@ddsr/model';
import {
  asDeclared, decodeInvocation, decodeResult, encodeFailure, encodeInvocation, encodeResult,
} from '../src/invocation/invocation';
import { propertiesOf, props } from '../src/properties';
import { deserializeFromXmi, serializeToXmi } from '../src/xmi/xmi-support';
import { resultRoots } from '../src/xmi/result-document';
import { bytesFromLiteral, bytesToLiteral } from '../src/invocation/byte-literals';

const f = DDSRFactory.eINSTANCE;

function charge(): ServiceOperation {
  const operation = f.createServiceOperation();
  operation.name = 'charge';
  const amount = f.createParameter();
  amount.name = 'amount';
  amount.type = 'double';
  amount.index = 0;
  const times = f.createParameter();
  times.name = 'times';
  times.type = 'int';
  times.index = 1;
  operation.parameters.push(amount);
  operation.parameters.push(times);
  const contract = f.createServiceInterface();
  contract.name = 'Payment';
  contract.operations.push(operation);
  return operation;
}

describe('invocation as a message', () => {
  it('carries the call description with the call, so the references resolve', () => {
    const document = encodeInvocation(charge(), { amount: 10, times: 3 });
    expect(document).toContain('<services:ServiceInvocation operation="/1"');
    expect(document).toContain('parameter="/1/@parameters.0"');
    expect(document).toContain('services:ServiceOperation');
    expect(document).not.toContain('href');
  });

  it('leaves the contract it was called on alone', () => {
    const operation = charge();

    encodeInvocation(operation, { amount: 1 });

    // A call must not cost the caller its own model: the description
    // that travels is a copy, so the operation is still where it was,
    // with the parameters it had.
    expect(operation.name).toBe('charge');
    expect(operation.parameters.size?.() ?? (operation.parameters as unknown[]).length).toBe(2);
  });

  it('round-trips the values under the names they fill', () => {
    const decoded = decodeInvocation(encodeInvocation(charge(), { amount: 10.5, times: 3 }));

    expect(decoded.operation).toBe('charge');
    expect(decoded.args).toEqual({ amount: 10.5, times: 3 });
  });

  it('keeps an int an int, because the contract said so', () => {
    const document = encodeInvocation(charge(), { amount: 10, times: 3 });

    expect(document).toContain('xsi:type="services:DoubleProperty" name="amount"');
    expect(document).toContain('xsi:type="services:IntProperty" name="times"');
  });

  it('carries a modelled argument inside the message', () => {
    const store = f.createServiceOperation();
    store.name = 'store';
    const person = f.createParameter();
    person.name = 'person';
    store.parameters.push(person);
    const value = f.createServiceInterface();
    value.name = 'Payment';

    const decoded = decodeInvocation(encodeInvocation(store, { person: value }));
    expect((decoded.args.person as { name?: string })?.name).toBe('Payment');
  });

  it('round-trips a result', () => {
    expect(decodeResult(encodeResult(990))).toEqual({ value: 990 });
    expect(decodeResult(encodeResult('ok'))).toEqual({ value: 'ok' });
    expect(decodeResult(encodeResult(undefined))).toEqual({ value: undefined });
  });

  it('carries many models in order, as the list property Java reads', () => {
    const f = DDSRFactory.eINSTANCE;
    const first = f.createServiceInterface();
    first.name = 'First';
    const second = f.createServiceInterface();
    second.name = 'Second';

    const document = encodeResult([first, second]);

    expect(document).toContain('EObjectListProperty');
    const decoded = decodeResult(document) as { value: Array<{ name?: string }> };
    expect(decoded.value.map(value => value.name)).toEqual(['First', 'Second']);
  });

  it('carries a list of byte arrays in the literal the Java side writes', () => {
    const document = encodeResult([Uint8Array.of(1, 255), null, new Uint8Array()]);

    // The very text TravellingValuesTest pins in Java.
    expect(document).toContain('ACED0005757200025B42ACF317F8060854E00200007870' + '00000002' + '01FF');
    expect(document).not.toContain('type="string"');
    expect(decodeResult(document)).toEqual({ value: [Uint8Array.of(1, 255), null, new Uint8Array()] });
    expect(bytesFromLiteral(bytesToLiteral(Uint8Array.of(7)) + '00')).toBeUndefined();
    expect(() => encodeResult([Uint8Array.of(1), 1])).toThrow('mixed');
  });

  it('answers a failure with a diagnostic, not with a missing value', () => {
    const document = encodeFailure('account-1 is not known', 404);

    expect(document).toContain('severity="ERROR"');
    // The code comes back with the message: over a transport without a
    // status it is what tells a caller which declared error this is (#185).
    expect(decodeResult(document)).toEqual({ error: 'account-1 is not known', code: 404 });
  });

  it('refuses a document that is not a call', () => {
    expect(() => decodeInvocation('<?xml version="1.0"?><nothing/>')).toThrow();
    expect(() => decodeResult('<?xml version="1.0"?><nothing/>')).toThrow();
  });
});

/** An operation with one parameter of a type. */
function taking(type: string): ServiceOperation {
  const operation = f.createServiceOperation();
  operation.name = 'take';
  const parameter = f.createParameter();
  parameter.name = 'value';
  parameter.type = type;
  operation.parameters.push(parameter);
  return operation;
}

describe('values that must arrive as they were sent', () => {
  const large = 9007199254740993n; // 2^53 + 1, which no number holds

  it('sends a bigint as a long, exactly, alone and in a list', () => {
    expect(encodeInvocation(taking('long'), { value: large })).toContain('value="9007199254740993"');
    expect(encodeInvocation(taking('long'), { value: [large, 1] })).toContain('9007199254740993');
    expect(encodeResult(large)).toContain('value="9007199254740993"');
  });

  it('refuses a number that is not exact any more, and says what to pass', () => {
    expect(() => encodeInvocation(taking('long'), { value: 2 ** 53 })).toThrow(/pass a bigint/);
    expect(() => encodeInvocation(taking('long'), { value: [2 ** 53] })).toThrow(/pass a bigint/);
  });

  it('refuses a value outside its declared type', () => {
    expect(() => encodeInvocation(taking('int'), { value: 2 ** 31 })).toThrow(/outside the range of a int/);
    expect(() => encodeInvocation(taking('int'), { value: 1.5 })).toThrow(/is not a int/);
    expect(() => encodeInvocation(taking('byte'), { value: 128 })).toThrow(/outside the range/);
    expect(() => encodeInvocation(taking('double'), { value: 'much' })).toThrow(/is not a double/);
  });

  it('refuses a long that arrives and does not fit a number, instead of rounding it', () => {
    expect(() => decodeResult(encodeResult(large))).toThrow(/refused rather than rounded/);
    expect(() => decodeResult(encodeResult([large]))).toThrow(/refused rather than rounded/);
    expect(decodeResult(encodeResult(-42, 'long')).value).toBe(-42);
  });

  it('shows such a long among the properties of a service as its text, and the others with it', () => {
    const implementation = f.createServiceImplementation();
    implementation.properties.push(props.long('id', large), props.string('name', 'x'));
    const read = deserializeFromXmi(serializeToXmi(implementation)) as unknown as typeof implementation;

    expect([...propertiesOf(read)]).toEqual([['id', '9007199254740993'], ['name', 'x']]);
  });

  it('carries bytes as many values of type byte', () => {
    const document = encodeInvocation(taking('byte'), { value: new Uint8Array([0, 127, 128, 255]) });

    expect(document).toContain('type="byte"');
    expect(decodeInvocation(document).args).toEqual({ value: [0, 127, -128, -1] });
  });

  it('reads text as its declared type, and refuses text that is none', () => {
    expect(asDeclared('7', 'int')).toBe(7);
    expect(asDeclared('true', 'boolean')).toBe(true);
    expect(asDeclared(['1.5', null], 'double')).toEqual([1.5, null]);
    expect(() => asDeclared('', 'int')).toThrow(/is not a int/);
  });
});

describe('the objects a document is written from', () => {
  it('keep their owner when they travel in a message', () => {
    const owner = f.createServiceImplementation();
    const property = props.string('a', 'b');
    owner.properties.push(property);

    encodeResult(property);
    encodeResult([property]);

    expect(property.eContainer()).toBe(owner);
  });

  it('travel the second time with everything they travelled with the first time', () => {
    const alone = f.createServiceException();
    alone.name = 'Declined';
    const free = f.createServiceOperation();
    free.name = 'free';
    free.exceptions.push(alone);

    const first = resultRoots([free]);
    const document = serializeToXmi(first[0], ...first.slice(1));
    const second = resultRoots([free]);

    expect(second).toEqual(first);
    expect(serializeToXmi(second[0], ...second.slice(1))).toBe(document);
  });
});
