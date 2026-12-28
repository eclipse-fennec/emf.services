# How the Java client is wired

The client SDK is a handful of Declarative Services components. This
page says which they are, what each one waits for, and how to read a
node that does not come up. It is the companion to
[Transports](TRANSPORTS.md), which lists the configuration, and to the
[client framework guide](CLIENT_FRAMEWORK_GUIDE.md), which is about the
API.

## The rule behind it

**The configuration is the setup.** What a node is supposed to consist
of — which broker, which token supplier, which flavors — is said in
its configuration, and the components are wired so that a node which
does not match its configuration is *not there*, rather than there and
quietly wrong.

That comes down to four habits:

- A collaborator the configuration prescribes is a **mandatory, static**
  reference. Which service it is, is the **target** of that reference,
  written into the configuration as an LDAP filter
  (`<reference>.target`).
- A component whose targets come from the configuration takes
  `ConfigurationPolicy.REQUIRE`. A static reference whose target
  changes rebuilds the component; one that started on defaults would
  be torn down the moment its configuration arrives, together with
  everything bound to it.
- **Optional** is for what a node really can do without — the
  telemetry seam (`CallTracer`), nothing else here. Optional means
  dynamic, bound by method, held in an `AtomicReference`.
- **Multiple and dynamic** is a whiteboard, and there is exactly one in
  the client: the one that collects invokers.

## The components

```
            configuration                      configuration
                 │                                   │
                 ▼                                   ▼
          ┌──────────────┐   tokens        ┌──────────────────┐
          │ RestTransport│◀───────────────▶│ TokenSupplier    │
          └──────┬───────┘  (two targets)  │ none | oauth     │
                 │                         └──────────────────┘
     ┌───────────┼────────────┬──────────────────┐
     ▼           ▼            ▼                  ▼
 broker proxies  RestEventSource   RestServiceInvoker   MessagingServiceInvoker
 (catalog, impl, (EventSource)     (ddsr.flavor=REST)   (ddsr.flavor=MQTT,AMQP)
  lookup, sessions)                       │                  │
     │               │                    └────────┬─────────┘
     │               │                             ▼  0..n, dynamic
     │               │                    ┌──────────────────┐
     │               │                    │ InvokerRegistry  │
     │               │                    │ = InvokerProvider│
     │               │                    │ fennec.invokers= │
     │               │                    │   [REST, MQTT, …]│
     │               │                    └───┬──────────┬───┘
     │               │      invokers.target   │          │ (no target)
     ▼               ▼      waited for only   ▼          ▼
   ┌───────────────────────────────────────────┐   ┌──────────────────┐
   │ DdsrClient                                │   │ ServiceProxy-    │
   │ configuration required                    │   │ Factory          │
   └───────────────┬───────────────────────────┘   └────────┬─────────┘
                   │                                        │
                   ▼                                        ▼
        ContractAnnouncement,                  whoever builds a proxy:
        whoever looks up or publishes          needs a locator from the
                                               client and the factory
```

| Component | Bundle | Configuration | Waits for |
| --- | --- | --- | --- |
| `RestTransport` | `client.rest` | `…client.rest`, **required** | `TokenSupplier` twice: `broker.tokens.target`, `provider.tokens.target` |
| broker proxies (`BrokerCatalog`, `BrokerImplementations`, `BrokerLookup`, `BrokerSessions`) | `client.rest` | `…client.rest` | `RestTransport` |
| `RestEventSource` / `MqttEventTransport` | `client.rest` / `client.messaging` | `…client.rest.events` / `…client.mqtt`, both **required** | `RestTransport` / its messaging link |
| `RestServiceInvoker` | `client.rest` | `…client.rest` | `RestTransport` |
| `MessagingServiceInvoker` | `client.messaging` | `…client.messaging.invoker`, **required** | `TokenSupplier`: `provider.tokens.target` |
| `InvokerRegistry` (`InvokerProvider`) | `client.java` | `…client` | nothing; collects every `ServiceInvoker` |
| `DdsrClient` | `client.java` | `…client`, **required** | the four broker proxies, an `EventSource` (`eventSource.target`), the `InvokerProvider` (`invokers.target`) |
| `ServiceProxyFactory` | `client.java` | `…client` | the `InvokerProvider` |
| `ContractAnnouncement` | `client.java` | `…client.announcement`, **required**, derived | a `ServedContract` (`served.target`), `DdsrClient`, `BrokerCatalog` |

