#!/usr/bin/env bash
# Copyright (c) 2026 Data In Motion and others.
# SPDX-License-Identifier: EPL-2.0
#
# Cross-language harness (FR-P4, DECISIONS_PARITY D10).
#
# Scenario A: broker + JAVA provider  → TS consumer probe
#             (discovery, sd1 fingerprint incl. golden hash, all eight
#             property types, invocation, and the FR-P3 lifecycle order:
#             UNREGISTERING reaches the consumer before the provider
#             process is gone)
# Scenario B: broker + TS provider    → JAVA consumer (client.bndrun:
#             TsPaymentDebug calls getBalance + charge), then TS
#             provider shutdown: withdraw confirmed BEFORE the endpoint
#             stops, and the broker no longer lists the provider. The
#             Java consumer starts before the TS provider: the contract
#             outlived A's provider, the consumer waits and binds later.
# Scenario W: tags beside the broker (#275, #276): roles on the secured
#             broker; on an open one a provider brings tags (one carried
#             by itself, one filed and accepted), a contract and an
#             implementation are tagged and found, a rule over properties
#             tags, an administrator hears the changes as a broadcast,
#             consumers read through the facade /scoped/<tag> (#279), a
#             TypeScript consumer uses Tags through its stubs (#280), and
#             the tags survive a restart.
# Scenario CO: conditions beside the broker (#388): roles on the secured
#             broker; on an open one a Java component and a TypeScript
#             program wait for a condition of their own and for one with
#             OCL an administrator defined; both survive a restart of the
#             broker, and what belonged to a session ends with it.
# Scenario X: the Payment example, tagged (#281): PayPal (Java) and card
#             (TS, Payment and InstallmentPlan from one implementation)
#             bring their tags; find, a rule and the facade per tag.
# Scenario Y: OPA (decision) and APISIX (enforcement) in front of the tag
#             facade, grants as Keycloak groups mirroring the tag tree
#             (#282); secured and with podman only.
# Scenario V: a contract alone (#271), from TypeScript: added with
#             nothing behind it, looked up (none), served later, refused
#             removal while implemented, withdrawn (contract stays, a
#             call fails as unavailable), removed.
# Scenario LT: a TypeScript runtime calls what it serves itself (#341):
#             offered through a TSM registry, called in-process (traced
#             as LOCAL, the HTTP endpoint untouched), over the wire again
#             once the endpoint leaves the registry.
#
# Runs everything as host processes; see containers/ for the
# containerized variant. Secured by default (SECURITY.md §7a): the broker
# runs in mode bearer against a Keycloak realm in a podman container, and
# every process calls it with a client identity of its own — so podman is
# needed for that one container. HARNESS_AUTH=none runs the broker open,
# without Keycloak and without podman. Either way scenario N starts a
# second, open broker — the developer's path stays proven too — and
# scenario M a third one in mode mtls, with a CA issued for the run.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="$ROOT/itest/work"
TS="$ROOT/ddsr-ts-client"
BROKER_URL="http://localhost:8887/ddsr/rest"
PIDS=()
# The Model Atlas of scenario L, as it is published: the file image,
# configured from the environment and seeded from a mounted folder.
ATLAS_IMAGE="${ATLAS_IMAGE:-docker.io/eclipsefennec/model.atlas:file-snapshot}"
ATLAS_CONTAINER=ddsr-itest-atlas
ATLAS_PORT=18090
# Scenario Y: OPA decides, APISIX enforces, in front of the tag facade.
OPA_IMAGE="${OPA_IMAGE:-docker.io/openpolicyagent/opa:1.4.2}"
APISIX_IMAGE="${APISIX_IMAGE:-docker.io/apache/apisix:3.12.0-debian}"
OPA_CONTAINER=ddsr-itest-opa
APISIX_CONTAINER=ddsr-itest-apisix
# shellcheck source=keycloak/auth.sh
. "$ROOT/itest/keycloak/auth.sh"

log() { printf '\n=== %s ===\n' "$*"; }
now_ms() { date +%s%3N; }

cleanup() {
  for pid in "${PIDS[@]:-}"; do
    kill "$pid" 2>/dev/null || true
  done
  wait 2>/dev/null || true
  stop_keycloak
  podman rm -f -v "$ATLAS_CONTAINER" "$OPA_CONTAINER" "$APISIX_CONTAINER" >/dev/null 2>&1 || true
}
trap cleanup EXIT

wait_for_url() { # url timeout_s
  local url="$1" timeout="${2:-30}" waited=0
  until curl_broker -sf -o /dev/null "$url"; do
    sleep 0.5
    waited=$((waited + 1))
    if [ "$waited" -ge $((timeout * 2)) ]; then
      echo "TIMEOUT waiting for $url" >&2
      last_answer "$url"
      return 1
    fi
  done
}

wait_for_line() { # file pattern timeout_s
  local file="$1" pattern="$2" timeout="${3:-60}" waited=0
  until grep -q "$pattern" "$file" 2>/dev/null; do
    sleep 0.5
    waited=$((waited + 1))
    if [ "$waited" -ge $((timeout * 2)) ]; then
      echo "TIMEOUT waiting for '$pattern' in $file" >&2
      tail -20 "$file" >&2 || true
      return 1
    fi
  done
}

# Starts a jar in the background; the pid lands in LAST_PID. Deliberately
# NOT $(command substitution): that would fork a subshell and the PIDS
# bookkeeping (and thus the cleanup trap) would silently lose the child.
start_jar() { # name jar workdir [java]
  local name="$1" jar="$2" dir="$3"
  mkdir -p "$dir"
  # --nointeractive: without a TTY the gogo shell would otherwise stop
  # the framework right after startup.
  (cd "$dir" && exec "${4:-java}" -Dgosh.args=--nointeractive -jar "$jar") >"$WORK/$name.log" 2>&1 &
  LAST_PID=$!
  PIDS+=("$LAST_PID")
}

require_port_free() { # port
  # Not `ss | grep -q` under pipefail, for the reason scenario B gives:
  # a port that IS taken could read as free.
  if grep -q ":$1 " <<<"$(ss -ltn 2>/dev/null || true)"; then
    echo "port $1 is already in use — a stale process from an earlier run?" >&2
    ss -ltnp 2>/dev/null | grep ":$1 " >&2 || true
    exit 1
  fi
}

# ---------------------------------------------------------------- tools
# Node 24 with corepack for the TypeScript half: pnpm 11 does not start
# on Node 20, and a shell whose nvm default points at a version that is
# not installed has no node on its PATH at all. Checked before the build,
# so the failure is one line here and not a bare "corepack: command not
# found" in pnpm.log a minute later (same block as run-demo.sh).
if ! command -v corepack >/dev/null 2>&1; then
  NVM_DIR="${NVM_DIR:-$HOME/.nvm}"
  if [ -s "$NVM_DIR/nvm.sh" ]; then
    # nvm.sh is not written for `set -u`.
    set +u
    # shellcheck disable=SC1091
    . "$NVM_DIR/nvm.sh" >/dev/null 2>&1 || true
    nvm use --silent 24 >/dev/null 2>&1 || nvm use --silent node >/dev/null 2>&1 || true
    set -u
  fi
fi
command -v corepack >/dev/null 2>&1 \
  || { echo "no node/corepack on the PATH — the TypeScript half needs Node 24 (nvm install 24)" >&2; exit 1; }
NODE_MAJOR="$(node -p 'Number(process.versions.node.split(".")[0])')"
[ "$NODE_MAJOR" -ge 22 ] \
  || { echo "Node $(node --version) is too old — pnpm 11 needs Node 22+, the harness runs on 24 (nvm use 24)" >&2; exit 1; }
if secured; then
  command -v podman >/dev/null 2>&1 \
    || { echo "HARNESS_AUTH=bearer needs podman for Keycloak — install it, or run HARNESS_AUTH=none" >&2; exit 1; }
fi
echo "java: $(java -version 2>&1 | head -1)"
echo "auth: $HARNESS_AUTH"
# HARNESS_BROKER=sjrws runs every scenario against the broker with SJRWS in
# place of Jersey. It needs Java 25, everything else stays on the Java above.
HARNESS_BROKER="${HARNESS_BROKER:-jersey}"
case "$HARNESS_BROKER" in
  jersey)
    BROKER_JAVA=java
    BROKER_EXPORT=:org.eclipse.fennec.services.broker.rest:export.broker
    BROKER_JAR="$ROOT/org.eclipse.fennec.services.broker.rest/generated/distributions/executable/broker.jar" ;;
  sjrws)
    BROKER_JAVA="${JAVA_25_HOME:?HARNESS_BROKER=sjrws needs JAVA_25_HOME, the home of a Java 25}/bin/java"
    BROKER_EXPORT=:org.eclipse.fennec.services.broker.sjrws:export.broker-sjrws
    BROKER_JAR="$ROOT/org.eclipse.fennec.services.broker.sjrws/generated/distributions/executable/broker-sjrws.jar" ;;
  *) echo "HARNESS_BROKER is jersey or sjrws, not '$HARNESS_BROKER'" >&2; exit 1 ;;
esac
echo "broker: $HARNESS_BROKER, $("$BROKER_JAVA" -version 2>&1 | head -1)"
echo "node: $(node --version), pnpm: $(corepack pnpm --version)"

# ---------------------------------------------------------------- build
log "build + export"
rm -rf "$WORK"
mkdir -p "$WORK"
# The bnd export task embeds dependency bundles but its Gradle
# up-to-date check does not track them — delete the outputs so the
# export always re-runs against fresh workspace bundles.
rm -f "$BROKER_JAR" \
      "$ROOT"/org.eclipse.fennec.services.examples.payment/generated/distributions/executable/payment-provider.jar \
      "$ROOT"/org.eclipse.fennec.services.client.java/generated/distributions/executable/client.jar \
      "$ROOT"/org.eclipse.fennec.services.examples.rsa/generated/distributions/executable/rsa-example.jar \
      "$ROOT"/org.eclipse.fennec.services.examples.rsa.consumer/generated/distributions/executable/rsa-consumer.jar
(cd "$ROOT" && ./gradlew build \
  "$BROKER_EXPORT" \
  :org.eclipse.fennec.services.examples.payment:export.payment-provider \
  :org.eclipse.fennec.services.client.java:export.client \
  :org.eclipse.fennec.services.examples.rsa:export.rsa-example \
  :org.eclipse.fennec.services.examples.rsa.consumer:export.rsa-consumer) >"$WORK/gradle.log" 2>&1 \
  || { tail -30 "$WORK/gradle.log"; exit 1; }
PROVIDER_JAR="$ROOT/org.eclipse.fennec.services.examples.payment/generated/distributions/executable/payment-provider.jar"
CLIENT_JAR="$ROOT/org.eclipse.fennec.services.client.java/generated/distributions/executable/client.jar"
RSA_EXPORT_JAR="$ROOT/org.eclipse.fennec.services.examples.rsa/generated/distributions/executable/rsa-example.jar"
RSA_IMPORT_JAR="$ROOT/org.eclipse.fennec.services.examples.rsa.consumer/generated/distributions/executable/rsa-consumer.jar"
ls "$BROKER_JAR" "$PROVIDER_JAR" "$CLIENT_JAR" "$RSA_EXPORT_JAR" "$RSA_IMPORT_JAR" >/dev/null

(cd "$TS" && corepack pnpm install --frozen-lockfile && corepack pnpm -r build) >"$WORK/pnpm.log" 2>&1 \
  || { tail -30 "$WORK/pnpm.log"; exit 1; }

# --------------------------------------------------------------- broker
if secured; then
  log "starting keycloak"
  start_keycloak
fi

log "starting broker"
require_port_free 8887
require_port_free 9091
require_port_free 9090
as_broker start_jar broker "$BROKER_JAR" "$WORK/broker" "$BROKER_JAVA"
BROKER_PID=$LAST_PID
wait_for_url "$BROKER_URL/catalog" 60
wait_for_broker_contracts
echo "broker up (pid $BROKER_PID)"
# #321: the broker launch carries the OCL engine, so the validation gate is
# armed before the broker takes anything in - including its own contracts,
# which it announces right after start. A broker that published in the
# window before the engine's delegate arrived logged this once.
if grep -q "invariants are NOT checked" "$WORK/broker.log"; then
  echo "BROKER UNCHECKED: it took documents in before the OCL delegate was there (#321)"
  exit 1
fi
echo "  ✓ invariants-armed: the broker checked the model's invariants from its first publish on"
if secured; then
  # The other half of the proof: secured means a caller without a token is
  # turned away, not merely that a caller with one gets in.
  ANON_STATUS=$(curl -s -o /dev/null -w '%{http_code}' "$BROKER_URL/catalog")
  [ "$ANON_STATUS" = 401 ] \
    || { echo "BROKER NOT SECURED: a call without a token answered $ANON_STATUS, expected 401"; exit 1; }
  echo "  ✓ broker-secured: a call without a token is 401"
  check_role_matrix
  check_domain "$(cat "$WORK/broker.log")"
fi

# A raw tap on the event stream, opened before anything publishes: no
# SDK, no model, just what a curl sees. The envelope is a cross-language
# contract (#101), and the honest proof that it is on the wire is one
# that reads the wire.
curl_broker -sN --max-time 300 -H 'Accept: text/event-stream' "$BROKER_URL/events" \
  >"$WORK/sse-tap.log" 2>&1 &
SSE_TAP_PID=$!
PIDS+=("$SSE_TAP_PID")

# ============================================================ Scenario A
log "Scenario A: Java provider -> TS consumer"
# Only this scenario's provider also announces BindingProbe: its one
# operation carries three arguments in three different places, and the
# probe checks that the consumer put them where the flavor says (#74).
# Nothing in the provider bundle publishes it — the variable reaches a
# factory configuration of the generic distribution, which serves the
# contract AND announces it from the same document (#84). A provider
# that is a configuration and a service, with no code of its own.
export PAYMENTS_PUBLISH_BINDING_PROBE=true
# And PersonStore, whose argument and result are MODELS and whose
# contract declares protobuf (#100). Same mechanism as the probe: a
# factory configuration of the generic distribution serves it and
# announces it from the same document, with no endpoint code anywhere.
export PAYMENTS_PUBLISH_PERSON_STORE=true
as_client payment-java start_jar payment-java "$PROVIDER_JAR" "$WORK/payment-java"
unset PAYMENTS_PUBLISH_BINDING_PROBE
unset PAYMENTS_PUBLISH_PERSON_STORE
PROVIDER_PID=$LAST_PID
wait_for_line "$WORK/payment-java.log" "published payments-java" 60

