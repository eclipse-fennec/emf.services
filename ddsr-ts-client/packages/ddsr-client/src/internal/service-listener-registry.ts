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

import type { ServiceEvent, ServiceImplementation, ServiceInterface, ServiceProvider } from '@ddsr/model';
import type { DdsrServiceListener } from '../api/service-listener.js';
import type { DdsrEventSource, EventSubscription } from '../events/event-source.js';
import { toArray } from './emf-util.js';

interface Entry {
  interfaceName: string;
  filter: string | undefined;
  listener: DdsrServiceListener;
}

/**
 * Routes transport-delivered ServiceEvents to registered listeners —
 * the TS port of the Java client's ServiceListenerRegistry, with the
 * same rules:
 *
 * - Interest is per ServiceInterface.name; the stream is opened lazily
 *   on the first listener and closed on the last.
 * - A reference-id → interface-names map is maintained from lookup
 *   results (noteReference) and from self-contained REGISTERED events,
 *   so an UNREGISTERING that carries no interface info can still be
 *   routed to the right listeners.
 * - "Lieber überzustellen als verwerfen": when an event's interfaces
 *   cannot be determined at all, it is delivered to EVERY listener —
 *   over-delivery is recoverable, a silently dropped UNREGISTERING
 *   leaves a consumer bound to a dead service.
 * - On every (re)connect the snapshot refresh callback runs BEFORE
 *   events of that connection are delivered.
 */
export class ServiceListenerRegistry {
  private readonly entries: Entry[] = [];
  private readonly interfacesByReference = new Map<string, Set<string>>();
  /** What a lookup found and the listeners were not told of: only whoever asked knows it. */
  private readonly untold = new Set<string>();
  private eventSource: DdsrEventSource | undefined;
  private subscription: EventSubscription | undefined;
  /** Whether the stream is established right now, as the event source last said (#167). */
  private connected = false;
  private closed = false;
  private readonly onSnapshotRefresh: () => void | Promise<void>;
  private readonly log: (message: string) => void;

  constructor(
    eventSource: DdsrEventSource | undefined,
    onSnapshotRefresh: () => void | Promise<void>,
    log?: (message: string) => void
  ) {
    this.eventSource = eventSource;
    this.onSnapshotRefresh = onSnapshotRefresh;
    this.log = log ?? ((m) => console.error(`[ddsr-listeners] ${m}`));
  }

  /**
   * Register a listener for an interface. Returns an unsubscribe
   * function. Without an event source the registration is accepted and
   * silently non-delivering — a client that cannot stream should not
   * fail, it should just not notify.
   */
  add(interfaceName: string, filter: string | undefined, listener: DdsrServiceListener): () => void {
    const entry: Entry = { interfaceName, filter, listener };
    this.entries.push(entry);
    this.openIfNeeded();
    return () => {
      const at = this.entries.indexOf(entry);
      if (at < 0) return;
      this.entries.splice(at, 1);
      void this.closeIfUnused();
    };
  }

  /** Removes every registration of a listener. */
  remove(listener: DdsrServiceListener): void {
    for (let i = this.entries.length - 1; i >= 0; i--) {
      if (this.entries[i].listener === listener) this.entries.splice(i, 1);
    }
    void this.closeIfUnused();
  }

  /** A late-bound transport became available; open if listeners wait. */
  transportAvailable(eventSource: DdsrEventSource): void {
    this.eventSource = eventSource;
    this.openIfNeeded();
  }

  subscribedInterfaces(): string[] {
    return [...new Set(this.entries.map(e => e.interfaceName))];
  }

  /** Whether events are being heard right now. */
  isStreamConnected(): boolean {
    return this.connected;
  }

  /** Which transport carries the events, when the event source says. */
  eventTransport(): string | undefined {
    return this.eventSource?.transport;
  }

  /** The references this consumer currently knows for one interface. */
  referencesFor(interfaceName: string): string[] {
    const ids: string[] = [];
    for (const [id, names] of this.interfacesByReference) {
      if (names.has(interfaceName)) ids.push(id);
    }
    return ids;
  }

  /**
   * The reference ids this consumer currently knows from lookups —
   * exactly the acquisition list of the session protocol
   * (ACQUISITION.md §4).
   */
  knownReferenceIds(): string[] {
    return [...this.interfacesByReference.keys()];
  }

