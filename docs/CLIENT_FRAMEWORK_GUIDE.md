# DDSR Client Framework — Developer Guide

**Audience:** Java + TypeScript implementers (you, the colleague, and Claude assisting). This document is *operational*, not narrative — it tells you exactly which modules to create, which endpoints to hit, which class names to use, and how to verify each step against the running broker.

**Status:** drafted on 2026-05-27 against broker version `1.0.0.202605271720-SNAPSHOT`. Update the version stamp whenever the broker's wire format changes.

**Implementation progress (end of 2026-05-27):**
- Java SDK skeleton complete: `org.eclipse.fennec.services.client.java` compiles green, all interfaces and impls from §5 are in place. See module layout below.
- Code-level deviations from §5 sketch (intentional):
  - Java HTTP client built on `java.net.http.HttpClient` (no third-party dependency).
  - Publish payload is *multi-root XMI*: `ServiceProvider` (with one containment `ServiceImplementation`) as the first root, plus stub copies of the referenced `ServiceInterface`s (name + version only) as sibling roots. This lets the broker resolve `serviceInterfaces` cross-refs by name inside the wire document.
  - `ProviderImpl.publish` does a *follow-up lookup* to discover the broker-assigned reference id (the broker's publish response is a Diagnostic without an id today — see §10 TODO).
  - `ServiceLocator.urlFor(...)` falls back to the broker origin when `RestFlavor.host` is null/empty — works for the self-published broker API and for co-hosted demo providers.
- **Open before smoke-test runs:** see §10 → "Broker must accept multi-root XMI on POST /implementations".

**Cross-refs:** `docs/REQUIREMENTS.md` for the *what*, `org.eclipse.fennec.services.broker.core/...` for the in-tree reference impl, `org.eclipse.fennec.services.model/model/ddsr-model-spec.md` for the model.

---

## 0. TL;DR — What we build tomorrow

Two **client frameworks** that talk to the existing in-tree broker (`org.eclipse.fennec.services.broker.rest`, currently running on Eclipse `localhost:8887/ddsr/rest`):

- `org.eclipse.fennec.services.client.java` — Java client SDK with provider-side and consumer-side facades.
- `ts/ddsr-client` (separate repo / npm package, owned by the colleague) — TypeScript equivalent with **identical observable behavior**.

Both frameworks consume the broker's *self-published* API (`BrokerCatalog` + `BrokerImplementations` + `BrokerLookup`). The broker is the only HTTP component; the client frameworks are libraries embedded in user code.

End-of-day goal: a Java provider publishes `Payment`, a Java consumer looks it up, both via the new SDK — no curl, no hand-XMI. TypeScript track follows identical patterns.

---

## 1. Architecture — Three layers per language

Locked by `REQUIREMENTS.md NFR-Three-Layer-Architecture`:

| Layer | Java | TypeScript |
|---|---|---|
| **EMF / POJOs** (generated from `ddsr.ecore`) | EMF (already generated under `org.eclipse.fennec.services.model/src/`) | `ecore.ts` (own project) generates POJOs from same `ddsr.ecore` |
| **Native lifecycle / DI** | OSGi DS (this prototype) — `@Component`, `@Reference`, `@Activate` | Daanse TSM — module loading + DI |
| **DDSR-own** (registry, lookup, events, broker bridge) | hand-written; this guide's primary subject | hand-written; **identical observable behavior** to the Java code |

The DDSR-own layer is what we build tomorrow. The two lower layers already exist.

---

## 2. Repository layout

In `org.eclipse.fennec.services.client.java` (Java) — to be created tomorrow:

```
org.eclipse.fennec.services.client.java/
├── bnd.bnd
├── src/
│   └── org/eclipse/fennec/services/client/
│       ├── DdsrClient.java          — facade / entry point
│       ├── DdsrProvider.java        — provider-side API
│       ├── DdsrConsumer.java        — consumer-side API
│       ├── ServiceListener.java     — re-export of model interface, for ergonomics
│       └── internal/
│           ├── BrokerHttpClient.java   — thin HTTP+XMI wrapper around broker REST
│           ├── ProviderImpl.java       — DdsrProvider implementation
│           ├── ConsumerImpl.java       — DdsrConsumer implementation
│           └── DdsrClientComponent.java — DS adapter
```

In `org.eclipse.fennec.services.client.java.example` (or merged into example.model):

- A `PaymentProvider` DS-component that uses `DdsrProvider` to publish a Payment implementation.
- A `PaymentConsumer` DS-component that uses `DdsrConsumer` to look one up and invoke it.

TypeScript track lives in its own repo; mirror the package shape:
- `packages/ddsr-client/src/{DdsrClient,DdsrProvider,DdsrConsumer,...}`
- `packages/ddsr-client-example/src/{paymentProvider,paymentConsumer}`

---

## 3. Wire format & transport

**Transport:** HTTP/1.1 against the broker base path `http://<host>:8887/ddsr/rest`. SSE for events arrives in Increment 3 — for the first iteration we focus on the synchronous request/response path.

**Body format:** XMI (UTF-8, `application/xml` Content-Type). All payloads are model elements (`ServiceInterface`, `ServiceProvider` with contained `ServiceImplementation`, `ServiceReference`, `Diagnostic`). XMI is the **prototype-only** format (NFR-Persistability); JSON is deferred.

**Round-trip rule:** any EObject the client receives MUST be safe to mutate — the broker returns deep copies via `EcoreUtil.copy`. Any EObject the client sends MUST be fresh — never re-send an object that's already in the client's local registry, because EMF containment is exclusive and serializing it again would steal it. (We hit this bug in the broker once already, see commit history.)

**Headers:**
- `Content-Type: application/xml` on POST/PUT/DELETE-with-body
- `Accept: application/xml`
- `X-DDSR-Requestor: <symbolic name>` (catalog mutations only, for audit)

---

## 4. Broker API — cheat sheet

The broker is *self-published* via the `BrokerCatalog`, `BrokerImplementations`, `BrokerLookup` interfaces. A consumer can fetch the live definition any time with:

```
GET /ddsr/rest/references?interface=BrokerCatalog&flavors=REST
```

For the manual build the table below is the source of truth. **If the broker's self-published definition disagrees with this table, the broker wins** — update the table.

### 4.1 Catalog (governance officer scope — typically operator, not provider/consumer code)

| Method | Path | Request body | Response body | Status codes |
|---|---|---|---|---|
| GET | `/catalog` | — | `RemoteServiceRegistry` snapshot | 200 |
| POST | `/catalog` | `<services:ServiceInterface>` | `Diagnostic` | 200 ok / 409 already exists |
| PUT | `/catalog/{name}/deprecate` | optional `<services:ServiceInterface deprecationReason="..."/>` | `Diagnostic` | 200 / 404 not found |
| DELETE | `/catalog/{name}` | — | `Diagnostic` | 200 / 404 / 409 (live impls) |

### 4.2 Implementations (provider scope)

| Method | Path | Request body | Response body | Status codes |
|---|---|---|---|---|
| POST | `/implementations?heartbeatIntervalSeconds=N` (optional) | `<services:ServiceProvider>` containing **exactly one** `<implementations>` child | `Diagnostic` | 200 / 200+WARNING (deprecated iface) / 403 (ownership) / 422 (iface not in catalog) |
| DELETE | `/implementations` | same shape: provider with the impl to withdraw | `Diagnostic` | 200 / 403 / 404 |
| PUT | `/references/{referenceId}/heartbeat?intervalSeconds=N` | none | `Diagnostic` | 200 / 404 (broker lost the registration → publish again) / 400 (bad interval) — provider liveness (#52), sent by the SDKs on a timer |

The single-impl-per-request shape is deliberate: it matches the model's containment ownership ("the provider owns the impl") and avoids ambiguity. To publish N impls, send N requests.

### 4.3 Lookup (consumer scope)

| Method | Path | Query params | Response body | Status |
|---|---|---|---|---|
| GET | `/references` | `interface=NAME` (required), `filter=LDAP` (opt, no-op for now), `flavors=REST,MQTT` (opt), `consumerId=ID` (opt) | Multi-root XMI: `LocalServiceRegistry` envelope (references + providers with impls + flavors as containment) **plus** referenced `ServiceInterface` objects as siblings | 200 / 400 (no interface) |

The multi-root response is intentional — gives the client everything for invocation in one call. Parse the document with EMF's `XMLResource.load(...)`: the resource's `getContents()` will have one envelope plus N interface roots.

### 4.4 Registry snapshot (admin)

| Method | Path | Response |
|---|---|---|
| GET | `/registry` | Complete `RemoteServiceRegistry` XMI |

### 4.5 Diagnostic interpretation

Every mutation returns a `Diagnostic`. Read `severity` first:

- `OK` / `INFO` → success
- `WARNING` → success but watch the message and `code` (e.g. `code=300 INTERFACE_DEPRECATED`)
- `ERROR` / `CANCEL` → action did not happen

`code` constants (mirrors `org.eclipse.fennec.services.broker.core.DdsrDiagnostics`):

| Code | Meaning | Typical HTTP |
|---|---|---|
| 0 | OK | 200 |
| 100 | NETWORK_PARTITION | 503 |
| 200 | CATALOG_HAS_LIVE_IMPLS | 409 |
| 201 | CATALOG_ENTRY_NOT_FOUND | 404 |
| 202 | CATALOG_ENTRY_ALREADY_EXISTS | 409 |
| 210 | IMPL_INTERFACE_NOT_IN_CATALOG | 422 |
| 211 | IMPL_OWNERSHIP_VIOLATION | 403 |
| 212 | IMPL_NOT_PUBLISHED | 404 |
| 300 | INTERFACE_DEPRECATED | 200+WARNING |
| 500 | PERSISTENCE_FAILED | 503 |

The client SDK should expose these as a `DdsrDiagnostics`/`DdsrDiagnosticCode` enum so consumers can branch on the code without parsing the integer.

---

## 5. SDK shape (Java track)

### 5.1 `DdsrClient` — facade

```java
public interface DdsrClient {
    /** Provider-side API (publish / withdraw). */
    DdsrProvider provider();

    /** Consumer-side API (lookup / listen). */
    DdsrConsumer consumer();

    /** The broker base URL this client talks to. */
    URI brokerUrl();

    void close();
}
```

Construction in OSGi: a DS component `DdsrClientComponent` reads `broker.url` from config (default `http://localhost:8887/ddsr/rest`) and registers `DdsrClient` as a service. The component requires a configuration (PID `org.eclipse.fennec.services.client`) and is activated only once there is an invoker for every flavor it says it speaks — `supported.flavors` and `invokers.target` name them, see [TRANSPORTS.md](TRANSPORTS.md). Outside OSGi: `DdsrClients.connect(URI brokerUrl)` factory.

### 5.2 `DdsrProvider`

```java
public interface DdsrProvider {

    /**
     * Publish an implementation of a known catalog ServiceInterface.
     * Returns a Registration handle the caller MUST keep — calling
     * withdraw() on it removes the implementation.
     */
    Registration publish(ServiceProvider self, ServiceImplementation implementation);

    /** Look up a previously returned Registration by its reference id. */
    Registration registrationOf(String referenceId);
}

public interface Registration {
    ServiceReference reference();
    ServiceImplementation implementation();
    /** Removes the impl from the broker. Idempotent. */
    Diagnostic withdraw();
}
```

Internally `publish(...)` does:
1. Wrap provider+impl into an XMI POST to `/implementations`.
2. Parse `Diagnostic` response. On WARNING surface the message but proceed.
3. On OK: do a follow-up `GET /references?interface=...&flavors=...` to retrieve the assigned reference id (or, better, the broker returns the reference id in the diagnostic message — TODO for Increment 3).

**Provider liveness (#52).** Every live `Registration` is heartbeated on a
timer (`provider_heartbeat_seconds`, PID `org.eclipse.fennec.services.client`,
default 30; TS: `providerHeartbeatSeconds`). The interval goes with the
publish, so the broker counts from there. It retires a
registration after two missed heartbeats with `PROVIDER_LOST`, so a
provider that dies without its shutdown hook disappears from lookups
within roughly `2 × interval` plus the broker's sweep. A registration the
broker no longer knows (404 on the heartbeat: broker restart, cold cache,
earlier silence) is published again through the normal publish protocol
and the application's `Registration` handle follows the fresh reference —
keep the handle, do not re-publish yourself. A registration the broker still
holds is reused, and reported with a heartbeat at once. If the broker lost
the contract as well, it is entered in the catalog again first. A `withdraw()` is final:
when the broker cannot take it, the handle gets no more heartbeats and is never
published again, and the withdraw is sent again in every interval. `0` disables heartbeats; the
broker then never retires that provider for silence.

#### Typed operations — EMF values and lists (#41)

A `ServiceOperation` states its data contract through `Parameter` slots,
and its result is a `Parameter` of its own (`returnValue`, unset = void).
For an EMF data service the type is the metamodel type itself:

```java
// list(offset?, limit?): DataSet[]
ServiceOperation list = ServicesFactory.eINSTANCE.createServiceOperation();
list.setName("list");
list.getParameters().add(optionalInt("offset", 0));
list.getParameters().add(optionalInt("limit", 1));

Parameter result = ServicesFactory.eINSTANCE.createParameter();
result.setName("result");                       // convention; never hashed
result.setEType(AtlasPackage.Literals.DATA_SET); // the EClass served
result.setUpperBound(-1);                        // a finite list of them
list.setReturnValue(result);
```

Four things to know:

- **`eType` travels as a cross-document href** (`<nsURI>#//<Name>`).
  Neither the broker nor a consumer needs your metamodel on its classpath
  to hold, hash or forward the contract — it reads the URI. Use `type`
  (the language-neutral string) for everything non-EMF; at least one of
  the two must be set.
- **Your payload models go to the broker with the contract (#256).**
  A contract pins every package its slots are typed with in
  `ServiceInterface.models`, by nsURI and `fp1`, and the pins are part
  of sd1. **Pin it when you make it (#359):** every `EPackage` service
  carries its `fp1` as `emf.fingerprint` (generated packages from
  `EPackageConfigurator.FINGERPRINT`, dynamic ones from emf.osgi), and
  `ContractPins.pin(contract, ContractPins.registered(bundleContext))`
  writes the missing pins from there. The RSA path does this for every
  contract it derives. A pinned contract has one address
  (`ContractAddressing.fingerprint`): before it is published, after it,
  and as a copy. Before the contract is registered, the client hands
  every package in (`PUT /models`); the broker computes the same `fp1`
  (the document names another package by its full nsURI, never relative
  to its own, #374 - the broker reads it under another URI, and fp1
  keys a reference it cannot resolve by that reference's URI), and a pin that differs from it stops the contract with an error
  `Diagnostic` - it describes a model version the broker does not get.
  A package the contract does not pin at all (a hand-written document)
  is pinned there with the broker's fingerprint, on the object you pass
  to `addCatalogEntry`; such a contract's address is that object's,
  taken after the call. A different version of a payload model moves
  the contract's sd1, and a consumer without your model fetches it from
  the broker.
- **`upperBound = -1` is what separates `list` from `get`.** Both reach
  the sd1 fingerprint, so changing a result from one instance to a list
  is a contract change and shows up as one.
- **Single-valued optionality stays on `optional`.** `lowerBound` is
  there for multi-valued slots ("at least two elements"); for a single
  value set `optional` and, if you write `lowerBound` at all, write the
  `0` that matches it.

### 5.3 `DdsrConsumer`

```java
public interface DdsrConsumer {

    /**
     * Look up one or more references for an interface. The capability
     * is constructed from the client's installed flavor plugins (REST,
     * MQTT once available).
     */
    List<ServiceLocator> find(String interfaceName, String filter);

    /** The first of find(), or empty. */
    Optional<ServiceLocator> findFirst(String interfaceName, String filter);

    /** Lifecycle events (REGISTERED / MODIFIED / UNREGISTERING / …) for one interface. */
    AutoCloseable addServiceListener(String interfaceName, String filter, DdsrServiceListener listener);
}

/**
 * Pair of reference + the implementation/flavor details needed to invoke.
 * Built from the broker's multi-root lookup response.
 */
public interface ServiceLocator {
    ServiceReference reference();
    ServiceImplementation implementation();
    /** First RestFlavor in implementation.flavors, or null. */
    RestFlavor restFlavor();
    /** Convenience: full URL for a named operation — empty if it is templated. */
    Optional<URI> urlFor(String operationName);
    /** The same endpoint as text, path template included. */
    Optional<String> endpointFor(String operationName);
}
```

A `PATH` binding puts an argument into the path, so such an operation's
endpoint reads `…/charge/{amount}` and is not a URL until a call closes
the template — `java.net.URI` rejects the braces outright. Build requests
from `endpointFor`; treat `urlFor` as "is this a fixed address?".

**A contract with no implementation (#271).** `find` answers an empty
list, never an error, and `findFirst` an empty `Optional` — whether the
contract is in the catalog or not; the lookup does not consult the
catalog. With no locator there is no proxy: to wait for an
implementation, register a listener and act on `REGISTERED`
(`PaymentProxyRegistrar` in `examples.persons` does). When the stream
comes (back) up, the SDK reads every listened-to interface again and
delivers what the listeners missed — `REGISTERED` for a new reference,
`UNREGISTERING` with reason `RESYNCED` for one that is gone
([Eventing](EVENTING.md)). Without an event transport, listeners are
accepted and hear nothing.

**Locators follow their service (#57, #59).** Every `ServiceLocator` from
`find()` is a `TrackedServiceLocator`: it is bound to one registration and
watches the event stream for it. `MODIFIED` refreshes reference and
implementation in place (same reference id). `UNREGISTERING/COLDIFIED`
marks it *stale* — the next use re-looks-up, which rehydrates the entry
under a fresh id. Any other `UNREGISTERING` and `RETIRED` mark it *rebind*
— the next use binds to another registration of the same interface and
filter (after `REPLACED` typically the successor announced right after).
`UPGRADE_AVAILABLE` rebinds only when the client is configured
`greedy_rebind=true` (PID `org.eclipse.fennec.services.client`); otherwise
the binding stays until the broker retires it. Rebinding is lazy:
`reference()` never contacts the broker, the transport accessors do. A
proxy from `ServiceProxyFactory` adds the transport half: when a call
fails with a *transport* failure (no connection, or no answer in time —
`connect.timeout.millis` / `read.timeout.millis` on the REST transport,
defaults 3 s / 10 s), it asks the locator to rebind away from the failed
registration, so the next call reaches another provider.

**The call itself is repeated only where that is harmless**, and then
exactly once: when it certainly never left the node (connection refused,
no connection to the messaging broker), or when the REST flavor binds the
operation to `GET`, `HEAD`, `PUT` or `DELETE`, which mean the same
carried out twice. In every other case — a `POST` or a call over a
messaging broker that was sent and not answered — the caller gets the
failure, and its message says that the call may have been carried out.
Whether to make it again is then the application's decision. So bind an
operation that only reads to `GET`, and one that writes the same state
however often to `PUT`.

A failure reaches the caller as `DdsrException`: `isTransportFailure()`
tells a missing answer from one that is an error, `isRepeatable()` says
whether the call can be made again without that risk. When the bound
implementation went away and the lookup finds no other, the call fails
with `DdsrServiceUnavailableException` (`interfaceName()`, `parked()`):
the contract may well still be there, and the same proxy binds to the
next implementation that is registered. Without an event stream a proxy
does not learn that its implementation went; the next call then fails
as a transport failure instead. An answer that is one of
the errors the contract declares is a `DdsrServiceException` — over
REST and over messaging alike — and the proxy throws it as the
exception class the method declares for it
([Transports](TRANSPORTS.md#declared-errors)).

### 5.4 `BrokerHttpClient` — the only place that talks HTTP

Keep ALL HTTP and XMI handling here. Implementations of `DdsrProvider` / `DdsrConsumer` go through `BrokerHttpClient`. This makes it possible to:

- Test the SDK without a real broker (mock the HttpClient).
- Add caching / retries in one place.
- Plug in a different transport later (e.g. a Lucene-fed gRPC, if we go there).

Recommended Java HTTP client: `java.net.http.HttpClient` (JDK built-in, no extra dependency). For XMI use `XMIResource` from EMF, exactly as the broker's `XmiSupport` does.

### 5.4a Talking to a secured broker

A broker in mode `bearer` ([Security](SECURITY.md) §7a) answers `401`
to a call without a valid token. The SDK's seam for that is one
service, `org.eclipse.fennec.services.common.TokenSupplier`:
`RestTransport` binds it and puts `Authorization: Bearer …`
on every call **under the broker URL** — catalog, publish, lookup,
sessions and the SSE stream — and on nothing else. The same HTTP client
invokes providers, and a token minted for the broker's audience must
not reach a provider, where it could be replayed.

The bundle `org.eclipse.fennec.services.security.oauth` supplies the
token with the OAuth 2.0 client-credentials grant. It is configured by
PID `org.eclipse.fennec.services.security.oauth`, conventionally from
the environment:

```json
"org.eclipse.fennec.services.security.oauth": {
  "token.uri": "$[env:DDSR_OAUTH_TOKEN_URI;default=]",
  "client.id": "$[env:DDSR_OAUTH_CLIENT_ID;default=]",
  ".client.secret": "$[env:DDSR_OAUTH_CLIENT_SECRET;default=]",
  "scope": "$[env:DDSR_OAUTH_SCOPE;default=]"
}
```

**Which supplier the transport binds is said in its configuration**, as
the target of the reference. Every supplier registers with the service
property `fennec.tokens`, saying what it is — `oauth` for the
client-credentials supplier, `none` for the supplier of a node that
shows no token — and the transport names it:

```json
"org.eclipse.fennec.services.client.rest": {
  "broker.url": "…",
  "broker.tokens.target": "(fennec.tokens=oauth)",
  "provider.tokens.target": "(fennec.tokens=oauth)"
}
```

Both references are mandatory. A node configured for tokens has no
transport — and so no broker proxies, no client, nothing that could
call — until its supplier is there; it cannot call without the token it
was configured to show because something else started first. Where
nothing is said both targets are `(fennec.tokens=none)`: a node that
shows no token, which is what an open broker takes. A supplier of your
own — a token mounted into a container, say — registers with its own
value of `fennec.tokens` and is selected the same way.

With an empty `token.uri` the client-credentials supplier does not
register; a transport that targets it then waits, visibly
(`scr:info`), rather than calling bare. The token is cached and renewed
30 s before it expires; a token endpoint that refuses or cannot be
reached fails the call with its reason instead of a bare `401` from the
broker.

On a bearer broker the node also needs the **role** for what it does:
`service-provider` to publish, change, withdraw and send heartbeats,
`service-consumer` to look up and hold a session ([Security](SECURITY.md)
§3). A missing role is `403` naming it. A Java provider needs both: on
restart it looks up its own earlier registration to change it in place
rather than replace it, and a lookup is a consumer's call.

On a bearer broker a session belongs to the name the token carries (the
broker's `subject.claim` — with Keycloak client credentials, `azp`, the
client id), so the client's `consumer.id` has to be that name:
configure it to the node's client id.

**Calling a guarded provider.** When the target's flavor names a
bearer scheme, `RestServiceInvoker` asks the supplier for a token of the
scheme's audience (`TokenSupplier.token(audience)`) — never the
broker's. The client-credentials supplier requests the scope of that
name and keeps one token per scope, so set `scope` to the broker's
(`ddsr-broker`) and let the identity provider map a scope per provider
audience. A provider that names no audience, or only the broker's, is not
called with a token: its guarded operations fail before anything is sent,
saying why, and so do those on a node without a supplier. Roles per operation, and how a Java interface says them
with `@RolesAllowed`, are in [Security](SECURITY.md) §7b and
[Remote Service Admin](RSA.md#who-may-call).

**A broker in mode mtls** ([Security](SECURITY.md) §7d) wants a client
certificate instead of a token. `RestTransport` takes a key store with
the node's certificate and key, and a trust store with the authorities
it believes, on its own PID:

```json
"org.eclipse.fennec.services.client.rest": {
  "broker.url": "$[env:DDSR_BROKER_URL;default=https://localhost:8443/ddsr/rest]",
  "tls.keystore": "$[env:DDSR_TLS_KEYSTORE;default=]",
  ".tls.keystore.password": "$[env:DDSR_TLS_KEYSTORE_PASSWORD;default=]",
  "tls.truststore": "$[env:DDSR_TLS_TRUSTSTORE;default=]",
  ".tls.truststore.password": "$[env:DDSR_TLS_TRUSTSTORE_PASSWORD;default=]"
}
```

Both are PKCS12 unless `tls.keystore.type` / `tls.truststore.type` say
JKS. Without a trust store the JVM's authorities decide; without a key
store the node shows no certificate (server TLS only). A store that is
named and cannot be read fails the client's start rather than calling
without it. The certificate's CN is the node's name on the broker, so
`consumer.id` has to be that CN.

To prove itself to the broker by certificate and to providers by token
— discovery over mTLS, calls over OAuth — the node keeps its token
supplier and points only the provider reference at it:
`"broker.tokens.target": "(fennec.tokens=none)"`,
`"provider.tokens.target": "(fennec.tokens=oauth)"`. The broker then
gets no token, the providers still get one per audience. Give the certificate the CN of
the node's OAuth client id, so it is one name on both sides
([Security](SECURITY.md) §7d).

### 5.5 Module layout & buildpath

`bnd.bnd`:

```
Bundle-Name: DDSR Client (Java)
-library: enableEMF

Export-Package: org.eclipse.fennec.services.client
Private-Package: org.eclipse.fennec.services.client.internal

-buildpath: \
    org.osgi.service.component.annotations;version=latest,\
    org.osgi.service.condition;version=latest,\
    org.eclipse.fennec.services.model;version=snapshot
```

(No direct `broker.core` dependency — the SDK only knows the broker via HTTP.)

---

## 6. SDK shape (TypeScript track)

Mirror Java. Concept-equivalence is what the parity test asserts; the API surface should *read* analogous.

```ts
export interface DdsrClient {
  readonly provider: DdsrProvider;
  readonly consumer: DdsrConsumer;
  readonly brokerUrl: URL;
  close(): Promise<void>;
}

export interface DdsrProvider {
  publish(self: ServiceProvider, impl: ServiceImplementation): Promise<Registration>;
  registrationOf(referenceId: string): Promise<Registration | undefined>;
}

export interface DdsrConsumer {
  find(interfaceName: string, filter?: string, fingerprint?: string): Promise<ServiceLocator[]>;
  findOne(interfaceName: string, filter?: string, fingerprint?: string): Promise<ServiceLocator | undefined>;
  addServiceListener(interfaceName: string, filter: string | undefined, listener: DdsrServiceListener): () => void;
}
```

The TypeScript consumer mirrors the Java tracking (#57, #59): `find()`
returns `TrackedServiceLocator`s with the same `state` machine
(`LIVE | MODIFIED | STALE | REBIND`), `DdsrClientOptions.greedyRebind`
is the `greedy_rebind` twin, `locator.invoke()` (and therefore every
`getService()` proxy) binds away from a registration whose call failed
with a `DdsrTransportError`, and `new RestFlavorPlugin({ timeoutMillis })`
turns a provider that does not answer into that error (default 10 s, the
body included). Whether the call is then **made again** says
`error.repeatable`: yes when the request certainly was not handed over
(no connection, not sent), or over REST for `GET`, `HEAD`, `PUT` and
`DELETE`, and then once. Any other call fails, and its message says that
it may have been carried out; the next call already goes to the other
provider.

What `find()` returned is followed for as long as the application holds
it; nothing has to be given back for the memory's sake.

Waiting is limited everywhere:

| Setting | Default | Limits |
| --- | --- | --- |
| `DdsrClientOptions.brokerTimeoutMillis` | 30000 | one call to the broker |
| `DdsrClientOptions.eventIdleSeconds` | 20 | silence on the event stream, which is then opened again; the broker sends a sign of life every five seconds |
| `RestFlavorPlugin` `timeoutMillis` | 10000 | one call; for a stream its first answer and, from 15 seconds up, silence afterwards |
| `RestFlavorPlugin` `maxEventSize` | 16 Mi characters | one value of a stream |

A contract with no implementation behaves as in Java (#271): `find`
answers `[]`, `findOne` and `getService` `undefined`; a call whose
implementation went with no other left fails with
`DdsrServiceUnavailableError`, and the same locator binds to the next
one; a rebind keeps the fingerprint the locator was found with. After a
reconnect the listeners hear what they missed (`REGISTERED`, or
`UNREGISTERING` with `RESYNCED`). The catalog is `client.catalog`:
`ensureEntry` (adds, an existing entry is success), `getEntry`,
`deprecateEntry` and `removeEntry`, the last three with an optional
fingerprint; `removeEntry` returns the refusal (code 200) while
something still implements the contract.

Use `ecore.ts` for the EMF POJOs (they should be generated from the same `ddsr.ecore` we already use in Java). HTTP: `fetch` (Node only: the client uses `node:crypto` and `node:https`). XMI parsing: piggy-back on `ecore.ts` if it exposes a resource loader, otherwise a small DOM parser + factory dispatch.

For the TSM integration: register the `DdsrClient` as a TSM service so consumer modules can `@inject` it.

**A secured broker.** `DdsrClientOptions.tokenSupplier` is the twin of
the Java `TokenSupplier`; `clientCredentials(...)` implements it with
the same grant, cache and renewal as the Java bundle. It goes on broker
calls and the event stream, never on the fetch a flavor plugin invokes
providers with. The client tells its plugins the broker's address, so that
a contract the broker serves itself (`Tags`, `Conditions`) is called with
the broker's token too. As in Java, `consumerId` has to be the client id on a
bearer broker:

```ts
const client = DdsrClientImpl.create({
  brokerUrl: process.env.DDSR_BROKER_URL!,
  consumerId: process.env.DDSR_OAUTH_CLIENT_ID,
  tokenSupplier: process.env.DDSR_OAUTH_TOKEN_URI
    ? clientCredentials({
        tokenUri: process.env.DDSR_OAUTH_TOKEN_URI,
        clientId: process.env.DDSR_OAUTH_CLIENT_ID!,
        clientSecret: process.env.DDSR_OAUTH_CLIENT_SECRET!,
        scope: 'ddsr-broker',
      })
    : undefined,
  flavorPlugins: [new RestFlavorPlugin()],
});
```

**A broker in mode mtls** ([Security](SECURITY.md) §7d) wants a client
certificate. `tlsFetch({ pfx, passphrase, ca })` (`@ddsr/client`) is a
fetch over `node:https` that shows it — the PKCS12 file a Java node uses
— and believes the authorities in `ca` (PEM; Node reads no PKCS12 trust
store). Hand it to every seam that takes a `fetchFn`: the client (broker
calls and the event stream) and the flavor plugin (calls to providers).
To prove itself to the broker by certificate and to providers by token,
give the client no `tokenSupplier` and the plugin one:

```ts
const fetchFn = tlsFetch({
  pfx: readFileSync(process.env.DDSR_TLS_KEYSTORE!),
  passphrase: process.env.DDSR_TLS_KEYSTORE_PASSWORD,
  ca: readFileSync(process.env.DDSR_TLS_CA!),
});
const client = DdsrClientImpl.create({
  brokerUrl: 'https://registry.example.com:8443/ddsr/rest',
  consumerId: 'my-node',                      // the certificate's CN
  fetchFn,
  flavorPlugins: [new RestFlavorPlugin({ fetchFn, tokenSupplier: providerTokens })],
});
```

The payment example's `broker-auth.ts` does exactly this from the same
variables a Java node reads (`DDSR_TLS_KEYSTORE`, `DDSR_TLS_CA`,
`DDSR_BROKER_AUTHENTICATION`).

**Over MQTT** the certificate goes on the connection, to a messaging
broker that demands one and holds the topics to an ACL
([Security](SECURITY.md) §7d). A Java node gives each MQTT connection
the same four `tls.*` attributes as the REST transport — on
`…client.mqtt` (the event source), `…client.messaging.invoker` (calls),
`…provider.messaging.connection` (the generic distribution) and
`…broker.mqtt` (the broker's sink) — and they apply to `ssl://` URLs
only. With a key store the invoker answers under the CN of its key, so
the reply topics carry the name the ACL knows. In TypeScript the
transports take `tls` (the same `pfx`, `passphrase` and `ca`), and the
plugin's `consumer` is the name on the reply topics:

```ts
const tls = { pfx: readFileSync(process.env.DDSR_TLS_KEYSTORE!),
              passphrase: process.env.DDSR_TLS_KEYSTORE_PASSWORD,
              ca: readFileSync(process.env.DDSR_TLS_CA!) };
new MqttFlavorPlugin({ tls, consumer: 'my-node' });        // the certificate's CN
new MqttOperationServer({ tls });
```

### Payload models in TypeScript (#256)

A TypeScript node has no generated model to fall back on. A consumer
fetches every payload model a contract pins when it finds the contract
(`consumer.find`/`findOne`) and registers it as a dynamic package, so a
payload of it can be read. A provider hands its Ecore documents in with
the contract — the broker computes the fingerprint, so this side need
not. A pin the contract's document already carries must match it, or
`pinModels` refuses the contract (#359). A document that refers to
another package names it by its full nsURI (`https://h/a/y/1.0#//Unit`),
not relative to its own (`../y/1.0#//Unit`): the broker reads it under
a URI of its own, and a relative reference then points elsewhere and
moves `fp1` (#374):

```ts
await client.catalog.ensureEntry(contract, undefined, {
  payloadModels: [readFileSync('model/readings.ecore', 'utf8')],
});
```

`registerModel`, `knowsModel`, `pinModels` and `ensureModels` are the
pieces, exported from `@ddsr/client`.

### Payload models in Java (#354)

A typed Java consumer has the generated model. emf.osgi registers it,
and nothing is fetched. A consumer that has only the contract, such as a
gateway or a generic invoker, gets the TypeScript behaviour without
asking for it:

- **When:** after every lookup, `client.rest` checks the models the
  contracts in the answer pin.
- **What it fetches:** each one this framework cannot read comes from
  `GET /models` in the pinned version. A package it refers to by nsURI
  comes too, in whatever version the broker's source has, unless the
  framework already has it.
- **Where it ends up:** each fetched package is registered the way
  emf.osgi registers a dynamic one: an `EPackage` and an
  `EPackageConfigurator` service with `emf.registration=dynamic`, and the
  global registry. Every ResourceSet the node reads payloads with knows
  it from then on.
- **When the broker lacks a model:** the client logs it once and does
  not throw. An operation without a payload of that model still works.

"Can read" means: in the global registry, or offered as an `EPackage`
service with `emf.nsURI`.

A fetched package only stands in for a model the node does not have
(#371). It gives way as soon as the node gets its own: when another
`EPackage` service with the same `emf.nsURI` is registered, or another
package appears in the global registry under that nsURI, the fetched one
is withdrawn everywhere. Until then it never replaces an entry it finds,
neither in the global registry nor in a registry emf.osgi configures, and
its configurator removes only itself. Two packages of one nsURI side by
side would mean two `EClass`es of one name: an application that creates
instances of its generated model could not save them through a resource
set that reads the fetched one. Otherwise a fetched package stays until
`client.rest` stops.

### Serving a contract in TypeScript

A provider is an object and a flavor — no routing code, and no handler
per operation (#154):

```ts
const payments = {
  charge(amount: number, currency?: string) { … },
  getBalance(accountId?: string) { … },
};

// REST: the flavor says where each argument travels, and this reads it
// back with the same statements a consumer writes a request by.
const dispatch = restDispatcher(restFlavor, payments, { basePath });
// Hand the four fields over and write the answer. Catch what dispatch()
// rejects with: in Node an unhandled rejection ends the process.
createServer((request, response) => { /* dispatch(…).then(…).catch(…) */ });

// MQTT: the contract says what the operations are called and in which
// order their arguments come.
new MqttOperationServer(mqttFlavor, operationHandlers(contract, payments));
```

`restDispatcher` answers `undefined` when no operation of the flavor
matches, so a host keeps its own routes. A missing required argument is
a 400, and so is one that is not of its declared type; one left out gets
the default the contract declares. A failing implementation is a 500, no result a 204 — the same
answers the Java dispatcher gives, because they are HTTP's and not a
language's.

**A guarded contract.** When the contract says who may call
(`security` on the interface or an operation) and the flavor names a
bearer scheme, the dispatcher needs a verifier — `createJwtVerifier`
from `@ddsr/client`, with no dependency beyond WebCrypto:

```ts
const dispatch = restDispatcher(flavor, ledger, {
  verifier: createJwtVerifier({
    issuer, jwksUri, audiences: ['ts-ledger'],
    scopeClaim: 'realm_access.roles', subjectClaim: 'azp',
  }),
});
```

Then every call is held to its operation's requirement like on a Java
node: `401` with `WWW-Authenticate: Bearer` without a valid token where
one is needed, `403` naming the missing roles. The mode follows the
contract — strict when every operation is guarded, optional when some
permit all — and a dispatcher whose flavor names a scheme it cannot
verify, or a guarded contract without a scheme, is not built unless
`auth: 'none'` says open. A host writes `answer.headers` with the
answer. `examples/payment/ledger-ts.ts` is the whole of it.

**Served by client certificate** ([Security](SECURITY.md) §7d): when the
flavor offers a `MutualTlsScheme`, or `auth: 'mtls'` says so, the
dispatcher takes a certificate verifier instead, and the host hands it
the certificate the caller showed on the TLS connection:

```ts
const dispatch = restDispatcher(flavor, ledger, {
  certificates: createCertificateVerifier({
    trustedIssuers: ['CN=Fennec CA,O=Fennec'],
    roles: ['node-a=ledger-reader', 'ops=ledger-reader,ledger-writer'],
  }),
});
// in an https server created with requestCert and rejectUnauthorized:
const peer = (request.socket as TLSSocket).getPeerCertificate();
dispatch({ ...request, clientCertificate: peer.raw ? { raw: peer.raw } : undefined });
```

The caller is the certificate's CN, its roles are this node's mapping;
a call without a certificate is `401` for every operation, a missing
role `403` as in bearer. `ledger-ts.ts` serves this way with
`LEDGER_AUTH=mtls`.

**A TypeScript provider states its contract as a document**, like a
Java provider served by configuration (#154). The payment example's
`payment-provider.xmi` holds the contract, the implementation with its
typed properties and both flavors with their parameter bindings;
`loadPaymentProvider` reads it with `deserializeFromXmi` and fills in
only what a deployment decides — the provider's name, where it is
reachable, and whether it speaks MQTT. A test in the example holds the
document's sd1 to the golden fixture the Java side is pinned to, so the
two languages agree by one statement and a check, not by two
statements kept in step.

---

## 7. Behavioral-Parity contract

These are the **observable** behaviors that MUST match between Java and TS implementations (per `NFR-Behavioral-Parity`):

| Aspect | Required behavior |
|---|---|
| Publish semantics | A single `provider.publish(self, impl)` is one HTTP POST. Successful return populates `Registration.reference()` with a non-null id. WARNING on deprecated interface is exposed, action still succeeds. |
| Lookup result ordering | (Currently registration order — backend-specific; will be ranking once Lucene lands. For now, order is irrelevant to parity *as long as both langs preserve the broker's response order verbatim*.) |
| Flavor matching | Lookup with `flavors=[REST]` returns only locators whose impl has at least one matching `RestFlavor`. Lookup with `flavors=[MQTT]` returns empty for REST-only impls. Lookup with no flavors → null `ConsumerCapability` → all matches returned (consistent with Java `lookup.LookupResource` behavior). |
| Error mapping | Diagnostic code → exposed as the same SDK-level enum/code on both sides. Examples: `CATALOG_ENTRY_ALREADY_EXISTS=202`, `IMPL_OWNERSHIP_VIOLATION=211`. |
| Idempotence | Calling `publish` twice with the same `provider.name + impl.name` is *not* deduplicated by the SDK — both calls go to the broker and the second gets the broker's response (which may be OK or an error depending on broker idempotency rules). The SDK does NOT silently swallow duplicates. |
| Round-trip of EObjects | Whatever you receive (e.g. a `ServiceImplementation` from a lookup) you can re-send on a subsequent `publish` on a different broker without `EcoreUtil.copy()` because what you received is *already* a copy. The SDK guarantees this. |

The parity test suite lives in *both* repos and tests each SDK against the running broker; both suites must pass for an iteration to be "done".

---

## 8. Smoke-test sequence — Day 1 happy path

Run order, both languages independently against the same broker. Each step verifiable via MCP / curl from the side, see §9.

| Step | Action | Verify |
|---|---|---|
| 1 | `DdsrClient.connect(http://localhost:8887/ddsr/rest)` | Health: `GET /catalog` returns 200 |
| 2 | `consumer.find("BrokerCatalog", null)` returns 1 locator | locator has `restFlavor().basePath == "/ddsr/rest"`, 4 operationFlavors |
| 3 | Seed a fresh `Payment` interface via the SDK (calls `POST /catalog` under the hood — exposed via `consumer().governance().add(...)` or similar admin facade) | broker shows 4 catalog entries via MCP gogo or curl |
| 4 | Provider builds a `ServiceProvider("payments-java", impl=ServiceImplementation("payments-java-rest", interfaces=[Payment], flavors=[RestFlavor(basePath="/payments")]))` and calls `provider.publish(self, impl)` | `Registration.reference().id` is non-null UUID |
| 5 | Consumer `consumer.find("Payment", null)` | one locator, basePath `/payments`, operationFlavors for charge / getBalance |
| 6 | Provider `registration.withdraw()` | next `find` returns empty list |

When all 6 steps pass for Java, repeat with TS. When all 6 pass for *both*, swap roles: Java provider + TS consumer, then TS provider + Java consumer. Cross-language parity demonstrated.

---

## 9. MCP tools — verifying live state

When implementing, do not rely solely on the SDK's return values. Always verify against the broker's actual state.

### Via the `osgi-gogo` MCP server (this Claude session has this tool):

```
mcp__osgi-gogo__execute_gogo  command="lb -s | grep ddsr"
mcp__osgi-gogo__execute_gogo  command="felix:inspect cap service 70"   # broker.core bundle
mcp__osgi-gogo__execute_gogo  command="scr:info org.eclipse.fennec.services.broker.core.internal.DdsrBrokerComponent"
```

### Via direct curl from the dev box:

```bash
# Catalog state
curl -s http://localhost:8887/ddsr/rest/catalog | xmllint --format -

# Registry snapshot (all containment)
curl -s http://localhost:8887/ddsr/rest/registry | xmllint --format -

# What the broker self-publishes about itself
curl -s 'http://localhost:8887/ddsr/rest/references?interface=BrokerCatalog&flavors=REST'
```

### XMI on disk (persistence verification):

```
/opt/git/kloster-prototype/org.eclipse.fennec.services.broker.rest/broker-state.xmi
```

After every SDK mutation, this file MUST reflect the new state. If it doesn't: the broker's persistence path has a bug (we hit this once — see `XmiSupport.toXmi` → `EcoreUtil.copy` fix).

### Useful Eclipse Console search terms

`[DDSR]` — the broker logs key activation/publish events with this prefix.

---

## 10. Known gaps as of writing

These are not in scope for the Day-1 SDK but the SDK must not lock us out of them:

| Gap | Impact on SDK | Mitigation |
|---|---|---|
| **SSE event stream** | Closed: `addServiceListener` (Java and TS) over SSE or MQTT/AMQP. | — |
| **LDAP filter evaluation** | `find(...)` ignores the `filter` arg. | Accept it, pass to broker; broker ignores; document. |
| **Service ranking** | Lookup order is registration order. | Document; do not bake order-sensitive logic into tests. |
| **`getServiceReference` (singular)** | Broker exposes only the list form via REST. | Closed in the SDKs: `findFirst` (Java, `Optional`) and `findOne` (TS, `undefined` when none). |
| **Reference-id discovery on publish** | Broker's publish response is a Diagnostic without the reference id. | SDK does a follow-up lookup. **TODO**: ask broker to include the reference id in the OK diagnostic. |
| **Authentication / PDP** | Closed for the broker: `TokenSupplier` (Java) and `tokenSupplier` (TS), §5.4a. | Tokens for calls to *providers* follow the contract's own requirement — slice 3 of [Security](SECURITY.md). |
| **Broker reads single-root XMI on POST /implementations** | Java SDK sends multi-root XMI (provider + interface stubs). `ImplementationsResource.readProviderWithImpl` currently throws on multi-root. | **First task tomorrow**: change `XmiSupport.fromXmi` / `fromXmiResource` so the implementations resource picks the first `ServiceProvider` root from the parsed resource, regardless of how many sibling roots are present. |
| **Example provider/consumer modules** | `org.eclipse.fennec.services.client.java.example` not yet created. | Stub with `PaymentProvider` + `PaymentConsumer` DS components — needed for the §8 smoke-test sequence. |
| **`launch.bndrun` does not include `org.eclipse.fennec.services.client.java` yet** | Bundle compiles but isn't part of any run. | Add `bnd.identity;id='org.eclipse.fennec.services.client.java'` to the rest module's `-runrequires` once the example consumer/provider lives somewhere that requires it (or, until then, install it manually via gogo `install file:...`). |

---

## 11. Quick reference — `ddsr.ecore` core types (the SDK will touch these)

From `org.eclipse.fennec.services.model.ddsr`:

- `ServiceInterface(name, version, description, operations[], exceptions[], invariants[], status, deprecationReason, replacedBy)`
- `ServiceOperation(name, description, parameters[], returnValue?, exceptions[], preconditions[], postconditions[], security?, properties[])` — `returnValue` is a `Parameter` (unset = void), so type, multiplicity and constraints of the result live in one place; `properties` (#380) is metadata that nothing enforces (e.g. `matter.privilege=OPERATE` for a gateway), part of sd1
- `Parameter(name, index, type, eType?, lowerBound, upperBound, optional, defaultValue, description, constraints[])` — `eType` names the metamodel type (an `EClass` for EObject values, an Ecore `EDataType` for primitives) and is serialized as a cross-document href, so a reader never has to have the provider's metamodel; `upperBound = -1` makes the slot a finite list. `type` stays the language-neutral name for everything non-EMF; at least one of the two must be set.
- `ParameterConstraint` abstract; concrete: `RequiredConstraint`, `NumericRangeConstraint(min,max,inclusiveMin,inclusiveMax)`, `StringPatternConstraint(pattern,minLength,maxLength)`, `EnumerationConstraint(allowedValues[])`, `CollectionSizeConstraint(minSize,maxSize)`, `ExpressionConstraint(language, expression, message)`
- `ServiceException(name, version, type, description, properties[])`
- `ServiceProvider(name, version, symbolicName, descriptions[], implementations[])`  *(implementations are CONTAINMENT — exclusive ownership)*
- `ServiceImplementation(name, version, implementationId, description, serviceInterfaces[], flavors[], properties[], componentDescription?)`
- `ServiceFlavor` abstract; concrete: `RestFlavor(host, basePath, contentTypes[], operationFlavors[])`, `MessagingFlavor(brokers[], channel, replyChannel, exchange, defaultQos, operationFlavors[])` — one for MQTT and AMQP, the `kind` says which
- `RestOperationFlavor(operation→ServiceOperation, method, path, returnCodes[], consumes[], produces[])`
- `ServiceReference(id, properties[], provider, usingProviders[], registration)`
- `ServiceRegistration(reference, unregistered)`
- `ConsumerCapability(consumerId, supportedFlavors[], properties[])`
- `Diagnostic(severity, message, source, code, data[], children[])`
- `LocalServiceRegistry(...)` / `RemoteServiceRegistry(catalog[], implementations[], providers[], endpoint)` *(used as response envelopes)*

`name iD=true` on `NamedElement` mixin means **names are XMI-document-unique**. Cross-references in the wire XMI resolve by name — relevant for the multi-root lookup response.

---

## 12. Notes for Claude (operational instructions)

These are pointers for me (the AI) when the user asks me to implement parts of this guide:

- **Module skeleton**: each new Java module needs `bnd.bnd`, `.project`, `.classpath`, `.settings/{org.eclipse.jdt.core.prefs, org.eclipse.core.resources.prefs}`. Without the Eclipse files Bndtools won't recognize it (we hit this with `broker.core`). Copy structure from `org.eclipse.fennec.services.broker.core/`.
- **EMF + bndtools**: `Write` of `.project` files can strip nested XML — verify with `Read` after writing.
- **`bndtools` library names**: use `enableEMF` in module bnd.bnd; the `cnf/build.bnd` references the workspace-level libraries (`fennec`, `fennecTest`, `fennecJacoco`, `fennecEMF`, `fennecCodec`, `fennecMCP`).
- **EMF containment trap**: never do `someResource.getContents().add(eo)` on a live EObject — it moves it out of its existing container. Always `EcoreUtil.copy(eo)` first. See `broker.rest/.../XmiSupport.toXmi`.
- **`@Component(immediate=true)`** when a DS component must come up at bundle start and have nothing depending on its service yet (e.g. `BrokerSelfPublisher`).
- **`scr:info <implementation-class-fqn>`** is the most useful gogo command for diagnosing why a DS component isn't activating.
- **Iterating on Eclipse-launched bundles**: changes hot-reload usually, but if a new bundle is added to `-runrequires`, the run config needs an explicit *Resolve* + *Restart*. Watch for stale bundle IDs from cached resolves.
- **Persistence smoke**: after any mutation, peek at `broker-state.xmi` on disk; the file is the single source of truth that survives restarts.
- **MCP-gogo first, curl second**: when verifying live state, the gogo server gives more (DS state, bundle wiring) than HTTP alone.
- **Behavioral parity**: when implementing the Java SDK, deliberately keep method names / param order / return semantics one-to-one with the TS API spec in §6. If a divergence sneaks in, it shows up as a parity-test failure on the colleague's side. Cheap to keep in sync, expensive to retrofit.
- **Memory of decisions**: when the user makes a design call (e.g. "use TSM for module loading"), record it in `~/.claude/projects/-opt-git-kloster-prototype/memory/`. The next session reads it without re-asking.