# --------------------------------------------------- the frame on the wire
wait_for_line "$WORK/sse-tap.log" "specversion" 60
SSE_FRAME=$(grep -m1 '^data: ' "$WORK/sse-tap.log" | sed 's/^data: //')
for expected in '"specversion":"1.0"' \
                '"type":"org.eclipse.fennec.services.broadcast"' \
                '"datacontenttype":"application/xml"' \
                '"data":'; do
  case "$SSE_FRAME" in
    *"$expected"*) ;;
    *) echo "SCENARIO A FAILED: the SSE frame carries no $expected"; echo "$SSE_FRAME"; exit 1 ;;
  esac
done
# The events are BrokerEvents.events(), a broadcast (#252): every value is
# a 'value' event, its data the CloudEvent the broadcast is over messaging.
grep -q "^event: value" "$WORK/sse-tap.log" \
  || { echo "SCENARIO A FAILED: the SSE stream carries no value of the broadcast"; exit 1; }
grep -q "ServiceInvocationResult" "$WORK/sse-tap.log" \
  || { echo "SCENARIO A FAILED: the broadcast's value is not a result"; exit 1; }
echo "  ✓ sse-frame-is-a-cloud-event: $(echo "$SSE_FRAME" | cut -c1-96)…"

(cd "$TS/examples/payment" && export_client harness-probe-ts \
  && EXPECT_ACCOUNT="$(secured && echo payment-java || true)" \
    BROKER_URL="$BROKER_URL" EXPECT_LANG=java EXPECT_BINDINGS=1 corepack pnpm exec tsx harness-probe.ts) \
  >"$WORK/probe-a.log" 2>&1 &
PROBE_PID=$!
PIDS+=("$PROBE_PID")

wait_for_line "$WORK/probe-a.log" "PROBE_READY" 90
# The payload model PersonStore pins (#256): the broker keeps it under
# exactly the fingerprint fennec EMF generated for the package - read from
# the generated configurator, so a model change needs no edit here. A
# provider that handed in a document with hrefs out of itself would make
# the broker hash proxies and keep it under another one.
EXAMPLE_FP=$(grep -o 'fp1:[0-9a-f]*' "$ROOT/org.eclipse.fennec.services.examples.model/src/org/eclipse/fennec/services/examples/model/ddsrexample/configuration/DDSRExampleEPackageConfigurator.java" | head -1)
grep -q "payload model http://geckoprojects.org/ddsr/example kept as $EXAMPLE_FP" "$WORK/broker.log" \
  || { echo "SCENARIO A FAILED: the broker did not keep the example model as $EXAMPLE_FP"
       grep "payload model" "$WORK/broker.log"; exit 1; }
echo "  ✓ payload-model-fingerprint: the broker keeps the example model as fennec EMF generated it ($EXAMPLE_FP)"

# --------------------------------------------------- Scenario P (protobuf)
log "Scenario P: Java provider -> Java consumer, body encoded as protobuf"
# The one call in this harness whose payload is neither XMI nor
# hand-rolled JSON. PersonStore takes a Person and returns a Person, and
# its contract says consumes/produces = application/x-protobuf (#100);
# nothing in the provider or the consumer mentions an encoding.
#
# Java on both ends on purpose: the TypeScript track has no
# protobuf-to-EMF binding, so this contract is one a TS consumer cannot
# read. That is why it runs here, while the Java provider from scenario
# A is still up, and not as a cross-language scenario.
as_client java-client start_jar client-protobuf "$CLIENT_JAR" "$WORK/client-protobuf"
PROTOBUF_CLIENT_PID=$LAST_PID
wait_for_line "$WORK/client-protobuf.log" "travelled as protobuf" 90
grep -E "\[DDSR-Protobuf\]" "$WORK/client-protobuf.log" | tail -2
kill "$PROTOBUF_CLIENT_PID" 2>/dev/null || true
wait "$PROTOBUF_CLIENT_PID" 2>/dev/null || true
echo "  ✓ protobuf-invocation: a modelled argument and result travelled in the declared encoding"

log "Scenario A: stopping the Java provider (SIGTERM)"
kill "$PROVIDER_PID"
wait "$PROVIDER_PID" 2>/dev/null || true
PROVIDER_EXIT_MS=$(now_ms)

if ! wait "$PROBE_PID"; then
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
log "Scenario B: TS provider -> Java consumer"
# The Java provider of A is gone, its contract is not (#271): a contract
# stands on its own and outlives its implementations. The Java consumer
# starts now, before anything implements Payment again — it finds the
# contract with no provider, waits, and binds when the TS provider below
# arrives.
CATALOG=$(curl_broker -sf "$BROKER_URL/catalog/Payment") \
  || { echo "SCENARIO B FAILED: Payment left the catalog with its last implementation"; exit 1; }
grep -q 'name="Payment"' <<<"$CATALOG" \
  || { echo "SCENARIO B FAILED: the catalog does not answer with Payment"; echo "$CATALOG"; exit 1; }
NOBODY=$(curl_broker -sf "$BROKER_URL/references?interface=Payment") \
  || { echo "SCENARIO B FAILED: a lookup of a contract nobody implements did not answer"; exit 1; }
if grep -q '<references' <<<"$NOBODY"; then
  echo "SCENARIO B FAILED: the lookup still lists an implementation of Payment"; echo "$NOBODY"; exit 1
fi
echo "  ✓ contract-outlives-its-implementation: Payment in the catalog, the lookup answers none"
as_client java-client start_jar client "$CLIENT_JAR" "$WORK/client"
CLIENT_PID=$LAST_PID
wait_for_line "$WORK/client.log" "Payment has no providers yet" 90
echo "  ✓ java-consumer-waits: started before any implementation, no proxy yet"

# exec node directly (no pnpm/corepack wrappers): the SIGTERM of the
# FR-P3 check must reach the node process itself, wrapper chains do not
# reliably forward signals.
(cd "$TS/examples/payment" && export_client ts-provider \
  && BROKER_URL="$BROKER_URL" SERVICE_URL="http://localhost:9090/payments" exec node --import tsx provider.ts) \
  >"$WORK/provider-ts.log" 2>&1 &
TS_PROVIDER_PID=$!
PIDS+=("$TS_PROVIDER_PID")
wait_for_line "$WORK/provider-ts.log" "published as reference" 60

wait_for_line "$WORK/client.log" 'ts.charge(10.0, "EUR") =' 90
echo "  ✓ java-consumer-binds-on-arrival: the waiting consumer called the implementation that came later"
wait_for_line "$WORK/client.log" "what waits for Payment started" 30
echo "  ✓ java-condition: the component behind the node's own condition started (#388)"
echo "Java consumer called the TS provider:"
grep -E 'ts\.(getBalance|charge)' "$WORK/client.log"
# That call is the mixed-binding proof in the other direction (#82): the
# TS provider serves charge as /charge/{amount} with the currency in
# X-Currency and refuses anything else, so a Java consumer only reaches
# it by reading the bindings the TS side published. The broker has to
# carry them through publish, snapshot and lookup for that to work —
# assert them on the wire too, so a regression names itself instead of
# showing up as a failed call.
TS_LOOKUP=$(curl_broker -sf "$BROKER_URL/references?interface=Payment")
if ! grep -q 'binding="PATH"' <<<"$TS_LOOKUP" || ! grep -q 'parameter="' <<<"$TS_LOOKUP"; then
  echo "SCENARIO B FAILED: the broker does not re-serve the TS provider's parameter bindings"
  echo "$TS_LOOKUP"
  exit 1
fi
echo "  ✓ ts-bindings-survive-the-broker: PATH + parameter references present in the lookup"
# Cross-language origin (#132): the broker records where a registration
# came from, and until the TypeScript client sent X-DDSR-Origin every TS
# publish was written down as "anonymous". Read it back off the wire —
# a cross-language claim is only worth what the other language proves.
TS_ORIGIN=$(grep -o 'name="ddsr.origin" value="[^"]*"' <<<"$TS_LOOKUP" | head -1)
if ! grep -q 'payments-ts-harness/' <<<"$TS_ORIGIN"; then
  echo "SCENARIO B FAILED: the TS provider's registration carries no origin of its own"
  echo "  got: ${TS_ORIGIN:-<nothing>}"
  exit 1
fi
echo "  ✓ ts-origin-reaches-the-broker: $TS_ORIGIN"

log "Scenario B: stopping the TS provider (SIGTERM) — FR-P3 order check"
kill "$TS_PROVIDER_PID"
if ! wait "$TS_PROVIDER_PID"; then
  echo "SCENARIO B FAILED: TS provider exited non-zero"; cat "$WORK/provider-ts.log"; exit 1
fi
# withdraw confirmed BEFORE the endpoint stops (log order proves it)
CONFIRM_LINE=$(grep -n 'unregistration confirmed by broker' "$WORK/provider-ts.log" | cut -d: -f1 | head -1)
if [ -z "$CONFIRM_LINE" ]; then
  echo "SCENARIO B FAILED: no broker confirmation before endpoint stop"; cat "$WORK/provider-ts.log"; exit 1
fi
# the broker must no longer list the TS provider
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
wait_for_line "$WORK/client.log" "took the PaymentRemote proxy of" 30
curl_broker -sf -o /dev/null "$BROKER_URL/catalog/Payment" \
  || { echo "SCENARIO B FAILED: Payment left the catalog with the TS provider"; exit 1; }
echo "  ✓ java-consumer-lets-go: the proxy went with the implementation, the contract stayed"
wait_for_line "$WORK/client.log" "what waits for Payment stopped" 30

kill "$CLIENT_PID" 2>/dev/null || true

# ============================================================ Scenario V
# A contract stands on its own (#271), from TypeScript end to end: added
# with nothing behind it, looked up (none, no error), served later and
# heard by the waiting listener, refused removal while implemented,
# withdrawn (the contract stays, a call fails as "unavailable"), removed.
log "Scenario V: a contract first, its implementation later, then neither"
require_port_free 9093
if ! (cd "$TS/examples/payment" && export_client contract-first-ts \
  && BROKER_URL="$BROKER_URL" SERVICE_URL="http://localhost:9093/contract-first" \
     corepack pnpm exec tsx contract-first-probe.ts) >"$WORK/contract-first.log" 2>&1; then
  echo "SCENARIO V FAILED"; cat "$WORK/contract-first.log"; exit 1
fi
grep -E '  [✓✗]' "$WORK/contract-first.log"
echo "Scenario V OK"
# =========================================================== Scenario LT
# A runtime that serves a contract and consumes it calls itself directly
# (#341): the implementation carries fennec.local, the call stays in the
# process — with its spans — and leaves it again when the endpoint goes.
log "Scenario LT: a TypeScript runtime calls what it serves itself"
require_port_free 9094
if ! (cd "$TS/examples/payment" && export_client local-ts \
  && BROKER_URL="$BROKER_URL" SERVICE_URL="http://localhost:9094/local" \
     corepack pnpm exec tsx local-probe.ts) >"$WORK/local-probe.log" 2>&1; then
  echo "SCENARIO LT FAILED"; cat "$WORK/local-probe.log"; exit 1
fi
grep -E '  [✓✗]' "$WORK/local-probe.log"
echo "Scenario LT OK"
# ============================================================ Scenario F
# A second instance of the SAME (name, version) on another port while a TS
# consumer holds a tracked locator and a lease (#58, #57, #55): the SDK's
# reconnect check sees the same contract with a drifted endpoint and MODIFIES
# the registration in place — the consumer gets MODIFIED under the same
# reference id, refreshes its endpoint and keeps its lease. No churn.
log "Scenario F: same identity restarts on a new port -> MODIFIED in place, consumer follows"
require_port_free 9091
require_port_free 9092
as_client payment-java start_jar payment-f1 "$PROVIDER_JAR" "$WORK/payment-f1"
F1_PID=$LAST_PID
wait_for_line "$WORK/payment-f1.log" "published payments-java" 60
(cd "$TS/examples/payment" && export_client harness-lifecycle-f \
  && BROKER_URL="$BROKER_URL" SCENARIO=F NEW_PORT=9092 exec node --import tsx harness-probe-lifecycle.ts) \
  >"$WORK/probe-f.log" 2>&1 &
PROBE_F_PID=$!
PIDS+=("$PROBE_F_PID")
wait_for_line "$WORK/probe-f.log" "PROBE_READY" 90
PAYMENTS_HTTP_PORT=9092 PAYMENTS_PUBLIC_URL="http://localhost:9092/payments" \
  as_client payment-java start_jar payment-f2 "$PROVIDER_JAR" "$WORK/payment-f2"
F2_PID=$LAST_PID
wait_for_line "$WORK/payment-f2.log" "published payments-java" 60
if ! wait "$PROBE_F_PID"; then
  echo "SCENARIO F FAILED"; cat "$WORK/probe-f.log"; exit 1
fi
echo "Scenario F OK: MODIFIED in place, same reference id, consumer followed the endpoint"
grep -E '  [✓✗]' "$WORK/probe-f.log" || true
# The second instance owns the (modified) registration now; its withdraw must
# go first, otherwise the first instance's identity-based withdraw would
# remove it (same (name, version) — the price of sharing an identity).
kill "$F2_PID"; wait "$F2_PID" 2>/dev/null || true
kill "$F1_PID"; wait "$F1_PID" 2>/dev/null || true

