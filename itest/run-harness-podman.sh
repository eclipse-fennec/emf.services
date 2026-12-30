#!/usr/bin/env bash
# Copyright (c) 2026 Data In Motion and others.
# SPDX-License-Identifier: EPL-2.0
#
# The containerized variant of run-harness.sh (FR-P4 / D10): broker,
# providers and the TS probe run as podman containers with
# --network=host, so the localhost defaults of all configs apply
# unchanged. Podman is the vehicle, not a requirement — the host-process
# variant covers the same assertions.
#
# Secured by default, like the host variant (SECURITY.md §7a): Keycloak in
# a container, the broker in mode bearer, and every container calls it as
# a client of its own (itest/keycloak/auth.sh). HARNESS_AUTH=none runs it
# open.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="$ROOT/itest/work-podman"
# Where scenario Q's mosquitto with TLS listens; another one when 8883 is
# taken on this machine: MQTT_TLS_PORT=18883 ./itest/run-harness-podman.sh
MQTT_TLS_PORT="${MQTT_TLS_PORT:-8883}"
BROKER_URL="http://localhost:8887/ddsr/rest"
CONTAINERS=()
# shellcheck source=keycloak/auth.sh
. "$ROOT/itest/keycloak/auth.sh"

log() { printf '\n=== %s ===\n' "$*"; }
now_ms() { date +%s%3N; }

cleanup() {
  local rc=$?
  # A run that fails takes its containers with it, and with them the one
  # log that says why. Keep every log before removing anything; a
  # container a wait already dumped keeps that file (it has the thread
  # dump in it).
  if [ "$rc" -ne 0 ] && [ -d "$WORK" ]; then
    for c in "${CONTAINERS[@]:-}"; do
      [ -n "$c" ] || continue
      [ -e "$WORK/$c.timeout.log" ] && continue
      podman logs "$c" >"$WORK/$c.failed.log" 2>&1 || rm -f "$WORK/$c.failed.log"
    done
    echo "container logs of the failed run: $WORK/*.failed.log, *.timeout.log" >&2
  fi
  for c in "${CONTAINERS[@]:-}"; do
    podman rm -f -v "$c" >/dev/null 2>&1 || true
  done
  stop_keycloak
}
trap cleanup EXIT

# Thread dump into the container's log, then the log into the work
# directory and its end onto stderr — the file is gone with a CI runner,
# its end is what the job log can show.
dump_container() { # container
  local container="$1"
  podman exec "$container" kill -3 1 >/dev/null 2>&1 || true
  sleep 2
  podman logs "$container" >"$WORK/$container.timeout.log" 2>&1 || true
  echo "full log: $WORK/$container.timeout.log" >&2
  tail -40 "$WORK/$container.timeout.log" >&2 || true
}

wait_for_url() { # url timeout_s [container that should be answering]
  local url="$1" timeout="${2:-60}" container="${3:-}" waited=0
  until curl_broker -sf -o /dev/null "$url"; do
    sleep 0.5
    waited=$((waited + 1))
    # if/then, NOT `[ ] && { }`: the failing guard list would become the
    # loop's (and function's) exit status and set -e would kill the
    # script exactly when the wait SUCCEEDS.
    if [ "$waited" -ge $((timeout * 2)) ]; then
      echo "TIMEOUT waiting for $url" >&2
      last_answer "$url"
      if [ -n "$container" ]; then
        dump_container "$container"
      fi
      return 1
    fi
  done
}

wait_for_log() { # container pattern timeout_s
  local container="$1" pattern="$2" timeout="${3:-60}" waited=0
  local snapshot="$WORK/.$container.wait.log"
  # NOT `podman logs | grep -q`: grep -q exits on the first match, podman
  # logs then dies of SIGPIPE (141), and with pipefail the pipeline fails
  # EXACTLY when the pattern is found — the wait would never succeed on
  # containers with large logs. Capture to a file first, then grep.
  while :; do
    podman logs "$container" >"$snapshot" 2>&1 || true
    if grep -q "$pattern" "$snapshot"; then
      return 0
    fi
    sleep 0.5
    waited=$((waited + 1))
    if [ "$waited" -ge $((timeout * 2)) ]; then
      echo "TIMEOUT waiting for '$pattern' in $container" >&2
      dump_container "$container"
      return 1
    fi
  done
}

run_container() { # name image args...
  local name="$1" image="$2"; shift 2
  # Removed with its anonymous volumes, not --replace'd: that keeps them
  # behind, a dozen per run (#358).
  podman rm -f -v "$name" >/dev/null 2>&1 || true
  podman run -d --name "$name" --network=host "$@" "$image" >/dev/null
  CONTAINERS+=("$name")
}

# ---------------------------------------------------------------- build
log "gradle export + image build"
rm -rf "$WORK"; mkdir -p "$WORK"
# clean slate: leftovers from earlier runs would otherwise be replaced
# mid-scenario (e.g. a broker torn down while a provider activates)
podman rm -f -v ddsr-broker ddsr-payment-java ddsr-probe ddsr-provider-ts ddsr-client-java \
  ddsr-payment-f1 ddsr-payment-f2 ddsr-probe-f ddsr-payment-g1 ddsr-payment-g2 ddsr-probe-g \
  ddsr-rsa-export ddsr-rsa-import ddsr-rsa-export-amqp ddsr-rsa-import-amqp ddsr-rabbitmq \
  ddsr-rsa-export-json ddsr-rsa-import-json ddsr-rsa-export-n ddsr-rsa-nodes ddsr-mosquitto-n \
  ddsr-payment-h ddsr-probe-h ddsr-probe-mqtt-config ddsr-probe-j ddsr-giveup-mqtt ddsr-keepon-mqtt ddsr-probe-amqp-config ddsr-probe-u \
  ddsr-broker-mqtt ddsr-client-mqtt ddsr-payment-mqtt ddsr-provider-ts-mqtt ddsr-probe-mqtt >/dev/null 2>&1 || true
rm -f "$ROOT"/org.eclipse.fennec.services.broker.rest/generated/distributions/executable/broker.jar \
      "$ROOT"/org.eclipse.fennec.services.examples.payment/generated/distributions/executable/payment-provider.jar \
      "$ROOT"/org.eclipse.fennec.services.client.java/generated/distributions/executable/client.jar
rm -f "$ROOT"/org.eclipse.fennec.services.client.java/generated/distributions/executable/client-mqtt.jar \
      "$ROOT"/org.eclipse.fennec.services.examples.payment/generated/distributions/executable/payment-provider-mqtt.jar
# The RSA launches as well. The bnd export does not notice that a bundle
# of another project changed, so an export left over from an earlier
# run is taken as up to date — and the scenarios below would run the
# old RSA bundles against the new broker. The host variant has always
# deleted them; run on its own, this one did not.
rm -f "$ROOT"/org.eclipse.fennec.services.examples.rsa/generated/distributions/executable/rsa-example.jar \
      "$ROOT"/org.eclipse.fennec.services.examples.rsa.consumer/generated/distributions/executable/rsa-consumer.jar \
      "$ROOT"/org.eclipse.fennec.services.examples.rsa.nodes/generated/distributions/executable/rsa-nodes.jar
(cd "$ROOT" && ./gradlew build \
  :org.eclipse.fennec.services.broker.rest:export.broker \
  :org.eclipse.fennec.services.examples.payment:export.payment-provider \
  :org.eclipse.fennec.services.examples.payment:export.payment-provider-mqtt \
  :org.eclipse.fennec.services.client.java:export.client \
  :org.eclipse.fennec.services.client.java:export.client-mqtt \
  :org.eclipse.fennec.services.examples.rsa:export.rsa-example \
  :org.eclipse.fennec.services.examples.rsa.consumer:export.rsa-consumer \
  :org.eclipse.fennec.services.examples.rsa.nodes:export.rsa-nodes) >"$WORK/gradle.log" 2>&1 \
  || { tail -30 "$WORK/gradle.log"; exit 1; }

podman build -q -f "$ROOT/itest/containers/Containerfile.java" --build-arg JAR=broker.jar \
  -t ddsr/broker "$ROOT/org.eclipse.fennec.services.broker.rest/generated/distributions/executable/"
podman build -q -f "$ROOT/itest/containers/Containerfile.java" --build-arg JAR=payment-provider.jar \
  -t ddsr/payment-java "$ROOT/org.eclipse.fennec.services.examples.payment/generated/distributions/executable/"
podman build -q -f "$ROOT/itest/containers/Containerfile.java" --build-arg JAR=client.jar \
  -t ddsr/client-java "$ROOT/org.eclipse.fennec.services.client.java/generated/distributions/executable/"
podman build -q -f "$ROOT/itest/containers/Containerfile.java" --build-arg JAR=client-mqtt.jar \
  -t ddsr/client-mqtt "$ROOT/org.eclipse.fennec.services.client.java/generated/distributions/executable/"
podman build -q -f "$ROOT/itest/containers/Containerfile.java" --build-arg JAR=payment-provider-mqtt.jar \
  -t ddsr/payment-java-mqtt "$ROOT/org.eclipse.fennec.services.examples.payment/generated/distributions/executable/"
podman build -q -f "$ROOT/itest/containers/Containerfile.java" --build-arg JAR=rsa-example.jar \
  -t ddsr/rsa-example "$ROOT/org.eclipse.fennec.services.examples.rsa/generated/distributions/executable/"
podman build -q -f "$ROOT/itest/containers/Containerfile.java" --build-arg JAR=rsa-consumer.jar \
  -t ddsr/rsa-consumer "$ROOT/org.eclipse.fennec.services.examples.rsa.consumer/generated/distributions/executable/"
podman build -q -f "$ROOT/itest/containers/Containerfile.java" --build-arg JAR=rsa-nodes.jar \
  -t ddsr/rsa-nodes "$ROOT/org.eclipse.fennec.services.examples.rsa.nodes/generated/distributions/executable/"
# --network=host: the ONLY image whose build needs the network (corepack +
# pnpm install). Rootless podman 5.x defaults to pasta, which copies the
# host's /etc/resolv.conf into the build netns verbatim — on hosts resolving
# via the systemd-resolved stub (nameserver 127.0.0.53, e.g. the GitHub
# runners) that address is unreachable from inside, and every lookup dies as
# EAI_AGAIN. In the host netns the stub resolves as it does for the harness
# itself. podman 4.x with slirp4netns rewrote resolv.conf and did not need
# this, which is why the podman harness only started failing in CI.
podman build -q --network=host -f "$ROOT/itest/containers/Containerfile.ts" -t ddsr/ts "$ROOT/ddsr-ts-client/"

# --------------------------------------------------------------- broker
log "starting broker container"
if secured; then
  log "starting keycloak"
  start_keycloak
