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

import { DdsrServiceError } from '@ddsr/client';
import type { DdsrClient } from '@ddsr/client';
import { ConditionsFactory } from '@ddsr/conditions-model';
import type { ConditionDefinition, ConditionState } from '@ddsr/conditions-model';
import { getConditions } from '@ddsr/conditions-stubs';
import type { Conditions } from '@ddsr/conditions-stubs';

/** What a listener is told of a condition. */
export interface ConditionStatus {
  /** The id as the caller gave it. */
  id: string;
  satisfied: boolean;
  /** The broker no longer has the condition; it is told again should it return. */
  removed: boolean;
  /** What each entry found; absent once it is removed. */
  state?: ConditionState;
}

/** Told what becomes of a condition, one call at a time. */
export interface ConditionListener {
  /**
   * The first status known, and every newer one. After the broker was
   * away the same one may be told again.
   */
  changed(status: ConditionStatus): void;
  /**
   * Nothing is known any more, because the broker cannot be asked, or has
   * restarted and waits for the condition's reports to be repeated. Not
   * the same as not satisfied: what already runs should stay running.
   */
  unknown?(): void;
}

/** Something this client reports to the conditions that expect it (#408). */
export interface Reporting {
  /**
   * What is said from now on; may be called as often as the caller looks.
   *
   * @param reason in words, for whoever looks at the state
   */
  set(fulfilled: boolean, reason?: string): void;
  /**
   * Ends repeating it, so what was said last lapses within a minute.
   * Resolves once nothing is under way any more.
   */
  close(): Promise<void>;
}

/** Ends the following; a condition of the caller's own is removed. */
export type Unfollow = () => Promise<void>;

export interface RemoteConditionsOptions {
  /** Where problems are said; default console.error. */
  log?: (message: string) => void;
}

/**
 * The broker's own condition: it holds once everything a client needs is
 * announced and every condition was evaluated.
 */
export const READY = 'fennec.services.ready';

/** The stream is certainly open by then. */
const SOON_MILLIS = 2_000;
const REGULAR_MILLIS = 30_000;
const LONGEST_RETRY_MILLIS = 5_000;
const REPORT_VALID_SECONDS = 60;
const REPORT_AGAIN_MILLIS = REPORT_VALID_SECONDS * 1_000 / 3;
const NO_CONSUMER_SESSION = 'NoConsumerSession';
const INVALID_CONDITION = 'InvalidCondition';

interface Waiter {
  reject: (why: Error) => void;
}

interface Watch {
  id: string;
  own?: ConditionDefinition;
  listener: ConditionListener;
  declared: boolean;
  revision: number;
  told?: ConditionStatus;
  lost: boolean;
  reported?: string;
}

/**
 * Follows conditions evaluated beside the broker over one stream of
 * changes, whatever their number - the twin of RemoteConditions in Java.
 *
 * The stream has no replay and does not say when it is open. So the
 * states are asked for after it was opened, once more shortly after, and
 * then every now and then; of two states the larger revision counts. When
 * the stream ends, everything is unknown and starts over.
 *
 * Close it before the client. While it follows anything it keeps the
 * process alive, as a connection does.
 */
export class RemoteConditions {
  private readonly watches = new Set<Watch>();
  private readonly log: (message: string) => void;
  private remote: Conditions | undefined;
  private changes: AsyncIterator<ConditionState> | undefined;
  private timer: ReturnType<typeof setTimeout> | undefined;
  private retryMillis = 1_000;
  private away = false;
  private closed = false;
  private readonly reporting = new Set<Reporting>();
  private readonly waiting = new Set<Waiter>();
  /** One thing at a time, in the order it was asked for. */
  private work: Promise<void> = Promise.resolve();

  /**
   * @param service finds the contract at the broker; undefined when it is not there
   * @param consumerId how this client names itself to the broker
   */
  constructor(
    private readonly service: () => Promise<Conditions | undefined>,
    private readonly consumerId: () => string | undefined,
    options: RemoteConditionsOptions = {},
  ) {
    this.log = options.log ?? (message => console.error(`[ddsr-conditions] ${message}`));
  }

  /** The conditions at the broker a client talks to. */
  static of(client: DdsrClient, options: RemoteConditionsOptions = {}): RemoteConditions {
    return new RemoteConditions(
      () => getConditions(client.consumer), () => client.runtime.snapshot().consumerId, options);
  }

  /** Follows a condition that is, or will be, registered at the broker. */
  watch(id: string, listener: ConditionListener): Unfollow {
    return this.add({ id, listener, declared: false, revision: -1, lost: false });
  }

  /**
   * Follows READY and, once it held, these conditions at the broker. That
   * it no longer holds later does not end following the others.
   *
   * @param listenerOf asked once for READY and for each id
   */
  follow(ids: readonly string[], listenerOf: (id: string) => ConditionListener): Unfollow {
    const following: Unfollow[] = [];
    let begun = false;
    let ended = false;
    const own = listenerOf(READY);
    following.push(this.watch(READY, {
      changed: status => {
        own.changed(status);
        if (!status.satisfied || begun || ended) return;
        begun = true;
        for (const id of new Set(ids)) {
          if (id !== READY) following.push(this.watch(id, listenerOf(id)));
        }
      },
      unknown: () => own.unknown?.(),
    }));
    return async () => {
      ended = true;
      await Promise.all(following.splice(0).map(end => end()));
    };
  }

