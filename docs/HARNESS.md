# Cross-Language Harness

The harness (FR-P4) is the executable proof that the Java and
TypeScript tracks interoperate — not by unit-testing each side against
fixtures, but by running real brokers, providers and consumers against
each other and asserting the promises the documentation makes:
lifecycle order with millisecond timestamps, typed property fidelity,
fingerprint equality, session visibility, and both event transports
over a real wire.

## Running it

```bash
# host processes (scenarios A + B + V + F + G + H + N + W + X + Y); podman for Keycloak, and OPA/APISIX in Y
./itest/run-harness.sh

# containerized incl. Mosquitto and RabbitMQ (scenarios A–K, Q–S, U) — podman is the
# vehicle, not a requirement
./itest/run-harness-podman.sh

# either of them against an open broker, without Keycloak
HARNESS_AUTH=none ./itest/run-harness.sh
```

The podman variant builds four images from the exported BND launches
(`ddsr/broker`, `ddsr/payment-java`, `ddsr/client-java`,
`ddsr/client-mqtt`) plus one TS image, all on
`--network=host` so every localhost default applies unchanged. The TS
image is also *built* with `--network=host`: its build installs
dependencies from the npm registry, and rootless podman 5.x (pasta)
hands the build container the host's `/etc/resolv.conf` unchanged — on a
host that resolves through the systemd-resolved stub (`127.0.0.53`, the
GitHub runners among them) that nameserver is unreachable from inside
and every lookup fails as `EAI_AGAIN`. Logs of failing scenarios land
under `itest/work-podman/`.