fi
# Unquoted $(…) on purpose here and below: the helpers print one -e and
# one NAME=value per line, none of them with a space.
# shellcheck disable=SC2046
run_container ddsr-broker ddsr/broker $(broker_auth_args)
wait_for_url "$BROKER_URL/catalog" 60 ddsr-broker
wait_for_broker_contracts
if secured; then
  ANON_STATUS=$(curl -s -o /dev/null -w '%{http_code}' "$BROKER_URL/catalog")
  [ "$ANON_STATUS" = 401 ] \
    || { echo "BROKER NOT SECURED: a call without a token answered $ANON_STATUS, expected 401"; exit 1; }
  echo "  ✓ broker-secured: a call without a token is 401"
  check_role_matrix
  check_domain "$(podman logs ddsr-broker 2>&1)"
fi
echo "broker up"

# ============================================================ Scenario A
log "Scenario A: Java provider (container) -> TS consumer (container)"
# shellcheck disable=SC2046
run_container ddsr-payment-java ddsr/payment-java $(client_args payment-java)
wait_for_log ddsr-payment-java "published payments-java" 150

# shellcheck disable=SC2046
podman rm -f -v ddsr-probe >/dev/null 2>&1 || true
podman run -d --name ddsr-probe --network=host $(client_args harness-probe-ts) \
  -e BROKER_URL="$BROKER_URL" -e EXPECT_LANG=java \
  -e EXPECT_ACCOUNT="$(secured && echo payment-java || true)" ddsr/ts harness-probe.ts >/dev/null
CONTAINERS+=(ddsr-probe)

wait_for_log ddsr-probe "PROBE_READY" 150
log "Scenario A: stopping the Java provider (podman stop = SIGTERM)"
podman stop -t 20 ddsr-payment-java >/dev/null
PROVIDER_EXIT_MS=$(now_ms)
podman logs ddsr-payment-java >"$WORK/payment-java.log" 2>&1

probe_rc=$(podman wait ddsr-probe)
podman logs ddsr-probe >"$WORK/probe-a.log" 2>&1
if [ "$probe_rc" != "0" ]; then
  echo "SCENARIO A FAILED"; cat "$WORK/probe-a.log"; exit 1
fi
UNREG_MS=$(grep -o 'UNREGISTERING_AT [0-9]*' "$WORK/probe-a.log" | awk '{print $2}')
if [ -z "$UNREG_MS" ] || [ "$UNREG_MS" -gt "$PROVIDER_EXIT_MS" ]; then
  echo "SCENARIO A FAILED: UNREGISTERING ($UNREG_MS) not before provider exit ($PROVIDER_EXIT_MS)"
  cat "$WORK/probe-a.log"; exit 1
fi
UNREG_REASON=$(grep -o 'UNREGISTERING_REASON [A-Z_-]*' "$WORK/probe-a.log" | awk '{print $2}')
if [ "$UNREG_REASON" != "WITHDRAWN" ]; then
  echo "SCENARIO A FAILED: UNREGISTERING reason is '$UNREG_REASON', expected WITHDRAWN (provider shutdown = withdraw)"
  cat "$WORK/probe-a.log"; exit 1
fi
if grep -q "withdraw failed" "$WORK/payment-java.log"; then
  echo "SCENARIO A FAILED: the Java provider's withdraw at deactivate failed (#50) — the consumer was only informed by the late shutdown path"
  grep -A2 "withdraw failed" "$WORK/payment-java.log" | head -6; exit 1
fi
echo "Scenario A OK: consumer informed $((PROVIDER_EXIT_MS - UNREG_MS)) ms before the provider was gone (reason $UNREG_REASON)"
grep -E '  [✓✗]' "$WORK/probe-a.log" || true

# ============================================================ Scenario B
log "Scenario B: TS provider (container) -> Java consumer (container)"
# shellcheck disable=SC2046
podman rm -f -v ddsr-provider-ts >/dev/null 2>&1 || true
podman run -d --name ddsr-provider-ts --network=host $(client_args ts-provider) \
  -e BROKER_URL="$BROKER_URL" -e SERVICE_URL="http://localhost:9090/payments" ddsr/ts >/dev/null
CONTAINERS+=(ddsr-provider-ts)
wait_for_log ddsr-provider-ts "published as reference" 120

# shellcheck disable=SC2046
run_container ddsr-client-java ddsr/client-java $(client_args java-client)
wait_for_log ddsr-client-java 'ts.charge(10.0, "EUR") =' 150
echo "Java consumer called the TS provider:"
podman logs ddsr-client-java 2>&1 | grep -E 'ts\.(getBalance|charge)'

# Cross-language origin (#132), checked here too: this run is the one
# that crosses real container boundaries, so it is the one where "the
# broker can say which system published this" actually means something.
TS_ORIGIN=$(curl_broker -sf "$BROKER_URL/references?interface=Payment" \
  | grep -o 'name="ddsr.origin" value="[^"]*"' | head -1)
if ! grep -q 'payments-ts-harness/' <<<"$TS_ORIGIN"; then
  echo "SCENARIO B FAILED: the TS provider's registration carries no origin of its own"
  echo "  got: ${TS_ORIGIN:-<nothing>}"
  exit 1
fi
echo "  ✓ ts-origin-reaches-the-broker: $TS_ORIGIN"

log "Scenario B: stopping the TS provider — FR-P3 order check"
podman stop -t 20 ddsr-provider-ts >/dev/null
ts_rc=$(podman wait ddsr-provider-ts)
podman logs ddsr-provider-ts >"$WORK/provider-ts.log" 2>&1
if [ "$ts_rc" != "0" ]; then
  echo "SCENARIO B FAILED: TS provider exited $ts_rc"; cat "$WORK/provider-ts.log"; exit 1
fi
grep -q 'unregistration confirmed by broker' "$WORK/provider-ts.log" \
  || { echo "SCENARIO B FAILED: no broker confirmation before endpoint stop"; cat "$WORK/provider-ts.log"; exit 1; }
# Read the answer first, look into it second — never `curl | grep -q`.
# grep -q leaves at its first match, curl then fails writing the rest
# (exit 23), and with pipefail the pipeline fails EXACTLY when the name
# is there: a check for presence fails on a hit, and a check for absence
# passes on one. Whether it happens depends on how the answer is
# chunked, so it shows as a run that is red once in a while.
LISTED=$(curl_broker -sf "$BROKER_URL/references?interface=Payment") \
  || { echo "SCENARIO B FAILED: the lookup after the withdraw did not answer"; exit 1; }
if grep -q 'payments-ts' <<<"$LISTED"; then
  echo "SCENARIO B FAILED: broker still lists payments-ts after withdraw"; exit 1
fi
echo "Scenario B OK: withdraw confirmed before endpoint stop; broker no longer lists payments-ts"

# ============================================================ Scenario C
log "Scenario C: MQTT wire proof (mosquitto container, TS transport over TCP)"
podman rm -f -v ddsr-mosquitto >/dev/null 2>&1 || true
podman run -d --name ddsr-mosquitto --network=host \
  -v "$ROOT/itest/containers/mosquitto.conf:/mosquitto/config/mosquitto.conf:ro,Z" \
  docker.io/library/eclipse-mosquitto:2 >/dev/null
CONTAINERS+=(ddsr-mosquitto)
# "running", not just the version: the banner is printed before the
# listener is open, and a broker that dies in between has printed it too.
wait_for_log ddsr-mosquitto "mosquitto version 2.* running" 60

# What the broker said belongs beside what the probe said: a probe that
# cannot connect does not know why.
scenario_c_failed() {
  echo "SCENARIO C FAILED"; cat "$WORK/mqtt-probe.log"
  echo "--- mosquitto ---"; podman logs ddsr-mosquitto 2>&1 | tail -40
  exit 1
}
podman run --rm --name ddsr-mqtt-probe --network=host \
  -e MQTT_URL="mqtt://localhost:1883" ddsr/ts mqtt-wire-probe.ts >"$WORK/mqtt-probe.log" 2>&1 \
  || scenario_c_failed
grep -q "MQTT_PROBE_OK" "$WORK/mqtt-probe.log" || scenario_c_failed
echo "Scenario C OK: broker-shaped event document delivered and decoded over real MQTT/TCP"

# ============================================================ Scenario D
log "Scenario D: Java MQTT wire proof (broker sink + client source over mosquitto TCP)"
# The broker is the SHIPPED image with one variable set — the same
# surface DEPLOYMENT.md documents, so this scenario fails if that
# surface ever stops working. There is no broker launch variant for
# MQTT: the bundles are in every launch and the URL wakes them.
#
# The client has no such surface, so it keeps its -mqtt variant with
# org.eclipse.fennec.services.itest.mqtt.config, which configures the
# client transport and points the eventSource reference at the MQTT
# source. Config as a BUNDLE on purpose: configurator.initial is
# parsed before the jakarta.json provider bundle starts ("Invalid
# JSON"), and JAVA_TOOL_OPTIONS strips the double quotes inline JSON
# would need.
podman rm -f -v ddsr-client-java ddsr-broker >/dev/null 2>&1 || true
# RabbitMQ before the broker: the broker publishes its events on every
# messaging broker it is configured for (#138), and the AMQP scenarios
# further down hear them there. Started here so that the broker finds
# it on its first attempt.
podman rm -f -v ddsr-rabbitmq >/dev/null 2>&1 || true
podman run -d --name ddsr-rabbitmq --network=host \
  docker.io/library/rabbitmq:4.1-alpine >/dev/null
CONTAINERS+=(ddsr-rabbitmq)
wait_for_log ddsr-rabbitmq "Server startup complete" 120
# The broker speaks MQTT 5 to mosquitto, and everything that hears its
# events from here on speaks 3.1.1 or is TypeScript (#138): a broker
# carries a message between the two versions, and what an event needs
# beyond its payload is in the envelope.
# shellcheck disable=SC2046
run_container ddsr-broker-mqtt ddsr/broker $(broker_auth_args) \
  -e DDSR_MQTT_URL=tcp://localhost:1883 -e DDSR_MQTT_VERSION=5 -e DDSR_AMQP_URL=amqp://localhost:5672
wait_for_url "$BROKER_URL/catalog" 60 ddsr-broker-mqtt
wait_for_broker_contracts
wait_for_log ddsr-broker-mqtt "event transport connected to tcp://localhost:1883" 60
wait_for_log ddsr-broker-mqtt "→ tcp://localhost:1883 over MQTT 5 connected" 30
wait_for_log ddsr-broker-mqtt "event transport connected to amqp://localhost:5672" 60

# shellcheck disable=SC2046
run_container ddsr-client-mqtt ddsr/client-mqtt $(client_args java-client)
# The subscription in place on mosquitto, not the transport activated:
# the connection comes up on its own time, and an event published
# before the subscription exists reaches nobody.
wait_for_log ddsr-client-mqtt "subscribed to ddsr/events/#" 90

# shellcheck disable=SC2046
run_container ddsr-payment-mqtt ddsr/payment-java $(client_args payment-java)
wait_for_log ddsr-payment-mqtt "published payments-java" 150
wait_for_log ddsr-client-mqtt "EVENT REGISTERED" 60

podman stop -t 20 ddsr-payment-mqtt >/dev/null
wait_for_log ddsr-client-mqtt "EVENT UNREGISTERING" 60

