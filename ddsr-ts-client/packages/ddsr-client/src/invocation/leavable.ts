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

/**
 * Values that can be left while somebody waits for the next one.
 *
 * `return()` of a plain async generator is queued behind the pending
 * `next()`, so a stream on which nothing happens would stay open for
 * good. Here `leave` is called first - it has to end the source, so that
 * the generator reaches its `finally` - and whoever still waits is told
 * that the iteration is over.
 */
export function leavable<T>(values: AsyncGenerator<T>, leave: () => void): AsyncIterableIterator<T> {
  const over: IteratorReturnResult<undefined> = { done: true, value: undefined };
  const waiting = new Set<(result: typeof over) => void>();
  let left = false;
  return {
    next() {
      if (left) return Promise.resolve(over);
      return new Promise<IteratorResult<T>>((resolve, reject) => {
        waiting.add(resolve);
        // Once left, nobody asks any more how it ended.
        values.next().finally(() => waiting.delete(resolve)).then(resolve, reject);
      });
    },
    return() {
      if (!left) {
        left = true;
        for (const resolve of waiting) resolve(over);
        waiting.clear();
        leave();
        stop(values);
      }
      return Promise.resolve(over);
    },
    [Symbol.asyncIterator]() {
      return this;
    },
  };
}

/**
 * Ends an iterator without waiting for it: a value may still be pending,
 * and a generator returns only after that. A cleanup that fails is said
 * and nothing more - nobody is left who could be told.
 */
export function stop(iterator: AsyncIterator<unknown> | undefined, log?: (message: string) => void): void {
  try {
    iterator?.return?.(undefined)
      ?.catch((failure: unknown) => log?.(`ending a stream failed: ${String(failure)}`));
  } catch (failure) {
    log?.(`ending a stream failed: ${String(failure)}`);
  }
}
