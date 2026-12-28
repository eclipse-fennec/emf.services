#!/usr/bin/env bash
# Copyright (c) 2026 Contributors to the Eclipse Foundation.
#
# This program and the accompanying materials are made
# available under the terms of the Eclipse Public License 2.0
# which is available at https://www.eclipse.org/legal/epl-2.0/
#
# SPDX-License-Identifier: EPL-2.0
#
# Load on the broker alone (S-1, S-2, S-5 and S-8 of docs/REVIEW.md):
#
#   itest/load/run-broker.sh [broker.jar]
#
# many contracts and implementations and a restart with them, many changes
# before many listeners, a restart with many nodes connected, and more
# callers than it serves. The broker gets a share of the CPU and a small
# heap. Never run by a workflow: the numbers belong to the machine.
#
#   LOAD_SIZES (100 1000 5000)  LOAD_LISTENERS (200)  LOAD_NODES (200)
#   LOAD_CALLERS (1000)  LOAD_JVM (-Xmx512m)  LOAD_CPUS (12,13)
#   LOAD_BROKER_PORT (18977)
set -euo pipefail
export LC_ALL=C
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
jar="$(realpath "${1:-$ROOT/org.eclipse.fennec.services.broker.rest/generated/distributions/executable/broker.jar}")"
port="${LOAD_BROKER_PORT:-18977}"; url="http://127.0.0.1:$port/ddsr/rest"
java="${JAVA_HOME:+$JAVA_HOME/bin/}java"
work="$(mktemp -d)"; broker=
stop() { [ -z "$broker" ] || { kill "$broker" 2>/dev/null || true; wait "$broker" 2>/dev/null || true; }; broker=; }
trap 'stop; [ -n "${LOAD_KEEP:-}" ] && echo "kept: $work" || rm -r "$work"' EXIT
start() {
  local from; from=$(date +%s%N)
  # shellcheck disable=SC2086
  (cd "$work" && exec env DDSR_HTTP_PORT="$port" DDSR_HTTP_HOST=127.0.0.1 DDSR_AUTH_MODE=none DDSR_PUBLIC_URL="$url" \
    taskset -c "${LOAD_CPUS:-12,13}" "$java" ${LOAD_JVM:--Xmx512m} -Dgosh.args=--nointeractive -jar "$jar") >>"$work/broker.log" 2>&1 &
  broker=$!
  for _ in $(seq 600); do
    [ "$(curl -s -m 5 -o /dev/null -w '%{http_code}' "$url/references?interface=Load0" || true)" = 200 ] && break; sleep 0.1
  done
  echo "the broker answers $(( ($(date +%s%N) - from) / 1000000 )) ms after its start"
}
load() { "$java" -Xmx1g "$ROOT/itest/load/BrokerLoad.java" "$url" "$@"; }
memory() {
  "${java%java}jcmd" "$broker" GC.run >/dev/null
  echo "heap after GC: $("${java%java}jcmd" "$broker" GC.heap_info | grep -oE 'used [0-9]+K' | head -1), threads $("${java%java}jcmd" "$broker" Thread.print | grep -c '^"'), snapshot $(du -k "$work/broker-state.xmi" | cut -f1) KB"
}

start; memory
known=0
for size in ${LOAD_SIZES:-100 1000 5000}; do
  echo "== S-1: $size contracts, one implementation each"
  load fill "$known" "$size"; known=$size
  load look "$known"; memory
  stop; start
done
echo "== S-2: 100 registrations per second before ${LOAD_LISTENERS:-200} listeners"
load change "${LOAD_LISTENERS:-200}" 100 10; memory
echo "== S-5: the broker restarts with ${LOAD_NODES:-200} nodes connected"
load nodes "${LOAD_NODES:-200}" 90 >"$work/nodes.txt" & nodes=$!
for _ in $(seq 300); do grep -q NODES "$work/nodes.txt" 2>/dev/null && break; sleep 0.2; done
stop; start; wait "$nodes"; cat "$work/nodes.txt"
echo "== S-8: ${LOAD_CALLERS:-1000} callers at once"
load flood "${LOAD_CALLERS:-1000}" 15; memory
kill -0 "$broker" && echo "the broker still runs; errors in its log: $(grep -cE 'SCHWERWIEGEND|SEVERE|OutOfMemory' "$work/broker.log" || true)"