podman logs ddsr-client-mqtt >"$WORK/client-mqtt.log" 2>&1
# Ordering control. The client binds the transport its configuration
# names (eventSource.target against ddsr.event.transport), so there is
# one subscription and it is the MQTT one — no ranking contest, no
# greedy rebind, and no window between closing one stream and opening
# the next in which a published event reaches nobody. The check still
# reads the log rather than trusting that: the events must come after
# the MQTT subscription, and no SSE subscription may appear at all.
# `|| true` inside: "no SSE subscription at all" is the case this wants,
# and a grep without a match would otherwise end the script under
# pipefail. It used to find one only because the client started with
# defaults and subscribed over SSE before its configuration arrived;
# since the configuration stack starts first (slice 4), it never does.
mqtt_sub=$({ grep -n "subscribed to ddsr/events/#" "$WORK/client-mqtt.log" || true; } | tail -1 | cut -d: -f1)
sse_sub=$({ grep -n "subscribed to http" "$WORK/client-mqtt.log" || true; } | tail -1 | cut -d: -f1)
first_event=$({ grep -n "EVENT REGISTERED" "$WORK/client-mqtt.log" || true; } | head -1 | cut -d: -f1)
if [ -z "$mqtt_sub" ] || [ -n "$sse_sub" ] && [ "$sse_sub" -gt "$mqtt_sub" ]; then
  echo "SCENARIO D FAILED: events flowed over SSE, not MQTT (mqtt_sub=$mqtt_sub sse_sub=$sse_sub)"
  cat "$WORK/client-mqtt.log"; exit 1
fi
if [ -z "$first_event" ] || [ "$first_event" -lt "$mqtt_sub" ]; then
  echo "SCENARIO D FAILED: EVENT not after the MQTT subscription (event=$first_event mqtt_sub=$mqtt_sub)"
  cat "$WORK/client-mqtt.log"; exit 1
fi
grep -q "provider=payments-java" "$WORK/client-mqtt.log" \
  || { echo "SCENARIO D FAILED: event without provider payload"; cat "$WORK/client-mqtt.log"; exit 1; }
echo "Scenario D OK: Java lifecycle events delivered over real MQTT/TCP (REGISTERED + UNREGISTERING)"

# ============================================================ Scenario E
log "Scenario E: MQTT service flavor (A2 Etappe 2) — TS provider serves Payment over MQTT, probe invokes it"
# The TS provider announces BOTH flavors on one implementation (the DoD
# scenario's "same interface, different transports") and listens on the
# mosquitto container; the probe reads the broker address from the
# ANNOUNCED MessagingFlavor and calls getBalance over topics.
podman rm -f -v ddsr-payment-mqtt >/dev/null 2>&1 || true
# shellcheck disable=SC2046
podman rm -f -v ddsr-provider-ts-mqtt >/dev/null 2>&1 || true
podman run -d --name ddsr-provider-ts-mqtt --network=host $(client_args ts-provider) \
  -e BROKER_URL="$BROKER_URL" -e SERVICE_URL="http://localhost:9090/payments" \
  -e MQTT_URL="mqtt://localhost:1883" ddsr/ts >/dev/null
CONTAINERS+=(ddsr-provider-ts-mqtt)
wait_for_log ddsr-provider-ts-mqtt "published as reference" 120
wait_for_log ddsr-provider-ts-mqtt "serving Payment over MQTT" 30

# shellcheck disable=SC2046
podman rm -f -v ddsr-probe-mqtt >/dev/null 2>&1 || true
podman run -d --name ddsr-probe-mqtt --network=host $(client_args harness-probe-ts) \
  -e BROKER_URL="$BROKER_URL" -e EXPECT_LANG=typescript -e EXPECT_MQTT=1 \
  ddsr/ts harness-probe.ts >/dev/null
CONTAINERS+=(ddsr-probe-mqtt)
wait_for_log ddsr-probe-mqtt "PROBE_READY" 150

podman stop -t 20 ddsr-provider-ts-mqtt >/dev/null
probe_mqtt_rc=$(podman wait ddsr-probe-mqtt)
podman logs ddsr-probe-mqtt >"$WORK/probe-e.log" 2>&1
if [ "$probe_mqtt_rc" != "0" ]; then
  echo "SCENARIO E FAILED"; cat "$WORK/probe-e.log"; exit 1
fi
grep -q "✓ mqtt-flavor-announced" "$WORK/probe-e.log" \
  || { echo "SCENARIO E FAILED: provider did not announce the MessagingFlavor"; cat "$WORK/probe-e.log"; exit 1; }
grep -q "✓ mqtt-invoke-getBalance" "$WORK/probe-e.log" \
  || { echo "SCENARIO E FAILED: invocation over MQTT failed"; cat "$WORK/probe-e.log"; exit 1; }
echo "Scenario E OK: Payment invoked over the announced MQTT flavor (request/response via mosquitto)"
grep -E '  [✓✗] mqtt' "$WORK/probe-e.log" || true

# A TypeScript consumer iterates the stream the exported Ticker returns
# (scenarios I and R): container name, protocol, and the scenario to
# blame.
ticker_from_typescript() {
  local name="$1" protocol="$2" scenario="$3" rc
  # shellcheck disable=SC2046
  podman rm -f -v "$name" >/dev/null 2>&1 || true
  podman run -d --name "$name" --network=host $(client_args harness-probe-ts) \
    -e BROKER_URL="$BROKER_URL" -e TICKER_PROTOCOL="$protocol" \
    ddsr/ts ticker-probe.ts >/dev/null
  CONTAINERS+=("$name")
  rc=$(podman wait "$name")
  podman logs "$name" >"$WORK/$name.log" 2>&1
  if [ "$rc" != "0" ]; then
    echo "$scenario FAILED: the TypeScript consumer did not get the stream"; cat "$WORK/$name.log"; exit 1
  fi
  grep -q "ticks \[1, 2, 3\] — the stream ended" "$WORK/$name.log" \
    || { echo "$scenario FAILED: the stream did not reach TypeScript whole and in order"; cat "$WORK/$name.log"; exit 1; }
  grep -q "took \[1, 2, 3\] of forever and left" "$WORK/$name.log" \
    || { echo "$scenario FAILED: TypeScript did not take three of forever"; cat "$WORK/$name.log"; exit 1; }
  grep -q "slowly took 30 of 30 through a buffer of 4" "$WORK/$name.log" \
    || { echo "$scenario FAILED: a slow TypeScript caller lost values — no credit?"; cat "$WORK/$name.log"; exit 1; }
  # The beats every listener shares (#252): two TypeScript listeners at
  # once, the fast one hears every beat, the slow one skips to the latest.
  grep -q "heard 50 beats in a row" "$WORK/$name.log" \
    || { echo "$scenario FAILED: the fast TypeScript listener missed beats"; cat "$WORK/$name.log"; exit 1; }
  grep -qE "slowly heard 10 beats, skipped [1-9]" "$WORK/$name.log" \
    || { echo "$scenario FAILED: the slow TypeScript listener did not skip to the latest"; cat "$WORK/$name.log"; exit 1; }
}

# The Java consumer of a scenario heard fifty beats of the broadcast in a
# row (#252): container, log file, scenario.
beats_heard_in_java() {
  local container="$1" log="$2" scenario="$3"
  wait_for_log "$container" "heard .* beats" 60
  podman logs "$container" >"$log" 2>&1
  grep -q "heard 50 beats in a row" "$log" \
    || { echo "$scenario FAILED: the Java listener did not hear the beats in a row"; grep "RSA-Consumer" "$log"; exit 1; }
}

# The exporting framework stopped forever twice: once for the Java
# consumer that left, once for the TypeScript one.
forever_stopped_twice() {
  local container="$1" scenario="$2" waited=0 stops
  while :; do
    podman logs "$container" >"$WORK/.$container.stops.log" 2>&1 || true
    stops=$(grep -c "forever stopped after" "$WORK/.$container.stops.log" || true)
    [ "${stops:-0}" -ge 2 ] && return 0
    if [ "$waited" -ge 120 ]; then
      echo "$scenario FAILED: the provider stopped forever ${stops:-0} time(s), expected 2"
      grep "RSA-Example" "$WORK/.$container.stops.log"; exit 1
    fi
    sleep 0.5; waited=$((waited + 1))
  done
}

# ============================================================ Scenario I
log "Scenario I: RSA over MQTT — one framework exports, another binds it with @Reference"
# The proof #98 was written for. A plain OSGi service is exported over
# MQTT by one framework and bound by @Reference in another: no contract
# document, no endpoint code, no REST anywhere on the invocation path.
#
# Deliberately MQTT distribution with REST discovery — the pairing that
# shows the two halves are separate. The announcement is a publish to
# the DDSR broker as always; only the calls travel over mosquitto.
# shellcheck disable=SC2046
run_container ddsr-rsa-export ddsr/rsa-example $(client_args rsa-example) \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e RSA_EXPORT_FLAVORS=fennec.mqtt \
  -e RSA_EXPORT_CONFIGS=fennec.mqtt \
  -e RSA_MQTT_URL="tcp://localhost:1883" \
  -e RSA_MQTT_VERSION=5
wait_for_log ddsr-rsa-export "exported .* over MQTT" 150

# shellcheck disable=SC2046
run_container ddsr-rsa-import ddsr/rsa-consumer $(client_args rsa-example-consumer) \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e RSA_FLAVOR=fennec.mqtt \
  -e RSA_MQTT_URL="tcp://localhost:1883"
wait_for_log ddsr-rsa-import "RSA-Consumer" 150
# The Greeter's third method returns a Promise (osgi.async): the call
# comes back first, the greeting later.
wait_for_log ddsr-rsa-import "greeted later:" 60
# And the Ticker returns a stream (Parameter.delivery = STREAM): five
# answers to one call and the one that ends them, taken from this
# consumer's inbox on the reply tree the flavor names.
wait_for_log ddsr-rsa-import "ticks .* the stream ended" 60

podman logs ddsr-rsa-export >"$WORK/rsa-export.log" 2>&1
podman logs ddsr-rsa-import >"$WORK/rsa-import.log" 2>&1
grep -q "greetings so far, none of them local" "$WORK/rsa-import.log" \
  || { echo "SCENARIO I FAILED: the consumer never got an answer"; cat "$WORK/rsa-import.log"; exit 1; }
grep -q "ddsr/rpc/req/" "$WORK/rsa-export.log" \
  || { echo "SCENARIO I FAILED: the export did not listen on the request tree"; cat "$WORK/rsa-export.log"; exit 1; }
grep -q "asked to be greeted later — the call came back before the greeting" "$WORK/rsa-import.log" \
  || { echo "SCENARIO I FAILED: the Promise was not returned before its value"; grep "RSA-Consumer" "$WORK/rsa-import.log"; exit 1; }
grep -q "greeted later: Hello, RSA consumer, sorry to keep you waiting!" "$WORK/rsa-import.log" \
  || { echo "SCENARIO I FAILED: the Promise never resolved"; grep "RSA-Consumer" "$WORK/rsa-import.log"; exit 1; }