The proxies, the REST invoker, the invoker registry and the proxy
factory have nothing to be told. They take the configuration of the
part they belong to because there is one of each per node: a framework
may hold several ([Remote Service Admin](RSA.md#several-nodes-in-one-framework)),
and then `fennec.node` in that configuration names the node on the
service, and the targets in it select the parts of the same node.

**Required means: an empty configuration is enough, none is not.** A
component that came up on its defaults and was given its configuration
a moment later would be torn down and built again, and everything bound
to it with it. So the setup says what it wants once, even where that is
nothing (#391). The RSA role derives all of these; a launch without it
states them:

```json
"org.eclipse.fennec.services.client.rest.events": {},
"org.eclipse.fennec.services.client.messaging.invoker": {}
```

A client that stays unsatisfied on its `EventSource`, or on `invokers`
although the messaging bundle is installed, is usually missing one of
these two.

## A new configuration while the node runs

The messaging invoker takes a new configuration without going away, a
renewed client certificate for instance. It stays registered, and so
does the client. The next call opens a connection with the new settings.
Calls and streams under way end on the connection they began on, which
is closed after the last of them; a stream that never ends therefore
keeps the old connection until its reader leaves it. Updating the
configuration is what counts, even when the path of the key store stays
the same. A key store that cannot be read is logged as SEVERE, and the
configuration before it stays in use.

The serving side (`…provider.messaging.connection`) is built anew
instead: what it serves is withdrawn and announced again. The REST
transport takes a change in place.

A **changed configuration of the client** (`…client`) makes another
client, and with it another `DdsrClient` service: everything bound to the
old one is taken down while that still works, and comes up again with the
new one, so listeners and registrations are made anew. The same
configuration delivered once more changes nothing.

## Announcing takes its own thread

`ContractAnnouncement` talks to the broker on a thread of its own, so a
broker that does not answer holds up neither the start of the framework nor
another contract. A failed attempt is repeated. Its reason is logged as a
WARNING when it is a new one, and every twentieth time while it stays the
same. On the way down it waits up to ten seconds for an attempt that is on
its way; one that succeeds after that takes its registration back itself.

## Why the client waits for invokers

A client tells the broker which flavors it speaks
(`supported.flavors`), and a lookup is filtered by that. If it says
`MQTT` and has no messaging invoker, it is handed services it cannot
call — and nothing reports that, because from the broker's side
nothing went wrong.

So the statement is made twice in the client's configuration, once for
the broker and once as a condition:

```json
"org.eclipse.fennec.services.client": {
    "supported.flavors": "REST,MQTT",
    "invokers.target": "(&(fennec.invokers=REST)(fennec.invokers=MQTT))"
}
```

- `InvokerRegistry` is bound to every `ServiceInvoker` as it comes and
  goes. It registers itself as `InvokerProvider` and keeps one service
  property up to date: `fennec.invokers`, the flavors it has an
  invoker for.
- The order is the point. An invoker is **put in first and published
  second**; on the way out its flavor is **withdrawn first and the
  invoker removed second**. Whoever is let in by the property finds
  the invoker, and whoever is being turned away still has it while DS
  turns them away.
- `DdsrClient` declares a reference to the `InvokerProvider` on the
  component itself. Nothing is injected; the reference exists to be
  satisfied. Its target is `invokers.target`.
- While an invoker is missing, the client is not activated and nothing
  has been said to the broker. When one goes away later, the target
  stops matching, DS deactivates the client, and the client releases
  its session.
- `ServiceProxyFactory` binds the same `InvokerProvider` without a
  target and asks it, per service, for the invoker of the first flavor
  the provider announces. It does not need the condition itself: a
  proxy is built over a locator, and a locator comes from a client.

The messaging invoker is one service that speaks `MQTT` and `AMQP`;
it is listed under both.

The RSA role (`rsa.config`) writes both properties from the flavors of
the node. A hand-written configuration writes them itself.

## The same idea, three times

| What is configured | Service property | Target in the configuration |
| --- | --- | --- |
| which token supplier the transport shows | `fennec.tokens` (`none`, `oauth`) | `broker.tokens.target`, `provider.tokens.target` on `…client.rest` |
| which flavors the client speaks | `fennec.invokers` (flavor kinds) | `invokers.target` on `…client` |
| which served contract an announcement is for, and whether it is reachable yet | `fennec.distribution`, `publish` | `served.target` on `…client.announcement` |

The third is the provider side: a generic distribution registers a
`ServedContract` — an OSGi `Condition` — with `publish=false`, raises
it to `true` once the contract is reachable, and the announcement is
activated by that. See [Transports](TRANSPORTS.md).

## Calling a service this framework serves itself (LOCAL)

In a compact deployment one framework serves a contract and consumes
it too — a portal with the broker, the app store and the services they
use. The proxy then calls the service directly instead of over REST or
MQTT (#340). This is the client-side flavor `LOCAL`: nobody announces
it, and it is chosen before any flavor the implementation announces.

**How a consumer knows.** Whoever serves an implementation — the RSA
admin, the generic REST and the generic messaging distribution — gives
it a random key as the property `fennec.local` and registers a
`LocalEndpoint` (api, `invocation`, `LocalEndpoint.offer`) under the same key, for as long as
it is served. `ReflectiveServiceProxyFactory` tracks those endpoints
(dynamic, multiple). A locator whose implementation carries a key
served here is called locally; the key is random per export, so a match
is this framework and this export, never another node. When the
endpoint goes, the next call travels over an announced flavor again,
and the same proxy keeps working.

**On which thread.** An ordinary call runs on the caller's thread. An
asynchronous one runs on a thread of the proxy factory, as over a transport;
there are at most 256 of them, further calls wait for their turn. A stream
asks the service when somebody subscribes.

**What is not skipped.**

- *The role check.* An operation that demands a caller is called as
  this node: `CallerIdentity` (api, `common`) gives the principal the
  node would arrive with at the provider. `TokenCallerIdentity` in
  `…security.jwt` (PID `…security.identity`, `tokens.target`, default
  `(fennec.tokens=oauth)`) asks the node's token supplier for the
  audience of the flavor's bearer scheme and verifies the token with the
  node's own `JwtVerifier`. A missing scope fails the call as `403`
  would. The principal is on `CallPrincipal` during the call, and the
  caller's own is restored afterwards. Without an identity, or for an
  implementation served by certificate only, such an operation is not
  called locally — it goes over the network as before. Operations that
  demand nothing are always called locally.
- *Telemetry.* A `calling` and a `serving` span (`fennec.flavor=LOCAL`),
  the trace context handed from one to the other: one trace, as across
  the network.
- *Copies.* Model objects go in and come out as copies, as a transport
  delivers them.
- *Declared errors.* They arrive as `DdsrServiceException` with the
  declared error, and the proxy throws the class the method declares.

Promises and streams are handed through. A `BROADCAST` operation called
locally asks the service once per local receiver, not once for all.

**The TypeScript twin (#341).** A Node runtime can serve a contract and
consume it too — several TSM modules in one process. `@ddsr/client`
does the same there, with the same property on the wire:

- *Serving.* `provider.publish(provider, implementation, { serves })`
  stamps a fresh `fennec.local` key on the implementation and offers
  `serves` — the object `restDispatcher` or `operationHandlers` is given
  — under it in a `LocalEndpoints`; after the withdrawal it is no longer
  offered. A TSM module says it with `serveLocally(registry,
  implementation, service)` from `@ddsr/tsm` instead: the endpoint is a
  TSM service (`ddsr.local`) and goes with the module, and
  `bindLocalEndpoints(registry, endpoints)` keeps a client's endpoints in
  step with the registry.
- *Calling.* `LocalCalls` is asked by the locator before any flavor
  plugin. The client builds one by default over the endpoints of the
  realm (`sharedLocalEndpoints()`, kept on `globalThis`, so two copies
  of the package in one process still meet), traced with the client's
  `tracer`; `DdsrClientOptions.local` takes your own, `false` switches
  it off. `LOCAL` is never one of the flavors the consumer announces.
- *What is not skipped.* As in Java: the role check against a
  `CallerIdentity` — `callerIdentity(tokens, verifier)`, the runtime's
  own token for the scheme's audience checked by its own verifier, 401
  and 403 as `DdsrClientError` — and without one a guarded operation
  goes over the wire; a `calling` and a `serving` span sharing one
  context; model objects copied in and out; a declared error as
  `DdsrServiceError`; streams as `AsyncIterable`; an endpoint gone
  during the call as `DdsrTransportError`, so the locator rebinds.
  TypeScript hands the implementation no call principal, so there is
  none to set.

The host harness proves it in scenario LT (`local-probe.ts`).

## A node that does not come up

Everything above shows as an unsatisfied reference, which is the
intended way for a mismatch to look. In the Gogo shell:

```
scr:list
scr:info org.eclipse.fennec.services.client.internal.DdsrClientComponent
```

| What `scr:info` shows | What it means |
| --- | --- |
| client: no configuration | there is no `org.eclipse.fennec.services.client` configuration; the client requires one |
| client: `invokers` unsatisfied | an invoker for one of the flavors in `invokers.target` is missing — check `fennec.invokers` on the `InvokerProvider` service (`inspect cap service <bundle>`), then why that invoker is not there |
| client: `lookup` / `sessions` / `implementations` unsatisfied | the broker proxies are missing, which means `RestTransport` is |
| any part: a target with `(fennec.node=…)` unsatisfied | the part of that node is missing; look for the one whose own references are satisfied but one |
| a role: `wrote nothing: … cannot stand beside …` | a named node and an unnamed one, or a handwritten configuration, in one framework — name every node |
| transport: no configuration | there is no `org.eclipse.fennec.services.client.rest` configuration |
| transport: `broker.tokens` or `provider.tokens` unsatisfied | the target names a token supplier that is not registered — `(fennec.tokens=oauth)` without a `token.uri` for the OAuth supplier is the usual one |
| announcement: `served` unsatisfied | the contract is not reachable yet: no whiteboard lists the application, or the messaging broker has not confirmed the subscriptions |