# ============================================================ Scenario G
# DEPRECATE_AND_DRAIN (#58, #45): version 2.0.0 publishes with replaces=1.0.0
# while the consumer holds a lease on 1.0.0. UPGRADE_AVAILABLE, lookups prefer
# the successor, the predecessor keeps serving until the lease is released,
# then the broker's policy sweep retires it and the locator rebinds.
log "Scenario G: DEPRECATE_AND_DRAIN with two provider versions"
require_port_free 9091
require_port_free 9092
as_client payment-java start_jar payment-g1 "$PROVIDER_JAR" "$WORK/payment-g1"
G1_PID=$LAST_PID
wait_for_line "$WORK/payment-g1.log" "published payments-java" 60
(cd "$TS/examples/payment" && export_client harness-lifecycle-g \
  && BROKER_URL="$BROKER_URL" SCENARIO=G exec node --import tsx harness-probe-lifecycle.ts) \
  >"$WORK/probe-g.log" 2>&1 &
PROBE_G_PID=$!
PIDS+=("$PROBE_G_PID")
wait_for_line "$WORK/probe-g.log" "PROBE_READY" 90
PAYMENTS_HTTP_PORT=9092 PAYMENTS_PUBLIC_URL="http://localhost:9092/payments" \
  PAYMENTS_IMPL_VERSION=2.0.0 PAYMENTS_REPLACES_VERSION=1.0.0 PAYMENTS_UPDATE_POLICY=DEPRECATE_AND_DRAIN \
  as_client payment-java start_jar payment-g2 "$PROVIDER_JAR" "$WORK/payment-g2"
G2_PID=$LAST_PID
wait_for_line "$WORK/payment-g2.log" "published payments-java" 60
if ! wait "$PROBE_G_PID"; then
  echo "SCENARIO G FAILED"; cat "$WORK/probe-g.log"; exit 1
fi
echo "Scenario G OK: UPGRADE_AVAILABLE, drain on lease release, rebind to the successor"
grep -E '  [✓✗]' "$WORK/probe-g.log" || true
kill "$G2_PID"; wait "$G2_PID" 2>/dev/null || true
kill "$G1_PID"; wait "$G1_PID" 2>/dev/null || true

# ============================================================ Scenario H
# Provider liveness (#52): the Java provider heartbeats every 2 s; SIGKILL
# leaves no withdraw and no shutdown hook behind. The broker has to notice the
# silence (two missed heartbeats, then its liveness sweep) and retire the
# registration with PROVIDER_LOST — the consumer learns the true cause and the
# lookup stops listing the dead endpoint.
log "Scenario H: provider dies without withdraw (SIGKILL) -> PROVIDER_LOST via heartbeat"
require_port_free 9091
ARMED_BEFORE=$(grep -c "provider liveness armed" "$WORK/broker.log" || true)
DDSR_PROVIDER_HEARTBEAT_SECONDS=2 as_client payment-java start_jar payment-h "$PROVIDER_JAR" "$WORK/payment-h"
H_PID=$LAST_PID
wait_for_line "$WORK/payment-h.log" "published payments-java" 60
(cd "$TS/examples/payment" && export_client harness-lifecycle-h \
  && BROKER_URL="$BROKER_URL" SCENARIO=H corepack pnpm exec tsx harness-probe-lifecycle.ts) \
  >"$WORK/probe-h.log" 2>&1 &
PROBE_H_PID=$!
PIDS+=("$PROBE_H_PID")
wait_for_line "$WORK/probe-h.log" "PROBE_READY" 90
# The kill must hit a supervised registration: wait for the broker to log
# that THIS instance's heartbeat armed the liveness (earlier scenarios armed
# the same identity before, hence the count instead of a plain match).
for _ in $(seq 1 60); do
  [ "$(grep -c "provider liveness armed" "$WORK/broker.log" || true)" -gt "$ARMED_BEFORE" ] && break
  sleep 0.5
done
[ "$(grep -c "provider liveness armed" "$WORK/broker.log" || true)" -gt "$ARMED_BEFORE" ] \
  || { echo "SCENARIO H FAILED: the broker does not supervise the provider that is to be killed"; exit 1; }
kill -9 "$H_PID"; wait "$H_PID" 2>/dev/null || true
KILL_MS=$(now_ms)
if ! wait "$PROBE_H_PID"; then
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

# ============================================================ Scenario T
if secured; then
  log "Scenario T: a TypeScript provider holds a call to its contract's roles"
  # The TypeScript half of what scenario K shows in Java (SECURITY.md §7b):
  # TsLedger needs ledger-reader to read, ledger-writer to record, nothing
  # for its version. The dispatcher verifies tokens of its own audience
  # (ts-ledger) with no library but WebCrypto.
  require_port_free 9094
  (cd "$TS/examples/payment" && export_client ts-ledger \
    && BROKER_URL="$BROKER_URL" SERVICE_URL="http://localhost:9094/ts-ledger" \
       DDSR_JWT_ISSUER="$KEYCLOAK_REALM_URL" DDSR_JWT_JWKS_URI="$KEYCLOAK_REALM_URL/protocol/openid-connect/certs" \
       DDSR_JWT_AUDIENCES=ts-ledger DDSR_JWT_SCOPE_CLAIM=realm_access.roles DDSR_JWT_SUBJECT_CLAIM=azp \
       exec node --import tsx ledger-ts.ts) >"$WORK/ts-ledger.log" 2>&1 &
  TS_LEDGER_PID=$!
  PIDS+=("$TS_LEDGER_PID")
  wait_for_line "$WORK/ts-ledger.log" "published as reference" 60
  LEDGER="http://localhost:9094/ts-ledger"
  status() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
  READER="Authorization: Bearer $(token_for rsa-example-consumer ts-ledger)"
  NO_ROLE="Authorization: Bearer $(token_for harness ts-ledger)"
  BROKER_TOKEN="Authorization: Bearer $(token_for rsa-example-consumer)"
  expect_status() { # what expected actual
    [ "$3" = "$2" ] || { echo "SCENARIO T FAILED: $1 answered $3, expected $2"; cat "$WORK/ts-ledger.log"; exit 1; }
    echo "  ✓ $1: $3"
  }
  expect_status "version-without-a-token" 200 "$(status "$LEDGER/version")"
  expect_status "balance-without-a-token" 401 "$(status "$LEDGER/balance")"
  expect_status "balance-without-the-role" 403 "$(status -H "$NO_ROLE" "$LEDGER/balance")"
  expect_status "balance-as-ledger-reader" 200 "$(status -H "$READER" "$LEDGER/balance")"
  expect_status "record-as-ledger-reader" 403 "$(status -H "$READER" "$LEDGER/record")"
  expect_status "a-broker-token-at-the-provider" 401 "$(status -H "$BROKER_TOKEN" "$LEDGER/balance")"
  kill "$TS_LEDGER_PID" 2>/dev/null || true
  wait "$TS_LEDGER_PID" 2>/dev/null || true
  echo "Scenario T OK: roles held by a TypeScript provider, against tokens of its own audience"
  SCENARIO_T="T + "
else
  echo "Scenario T skipped: a guarded contract needs an issuer to verify against (HARNESS_AUTH=none)"
  SCENARIO_T=""
fi

# ============================================================ Scenario N
log "Scenario N: the developer's broker, open"
# Whatever the harness ran above, the path a developer takes has to keep
# working: the development launch without a single security variable is
# an open broker, and a provider without credentials publishes to it.
OPEN_URL="http://localhost:8897/ddsr/rest"
require_port_free 8897
require_port_free 9093
# With its console, so that something can change on it further down.
rm -f "$WORK/broker-open.in" && mkfifo "$WORK/broker-open.in"
exec {OPEN_CONSOLE}<>"$WORK/broker-open.in"
(cd "$WORK" && mkdir -p broker-open && cd broker-open \
  && exec env -u DDSR_AUTH_MODE -u DDSR_JWT_ISSUER DDSR_HTTP_PORT=8897 DDSR_HTTP_HOST=127.0.0.1 DDSR_PUBLIC_URL="$OPEN_URL" \
       "$BROKER_JAVA" -jar "$BROKER_JAR") <"$WORK/broker-open.in" >"$WORK/broker-open.log" 2>&1 &
OPEN_PID=$!
PIDS+=("$OPEN_PID")
wait_for_url "$OPEN_URL/catalog" 60
wait_for_broker_contracts "$OPEN_URL"
# Open means open to whoever reaches it, so it has to stay where it is told.
if curl -s -m 5 -o /dev/null "http://127.0.0.2:8897/ddsr/rest/catalog"; then
  echo "SCENARIO N FAILED: a broker bound to 127.0.0.1 answers on another address"; exit 1
fi
(cd "$TS/examples/payment" \
  && exec env -u DDSR_OAUTH_TOKEN_URI BROKER_URL="$OPEN_URL" SERVICE_URL="http://localhost:9093/payments" \
       node --import tsx provider.ts) >"$WORK/provider-open.log" 2>&1 &
OPEN_PROVIDER_PID=$!
PIDS+=("$OPEN_PROVIDER_PID")
wait_for_line "$WORK/provider-open.log" "published as reference" 60
# The answer first, then the look into it (see scenario B).
LISTED=$(curl -sf "$OPEN_URL/references?interface=Payment") \
  || { echo "SCENARIO N FAILED: the open broker's lookup did not answer"; exit 1; }
grep -q 'payments-ts' <<<"$LISTED" \
  || { echo "SCENARIO N FAILED: the open broker does not list the provider"; echo "$LISTED" | head -c 2000; exit 1; }

# An open event stream must not hold up the whiteboard (#417). Something
# else changes on it — the bundle of the tags goes and comes back — and it
# then reloads every application, that of the stream too.
curl -sN "$OPEN_URL/events" >"$WORK/open-stream.txt" 2>/dev/null &
OPEN_STREAM_PID=$!
PIDS+=("$OPEN_STREAM_PID")
wait_for_line "$WORK/open-stream.txt" "connected" 20
printf 'lb -s tags.ddsr\n' >&"$OPEN_CONSOLE"
wait_for_line "$WORK/broker-open.log" 'Active *|.*fennec\.tags\.ddsr' 20
TAGS_BUNDLE=$(grep -oE '^ *[0-9]+\|Active.*fennec\.tags\.ddsr' "$WORK/broker-open.log" | tail -1 | grep -oE '^ *[0-9]+' | tr -d ' ')
answers() { # answers <path> <status>: within 20 s, and never hanging
  local status
  for _ in $(seq 20); do
    status=$(curl -s -m 5 -o /dev/null -w '%{http_code}' "$OPEN_URL/$1") || true
    [ "$status" = "$2" ] && return 0
    sleep 1
  done
  echo "SCENARIO N FAILED: /$1 answered $status instead of $2 while an event stream was open"
  return 1
}
printf 'stop %s\n' "$TAGS_BUNDLE" >&"$OPEN_CONSOLE"
answers tags/tree 503 || exit 1
printf 'start %s\n' "$TAGS_BUNDLE" >&"$OPEN_CONSOLE"
answers tags/tree 200 || exit 1
answers catalog 200 || exit 1
curl -sN -m 3 "$OPEN_URL/events" >"$WORK/open-stream-2.txt" 2>/dev/null || true
grep -q "connected" "$WORK/open-stream-2.txt" \
  || { echo "SCENARIO N FAILED: a second event stream did not come up beside the first"; exit 1; }
kill -0 "$OPEN_STREAM_PID" 2>/dev/null \
  || { echo "SCENARIO N FAILED: the open event stream did not outlast the reload"; exit 1; }
kill "$OPEN_STREAM_PID" "$OPEN_PROVIDER_PID" "$OPEN_PID" 2>/dev/null || true
wait "$OPEN_STREAM_PID" "$OPEN_PROVIDER_PID" "$OPEN_PID" 2>/dev/null || true
exec {OPEN_CONSOLE}>&-
echo "Scenario N OK: bound to one address; no token anywhere — published, and listed to a caller without one; an open event stream held nothing up"

# ============================================================ Scenario W
log "Scenario W: tags beside the broker"
# The tag overlay (#272, #275): the Tags contract is served beside every
# broker from its document. On the secured broker its roles hold — a
# consumer reads, only an administrator changes. On an open broker of its
# own, a contract and an implementation are tagged and found, and the
# tags survive a restart of the broker.
tags_status() { # expected method url [curl args...]
  local expected="$1" method="$2" url="$3"; shift 3
  local got
  got=$(curl -s -o /dev/null -w '%{http_code}' -X "$method" "$@" "$url")
  [ "$got" = "$expected" ] || { echo "SCENARIO W FAILED: $method $url answered $got, expected $expected"; exit 1; }
}
if secured; then
  CONSUMER_TOKEN=$(token_for java-client)
  ADMIN_TOKEN=$(token_for harness)
  tags_status 401 GET "$BROKER_URL/tags/tree"
  tags_status 200 GET "$BROKER_URL/tags/tree" -H "Authorization: Bearer $CONSUMER_TOKEN"
  tags_status 403 PUT "$BROKER_URL/tags/tag?id=harness" -H "Authorization: Bearer $CONSUMER_TOKEN"
  tags_status 200 PUT "$BROKER_URL/tags/tag?id=harness" -H "Authorization: Bearer $ADMIN_TOKEN"
  tags_status 204 DELETE "$BROKER_URL/tags/tag?path=harness" -H "Authorization: Bearer $ADMIN_TOKEN"
  echo "  ✓ tags-roles: no token 401, a consumer reads and may not change (403), an administrator changes"
  # The facade (#279): whoever holds only tags-consumer reads the registry
  # through it and not around it.
  VIEWER_TOKEN=$(token_for tags-viewer)
  tags_status 403 GET "$BROKER_URL/references?interface=BrokerLookup" -H "Authorization: Bearer $VIEWER_TOKEN"
  tags_status 200 GET "$BROKER_URL/scoped/any/references?interface=BrokerLookup" -H "Authorization: Bearer $VIEWER_TOKEN"
  tags_status 403 GET "$BROKER_URL/scoped/any/references?interface=BrokerLookup" -H "Authorization: Bearer $CONSUMER_TOKEN"
  # Announced like the broker's own contracts (#287): a lookup finds Tags
  # with the broker's address and scheme.
  ANNOUNCED=$(curl -sf -H "Authorization: Bearer $CONSUMER_TOKEN" "$BROKER_URL/references?interface=Tags") \
    || { echo "SCENARIO W FAILED: the lookup for Tags did not answer"; exit 1; }
  grep -q 'basePath="/ddsr/rest/tags"' <<<"$ANNOUNCED" && grep -q 'BearerTokenScheme' <<<"$ANNOUNCED" \
    || { echo "SCENARIO W FAILED: Tags is not announced with the broker's address and scheme"; echo "$ANNOUNCED" | head -c 1500; exit 1; }
  echo "  ✓ tags-announced: a lookup finds Tags at the broker's address, with its bearer scheme"
  echo "  ✓ tags-facade-roles: tags-consumer is refused the raw lookup (403) and served through the facade; service-consumer alone is not"