echo "  ✓ promise-over-mqtt: the call came back before the greeting, and the greeting arrived"
grep -q "ticks \[1, 2, 3, 4, 5\] — the stream ended" "$WORK/rsa-import.log" \
  || { echo "SCENARIO I FAILED: the stream did not arrive whole and in order"; grep "RSA-Consumer" "$WORK/rsa-import.log"; exit 1; }
echo "  ✓ stream-over-mqtt: five values in order, and the end of the stream"
# A stream that does not end by itself: the consumer takes three numbers
# and leaves, and closing its session is what stops the provider (#247).
wait_for_log ddsr-rsa-export "forever stopped after" 30
podman logs ddsr-rsa-export >"$WORK/rsa-export.log" 2>&1
podman logs ddsr-rsa-import >"$WORK/rsa-import.log" 2>&1
grep -q "took \[1, 2, 3\] of forever and left" "$WORK/rsa-import.log" \
  || { echo "SCENARIO I FAILED: the consumer did not take three of forever"; grep "RSA-Consumer" "$WORK/rsa-import.log"; exit 1; }
echo "  ✓ stream-cancel-over-mqtt: the caller left after three, and the provider's stream stopped"
beats_heard_in_java ddsr-rsa-import "$WORK/rsa-import.log" "SCENARIO I"
echo "  ✓ broadcast-over-mqtt: fifty beats in a row, heard in another framework"
# The same stream across the language border: a TypeScript consumer
# looks the derived contract up, reads STREAM off its return value and
# iterates what the Java service's PushStream brings.
ticker_from_typescript ddsr-ticker-ts MQTT "SCENARIO I"
echo "  ✓ stream-java-to-ts-over-mqtt: a PushStream iterated as an AsyncIterable"
echo "  ✓ stream-credit-ts-to-java-over-mqtt: thirty values through a buffer of four, the provider held back"
forever_stopped_twice ddsr-rsa-export "SCENARIO I"
echo "  ✓ stream-cancel-ts-to-java-over-mqtt: TypeScript left, and the Java service's stream stopped"
echo "  ✓ broadcast-java-to-ts-over-mqtt: one source, a fast listener heard every beat, a slow one skipped to the latest"
# Two MQTT versions on one call (#138): the exporting node serves over
# MQTT 5, the importing node calls over 3.1.1. The request's reply
# address and correlation are in the envelope, which is why neither has
# to know what the other speaks.
grep -q "fennec.services.provider\..* over MQTT 5 connected" "$WORK/rsa-export.log" \
  || { echo "SCENARIO I FAILED: the export did not serve over MQTT 5"; grep "DDSR-MSG" "$WORK/rsa-export.log"; exit 1; }
if grep -q "over MQTT 5" "$WORK/rsa-import.log"; then
  echo "SCENARIO I FAILED: the importing node was meant to speak MQTT 3.1.1"; exit 1
fi
echo "  ✓ mqtt-versions-mixed: served over MQTT 5, called over MQTT 3.1.1"
# The client of scenario D is still running, on the same mosquitto, and
# it hears events as this node does. With one client id for both, the
# broker took the older connection off the wire each time the other
# came back; each now has an id of its framework's.
if grep -q "client.events → .* lost its connection" "$WORK/rsa-import.log"; then
  echo "SCENARIO I FAILED: the importing node lost its event connection — two nodes on one MQTT client id?"
  grep "client.events" "$WORK/rsa-import.log"; exit 1
fi
# The same framework also asks to export the Ledger, whose interface says
# who may call it. This node has no issuer to check tokens against, so
# its MQTT flavor names no scheme and a guarded contract is not served
# there — refused, never served open. Scenario K serves it over MQTT
# with an issuer (#347).
if grep -q "exported Ledger" "$WORK/rsa-export.log"; then
  echo "SCENARIO I FAILED: a guarded contract was exported over MQTT"; exit 1
fi
grep -q "cannot check it" "$WORK/rsa-export.log" \
  || { echo "SCENARIO I FAILED: the guarded Ledger was not refused over MQTT"; cat "$WORK/rsa-export.log"; exit 1; }
echo "  ✓ guarded-contract-refused-over-mqtt: the Ledger is not served where no caller can be checked"
podman stop -t 20 ddsr-rsa-import >/dev/null 2>&1 || true
podman stop -t 20 ddsr-rsa-export >/dev/null 2>&1 || true
echo "Scenario I OK: an OSGi service exported over MQTT and bound by @Reference in another framework"

# ============================================================ Scenario O
log "Scenario O: one export over n flavors, and a node that calls over another flavor than it speaks (#349)"
# The exporting node names two export flavors: one admin and one
# distribution each, so the Greeter is served twice — over REST and over
# MQTT, one endpoint and one announced implementation per flavor. Two
# importing nodes hear the registry over REST. The first imports over REST
# and binds the REST endpoint. The second imports over MQTT only: its
# client asks the broker for MQTT and has the MQTT invoker, and the admin
# for fennec.mqtt binds no distribution — the downstream case of a node
# that speaks REST and calls a service offered over MQTT.
# shellcheck disable=SC2046
run_container ddsr-rsa-export-o ddsr/rsa-example $(client_args rsa-example) \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e RSA_EXPORT_FLAVORS=fennec.rest,fennec.mqtt \
  -e RSA_EXPORT_CONFIGS=fennec.rest,fennec.mqtt \
  -e RSA_MQTT_URL="tcp://localhost:1883"
wait_for_log ddsr-rsa-export-o "exported Greeter over REST" 150
wait_for_log ddsr-rsa-export-o "exported Greeter over MQTT" 60

# shellcheck disable=SC2046
run_container ddsr-rsa-import-o-rest ddsr/rsa-consumer $(client_args rsa-example-consumer) \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e DDSR_CONSUMER_ID=rsa-example-consumer
wait_for_log ddsr-rsa-import-o-rest "greetings so far, none of them local" 200
wait_for_log ddsr-rsa-import-o-rest "the stream ended" 60
wait_for_log ddsr-rsa-import-o-rest "heard 50 beats in a row" 60
podman stop -t 20 ddsr-rsa-import-o-rest >/dev/null 2>&1 || true

# shellcheck disable=SC2046
run_container ddsr-rsa-import-o-mqtt ddsr/rsa-consumer $(client_args rsa-example-consumer) \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e RSA_IMPORT_FLAVORS=fennec.mqtt \
  -e RSA_MQTT_URL="tcp://localhost:1883"
wait_for_log ddsr-rsa-import-o-mqtt "greetings so far, none of them local" 200

podman logs ddsr-rsa-import-o-rest >"$WORK/rsa-import-o-rest.log" 2>&1
podman logs ddsr-rsa-import-o-mqtt >"$WORK/rsa-import-o-mqtt.log" 2>&1
if grep -q "fennec.services.invoker\..* connected" "$WORK/rsa-import-o-rest.log"; then
  echo "SCENARIO O FAILED: the node importing over REST opened a messaging connection"; exit 1
fi
grep -q "ticks \[1, 2, 3, 4, 5\] — the stream ended" "$WORK/rsa-import-o-rest.log" \
  && grep -q "heard 50 beats in a row" "$WORK/rsa-import-o-rest.log" \
  || { echo "SCENARIO O FAILED: the node importing over REST did not hear the Ticker's stream and broadcast"
       grep -E "RSA-Consumer" "$WORK/rsa-import-o-rest.log" | tail -20; exit 1; }
podman logs ddsr-rsa-export-o >"$WORK/rsa-export-o.log" 2>&1
if grep -q "could not be written" "$WORK/rsa-export-o.log"; then
  echo "SCENARIO O FAILED: the exporting node could not write a value of a stream over REST"
  grep -m3 -A2 "could not be written" "$WORK/rsa-export-o.log"; exit 1
fi
echo "  ✓ export-over-two-flavors: the REST endpoint answered a node that imports over REST"
echo "  ✓ stream-over-rest: a derived stream and broadcast of scalars arrive over REST, a document per value"
grep -q "fennec.services.invoker\..* → tcp://localhost:1883 connected" "$WORK/rsa-import-o-mqtt.log" \
  || { echo "SCENARIO O FAILED: the node importing over MQTT did not call over MQTT";
       grep -E "DDSR|RSA-Consumer" "$WORK/rsa-import-o-mqtt.log" | tail -30; exit 1; }
grep -q "remote service admin for 'fennec.mqtt' ready — importing only" "$WORK/rsa-import-o-mqtt.log" \
  || { echo "SCENARIO O FAILED: the MQTT admin was not import-only"; grep "remote service admin" "$WORK/rsa-import-o-mqtt.log"; exit 1; }
if grep -q "client.events.*tcp://" "$WORK/rsa-import-o-mqtt.log"; then
  echo "SCENARIO O FAILED: the node was meant to hear the registry over REST"; exit 1
fi
echo "  ✓ import-over-another-flavor: heard the registry over REST, called the Greeter over MQTT"
podman stop -t 20 ddsr-rsa-import-o-mqtt >/dev/null 2>&1 || true
podman stop -t 20 ddsr-rsa-export-o >/dev/null 2>&1 || true
echo "Scenario O OK: one service exported over REST and MQTT, imported over each by the flavor a node asks for"

# ============================================================ Scenario R
log "Scenario R: RSA over AMQP — the same export and import, over RabbitMQ"
# Scenario I on the third transport (#138): the same plain OSGi service,
# exported over AMQP 0-9-1 by one framework and bound by @Reference in
# another. The call is published to the broker's topic exchange under a
# routing key; the answer comes back on the protocol's own reply-to, in
# a queue only the caller can read — no reply tree, no ACL convention.
#
# The importing node speaks AMQP and nothing else, so it hears the
# registry's events over AMQP as well (#138): the same event transport
# as over MQTT, with an amqp:// URL. It is started FIRST, and that is
# the proof — a node that is there before the service has nothing to
# find in a snapshot, so what makes it import is the REGISTERED event
# arriving on the routing key. The exporting node keeps the mixed
# pairing: it serves over AMQP and announces over REST.
# shellcheck disable=SC2046
run_container ddsr-rsa-import-amqp ddsr/rsa-consumer $(client_args rsa-example-consumer) \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e RSA_FLAVOR=fennec.amqp \
  -e RSA_AMQP_URL="amqp://localhost:5672"
wait_for_log ddsr-rsa-import-amqp "AMQP discovery ready" 150
wait_for_log ddsr-rsa-import-amqp "subscribed to ddsr.events.#" 90

# shellcheck disable=SC2046
run_container ddsr-rsa-export-amqp ddsr/rsa-example $(client_args rsa-example) \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e RSA_EXPORT_FLAVORS=fennec.amqp \
  -e RSA_EXPORT_CONFIGS=fennec.amqp \
  -e RSA_AMQP_URL="amqp://localhost:5672"
wait_for_log ddsr-rsa-export-amqp "exported .* over AMQP" 150
wait_for_log ddsr-rsa-import-amqp "RSA-Consumer" 150
wait_for_log ddsr-rsa-import-amqp "greeted later:" 60
# The same stream over AMQP, where the flavor names no place for
# answers: the connection takes many answers to one request itself.
wait_for_log ddsr-rsa-import-amqp "ticks .* the stream ended" 60