  /**
   * Waits until a condition at the broker holds, and does not follow it any
   * further: for one that is needed for the start only. Rejects when the
   * conditions are closed first.
   */
  whenSatisfied(id: string): Promise<void> {
    return new Promise((resolve, reject) => {
      const waiter: Waiter = { reject };
      const stop = this.watch(id, {
        changed: status => {
          if (!status.satisfied) return;
          this.waiting.delete(waiter);
          void stop();
          resolve();
        },
      });
      this.waiting.add(waiter);
    });
  }

  /**
   * Registers a condition of this client's own and follows it. It belongs
   * to the client's session at the broker and ends with it, so it is
   * registered again whenever that is needed. It cannot have expressions,
   * and the definition must not be changed afterwards.
   */
  declare(definition: ConditionDefinition, listener: ConditionListener): Unfollow {
    const id = definition.id;
    if (!id) throw new Error('the condition has no id');
    return this.add({ id, own: definition, listener, declared: false, revision: -1, lost: false });
  }

  /**
   * Says something conditions at the broker expect, and keeps saying it: a
   * report lapses there within a minute once it is no longer repeated.
   * Nothing is said before the first `set`. Needs the role
   * `condition-reporter`, and a condition may name who counts.
   */
  report(name: string): Reporting {
    if (this.closed) throw new Error('these conditions are closed');
    let saying: { fulfilled: boolean; reason?: string } | undefined;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let retryMillis = 1_000;
    let failing = false;
    let ended = false;
    const send = async (): Promise<void> => {
      clearTimeout(timer);
      if (ended || !saying) return;
      let next = REPORT_AGAIN_MILLIS;
      try {
        this.remote ??= await this.service();
        if (!this.remote) throw new Error('the broker serves no Conditions');
        const report = ConditionsFactory.eINSTANCE.createConditionReport();
        report.name = name;
        report.fulfilled = saying.fulfilled;
        if (saying.reason !== undefined) report.reason = saying.reason;
        report.validSeconds = REPORT_VALID_SECONDS;
        await this.remote.report(report);
        if (failing) this.log(`'${name}' is reported again`);
        failing = false;
        retryMillis = 1_000;
      } catch (error) {
        if (!failing) this.log(`'${name}' could not be reported, trying again: ${String(error)}`);
        failing = true;
        next = retryMillis;
        retryMillis = Math.min(REPORT_AGAIN_MILLIS, retryMillis * 2);
      }
      if (!ended) timer = setTimeout(() => void this.run(send), next);
    };
    const reporting: Reporting = {
      set: (fulfilled, reason) => {
        if (saying && saying.fulfilled === fulfilled && saying.reason === reason) return;
        saying = { fulfilled, reason };
        void this.run(send);
      },
      close: async () => {
        ended = true;
        clearTimeout(timer);
        this.reporting.delete(reporting);
        await this.work;
      },
    };
    this.reporting.add(reporting);
    return reporting;
  }

  /** Nobody is told anything after this; the client's own conditions end with its session. */
  async close(): Promise<void> {
    this.closed = true;
    this.watches.clear();
    for (const waiter of this.waiting) waiter.reject(new Error('these conditions are closed'));
    this.waiting.clear();
    this.disconnect();
    await Promise.all([...this.reporting].map(report => report.close()));
    await this.work;
    // What was under way may have opened the stream meanwhile.
    this.disconnect();
  }

  private add(watch: Watch): Unfollow {
    if (this.closed) throw new Error('these conditions are closed');
    this.watches.add(watch);
    void this.run(() => this.synchronize());
    return () => {
      const there = this.watches.delete(watch);
      return this.run(async () => {
        if (there) await this.forget(watch);
      });
    };
  }

  private async forget(watch: Watch): Promise<void> {
    const shared = [...this.watches].some(other => other.own && other.id === watch.id);
    if (watch.declared && this.remote && !shared) {
      try {
        await this.remote.unregisterForSession(this.consumerId() ?? '', watch.id);
      } catch {
        // It ends with the session.
      }
    }
    if (this.watches.size === 0) this.disconnect();
  }

  private run(task: () => Promise<void>): Promise<void> {
    this.work = this.work.then(task).catch(error => this.log(`unexpected: ${String(error)}`));
    return this.work;
  }

  private synchronizeIn(millis: number): void {
    clearTimeout(this.timer);
    if (this.closed) return;
    this.timer = setTimeout(() => void this.run(() => this.synchronize()), millis);
  }

