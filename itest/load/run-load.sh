#!/usr/bin/env bash
# Copyright (c) 2026 Contributors to the Eclipse Foundation.
#
# This program and the accompanying materials are made
# available under the terms of the Eclipse Public License 2.0
# which is available at https://www.eclipse.org/legal/epl-2.0/
#
# SPDX-License-Identifier: EPL-2.0
#
# One run of the RSA load over the REST flavor: a broker, a node that
# exports the Workload and a node that calls it, each in a container with
# a fixed share of the CPU. The broker only introduces the two.
#
#   itest/load/run-load.sh <label> <broker.jar or image> <directory with load-*.jar>
#
# Prints the driver's lines with the label in front and, behind them, the
# CPU time in microseconds the provider and the driver spent per answer.
# That and the answers per second compare two REST stacks; the high
# percentiles under full load mostly show the CPU limit at work. With
# LOAD_RESULTS the lines are added to that file as well.
#
# Settings and what is called: org.eclipse.fennec.services.examples.rsa.load/README.md.
# Never run by a workflow.
set -euo pipefail
export LC_ALL=C
label="$1"; broker="$2"; jars="$(cd "$3" && pwd)"
java_image="${LOAD_JAVA_IMAGE:-docker.io/library/eclipse-temurin:21-jre-noble}"
broker_port="${LOAD_BROKER_PORT:-18887}"; http_port="${LOAD_HTTP_PORT:-19095}"
jvm="${LOAD_JVM:--Xmx512m}"
n="emfsvc-load"
cleanup() { podman rm -fv -t 5 "$n-driver" "$n-provider" "$n-broker" >/dev/null 2>&1 || true; }
trap cleanup EXIT
cleanup

if [ -f "$broker" ]; then
  start=(-v "$(realpath "$broker"):/broker.jar:ro,z" -w /tmp "$java_image" java -Dgosh.args=--nointeractive -jar /broker.jar)
else
  start=("$broker")
fi
podman run -d --name "$n-broker" --network host --cpus 1 -e DDSR_AUTH_MODE=none -e DDSR_HTTP_PORT="$broker_port" \
  -e DDSR_HTTP_HOST=127.0.0.1 -e DDSR_PUBLIC_URL="http://localhost:$broker_port/ddsr/rest" "${start[@]}" >/dev/null
for _ in $(seq 120); do
  [ "$(curl -s -o /dev/null -w '%{http_code}' "http://localhost:$broker_port/ddsr/rest/catalog" || true)" = 200 ] && break; sleep 0.5
done

say() { echo -e "$1" | tee -a "${LOAD_RESULTS:-/dev/null}"; }
node() { # role cpus
  # shellcheck disable=SC2086
  podman run -d --name "$n-$1" --network host --cpus "$2" -v "$jars/load-$1.jar:/load.jar:ro,z" -w /tmp \
    -e LOAD_ROLE="$1" -e LOAD_WARMUP_SECONDS -e LOAD_SECONDS -e LOAD_CALLERS -e LOAD_CALLS \
    -e DDSR_BROKER_URL="http://localhost:$broker_port/ddsr/rest" -e RSA_HTTP_PORT="$http_port" \
    "$java_image" java $jvm -Dgosh.args=--nointeractive -jar /load.jar >/dev/null
}
cpu() { # role
  local path; path="$(podman inspect -f '{{.State.CgroupPath}}' "$n-$1")"
  awk '/^usage_usec/ { printf "%.2f", $2 / 1e6 }' "/sys/fs/cgroup$path/cpu.stat"
}
memory() { # role
  local path; path="$(podman inspect -f '{{.State.CgroupPath}}' "$n-$1")"
  awk '/^anon / { printf "%.0f", $2 / 1048576 }' "/sys/fs/cgroup$path/memory.stat"
}
each() { awk -v a="$1" -v b="$2" -v n="${3:-0}" 'BEGIN { if (n > 0) printf "%.0f", (b - a) * 1e6 / n; else printf "-" }'; }

node provider "${LOAD_PROVIDER_CPUS:-1.5}"
exported=
for _ in $(seq 80); do
  podman logs "$n-provider" 2>&1 | grep "announced Workload" >/dev/null && { exported=yes; break; }; sleep 0.5
done
[ -n "$exported" ] || { echo "the Workload was not exported within 40 s" >&2; podman logs "$n-provider" 2>&1 | tail -20 >&2; exit 1; }
p0="$(cpu provider)"; say "$label\tSTART\tprovider-cpu\t$p0"
node driver "${LOAD_DRIVER_CPUS:-4}"
d0=0
while IFS= read -r line; do
  case "$line" in LOAD*) ;; *) continue ;; esac
  p1="$(cpu provider)"; d1="$(cpu driver)"
  case "$line" in *WARM) p0="$p1"; d0="$d1"; continue ;; esac
  answers="$(cut -f4 <<<"$line")"
  say "$label\t${line#LOAD	}\t$(each "$p0" "$p1" "$answers")\t$(each "$d0" "$d1" "$answers")"
  p0="$p1"; d0="$d1"
  case "$line" in *DONE* | *FAILED*) break ;; esac
done < <(timeout "${LOAD_TIMEOUT:-300}" podman logs -f "$n-driver" 2>/dev/null)
say "$label\tMEMORY\tprovider-anon-mb\t$(memory provider)\tdriver-anon-mb\t$(memory driver)"
if [ -n "${LOAD_LOGS:-}" ]; then
  mkdir -p "$LOAD_LOGS"
  for role in broker provider driver; do podman logs "$n-$role" >"$LOAD_LOGS/$label-$role.log" 2>&1; done
fi