podman logs ddsr-rsa-export-amqp >"$WORK/rsa-export-amqp.log" 2>&1
podman logs ddsr-rsa-import-amqp >"$WORK/rsa-import-amqp.log" 2>&1
grep -q "greetings so far, none of them local" "$WORK/rsa-import-amqp.log" \
  || { echo "SCENARIO R FAILED: the consumer never got an answer"; cat "$WORK/rsa-import-amqp.log"; exit 1; }
grep -q "asked to be greeted later — the call came back before the greeting" "$WORK/rsa-import-amqp.log" \
  || { echo "SCENARIO R FAILED: the Promise was not returned before its value"; grep "RSA-Consumer" "$WORK/rsa-import-amqp.log"; exit 1; }
echo "  ✓ promise-over-amqp: the call came back before the greeting, and the greeting arrived"
grep -q "ticks \[1, 2, 3, 4, 5\] — the stream ended" "$WORK/rsa-import-amqp.log" \
  || { echo "SCENARIO R FAILED: the stream did not arrive whole and in order"; grep "RSA-Consumer" "$WORK/rsa-import-amqp.log"; exit 1; }
echo "  ✓ stream-over-amqp: five values in order, and the end of the stream"
wait_for_log ddsr-rsa-export-amqp "forever stopped after" 30
podman logs ddsr-rsa-export-amqp >"$WORK/rsa-export-amqp.log" 2>&1
podman logs ddsr-rsa-import-amqp >"$WORK/rsa-import-amqp.log" 2>&1
grep -q "took \[1, 2, 3\] of forever and left" "$WORK/rsa-import-amqp.log" \
  || { echo "SCENARIO R FAILED: the consumer did not take three of forever"; grep "RSA-Consumer" "$WORK/rsa-import-amqp.log"; exit 1; }
echo "  ✓ stream-cancel-over-amqp: the caller left after three, and the provider's stream stopped"
beats_heard_in_java ddsr-rsa-import-amqp "$WORK/rsa-import-amqp.log" "SCENARIO R"
echo "  ✓ broadcast-over-amqp: fifty beats in a row, heard in another framework"
# And from TypeScript, where the consumer brings the place for answers:
# a routing key of its own, bound to a queue only it reads.
ticker_from_typescript ddsr-ticker-ts-amqp AMQP "SCENARIO R"
echo "  ✓ stream-java-to-ts-over-amqp: a PushStream iterated as an AsyncIterable"
echo "  ✓ stream-credit-ts-to-java-over-amqp: thirty values through a buffer of four, the provider held back"
forever_stopped_twice ddsr-rsa-export-amqp "SCENARIO R"
echo "  ✓ stream-cancel-ts-to-java-over-amqp: TypeScript left, and the Java service's stream stopped"
echo "  ✓ broadcast-java-to-ts-over-amqp: one source, a fast listener heard every beat, a slow one skipped to the latest"
grep -q "under ddsr.rpc\." "$WORK/rsa-export-amqp.log" \
  || { echo "SCENARIO R FAILED: the export did not listen under a routing key"; cat "$WORK/rsa-export-amqp.log"; exit 1; }
# The guarded Ledger is asked to be exported here too, and for the same
# reason as over MQTT it is not: this node has no issuer to check with.
if grep -q "exported Ledger" "$WORK/rsa-export-amqp.log"; then
  echo "SCENARIO R FAILED: a guarded contract was exported over AMQP"; exit 1
fi
grep -q "cannot check it" "$WORK/rsa-export-amqp.log" \
  || { echo "SCENARIO R FAILED: the guarded Ledger was not refused over AMQP"; cat "$WORK/rsa-export-amqp.log"; exit 1; }
echo "  ✓ guarded-contract-refused-over-amqp: the Ledger is not served where no caller can be checked"
podman stop -t 20 ddsr-rsa-import-amqp >/dev/null 2>&1 || true
podman stop -t 20 ddsr-rsa-export-amqp >/dev/null 2>&1 || true
echo "Scenario R OK: an OSGi service exported over AMQP and bound by @Reference in another framework"

# ============================================================ Scenario S
log "Scenario S: the same call, encoded as JSON — the content type picks the resource"
# What a call is encoded in is not the transport's business: the payload
# is whatever Resource.save writes for the content type the flavor
# names, and the envelope says which (datacontenttype) and of what
# (dataschema). Here the exporting node says application/json, and the
# resource factory registered for it is emf.codec's. The consumer is
# told nothing — it reads the encoding off the announced flavor.
#
# The proof is that the call is answered at all: a node without a
# factory for the content type refuses to write or read the document,
# so an answer means both ends encoded and decoded JSON. And inside the
# envelope a JSON payload is a JSON value, not a string (#226).
# shellcheck disable=SC2046
run_container ddsr-rsa-export-json ddsr/rsa-example $(client_args rsa-example) \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e RSA_EXPORT_FLAVORS=fennec.amqp \
  -e RSA_EXPORT_CONFIGS=fennec.amqp \
  -e RSA_AMQP_URL="amqp://localhost:5672" \
  -e RSA_ENCODING=application/json
wait_for_log ddsr-rsa-export-json "exported .* over AMQP .* encoded as application/json" 150

# shellcheck disable=SC2046
run_container ddsr-rsa-import-json ddsr/rsa-consumer $(client_args rsa-example-consumer) \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e RSA_FLAVOR=fennec.amqp
# Wait for the answer itself, not for the first RSA-Consumer line: a
# first call that is retried logs "greet failed …, trying again" under
# the same prefix (#323). Five attempts of up to 30 s connect each, two
# seconds apart, fit in 200 s.
wait_for_log ddsr-rsa-import-json "greetings so far, none of them local" 200

podman logs ddsr-rsa-export-json >"$WORK/rsa-export-json.log" 2>&1
podman logs ddsr-rsa-import-json >"$WORK/rsa-import-json.log" 2>&1
grep -q "greetings so far, none of them local" "$WORK/rsa-import-json.log" \
  || { echo "SCENARIO S FAILED: the consumer never got an answer to a JSON call"; cat "$WORK/rsa-import-json.log"; exit 1; }
if grep -q "no encoding is registered" "$WORK/rsa-export-json.log" "$WORK/rsa-import-json.log"; then
  echo "SCENARIO S FAILED: a node had no resource factory for application/json"; exit 1
fi
podman stop -t 20 ddsr-rsa-import-json >/dev/null 2>&1 || true
podman stop -t 20 ddsr-rsa-export-json >/dev/null 2>&1 || true
echo "Scenario S OK: a call encoded as JSON by emf.codec, chosen by content type on both ends"

# ============================================================ Scenario K
log "Scenario K: RSA over REST, secured — the interface says who may call"
# The Ledger's interface carries @RolesAllowed("ledger-reader"), its
# record method @RolesAllowed("ledger-writer"), its version @PermitAll
# (SECURITY.md §6). Exported, that is the contract's requirement; the
# exporting node verifies tokens of its own audience (rsa-example); the
# importing node holds ledger-reader only and calls with its own token
# through a plain @Reference. Reading and the version go through, writing
# is refused with 403 — and a token minted for the broker is no use at
# the provider.
if secured; then
  # shellcheck disable=SC2046
  run_container ddsr-rsa-export-k ddsr/rsa-example $(client_args rsa-example) $(provider_args rsa-example) \
    -e DDSR_BROKER_URL="$BROKER_URL"
  wait_for_log ddsr-rsa-export-k "exported Ledger over REST" 150

  # shellcheck disable=SC2046
  run_container ddsr-rsa-import-k ddsr/rsa-consumer $(client_args rsa-example-consumer) \
    -e DDSR_BROKER_URL="$BROKER_URL"
  wait_for_log ddsr-rsa-import-k "ledger record" 150

  podman logs ddsr-rsa-import-k >"$WORK/rsa-import-k.log" 2>&1
  for expected in "ledger says ledger 1.0" "ledger balance of demo: 100.0" \
                  "ledger record refused, as it should be: HTTP 403"; do
    grep -q "$expected" "$WORK/rsa-import-k.log" \
      || { echo "SCENARIO K FAILED: no '$expected'"; cat "$WORK/rsa-import-k.log"; exit 1; }
  done
  echo "  ✓ permit-all: version answered without a role"
  echo "  ✓ role-held: balance read as ledger-reader"
  echo "  ✓ role-missing: record refused with 403"
  WRONG_AUDIENCE=$(curl -s -o /dev/null -w '%{http_code}' -X POST -H "Authorization: Bearer $(token_for harness)" \
    "http://localhost:9095/services/rsa-example/ledger/balance")
  [ "$WRONG_AUDIENCE" = 401 ] \
    || { echo "SCENARIO K FAILED: a broker token reached the provider with $WRONG_AUDIENCE, expected 401"; exit 1; }
  echo "  ✓ audience-separated: a token minted for the broker is 401 at the provider"
  podman stop -t 20 ddsr-rsa-import-k >/dev/null 2>&1 || true
  podman stop -t 20 ddsr-rsa-export-k >/dev/null 2>&1 || true
  echo "Scenario K OK: roles from the interface, held by the exporting node against the importing node's token"

  # The same Ledger over MQTT (#347): the exporting node promises
  # fennec.bearer over fennec.mqtt too, its flavor names the bearer
  # scheme, the importing node's token travels in the envelope of each
  # call and the Java dispatcher holds every operation to its role.
  # shellcheck disable=SC2046
  run_container ddsr-rsa-export-k-mqtt ddsr/rsa-example $(client_args rsa-example) $(provider_args rsa-example) \
    -e DDSR_BROKER_URL="$BROKER_URL" \
    -e RSA_EXPORT_FLAVORS=fennec.mqtt \
    -e RSA_EXPORT_CONFIGS=fennec.mqtt \
    -e RSA_MQTT_URL="tcp://localhost:1883"
  wait_for_log ddsr-rsa-export-k-mqtt "exported Ledger over MQTT" 150

  # shellcheck disable=SC2046
  run_container ddsr-rsa-import-k-mqtt ddsr/rsa-consumer $(client_args rsa-example-consumer) \
    -e DDSR_BROKER_URL="$BROKER_URL" \
    -e RSA_FLAVOR=fennec.mqtt \
    -e RSA_MQTT_URL="tcp://localhost:1883"
  wait_for_log ddsr-rsa-import-k-mqtt "ledger record" 150

  podman logs ddsr-rsa-import-k-mqtt >"$WORK/rsa-import-k-mqtt.log" 2>&1
  for expected in "ledger says ledger 1.0" "ledger balance of demo: 100.0" \
                  "ledger record refused, as it should be: .*record needs ledger-writer"; do
    grep -q "$expected" "$WORK/rsa-import-k-mqtt.log" \
      || { echo "SCENARIO K FAILED over MQTT: no '$expected'"; cat "$WORK/rsa-import-k-mqtt.log";
           podman logs ddsr-rsa-export-k-mqtt 2>&1 | tail -40; exit 1; }
  done
  echo "  ✓ mqtt: version and balance served, record refused with 403 — the token travelled in the envelope"
  podman stop -t 20 ddsr-rsa-import-k-mqtt >/dev/null 2>&1 || true
  podman stop -t 20 ddsr-rsa-export-k-mqtt >/dev/null 2>&1 || true
  echo "Scenario K OK over MQTT: the same roles, checked per call by the exporting node"