fi

TAGS_URL="http://localhost:8897/ddsr/rest"
require_port_free 8897
require_port_free 9093
start_tags_broker() { # log
  (cd "$WORK" && mkdir -p broker-tags && cd broker-tags \
    && exec env -u DDSR_AUTH_MODE -u DDSR_JWT_ISSUER DDSR_HTTP_PORT=8897 DDSR_PUBLIC_URL="$TAGS_URL" \
         "$BROKER_JAVA" -Dgosh.args=--nointeractive -jar "$BROKER_JAR") >"$WORK/$1.log" 2>&1 &
  TAGS_BROKER_PID=$!
  PIDS+=("$TAGS_BROKER_PID")
  wait_for_url "$TAGS_URL/catalog" 60
  wait_for_broker_contracts "$TAGS_URL"
  wait_for_url "$TAGS_URL/tags/tree" 60
}
rm -rf "$WORK/broker-tags"
start_tags_broker broker-tags
(cd "$TS/examples/payment" \
  && exec env -u DDSR_OAUTH_TOKEN_URI BROKER_URL="$TAGS_URL" SERVICE_URL="http://localhost:9093/payments" \
       PROVIDER_TAGS="payment/method/card,payment/terms/instant" \
       node --import tsx provider.ts) >"$WORK/provider-tags.log" 2>&1 &
TAGS_PROVIDER_PID=$!
PIDS+=("$TAGS_PROVIDER_PID")
wait_for_line "$WORK/provider-tags.log" "published as reference" 60
# The changes broadcast (#278): an administrator listens from here on.
(exec curl -sN "$TAGS_URL/tags/changes") >"$WORK/tags-changes.sse" 2>&1 &
TAGS_CHANGES_PID=$!
PIDS+=("$TAGS_CHANGES_PID")
wait_for_line "$WORK/tags-changes.sse" ": connected" 30
for tag in "id=payment" "parent=payment&id=method" "parent=payment/method&id=card&selfAssignable=true" \
           "parent=payment&id=terms" "parent=payment/terms&id=instant"; do
  tags_status 200 PUT "$TAGS_URL/tags/tag?$tag"
done
# The provider asked for both tags when it registered, before either
# existed (#276): both were filed. Now card is self-assignable and is
# carried by itself; instant is not, and stays a request until accepted.
OF=$(curl -sf "$TAGS_URL/tags/of?kind=implementation&key=payments-ts/Payment") \
  || { echo "SCENARIO W FAILED: tagsOf did not answer"; exit 1; }
# SOURCE is the first literal of TagOrigin, so XMI leaves it out as the
# default: the tag without an origin attribute is the one it carries itself.
grep -Eq 'path="payment/method/card"( origin="SOURCE")?/>' <<<"$OF" \
  || { echo "SCENARIO W FAILED: the provider's self-assignable tag is not carried"; echo "$OF"; exit 1; }
REQUESTS=$(curl -sf "$TAGS_URL/tags/requests") || { echo "SCENARIO W FAILED: requestedTags did not answer"; exit 1; }
grep -q 'path="payment/terms/instant"' <<<"$REQUESTS" \
  || { echo "SCENARIO W FAILED: the provider's request for a tag it may not give itself was not filed"; echo "$REQUESTS"; exit 1; }
if grep -q 'path="payment/method/card"' <<<"$REQUESTS"; then
  echo "SCENARIO W FAILED: a request the provider now carries by itself is still open"; echo "$REQUESTS"; exit 1
fi
tags_status 204 PUT "$TAGS_URL/tags/request?path=payment/terms/instant&kind=implementation&key=payments-ts/Payment"
OF=$(curl -sf "$TAGS_URL/tags/of?kind=implementation&key=payments-ts/Payment")
grep -q 'path="payment/terms/instant" origin="ADMIN"' <<<"$OF" \
  || { echo "SCENARIO W FAILED: the accepted request is not carried"; echo "$OF"; exit 1; }
echo "  ✓ tags-from-the-provider: self-assignable carried at once, the other filed and carried once accepted"
wait_for_line "$WORK/tags-changes.sse" "REQUEST_ACCEPTED" 30
kill "$TAGS_CHANGES_PID" 2>/dev/null || true
wait "$TAGS_CHANGES_PID" 2>/dev/null || true
grep -q "^event: value" "$WORK/tags-changes.sse" \
  || { echo "SCENARIO W FAILED: the changes broadcast carries no value"; exit 1; }
echo "  ✓ tags-changes: the administrator heard the changes as they were kept, over SSE"
tags_status 204 PUT "$TAGS_URL/tags/assignment?path=payment/terms/instant&kind=contract&key=Payment"
tags_status 204 PUT "$TAGS_URL/tags/assignment?path=payment/method/card&kind=implementation&key=payments-ts/Payment"
tags_find() { # query
  curl -sf "$TAGS_URL/tags/find?$1" || { echo "SCENARIO W FAILED: find?$1 did not answer"; exit 1; }
}
FOUND=$(tags_find "path=payment&kind=contract")
grep -q '<keys>Payment</keys>' <<<"$FOUND" \
  || { echo "SCENARIO W FAILED: the contract is not found under payment"; echo "$FOUND"; exit 1; }
FOUND=$(tags_find "path=payment/method&kind=implementation")
grep -q '<keys>payments-ts/Payment</keys>' <<<"$FOUND" \
  || { echo "SCENARIO W FAILED: the implementation is not found under payment/method"; echo "$FOUND"; exit 1; }
FOUND=$(tags_find "path=payment/terms/instant&path=payment/method&mode=ALL&kind=contract")
if grep -q '<keys>' <<<"$FOUND"; then
  echo "SCENARIO W FAILED: ALL matched a contract that carries only one of the tags"; echo "$FOUND"; exit 1
fi
echo "  ✓ tags-find: the contract under payment, the implementation under payment/method, ALL is strict"

# A rule (#277): every implementation whose properties match carries the
# tag. The TS provider announces payments.sandbox=true.
tags_status 200 PUT "$TAGS_URL/tags/tag?parent=payment&id=sandbox"
tags_status 204 PUT "$TAGS_URL/tags/rule?path=payment/sandbox&kind=implementation&filter=(payments.sandbox%3Dtrue)"
tags_status 409 PUT "$TAGS_URL/tags/rule?path=payment/sandbox&kind=implementation&filter=payments.sandbox"
FOUND=$(tags_find "path=payment/sandbox&kind=implementation")
grep -q '<keys>payments-ts/Payment</keys>' <<<"$FOUND" \
  || { echo "SCENARIO W FAILED: the rule does not tag the sandbox implementation"; echo "$FOUND"; exit 1; }
OF=$(curl -sf "$TAGS_URL/tags/of?kind=implementation&key=payments-ts/Payment")
grep -q 'path="payment/sandbox" origin="RULE"' <<<"$OF" \
  || { echo "SCENARIO W FAILED: the rule's tag is not reported with origin RULE"; echo "$OF"; exit 1; }
echo "  ✓ tags-rules: an LDAP filter over the implementation's properties tags it; an unreadable filter is refused"

# The facade (#279): consumers whose broker URL is <broker>/scoped/<tag>
# see only what the tag covers, with no code of their own.
tags_status 200 PUT "$TAGS_URL/tags/tag?id=other"
for scope in "payment 1" "other 0"; do
  set -- $scope
  if ! (cd "$TS/examples/payment" && exec env -u DDSR_OAUTH_TOKEN_URI BROKER_URL="$TAGS_URL/scoped/$1" \
       EXPECT_PAYMENT="$2" corepack pnpm exec tsx facade-probe.ts) >"$WORK/facade-probe-$1.log" 2>&1; then
    echo "SCENARIO W FAILED: the TS consumer through the facade under $1"; cat "$WORK/facade-probe-$1.log"; exit 1
  fi
done
grep -E '  [✓✗]' "$WORK/facade-probe-payment.log"
(cd "$WORK" && mkdir -p client-facade && cd client-facade \
  && exec env -u DDSR_OAUTH_TOKEN_URI -u DDSR_TOKENS DDSR_BROKER_URL="$TAGS_URL/scoped/payment" \
       java -Dgosh.args=--nointeractive -jar "$CLIENT_JAR") >"$WORK/client-facade.log" 2>&1 &
FACADE_CLIENT_PID=$!
PIDS+=("$FACADE_CLIENT_PID")
wait_for_line "$WORK/client-facade.log" 'ts.charge(10.0, "EUR") =' 90
kill "$FACADE_CLIENT_PID" 2>/dev/null || true
wait "$FACADE_CLIENT_PID" 2>/dev/null || true
echo "  ✓ tags-facade: TS and Java consumers through /scoped/payment find and call Payment; under another tag nothing"

# The tag service from TypeScript (#280): found by lookup, through the
# generated stubs and the tag model — the tree, a change heard on the
# broadcast, find and tagsOf.
if ! (cd "$TS/examples/payment" && exec env -u DDSR_OAUTH_TOKEN_URI BROKER_URL="$TAGS_URL" \
     corepack pnpm exec tsx tags-probe.ts) >"$WORK/tags-probe.log" 2>&1; then
  echo "SCENARIO W FAILED: the TypeScript consumer of Tags"; cat "$WORK/tags-probe.log"; exit 1
fi
grep -E '  [✓✗]' "$WORK/tags-probe.log"

tags_status 200 POST "$TAGS_URL/tags/tag/move?path=payment&id=billing"
# The provider first, so it withdraws; then the broker.
kill "$TAGS_PROVIDER_PID" 2>/dev/null || true
wait "$TAGS_PROVIDER_PID" 2>/dev/null || true
kill "$TAGS_BROKER_PID" 2>/dev/null || true
wait "$TAGS_BROKER_PID" 2>/dev/null || true
[ -s "$WORK/broker-tags/broker-tags.xmi" ] \
  || { echo "SCENARIO W FAILED: no broker-tags.xmi beside broker-state.xmi"; exit 1; }
start_tags_broker broker-tags-restarted
FOUND=$(tags_find "path=payment/terms&kind=contract")
grep -q '<keys>Payment</keys>' <<<"$FOUND" \
  || { echo "SCENARIO W FAILED: after the restart the contract is not found by its former path"; echo "$FOUND"; exit 1; }
OF=$(curl -sf "$TAGS_URL/tags/of?kind=implementation&key=payments-ts/Payment") \
  || { echo "SCENARIO W FAILED: tagsOf did not answer after the restart"; exit 1; }
grep -q 'path="billing/method/card" origin="ADMIN"' <<<"$OF" \
  || { echo "SCENARIO W FAILED: the assignment did not survive the restart under the new path"; echo "$OF"; exit 1; }
FOUND=$(tags_find "path=billing&kind=implementation")
if grep -q '<keys>' <<<"$FOUND"; then
  echo "SCENARIO W FAILED: an implementation nobody serves any more is still found"; echo "$FOUND"; exit 1
fi
kill "$TAGS_BROKER_PID" 2>/dev/null || true
wait "$TAGS_BROKER_PID" 2>/dev/null || true
echo "  ✓ tags-survive-a-restart: renamed tree, former paths and assignments kept; only what exists is found"
echo "Scenario W OK"

# ============================================================ Scenario CO
log "Scenario CO: conditions beside the broker"
condition() { # id match...
  local id="$1"; shift
  printf '<c:ConditionDefinition xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:c="http://eclipse.org/fennec/conditions/1.0" id="%s">%s</c:ConditionDefinition>' "$id" "$*"
}
co_status() { # expected method url [curl args...]
  local expected="$1" method="$2" url="$3" got; shift 3
  got=$(curl -s -o "$WORK/co-answer.txt" -w '%{http_code}' -X "$method" -H 'Content-Type: application/xml' "$@" "$url")
  [ "$got" = "$expected" ] \
    || { echo "SCENARIO CO FAILED: $method $url answered $got, expected $expected"; cat "$WORK/co-answer.txt"; exit 1; }
}
SHOP=$(condition shop '<matchAll contract="Payment"/><expressions name="a sandbox" expression="self.implementations-&gt;exists(i | i.offers('"'Payment'"') and i.fulfils('"'(payments.sandbox=true)'"'))"/>')
if secured; then
  CONSUMER_TOKEN=$(token_for java-client)
  ADMIN_TOKEN=$(token_for harness)
  co_status 401 GET "$BROKER_URL/conditions/states"
  co_status 403 PUT "$BROKER_URL/conditions/condition" -H "Authorization: Bearer $CONSUMER_TOKEN" -d "$SHOP"
  co_status 200 PUT "$BROKER_URL/conditions/condition" -H "Authorization: Bearer $ADMIN_TOKEN" -d "$SHOP"
  co_status 200 GET "$BROKER_URL/conditions/states" -H "Authorization: Bearer $CONSUMER_TOKEN"
  co_status 204 DELETE "$BROKER_URL/conditions/condition?id=shop" -H "Authorization: Bearer $ADMIN_TOKEN"
  # One of its own needs a session, and the session has to be the caller's.
  co_status 409 PUT "$BROKER_URL/conditions/session/condition?consumerId=somebody-else" \
    -H "Authorization: Bearer $CONSUMER_TOKEN" -d "$(condition mine)"
  # What is reported counts from whom the condition names: this client of this realm (#408).
  REPORT='<c:ConditionReport xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:c="http://eclipse.org/fennec/conditions/1.0" name="login" fulfilled="true" reason="signed in"/>'
  co_status 200 PUT "$BROKER_URL/conditions/condition" -H "Authorization: Bearer $ADMIN_TOKEN" \
    -d "$(condition named "<reports name=\"login\"><reporters subject=\"java-client\" issuer=\"$KEYCLOAK_REALM_URL\"/></reports>")"
  co_status 200 PUT "$BROKER_URL/conditions/condition" -H "Authorization: Bearer $ADMIN_TOKEN" \
    -d "$(condition foreign '<reports name="login"><reporters subject="java-client" issuer="https://elsewhere"/></reports>')"
  co_status 403 PUT "$BROKER_URL/conditions/report" -H "Authorization: Bearer $ADMIN_TOKEN" -d "$REPORT"
  co_status 204 PUT "$BROKER_URL/conditions/report" -H "Authorization: Bearer $CONSUMER_TOKEN" -d "$REPORT"
  for _ in $(seq 10); do
    co_status 200 GET "$BROKER_URL/conditions/state?id=named" -H "Authorization: Bearer $CONSUMER_TOKEN"
    grep -q 'satisfied="true"' "$WORK/co-answer.txt" && break
    sleep 1
  done
  grep -q 'satisfied="true"' "$WORK/co-answer.txt" \
    || { echo "SCENARIO CO FAILED: the report of the client the condition names does not count"; cat "$WORK/co-answer.txt"; exit 1; }
  co_status 200 GET "$BROKER_URL/conditions/state?id=foreign" -H "Authorization: Bearer $CONSUMER_TOKEN"
  if grep -q 'satisfied="true"' "$WORK/co-answer.txt" || ! grep -q 'does not name' "$WORK/co-answer.txt"; then
    echo "SCENARIO CO FAILED: the same name from another issuer counted"; cat "$WORK/co-answer.txt"; exit 1
  fi
  for id in named foreign; do
    co_status 204 DELETE "$BROKER_URL/conditions/condition?id=$id" -H "Authorization: Bearer $ADMIN_TOKEN"
  done
  echo "  ✓ conditions-reports: only condition-reporter reports (403), and only the named client of the named issuer counts"
  echo "  ✓ conditions-roles: a consumer reads (200), does not define for all (403) nor for another's session (409)"
