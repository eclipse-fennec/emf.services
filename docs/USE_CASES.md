# Use cases

What Fennec Services is used for, one entry per use case: when it is the
right one, what has to be installed and configured, how to see that it
works, and what surprises people. The entries are short on purpose and link
to the page that says everything.

Three subjects have pages of use cases of their own:
[securing a setup](SECURITY_SETUP.md) (tokens, certificates, roles),
[conditions](CONDITIONS_USE_CASES.md) and [tags](TAGS_USE_CASES.md). If
something does not work, start with [Troubleshooting](TROUBLESHOOTING.md).

## Find yours

| You want to | Use case |
| --- | --- |
| **Offer** | |
| make an OSGi service callable from elsewhere | [Export an OSGi service](#export-an-osgi-service) |
| offer it over a messaging broker, or over several transports | [Offer over MQTT or AMQP](#offer-over-mqtt-or-amqp) |
| offer a service for a contract that exists as a document | [Serve a contract document](#serve-a-contract-document) |
| offer something whose operations are only known at runtime | [Serve a contract without a Java interface](#serve-a-contract-without-a-java-interface) |
| offer services that come and go at runtime, one per device say | [Offer services from code](#offer-services-from-code) |
| offer a service written in TypeScript | [Offer from TypeScript](#offer-from-typescript) |
| offer from behind a reverse proxy, or beside an HTTP server you already have | [Offer from behind a gateway](#offer-from-behind-a-gateway) |
| answer later, or with many values | [Answer later, stream, broadcast](#answer-later-stream-broadcast) |
| bring out a new version while the old one is in use | [Replace a version](#replace-a-version) |
| change a contract | [Change a contract](#change-a-contract) |
| **Use** | |
| call a service as if it were local | [Bind a remote service](#bind-a-remote-service) |
| choose one of several implementations | [Choose an implementation](#choose-an-implementation) |
| look a service up and call it from Java code | [Look up and call in Java](#look-up-and-call-in-java) |
| call from Node | [Call from Node](#call-from-node) |
| call from a web page | [Call from a browser](#call-from-a-browser) |
| call contracts your code does not know | [Call without knowing the contract](#call-without-knowing-the-contract) |
| be told when a service comes and goes | [Follow a service](#follow-a-service) |
| call something that is no Fennec Services node | [Call an endpoint with an API key](#call-an-endpoint-with-an-api-key) |
| **Compose a node** | |
| offer and use in one framework, without the network in between | [Use what you offer yourself](#use-what-you-offer-yourself) |
| keep two relationships apart that share neither identity nor transport | [Several nodes in one framework](#several-nodes-in-one-framework) |
| **Run** | |
| run a registry | [Run a broker](#run-a-broker) |
| let clients hear events over a messaging broker | [Events over a messaging broker](#events-over-a-messaging-broker) |
| let consumers read payloads they have no classes for | [Payload models](#payload-models) |
| watch what is there | [Watch a node](#watch-a-node) |
| **Protect, wait, sort** | |
| decide who may do what | [Securing a setup](SECURITY_SETUP.md) |
| start something once what it needs is there | [Conditions: use cases](CONDITIONS_USE_CASES.md) |
| put services into categories and show each caller only some | [Tags: use cases](TAGS_USE_CASES.md) |

## What takes part

A **broker** holds the registry. A **node** is a process that offers or uses
services, usually both; it has one identity. A **contract** says which
operations there are, an **implementation** is somebody's offer to serve it,
and its **flavors** say how it is reached (REST, MQTT, AMQP). Calls go from
node to node and never through the broker ([Overview](OVERVIEW.md)).

A setup needs exactly one thing that is not a node: the broker. A messaging
broker is needed only if calls or events are to travel over MQTT or AMQP, an
identity provider only if callers prove themselves with tokens.

### Which bundles a Java node needs

The [bnd libraries](BND_LIBRARIES.md) name them. Add up the lines that apply:

| The node | Libraries |
| --- | --- |
| calls services | `enableFennecServicesClient` |
| exports or imports OSGi services | and `enableFennecServicesRsa` |
| calls with a token, or accepts tokens over a messaging broker | and `enableFennecServicesSecurity` |
| accepts tokens or client certificates over REST, or states any mode for what it serves there, `none` included | and `enableFennecServicesSecurityRest` |
| calls or serves over MQTT | and `enableFennecServicesMqtt`, with RSA also `enableFennecServicesRsaMqtt` |
| the same over AMQP | and `enableFennecServicesAmqp`, with RSA also `enableFennecServicesRsaAmqp` |
| waits for conditions | and `enableFennecServicesConditions` |

An HTTP server with a Jakarta REST whiteboard is the launch's own choice, and
so are Declarative Services, Configuration Admin and the Configurator.

## Offer

### Export an OSGi service

**When.** You have, or write, an ordinary OSGi service and want it to be
callable from another framework or from TypeScript. The first choice for
Java: there is no document to write and no code to generate.

**Say it on the component:**

```java
@Component(property = {
		"service.exported.interfaces=*",
		"service.exported.configs=fennec.rest",
		"ddsr.provider.name=weather" })
public class ForecastComponent implements Forecast {
```

**Configure the node** once, for everything it exports:

```json
"org.eclipse.fennec.services.rsa.provider": {
  "broker.url": "http://broker:8887/ddsr/rest",
  "registry.name": "weather",
  "http.port": 8085,
  "context.path": "services",
  "public.url": "http://weather.example.com:8085/services",
  "import.policy": "manual"
}
```

`public.url` is the address *consumers* dial. The derived one names
`localhost`, which is right on one machine only. `import.policy=manual` is
for a node that only offers. The two are easily confused: `policy` is about
exporting, `import.policy` about importing.

**See that it works.** The log says `[DDSR] exported …` and `[DDSR]
announced Forecast as …`, and the broker lists it:

```bash
curl "http://broker:8887/ddsr/rest/references?interface=Forecast"
```

**Good to know**

- Every operation of a derived contract is a `POST`, reading ones too. A
  gateway rule that allows only `GET` for readers does not work here; use
  [roles](SECURITY_SETUP.md#say-who-may-call), or a document that binds the
  operation to `GET`.
- Because a `POST` may have been carried out, it is not repeated after a lost
  answer ([what a caller learns](TROUBLESHOOTING.md#what-a-failed-call-means)).
- Plain arguments travel in the query and so appear in access logs. A secret
  or a long text belongs in a model object, or goes over a messaging broker.
- Properties of the service that are not private travel with it, and a
  consumer can filter by them.
- An exception reaches the caller with its message only if the interface
  declares it, or the node names its class in `failures.told`. Otherwise the
  caller is told a number, and the log of the node has the reason under it.
- Imported services are not exported again. Who wants to pass one on offers a
  service of its own that calls it.
- A service without a `@RolesAllowed` on its interface is open to everybody
  who reaches the port, whatever issuer the node names.

More: [Remote Service Admin](RSA.md).

### Offer over MQTT or AMQP

**When.** The provider is not reachable over HTTP (a device behind a NAT, a
container without a published port), or a messaging broker is what the nodes
have in common anyway.

```java
"service.exported.configs=fennec.mqtt"
```

```json
"org.eclipse.fennec.services.rsa.provider": {
  "broker.url": "http://broker:8887/ddsr/rest",
  "registry.name": "devices",
  "export.flavors": ["fennec.mqtt"],
  "discovery.flavor": "fennec.rest",
  "import.policy": "manual",
  "mqtt.url": "ssl://mqtt.example.com:8883",
  "tls.keystore": "/etc/fennec/tls/devices.p12",
  ".tls.keystore.password": "$[env:KEYSTORE_PASSWORD]",
  "tls.truststore": "/etc/fennec/tls/truststore.p12",
  ".tls.truststore.password": "$[env:TRUSTSTORE_PASSWORD]"
}
```

The node still talks to the registry over REST, so it needs `broker.url` as
well. `discovery.flavor=fennec.rest` says that it hears the registry's events
there too; without it the node expects them on the messaging broker, which
publishes them only [if the broker does](#events-over-a-messaging-broker).
For AMQP it is `fennec.amqp` and `amqp.url`.

**Over several transports at once** the node lists them
(`"export.flavors": ["fennec.rest", "fennec.mqtt"]`), and so does the
service in `service.exported.configs`. There is then one implementation per
transport, `…-rest` and `…-mqtt`.

**Good to know**

- `mqtt.url` is announced to every consumer. It must be reachable for them
  and never contains a user or a password.
- The caller learns the channel from the announcement. Who may read and write
  which topic is the messaging broker's business
  ([Protect topics](SECURITY_SETUP.md#protect-topics)).
- A connection that fails 100 times in a row gives up, and what was served
  over it is withdrawn. A node nobody restarts says
  `"reconnect.max.attempts": 0`.

More: [Transports](TRANSPORTS.md), [RSA](RSA.md#two-transports-and-splitting-them).

### Serve a contract document

**When.** The contract comes first, as a model document that both sides
agreed on, or its REST side has to look a certain way: paths, verbs, status
codes, headers. Any OSGi service whose methods have the names of the
operations can serve it.

```json
"org.eclipse.fennec.services.provider.rest~payment": {
  "ddsr.contract": "Payment",
  "service.filter": "(ddsr.contract=Payment)",
  "model.bundle": "com.example.payment",
  "model.entry": "OSGI-INF/payment-api.xmi",
  "publish": true,
  "public.url": "http://payment.example.com:9090",
  "broker.url": "http://broker:8887/ddsr/rest"
}
```

The same with `…provider.messaging~payment` and `messaging.broker` serves it
over MQTT or AMQP. With `publish` the node also needs a configured client
([setting it up](CLIENT_FRAMEWORK_GUIDE.md#setting-up-the-java-client)).

**Good to know**

- It is announced after it can be reached, and withdrawn before it cannot.
- A contract that demands a caller is served only if the configuration says
  how callers are checked, with `fennec.auth`
  ([Securing a setup](SECURITY_SETUP.md#4-a-provider-checks-tokens)).
- What the document may say is in [Contract rules](CONTRACT_RULES.md).

More: [Transports](TRANSPORTS.md#providerrest--serving-a-contract-with-no-generated-code).

### Serve a contract without a Java interface

**When.** Contracts are made at runtime: a bridge to another protocol, a
device that says what it can do. The service implements `OperationHandler`
(`org.eclipse.fennec.services.invocation`) and is called with the name of the
operation and the arguments by name. The document can come from a URL
(`model.url`) instead of a bundle. A `DeclaredFailure` with the code or name of
a declared error is that error to the caller.

More: [Transports](TRANSPORTS.md#providermessaging--serving-a-contract-over-a-messaging-broker).

### Offer services from code

**When.** How many services there are is known only at runtime: a bridge that offers
several per device, a tool that loads plug-ins. There is a component for none of them, so
the code does what a distribution does by itself. In this order:

1. **Contract.** Derive it from a Java interface with `JavaContracts`, or read it from a
   document. `ContractPins` pins the payload models. `BrokerCatalog.addCatalogEntry` puts it
   into the catalog; publishing does it as well.
2. **Flavor.** Say how it is reached. If the contract demands a caller, call
   `BearerSchemes.announce(flavor, issuer, audiences, jwksUri, scopeClaim)`. **Nobody does
   that for you here**, and without it such a contract is refused.
3. **Serve.** `MessagingDistribution.serve(flavor, service, name)` for MQTT and AMQP. It
   does not wait for the connection.
4. **Publish when it can be reached**: in `served.whenListening(…)`, with
   `client.provider().publish(self, implementation)`.
5. **On the way down** close the registration first, then what serves.

What describes the single device goes into the properties of the implementation. They can
be changed later on the same registration: change the model, then call
`registration.update()`. A consumer hears `MODIFIED` and keeps its binding.

**Good to know**

- `whenListening` is called again after every interruption. Publish once.
- `served.whenGivenUp` says that the connection does not come back. Withdraw then.
- Give each implementation a name that is the same after a restart, made from the serial
  number say. The registration of the run before is then taken over instead of standing
  beside the new one.
- If the services exist as OSGi services anyway, [export](#export-an-osgi-service) them
  instead: a service registered at runtime with `service.exported.*` needs none of this.

### Offer from TypeScript

**When.** The provider is a Node process. An object with one method per
operation is enough; `restDispatcher` maps requests to it, `MqttOperationServer`
does it for MQTT and AMQP.

```ts
await client.catalog.ensureEntry(contract);
const registration = await client.provider.publish(provider, implementation);
attachShutdownHooks(client, { afterClose: () => closeServer(server) });
```

**Good to know.** Serve first, then publish. On the way down withdraw first,
then stop serving; `attachShutdownHooks` does that. Catch what the dispatcher
rejects with, an unhandled rejection ends a Node process.

More: [Client framework](CLIENT_FRAMEWORK_GUIDE.md#serving-a-contract-in-typescript),
[the payment example](EXAMPLE_PAYMENT.md).

### Offer from behind a gateway

**When.** Consumers do not reach the node directly: a reverse proxy, a port
mapping, a path prefix.

- **State the public address.** `public.url` is what consumers dial, with the
  prefix the gateway adds. The node then does not compare it with what it
  serves.
- **The same for the broker**: `DDSR_PUBLIC_URL` is the address it announces
  for its own contracts (`Tags`, `Conditions`, the catalog). A client calls
  them on *its* `broker.url`, with the announced path, so the path has to be the
  same inside and outside; host and port may differ.
- **An HTTP server of your own**: with `"manage.http": false` the role writes
  no HTTP configuration. Then `public.url` is required, and `http.id` has to be
  the id of the HTTP service the whiteboard runs on.
- **The gateway has to pass on** the `Authorization` header, and streams
  without buffering them. A stream sends a comment after 5 seconds of silence at the latest,
  so an idle timeout above that is safe.
- A gateway that ends TLS with client certificates hands them on in a header
  ([behind a gateway](SECURITY_SETUP.md#behind-a-gateway)).

### Answer later, stream, broadcast

| Your method returns | The caller gets |
| --- | --- |
| `Promise<T>`, `CompletionStage<T>`, `Future<T>` | one answer, later |
| `PushStream<T>`, `Flow.Publisher<T>` | values as long as it listens; leaving ends the source |
| the same with `@Broadcast`, without arguments | values from one source every listener shares |

**Good to know**

- A method that may take more than a few seconds should return a promise: over
  REST a blocking one holds a thread of the server.
- A slow reader holds a stream back. Nobody holds back a broadcast; its
  contract says what a slow listener loses (`FAIL`, `DISCARD_OLDEST`, `BLOCK`).
- A stream as an argument is refused.
- Subscribing twice asks the service twice, except for a broadcast.

More: [RSA](RSA.md#methods-that-answer-later),
[limits](TRANSPORTS.md#how-long-a-call-may-take-and-how-many-streams-may-be-open).

### Replace a version

**When.** A new version of an implementation comes while consumers use the old
one. The new one names the old one in `replaces` and the policy says what
happens then:

| `updatePolicy` | The old version |
| --- | --- |
| `EVERGREEN` | stays until it is withdrawn |
| `DEPRECATE_AND_DRAIN` (default) | is not found any more, and goes when the last consumer let go |
| `HARD_CUTOVER` | goes after `cutoverGraceMillis` (30 seconds unless said) |

Without `replaces`, a publish under the same name and version replaces the
running one at once, and one under another version stands beside it.

**Good to know**

- Draining waits for consumers with a session. A node of an RSA role has none
  unless it sets `session.interval.seconds`; the default there is `0`.
- Consumers move over by themselves only with `greedy.rebind`
  (`greedyRebind` in TypeScript). Otherwise they hear `UPGRADE_AVAILABLE` and
  stay until the old version is gone.
- A broker restart forgets a drain under way. Nothing is retired by accident,
  the old version then stays.

More: [Update policies](UPDATE_POLICY.md#11-implementation-status-2026-09-15-issue-45).

### Change a contract

A contract is identified by its name and a fingerprint of its content
([Fingerprints](FINGERPRINTS.md)). A changed one is another contract, and the
broker holds both side by side.

- **Nothing to clean up first.** The provider announces the new contract, the
  old one stays in the catalog until an administrator removes it.
- **A consumer that looks up by name** finds implementations of either. An
  added operation does not disturb it; one that was removed or changed fails
  when it is called.
- **A consumer that insists** passes the fingerprint to the lookup and finds
  only what is exactly its contract. Generated TypeScript stubs do.
- **"Ambiguous" (code 203)** means that somebody named a contract by its name
  only while there are several. Name the fingerprint.
- **Removing** one needs `service-admin` and is refused (code 200) while
  something serves it:
  `DELETE /catalog/{name}?fingerprint=sd1:…`.
- What changes the fingerprint: names, types, order and optionality of
  parameters, results, declared errors, required roles, pinned payload models,
  operation properties. What does not: descriptions, tags, whether an
  answer comes later.

## Use

### Bind a remote service

**When.** The caller is an OSGi component and the interface is on its
classpath. The first choice for Java.

```json
"org.eclipse.fennec.services.rsa.consumer": {
  "broker.url": "http://broker:8887/ddsr/rest",
  "registry.name": "dashboard",
  "consumer.id": "dashboard",
  "import.interfaces": ["com.example.Forecast"]
}
```

```java
@Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC)
private volatile Forecast forecast;
```

The node looks for an interface once somebody waits for it and
`import.interfaces` names it, with its full name or with its package as
`com.example.api.*`.

**See that it works.** `[DDSR] … is wanted here — watching for Forecast`, then
`[DDSR] imported … as [com.example.Forecast]`.

**Good to know**

- **Keep such references dynamic.** A provider that restarts is another
  registration and another service here.
- **There is not the same as reachable.** A provider that vanished without a
  word stays imported until the registry notices, about a minute with the
  default heartbeat. Catch `DdsrException`, and decide what to show meanwhile.
- **The calls survive the broker.** Without it nothing new is found, what is
  imported keeps working.
- **Never call from `activate`.** The first call may wait for a connection on
  a thread that Declarative Services needs. Start a thread of your own.
- Interfaces below `org.osgi`, `jakarta`, `javax`, `org.eclipse.emf` and
  `org.eclipse.fennec.services` are never imported.
- **State `import.interfaces` on every node that imports.** Without it the node asks the
  registry for every other interface a component waits for, also for one that is meant only
  for the inside of the application, and warns of it at the start. Who offers a service of
  that name is asked nowhere, `service-provider` is enough. A node that imports nothing sets
  `import.policy` to `manual`.
- **An interface that is missing in the list** is never found, and only a line at FINE says
  so. A new remote interface needs a new entry.
- A reference that has to be served from this framework though its interface is on the list
  says so: `target = "(!(service.imported=*))"`.
- **After a restart a node may import itself for a moment**: the registry still has the
  registration of the run before, and to the new run it is somebody else's. A component
  that must not call itself uses the same target.

### Choose an implementation

**When.** Several nodes offer the same contract. The public properties of an
exported service are on the imported one:

```java
@Reference(target = "(region=eu)")
private Payment payment;
```

In Java code and in TypeScript the filter is the second argument of the
lookup, and the broker evaluates it: `find("Payment", "(region=eu)")`. Beside
the provider's own properties a filter can use `ddsr.provider.name` and
`ddsr.implementation.name`. The order in which several are found says
nothing.

**Good to know.** Names below `ddsr.`, `fennec.`, `service.` and everything
that sounds like a secret do not travel. To choose by category instead of by
property, use [tags](TAGS_USE_CASES.md).

### Look up and call in Java

**When.** The caller has to decide itself which implementation it calls, or
there is no Remote Service Admin.

```java
Optional<ServiceLocator> found = client.consumer().findFirst("Payment", "(region=eu)");
Payment payment = proxies.newProxy(Payment.class, found.orElseThrow());
```

A lookup without a hit is an empty answer and no error. The proxy follows its
service: when that goes, the next call binds to another one.

More: [Client framework](CLIENT_FRAMEWORK_GUIDE.md#looking-up-and-calling).

### Call from Node

```ts
const client = DdsrClientImpl.create({
  brokerUrl: 'http://broker:8887/ddsr/rest',
  flavorPlugins: [new RestFlavorPlugin()],
});
const payment = await client.consumer.findOne('Payment');
await payment?.invoke('charge', { amount: 12.5, currency: 'EUR' });
```

A client finds only what its plugins can call. For MQTT add
`new MqttFlavorPlugin()` from `@ddsr/transport-mqtt`, for AMQP one with
`{ protocol: 'AMQP' }`.

### Call from a browser

**When.** A web page calls services with the signed-in user's token. The
client is the same as in Node. What differs:

- **Same origin.** Neither the broker nor a node sends CORS headers. Put both
  behind the gateway the page comes from, and let `DDSR_PUBLIC_URL` and the
  nodes' `public.url` name that gateway.
- **Create the client after the sign-in.** `consumerId` has to be the name in
  the token, and the token is what the broker checks it against. A client that
  was created before is refused its session (code 231, `403`).
- **The user is the caller.** `tokenSupplier` hands out the page's current
  token. The user needs the role `service-consumer` to look anything up, and
  the roles of the contracts it calls.
- **Audiences.** The broker expects a token for itself, a provider one for the
  provider. `tokenSupplier.token(audience)` is asked for either.
- **Node's built-ins.** The packages import `node:crypto`, `node:http`,
  `node:https` and `node:stream`, for fingerprints, for serving and for client
  certificates. A bundler has to replace them; hashing needs a real SHA-256.
- **REST only.** For services on a messaging broker, see the next entry.

### Call without knowing the contract

**When.** A gateway, a console or a rule engine calls what it finds. The
contract tells it which operations there are, and it calls them by name:

```java
ServiceLocator found = client.consumer().findFirst(contract, null).orElseThrow();
FlavorKind kind = found.implementation().getFlavors().get(0).getKind();
Object answer = invokers.invokerFor(kind).invoke(found, operation, Map.of("node", "17"));
```

`invokers` is the service `InvokerProvider`; it answers `null` for a transport
this node does not have. In TypeScript it is `locator.invoke(operation, args)`.

**Good to know**

- Classes of payloads are not needed: the client fetches the models a
  contract pins from the broker ([Payload models](#payload-models)).
- **Who is the caller?** The gateway's node, not its user. It has to check
  itself what the user may do. For that a contract can carry properties on its
  operations, which Fennec Services passes on and does not enforce.
- This is also how a page reaches a service on a messaging broker: it calls the
  gateway over HTTP, and the gateway calls over MQTT.
- Tell the three kinds of failure apart
  ([table](TROUBLESHOOTING.md#what-a-failed-call-means)): a provider that is
  away is a `503` to your caller, one that did not answer a `504`, and a refusal
  of the service is the service's own word.

### Follow a service

```java
AutoCloseable listening = client.consumer().addServiceListener("Payment", null,
		event -> LOG.info(event.getType() + " " + event.getReference().getId()));
```

```ts
const stop = client.consumer.addServiceListener('Payment', undefined,
  event => console.log(event.type));
```

A listener hears of changes. What is there already, it learns from a lookup:
listen first, then look up. After an interruption the client compares and
tells what was missed. The filter argument is not evaluated yet.

More: [Eventing](EVENTING.md). To act only when several things are there, use a
[condition](CONDITIONS_USE_CASES.md).

### Call an endpoint with an API key

**When.** The registry describes an endpoint that is no Fennec Services node
and wants a key. The key is the caller's configuration, never part of a
document:

```json
"org.eclipse.fennec.services.client.rest.apikey~petstore": {
  "host": "https://petstore.example.com",
  "scheme": "api_key",
  ".key": "$[env:PETSTORE_KEY]"
}
```

`host` decides who sees the key. `*` shows it to everybody that offers such a
scheme and is logged as a warning. In TypeScript it is the plugin's
`apiKeys: (host, scheme) => key`.

## Compose a node

### Use what you offer yourself

A service that this framework serves is called directly, without the network.
That needs no configuration. The role check, the copies of model objects and
the declared errors are the same as over the network.

**Good to know.** An operation that demands a caller is called locally only if
the node has an identity to be checked, by the configuration
`org.eclipse.fennec.services.security.identity`; otherwise the call takes the
network as before. In TypeScript, `local: false` switches it off.

More: [Client components](CLIENT_COMPONENTS.md#calling-a-service-this-framework-serves-itself-local).

### Several nodes in one framework

**When.** One framework has relationships that do not share their identity,
their transport or their moment of starting. The usual case: it serves over
REST from the start, and calls devices over MQTT with a client certificate that
arrives later.

```json
"org.eclipse.fennec.services.rsa.provider~portal": {
  "broker.url": "http://broker:8887/ddsr/rest",
  "registry.name": "portal",
  "http.port": 8085,
  "client.id": "portal"
},
"org.eclipse.fennec.services.rsa.consumer~devices": {
  "broker.url": "http://broker:8887/ddsr/rest",
  "registry.name": "portal-devices",
  "client.id": "portal-devices",
  "import.flavors": ["fennec.mqtt"],
  "discovery.flavor": "fennec.rest",
  "mqtt.url": "ssl://mqtt.example.com:8883",
  "tls.keystore": "/run/portal/devices.p12"
}
```

A node exists as long as its configuration does. So the application writes the
second one when the certificate is there and deletes it when it goes. Nothing
tries to connect before, and the first node notices nothing.

**Good to know**

- As soon as there are two, every one needs a name.
- Each needs an account of its own. Two nodes with one consumer id take each
  other's session.
- Your own references to `DdsrClient`, `ServiceProxyFactory` or
  `RemoteConditions` have to say whose: `(fennec.node=devices)`.
- One node runs the HTTP server, one verifies tokens.
- For a renewed certificate, give the new key store a new file name and
  update the configuration ([renewal](SECURITY_SETUP.md#renew-a-certificate)).

More: [RSA](RSA.md#several-nodes-in-one-framework).

## Run

### Run a broker

```bash
docker run -d -p 127.0.0.1:8887:8887 -v ddsr-broker-data:/opt/services/data \
  -e DDSR_AUTH_MODE=none docker.io/eclipsefennec/emf.services:broker-snapshot
```

That is an open broker for development, reachable from this machine only. The
image is secured unless told otherwise; the way to a secured one is in
[Securing a setup](SECURITY_SETUP.md).

**Good to know**

- **Three addresses, three meanings.** `DDSR_PUBLIC_URL` is what clients dial.
  `DDSR_JWT_ISSUER` is a name that has to be spelled exactly as in the tokens,
  usually the public address of the identity provider. `DDSR_JWT_JWKS_URI` is
  where the *broker* fetches the keys, and may be an internal address.
- **Keep the volume.** It holds registrations, their owners, tags, conditions
  and payload models.
- **Before you run one without authentication**, look at which address it
  listens on: `ss -ltnp | grep 8887`. `DDSR_HTTP_HOST` binds it to one.
- It is ready when `fennec.services.ready` holds
  ([Conditions](CONDITIONS.md#ready)); that its port is open says less.
- One broker is one registry. There is no cluster of them.

More: [Deployment](DEPLOYMENT.md) with every variable.

### Events over a messaging broker

**When.** Many clients, or clients that hold a connection to the messaging
broker anyway. `DDSR_MQTT_URL` (or `DDSR_AMQP_URL`) at the broker publishes the
events there, beside the event stream over HTTP. A node hears them with
`"discovery.flavor": "fennec.mqtt"` and `mqtt.url`.

**Good to know.** Lookups, publishing and sessions stay on REST, and so do the
changes of [conditions](CONDITIONS.md#listening) and [tags](TAGS.md#changes).

### Payload models

**When.** Operations take or return EMF objects. A provider hands its packages
to the broker with the contract, and a consumer that does not have them
fetches them. In Java both happen by themselves.

**Good to know**

- The contract pins the exact version. A provider whose package differs from
  the one pinned is stopped with an error instead of being misread later.
- An operation that takes or returns any `EObject` does not say which packages
  travel. List them in the contract's `models`: the Java client hands in each one
  its node has, and consumers fetch them. A package that is missing there cannot
  be read by a consumer that does not have it.
- `DDSR_MODELS_STRICT=true` refuses contracts that pin nothing. The contracts
  `Tags` and `Conditions` are refused then as well.
- A model above 1 MiB needs `DDSR_MODELS_MAX_BYTES`.
- An organisation that releases its models in a Model Atlas makes that the
  source ([Deployment](DEPLOYMENT.md#payload-models-from-a-model-atlas)).

More: [Client framework](CLIENT_FRAMEWORK_GUIDE.md#payload-models-in-java).

### Watch a node

`BrokerRuntime` and `ClientRuntime` say what a node holds: registrations,
sessions, listeners, and the state of every connection to a messaging broker.
They are OSGi services with a change count, meant for a health check or a
console. A link in state `gave-up` is a node that needs a restart.

#### Can I be reached?

`serving … over MQTT` in the log says that a service is set up, not that the connection
stands. A container that calls itself healthy because of it gets no calls. Ask instead:

- **Over a messaging broker**: every connection is a service `LinkState`, whose property
  `fennec.link.state` is `connected` when it works. `connecting` and `reconnecting` are not
  ready yet, `gave-up` is not alive any more. That is the difference between a readiness and
  a liveness check.
- **Announced**: `ClientRuntime` lists what this node published, with `live` and the reason
  of a `failure`.
- **From outside**: the lookup at the broker names it.

More: [Runtime services](RUNTIME.md), [Telemetry](TELEMETRY.md).

## An example of a whole setup

An application platform that puts most of this together:

| Part | Use cases |
| --- | --- |
| a broker behind the gateway, secured with tokens, its first conditions given by the deployment | [Run a broker](#run-a-broker), [Given conditions](CONDITIONS_USE_CASES.md#give-the-first-conditions-with-the-deployment) |
| the platform's server: exports identity, app store and settings over REST | [Export](#export-an-osgi-service), [behind a gateway](#offer-from-behind-a-gateway) |
| its web pages: call these services with the user's token | [Browser](#call-from-a-browser) |
| its second node: calls what the apps offer over MQTT, once it has a certificate | [Several nodes](#several-nodes-in-one-framework) |
| apps in containers, each with an account and a certificate of its own | [Offer over MQTT](#offer-over-mqtt-or-amqp), [Protect topics](SECURITY_SETUP.md#protect-topics) |
| pages that reach the apps through the platform | [Without knowing the contract](#call-without-knowing-the-contract) |
| apps that start only when the platform and what they need are there | [Start in order](CONDITIONS_USE_CASES.md#start-applications-in-order) |
