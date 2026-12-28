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

const FIRST_RETRY_MILLIS = 5_000;
const LONGEST_RETRY_MILLIS = 60_000;

/**
 * Renews a consumer's session whenever it is asked to, and soon again
 * after a renewal the broker did not take: a broker that restarts serves
 * its events a moment before its sessions, and the interval is ten
 * minutes. The twin of the Java client's `SessionRenewal`.
 */
export class SessionRenewal {
  private retry: ReturnType<typeof setTimeout> | undefined;
  private failures = 0;
  private running = false;
  private asked = false;
  private stopped = false;

  /** @param renew says whether the broker took the session; does not throw */
  constructor(private readonly renew: () => Promise<boolean>) {}

  /** One at a time. Asked for while one is on its way, another follows: that one may have met the broker that went. */
  async now(): Promise<void> {
    this.asked = true;
    if (this.running) return;
    this.running = true;
    try {
      while (this.asked && !this.stopped) {
        this.asked = false;
        clearTimeout(this.retry);
        if (await this.renew()) {
          this.failures = 0;
        } else if (!this.stopped) {
          this.again();
        }
      }
    } finally {
      this.running = false;
    }
  }

  private again(): void {
    const pause = Math.min(FIRST_RETRY_MILLIS * 2 ** Math.min(this.failures++, 10), LONGEST_RETRY_MILLIS);
    this.retry = setTimeout(() => void this.now(), pause);
    // Node: a timer must not keep the process alive on its own.
    (this.retry as { unref?: () => void }).unref?.();
  }

  stop(): void {
    this.stopped = true;
    clearTimeout(this.retry);
  }
}