fi

CO_URL="http://localhost:8897/ddsr/rest"
require_port_free 8897
require_port_free 9093
start_co_broker() { # log
  (cd "$WORK" && mkdir -p broker-co && cd broker-co \
    && exec env -u DDSR_AUTH_MODE -u DDSR_JWT_ISSUER DDSR_HTTP_PORT=8897 DDSR_PUBLIC_URL="$CO_URL" \
         "$BROKER_JAVA" -Dgosh.args=--nointeractive -jar "$BROKER_JAR") >"$WORK/$1.log" 2>&1 &
  CO_BROKER_PID=$!
  PIDS+=("$CO_BROKER_PID")
  wait_for_url "$CO_URL/catalog" 60
  wait_for_broker_contracts "$CO_URL"
  wait_for_url "$CO_URL/conditions/states" 60
}
lines_of() { grep -c -- "$2" "$1" || true; }
rm -rf "$WORK/broker-co"
start_co_broker broker-co
for _ in $(seq 60); do
  CO_READY=$(curl -sf "$CO_URL/conditions/states" || true)
  grep -q 'conditionId="fennec.services.ready" satisfied="true"' <<<"$CO_READY" && break
  sleep 1
done
grep -q 'conditionId="fennec.services.ready" satisfied="true"' <<<"$CO_READY" \
  || { echo "SCENARIO CO FAILED: the broker does not say that it is ready"; echo "$CO_READY"; exit 1; }
co_status 400 PUT "$CO_URL/conditions/condition" -d "$(condition fennec.services.ready)"
co_status 404 DELETE "$CO_URL/conditions/condition?id=fennec.services.ready"
echo "  ✓ conditions-ready: the broker says itself when it can be used, and nobody else can say it"
co_status 200 PUT "$CO_URL/conditions/condition" -d "$SHOP"
co_status 200 PUT "$CO_URL/conditions/condition" -d "$(condition probed '<reports name="probe-ready"/>')"
co_status 200 PUT "$CO_URL/conditions/condition" -d "$(condition portal '<matchAll contract="Payment"/>')"
co_status 200 PUT "$CO_URL/conditions/condition" -d "$(condition whole '<conditions id="fennec.services.ready"/><conditions id="probed"/>')"
co_status 400 PUT "$CO_URL/conditions/condition" -d "$(condition probed '<reports name="probe-ready"/><conditions id="whole"/>')"
co_status 400 PUT "$CO_URL/conditions/report" -d "nonsense"
co_status 400 PUT "$CO_URL/conditions/session/condition?consumerId=anybody" -d "<nonsense"
co_status 409 PUT "$CO_URL/conditions/session/condition?consumerId=anybody" -d "$(condition mine)"

(cd "$WORK" && mkdir -p client-co && cd client-co \
  && exec env -u DDSR_OAUTH_TOKEN_URI -u DDSR_TOKENS DDSR_BROKER_URL="$CO_URL" DDSR_CONSUMER_ID=co-java \
       java -Dgosh.args=--nointeractive -jar "$CLIENT_JAR") >"$WORK/client-co.log" 2>&1 &
CO_CLIENT_PID=$!
PIDS+=("$CO_CLIENT_PID")
(cd "$TS/examples/payment" && exec env -u DDSR_OAUTH_TOKEN_URI -u DDSR_OAUTH_CLIENT_ID BROKER_URL="$CO_URL" \
     DDSR_CONSUMER_ID=co-ts node --import tsx conditions-probe.ts) >"$WORK/conditions-probe.log" 2>&1 &
CO_PROBE_PID=$!
PIDS+=("$CO_PROBE_PID")
wait_for_line "$WORK/conditions-probe.log" "^shop: not satisfied" 60
wait_for_line "$WORK/conditions-probe.log" "^payment-there: not satisfied" 60
CO_OWN="none"
for _ in $(seq 60); do
  CO_OWN=$(curl -sf "$CO_URL/conditions/states" || true)
  grep -q '/payment-there"' <<<"$CO_OWN" && grep -q 'conditionId="co-java/payment-there"' <<<"$CO_OWN" && break
  sleep 1
done
grep -q 'conditionId="co-java/payment-there"' <<<"$CO_OWN" \
  || { echo "SCENARIO CO FAILED: the Java client's own condition is not at the broker"; echo "$CO_OWN"; exit 1; }
if grep -qE "what waits for .* started|'portal' is satisfied" "$WORK/client-co.log"; then
  echo "SCENARIO CO FAILED: a component started before there was a Payment"; exit 1
fi

wait_for_probed() { # when: the TypeScript client reports probe-ready, and what expects that condition holds too
  local states=""
  for _ in $(seq 60); do
    states=$(curl -sf "$CO_URL/conditions/states" || true)
    grep -q 'conditionId="probed" satisfied="true"' <<<"$states" \
      && grep -q 'conditionId="whole" satisfied="true"' <<<"$states" && return
    sleep 1
  done
  echo "SCENARIO CO FAILED: what TypeScript reports does not count $1"; echo "$states"; exit 1
}
wait_for_probed "at first"

start_co_provider() { # log
  (cd "$TS/examples/payment" \
    && exec env -u DDSR_OAUTH_TOKEN_URI BROKER_URL="$CO_URL" SERVICE_URL="http://localhost:9093/payments" \
         node --import tsx provider.ts) >"$WORK/$1.log" 2>&1 &
  CO_PROVIDER_PID=$!
  PIDS+=("$CO_PROVIDER_PID")
  wait_for_line "$WORK/$1.log" "published as reference" 60
}
wait_for_line "$WORK/client-co.log" "'fennec.services.ready' is satisfied" 30
wait_for_line "$WORK/conditions-probe.log" "^fennec.services.ready: satisfied" 30
start_co_provider provider-co
for id in shop payment-there; do wait_for_line "$WORK/conditions-probe.log" "^$id: satisfied" 30; done
wait_for_line "$WORK/client-co.log" "what waits for Payment started" 30
wait_for_line "$WORK/client-co.log" "what waits for the shop started" 30
wait_for_line "$WORK/client-co.log" "'portal' is satisfied" 30
echo "  ✓ conditions-hold: the provider came, both Java components started, TypeScript was told"

# A broker that restarts must not stop what runs: unknown is not "no".
kill "$CO_BROKER_PID" 2>/dev/null || true
wait "$CO_BROKER_PID" 2>/dev/null || true
wait_for_line "$WORK/conditions-probe.log" "^shop: unknown" 30
start_co_broker broker-co-restarted
for _ in $(seq 60); do
  [ "$(lines_of "$WORK/conditions-probe.log" "^shop: satisfied")" -ge 2 ] \
    && [ "$(lines_of "$WORK/conditions-probe.log" "^payment-there: satisfied")" -ge 2 ] && break
  sleep 1
done
[ "$(lines_of "$WORK/conditions-probe.log" "^shop: satisfied")" -ge 2 ] \
  && [ "$(lines_of "$WORK/conditions-probe.log" "^payment-there: satisfied")" -ge 2 ] \
  || { echo "SCENARIO CO FAILED: after the restart the conditions were not told again"; cat "$WORK/conditions-probe.log"; exit 1; }
if grep -q "what waits for .* stopped" "$WORK/client-co.log"; then
  echo "SCENARIO CO FAILED: a restart of the broker stopped a component"; exit 1
fi
wait_for_probed "after a restart"
echo "  ✓ conditions-survive-a-restart: reported again by itself, unknown meanwhile, told again, nothing stopped"

kill "$CO_PROVIDER_PID" 2>/dev/null || true
wait "$CO_PROVIDER_PID" 2>/dev/null || true
wait_for_line "$WORK/client-co.log" "what waits for Payment stopped" 60
wait_for_line "$WORK/client-co.log" "what waits for the shop stopped" 60
co_status 200 GET "$CO_URL/conditions/state?id=portal"
if grep -q 'satisfied="true"' "$WORK/co-answer.txt" || grep -q "'portal' is no longer satisfied" "$WORK/client-co.log"; then
  echo "SCENARIO CO FAILED: what the client needs for its start only did not stay (#414)"; cat "$WORK/co-answer.txt"; exit 1
fi
for id in shop payment-there; do
  for _ in $(seq 30); do
    [ "$(lines_of "$WORK/conditions-probe.log" "^$id: not satisfied")" -ge 2 ] && break
    sleep 1
  done
  [ "$(lines_of "$WORK/conditions-probe.log" "^$id: not satisfied")" -ge 2 ] \
    || { echo "SCENARIO CO FAILED: TypeScript was not told that $id no longer holds"; cat "$WORK/conditions-probe.log"; exit 1; }
done
echo "  ✓ conditions-fall: the provider went, both components stopped, TypeScript was told, what was needed for the start only stayed"

# Both clients say goodbye; their own conditions go with their sessions.
kill "$CO_CLIENT_PID" "$CO_PROBE_PID" 2>/dev/null || true
wait "$CO_CLIENT_PID" 2>/dev/null || true
wait_for_line "$WORK/conditions-probe.log" "PROBE_DONE" 30
for _ in $(seq 20); do kill -0 "$CO_PROBE_PID" 2>/dev/null || break; sleep 1; done
if kill -0 "$CO_PROBE_PID" 2>/dev/null; then
  echo "SCENARIO CO FAILED: closed, and something still keeps the TypeScript process alive"; exit 1
fi
for _ in $(seq 20); do
  CO_OWN=$(curl -sf "$CO_URL/conditions/states")
  grep -q '/payment-there"' <<<"$CO_OWN" || break
  sleep 1
done
if grep -q '/payment-there"' <<<"$CO_OWN"; then
  echo "SCENARIO CO FAILED: a condition outlived its session"; echo "$CO_OWN"; exit 1
fi
grep -q 'conditionId="shop"' <<<"$CO_OWN" \
  || { echo "SCENARIO CO FAILED: the administrator's condition is gone"; echo "$CO_OWN"; exit 1; }
kill "$CO_BROKER_PID" 2>/dev/null || true
wait "$CO_BROKER_PID" 2>/dev/null || true
echo "  ✓ conditions-of-a-session: gone with it, the administrator's stayed"

# Where one application defines them all, consumers only read (#406).
CO_FINGERPRINT=$(grep -oE 'fingerprint="cd1:[0-9a-f]{64}"' <<<"$CO_OWN") \
  || { echo "SCENARIO CO FAILED: the state has no fingerprint"; echo "$CO_OWN"; exit 1; }
DDSR_SESSION_CONDITIONS=false start_co_broker broker-co-closed
co_status 400 PUT "$CO_URL/conditions/session/condition?consumerId=anybody" -d "$(condition mine)"
co_status 200 PUT "$CO_URL/conditions/condition" -d "$SHOP"
grep -qF "$CO_FINGERPRINT" "$WORK/co-answer.txt" \
  || { echo "SCENARIO CO FAILED: another fingerprint than $CO_FINGERPRINT after a restart"; cat "$WORK/co-answer.txt"; exit 1; }
kill "$CO_BROKER_PID" 2>/dev/null || true
wait "$CO_BROKER_PID" 2>/dev/null || true
echo "  ✓ conditions-of-one-application: consumers define none, the fingerprint is the same after a restart"

# Given with the configuration (#413): there before the broker is ready, and nobody's to change.
co_ready() { # satisfied
  local state
  for _ in $(seq 60); do
    state=$(curl -sf "$CO_URL/conditions/state?id=fennec.services.ready" || true)
    if [ "$1" = true ]; then
      grep -q 'satisfied="true"' <<<"$state" && return
    else
      grep -q 'problem=' <<<"$state" && ! grep -q 'satisfied="true"' <<<"$state" && return
    fi
    sleep 1
  done
  echo "SCENARIO CO FAILED: the broker does not say that it is ready ($1)"; echo "$state"; exit 1
}
condition given-by-file >"$WORK/given.xmi"
DDSR_GIVEN_CONDITIONS="$SHOP" DDSR_GIVEN_CONDITIONS_FILE="$WORK/given.xmi" start_co_broker broker-co-given
co_ready true
for id in shop given-by-file; do
  co_status 200 GET "$CO_URL/conditions/state?id=$id"
  grep -q 'given="true"' "$WORK/co-answer.txt" \
    || { echo "SCENARIO CO FAILED: '$id' is not given"; cat "$WORK/co-answer.txt" "$WORK/broker-co-given.log"; exit 1; }