  /**
   * Stops claiming a reference this consumer no longer uses.
   *
   * The note is what the session protocol sends as an acquisition, so
   * dropping it is how a consumer lets go. Until this existed, the only
   * thing that ever removed a claim was the service going away — which
   * is the wrong way round for a drain, because a drain is waiting for
   * consumers to let go before it takes the service away.
   */
  forgetReference(referenceId: string | undefined): void {
    if (referenceId) {
      this.interfacesByReference.delete(referenceId);
      this.untold.delete(referenceId);
    }
  }

  /** Whether the listeners still have to be told that a reference is there. */
  isUntold(referenceId: string): boolean {
    return this.untold.has(referenceId);
  }

  /**
   * Remember which interfaces a reference serves (from lookup results).
   * Whoever listens for one of them is told with the next snapshot, unless
   * an event does so before: the lookup may have been somebody else's, such
   * as a call that failed while the stream was down and went to another
   * implementation.
   */
  noteReference(referenceId: string | undefined, interfaceNames: string[]): void {
    if (!referenceId || interfaceNames.length === 0) return;
    if (!this.interfacesByReference.has(referenceId)
      && this.entries.some(entry => interfaceNames.includes(entry.interfaceName))) {
      this.untold.add(referenceId);
    }
    this.interfacesByReference.set(referenceId, new Set(interfaceNames));
  }

  /**
   * Closes the stream regardless of remaining listeners, for good: this is
   * the client's shutdown, and a lookup still under way must not open it
   * again.
   */
  async close(): Promise<void> {
    this.closed = true;
    const sub = this.subscription;
    this.subscription = undefined;
    if (sub) await sub.close();
    this.connected = false;
  }

  onEvent(event: ServiceEvent): void {
    const affected = this.interfacesOf(event);
    for (const entry of [...this.entries]) {
      if (affected.size > 0 && !affected.has(entry.interfaceName)) continue;
      try {
        entry.listener(event);
      } catch (error) {
        this.log(`listener for '${entry.interfaceName}' failed: ${String(error)}`);
      }
    }
  }

  private openIfNeeded(): void {
    if (this.closed || this.subscription || this.entries.length === 0 || !this.eventSource) return;
    this.subscription = this.eventSource.open({
      onEvent: (event) => this.onEvent(event),
      onStreamEstablished: () => {
        this.connected = true;
        return this.onSnapshotRefresh();
      },
      onStreamLost: () => {
        this.connected = false;
      },
      // Dropped, not closed: the source has stopped already, and the
      // next listener must open a new stream rather than find this one.
      onStreamEnded: () => {
        this.connected = false;
        this.subscription = undefined;
      },
    });
  }

  private async closeIfUnused(): Promise<void> {
    if (this.entries.length > 0 || !this.subscription) return;
    const sub = this.subscription;
    this.subscription = undefined;
    await sub.close();
    this.connected = false;
  }

  /**
   * Determine the interfaces an event concerns. Prefer the event
   * document itself (self-contained REGISTERED/UNREGISTERING); fall
   * back to what was remembered for the reference id. REGISTERED
   * memoizes, UNREGISTERING forgets after reading.
   */
  private interfacesOf(event: ServiceEvent): Set<string> {
    const referenceId = event.reference?.id;
    if (referenceId && (event.type === 'REGISTERED' || event.type === 'UNREGISTERING' || event.type === 'RETIRED')) {
      this.untold.delete(referenceId);
    }
    const fromDocument = this.interfacesFromDocument(event);
    if (fromDocument.size > 0) {
      if (referenceId && (event.type === 'REGISTERED' || event.type === 'MODIFIED')) {
        this.interfacesByReference.set(referenceId, new Set(fromDocument));
      }
      if (referenceId && (event.type === 'UNREGISTERING' || event.type === 'RETIRED')) {
        this.interfacesByReference.delete(referenceId);
      }
      return fromDocument;
    }
    if (!referenceId) return new Set();
    const remembered = this.interfacesByReference.get(referenceId) ?? new Set<string>();
    if (event.type === 'UNREGISTERING' || event.type === 'RETIRED') {
      this.interfacesByReference.delete(referenceId);
    }
    return new Set(remembered);
  }

  private interfacesFromDocument(event: ServiceEvent): Set<string> {
    const names = new Set<string>();
    const provider = event.reference?.provider as ServiceProvider | undefined;
    if (!provider) return names;
    for (const impl of toArray<ServiceImplementation>(provider.implementations)) {
      for (const si of toArray<ServiceInterface>(impl.serviceInterfaces)) {
        const name = si?.name;
        if (name) names.add(name);
      }
    }
    return names;
  }
}
