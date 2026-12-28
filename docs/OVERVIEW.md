# Overview

Everything here is written for someone who wants to *use* Fennec
Services: publish a service, find one, run a broker, export an ordinary
OSGi service to another framework.

Some of the documents beside this one are written for the people
building it. They are linked where they go deeper. Where a page and one
of those disagree about the wire, the older document is the one to
trust.

Every page says what is true **today**. Where something is planned but
not built, the page says so and names the issue.

## Which page

| You want to | Read |
| --- | --- |
| get a broker and a provider running | [Getting started](GETTING_STARTED.md) |
| **find out how to do something**, with what to configure and what to look out for | [Use cases](USE_CASES.md) |
| set up tokens, certificates and roles | [Securing a setup](SECURITY_SETUP.md) |
| find out why something does not work | [Troubleshooting](TROUBLESHOOTING.md) |
| know what a refusal or a code means | [Contract rules](CONTRACT_RULES.md) |
| run a broker as a container | [Deployment](DEPLOYMENT.md) |
| use Fennec Services from another bnd workspace | [bnd libraries](BND_LIBRARIES.md) |
| look up a setting and its default | [Settings](SETTINGS.md) |
| understand who talks to whom | this page |
| know what a consumer is told, and when | [Eventing](EVENTING.md) |
| know why a provider was refused, or ignored | [Fingerprints](FINGERPRINTS.md) |
| change the model, or generate from it | [Code generation](CODE_GENERATION.md) |
| configure REST or MQTT for your deployment | [Transports](TRANSPORTS.md) |
| export an OSGi service to another framework | [Remote Service Admin](RSA.md) |
| write a Java provider or consumer by hand | [Client framework](CLIENT_FRAMEWORK_GUIDE.md) |
| know why a Java client does not start, or what it waits for | [How the Java client is wired](CLIENT_COMPONENTS.md) |
| watch what a broker or a client holds | [Runtime services](RUNTIME.md) |
| trace a call across consumer, broker and provider | [Telemetry](TELEMETRY.md) |
| know how security is built, and why | [Security](SECURITY.md) |
| put services into categories and find them by them | [Tags: use cases](TAGS_USE_CASES.md), [Tags](TAGS.md) |
| decide who sees which tag, with OPA and a gateway | [Who sees which tag](TAGS_OPA.md) |
| start something once the services it needs are there | [Conditions: use cases](CONDITIONS_USE_CASES.md), [Conditions](CONDITIONS.md) |
| see all of it in Grafana | [the demo](../demo/observability/README.md) |


## Three parties and one thing the broker does not do

A **provider** has something to offer. It publishes a contract it
serves, together with an address for it.

A **broker** holds two lists: the catalogue of contracts it knows, and
the registrations of who currently serves them. It answers "who serves
this contract", it tells subscribers when that answer changes, and it
notices when a provider stops answering.

A **consumer** asks the broker who serves a contract, gets an address,
and calls the provider directly.

That last part is the load-bearing one: **the broker is never in the
call path.** It hands out an address and steps aside. A broker that is
down costs you discovery, not the calls already in flight.

```
provider ──publish──▶ broker ◀──look up── consumer
                        │                     │
                        └──── events ─────────┘
                                              │
provider ◀════════ the actual call ═══════════┘
```

## The model is the contract