done
co_status 200 PUT "$CO_URL/conditions/condition" -d "$SHOP"
co_status 400 PUT "$CO_URL/conditions/condition" -d "$(condition shop)"
co_status 404 DELETE "$CO_URL/conditions/condition?id=shop"
kill "$CO_BROKER_PID" 2>/dev/null || true
wait "$CO_BROKER_PID" 2>/dev/null || true
DDSR_GIVEN_CONDITIONS="<broken" start_co_broker broker-co-given-wrong
co_ready false
kill "$CO_BROKER_PID" 2>/dev/null || true
wait "$CO_BROKER_PID" 2>/dev/null || true
echo "  ✓ conditions-given: there from the start and not to be changed; a broken document keeps the broker from being ready"
echo "Scenario CO OK"

# ============================================================ Scenario X
log "Scenario X: the Payment example, tagged"
# The tag example (#281): PayPal (the Java provider) and card (a TS
# provider serving Payment and InstallmentPlan from one implementation)
# bring their tags; the tree, a rule and the facade per tag do the rest.
X_URL="http://localhost:8897/ddsr/rest"
require_port_free 8897
require_port_free 9091
require_port_free 9095
(cd "$WORK" && rm -rf broker-x && mkdir -p broker-x && cd broker-x \
  && exec env -u DDSR_AUTH_MODE -u DDSR_JWT_ISSUER DDSR_HTTP_PORT=8897 DDSR_PUBLIC_URL="$X_URL" \
       "$BROKER_JAVA" -Dgosh.args=--nointeractive -jar "$BROKER_JAR") >"$WORK/broker-x.log" 2>&1 &
X_BROKER_PID=$!
PIDS+=("$X_BROKER_PID")
wait_for_url "$X_URL/catalog" 60
wait_for_broker_contracts "$X_URL"
wait_for_url "$X_URL/tags/tree" 60
x_status() { # expected method path
  local got
  got=$(curl -s -o /dev/null -w '%{http_code}' -X "$2" "$X_URL/$3")
  [ "$got" = "$1" ] || { echo "SCENARIO X FAILED: $2 $3 answered $got, expected $1"; exit 1; }
}
# The tree the example works with — what an application seeds when it is
# installed. Every leaf may be given by a provider itself.
for tag in "id=payment&name=Payment" "parent=payment&id=method&name=Method" \
           "parent=payment/method&id=paypal&name=PayPal&selfAssignable=true" \
           "parent=payment/method&id=card&name=Card&selfAssignable=true" \
           "parent=payment&id=terms&name=Terms" \
           "parent=payment/terms&id=instant&name=Instant&selfAssignable=true" \
           "parent=payment/terms&id=installment&name=Installment&selfAssignable=true"; do
  x_status 200 PUT "tags/tag?$tag"
done
x_status 204 PUT "tags/rule?path=payment/method/card&kind=implementation&filter=(payment.scheme%3Dcard)"

(cd "$WORK" && mkdir -p payment-x && cd payment-x \
  && exec env -u DDSR_OAUTH_TOKEN_URI -u DDSR_TOKENS DDSR_BROKER_URL="$X_URL" \
       java -Dgosh.args=--nointeractive -jar "$PROVIDER_JAR") >"$WORK/payment-x.log" 2>&1 &
X_PAYPAL_PID=$!
PIDS+=("$X_PAYPAL_PID")
(cd "$TS/examples/payment" \
  && exec env -u DDSR_OAUTH_TOKEN_URI BROKER_URL="$X_URL" SERVICE_URL="http://localhost:9095/card" \
       node --import tsx card-provider.ts) >"$WORK/card-x.log" 2>&1 &
X_CARD_PID=$!
PIDS+=("$X_CARD_PID")
wait_for_line "$WORK/payment-x.log" "published payments-java" 90
wait_for_line "$WORK/card-x.log" "published as reference" 60

x_keys() { # query → the keys, one per line
  local answer
  answer=$(curl -sf "$X_URL/tags/find?$1") || { echo "SCENARIO X FAILED: find?$1 did not answer"; exit 1; }
  grep -o '<keys>[^<]*</keys>' <<<"$answer" | sed 's/<[^>]*>//g' | sort | tr '\n' ' '
}
x_expect() { # what got expected
  [ "$2" = "$3" ] || { echo "SCENARIO X FAILED: $1 — got '$2', expected '$3'"; exit 1; }
}
x_expect "implementations under payment" "$(x_keys 'path=payment&kind=implementation')" \
  "payments-card/InstallmentPlan payments-card/Payment payments-java/Payment@1.0.0 "
x_expect "implementations under payment/method/card" "$(x_keys 'path=payment/method/card&kind=implementation')" \
  "payments-card/InstallmentPlan payments-card/Payment "
x_expect "contracts under payment/terms" "$(x_keys 'path=payment/terms&kind=contract')" "InstallmentPlan Payment "
x_expect "contracts under payment/terms/installment" "$(x_keys 'path=payment/terms/installment&kind=contract')" \
  "InstallmentPlan "
echo "  ✓ x-find: the hierarchy finds both providers under payment, card's two contracts under its method, a contract by its terms"
OF=$(curl -sf "$X_URL/tags/of?kind=implementation&key=payments-card/Payment")
grep -Eq 'path="payment/method/card"( origin="SOURCE")?/>' <<<"$OF" && grep -q 'path="payment/method/card" origin="RULE"' <<<"$OF" \
  || { echo "SCENARIO X FAILED: card's tag is not carried by itself and by the rule"; echo "$OF"; exit 1; }
echo "  ✓ x-rule: card carries payment/method/card by itself and by the rule (payment.scheme=card)"

x_refs() { # tag interface → how many references the facade answers
  curl -sf "$X_URL/scoped/$1/references?interface=$2" | grep -c '<references' || true
}
x_expect "Payment through /scoped/payment" "$(x_refs payment Payment)" 2
x_expect "Payment through /scoped/payment/method/paypal" "$(x_refs payment/method/paypal Payment)" 1
x_expect "InstallmentPlan through /scoped/payment/terms/instant" "$(x_refs payment/terms/instant InstallmentPlan)" 0
x_expect "InstallmentPlan through /scoped/payment/terms/installment" "$(x_refs payment/terms/installment InstallmentPlan)" 1
echo "  ✓ x-facade: a shop under payment/terms/instant sees no instalments; under payment/terms/installment it does"
PLAN=$(curl -sf -X POST "http://localhost:9095/card/installments?amount=1200&months=12") \
  && AGREED=$(curl -sf -X POST "http://localhost:9095/card/installments/$PLAN/accept") \
  || { echo "SCENARIO X FAILED: the instalment plan could not be offered or accepted"; exit 1; }
grep -q "12 x 100.00" <<<"$AGREED" || { echo "SCENARIO X FAILED: accepted '$AGREED'"; exit 1; }
echo "  ✓ x-installments: offered $PLAN and accepted ($AGREED)"
kill "$X_CARD_PID" "$X_PAYPAL_PID" 2>/dev/null || true
wait "$X_CARD_PID" "$X_PAYPAL_PID" 2>/dev/null || true
kill "$X_BROKER_PID" 2>/dev/null || true
wait "$X_BROKER_PID" 2>/dev/null || true
echo "Scenario X OK"

# ============================================================ Scenario Y
# Who may see which tag (#282): OPA is the policy decision point, APISIX
# the enforcement point in front of the tag facade of the secured broker.
# Grants are Keycloak groups mirroring the tag tree; the policy needs only
# the caller and the path. The facade still verifies every token itself.
if secured && command -v podman >/dev/null 2>&1; then
  log "Scenario Y: OPA and APISIX in front of the tag facade"
  require_port_free 9091
  require_port_free 9095
  require_port_free 18092
  require_port_free 18181
  OPA_TESTS=$(podman run --rm -v "$ROOT/itest/opa:/policy:ro,Z" "$OPA_IMAGE" test /policy 2>&1) \
    || { echo "SCENARIO Y FAILED: the policy's own tests"; echo "$OPA_TESTS"; exit 1; }
  echo "  ✓ y-policy: $(tail -1 <<<"$OPA_TESTS")"

  # The example on the secured broker, its tree seeded by the administrator.
  for tag in "id=payment" "parent=payment&id=method" "parent=payment/method&id=paypal&selfAssignable=true" \
             "parent=payment/method&id=card&selfAssignable=true" "parent=payment&id=terms" \
             "parent=payment/terms&id=instant&selfAssignable=true" \
             "parent=payment/terms&id=installment&selfAssignable=true"; do
    curl_broker -sf -o /dev/null -X PUT "$BROKER_URL/tags/tag?$tag" \
      || { echo "SCENARIO Y FAILED: seeding the tag tree ($tag)"; exit 1; }
  done
  as_client payment-java start_jar payment-y "$PROVIDER_JAR" "$WORK/payment-y"
  Y_PAYPAL_PID=$LAST_PID
  (cd "$TS/examples/payment" && export_client ts-provider \
    && BROKER_URL="$BROKER_URL" SERVICE_URL="http://localhost:9095/card" exec node --import tsx card-provider.ts) \
    >"$WORK/card-y.log" 2>&1 &
  Y_CARD_PID=$!
  PIDS+=("$Y_CARD_PID")
  wait_for_line "$WORK/payment-y.log" "published payments-java" 90
  wait_for_line "$WORK/card-y.log" "published as reference" 60

  podman rm -f -v "$OPA_CONTAINER" >/dev/null 2>&1 || true
  podman run -d --name "$OPA_CONTAINER" --network host -v "$ROOT/itest/opa:/policy:ro,Z" \
    "$OPA_IMAGE" run --server --addr 127.0.0.1:18181 /policy/tags.rego >/dev/null
  podman rm -f -v "$APISIX_CONTAINER" >/dev/null 2>&1 || true
  podman run -d --name "$APISIX_CONTAINER" --network host \
    -v "$ROOT/itest/opa/apisix-config.yaml:/usr/local/apisix/conf/config.yaml:ro,Z" \
    -v "$ROOT/itest/opa/apisix.yaml:/usr/local/apisix/conf/apisix.yaml:ro,Z" "$APISIX_IMAGE" >/dev/null
  GATEWAY="http://127.0.0.1:18092/ddsr/rest"
  waited=0
  until [ "$(curl -s -o /dev/null -w '%{http_code}' "$GATEWAY/scoped/payment/references?interface=Payment")" = 403 ]; do
    sleep 1
    waited=$((waited + 1))
    if [ "$waited" -ge 90 ]; then
      podman logs --tail 30 "$APISIX_CONTAINER" >&2 || true
      echo "SCENARIO Y FAILED: the gateway does not answer for the facade within 90 s"; exit 1
    fi
  done
  echo "  ✓ y-no-token: the gateway turns away a request without a token (403)"

  # The whole checklist (itest/opa/access-matrix.tsv): who is turned away,
  # who gets through, what is routed at all, and what holds around the
  # gateway — as a JUnit report beside the logs.
  if ! "$ROOT/itest/opa/check-access.sh" "$ROOT/itest/opa/access-matrix.tsv" "$GATEWAY" "$BROKER_URL" \
       "$WORK/tag-access.junit.xml"; then
    echo "SCENARIO Y FAILED: the access checklist — see $WORK/tag-access.junit.xml"; exit 1
  fi

  kill "$Y_CARD_PID" "$Y_PAYPAL_PID" 2>/dev/null || true
  wait "$Y_CARD_PID" "$Y_PAYPAL_PID" 2>/dev/null || true
  podman rm -f -v "$OPA_CONTAINER" "$APISIX_CONTAINER" >/dev/null 2>&1 || true
  SCENARIO_Y="Y + "
  echo "Scenario Y OK"
else
  SCENARIO_Y=""
  echo "Scenario Y skipped: it needs the secured harness (Keycloak) and podman"
fi