else
  echo "Scenario K skipped: a guarded export needs an issuer to verify against (HARNESS_AUTH=none)"
fi

# ============================================================ Scenario J
log "Scenario J: MQTT with no provider code — a factory configuration serves BindingProbe over topics"
# The twin of #84 on this transport (#25). The implementation is an
# ordinary OSGi service; the generic MQTT distribution reads the
# contract from a model document, subscribes per operation and
# announces what it serves. Nothing in the provider knows about Paho,
# topics or the envelope, and no code was generated for it either.
#
# The probe reads the announced MessagingFlavor and calls echo over
# mosquitto: the three arguments come back in the contract's order, so
# both ends read one document the same way.
# shellcheck disable=SC2046
run_container ddsr-probe-mqtt-config ddsr/payment-java-mqtt $(client_args payment-java) \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e PAYMENTS_PUBLIC_URL="http://localhost:9091/payments" \
  -e PAYMENTS_PUBLISH_BINDING_PROBE_MQTT=true \
  -e PAYMENTS_MQTT_URL="tcp://localhost:1883"
wait_for_log ddsr-probe-mqtt-config "serving BindingProbe generically on" 150
wait_for_log ddsr-probe-mqtt-config "published BindingProbe" 60

# shellcheck disable=SC2046
podman rm -f -v ddsr-probe-j >/dev/null 2>&1 || true
podman run -d --name ddsr-probe-j --network=host $(client_args harness-probe-ts) \
  -e BROKER_URL="$BROKER_URL" -e EXPECT_LANG=java -e EXPECT_MQTT_PROBE=1 \
  ddsr/ts harness-probe.ts >/dev/null
CONTAINERS+=(ddsr-probe-j)
wait_for_log ddsr-probe-j "PROBE_READY" 150
podman stop -t 20 ddsr-probe-mqtt-config >/dev/null 2>&1 || true
probe_j_rc=$(podman wait ddsr-probe-j)
podman logs ddsr-probe-j >"$WORK/probe-j.log" 2>&1
if [ "$probe_j_rc" != "0" ]; then
  echo "SCENARIO J FAILED"; cat "$WORK/probe-j.log"; exit 1
fi
grep -q "✓ mqtt-probe-flavor-announced" "$WORK/probe-j.log" \
  || { echo "SCENARIO J FAILED: the configuration announced no MessagingFlavor"; cat "$WORK/probe-j.log"; exit 1; }
grep -q "✓ mqtt-probe-echo" "$WORK/probe-j.log" \
  || { echo "SCENARIO J FAILED: the call over topics did not come back"; cat "$WORK/probe-j.log"; exit 1; }
echo "Scenario J OK: a contract served and announced over MQTT by configuration alone"
grep -E '  [✓✗] mqtt-probe' "$WORK/probe-j.log" || true

# ============================================================ Scenario P
log "Scenario P: who calls, over MQTT — the token travels in the envelope, the provider checks each operation (#345)"
# Scenario J with a guarded contract. The same generic distribution
# serves GuardedProbe over mosquitto by configuration alone; with an
# issuer configured, its flavor names a bearer scheme and echo asks for
# the role probe-caller. A caller sends a token for the flavor's audience
# in the envelope of the call, the Java provider verifies it and holds
# the operation to its requirement — the same decision REST makes
# (CallGuard, #346). Two TypeScript callers: one with the role is served,
# one without it is refused with 403 naming the role.
if secured; then
  # shellcheck disable=SC2046
  run_container ddsr-guarded-mqtt ddsr/payment-java-mqtt $(client_args payment-java) $(provider_args guarded-probe) \
    -e DDSR_BROKER_URL="$BROKER_URL" \
    -e PAYMENTS_PUBLIC_URL="http://localhost:9091/payments" \
    -e PAYMENTS_PUBLISH_GUARDED_PROBE_MQTT=true \
    -e PAYMENTS_GUARDED_MQTT_URL="tcp://localhost:1883"
  wait_for_log ddsr-guarded-mqtt "serving GuardedProbe generically on" 150
  wait_for_log ddsr-guarded-mqtt "published GuardedProbe" 60

  for who in served:guarded-probe-ts forbidden:harness-probe-ts; do
    expect=${who%%:*}; caller=${who#*:}
    # shellcheck disable=SC2046
    podman rm -f -v "ddsr-probe-p-$expect" >/dev/null 2>&1 || true
    podman run -d --name "ddsr-probe-p-$expect" --network=host $(client_args "$caller") \
      -e BROKER_URL="$BROKER_URL" -e EXPECT="$expect" \
      ddsr/ts guarded-probe.ts >/dev/null
    CONTAINERS+=("ddsr-probe-p-$expect")
    probe_p_rc=$(podman wait "ddsr-probe-p-$expect")
    podman logs "ddsr-probe-p-$expect" >"$WORK/probe-p-$expect.log" 2>&1
    if [ "$probe_p_rc" != "0" ]; then
      echo "SCENARIO P FAILED ($caller, expected $expect)"; cat "$WORK/probe-p-$expect.log"
      podman logs ddsr-guarded-mqtt 2>&1 | tail -40; exit 1
    fi
    grep -E '  [✓✗] ' "$WORK/probe-p-$expect.log" || true
  done
  podman logs ddsr-guarded-mqtt >"$WORK/guarded-mqtt.log" 2>&1
  grep -q "403 GuardedProbe/echo: harness-probe-ts lacks \[probe-caller\]" "$WORK/guarded-mqtt.log" \
    || { echo "SCENARIO P FAILED: the provider did not log the refusal"; tail -40 "$WORK/guarded-mqtt.log"; exit 1; }
  podman stop -t 20 ddsr-guarded-mqtt >/dev/null 2>&1 || true
  echo "Scenario P OK: over MQTT the provider verified the token from the envelope and held echo to its role"
else
  echo "Scenario P skipped: a per-call check needs an issuer to verify against (HARNESS_AUTH=none)"
fi

# ============================================================ Scenario Z
log "Scenario Z: a messaging connection that gives up withdraws what it served (#297)"
# BindingProbe served over mosquitto by configuration, as in J — once by
# a provider that gives up after two failed attempts, once by one that
# never does, each through an outage of its own (one implementation
# announced twice at once would be one registration, see F). The first
# says so (SEVERE), drops its condition, and its announcement withdraws
# the contract from the registry; the second keeps trying and is
# connected again once mosquitto is back, its contract still announced.
z_outage() {
  podman stop -t 5 ddsr-mosquitto >/dev/null
  sleep 1
}
z_mosquitto_back() {
  podman start ddsr-mosquitto >/dev/null
  wait_for_log ddsr-mosquitto "mosquitto version 2.* running" 60
}
# shellcheck disable=SC2046
run_container ddsr-giveup-mqtt ddsr/payment-java-mqtt $(client_args payment-java) \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e PAYMENTS_PUBLIC_URL="http://localhost:9091/payments" \
  -e PAYMENTS_PUBLISH_BINDING_PROBE_MQTT=true \
  -e PAYMENTS_MQTT_URL="tcp://localhost:1883" \
  -e DDSR_RECONNECT_MAX_ATTEMPTS=2 -e DDSR_RECONNECT_MAX_DELAY_SECONDS=1
wait_for_log ddsr-giveup-mqtt "published BindingProbe" 150
z_outage
wait_for_log ddsr-giveup-mqtt "gave up connecting to its broker" 90
wait_for_log ddsr-giveup-mqtt "BindingProbe is withdrawn: its messaging connection gave up" 30
wait_for_log ddsr-giveup-mqtt "withdrew BindingProbe" 60
z_mosquitto_back
podman stop -t 20 ddsr-giveup-mqtt >/dev/null 2>&1 || true

# shellcheck disable=SC2046
run_container ddsr-keepon-mqtt ddsr/payment-java-mqtt $(client_args payment-java) \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e PAYMENTS_PUBLIC_URL="http://localhost:9091/payments" \
  -e PAYMENTS_PUBLISH_BINDING_PROBE_MQTT=true \
  -e PAYMENTS_MQTT_URL="tcp://localhost:1883" \
  -e DDSR_RECONNECT_MAX_ATTEMPTS=0 -e DDSR_RECONNECT_MAX_DELAY_SECONDS=1
wait_for_log ddsr-keepon-mqtt "published BindingProbe" 150
z_outage
# Longer than the first one took to give up.
sleep 15
z_mosquitto_back
wait_for_log ddsr-keepon-mqtt "connected again" 90
keepon_log=$(podman logs ddsr-keepon-mqtt 2>&1)
case "$keepon_log" in
  *"gave up connecting"*|*"withdrew BindingProbe"*)
    echo "SCENARIO Z FAILED: the provider told never to give up gave up"; dump_container ddsr-keepon-mqtt; exit 1 ;;
esac
echo "Scenario Z OK: given up -> withdrawn; never giving up -> connected again"
podman stop -t 20 ddsr-keepon-mqtt >/dev/null 2>&1 || true

# ============================================================ Scenario U
log "Scenario U: AMQP with no provider code — the same configuration, an amqp:// broker, called from TypeScript"
# Scenario J on the other protocol (#138), and the first time the
# TypeScript track speaks AMQP on a real wire. The provider side is the
# same generic distribution with another model document and another
# broker URL: nothing in it is written for AMQP. The caller is the same
# TypeScript plugin built for AMQP — a routing key on the topic exchange
# instead of a topic, an exclusive queue instead of a subscription.
#
# The flavor names no place for answers, so the consumer says where it
# listens: a routing key of its own, bound to a queue only it reads.
# shellcheck disable=SC2046
run_container ddsr-probe-amqp-config ddsr/payment-java-mqtt $(client_args payment-java) \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e PAYMENTS_PUBLIC_URL="http://localhost:9091/payments" \
  -e PAYMENTS_PUBLISH_BINDING_PROBE_AMQP=true \
  -e PAYMENTS_AMQP_URL="amqp://localhost:5672"
wait_for_log ddsr-probe-amqp-config "serving BindingProbe generically on" 150
wait_for_log ddsr-probe-amqp-config "published BindingProbe" 60

# shellcheck disable=SC2046
podman rm -f -v ddsr-probe-u >/dev/null 2>&1 || true
podman run -d --name ddsr-probe-u --network=host $(client_args harness-probe-ts) \
  -e BROKER_URL="$BROKER_URL" -e EXPECT_LANG=java -e EXPECT_AMQP_PROBE=1 \
  ddsr/ts harness-probe.ts >/dev/null
