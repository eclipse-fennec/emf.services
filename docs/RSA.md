# Remote Service Admin

OSGi has a specification for making a service in one framework usable
in another: Remote Service Admin, chapter 122. Fennec Services
implements it on top of the registry described in
[Overview](OVERVIEW.md).

The point is what you *do not* write. An ordinary OSGi service, with
one property added, becomes callable from another framework. No
contract document, no generated stubs, no IDL.

## The smallest example

In the exporting framework:

```java
@Component(
        service = Greeter.class,
        property = {
                "service.exported.interfaces=*",
                "service.exported.configs=fennec.rest"
        })
public class GreeterImpl implements Greeter {
    public String greet(String who) {
        return "Hello, " + who + "!";
    }
}
```

In the importing framework:

```java
@Reference
private Greeter greeter;
```

That is the whole of it. `service.exported.interfaces=*` is the
specification's way of saying "export me"; `service.exported.configs`
names the flavor. The contract for `Greeter` is derived from the Java
interface by reflection (`…services.derive`), published to the broker,
and found again on the other side.

One optional property is worth adding in practice:
`ddsr.provider.name` gives the registration a name you will recognise
in the broker's catalogue instead of a generated one.

`…examples.rsa` and `…examples.rsa.consumer` are exactly this example,
runnable.

### Methods that answer later

A method may return `org.osgi.util.promise.Promise`,
`java.util.concurrent.Future`, `CompletionStage` or `CompletableFuture`
— the holder types of the `osgi.async` intent (Remote Services §100.6),
which every distribution provider here promises:

```java
public interface Greeter {
    String greet(String name);
    Promise<String> greetLater(String name);
}
```

- **To the contract it returns what the holder holds.**
  `Promise<String>` is a string, exactly as `String` is, with
  `delivery="PROMISE"` on the return value: the contract says that the
  answer is an event, for whoever generates code from it or sets a
  timeout. It does not change the contract's identity — `PROMISE` is
  not part of the fingerprint — so a provider may answer later while
  its consumer reads synchronously, and the other way round.
- **The proxy returns the holder at once** and asks the transport for
  the call in the way that does not wait. The holder fails with the
  exception a synchronous call would have thrown; a declared error is
  the class the method declares for it.
- **A provider is answered when its holder settles.** Over a messaging
  broker the dispatch returns immediately, so a slow call no longer
  holds up the calls behind it on the same subscription. Over REST the
  request thread waits — an HTTP request is answered once.

What a call occupies while it waits depends on the transport. **Over a
messaging broker, nothing**: the request is published, the answer is
delivered, and the holder settles on the thread that brings it — no
thread of the consumer waits, for the connection, the hand-over or the
answer. **Over REST, one thread** of the proxy factory until the
response is there; the HTTP client underneath waits. A transport of
your own gets this by implementing `ServiceInvoker.invokeAsync`; the
default makes the synchronous call on a thread it is given.

The example's `Greeter.greetLater` is this, and the harness runs it
over MQTT and AMQP.

### Streams

A slot may be a stream: any number of values, one after the other, over
time. In the model that is `delivery="STREAM"` on a return value or on
an argument (`Parameter.delivery`), and a derived contract says it for a
method that returns or takes an `org.osgi.util.pushstream.PushStream<T>`
or a `java.util.concurrent.Flow.Publisher<T>`:

```java
PushStream<Double> readings(String sensorId);        // the provider streams to the caller
void feed(String sensorId, PushStream<Double> in);   // the caller streams to the provider
```

A stream is another exchange than a list of the same type and therefore
another contract: `STREAM` is part of the fingerprint.

