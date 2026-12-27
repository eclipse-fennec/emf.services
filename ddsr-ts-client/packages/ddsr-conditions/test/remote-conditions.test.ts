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

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { DdsrServiceError } from '@ddsr/client';
import type { Conditions } from '@ddsr/conditions-stubs';
import { ConditionsFactory } from '@ddsr/conditions-model';
import type { ConditionDefinition, ConditionReport, ConditionState } from '@ddsr/conditions-model';
import { READY, RemoteConditions } from '../src/index';

// #388: following conditions through what can happen to a connection.

class FakeBroker {
  readonly states = new Map<string, ConditionState>();
  readonly receivers = new Set<{ push(state: ConditionState): void; fail(): void }>();
  readonly reports: string[] = [];
  away = false;
  session = true;
  refuses = false;
  registrations = 0;
  revision = 0;

  set(id: string, satisfied: boolean): ConditionState {
    const state = ConditionsFactory.eINSTANCE.createConditionState();
    state.conditionId = id;
    state.satisfied = satisfied;
    state.revision = ++this.revision;
    this.states.set(id, state);
    return state;
  }

  turn(id: string, satisfied: boolean): void {
    const state = this.set(id, satisfied);
    this.receivers.forEach(receiver => receiver.push(state));
  }

  drop(id: string): void {
    const state = this.set(id, false);
    this.states.delete(id);
    state.removed = true;
    this.receivers.forEach(receiver => receiver.push(state));
  }

  readonly contract = {
    getStates: async () => {
      if (this.away) throw new Error('connection refused');
      return [...this.states.values()];
    },
    changes: () => this.changes(),
    registerForSession: async (consumerId: string, definition: ConditionDefinition) => {
      this.registrations++;
      const declared = (name: string) => new DdsrServiceError('no', { name } as never);
      if (this.refuses) throw declared('InvalidCondition');
      if (!this.session) throw declared('NoConsumerSession');
      const id = `${consumerId}/${definition.id}`;
      return this.states.get(id) ?? this.set(id, false);
    },
    report: async (report: ConditionReport) => {
      if (this.away) throw new Error('connection refused');
      this.reports.push(`${report.name} ${report.fulfilled} ${report.reason}`);
    },
    unregisterForSession: async (consumerId: string, id: string) => this.drop(`${consumerId}/${id}`),
  } as unknown as Conditions;

  private changes(): AsyncIterable<ConditionState> {
    const queue: ConditionState[] = [];
    let wake: (() => void) | undefined;
    let failed = false;
    let done = false;
    const receiver = {
      push: (state: ConditionState) => { queue.push(state); wake?.(); },
      fail: () => { failed = true; wake?.(); },
    };
    this.receivers.add(receiver);
    const receivers = this.receivers;
    return {
      [Symbol.asyncIterator]: () => ({
        async next() {
          while (queue.length === 0 && !failed && !done) {
            await new Promise<void>(resolve => { wake = resolve; });
          }
          if (failed) throw new Error('broke off');
          return done ? { done: true, value: undefined } : { done: false, value: queue.shift()! };
        },
        async return() {
          done = true;
          receivers.delete(receiver);
          wake?.();
          return { done: true, value: undefined };
        },
      }),
    };
  }
}