CONTAINERS+=(ddsr-probe-u)
wait_for_log ddsr-probe-u "PROBE_READY" 150
podman stop -t 20 ddsr-probe-amqp-config >/dev/null 2>&1 || true
probe_u_rc=$(podman wait ddsr-probe-u)
podman logs ddsr-probe-u >"$WORK/probe-u.log" 2>&1
if [ "$probe_u_rc" != "0" ]; then
  echo "SCENARIO U FAILED"; cat "$WORK/probe-u.log"; exit 1
fi
grep -q "✓ amqp-probe-flavor-announced" "$WORK/probe-u.log" \
  || { echo "SCENARIO U FAILED: the configuration announced no AMQP flavor"; cat "$WORK/probe-u.log"; exit 1; }
grep -q "✓ amqp-probe-echo" "$WORK/probe-u.log" \
  || { echo "SCENARIO U FAILED: the call over AMQP did not come back"; cat "$WORK/probe-u.log"; exit 1; }
podman stop -t 20 ddsr-rabbitmq >/dev/null 2>&1 || true
echo "Scenario U OK: a contract served over AMQP by configuration alone, called from TypeScript"
grep -E '  [✓✗] amqp-probe' "$WORK/probe-u.log" || true
grep -E "RSA-Consumer" "$WORK/rsa-import.log" | tail -2

# ============================================================ Scenario Q
log "Scenario Q: MQTT over mutual TLS — the CN is the user, the ACL keeps answers apart"
# The same call as J, over a second mosquitto that demands a client
# certificate of a CA issued for this run and takes its CN as the user
# (SECURITY.md §7d). Its ACL is what the separate request and reply trees
# of #98 were made for: every certified node may call, the provider reads
# its requests and answers into any reply subtree, and a node reads only
# the answers under its own name. A node with a certificate is its CN on
# the reply topics — on both sides of the language border.
TLS_DIR="$WORK/tls"
"$ROOT/itest/tls/make-certs.sh" "$TLS_DIR" payment-java harness-probe-ts eavesdropper rsa-example rsa-devices
MQ="$WORK/mosquitto-tls"
mkdir -p "$MQ"
cp "$TLS_DIR/ca.crt" "$TLS_DIR/server.crt" "$TLS_DIR/server.key" \
   "$TLS_DIR/eavesdropper.crt" "$TLS_DIR/eavesdropper.key" "$MQ/"