**A stream a service returns travels over every transport.** Over REST
it is the answer to the call as Server-Sent Events, one event per value
([the wire](WIRE_FORMAT.md#a-stream-over-rest)): the caller ends it by
closing the connection, and TCP holds the provider back while the
caller reads slowly. Over a messaging broker, MQTT and AMQP alike, it
travels in a **duplex session** of Gecko Messaging: the call
opens it, the provider accepts it, and every value is one message of
the session until the stream is over
([the wire](WIRE_FORMAT.md#a-stream-as-the-answer)). On the other side
the proxy hands back a stream of the type the method declares —
`PushStream<T>` (the Push Stream bundle is then needed in the launch;
the SDK imports it optionally) or `Flow.Publisher<T>` — and opens the
session when the stream is consumed: a terminal operation on the
`PushStream`, `subscribe` on the publisher. A failure, a declared error
included, ends the stream as its error.

**A caller that leaves stops the stream at its source.** Closing the
`PushStream`, cancelling the subscription or leaving a `for await` in
TypeScript closes the session, and the provider's stream is closed with
it. Both sides keep the session alive with pings within its lease (10 s
by default); a side that hears nothing for a lease ends it. So a caller
that goes away without a word — a crash, a lost network — is noticed
too, and a slow stream lives on as long as both sides are there.

A service that streams is called over the first flavor it announces
whose transport carries streams — REST and messaging both do now.

What is refused, with the slots named, rather than accepted and failing
on the first call: **a stream as an argument**, on every transport: the
session can carry it, and nothing here sends one yet
([#248](https://github.com/eclipse-fennec/emf.services/issues/248)).

The same holds for a contract document served by the generic REST or
messaging distribution.

Limits worth knowing before you build on it:

- **A slow consumer holds the provider back.** The consumer grants the
  provider credit — as many values as its buffer holds — and grants
  more as its application takes them; the provider sends only within
  the credit and holds the service's stream otherwise. A Java consumer
  grants its receive buffer, a TypeScript one its `streamBuffer` (256
  values by default; the test in the harness reads thirty values
  through a buffer of four). A consumer that would rather skip values
  than slow the source down says so: `policy: 'DISCARD_OLDEST'` in
  TypeScript, and then grants no credit and keeps the latest.
- **A session stays in the trees a broker's ACL is written for**: the
  caller listens in its reply subtree where the flavor names a reply
  tree, the provider below the operation's request channel
  ([Security](SECURITY.md)). A flavor that names no reply tree gets a
  channel the messaging library generates.

#### A stream every receiver shares

Some streams have one source and many listeners at once — readings,
prices, a live ledger. Calling once per listener would run the source
once per listener, and holding the source back for the slowest would
slow down everyone. For these the contract says `BROADCAST`
([#252](https://github.com/eclipse-fennec/emf.services/issues/252)), and
a Java interface says it with `@Broadcast`:

```java
@Broadcast(overflow = "DISCARD_OLDEST")   // org.eclipse.fennec.services.derive
PushStream<Integer> beats();
```

A broadcast is a return value of a method **without arguments**: it is
subscribed to, not called. The service is asked for the stream once, and
what it sends goes to every listener at the source's pace. There is **no
backpressure and no credit**: the source never learns how fast a
listener is. Each listener protects itself with a buffer of its own, and
the contract's **overflow policy** (`Parameter.overflow`) says what may
be lost when it is full:

| Policy | A listener that falls behind | For |
| --- | --- | --- |
| `FAIL` (default) | loses nothing: once it has taken what its buffer holds, its stream fails ("fell behind") and it starts over | postings, anything that must not be lost |
| `DISCARD_OLDEST` | skips: the oldest value it holds makes room for the newest — latest wins | readings, where only the current value counts |
| `BLOCK` | loses nothing and holds up its own delivery; a messaging broker may drop a listener that stays slow, and over REST it holds the source | rarely what you want |

The policy is part of the fingerprint: a contract that changes what a
listener may lose is another contract. A listener may make the policy
stricter, never looser.

How it travels:

- **over a messaging broker** the provider publishes every value on the
  operation's channel; a listener subscribes to it through Gecko
  Messaging's per-subscription buffer (`bufferSize`, `queuePolicy`). A
  Java listener's buffer is `broadcast.buffer` of the messaging invoker
  (256 values), a TypeScript one's the plugin's `streamBuffer.size`.
  TypeScript cannot hold up a single mqtt.js or amqplib subscription, so
  `BLOCK` fails there too.
- **over REST** the provider is the distribution point: every listener
  holds a connection, the service is asked when the first one comes and
  its stream is cancelled when the last one goes. The listener's buffer
  is on the provider's side of the connection (256 values).

The example's `Ticker` has all of this: `count` (`PushStream<Integer>`)
ends by itself, `forever` does not, and `beats` is a broadcast where
latest wins. The harness runs them over MQTT and AMQP — bound by
`@Reference` in a second framework and iterated by a TypeScript
consumer as an `AsyncIterable<number>` — and checks that the provider's
`forever` stops when each of the two callers leaves after three
numbers, that a Java listener hears fifty beats in a row, and that of
two TypeScript listeners at once the fast one hears every beat while
the slow one (a buffer of four, a tenth of a second per beat) skips to
the latest.

The one thing a consumer of a possibly remote service should not do is
call it from `activate`: the call waits for a connection and an answer
on a thread Declarative Services shares with others (see
[Transports](TRANSPORTS.md)). The example's consumers start a thread
of their own for it.

## How a node is configured

One configuration per role (#109). A node that serves:

```json
{
  "org.eclipse.fennec.services.rsa.provider": {
    "broker.url": "http://localhost:8887/ddsr/rest",
    "http.port": "9095",
    "context.path": "services",
    "registry.name": "my-node"
  }
}
```

A node that only consumes:

```json
{
  "org.eclipse.fennec.services.rsa.consumer": {
    "broker.url": "http://localhost:8887/ddsr/rest",
    "registry.name": "my-consumer",
    "import.interfaces": ["com.acme.api.*"],
    "consumer.id": "my-consumer"
  }
}
```

From that, a configuration component derives the individual
configurations for the client, the transports, the local registry, the
admin and the topology manager, in an order that brings them up and
takes them down safely. Before #109 a deployment wrote those nine by
hand and had to keep several of their values in agreement.

The REST whiteboard is configured for either implementation,
osgitech.rest with Jersey or SJRWS. The bundles of the launch decide
which one runs; the other configuration has no effect.

Two values are worth knowing about:

- **`public.url`** is derived from `http.port` and `context.path`
  unless you state it. State it when something sits in front of the
  node — a reverse proxy, a container port mapping — because then the
  address consumers should dial is genuinely not the one the node
  binds. The node then does not compare the two. It warns only when the
  derived address is not the one the whiteboard serves.
- **`policy`** and **`import.policy`** are `promiscuous` by default:
  export everything that asks, import everything anyone waits for. Set
  either to `manual` to do it yourself through the `RemoteServiceAdmin`
  service. A node that only provides sets `import.policy` to `manual`:
  it then looks nothing up at the broker for the services its own
  bundles wait for.
- **`import.interfaces`** names what a node may import: full names, or a
  package with everything below it.

  ```json
  "import.interfaces": ["com.acme.api.*", "com.other.Clock"]
  ```

  State it on every node that imports. Without it the node asks the
  broker for each interface a bundle waits for, also for one that is
  meant only for the inside of the application, and takes what is
  registered there; the log warns of that at every start. `*` says the
  same on purpose, without the warning. With a list, everything else is
  served from this framework only, whether it was asked for or reported
  by a discovery; an endpoint with several interfaces needs all of them on
  the list. What is taken off the list while the node runs is given back
  at once. The list opens nothing that belongs to the platform or to a
  part of a node ([below](#topology)), and it does not bind whoever calls
  `RemoteServiceAdmin` directly.

A setting that cannot work is refused with one message before anything is
written: `fennec.mqtt` without `mqtt.url`, `http.port` 0 without a
`public.url`, an `mqtt.version` other than 3 or 5, a
`broker.authentication` other than `token` or `certificate`, an entry of
`import.interfaces` that is no name. A
configuration type this project does not ship gives a warning, because
another bundle may bring it.

Rarely needed, all on the same PID:

| Property | Default | |
| --- | --- | --- |
| `default.version` | `1.0.0` | the version of a contract that names none; both roles |
| `public.host` | `localhost` | the host name in a derived `public.url` |
| `http.host` | `0.0.0.0` | the interface the node binds |
| `http.id` | `ddsrHttp` | ties the whiteboard to the HTTP service the node writes; matters only with several HTTP services in one framework |
| `manage.http` | `true` | `false` where something else configures HTTP and the whiteboard; then state `public.url` |

A node's **identity** is said in the same place — its client
credentials, and for a serving node the issuer it accepts:

```json
"org.eclipse.fennec.services.rsa.provider": {
  "...": "as above",
  "token.uri": "https://idp.example.com/realms/fennec/protocol/openid-connect/token",
  "client.id": "my-node",
  ".client.secret": "…",
  "scope": "ddsr-broker",
  "issuer": "https://idp.example.com/realms/fennec",
  "jwks.uri": "https://idp.example.com/realms/fennec/protocol/openid-connect/certs",
  "audiences": ["my-node"],
  "scope.claim": "realm_access.roles",
  "subject.claim": "azp"
}
```

From it the role derives the token supplier, the verifier and the
scheme the REST distribution names — the same issuer in all three — and
uses the client id as the consumer id unless one is said. The consumer
role takes the four client attributes only. Without them a node is what
it was: open, and calling without a token. See [Who may call](#who-may-call).

Against a broker in mode `mtls` ([Security](SECURITY.md) §7d) both
roles also take the node's **certificate**, and can prove themselves to
the broker with it while calls to providers keep their tokens:

```json
"org.eclipse.fennec.services.rsa.consumer": {
  "...": "as above",
  "broker.url": "https://registry.example.com:8443/ddsr/rest",
  "broker.authentication": "certificate",
  "tls.keystore": "/etc/fennec/tls/my-node.p12",
  ".tls.keystore.password": "…",
  "tls.truststore": "/etc/fennec/tls/truststore.p12",
  ".tls.truststore.password": "…"
}
```

The role derives them into the client's REST transport. Give the
certificate the CN of the client id, so the node is one name for the
broker and for the providers it calls; `broker.authentication` is
`token` unless said, and `certificate` without a key store is refused
before anything is written. Over MQTT the same key and trust store also
reach the node's MQTT connections — the invoker, the distribution's
connection and the event source — for a messaging broker that demands
a certificate; a REST-only node writes none of them.

### Several nodes in one framework

One role is one node: one client, one identity, one moment of starting
for everything the framework imports and exports. Where a framework has
relationships that share none of this, it holds several nodes (#397).
Each is the same role configuration under a name of its own:

```json
{
  "org.eclipse.fennec.services.rsa.provider~portal": {
    "...": "serves over REST, from the start",
    "flavor": "fennec.rest"
  },
  "org.eclipse.fennec.services.rsa.consumer~devices": {
    "...": "calls over MQTT, with a client certificate",
    "import.flavors": "fennec.mqtt",
    "discovery.flavor": "fennec.rest",
    "tls.keystore": "/etc/fennec/tls/devices.p12"
  }
}
```

A node exists exactly as long as its role configuration does. So a node
that has to wait for something — a certificate somebody hands over — is
a role the application writes when that something is there, and deletes
when it goes. Until then the framework has no invoker, no client and no
import for it, and so nothing that could try to connect without the
certificate. The other nodes do not notice either way.
`…examples.rsa.nodes` is this example; its `DevicesNode` is the
component that writes the role.

Everything a named role derives is a factory configuration of that name
with the property `fennec.node`, which Declarative Services puts on the
services. The references between the parts of a node select by it, so no
node binds a part of another.

What to know:

- **Several nodes means every node has a name.** Declarative Services
  gives a component either its one configuration or factory
  configurations. A named role beside an unnamed one, or beside a
  handwritten configuration of a component it derives, therefore writes
  nothing and says so (`wrote nothing: … cannot stand beside …`). A
  framework with one node needs no name.
- **One role per node.** A provider imports as well. A second role with
  the same name, or with a name that differs only in a character other
  than a letter, a digit, `-` or `_`, is refused (`belongs to the role …
  already`). Every derived configuration says in `fennec.derived.by` which
  role wrote it; after a crash the role takes its own up again and removes
  those of a role that no longer exists.
- **Each node is a participant of its own at the broker**, with its own
  consumer id and session. Two nodes must not share a consumer id, and
  so no OAuth client either, whose id is the default.
- **One node runs the HTTP stack.** A second one that serves over REST
  says `manage.http=false` and the `public.url` of that stack.
- **One node verifies tokens.** Two issuers in one framework are not
  supported.
- **Two nodes that import the same contract** each import it. The
  proxies differ in `service.imported.configs` where the nodes call over
  different flavors. An endpoint description of the local discovery goes
  to every node.
- **An application that references `DdsrClient` itself** says which node
  it means: `(fennec.node=devices)`.

Everything both roles accept is in the metatype, visible in any OSGi
console, on `RsaProvider.Config` and `RsaConsumer.Config`.

## The pieces

| Bundle | What it is |
| --- | --- |
| `…rsa` | the `RemoteServiceAdmin` itself, and two SPIs |
| `…rsa.distribution.rest` | serving an exported service over REST |
| `…rsa.distribution.messaging` | the same over a messaging broker: one provider for `fennec.mqtt` (#98) and one for `fennec.amqp` (#138), on one distribution |
| `…rsa.discovery.rest` | announcing and finding endpoints via the broker |
| `…rsa.discovery.mqtt` | the same, with the broker's events heard over MQTT |
| `…rsa.discovery.local` | endpoints declared in a bundle (122.6.2 XML) |
| `…rsa.topology` | deciding what gets exported and imported |
| `…rsa.config` | one configuration per role |

The topology components and the messaging connections require a
configuration (#391): without one nothing is exported or imported,
rather than everything until a `policy=manual` arrives. The role derives
them all, empty where there is nothing to say. A messaging connection it
has nothing to say about, and what is heard over REST, it leaves to the
setup where that states them itself. A node wired by hand
states `…rsa.topology` itself.

The two SPIs are the extension points. **`FlavorDistribution`** knows
how to serve a contract over one flavor; **`ServiceDiscovery`** knows
how to announce and find one. MQTT arrived as a second pair of these
and two configuration lines (#98), and the admin did not change —
which is what the SPIs were for.

An admin serves exactly one configuration type, named by
`remote.configs.supported`, and its distribution and discovery are
selected by target filter from its configuration. A node that exports
nothing says so, by pointing its distribution at the one that exports
nothing, rather than being left with a reference that finds nobody.

## Two transports, and splitting them

`fennec.mqtt` is the second configuration type. A service asks for it
the way it asks for anything:

```java
property = { "service.exported.interfaces=*",
             "service.exported.configs=fennec.mqtt" }
```

Calls then travel over MQTT: `<prefix>/req/<provider>/<contract>/<op>`
carries the call, `<prefix>/res/<provider>/<contract>/<consumer>/<call>`
carries the answer, both as CloudEvents with a `ServiceInvocation`
inside (#101). The two trees are separate so that a broker ACL can say
who may call and who may read — [Wire format](WIRE_FORMAT.md) has the
rules and a sketch of the ACL.

**Exporting, importing and announcing are three questions, and a node
answers each on its own** (#349). The role configuration takes
`export.flavors`, `import.flavors` and `discovery.flavor`, each falling
back to `flavor`:

```json
"org.eclipse.fennec.services.rsa.provider": {
  "export.flavors": ["fennec.mqtt"],
  "mqtt.url": "tcp://localhost:1883",
  "broker.url": "http://localhost:8887/ddsr/rest"
}
```

That node serves over MQTT and announces over REST — which is the
pairing that shows the two SPIs are really independent, and what the
harness runs as scenario I.

- **Export is distribution.** Every type in `export.flavors` gets its
  distribution and an admin of its own. A service that names several in
  `service.exported.configs` (or none) is exported once per admin: one
  endpoint, one announced implementation per flavor, named after it
  (`<provider>-<contract>-rest`, `…-mqtt`, `…-amqp`) so that the broker
  holds them side by side.
- **Import is invoker.** Every type in `import.flavors` gets an admin
  that imports it, and the client asks the broker for all of them and
  waits for an invoker of each. An admin for a type the node only
  imports binds the distribution that exports nothing, so calling over
  MQTT needs the messaging client in the launch, not the bundle that
  serves over it. What a node exports over says nothing about what it
  calls: a node that serves over REST and calls a service offered only
  over MQTT says

  ```json
  "org.eclipse.fennec.services.rsa.provider": {
    "flavor": "fennec.rest",
    "import.flavors": ["fennec.rest", "fennec.mqtt"],
    "mqtt.url": "tcp://localhost:1883"
  }
  ```
- **One admin per flavor** is what keeps a transport that goes from
  taking the others with it: each admin is a condition of its own, and a
  messaging connection that gives up (#297) withdraws only what was
  exported over it.

The harness runs both as scenario O: one Greeter exported over REST and
MQTT, a node importing over REST, and a node that hears the registry over
REST and calls over MQTT.

`fennec.amqp` is the third configuration type. A provider that serves
over AMQP and announces over REST says

```json
"org.eclipse.fennec.services.rsa.provider": {
  "export.flavors": ["fennec.amqp"],
  "amqp.url": "amqp://localhost:5672",
  "broker.url": "http://localhost:8887/ddsr/rest"
}
```

and a consumer `"flavor": "fennec.amqp"` with its own `amqp.url`. A
node whose one flavor is AMQP hears the registry's events over AMQP as
well: the same event transport as over MQTT, given an `amqp://` URL,
subscribed to the routing key `ddsr.events.#`. That needs a registry
that publishes there (`DDSR_AMQP_URL`, see
[Deployment](DEPLOYMENT.md)); where it does not, the node says
`"discovery.flavor": "fennec.rest"`. Calls travel to the topic exchange under
`ddsr.rpc.<provider>.<contract>.<op>`; the answer comes back on the
reply address of the protocol, in a queue only the caller can read, so
there is no reply tree and no ACL to write for it. A user and password
for the broker are not part of `amqp.url` — the URL is announced with
every export — but of the connection
([Transports](TRANSPORTS.md#providermessaging--serving-a-contract-over-a-messaging-broker)).
The harness runs this as scenario R.

**What a call is encoded in.** An exported interface has no contract
document that could say it, so the role may: `"encoding":
"application/json"` on the provider makes every call and answer of what
it serves over a messaging broker JSON instead of XMI. The consumer is
told nothing — it reads the encoding off the announced flavor. Both
launches need a resource factory registered for that content type;
for JSON that is emf.codec (`org.eclipse.fennec.codec`). A node that
has none refuses to write or read the document rather than falling
back to XMI. Scenario S of the harness is that call.

**How large a call may be.** A body is read up to 1 MiB and refused
above it (413 over REST). A node that takes larger models says so on
its role: `"max.body.bytes": 33554432` on the provider raises what its
exports read — over REST the request body, over a messaging broker the
call's document and what the connection carries. On either role it
raises what an answer may be that this node reads. Zero, the
default, leaves the megabyte
([Transports](TRANSPORTS.md#how-large-a-body-may-be)).

<a id="what-a-caller-learns-of-a-failure"></a>
**What a caller learns of a failure.** An exception in the `throws`
clause of the interface is part of the contract and keeps its message,
an unchecked one as well. Any other is the provider's own affair: the
caller is told a number, and the provider's log says why under that
number. A node whose services write undeclared exceptions for whoever
calls names their classes on the provider role, for all its exports:

```json
"failures.told": ["java.lang.IllegalArgumentException"]
```

Only the class itself counts, not one derived from it. Its message
reaches the caller, and the log gets one line without a stack. Libraries
throw these classes too, and their messages then go out as well; a class
of your own in the `throws` clause is the better answer. Adding it
changes the contract's fingerprint. A consumer that still has the old
interface finds the service all the same, it is looked up by its name.

**How long a call may take.** `reply.timeout.seconds`,
`connect.timeout.seconds` and `broadcast.buffer` on either role reach the
invoker that calls over a messaging broker, and mean what they mean there
([Transports](TRANSPORTS.md)). Left out or zero, the invoker's own
defaults apply (#394). On the provider role, `body.timeout.seconds` (60)
and `answer.timeout.seconds` (600, for a method that returns a `Promise`
or another holder) limit what it serves over REST
([Transports](TRANSPORTS.md#how-long-a-call-may-take-and-how-many-streams-may-be-open)).

**Which conditions a node waits for.** `"conditions": ["shop"]` on either
role follows these [conditions](CONDITIONS.md) at the broker: each is an
OSGi `Condition` in the framework while it holds, after
`fennec.services.ready`, which comes with them. The launch needs
`org.eclipse.fennec.conditions.client`. In a named node they carry
`fennec.node`, and each node asks through its own client. That goes over
REST whatever the node imports, because the broker serves `Conditions` in
no other way. Conditions a node needs for its start only go into
`start.conditions` and stay once they held (#414). Without either
attribute nothing is configured (#407). A
`Condition` service itself is not something to export: an imported one
would go with every interruption of the broker.

Three things the role configuration keeps in step, each of which is a
silent failure when done by hand:

- a node hearing over MQTT gets the event transport configured and its
  client pointed at it;
- a node serving over MQTT or AMQP gets no HTTP stack, because an
  export that answers on topics or routing keys needs no server;
- the client's `supported.flavors` follows what the node imports — not
  what it exports or hears over. A lookup filters by it, so a node that
  says REST is never shown a service reachable only over MQTT — and
  nothing reports that, because from the broker's side nothing went
  wrong. That is what `import.flavors` is for. The same list is
  written a second time as `invokers.target`, the condition the client
  waits on: there is no client before there is an invoker for each of
  those flavors.

## Topology

The topology manager decides *what* gets exported and imported; the
admin only does as it is told. Three of them ship:

- `ExportEverythingAsked` — exports every service carrying
  `service.exported.interfaces`
- `ImportWhatIsAskedFor` — watches for services somebody in this
  framework is waiting for, and imports those
- `ImportWhatIsDiscovered` — imports every endpoint discovery reports

Not every interface somebody waits for can be somebody else's service.
Interfaces of the platform (`org.osgi`, `org.eclipse.emf`, `jakarta`,
`javax` and the like) and of this project's own parts
(`org.eclipse.fennec.services`, `…conditions`, `…tags`) are never looked
up at the broker and never imported from a description; the log says so per
interface at FINE. What remains are
the interfaces of applications, the examples, and
`org.eclipse.fennec.conditions.client.api`. The references to services
that check a caller or hold a credential refuse an imported service on
their own as well; a component of yours that binds a `JwtVerifier`, a
`TokenVerifier` or a `TokenSupplier` should do the same, with
`target = LocalServices.TARGET`.

A service that asks to be exported before any admin exists is not
lost: when an admin arrives, it is offered everything that has been
waiting. The same holds for endpoints discovery reported early. That
was not true until recently, and it made the example export nothing at
all.

`ExportEverythingAsked` exports on a thread of its own, never on the
thread that registered the service or the admin. That thread may be
the one an export waits for: the REST admin comes up on the Jakarta
REST whiteboard's update thread, and serving a contract waits until
that whiteboard has deployed it. Exporting there waited for itself
(#164). An export that fails does not count as taken: its registration
is closed, and the same admin is asked again on its own (#338), after
one second, doubling up to thirty, until it works, the service or the
admin goes, or the service changes (which asks anew at once). When a
broker says that it is not ready yet, its answer sets the pause. If one
of several interfaces of a service fails, the others stay up in the
meantime.

**What the log says about it.** The first failure is one line at INFO,
with the reason and the time of the next attempt and without a stack
trace: a broker that is still starting is nothing to worry about. A
WARNING is written when the answer is a refusal, or when the same thing
has been failing for a minute. The stack trace is there at FINE. The same
goes for lookups and imports.

**The order in which things start does not matter.** A node that starts
before its broker comes up completely and asks again until the broker
answers. An admin that is replaced hands over: what it exported and
imported is exported and imported by the next one. A service that asks for
another configuration type, other interfaces or other intents while it is
exported is withdrawn and exported as it asks now; any other change of its
properties is an update, and the endpoint stays up.

**Properties travel with the service** (Remote Services 100.3). What an
exported service says about itself in public is on the imported one, so a
consumer can choose with `@Reference(target = "(region=eu)")`, and a change
arrives as a change. Left out are private properties (`.name`), those of
the framework, of Declarative Services and Configuration Admin
(`service.pid`, `component.*`, `*.target`, `felix.*`), names below
`ddsr.`, `fennec.`, `endpoint.`, `remote.` and `osgi.`, and everything whose
name speaks of a password, secret, credential or key. The values can be
texts, numbers (`Integer`, `Long`, `Short`, `Float`, `Double`), `Boolean` and
arrays or collections of texts; anything else is left out with a line at
FINE. The properties are part of the implementation's fingerprint (im1), so
a provider that starts to publish them changes its im1 once.

An exported service also gets a key of its own (`fennec.local`) and a
`LocalEndpoint` in its framework: a DDSR client there calls it directly
instead of over its transport, with the same role check and one trace
(#340, see [Client components](CLIENT_COMPONENTS.md)). RSA's own import
side does not need this — it already does not import its own exports.

An exported contract is announced against the catalog entry it is,
not against its name: the announcement refers to it as
`<broker>/catalog/{name}?fingerprint=sd1:…`, as `ContractAnnouncement`
does. After the interface gained an operation, the broker holds the
old and the new contract side by side, and a bare name was refused as
ambiguous (203) until the broker's state was thrown away (#338).

## Where imported proxies live

A proxy for an imported service is registered by an empty host bundle
(`ProxyHost`), not by the RSA bundle. Registering it from the RSA
bundle failed the framework's class-space check: the RSA bundle does
not, and should not, import the consumer's interface package.

## How much of the specification is satisfied

The OSGi Remote Service Admin TCK 8.1.0 runs green: **39 of 39**.
`org.eclipse.fennec.services.rsa.tck` is the launch,
`./itest/run-tck.sh` runs it. The broker runs outside the test.

Implemented and exercised by the TCK: export and import registrations
with `update`, endpoint descriptions and events, the listener contracts
of 122.6, the Event Admin topics of 122.7, and the capabilities that
declare which configuration types and policies this implementation
speaks.

## Who may call

A service says who may call it the way a JAX-RS resource does, with the
Jakarta security annotations on its interface ([Security](SECURITY.md)
§6):

```java
@RolesAllowed("ledger-reader")              // the contract's default
public interface Ledger {

    double balance(String account);         // ledger-reader

    @RolesAllowed("ledger-writer")          // this operation's own
    double record(String account, double amount);

    @PermitAll                              // anybody
    String version();
}
```

Nothing else changes in the service: it is exported and imported like
any other.

- **Export.** The derived contract carries the annotations as its
  requirements — `@RolesAllowed` as `scopes`, `@PermitAll` as an
  explicit open operation; `@DenyAll` is refused, since a contract
  cannot state an operation nobody may call. The REST distribution puts
  the node's bearer scheme (issuer, audience, JWKS) into the flavor and
  serves the endpoint behind the bearer filter; every operation is then
  held to its requirement — `401` without a token, `403` naming the
  missing role. The MQTT and AMQP distributions do the same since #347:
  the scheme goes into the messaging flavor, the importing node's token
  travels in the envelope of each call (the extension `bearertoken`),
  and the exporting node's dispatcher holds every operation to its
  requirement, with the refusal coming back as a `Diagnostic` with code
  `401`/`403`. A node without an issuer does not export a guarded
  contract at all, on any transport: refused, never served open.
- **Import.** The proxy is a plain `@Reference`. Every call carries the
  importing node's token (over REST in the `Authorization` header, over
  messaging in the envelope) — one of the provider's audience, asked for
  from the identity provider per target, so a token minted for the
  broker never reaches a provider. A guarded operation on a node without
  credentials fails with that reason rather than a bare `401`.
- **Intents.** A node with an issuer promises `fennec.bearer`; an
  endpoint carries it where its contract demands a caller, on both
  sides, so a consumer can filter for it. A service that asks for
  `fennec.bearer` in `service.exported.intents` without annotating gets
  a contract that demands an authenticated caller and nothing more.

Roles are whatever the verifier reads from the token: with
`scope.claim=realm_access.roles` they are Keycloak realm roles, so
`@RolesAllowed("ledger-writer")` and a realm role `ledger-writer` meet
without a mapping in between.

## Limits worth knowing

- **Endpoint permissions are not checked** (122.8): there is no
  `EndpointPermission` check, and `bundle.signer` is not among the
  properties of an admin's events.
- **Three flavors ship**, `fennec.rest`, `fennec.mqtt` and
  `fennec.amqp`, and a node may use one for serving and another for
  announcing — see
  [Two transports](#two-transports-and-splitting-them).
- **Calls carry the node's identity, not a user's.** An imported proxy
  calls with the importing node's own client credentials. Acting on
  behalf of a user — token exchange — is not built; see
  [Security](SECURITY.md) §6.
- **Intents are checked at export, not verified in flight.** A service
  asking for an intent the transport does not promise is not exported,
  which is the safe direction: a consumer relying on that intent would
  otherwise be told a lie. What nothing checks is that a transport
  promising `osgi.basic` actually behaves that way — only that it
  promised.
- **Several modelled arguments over REST** (#365) share one body, a
  `ServiceInvocation` document (see [Transports](TRANSPORTS.md)); a
  derived flavor no longer refuses them.
- **Arguments that are no models travel in the query** over REST, though
  the operation is a `POST`. They appear in access logs, and a long text
  meets the limit the HTTP server has for the request line. A method
  that takes a password or a long text belongs on a messaging type, or
  takes a model object.
- **A contract derived from a Java interface** covers what reflection
  can see. Generics beyond the simple cases, and anything depending on
  parameter names at runtime, are the places to look first when a
  derived contract is not what you expected.

## Read next

- [Transports](TRANSPORTS.md) — what REST needs configured
- [Fingerprints](FINGERPRINTS.md) — why an imported service may
  refuse a provider