Both harnesses remove every container they start, together with its
anonymous volumes (`podman rm -f -v`, also before a container of the
same name is started again). Several images (Keycloak, Mosquitto,
RabbitMQ) declare volumes, and `--replace` or a bare `rm -f` left about a
dozen behind per run (#358). Nothing is pruned: other projects on the
same machine keep volumes of their own.

## Secured by default

Both harnesses run the broker the way a deployment should: in mode
`bearer` ([Security](SECURITY.md) §7a), against a Keycloak realm that
runs as a container for the length of the run
(`quay.io/keycloak/keycloak:26.4` on port 18080, realm
`itest/keycloak/fennec-realm.json`). The first check after the broker
is up is that a call **without** a token is turned away with `401`.
Right after it come the role matrix — a consumer may neither publish
nor read the registry, the admin may ([Security](SECURITY.md) §7c) —
and the domain: the broker runs as domain `fennec` (`DDSR_DOMAIN`) and
says so when it starts, and a token of the same realm minted for
another audience is `401`, even the admin's ([Security](SECURITY.md) §3).

Every process calls the broker as a client of its own — one
confidential client per role, secret `<client>-secret`. Audiences are
optional client scopes of the same name: a process asks for
`scope=ddsr-broker` to get a token for the broker, the RSA consumer
asks for `scope=rsa-example` to get one for what the RSA example
serves, and no token carries another target's audience
([Security](SECURITY.md) §1, §7b):

| Client | Who |
| --- | --- |
| `harness` | the scripts' own curl checks |
| `payment-java` | every Java payment provider instance (A, F, G, H, J) |
| `ts-provider` | the TypeScript provider (B, E) |
| `java-client` | `client.jar`, `client-mqtt.jar` (P, B, D) |
| `harness-probe-ts` | the TypeScript probe (A, E, J) |
| `harness-lifecycle-f/-g/-h` | the lifecycle probes |
| `rsa-example` | the RSA exporting framework (I, K) — and the audience of what it serves |
| `rsa-example-consumer` | the RSA importing framework (I, K); holds the realm role `ledger-reader`, not `ledger-writer` |
| `ts-ledger` | the TypeScript ledger (T) — and the audience of what it serves |

Each service account holds the broker roles it needs and no more
([Security](SECURITY.md) §3): the providers `service-provider` and
`service-consumer` — the Java provider looks its own earlier
registration up to change it in place (scenario F), the TS provider
holds a session, the RSA exporter imports — the consumers and probes
`service-consumer`, the harness itself `service-consumer` and
`service-admin`. Right after the
broker is up, both harnesses check that a consumer may neither publish
nor read the registry, while the admin may.

The broker names a caller by `azp` — the client id — so a consumer's
session id is its client id, and a provider can only withdraw what it
published itself. The processes get their identity from the same
environment variables in both languages (`DDSR_OAUTH_TOKEN_URI`,
`DDSR_OAUTH_CLIENT_ID`, `DDSR_OAUTH_CLIENT_SECRET`, `DDSR_OAUTH_SCOPE`;
the consumer id falls back to the client id). A Java node is also told
which token supplier its REST transport binds — `DDSR_TOKENS=oauth`,
written into the target of the reference, and `DDSR_BROKER_TOKENS=none`
where it shows the broker a certificate instead; `itest/keycloak/auth.sh`
hands them out, and `provider_args` the verifier side of a node that
serves guarded contracts (`DDSR_JWT_*`, roles from `realm_access.roles`).

**Scenario K** (podman) is where roles per operation are proven: the
RSA example's `Ledger` interface says `@RolesAllowed("ledger-reader")`,
`@RolesAllowed("ledger-writer")` on `record`, `@PermitAll` on
`version`. One framework exports it over REST with the node's verifier,
another binds it with a plain `@Reference` and calls as
`rsa-example-consumer` — version and balance answer, `record` is `403`,
and a broker token is `401` at the provider. Its second part exports
the same interface over MQTT (#347): the token travels in the envelope
and `record` is `403` again. Scenarios I and R, whose exporting node has
no issuer, check that it is refused there rather than served open.

**Scenario T** (host) is its TypeScript half: `ledger-ts.ts` serves a
guarded `TsLedger` with a verifier of its own audience (`ts-ledger`).
Its version answers without a token; its balance is `401` without one,
`403` with a token whose holder lacks `ledger-reader`, `200` as
`rsa-example-consumer`; recording is `403` for that reader; and a token
minted for the broker is `401` there.

`HARNESS_AUTH=none` runs either harness open, without Keycloak — and
without podman for the host variant. Independently of that, the host
harness ends with **scenario N**: a second broker from the development
launch with no security variable at all, a provider without credentials
publishing to it, and a lookup without a token finding it. The path a
developer takes stays proven whatever the rest of the run did.

**Scenario L** (host, needs podman) proves the Model Atlas as the
broker's source of payload models (#256). The atlas is its published
file image, configured from the environment (scope `fennec`) and seeded
with the example model, which it puts on stage `release`; nothing of
the atlas is built here. An open broker runs with `DDSR_MODELS=atlas`
and `DDSR_MODELS_STRICT=true`. The Java provider registers
`PersonStore`, whose contract pins the example model, and the lookup
lists it — the gate resolved the pin at the atlas. `GET /models` hands
out the model with exactly the fingerprint fennec EMF generated, `404`
at any other fingerprint (the atlas refuses the pin with `412`), and a
model only handed in to the broker is not handed out: the atlas is the
authority, the broker's own store is not asked.

After it, **scenario M** proves the other authentication mode
([Security](SECURITY.md) §7d), again independent of Keycloak.
`itest/tls/make-certs.sh` issues a CA for the run, a server certificate
for `localhost` and client certificates for `java-client` and
`harness` — plus one of another authority that must not get in. A third
broker runs in mode `mtls`: HTTPS on 8898 demanding a client
certificate, roles mapped per CN, and a plain listener on 8899 for a
gateway's header. Checked from outside: no TLS connection without a
certificate of the CA; `java-client` reads the catalog but not the
registry (`403`), `harness` reads the registry; on the plain listener a
call without the header is `401` and the admin's certificate in the
header from `127.0.0.1` gets in. Finally the Java client runs against
it with its key store and must subscribe to the event stream and list
the catalog without a single TLS failure, and the TypeScript Payment
provider publishes to it through `tlsFetch` with its own certificate
(`ts-provider`) and no token anywhere. The TypeScript ledger of T then
serves by certificate itself (`LEDGER_AUTH=mtls`, HTTPS on 9098): no
connection without a certificate of the CA, the version and the balance
for `java-client` (`ledger-reader`), recording `403` for it and `200`
for `harness` (`ledger-writer`), and its announced flavor names the
`MutualTlsScheme`. In the secured run M goes on
with discovery by certificate and calls by token: the Java payment
provider (`payment-java`, port 9095) announces `PersonStore` over its
certificate and serves it in mode `bearer` for the Keycloak audience
`person-store`; a call without a token is `401`, the lookup names the
bearer scheme, and a client with both credentials finds the store by
certificate and calls it with a token of that audience. Last, scenario
K's Ledger runs the same way through Remote Service Admin: export
(`rsa-example`, port 9096) and import (`rsa-example-consumer`) name
their certificates in the role configuration, find each other through
the mtls broker, the import calls with a token for `rsa-example`, and
version, balance and the refused record come out as in K.

## Scenarios

| | What runs | What is asserted |
|---|---|---|
| **A** | Java provider → TS consumer | discovery; sd1 golden + broker/local fingerprint match; im1 decoration; all 8 typed property kinds round-trip; REST invocation; session visible at the broker; contract-addressed lookup (exact sd1 hits, foreign sd1 empty); **UNREGISTERING reaches the consumer measurably BEFORE the provider process exits** |
| **B** | TS provider → Java consumer | reflective REST invocation from Java; withdraw is confirmed by the broker before the TS endpoint stops; the broker no longer lists the provider afterwards. On the host the Java consumer starts first: `Payment` outlived A's provider (catalog yes, lookup none), the consumer waits, binds on arrival and drops its proxy on departure (#271) |
| **Y** | OPA and APISIX in front of the tag facade (host, secured, podman) | the policy's own Rego tests; on the secured broker with the Payment example, the gateway turns away a request without a token, the shop (`/tags/payment/terms/instant`) sees Payment and is refused instalments, the credit application the other way round, a group covers no parent, and the raw API is not routed (#282, [recipe](TAGS_OPA.md)) |
| **X** | the Payment example, tagged (host) | PayPal (Java) and card (TS, `Payment` and `InstallmentPlan` from one implementation) bring their tags into a seeded tree; `find` over the hierarchy, card carried by itself and by a rule, the facade per tag (no instalments under `payment/terms/instant`), an instalment plan offered and accepted (#281) |
| **V** | TS contract-first probe (host) | a contract alone (#271): added with no implementation, lookup answers none, a waiting listener hears `REGISTERED` once the probe serves it, the call succeeds, removal is refused while implemented (code 200), after the withdraw the contract stays, `UNREGISTERING` is heard and a call fails as `DdsrServiceUnavailableError`, then the contract is removed |
| **LT** | TS runtime calls what it serves (host) | #341: the probe offers `PaymentLocal` through a TSM registry (`serveLocally`), publishes it and finds it with its `fennec.local` key; `charge` runs in-process, traced as `LOCAL` in a calling and a serving span sharing one context, and the HTTP endpoint the implementation announces sees no request; once the endpoint leaves the registry, the same locator calls over REST |
| **C** | TS MQTT wire probe | a broker-shaped event document is delivered and decoded over a real Mosquitto TCP connection |
| **D** | Java broker sink + Java client source over Mosquitto | lifecycle events (REGISTERED + UNREGISTERING) delivered over real MQTT/TCP; ordering control pins the events onto the MQTT path (the last stream (re)open before the events is the MQTT subscription — the SDK hands the stream over when a higher-ranked transport appears). Since #138 the registry speaks MQTT 5 to Mosquitto here and for the rest of the run, while every subscriber speaks 3.1.1 or is TypeScript; in the RSA-over-MQTT scenario (I, see `itest/README.md`) the exporting node serves over MQTT 5 and the importing node calls over 3.1.1 |
| **P** | Java provider → Java consumer, protobuf body | a modelled argument and a modelled result travel in the encoding the contract declares (#100): `PersonStore` says `consumes`/`produces` = `application/x-protobuf`, and neither side mentions an encoding in code. **Java on both ends on purpose** — the TypeScript track has no protobuf-to-EMF binding, so this contract is one a TS consumer cannot read |
| **J** | Java provider serves `BindingProbe` over MQTT from a factory configuration; TS probe invokes it | the provider side needed no code at all: an ordinary OSGi service, a model document and a configuration (#25). The probe's client speaks MQTT for this scenario, because a lookup is filtered by the flavors a consumer states — an MQTT-only implementation is invisible to a REST-only consumer, and rightly so |
| **P** | Java provider serves `GuardedProbe` over MQTT from a factory configuration with an issuer; two TS probes call `echo` with a token in the envelope | who calls, over messaging (#345): the configuration's issuer makes the flavor name a bearer scheme, the TS plugin puts a token for its audience into the call as the extension `bearertoken`, and the Java dispatcher verifies it and asks `CallGuard` about the operation. `guarded-probe-ts` holds `probe-caller` and is served; `harness-probe-ts` does not and gets 403 naming the role, the provider logs the refusal and never asks the service. Secured runs only |
| **Q** | the same call as J over a second mosquitto that demands a certificate of the run's CA, takes the CN as the user and holds the topics to an ACL | mutual TLS over MQTT ([Security](SECURITY.md) §7d): no connection without a certificate, the Java provider and the TypeScript probe connect with theirs, the probe answers under its CN, and a third certificate that subscribes to every reply receives none — the separate request and reply trees of #98 make the ACL writable |
| **RN** | one framework with two RSA nodes: "office" over REST from the start, "devices" over MQTT, written when its client certificate appears and deleted when it goes; the messaging broker lets nobody in without a certificate | several nodes in one framework ([Remote Service Admin](RSA.md#several-nodes-in-one-framework), #397): nothing of the second node exists before its certificate, it calls once it has it, and the first node calls on throughout, its client started once |
| **E** | TS provider announces `MessagingFlavor` beside `RestFlavor`; probe invokes over MQTT | the DoD's "same interface, different transports": `getBalance` is invoked over the announced MQTT flavor, broker address taken from `MessagingFlavor.brokers`, request/response via the frozen envelope ([WIRE_FORMAT.md](WIRE_FORMAT.md)) |
| **O** | one framework exports the Greeter over REST and MQTT at once; one node imports it over REST, another hears the registry over REST and imports over MQTT | n flavors per direction (#349): `export.flavors` gives each type its distribution and an admin of its own, so one service is two endpoints; `import.flavors` is what a node's client asks the broker for and has invokers for, independent of what it exports or hears over. The second importing node's MQTT admin binds no distribution — the case of a node that speaks REST and calls a service offered over MQTT |
| **R** | one framework exports a plain OSGi service over AMQP 0-9-1, another binds it with `@Reference`, over a RabbitMQ container | the third transport (#138) on the same two SPIs: the call is published to the topic exchange under a routing key, the answer comes back on the protocol's own reply-to into a queue only the caller reads. The importing node hears the registry's events over AMQP as well and is started before the service exists, so it imports on the `REGISTERED` event; the exporting node announces over REST. The guarded `Ledger` is refused, as over MQTT. The example's `Ticker` returns a `PushStream` (`delivery=STREAM`) in a Gecko duplex session: its values and the end of the stream arrive in the importing framework and, iterated as an `AsyncIterable`, in a TypeScript consumer; `Ticker.forever` is left by both after three numbers and must stop at the provider, twice — here and in scenario I over MQTT. `Ticker.beats` is a broadcast every listener shares (#252, `DISCARD_OLDEST`): a Java listener hears fifty beats in a row, and of two TypeScript listeners the fast one every beat while the slow one skips to the latest — here and in scenario I |
| **S** | scenario R again, with the exporting node configured to encode calls as `application/json` | the payload is whatever `Resource.save` writes for the content type the flavor names — here emf.codec's JSON — and the consumer picks the same resource by reading the flavor. An answer means both ends had the factory: a node without one refuses the document instead of falling back to XMI |
| **U** | Java provider serves `BindingProbe` over AMQP from a factory configuration; TS probe invokes it over RabbitMQ | scenario J on the other protocol (#138): the same generic distribution, another model document and an `amqp://` broker — nothing written for AMQP on the provider side. The caller is the TypeScript plugin built for AMQP: a routing key instead of a topic, an exclusive queue instead of a subscription, the answer on a key of its own. The first wire proof of AMQP in the TypeScript track |

The MQTT transports ship dormant (`configurationPolicy = REQUIRE`) in
every launch. Scenario D wakes the broker's the way a deployment does —
the shipped `ddsr/broker` image with `DDSR_MQTT_URL` set — so the
documented environment surface is under test here and not only in a
`docker run` example. The client has no such surface and keeps its
`-mqtt` launch variant with the harness-only configuration bundle
`org.eclipse.fennec.services.itest.mqtt.config`.

**F — same identity restarts on a new port.** A second instance of the
Java provider with the same `(name, version)` starts on port 9092 while the
TS probe holds a tracked locator and a lease. Since #55 this is a modify in
place: the probe expects `MODIFIED` under the same reference id, its locator
takes the new endpoint from the event, the next call reaches the new port
and the lease is unchanged — no `UNREGISTERING`, no rebind.

**G — `DEPRECATE_AND_DRAIN`.** Version 2.0.0 publishes with
`replaces=1.0.0` while the probe holds a lease on 1.0.0. The probe expects
`UPGRADE_AVAILABLE`, lookups that return only the successor, a predecessor
that keeps answering, and — after `DELETE /consumers/{id}` — the policy
sweep retiring it (`UNREGISTERING/REPLACED` + `RETIRED`) and the locator
rebinding to the successor.

**CO — conditions (#388).** Asserted with `curl` first, on the secured
broker: a consumer reads the states (200), defines neither for everybody
(403) nor for a session it does not have (409). Then on an open broker of
its own: two Java components and a TypeScript program wait for a condition
of their own and for one with OCL an administrator defined. The provider
comes (both start), the broker restarts (nothing stops, TypeScript hears
`unknown` and then the state again), the provider goes (both stop), the
clients close (their conditions are gone, the administrator's is not).

**H — provider liveness (#52).** The Java provider heartbeats every 2 s
(`DDSR_PROVIDER_HEARTBEAT_SECONDS=2`) and is then killed with SIGKILL: no
withdraw, no shutdown hook. The broker has to notice the silence (two
missed heartbeats, then its liveness sweep) and retire the registration
with `PROVIDER_LOST`. The probe expects `UNREGISTERING/PROVIDER_LOST` +
`RETIRED/PROVIDER_LOST` for the held reference, a lookup that no longer
lists the dead endpoint, a locator in `REBIND` whose invoke fails (no
successor) and a released lease; the harness asserts the event reached
the consumer within 30 s of the kill and prints the latency.

The provider instances are configured through the environment
(`PAYMENTS_HTTP_PORT`, `PAYMENTS_PUBLIC_URL`, `PAYMENTS_IMPL_VERSION`,
`PAYMENTS_UPDATE_POLICY`, `PAYMENTS_REPLACES_VERSION`, `DDSR_BROKER_URL`,
`DDSR_PROVIDER_HEARTBEAT_SECONDS`, `DDSR_SESSION_INTERVAL_SECONDS`) via
ConfigAdmin interpolation in `configs/config.json`. The example provider
keeps its consumer session interval at 0, so it never acquires a lease on
its own service — otherwise the self-lease would stall scenario G's drain.

## CI

`.github/workflows/harness.yml` runs for every pull request, after a merge to `snapshot` and before a release. A push to another branch only gets the build; open a draft pull request to have the harness earlier:
two gate jobs (full Java build, npm build + TS unit tests) must pass
first, then the host and the podman harness run at the same time, each
as a job on its own runner. A red gate
never wastes harness minutes; a green harness is the merge signal that
cross-language behavior still holds.

## Load test

How fast calls are is a separate question, answered by hand and never by a
workflow: `./gradlew :org.eclipse.fennec.services.examples.rsa.load:loadTest`
measures calls between two Java nodes over Remote Service Admin. What it
calls and how to read the numbers is in the
[README of the bundle](../org.eclipse.fennec.services.examples.rsa.load/README.md).

## Reading a failure

Every scenario prints its assertion inline (`✓`/`✗` per probe check,
`SCENARIO X FAILED: <reason>` with the offending log dumped). The
timeout path additionally sends the JVM a thread-dump signal before
capturing the container log — a hung launch shows its stacks in
`itest/work-podman/<container>.timeout.log`. That holds for a wait on a
log line and for the wait on the broker's URL alike.

Whatever the reason, a podman run that fails keeps the log of **every**
container it started as `itest/work-podman/<container>.failed.log`
before it removes them. In CI both kinds are in the `harness-logs-podman`
artifact of the run.
