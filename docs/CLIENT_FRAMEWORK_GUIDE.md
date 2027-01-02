# Client framework

The client SDK for code that publishes a service or looks one up itself:
`org.eclipse.fennec.services.client.java` in Java, `@ddsr/client` in
TypeScript. Both behave the same. Often you need neither directly:

- A Java service that is to be served from its contract document needs only
  the configuration of a [generic distribution](TRANSPORTS.md).
- An OSGi service that is to be used in another framework is exported with
  [Remote Service Admin](RSA.md), and a component there binds it with
  `@Reference`.

What the SDK exchanges with the broker is in [Wire format](WIRE_FORMAT.md),
how leases and sessions work in [Acquisition](ACQUISITION.md), and which
components a Java node consists of in [Client components](CLIENT_COMPONENTS.md).

## What the client does

| | Java | TypeScript | |
| --- | --- | --- | --- |
| publish, change, withdraw | `client.provider().publish` → `Registration` | `client.provider.publish` | [Publishing](#publishing) |
| look up | `client.consumer().find`, `findFirst` | `client.consumer.find`, `findOne` | [Looking up](#looking-up-and-calling) |
| look up a contract over a transport this client does not name | `findFirst(name, filter, FlavorKind.REST)` | add the plugin | for what the broker itself serves, on a node that speaks only MQTT |
| call through an interface | `ServiceProxyFactory.newProxy` | `client.consumer.getService<T>` | |
| call by name | `InvokerProvider.invokerFor(kind).invoke` | `locator.invoke` | [without knowing the contract](USE_CASES.md#call-without-knowing-the-contract) |
| hear of changes | `addServiceListener` | `addServiceListener` | [Eventing](EVENTING.md) |
| give a reference back | `release(id)` | `release(id)` | [Acquisition](ACQUISITION.md) |
| manage contracts | `BrokerCatalog` | `client.catalog` | [The catalog](#the-catalog) |
| follow, define, report conditions | `RemoteConditions` | `RemoteConditions.of(client)` | [Conditions](CONDITIONS.md) |
| read and change tags | the contract `Tags` | `getTags(client.consumer)` | [Tags](TAGS.md) |
| see what the client holds | `ClientRuntime` | `client.runtime` | [Runtime services](RUNTIME.md) |

By itself it keeps a session, sends heartbeats for what it published, reconnects the
event stream and catches up, publishes again if the broker lost something, fetches
missing payload models, and calls services of the same process directly.

## Setting up the Java client

`DdsrClient` is an OSGi service. It appears when the bundles of the
client are installed ([bnd libraries](BND_LIBRARIES.md),
`enableFennecServicesClient`) and three configurations exist:

```json
"org.eclipse.fennec.services.client.rest": {
  "broker.url": "http://localhost:8887/ddsr/rest"
},
"org.eclipse.fennec.services.client.rest.events": { },
"org.eclipse.fennec.services.client": {
  "supported.flavors": "REST",
  "invokers.target": "(fennec.invokers=REST)"
}
```

The client waits until there is an invoker for every flavor it says it
speaks; `supported.flavors` and `invokers.target` name them, see
[Transports](TRANSPORTS.md). `DdsrClient` has two halves, `provider()` and
`consumer()`. The catalog is a service of its own, `BrokerCatalog`.

## Publishing

```java
@Reference
private DdsrClient client;

Registration registration = client.provider().publish(provider, implementation);
…
registration.withdraw();
```

`provider` is a `ServiceProvider` with the name of this node,
`implementation` a `ServiceImplementation` with its flavors and its
contract in `serviceInterfaces`. Both are usually read from a document,
as the payment example does. The contract has to be in the catalog first.

- `publish` returns when the broker has taken the implementation. A
  refusal is a `DdsrException` with the broker's reason; a warning, for a
  deprecated contract for instance, is in `registration.diagnostic()`.
- `update()` sends a changed implementation: other flavors, properties or
  a description. The reference keeps its id and nobody has to rebind. A
  changed contract is a new publish.
- `withdraw()` returns when the consumers have been told. Serve before you
  publish, and stop serving after you have withdrawn.
- `publish()` throws a `DdsrException` while the framework stops. Services come
  and go for a moment then, and DS may build your component once more: a node
  that goes announces nothing new. Withdrawing still works.

**Provider liveness (#52).** Every live `Registration` is heartbeated on a
timer (`provider.heartbeat.seconds`, PID `org.eclipse.fennec.services.client`,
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

### Typed operations — EMF values and lists (#41)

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
  Handed in are the packages of the slots, and every other package the
  contract pins that this node has (#466): list those in `models`
  yourself when a slot is typed `EObject` or with a common supertype,
  because no slot names them. One the node does not have (no `EPackage`
  service with that `emf.nsURI`, not in the global registry) is left to
  the broker, which refuses the contract unless it knows the model
  already.
  A package of a slot that the contract does not pin (a hand-written document)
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

## Looking up and calling

```java
Optional<ServiceLocator> found = client.consumer().findFirst("Payment", null);
PaymentRemote payment = proxies.newProxy(PaymentRemote.class, found.get());
payment.charge(12.5, "EUR");
```

`proxies` is the `ServiceProxyFactory` service. The interface can be your
own: a method is matched with an operation by its name. It can also be
[generated](CODE_GENERATION.md) from the contract.

`find` returns every reference that this node has an invoker for, the
order says nothing. The second argument is an LDAP filter over the
properties of the reference, which the broker evaluates.
`addServiceListener` reports what happens to a contract: `REGISTERED`,
`MODIFIED`, `UNREGISTERING` and the others ([Eventing](EVENTING.md));
its filter is not evaluated yet. Closing what it returns ends it. `release` says
that a reference is no longer used, which lets a draining predecessor go.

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
`greedy.rebind=true` (PID `org.eclipse.fennec.services.client`); otherwise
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

### The catalog

A provider rarely needs it: publishing adds the contract. The service `BrokerCatalog`
is for tools that manage contracts, `requestor` is a name for the broker's log:

```java
@Reference
BrokerCatalog catalog;

Diagnostic added = catalog.addCatalogEntry(contract, "contract-tool");
Diagnostic old = catalog.deprecateCatalogEntry(previous, "contract-tool");      // service-admin
Diagnostic gone = catalog.removeCatalogEntry(previous, "contract-tool");        // service-admin
if (DdsrDiagnostics.isError(gone)) {
	LOG.warning(gone.getCode() + ": " + gone.getMessage());                     // 200: still in use
}
```

A refusal is the returned `Diagnostic`, not an exception; the numbers are in
[Contract rules](CONTRACT_RULES.md#codes). Adding a contract that is there already is
accepted.

### Failures

What each failure means, and which may be repeated, is a table in
[Troubleshooting](TROUBLESHOOTING.md#what-a-failed-call-means).

A failure reaches the caller as `DdsrException`: `isTransportFailure()`
tells a missing answer from one that is an error, `isRepeatable()` says
whether the call can be made again without that risk, and
`isUnreadableAnswer()` that the provider answered but this node cannot
read it, because it has no or another version of the model. When the bound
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

## Talking to a secured broker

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

## Payload models in Java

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

**A fetched package follows its provider (#468).** A provider that is
updated registers again, and its contract may pin another version of the
same nsURI. The lookup that finds the new registration then exchanges the
package: the new version comes from the broker, fetched packages that
refer to it are read again, and the old ones are withdrawn once the new
ones are registered. If the broker does not have the version, the old one
stays, and the next lookup asks again. Objects the application still holds
are instances of the old classes, and so is a cached `EClass` or feature:
look them up again after a change instead of keeping them.

One framework reads one version per nsURI. When two providers pin different
versions at the same time, the registration seen last counts, and the log
says so once. Each registration causes at most one exchange, so the two are
not exchanged for each other on every lookup. Payloads of the other provider
may then not be readable here: give a model that changes incompatibly a new
nsURI. The TypeScript client does the same.

## TypeScript

The same in TypeScript. The packages are not on npm: they are used from
this repository, `ddsr-ts-client/`, and run on Node.

```ts
const client = DdsrClientImpl.create({
  brokerUrl: 'http://localhost:8887/ddsr/rest',
  flavorPlugins: [new RestFlavorPlugin()],
});
const payment = await client.consumer.findOne('Payment');
await payment?.invoke('charge', { amount: 12.5, currency: 'EUR' });
await client.close();
```

`client.provider.publish(provider, implementation)` is the other half.

The TypeScript consumer mirrors the Java tracking (#57, #59): `find()`
returns `TrackedServiceLocator`s with the same `state` machine
(`LIVE | MODIFIED | STALE | REBIND`), `DdsrClientOptions.greedyRebind`
is the `greedy.rebind` twin, `locator.invoke()` (and therefore every
`getService()` proxy) binds away from a registration whose call failed
with a `DdsrTransportError`, and `new RestFlavorPlugin({ timeoutMillis })`
turns a provider that does not answer into that error (default 10 s, the
body included). Whether the call is then **made again** says
`error.repeatable`: yes when the request certainly was not handed over
(no connection, not sent), or over REST for `GET`, `HEAD`, `PUT` and
`DELETE`, and then once. Any other call fails, and its message says that
it may have been carried out; the next call already goes to the other
provider.

**All options** of `DdsrClientImpl.create`; only `brokerUrl` is required, and a consumer
needs a plugin for each transport it calls over:

| Option | Default | |
| --- | --- | --- |
| `flavorPlugins` | none | the transports this client can call over; a lookup finds only what one of them carries |
| `consumerId` | generated | the name of the session. On a secured broker the name in the proof |
| `requestor` | – | who asks, for the log of the broker |
| `originLabel` | `unnamed` | the name of this system in calls and traces (`X-DDSR-Origin`) |
| `originRuntimeId` | generated | tells two running instances of one system apart |
| `sessionIntervalSeconds` | 600 | how often the session is renewed, half of what the broker waits. `0`: no session, so no protection from draining and no conditions of one's own |
| `providerHeartbeatSeconds` | 30 | the heartbeat for what is published. `0`: none, and a crash is not noticed |
| `eventFlavors` | `REST` | comma-separated: of which flavors events are heard |
| `eventSource` | SSE at the broker | another source of events, over MQTT or AMQP |
| `reconnectSeconds` | 3 | the pause before the event stream is opened again |
| `greedyRebind` | `false` | move to a new version as soon as it is announced |
| `tokenSupplier`, `fetchFn` | none | proof by token, by certificate ([below](#a-secured-broker-in-typescript)) |
| `tracer` | none | [Telemetry](TELEMETRY.md) |
| `local` | on | calls within the process; `false` sends them over the network as well ([Client components](CLIENT_COMPONENTS.md)) |

**The plugins:** `new RestFlavorPlugin({ … })` takes `timeoutMillis`, `maxEventSize`,
`tokenSupplier`, `apiKeys`, `fetchFn`, `originLabel`, `tracer`.
`new MqttFlavorPlugin({ … })` of `@ddsr/transport-mqtt` takes

| Option | Default | |
| --- | --- | --- |
| `protocol` | `MQTT` | or `AMQP`; one plugin for each |
| `brokerUrl` | what the service announces | an address of your own, if the announced one is not reachable from here |
| `username`, `password`, `tls` | none | proof at the messaging broker |
| `consumer` | generated | the name answers are addressed to; with an ACL the CN of the certificate |
| `timeoutMs`, `connectTimeoutMs` | 10000, 30000 | waiting for the answer, and for the connection |
| `sessionLeaseMs` | 10000 | how long a stream may be silent before it counts as broken |
| `streamBuffer` | 256, `FAIL` | values held for a slow reader, and what happens beyond |
| `tokenSupplier` | none | tokens for providers that check them |

`new MqttOperationServer({ brokerUrl, … })` is the serving side, with the same proofs,
`stopTimeoutMs` (5000) for calls under way when it stops, and `verifier` for checking
tokens.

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

<a id="a-secured-broker-in-typescript"></a>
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

## What both languages do alike

| | |
| --- | --- |
| Publishing | One `publish` is one request. A warning is reported, the implementation is published all the same. |
| Lookup | Only implementations with a flavor this node speaks, in the order of the broker. |
| Refusals | The code of the broker's `Diagnostic` is the same constant on both sides: `DdsrDiagnostics` in Java, `DiagnosticCode` in TypeScript. |
| Declared errors | An error of the contract arrives as itself, by its code ([Transports](TRANSPORTS.md#declared-errors)). |

The [harness](HARNESS.md) runs both against each other.