The thing that travels between the three is an
[EMF](https://eclipse.dev/emf/) model, not a document format that
happens to describe one. One `services.ecore` is generated into Java
and into TypeScript, so both sides mean the same thing by a `ServiceInterface`,
a `ServiceOperation` and a `Parameter`.

Two consequences run through everything else:

- **A contract can be hashed.** Both sides compute the same fingerprint
  over the same model, which is how a consumer can refuse a provider
  whose contract drifted. See [Fingerprints](FINGERPRINTS.md).
- **A call can be made without generated code.** An invoker reads the
  parameter names from the model rather than from Java reflection, so
  it does not depend on the `-parameters` compile flag, and a generic
  REST distribution can serve a contract nobody wrote a class for.

## What a contract looks like

Three model types carry the weight:

- **`ServiceInterface`** — the contract. A name, a version, and its
  operations with their parameters. This is what goes into the
  catalogue and what gets fingerprinted.
- **`ServiceImplementation`** — somebody's claim to serve one or more
  contracts. It carries the **flavors**.
- **A flavor** — how to reach it. `RestFlavor` has a host, a base path
  and one operation flavor per operation, with its own path and HTTP
  method. `MessagingFlavor` names brokers and topics instead. The contract
  says *what*, the flavor says *where and how*.

A provider publishes an implementation; the broker mints a
`ServiceReference` for it and hands that to consumers.

## Discovery, acquisition, invocation

Three stages, and only the first is mandatory.

1. **Discovery** — `GET /references?interface=…`, optionally with a
   fingerprint and an LDAP filter. Plus events, so the answer stays
   current without polling.
2. **Acquisition** — a consumer may take a *lease* on the references it
   is using, by PUTting a session. This is what lets a graceful
   handover wait for the last consumer to let go. It is an idempotent
   full replace: the list you send is the complete truth.
3. **Invocation** — peer to peer, over the flavor.

Details in [Discovery, Acquisition, Invocation](ACQUISITION.md).

## The one lifecycle guarantee worth memorising

**A consumer is told before the endpoint disappears.** A provider
shutting down blocks on the broker's acknowledgement before it stops
serving:

```
provider: SIGTERM
  provider ──▶ broker   withdraw
               broker   retire the registration, release leases
               broker ──▶ consumers   UNREGISTERING
               broker   save the snapshot
               broker ──▶ provider    OK
provider: only now, stop the endpoint
```

This is called FR-P3 in the issues and the harness. The cost is that a
shutdown is not instant. The benefit is that a consumer never discovers
the withdrawal by getting a connection refused.

A provider that dies without saying so is a different case, handled by
heartbeats — see [Eventing](EVENTING.md).

## Bundles

Java, grouped by what they are for. `src-gen` folders are generated;
never edit them by hand.

**The model**
- `…services.model` — generated from `model/services.ecore`
- `…services.api` — what everything else agrees on: the interfaces of the
  broker, codes, the fingerprints sd1 and im1, and deriving a contract
  from a Java interface
- `org.eclipse.fennec.tags.model` — the tag overlay's model (#273),
  free of any services type
- `org.eclipse.fennec.conditions.model` — conditions over services and
  their state (#388), free of any services type as well

**Conditions** — see [Conditions](CONDITIONS.md)
- `org.eclipse.fennec.conditions.service` — the condition service as a
  library: definitions, evaluation, hold time, and the `ServiceSource`,
  `Expressions` and `ConditionStore` seams
- `org.eclipse.fennec.conditions.ddsr` — the `Conditions` contract beside
  the broker, the registry as source, OCL over it, conditions of a
  consumer's session
- `org.eclipse.fennec.conditions.client` — a condition as an OSGi
  `Condition`, by configuration; `RemoteConditions` in code. TypeScript:
  `@ddsr/conditions`

**Tags** — see [Tags](TAGS.md)
- `org.eclipse.fennec.tags.service` — the tag service as a library:
  tree, assignments, queries, the `TagSubjects` and `TagStore` seams,
  an XMI store (#274)
- `org.eclipse.fennec.tags.ddsr` — the `Tags` contract beside the
  broker, and the registry's contracts and implementations as targets
  (#275)

**The broker**
- `…broker.core` — the registry itself. `DdsrBroker` is the façade over
  nine components, one concern each (#110).
- `…broker.rest` — JAX-RS endpoints and the SSE stream
- `…broker.mqtt` — publishes the same events to an MQTT or AMQP broker
- `…models.atlas`, `…models.atlas.local` — payload models from a Model Atlas

**Talking to it**
- `…client.java` — the SDK, transport-agnostic
- `…client.rest`, `…client.messaging` — the transports: REST, and everything that travels over a messaging broker (MQTT, AMQP)
- `…xmi.codec` — the wire codec; `…xmi.codec.jakartars` and
  `….whiteboard` bring it to Jakarta REST
- `…cloudevents` — the envelope of events and calls over messaging
- `…flavor.messaging`, `…messaging` — how channels are named, and the
  connection to a messaging broker

**Serving**
- `…flavor.rest` — the REST placement rules, shared by consumer,
  dispatcher and template. No JAX-RS in it.
- `…provider.rest` — serves a contract straight from its model, with no
  generated code (#84)
- `…provider.messaging` — the same over MQTT and AMQP
- `…m2t` — templates that generate interfaces, resources and publishers

**Security** — see [Securing a setup](SECURITY_SETUP.md)
- `…security.jwt` — checks tokens, on any transport
- `…security.rest` — the same for Jakarta REST, and roles
- `…security.mtls` — client certificates
- `…security.oauth` — gets the tokens a node shows

**Remote Service Admin** — see [Remote Service Admin](RSA.md)
- `…rsa`, `…rsa.topology`, `…rsa.config` — the admin, what is exported and
  imported, and the two roles a node is configured with
- `…rsa.distribution.rest`, `…rsa.distribution.messaging` — serving
- `…rsa.discovery.rest`, `…rsa.discovery.mqtt`, `…rsa.discovery.local` —
  hearing what is there

**Watching**
- `…runtime` — what a broker or a client holds
- `…telemetry` — OpenTelemetry behind the `CallTracer` seam and the
  runtime services (#126); out of the build for now

**For other workspaces** — see [bnd libraries](BND_LIBRARIES.md)
- `…bnd.library.workspace`, `…bnd.library.project`

**Examples and tests**
- `…examples.payment`, `…examples.model`, `…examples.rsa*`
- `…rsa.tck` — the OSGi RSA TCK as a launch

TypeScript lives in `ddsr-ts-client/`, a pnpm workspace. It keeps its
original `@ddsr/*` naming until the namespace rename (#4); the *content*
of its ecore is synced from the Java one.

## Where the truth is

The cross-language harness is the anchor. `itest/run-harness.sh` and
`itest/run-harness-podman.sh` run a real broker, a real provider and a
real consumer in both languages and assert the lifecycle guarantees end
to end. When a document and the harness disagree, the harness is right.

## Read next

- [Use cases](USE_CASES.md) — what you can do with it, one by one
- [Getting started](GETTING_STARTED.md) — a broker and a
  provider running, from a fresh checkout
- [Eventing](EVENTING.md) — what a consumer is told, and when
- [Runtime services](RUNTIME.md) — what a node holds, and how to be
  told when that changes
- [Telemetry](TELEMETRY.md) — one trace across the three parties
- [Security](SECURITY.md) — requirement, scheme and principal in the
  model; the validation gate; the enforcement design
- [ARCHITECTURE.md](ARCHITECTURE.md) — the internal view, with the
  decision record