  /** Asks for every state there is and tells whoever knows an older one. */
  private async synchronize(): Promise<void> {
    if (this.closed || this.watches.size === 0) return;
    try {
      const opened = !this.changes;
      this.remote ??= await this.service();
      if (!this.remote) throw new Error('the broker serves no Conditions');
      if (opened) {
        for (const watch of this.watches) watch.revision = -1;
        this.read(this.remote.changes()[Symbol.asyncIterator]());
      }
      const states = new Map([...(await this.remote.getStates() ?? [])].map(state => [state.conditionId, state]));
      let soon = opened;
      for (const watch of [...this.watches]) {
        if (!await this.settle(this.remote, watch, states.get(this.remoteId(watch)))) soon = true;
      }
      this.retryMillis = 1_000;
      if (this.away) {
        this.away = false;
        this.log('the conditions at the broker can be asked again');
      }
      if (this.changes) this.synchronizeIn(soon ? SOON_MILLIS : REGULAR_MILLIS);
    } catch (error) {
      this.lost(error);
    }
  }

  /** @returns false if it has to be looked at again soon */
  private async settle(remote: Conditions, watch: Watch, state: ConditionState | undefined): Promise<boolean> {
    if (watch.own && (!state || !watch.declared)) {
      try {
        const answered = await remote.registerForSession(this.consumerId() ?? '', watch.own);
        watch.declared = true;
        this.tell(watch, answered);
      } catch (error) {
        const declared = error instanceof DdsrServiceError ? error.exception?.name : undefined;
        if (declared === NO_CONSUMER_SESSION) {
          this.say(watch, `waits for this client's session at the broker: ${(error as Error).message}`);
          this.unknown(watch);
          return false;
        }
        if (declared !== INVALID_CONDITION) throw error;
        // Not for good: the session may have had too many, or the broker may take none until it is set up otherwise.
        this.say(watch, `is refused by the broker, trying again: ${(error as Error).message}`);
        this.unknown(watch);
      }
      return true;
    }
    if (state) this.tell(watch, state);
    else if (!watch.own) this.missing(watch);
    return true;
  }

  /** Reads one connection's stream; what an earlier one still says is ignored. */
  private read(changes: AsyncIterator<ConditionState>): void {
    this.changes = changes;
    const current = (task: () => void) => void this.run(async () => {
      if (this.changes === changes) task();
    });
    void (async () => {
      try {
        for (let next = await changes.next(); !next.done; next = await changes.next()) {
          const state = next.value;
          current(() => this.heard(state));
        }
        current(() => this.lost(new Error('the stream of changes ended')));
      } catch (error) {
        current(() => this.lost(error));
      }
    })();
  }

  private heard(state: ConditionState): void {
    for (const watch of [...this.watches]) {
      if (this.remoteId(watch) !== state.conditionId) continue;
      if (watch.own && state.removed) {
        // Its session was gone for a moment; nobody took it back.
        watch.declared = false;
        this.synchronizeIn(0);
      } else {
        this.tell(watch, state);
      }
    }
  }

  private lost(why: unknown): void {
    this.disconnect();
    if (this.closed || this.watches.size === 0) return;
    if (this.retryMillis === 1_000) {
      this.log(`the conditions at the broker cannot be asked, trying again: ${String(why)}`);
    }
    this.away = true;
    for (const watch of [...this.watches]) this.unknown(watch);
    this.synchronizeIn(this.retryMillis);
    this.retryMillis = Math.min(LONGEST_RETRY_MILLIS, this.retryMillis * 2);
  }

  private disconnect(): void {
    clearTimeout(this.timer);
    const open = this.changes;
    this.changes = undefined;
    void open?.return?.().catch(() => undefined);
  }

  private remoteId(watch: Watch): string {
    return watch.own ? `${this.consumerId() ?? ''}/${watch.id}` : watch.id;
  }

  private tell(watch: Watch, state: ConditionState): void {
    const revision = Number(state.revision ?? 0);
    if (revision <= watch.revision) return;
    watch.revision = revision;
    if (state.known === false) {
      this.say(watch, 'cannot be said yet, the broker has just started');
      this.unknown(watch);
      return;
    }
    this.changed(watch, { id: watch.id, satisfied: state.satisfied === true, removed: state.removed === true, state });
  }

  /** The broker has no such condition. */
  private missing(watch: Watch): void {
    if (!watch.told) this.say(watch, 'is not registered at the broker yet');
    else if (!watch.told.removed) this.changed(watch, { id: watch.id, satisfied: false, removed: true });
  }

  private changed(watch: Watch, status: ConditionStatus): void {
    watch.told = status;
    watch.lost = false;
    watch.reported = undefined;
    this.safely(watch, () => watch.listener.changed(status));
  }

  private unknown(watch: Watch): void {
    if (!watch.told || watch.lost) return;
    watch.lost = true;
    this.safely(watch, () => watch.listener.unknown?.());
  }

  /** Once, until something else is to be said. */
  private say(watch: Watch, what: string): void {
    if (watch.reported === what) return;
    watch.reported = what;
    this.log(`the condition '${watch.id}' ${what}`);
  }

  private safely(watch: Watch, telling: () => void): void {
    // Unfollowed while something was under way: nobody wants it any more.
    if (!this.watches.has(watch)) return;
    try {
      telling();
    } catch (error) {
      this.log(`a listener of '${watch.id}' failed: ${String(error)}`);
    }
  }
}