describe('remote conditions', () => {
  let broker: FakeBroker;
  let conditions: RemoteConditions;
  let told: string[];
  const listener = {
    changed: (status: { id: string; satisfied: boolean; removed: boolean }) =>
      void told.push(`${status.id} ${status.removed ? 'removed' : status.satisfied ? 'yes' : 'no'}`),
    unknown: () => void told.push('unknown'),
  };
  const pass = (seconds: number) => vi.advanceTimersByTimeAsync(seconds * 1000);

  beforeEach(() => {
    vi.useFakeTimers();
    broker = new FakeBroker();
    told = [];
    conditions = new RemoteConditions(async () => broker.contract, () => 'me', { log: () => undefined });
  });

  afterEach(async () => {
    await conditions.close();
    expect(broker.receivers.size).toBe(0);
    expect(vi.getTimerCount(), 'nothing keeps the process alive').toBe(0);
    vi.useRealTimers();
  });

  it('follows a list once the broker was ready', async () => {
    broker.set('app', true);
    broker.set(READY, false);
    const stop = conditions.follow(['app', READY, 'app'], () => listener);
    await pass(3);
    expect(told).toEqual([`${READY} no`]);
    broker.turn(READY, true);
    await pass(0);
    expect(told).toEqual([`${READY} no`, `${READY} yes`, 'app yes']);
    broker.turn(READY, false);
    broker.turn(READY, true);
    broker.turn('app', false);
    await pass(0);
    expect(told.slice(3)).toEqual([`${READY} no`, `${READY} yes`, 'app no']);
    await stop();
    broker.turn('app', true);
    await pass(0);
    expect(told).toHaveLength(6);
  });

  it('waits once for a condition that is needed for the start only', async () => {
    broker.set('portal', false);
    let started = 0;
    const start = conditions.whenSatisfied('portal').then(() => { started++; });
    await pass(3);
    expect(started).toBe(0);
    broker.turn('portal', true);
    await pass(0);
    await start;
    expect(started).toBe(1);
    expect(broker.receivers.size, 'it is not followed any further').toBe(0);

    const late = expect(conditions.whenSatisfied('never')).rejects.toThrow('closed');
    await conditions.close();
    await late;
  });

  it('repeats a report until it is closed', async () => {
    const reporting = conditions.report('identity-ready');
    broker.away = true;
    reporting.set(true, 'up');
    await pass(0);
    broker.away = false;
    await pass(1);
    reporting.set(true, 'up');
    await pass(20);
    reporting.set(false, 'down');
    await pass(0);
    expect(broker.reports).toEqual(['identity-ready true up', 'identity-ready true up', 'identity-ready false down']);
    await reporting.close();
    await pass(60);
    expect(broker.reports).toHaveLength(3);
    conditions.report('store-ready').set(true); // ended with the conditions
    await pass(0);
  });

  it('takes a state that is not known for no answer', async () => {
    broker.set('app', true);
    conditions.watch('app', listener);
    await pass(0);
    broker.set('app', false).known = false;
    await pass(2);
    broker.turn('app', true);
    await pass(0);
    expect(told).toEqual(['app yes', 'unknown', 'app yes']);
  });

  it('tells what is and what becomes of it', async () => {
    broker.set('app', false);
    conditions.watch('app', listener);
    await pass(0);
    broker.turn('app', true);
    broker.turn('other', true);
    await pass(60);
    expect(told).toEqual(['app no', 'app yes']);
  });

  it('finds a change the stream missed while it opened', async () => {
    broker.set('app', false);
    conditions.watch('app', listener);
    await pass(0);
    broker.set('app', true);
    await pass(2);
    expect(told).toEqual(['app no', 'app yes']);
  });

  it('knows nothing while the broker is away, and is told again afterwards', async () => {
    broker.set('app', true);
    conditions.watch('app', listener);
    await pass(0);
    broker.away = true;
    broker.revision = 0;
    broker.receivers.forEach(receiver => receiver.fail());
    await pass(20);
    expect(told, 'once, however often it is tried').toEqual(['app yes', 'unknown']);
    broker.away = false;
    broker.set('app', true);
    await pass(60);
    expect(told, 'although the revisions started over').toEqual(['app yes', 'unknown', 'app yes']);
    expect(broker.receivers.size).toBe(1);
  });

  it('tells a condition that is registered later, and that it is gone', async () => {
    conditions.watch('app', listener);
    await pass(5);
    expect(told).toEqual([]);
    broker.turn('app', true);
    await pass(0);
    broker.states.clear();
    await pass(60);
    expect(told).toEqual(['app yes', 'app removed']);
  });

  it('registers one of its own with the session, and removes it', async () => {
    broker.session = false;
    const unfollow = conditions.declare(definition('app'), listener);
    await pass(3);
    expect(told, 'waits for the session').toEqual([]);
    broker.session = true;
    await pass(3);
    broker.turn('me/app', true);
    await pass(0);
    expect(told).toEqual(['app no', 'app yes']);
    await unfollow();
    expect([...broker.states.keys()]).toEqual([]);
    expect(broker.receivers.size, 'nobody listens, so nothing is streamed').toBe(0);
  });

  it('registers one of its own again when it was lost', async () => {
    conditions.declare(definition('app'), listener);
    await pass(0);
    broker.turn('me/app', true);
    await pass(0);
    broker.drop('me/app');
    await pass(1);
    expect([...broker.states.keys()]).toEqual(['me/app']);
    expect(told).toEqual(['app no', 'app yes', 'app no']);
  });

  it('tries a refused definition again now and then, and holds up nobody', async () => {
    broker.set('other', true);
    broker.refuses = true;
    conditions.declare(definition('app'), listener);
    conditions.watch('other', listener);
    await pass(120);
    expect(broker.registrations).toBeGreaterThanOrEqual(3);
    expect(broker.registrations).toBeLessThanOrEqual(7);
    expect(told).toEqual(['other yes']);

    broker.refuses = false;
    await pass(30);
    expect(told).toEqual(['other yes', 'app no']);
  });

  it('knows nothing of one that is refused later', async () => {
    conditions.declare(definition('app'), listener);
    await pass(5);
    broker.refuses = true;
    broker.drop('me/app');
    await pass(60);
    expect(told).toEqual(['app no', 'unknown']);
  });
});

function definition(id: string): ConditionDefinition {
  const created = ConditionsFactory.eINSTANCE.createConditionDefinition();
  created.id = id;
  return created;
}