# Test keys of this run only: mosquitto runs as its own user in the
# container and has to read them.
chmod 0644 "$MQ"/*
cat >"$MQ/mosquitto.conf" <<CONF
listener $MQTT_TLS_PORT
cafile /mosquitto/config/tls/ca.crt
certfile /mosquitto/config/tls/server.crt
keyfile /mosquitto/config/tls/server.key
require_certificate true
use_identity_as_username true
set_tcp_nodelay true
acl_file /mosquitto/config/tls/acl
CONF
cat >"$MQ/acl" <<'ACL'
# the provider reads the calls on its tree and answers into any reply subtree
user payment-java
topic read ddsr/rpc/binding-probe/+
topic read ddsr/rpc/binding-probe/+/session/#
topic write ddsr/rpc/binding-probe/+/reply/#

# every certified node may call, and reads only the answers under its own name
pattern write ddsr/rpc/+/+
pattern write ddsr/rpc/+/+/session/#
pattern read ddsr/rpc/+/+/reply/%u/#
ACL
podman rm -f -v ddsr-mosquitto-tls >/dev/null 2>&1 || true
podman run -d --name ddsr-mosquitto-tls --network=host -v "$MQ:/mosquitto/config/tls:ro,Z" \
  docker.io/library/eclipse-mosquitto:2 mosquitto -c /mosquitto/config/tls/mosquitto.conf >/dev/null
CONTAINERS+=(ddsr-mosquitto-tls)
wait_for_log ddsr-mosquitto-tls "mosquitto version 2" 60
wait_for_log ddsr-mosquitto-tls "Opening ipv4 listen socket on port $MQTT_TLS_PORT" 30

# Without a certificate there is no connection at all. The exit code does
# not tell: a client that was let in ends on its timeout as well. The log of
# mosquitto does, and the eavesdropper below shows how it reads.
podman exec ddsr-mosquitto-tls mosquitto_sub -h localhost -p $MQTT_TLS_PORT --cafile /mosquitto/config/tls/ca.crt \
  -i no-certificate -t 'ddsr/#' -W 5 >/dev/null 2>&1 || true

# A certified node that is neither caller nor provider listens to every
# answer; the ACL must leave it with nothing.
podman exec -d ddsr-mosquitto-tls sh -c 'mosquitto_sub -h localhost -p '"$MQTT_TLS_PORT"' \
  --cafile /mosquitto/config/tls/ca.crt --cert /mosquitto/config/tls/eavesdropper.crt \
  --key /mosquitto/config/tls/eavesdropper.key -i eavesdropper -t "ddsr/rpc/+/+/reply/#" -v \
  >/tmp/eavesdropper.out 2>&1'
# It must really be in: an empty output of a refused subscriber proves nothing.
wait_for_log ddsr-mosquitto-tls " as eavesdropper .*u'eavesdropper'" 30
MQ_LOG=$(podman logs ddsr-mosquitto-tls 2>&1)
if grep -q " as no-certificate " <<<"$MQ_LOG"; then
  echo "SCENARIO Q FAILED: mosquitto let a client in without a certificate"; exit 1
fi
echo "  ✓ tls: no connection without a certificate of the harness CA"

# shellcheck disable=SC2046
run_container ddsr-probe-mqtt-tls ddsr/payment-java-mqtt $(client_args payment-java) \
  -v "$TLS_DIR:/tls:ro,Z" \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e PAYMENTS_PUBLIC_URL="http://localhost:9091/payments" \
  -e PAYMENTS_PUBLISH_BINDING_PROBE_MQTT=true \
  -e PAYMENTS_MQTT_URL="ssl://localhost:$MQTT_TLS_PORT" \
  -e DDSR_TLS_KEYSTORE=/tls/payment-java.p12 -e DDSR_TLS_KEYSTORE_PASSWORD=changeit \
  -e DDSR_TLS_TRUSTSTORE=/tls/truststore.p12 -e DDSR_TLS_TRUSTSTORE_PASSWORD=changeit
wait_for_log ddsr-probe-mqtt-tls "serving BindingProbe generically on" 150
wait_for_log ddsr-probe-mqtt-tls "published BindingProbe" 60

# shellcheck disable=SC2046
podman rm -f -v ddsr-probe-q >/dev/null 2>&1 || true
podman run -d --name ddsr-probe-q --network=host $(client_args harness-probe-ts) \
  -v "$TLS_DIR:/tls:ro,Z" \
  -e BROKER_URL="$BROKER_URL" -e EXPECT_LANG=java -e EXPECT_MQTT_PROBE=1 \
  -e DDSR_CONSUMER_ID=harness-probe-ts \
  -e DDSR_TLS_KEYSTORE=/tls/harness-probe-ts.p12 -e DDSR_TLS_KEYSTORE_PASSWORD=changeit \
  -e DDSR_TLS_CA=/tls/ca.crt \
  ddsr/ts harness-probe.ts >/dev/null
CONTAINERS+=(ddsr-probe-q)
wait_for_log ddsr-probe-q "PROBE_READY" 150
podman stop -t 20 ddsr-probe-mqtt-tls >/dev/null 2>&1 || true
probe_q_rc=$(podman wait ddsr-probe-q)
podman logs ddsr-probe-q >"$WORK/probe-q.log" 2>&1
if [ "$probe_q_rc" != "0" ]; then
  echo "SCENARIO Q FAILED"; cat "$WORK/probe-q.log"; exit 1
fi
grep -q "ssl://localhost:$MQTT_TLS_PORT" "$WORK/probe-q.log" \
  || { echo "SCENARIO Q FAILED: BindingProbe was not announced on the TLS broker"; cat "$WORK/probe-q.log"; exit 1; }
grep -q "✓ mqtt-probe-echo" "$WORK/probe-q.log" \
  || { echo "SCENARIO Q FAILED: the call over mutual TLS did not come back"; cat "$WORK/probe-q.log"; exit 1; }
echo "  ✓ call: the Java provider served, the TypeScript consumer called and read its answer, both by certificate"
# It must have listened until now, and it writes what it holds when it ends.
podman exec ddsr-mosquitto-tls pkill -TERM mosquitto_sub \
  || { echo "SCENARIO Q FAILED: the eavesdropper was gone before the call was answered"
       podman exec ddsr-mosquitto-tls cat /tmp/eavesdropper.out; exit 1; }
for _ in $(seq 1 20); do
  podman exec ddsr-mosquitto-tls pgrep mosquitto_sub >/dev/null || break
  sleep 0.5
done
EAVESDROPPED=$(podman exec ddsr-mosquitto-tls sh -c 'cat /tmp/eavesdropper.out 2>/dev/null' | grep -c "/reply/" || true)
[ "$EAVESDROPPED" = 0 ] \
  || { echo "SCENARIO Q FAILED: a third certificate read $EAVESDROPPED answers addressed to somebody else"
       podman exec ddsr-mosquitto-tls cat /tmp/eavesdropper.out; exit 1; }
echo "  ✓ acl: a third certificate subscribed to every reply and received none"
podman stop -t 5 ddsr-mosquitto-tls >/dev/null 2>&1 || true
echo "Scenario Q OK: MQTT over mutual TLS — no connection without a certificate, the call by CN, answers kept apart"

# ============================================================ Scenario RN
log "Scenario RN: two RSA nodes in one framework, one of them only while there is a certificate (#397)"
# The Greeter is exported over REST and over MQTT, and the messaging
# broker lets nobody in without a certificate. One framework holds two
# consumer roles: "office" speaks REST and is there from the start,
# "devices" calls over MQTT and is written by the application when its
# certificate appears, and deleted when it goes. Office must not notice.
MN="$WORK/mosquitto-n"
RN="$WORK/rsa-nodes"
mkdir -p "$MN" "$RN"
chmod 0755 "$RN"
cp "$TLS_DIR/ca.crt" "$TLS_DIR/server.crt" "$TLS_DIR/server.key" "$MN/"
cat >"$MN/mosquitto.conf" <<CONF
listener $MQTT_TLS_PORT
cafile /mosquitto/config/tls/ca.crt
certfile /mosquitto/config/tls/server.crt
keyfile /mosquitto/config/tls/server.key
require_certificate true
use_identity_as_username true
set_tcp_nodelay true
CONF
chmod 0644 "$MN"/*
podman rm -f -v ddsr-mosquitto-n >/dev/null 2>&1 || true
podman run -d --name ddsr-mosquitto-n --network=host -v "$MN:/mosquitto/config/tls:ro,Z" \
  docker.io/library/eclipse-mosquitto:2 mosquitto -c /mosquitto/config/tls/mosquitto.conf >/dev/null
CONTAINERS+=(ddsr-mosquitto-n)
wait_for_log ddsr-mosquitto-n "Opening ipv4 listen socket on port $MQTT_TLS_PORT" 30

# shellcheck disable=SC2046
run_container ddsr-rsa-export-n ddsr/rsa-example $(client_args rsa-example) \
  -v "$TLS_DIR:/tls:ro,Z" \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e RSA_EXPORT_FLAVORS=fennec.rest,fennec.mqtt \
  -e RSA_EXPORT_CONFIGS=fennec.rest,fennec.mqtt \
  -e RSA_MQTT_URL="ssl://localhost:$MQTT_TLS_PORT" \
  -e DDSR_TLS_KEYSTORE=/tls/rsa-example.p12 -e DDSR_TLS_KEYSTORE_PASSWORD=changeit \
  -e DDSR_TLS_TRUSTSTORE=/tls/truststore.p12 -e DDSR_TLS_TRUSTSTORE_PASSWORD=changeit
wait_for_log ddsr-rsa-export-n "exported Greeter over REST" 150
wait_for_log ddsr-rsa-export-n "exported Greeter over MQTT" 60

# shellcheck disable=SC2046
run_container ddsr-rsa-nodes ddsr/rsa-nodes $(client_args rsa-example-consumer) \
  -v "$TLS_DIR:/tls:ro,Z" -v "$RN:/devices:ro,Z" \
  -e DDSR_BROKER_URL="$BROKER_URL" \
  -e DEVICES_CLIENT_ID="$(secured && echo rsa-devices)" -e DEVICES_CLIENT_SECRET="$(secured && echo rsa-devices-secret)" \
  -e DEVICES_KEYSTORE=/devices/devices.p12 \
  -e DEVICES_TRUSTSTORE=/tls/truststore.p12 \
  -e DEVICES_MQTT_URL="ssl://localhost:$MQTT_TLS_PORT"
wait_for_log ddsr-rsa-nodes "over \[fennec.rest\]: Hello" 150
podman logs ddsr-rsa-nodes >"$WORK/rsa-nodes.log" 2>&1
if grep -q "RSA consumer 'devices'\|fennec.services.invoker" "$WORK/rsa-nodes.log"; then
  echo "SCENARIO RN FAILED: something of the devices node was there before its certificate"; exit 1
fi
echo "  ✓ no-certificate-no-node: the office node calls over REST, and nothing of the devices node exists"

# Whole or not at all: the application looks for the file every second.
cp "$TLS_DIR/rsa-devices.p12" "$RN/devices.tmp"
chmod 0644 "$RN/devices.tmp"
mv "$RN/devices.tmp" "$RN/devices.p12"
wait_for_log ddsr-rsa-nodes "over \[fennec.mqtt\]: Hello" 60
echo "  ✓ node-with-its-certificate: the devices node came, imported the Greeter and called it over MQTT with mutual TLS"
rm -f "$RN/devices.p12"
wait_for_log ddsr-rsa-nodes "the Greeter over \[fennec.mqtt\] is gone" 30
sleep 5
podman logs ddsr-rsa-nodes >"$WORK/rsa-nodes.log" 2>&1
sed -n '/the Greeter over \[fennec.mqtt\] is gone/,$p' "$WORK/rsa-nodes.log" >"$WORK/rsa-nodes-after.log"
grep -q "over \[fennec.rest\]: Hello" "$WORK/rsa-nodes-after.log" \
  || { echo "SCENARIO RN FAILED: the office node stopped calling when the devices node went"; tail -30 "$WORK/rsa-nodes.log"; exit 1; }
if grep -q "over \[fennec.rest\] failed\|the Greeter over \[fennec.rest\] is gone" "$WORK/rsa-nodes.log"; then
  echo "SCENARIO RN FAILED: the office node noticed the other one"; grep "RSA-Nodes" "$WORK/rsa-nodes.log"; exit 1
fi
[ "$(grep -c "DDSR-Client\] activated" "$WORK/rsa-nodes.log")" = 2 ] \
  || { echo "SCENARIO RN FAILED: each node's client was meant to start once"; grep "activated" "$WORK/rsa-nodes.log"; exit 1; }
echo "  ✓ the-other-node-stays: REST calls went on, and each client was started exactly once"
podman stop -t 20 ddsr-rsa-nodes >/dev/null 2>&1 || true
podman stop -t 20 ddsr-rsa-export-n >/dev/null 2>&1 || true
podman stop -t 5 ddsr-mosquitto-n >/dev/null 2>&1 || true
echo "Scenario RN OK: two nodes in one framework, and one of them comes and goes with its certificate"

# ============================================================ Scenario F
log "Scenario F: same identity restarts on a new port -> MODIFIED in place, consumer follows"
# shellcheck disable=SC2046
run_container ddsr-payment-f1 ddsr/payment-java $(client_args payment-java)
wait_for_log ddsr-payment-f1 "published payments-java" 150
# shellcheck disable=SC2046
podman rm -f -v ddsr-probe-f >/dev/null 2>&1 || true
podman run -d --name ddsr-probe-f --network=host $(client_args harness-lifecycle-f) \
  -e BROKER_URL="$BROKER_URL" -e SCENARIO=F -e NEW_PORT=9092 ddsr/ts harness-probe-lifecycle.ts >/dev/null
CONTAINERS+=(ddsr-probe-f)
wait_for_log ddsr-probe-f "PROBE_READY" 150
# shellcheck disable=SC2046
run_container ddsr-payment-f2 ddsr/payment-java $(client_args payment-java) \
  -e PAYMENTS_HTTP_PORT=9092 -e PAYMENTS_PUBLIC_URL="http://localhost:9092/payments"
wait_for_log ddsr-payment-f2 "published payments-java" 150
probe_f_rc=$(podman wait ddsr-probe-f)
podman logs ddsr-probe-f >"$WORK/probe-f.log" 2>&1
if [ "$probe_f_rc" != "0" ]; then
  echo "SCENARIO F FAILED"; cat "$WORK/probe-f.log"; exit 1
fi
echo "Scenario F OK: MODIFIED in place, same reference id, consumer followed the endpoint"
grep -E '  [✓✗]' "$WORK/probe-f.log" || true
# second instance first — it owns the (modified) registration (see run-harness.sh)
podman stop -t 20 ddsr-payment-f2 >/dev/null
podman stop -t 20 ddsr-payment-f1 >/dev/null

# ============================================================ Scenario G
log "Scenario G: DEPRECATE_AND_DRAIN with two provider versions"
# shellcheck disable=SC2046
run_container ddsr-payment-g1 ddsr/payment-java $(client_args payment-java)
wait_for_log ddsr-payment-g1 "published payments-java" 150
# shellcheck disable=SC2046
podman rm -f -v ddsr-probe-g >/dev/null 2>&1 || true
podman run -d --name ddsr-probe-g --network=host $(client_args harness-lifecycle-g) \
  -e BROKER_URL="$BROKER_URL" -e SCENARIO=G ddsr/ts harness-probe-lifecycle.ts >/dev/null
CONTAINERS+=(ddsr-probe-g)
wait_for_log ddsr-probe-g "PROBE_READY" 150
# shellcheck disable=SC2046
run_container ddsr-payment-g2 ddsr/payment-java $(client_args payment-java) \
  -e PAYMENTS_HTTP_PORT=9092 -e PAYMENTS_PUBLIC_URL="http://localhost:9092/payments" \
  -e PAYMENTS_IMPL_VERSION=2.0.0 -e PAYMENTS_REPLACES_VERSION=1.0.0 -e PAYMENTS_UPDATE_POLICY=DEPRECATE_AND_DRAIN
wait_for_log ddsr-payment-g2 "published payments-java" 150
probe_g_rc=$(podman wait ddsr-probe-g)
podman logs ddsr-probe-g >"$WORK/probe-g.log" 2>&1
if [ "$probe_g_rc" != "0" ]; then
  echo "SCENARIO G FAILED"; cat "$WORK/probe-g.log"; exit 1
fi
echo "Scenario G OK: UPGRADE_AVAILABLE, drain on lease release, rebind to the successor"
grep -E '  [✓✗]' "$WORK/probe-g.log" || true
podman stop -t 20 ddsr-payment-g2 >/dev/null
podman stop -t 20 ddsr-payment-g1 >/dev/null

# ============================================================ Scenario H
# Provider liveness (#52): SIGKILL, no withdraw — see run-harness.sh.
log "Scenario H: provider dies without withdraw (SIGKILL) -> PROVIDER_LOST via heartbeat"
ARMED_BEFORE=$(podman logs ddsr-broker-mqtt 2>&1 | grep -c "provider liveness armed" || true)
# shellcheck disable=SC2046
run_container ddsr-payment-h ddsr/payment-java $(client_args payment-java) -e DDSR_PROVIDER_HEARTBEAT_SECONDS=2
wait_for_log ddsr-payment-h "published payments-java" 150
# shellcheck disable=SC2046
podman rm -f -v ddsr-probe-h >/dev/null 2>&1 || true
podman run -d --name ddsr-probe-h --network=host $(client_args harness-lifecycle-h) \
  -e BROKER_URL="$BROKER_URL" -e SCENARIO=H ddsr/ts harness-probe-lifecycle.ts >/dev/null
CONTAINERS+=(ddsr-probe-h)
wait_for_log ddsr-probe-h "PROBE_READY" 150
for _ in $(seq 1 60); do
  [ "$(podman logs ddsr-broker-mqtt 2>&1 | grep -c "provider liveness armed" || true)" -gt "$ARMED_BEFORE" ] && break
  sleep 0.5
done
[ "$(podman logs ddsr-broker-mqtt 2>&1 | grep -c "provider liveness armed" || true)" -gt "$ARMED_BEFORE" ] \
  || { echo "SCENARIO H FAILED: the broker does not supervise the provider that is to be killed"; exit 1; }
podman kill --signal KILL ddsr-payment-h >/dev/null
KILL_MS=$(now_ms)
probe_h_rc=$(podman wait ddsr-probe-h)
podman logs ddsr-probe-h >"$WORK/probe-h.log" 2>&1
if [ "$probe_h_rc" != "0" ]; then
  echo "SCENARIO H FAILED"; cat "$WORK/probe-h.log"; exit 1
fi
LOST_MS=$(grep -o 'LOST_AT [0-9]*' "$WORK/probe-h.log" | awk '{print $2}')
if [ -z "$LOST_MS" ]; then
  echo "SCENARIO H FAILED: no PROVIDER_LOST reached the consumer"; cat "$WORK/probe-h.log"; exit 1
fi
H_LATENCY_MS=$((LOST_MS - KILL_MS))
if [ "$H_LATENCY_MS" -gt 30000 ]; then
  echo "SCENARIO H FAILED: PROVIDER_LOST took $H_LATENCY_MS ms (heartbeat 2 s, expected < 30 s)"; exit 1
fi
echo "Scenario H OK: PROVIDER_LOST reached the consumer $H_LATENCY_MS ms after SIGKILL (heartbeat 2 s, two missed + sweep)"
grep -E '  [✓✗]' "$WORK/probe-h.log" || true

log "HARNESS (podman) PASSED (A + B + C + D + E + I + O + R + S + K + J + P + Z + U + Q + RN + F + G + H)"