# ============================================================ Scenario L
log "Scenario L: payload models from the Model Atlas"
# The broker's other source of payload models (#256): a Model Atlas holds
# the released packages, the broker reads them pinned by fingerprint and
# hands out nothing the atlas has not released. The atlas is the published
# file image; its scope and the example model on stage release come from
# the environment and a seed folder, nothing of it is built here.
atlas_expect() { # expected actual what
  [ "$2" = "$1" ] || { echo "SCENARIO L FAILED: $3 answered $2, expected $1"; exit 1; }
}
if command -v podman >/dev/null 2>&1; then
  require_port_free "$ATLAS_PORT"
  require_port_free 8896
  require_port_free 9099
  ATLAS_SEED="$WORK/atlas-seed"
  mkdir -p "$ATLAS_SEED/scopes/fennec"
  cp "$ROOT/org.eclipse.fennec.services.examples.model/model/example.ecore" "$ATLAS_SEED/scopes/fennec/"
  podman rm -f -v "$ATLAS_CONTAINER" >/dev/null 2>&1 || true
  podman run -d --name "$ATLAS_CONTAINER" -p "$ATLAS_PORT:8080" \
    -e MODEL_ATLAS_SCOPE=fennec -e INITIAL_MODELS_FOLDER=/initial-models \
    -v "$ATLAS_SEED:/initial-models:ro,Z" "$ATLAS_IMAGE" >/dev/null
  ATLAS_URL="http://localhost:$ATLAS_PORT/atlas/rest"
  waited=0
  until [ "$(curl -s -o /dev/null -w '%{http_code}' "$ATLAS_URL/fennec/schema/stages/release/content?nsUri=http://geckoprojects.org/ddsr/example")" = 200 ]; do
    sleep 1
    waited=$((waited + 1))
    if [ "$waited" -ge 120 ]; then
      podman logs --tail 40 "$ATLAS_CONTAINER" >&2 || true
      echo "SCENARIO L FAILED: the atlas did not release the example model within 120 s"; exit 1
    fi
  done
  echo "  atlas up, the example model on stage release"

  ATLAS_BROKER_URL="http://localhost:8896/ddsr/rest"
  (cd "$WORK" && mkdir -p broker-atlas && cd broker-atlas \
    && exec env -u DDSR_AUTH_MODE -u DDSR_JWT_ISSUER DDSR_HTTP_PORT=8896 DDSR_PUBLIC_URL="$ATLAS_BROKER_URL" \
         DDSR_MODELS=atlas DDSR_MODELS_STRICT=true DDSR_MODELS_ATLAS_URI="$ATLAS_URL" DDSR_MODELS_ATLAS_SCOPE=fennec \
         "$BROKER_JAVA" -Dgosh.args=--nointeractive -jar "$BROKER_JAR") >"$WORK/broker-atlas.log" 2>&1 &
  ATLAS_BROKER_PID=$!
  PIDS+=("$ATLAS_BROKER_PID")
  wait_for_url "$ATLAS_BROKER_URL/catalog" 60
  wait_for_broker_contracts "$ATLAS_BROKER_URL"
  grep -q "payload models come from the Model Atlas at $ATLAS_URL" "$WORK/broker-atlas.log" \
    || { echo "SCENARIO L FAILED: the broker does not read its models from the atlas"; tail -40 "$WORK/broker-atlas.log"; exit 1; }

  # The Java provider registers PersonStore, whose contract pins the example
  # model: the gate asks the atlas, and the atlas has released that version.
  (cd "$WORK" && mkdir -p payment-atlas && cd payment-atlas \
    && exec env -u DDSR_OAUTH_TOKEN_URI DDSR_TOKENS=none DDSR_BROKER_URL="$ATLAS_BROKER_URL" \
         PAYMENTS_HTTP_PORT=9099 PAYMENTS_PUBLIC_URL="http://localhost:9099/payments" \
         PAYMENTS_PROVIDER_NAME=payments-atlas PAYMENTS_PUBLISH_PERSON_STORE=true \
         java -Dgosh.args=--nointeractive -jar "$PROVIDER_JAR") >"$WORK/payment-atlas.log" 2>&1 &
  ATLAS_PROVIDER_PID=$!
  PIDS+=("$ATLAS_PROVIDER_PID")
  wait_for_line "$WORK/payment-atlas.log" "published PersonStore" 90
  LISTED=$(curl -sf "$ATLAS_BROKER_URL/references?interface=PersonStore") \
    || { echo "SCENARIO L FAILED: the lookup did not answer"; exit 1; }
  # The flavor names host and base path apart; the implementation's name
  # comes from its model (person-store.xmi), not from PAYMENTS_PROVIDER_NAME.
  { grep -q 'name="person-store-java"' <<<"$LISTED" && grep -q 'host="http://localhost:9099"' <<<"$LISTED"; } \
    || { echo "SCENARIO L FAILED: PersonStore is not listed"; echo "$LISTED" | head -c 2000
         grep -i "payload\|refus" "$WORK/broker-atlas.log" | tail -10; exit 1; }
  echo "  ✓ atlas-gate: PersonStore registered, its pinned model resolved at the atlas"

  # A consumer gets the model from the broker, and it is the atlas's.
  # Pinned: a 200 is the model at exactly that fingerprint (BrokerModels, #355).
  MODEL_STATUS=$(curl -s -o "$WORK/atlas-model.ecore" -w '%{http_code}' \
    "$ATLAS_BROKER_URL/models?nsURI=http://geckoprojects.org/ddsr/example&fingerprint=$EXAMPLE_FP")
  [ "$MODEL_STATUS" = 200 ] \
    || { echo "SCENARIO L FAILED: the broker did not hand out the example model at $EXAMPLE_FP ($MODEL_STATUS)"; head -c 600 "$WORK/atlas-model.ecore"; exit 1; }
  grep -q 'nsURI="http://geckoprojects.org/ddsr/example"' "$WORK/atlas-model.ecore" \
    || { echo "SCENARIO L FAILED: what the broker handed out is not the example model"; head -c 600 "$WORK/atlas-model.ecore"; exit 1; }
  atlas_expect 404 "$(curl -s -o /dev/null -w '%{http_code}' \
    "$ATLAS_BROKER_URL/models?nsURI=http://geckoprojects.org/ddsr/example&fingerprint=fp1:0000")" \
    "the example model pinned at a version the atlas does not hold"
  echo "  ✓ atlas-models: the broker hands out the atlas's model at its fingerprint, and no other version"

  # What a provider hands in goes to the broker's own store; it is not a
  # released model, so the broker does not hand it out.
  cat >"$WORK/handed-in.ecore" <<'ECORE'
<?xml version="1.0" encoding="UTF-8"?>
<ecore:EPackage xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:ecore="http://www.eclipse.org/emf/2002/Ecore"
    name="handedin" nsURI="http://example.org/itest/handed-in" nsPrefix="handedin">
  <eClassifiers xsi:type="ecore:EClass" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" name="Thing"/>
</ecore:EPackage>
ECORE
  atlas_expect 201 "$(curl -s -o /dev/null -w '%{http_code}' -X PUT -H 'Content-Type: application/xml' \
    --data-binary @"$WORK/handed-in.ecore" "$ATLAS_BROKER_URL/models")" "a model handed in"
  atlas_expect 404 "$(curl -s -o /dev/null -w '%{http_code}' \
    "$ATLAS_BROKER_URL/models?nsURI=http://example.org/itest/handed-in")" "a model only handed in, not released"
  echo "  ✓ atlas-authority: a model handed in is not one the atlas released"

  kill "$ATLAS_PROVIDER_PID" "$ATLAS_BROKER_PID" 2>/dev/null || true
  wait "$ATLAS_PROVIDER_PID" "$ATLAS_BROKER_PID" 2>/dev/null || true
  podman rm -f -v "$ATLAS_CONTAINER" >/dev/null 2>&1 || true
  echo "Scenario L OK: the broker's payload models come from the atlas, released and pinned"
  SCENARIO_L="L + "
else
  echo "Scenario L skipped: the Model Atlas runs as a container and there is no podman"
  SCENARIO_L=""
fi

# ============================================================ Scenario M
log "Scenario M: client certificates, mode mtls"
# The other authentication mode (SECURITY.md §7d), independent of
# Keycloak: a CA issued for this run, a broker that ends TLS itself and
# demands a client certificate on HTTPS, and next to it a plain listener
# where a gateway hands the certificate on in a header. Roles come from
# the broker's own mapping of the certificates' CNs.
TLS_DIR="$WORK/tls"
"$ROOT/itest/tls/make-certs.sh" "$TLS_DIR" java-client harness payment-java rsa-example rsa-example-consumer ts-provider ts-ledger
MTLS_URL="https://localhost:8898/ddsr/rest"
GATEWAY_URL="http://127.0.0.1:8899/ddsr/rest"
require_port_free 8898
require_port_free 8899
(cd "$WORK" && mkdir -p broker-mtls && cd broker-mtls \
  && exec env -u DDSR_JWT_ISSUER DDSR_AUTH_MODE=mtls DDSR_PUBLIC_URL="$MTLS_URL" \
       DDSR_HTTP_PORT=8899 DDSR_HTTPS_ENABLE=true DDSR_HTTPS_PORT=8898 \
       DDSR_HTTPS_KEYSTORE="$TLS_DIR/server.p12" DDSR_HTTPS_KEYSTORE_PASSWORD=changeit \
       DDSR_HTTPS_TRUSTSTORE="$TLS_DIR/truststore.p12" DDSR_HTTPS_TRUSTSTORE_PASSWORD=changeit \
       DDSR_HTTPS_CLIENT_CERTIFICATE=needs DDSR_MTLS_TRUSTED_ISSUERS="CN=Fennec Harness CA,O=Fennec" \
       DDSR_MTLS_ROLES="java-client=service-consumer,service-provider|payment-java=service-provider,service-consumer|rsa-example=service-provider,service-consumer|rsa-example-consumer=service-consumer|ts-provider=service-provider,service-consumer|ts-ledger=service-provider,service-consumer|harness=service-admin" \
       DDSR_MTLS_GATEWAY_HEADER=X-Client-Cert DDSR_MTLS_GATEWAY_ADDRESSES=127.0.0.1 \
       "$BROKER_JAVA" -Dgosh.args=--nointeractive -jar "$BROKER_JAR") >"$WORK/broker-mtls.log" 2>&1 &
MTLS_PID=$!
PIDS+=("$MTLS_PID")
as_certificate() { # holder curl-args...
  local holder="$1"; shift
  curl -s -o /dev/null -w '%{http_code}' --cacert "$TLS_DIR/ca.crt" \
    --cert "$TLS_DIR/$holder.crt" --key "$TLS_DIR/$holder.key" "$@"
}
expect_status() { # expected actual what
  [ "$2" = "$1" ] || { echo "SCENARIO M FAILED: $3 answered $2, expected $1"; exit 1; }
}
waited=0
until [ "$(as_certificate harness "$MTLS_URL/catalog")" = 200 ]; do
  sleep 1
  waited=$((waited + 1))
  [ "$waited" -lt 60 ] || { echo "TIMEOUT waiting for the mtls broker"; tail -30 "$WORK/broker-mtls.log"; exit 1; }
done
wait_for_broker_contracts "$MTLS_URL" --cacert "$TLS_DIR/ca.crt" --cert "$TLS_DIR/harness.crt" --key "$TLS_DIR/harness.key"
# The broker announces its own contracts at its public URL — not at the
# default address, where the main broker of this harness answers. A
# self-publication that ran before its configuration arrived did exactly
# that once (CI), and the Java client then called the wrong broker.
grep -q 'https://localhost:8898' <<<"$(curl -s --cacert "$TLS_DIR/ca.crt" --cert "$TLS_DIR/java-client.crt" \
    --key "$TLS_DIR/java-client.key" "$MTLS_URL/references?interface=BrokerCatalog")" \
  || { echo "SCENARIO M FAILED: the mtls broker announced its catalog somewhere other than $MTLS_URL"
       grep -a "seeded and served" "$WORK/broker-mtls.log"; exit 1; }
# No certificate, or one of another authority: no TLS connection at all.
expect_status 000 "$(curl -s -o /dev/null -w '%{http_code}' --cacert "$TLS_DIR/ca.crt" "$MTLS_URL/catalog" || true)" \
  "a call without a certificate"
expect_status 000 "$(as_certificate stranger "$MTLS_URL/catalog" || true)" "a certificate of another authority"
echo "  ✓ tls: without a certificate of the harness CA there is no connection"
expect_status 200 "$(as_certificate java-client "$MTLS_URL/catalog")" "java-client reading the catalog"
expect_status 403 "$(as_certificate java-client "$MTLS_URL/registry")" "java-client reading the registry"
expect_status 200 "$(as_certificate harness "$MTLS_URL/registry")" "harness (service-admin) reading the registry"
echo "  ✓ roles: the CN's mapped roles decide — a consumer may not read the registry, the admin may"
expect_status 401 "$(curl -s -o /dev/null -w '%{http_code}' "$GATEWAY_URL/catalog")" \
  "a call on the gateway listener without a certificate header"
HARNESS_DER=$(openssl x509 -in "$TLS_DIR/harness.crt" -outform DER | base64 -w0)
expect_status 200 "$(curl -s -o /dev/null -w '%{http_code}' -H "X-Client-Cert: $HARNESS_DER" "$GATEWAY_URL/registry")" \
  "the admin's certificate handed on by the gateway"
echo "  ✓ gateway: the certificate in the header counts from the gateway's address, nothing without it"
# The Java client, with its certificate in a key store: it subscribes, and
# the example consumer's lookup of Payment is answered by the broker (#268:
# the catalog round trip that used to prove it was an SDK debug component).
(cd "$WORK" && mkdir -p client-mtls && cd client-mtls \
  && exec env -u DDSR_OAUTH_TOKEN_URI DDSR_TOKENS=none DDSR_BROKER_URL="$MTLS_URL" DDSR_CONSUMER_ID=java-client \
       DDSR_TLS_KEYSTORE="$TLS_DIR/java-client.p12" DDSR_TLS_KEYSTORE_PASSWORD=changeit \
       DDSR_TLS_TRUSTSTORE="$TLS_DIR/truststore.p12" DDSR_TLS_TRUSTSTORE_PASSWORD=changeit \
       java -Dgosh.args=--nointeractive -jar "$CLIENT_JAR") >"$WORK/client-mtls.log" 2>&1 &
MTLS_CLIENT_PID=$!
PIDS+=("$MTLS_CLIENT_PID")
wait_for_line "$WORK/client-mtls.log" "registered PaymentRemote proxy\|Payment has no providers yet\|PaymentRemote proxy registration FAILED" 60
if grep -aq "PaymentRemote proxy registration FAILED" "$WORK/client-mtls.log"; then
  echo "SCENARIO M FAILED: the Java client's lookup over TLS failed"; grep -a -A3 "registration FAILED" "$WORK/client-mtls.log" | head -5
  exit 1
fi
# Waited for, not looked for once: the lookup's line can come a moment
# before the subscription's.
wait_for_line "$WORK/client-mtls.log" "subscribed to $MTLS_URL/events" 30 \
  || { echo "SCENARIO M FAILED: the Java client did not subscribe over TLS"; exit 1; }
if grep -aq "SSLHandshakeException\|event stream dropped" "$WORK/client-mtls.log"; then
  echo "SCENARIO M FAILED: the Java client's TLS failed"; grep -a "SSLHandshakeException\|dropped" "$WORK/client-mtls.log" | head -3
  exit 1
fi
echo "  ✓ java-client: subscribed and listed the catalog with its certificate"
kill "$MTLS_CLIENT_PID" 2>/dev/null || true
wait "$MTLS_CLIENT_PID" 2>/dev/null || true

# The TypeScript provider, the same way: its fetch shows the certificate
# (tlsFetch), it believes the harness CA, and it publishes Payment from
# its document without a token anywhere.
require_port_free 9097
(cd "$TS/examples/payment" \
  && exec env -u DDSR_OAUTH_TOKEN_URI BROKER_URL="$MTLS_URL" SERVICE_URL="http://localhost:9097/payments" \
       PROVIDER_NAME=payments-ts-mtls DDSR_CONSUMER_ID=ts-provider DDSR_BROKER_AUTHENTICATION=certificate \
       DDSR_TLS_KEYSTORE="$TLS_DIR/ts-provider.p12" DDSR_TLS_KEYSTORE_PASSWORD=changeit DDSR_TLS_CA="$TLS_DIR/ca.crt" \
       node --import tsx provider.ts) >"$WORK/provider-ts-mtls.log" 2>&1 &
MTLS_TS_PID=$!
PIDS+=("$MTLS_TS_PID")
wait_for_line "$WORK/provider-ts-mtls.log" "published as reference" 60
# The answer first, then the look into it (see scenario B).
LISTED=$(curl -s --cacert "$TLS_DIR/ca.crt" --cert "$TLS_DIR/java-client.crt" --key "$TLS_DIR/java-client.key" \
    "$MTLS_URL/references?interface=Payment") \
  || { echo "SCENARIO M FAILED: the mtls broker's lookup did not answer"; exit 1; }
grep -q 'payments-ts-mtls' <<<"$LISTED" \
  || { echo "SCENARIO M FAILED: the mtls broker does not list the TypeScript provider"; tail -20 "$WORK/provider-ts-mtls.log"; exit 1; }
kill "$MTLS_TS_PID" 2>/dev/null || true
wait "$MTLS_TS_PID" 2>/dev/null || true
echo "  ✓ ts-provider: published Payment over its certificate, listed to a consumer of the CA"

# And a TypeScript provider serving by certificate: the ledger of
# scenario T over HTTPS, demanding a client certificate of the CA and
# mapping roles to its CN — the twin of the broker's own mode mtls.
LEDGER_URL="https://localhost:9098/ts-ledger"
require_port_free 9098
(cd "$TS/examples/payment" \
  && exec env -u DDSR_OAUTH_TOKEN_URI -u DDSR_JWT_ISSUER LEDGER_AUTH=mtls BROKER_URL="$MTLS_URL" SERVICE_URL="$LEDGER_URL" \
       DDSR_CONSUMER_ID=ts-ledger DDSR_BROKER_AUTHENTICATION=certificate \
       DDSR_TLS_KEYSTORE="$TLS_DIR/ts-ledger.p12" DDSR_TLS_KEYSTORE_PASSWORD=changeit DDSR_TLS_CA="$TLS_DIR/ca.crt" \
       DDSR_HTTPS_KEYSTORE="$TLS_DIR/server.p12" DDSR_HTTPS_KEYSTORE_PASSWORD=changeit \
       DDSR_MTLS_TRUSTED_ISSUERS="CN=Fennec Harness CA,O=Fennec" \
       DDSR_MTLS_ROLES="java-client=ledger-reader|harness=ledger-reader,ledger-writer" \
       node --import tsx ledger-ts.ts) >"$WORK/ledger-ts-mtls.log" 2>&1 &
MTLS_LEDGER_PID=$!
PIDS+=("$MTLS_LEDGER_PID")
wait_for_line "$WORK/ledger-ts-mtls.log" "published as reference" 60
expect_status 000 "$(curl -s -o /dev/null -w '%{http_code}' --cacert "$TLS_DIR/ca.crt" "$LEDGER_URL/version" || true)" \
  "the TypeScript ledger without a certificate"
expect_status 000 "$(as_certificate stranger "$LEDGER_URL/version" || true)" \
  "the TypeScript ledger with a certificate of another authority"
expect_status 200 "$(as_certificate java-client "$LEDGER_URL/version")" "the ledger's version for java-client"
expect_status 200 "$(as_certificate java-client "$LEDGER_URL/balance")" "the ledger's balance for java-client (ledger-reader)"
expect_status 403 "$(as_certificate java-client "$LEDGER_URL/record")" "recording as java-client (no ledger-writer)"
expect_status 200 "$(as_certificate harness "$LEDGER_URL/record")" "recording as harness (ledger-writer)"
# The answer first, then the look into it (see scenario B).
LISTED=$(curl -s --cacert "$TLS_DIR/ca.crt" --cert "$TLS_DIR/java-client.crt" --key "$TLS_DIR/java-client.key" \
    "$MTLS_URL/references?interface=TsLedger") \
  || { echo "SCENARIO M FAILED: the mtls broker's lookup for TsLedger did not answer"; exit 1; }
grep -q 'MutualTlsScheme' <<<"$LISTED" \
  || { echo "SCENARIO M FAILED: the TypeScript ledger is announced without its client-certificate scheme"; exit 1; }
kill "$MTLS_LEDGER_PID" 2>/dev/null || true
wait "$MTLS_LEDGER_PID" 2>/dev/null || true
echo "  ✓ ts-ledger: served by certificate — none or a foreign one is no connection, roles per CN decide, the scheme is announced"

if secured; then
  # Discovery by certificate, calls by token (SECURITY.md §7d): the Java
  # provider announces PersonStore to this broker with its certificate and
  # serves it in mode bearer for the audience person-store; the client
  # finds it with its certificate and calls it with a token of that
  # audience. Neither shows the broker a token. One name on both sides:
  # each certificate's CN is the node's client id.
  PERSONS_URL="http://localhost:9095/payments"
  require_port_free 9095
  (cd "$WORK" && mkdir -p payment-mtls && cd payment-mtls \
    && exec env -u DDSR_OAUTH_TOKEN_URI DDSR_TOKENS=none DDSR_BROKER_URL="$MTLS_URL" \
         DDSR_CONSUMER_ID=payment-java DDSR_TLS_KEYSTORE="$TLS_DIR/payment-java.p12" \
         DDSR_TLS_KEYSTORE_PASSWORD=changeit DDSR_TLS_TRUSTSTORE="$TLS_DIR/truststore.p12" \
         DDSR_TLS_TRUSTSTORE_PASSWORD=changeit PAYMENTS_HTTP_PORT=9095 PAYMENTS_PUBLIC_URL="$PERSONS_URL" \
         PAYMENTS_PROVIDER_NAME=payments-mtls PAYMENTS_PUBLISH_PERSON_STORE=true PERSON_STORE_AUTH=bearer \
         DDSR_JWT_ISSUER="$KEYCLOAK_REALM_URL" DDSR_JWT_JWKS_URI="$KEYCLOAK_REALM_URL/protocol/openid-connect/certs" \
         DDSR_JWT_AUDIENCES=person-store DDSR_JWT_SCOPE_CLAIM=realm_access.roles DDSR_JWT_SUBJECT_CLAIM=azp \
         java -Dgosh.args=--nointeractive -jar "$PROVIDER_JAR") >"$WORK/payment-mtls.log" 2>&1 &
  MTLS_PROVIDER_PID=$!
  PIDS+=("$MTLS_PROVIDER_PID")
  wait_for_line "$WORK/payment-mtls.log" "published PersonStore" 90
  # Since #204 the generic distribution announces only what the
  # whiteboard lists as deployed, so this should hold at once; the wait
  # stays as a guard, because a slow runner is where that order was
  # first seen broken. Served guarded means 401 without a token.
  waited=0
  until [ "$(curl -s -o /dev/null -w '%{http_code}' "$PERSONS_URL/persons/nobody")" = 401 ]; do
    sleep 1
    waited=$((waited + 1))
    if [ "$waited" -ge 30 ]; then
      tail -40 "$WORK/payment-mtls.log"
      expect_status 401 "$(curl -s -o /dev/null -w '%{http_code}' "$PERSONS_URL/persons/nobody")" \
        "PersonStore called without a token, 30 s after it was announced"
    fi
  done
  # A lookup is a consumer's call — the admin's certificate holds no
  # service-consumer, so the consumer's is the one that asks.
  ANNOUNCED=$(curl -s --cacert "$TLS_DIR/ca.crt" --cert "$TLS_DIR/java-client.crt" --key "$TLS_DIR/java-client.key" \
    "$MTLS_URL/references?interface=PersonStore")
  grep -q "BearerTokenScheme" <<<"$ANNOUNCED" && grep -q "person-store" <<<"$ANNOUNCED" \
    || { echo "SCENARIO M FAILED: PersonStore is announced without the bearer scheme of its audience"
         head -c 3000 <<<"$ANNOUNCED"; echo; exit 1; }
  echo "  ✓ provider: announced over its certificate, serving in bearer, the scheme names the audience person-store"
  (cd "$WORK" && mkdir -p client-mtls-oauth && cd client-mtls-oauth \
    && exec env DDSR_BROKER_URL="$MTLS_URL" DDSR_TOKENS=oauth DDSR_BROKER_TOKENS=none DDSR_CONSUMER_ID=java-client \
         DDSR_TLS_KEYSTORE="$TLS_DIR/java-client.p12" DDSR_TLS_KEYSTORE_PASSWORD=changeit \
         DDSR_TLS_TRUSTSTORE="$TLS_DIR/truststore.p12" DDSR_TLS_TRUSTSTORE_PASSWORD=changeit \
         DDSR_OAUTH_TOKEN_URI="$KEYCLOAK_TOKEN_URI" DDSR_OAUTH_CLIENT_ID=java-client \
         DDSR_OAUTH_CLIENT_SECRET=java-client-secret DDSR_OAUTH_SCOPE= \
         java -Dgosh.args=--nointeractive -jar "$CLIENT_JAR") >"$WORK/client-mtls-oauth.log" 2>&1 &
  MTLS_OAUTH_PID=$!
  PIDS+=("$MTLS_OAUTH_PID")
  wait_for_line "$WORK/client-mtls-oauth.log" "travelled as protobuf" 90
  echo "  ✓ java-client: found PersonStore by certificate, called it with a token for person-store"
  kill "$MTLS_OAUTH_PID" "$MTLS_PROVIDER_PID" 2>/dev/null || true
  wait "$MTLS_OAUTH_PID" "$MTLS_PROVIDER_PID" 2>/dev/null || true

  # The same split through Remote Service Admin: the Ledger of scenario K,
  # exported and imported by nodes whose role configuration names their
  # certificate (rsa.config derives it into the client). They find each
  # other through the mtls broker by certificate, the import calls with a
  # token for rsa-example, and the interface's roles still decide.
  require_port_free 9096
  (cd "$WORK" && mkdir -p rsa-export-m && cd rsa-export-m \
    && exec env DDSR_BROKER_URL="$MTLS_URL" DDSR_BROKER_AUTHENTICATION=certificate \
         DDSR_TLS_KEYSTORE="$TLS_DIR/rsa-example.p12" DDSR_TLS_KEYSTORE_PASSWORD=changeit \
         DDSR_TLS_TRUSTSTORE="$TLS_DIR/truststore.p12" DDSR_TLS_TRUSTSTORE_PASSWORD=changeit \
         DDSR_OAUTH_TOKEN_URI="$KEYCLOAK_TOKEN_URI" DDSR_OAUTH_CLIENT_ID=rsa-example \
         DDSR_OAUTH_CLIENT_SECRET=rsa-example-secret DDSR_OAUTH_SCOPE= \
         DDSR_JWT_ISSUER="$KEYCLOAK_REALM_URL" DDSR_JWT_JWKS_URI="$KEYCLOAK_REALM_URL/protocol/openid-connect/certs" \
         DDSR_JWT_AUDIENCES=rsa-example DDSR_JWT_SCOPE_CLAIM=realm_access.roles DDSR_JWT_SUBJECT_CLAIM=azp \
         RSA_HTTP_PORT=9096 java -Dgosh.args=--nointeractive -jar "$RSA_EXPORT_JAR") >"$WORK/rsa-export-m.log" 2>&1 &
  RSA_EXPORT_PID=$!
  PIDS+=("$RSA_EXPORT_PID")
  wait_for_line "$WORK/rsa-export-m.log" "exported Ledger over REST" 150
  (cd "$WORK" && mkdir -p rsa-import-m && cd rsa-import-m \
    && exec env DDSR_BROKER_URL="$MTLS_URL" DDSR_BROKER_AUTHENTICATION=certificate \
         DDSR_TLS_KEYSTORE="$TLS_DIR/rsa-example-consumer.p12" DDSR_TLS_KEYSTORE_PASSWORD=changeit \
         DDSR_TLS_TRUSTSTORE="$TLS_DIR/truststore.p12" DDSR_TLS_TRUSTSTORE_PASSWORD=changeit \
         DDSR_OAUTH_TOKEN_URI="$KEYCLOAK_TOKEN_URI" DDSR_OAUTH_CLIENT_ID=rsa-example-consumer \
         DDSR_OAUTH_CLIENT_SECRET=rsa-example-consumer-secret DDSR_OAUTH_SCOPE= \
         java -Dgosh.args=--nointeractive -jar "$RSA_IMPORT_JAR") >"$WORK/rsa-import-m.log" 2>&1 &
  RSA_IMPORT_PID=$!
  PIDS+=("$RSA_IMPORT_PID")
  wait_for_line "$WORK/rsa-import-m.log" "ledger record" 150
  for expected in "ledger says ledger 1.0" "ledger balance of demo: 100.0" \
                  "ledger record refused, as it should be: HTTP 403"; do
    grep -aq "$expected" "$WORK/rsa-import-m.log" \
      || { echo "SCENARIO M FAILED: no '$expected' from the RSA import"; tail -30 "$WORK/rsa-import-m.log"; exit 1; }
  done
  echo "  ✓ rsa: Ledger exported and imported over the mtls broker by certificate, called by token, roles held"
  kill "$RSA_IMPORT_PID" "$RSA_EXPORT_PID" 2>/dev/null || true
  wait "$RSA_IMPORT_PID" "$RSA_EXPORT_PID" 2>/dev/null || true
fi
kill "$MTLS_PID" 2>/dev/null || true
wait "$MTLS_PID" 2>/dev/null || true
echo "Scenario M OK: a certificate is the credential — TLS, roles from the mapping, the gateway's header, the Java client$(secured && echo '; discovery by certificate, calls by token')"

log "HARNESS PASSED (A + P + B + V + LT + F + G + H + ${SCENARIO_T}N + W + CO + X + ${SCENARIO_Y}${SCENARIO_L}M, auth: $HARNESS_AUTH)"
