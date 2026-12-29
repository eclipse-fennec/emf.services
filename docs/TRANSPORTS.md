# Transports

What ships, and what a deployment has to tell it.

Three transports exist: REST with Server-Sent Events, MQTT and AMQP.
REST is the complete one — discovery, sessions, invocation and events.
MQTT and AMQP carry events, and invocation for a flavor that declares
it — over a messaging broker they are one transport, spelled two ways.
The broker itself is only reachable over REST.

## What a flavor says

Before the configuration, the model. A provider does not describe its
endpoint in a configuration file; it describes it in a **flavor**, and
the flavor travels with the registration.

**`RestFlavor`**

| Field | Meaning |
| --- | --- |
| `host` | `scheme://host[:port]`. Leave it out and the consumer takes the host from the reference. |
| `basePath` | required |
| `contentTypes` | empty means `application/json` is assumed |

Per operation, a `RestOperationFlavor`: the HTTP `method`, an optional
`path` (templates allowed), the `returnCodes`, and two kinds of
binding. A `RestParameterBinding` says where an argument travels —
`BODY`, `QUERY`, `HEADER` or `PATH` — under an optional `wireName`. A
`RestExceptionBinding` says which HTTP status a declared error
travels as.

A `PATH` value fills one segment, whatever it contains: it travels
encoded, a slash as `%2F` (which an HTTP server or gateway may refuse —
bind such a value as `QUERY`). It cannot be empty, `.` or `..`: the
caller is told before the call is sent, and a request without the value
is a `404` instead of the operation of the shorter path.

A request has one body. When a flavor binds **more than one** argument
to `BODY` (#365), the body is one `ServiceInvocation` document with an
`Argument` per value: the shape a call has over messaging, so models
and values of any kind fit, and a missing optional argument is simply
absent. The same goes for **one** body argument that holds several model
objects (typed by a class, `upperBound` other than 1). Both ends decide
this from the flavor and its operation alone (Java
`RestPlacement.bodyIsAnInvocation`, TS `bodyIsAnInvocation`); one body
argument with one model object keeps the wire it always had. A provider
older than this rule reads the document as if it were the argument; a
caller older than it could not send such a list at all. A model argument
no binding names is the body when it is the only one. A contract derived
for RSA binds every modelled argument to `BODY`, so an operation such as
`deleteObject(ObjectAddress, boolean, Precondition)` is exported over
`fennec.rest` as it is over messaging.

Several plain values as the **answer** are a `ServiceInvocationResult`
document in `application/xml` with one `ValueListProperty`, whatever the
flavor `produces`. A caller older than this rule gets the document
instead of the values; an answer of a provider older than it is text with
no fixed form, and a TypeScript caller hands that text over as it is.

What a flavor cannot carry is refused before anything is sent: a plain
value bound to `BODY`, a missing path value, and in TypeScript also `.`
or `..` as a path value (whatever parses the URL would take them out). A
request the provider cannot read - text that is not of the declared type,
a broken escape, a body that is no document - is a `400`. A call in
TypeScript does not follow redirects, because its arguments and its key
are meant for the address the provider announced.

### Declared errors

A contract names the errors an operation can raise, and may give each
a `code` as a property. That code is what the error is on the wire, on
every transport:

| | A provider raises it by | It travels as | The caller gets |
| --- | --- | --- | --- |
| REST | throwing a class named after the error, or returning a failing `Diagnostic` with the code | the status its `RestExceptionBinding` binds | the declared `ServiceException`, recognised by that status |
| MQTT, AMQP | the same two ways | the `Diagnostic` of the answer, carrying the code | the declared `ServiceException`, recognised by that code |

A messaging flavor has no exception binding and needs none: the
answer is a `ServiceInvocationResult` either way, and its `Diagnostic`
has room for the code. An error declared without a `code` cannot be
recognised over messaging, and one without a binding is a 500 over
REST.

In Java the caller gets a `DdsrServiceException` (`declared()` is the
`ServiceException`, `status()` the HTTP status or 0). A proxy from
`ServiceProxyFactory` throws it as the exception class the method
declares for that error — `catch (PersonNotFoundException e)` works,
and the `DdsrServiceException` is its cause. In TypeScript it is a
`DdsrServiceError`, which a generated stub turns into the class its
binding generates. Neither is a transport failure, so nothing retries
it.

Without bindings the older convention still applies: a single model
object is the body, anything else is a query parameter.

**`MessagingFlavor`** — one flavor for everything that travels over a
messaging broker, whichever protocol the broker speaks. Its `kind`
(`MQTT`, `AMQP`) and the scheme of its `brokers` say which; the
protocol decides how a channel is spelled and nothing about the shape
of the flavor.

| Field | Meaning |
| --- | --- |
| `brokers` | one or more broker URLs — `tcp://`, `ssl://` for MQTT, `amqp://`, `amqps://` (the virtual host as the path) for AMQP. Never with user or password: the flavor is announced to everyone |
| `channel` | the base channel for calls: a topic over MQTT, a routing key over AMQP. An operation is reached on `<channel>/<operation>` or `<channel>.<operation>` |
| `replyChannel` | where answers go. **Set:** a consumer listens on a subtree of its own name below it and names the exact channel in each call — a place a broker's ACL can be written against. **Empty:** the flavor names no place, and the consumer's connection provides a channel only it reads |
| `exchange` | the exchange calls are published to, where the protocol has exchanges (AMQP); empty is `amq.topic` |
| `defaultQos` | `AT_LEAST_ONCE` unless said otherwise; AMQP has no exactly-once and caps at 1 |

Per operation, a `MessagingOperationFlavor` may override `channel`,
`replyChannel` and `qos`.

## `client.rest` — talking to the broker over REST

Registers the four broker proxies (`BrokerCatalog`,
`BrokerImplementations`, `BrokerLookup`, `BrokerSessions`), a service
invoker and a proxy factory, all carrying
**`ddsr.broker.transport=rest`**, plus the SSE event source carrying
`ddsr.event.transport=rest`.

`org.eclipse.fennec.services.client.rest`

| Property | Default |
| --- | --- |
| `broker.url` | `http://localhost:8887/ddsr/rest` |
| `connect.timeout.millis` | `3000` |
| `read.timeout.millis` | `10000` — the longest silence, from the request to the answer and within it |
| `answer.timeout.millis` | `120000` — how long reading one answer may take in all; `0` is no limit. Not for event streams |
| `max.body.bytes` | `0` — the largest answer read ([below](#how-large-a-body-may-be)) |
| `broker.tokens.target` | `(fennec.tokens=none)` — which token supplier calls to the broker take their token from |
| `provider.tokens.target` | `(fennec.tokens=none)` — the same for calls to providers |

The two targets are how a node says whether it shows a token: both
references are mandatory, so a transport configured for
`(fennec.tokens=oauth)` exists only once that supplier does
([Client framework guide](CLIENT_FRAMEWORK_GUIDE.md#talking-to-a-secured-broker)).

The HTTP client does nothing on its own. **It follows no redirect:** a
`3xx` is a failure, and neither the call nor its credentials go to an
address the flavor did not name. **It sends a `POST` once:** a connection
that ends without an answer fails the call, because the provider may have
carried it out ([Client framework](CLIENT_FRAMEWORK_GUIDE.md#looking-up-and-calling)).

On Jersey, start the JVM with **`-Dsun.net.http.retryPost=false`**, as the
launches here do. The JDK's HTTP client otherwise sends a `POST` again by
itself when a connection ends. Without the option every `POST` travels in
chunks instead, an empty body where the operation has none, which the JDK
does not repeat; that costs up to two milliseconds per call, and of a
`401` only the status is left. SJRWS with its Apache client needs neither.

**The transport needs this configuration to exist at all** — an empty
one is enough for a node that takes every default. Without it there is
no transport and so no broker proxies and no client. That is on
purpose: a transport that started on defaults and was then given its
real target would be taken down and rebuilt, with everything above it.

`org.eclipse.fennec.services.client.rest.events`

| Property | Default |
| --- | --- |
| `flavors` | `REST` — what this consumer hears: events about services it can call (the broadcast is the same for everyone, #252) |
| `reconnect.seconds` | `3` — the first pause after a dropped stream, at least 1; doubled with every failed attempt up to 15 s (or this value, if larger) and shortened by up to a quarter at random. A changed `broker.url` or client is connected to at once |

It is required as well where a client hears over REST, and may be empty
(#391).

It needs a `jakarta.ws.rs.client.ClientBuilder` service in the
framework and a `ResourceSet` with `emf.name=services`.

The bundles accept Jakarta REST 3.1 and 4.0, so the stack below them is
the deployment's choice: Jersey (3.1), which is what our own launches and
the broker image carry, or an implementation of 4.0. What we use is in
both.

Note that `broker.url` is only the broker. The address of an actual
service call comes from the flavor, never from this setting.

## The messaging connection

Every MQTT and AMQP part of a node — the client's event source and
invokers, the generic distributions, the broker's event sink — connects
through
[Gecko Messaging](https://github.com/geckoprojects-org/org.gecko.messaging)
(`…services.messaging`). None of them is configured differently for it:
each derives a messaging instance from the broker URL, client id and
`tls.*` attributes it already has, and takes it away again when it
stops. The scheme of the URL says which binding speaks to the broker —
`tcp`, `ssl`, `ws`, `wss` the `mqtt3` binding (factory PID
`org.gecko.messaging.mqtt3`), `amqp` and `amqps` the `amqp` one
(`org.gecko.messaging.amqp`). What a launch has to bring is the binding
for the protocols it speaks and the Configuration Admin service, which
is how an instance comes to be.

**MQTT 3.1.1 or MQTT 5.** The URL cannot say which — `tcp://` is both —
so each connection has `mqtt.version`: `3` (the default) or `5`, which
takes the `mqtt` binding (`org.gecko.messaging.mqtt`, with the Paho v5
client). It is on `…broker.mqtt`, `…client.mqtt`,
`…client.messaging.invoker` and `…provider.messaging.connection`; the
RSA role has it once and hands it to every MQTT connection of the
node; the broker image reads `DDSR_MQTT_VERSION`.

Nodes need not agree. A messaging broker carries a message between a
3.1.1 client and a 5 client, and what a call needs beyond its payload
— where the answer goes, which call it answers — is in the envelope on
either. What version 5 changes is the connection's own: the broker's
flow control (`receiveMaximum`) bounds what is delivered and not yet
taken, and the protocol's response topic and correlation data travel
beside the envelope's. A connection told `5` in a launch without the
binding never comes up — the instance it waits for is not there.

**Mosquitto needs `set_tcp_nodelay true`.** By default TCP holds a small
packet back until the one before it is acknowledged, about 40 ms, and a
call is several small packets each way. Mosquitto leaves this on unless
its configuration says otherwise. Of the clients, the TypeScript ones
switch it off themselves; the MQTT client of the Java side does not yet,
which costs a call to or from a Java node 40 ms. RabbitMQ needs no
setting.

What the instance gives each of them:

- **The connection is its own.** It reconnects with a backoff of 1 s
  doubling to 30 s, and restores every subscription before it reports
  being connected again. A broker restart costs what was published
  meanwhile, and nothing after.
- **It gives up, and says so (#297).** After a number of failed
  attempts in a row — 100 by default, half an hour to an hour with the
  default waits — the instance stops trying. The link logs that once at
  SEVERE and its owner withdraws what is no longer true: a contract
  served from configuration drops its condition, so its announcement
  withdraws it from the registry; the RSA messaging distribution stops
  offering itself, so its exports go; the broker's event sink and a
  client's event transport deregister — a client bound to that
  transport becomes unsatisfied rather than half-working. The invoker
  calls many brokers, so it drops only the dead link, and the next call
  to that broker opens a new one. Both runtime services list every link
  with its state (`links`, `gave-up` among them), so a health check sees
  a node that is cut off. Every connection takes
  `reconnect.max.attempts` (0 never gives up, less than 0 the default)
  and `reconnect.max.delay.seconds`; the RSA role takes them once for
  all of a node's connections, the broker image as
  `DDSR_MQTT_RECONNECT_*` / `DDSR_AMQP_RECONNECT_*`. Giving up is the
  default on purpose: a node does not knock forever, with its
  credentials, on an address that may no longer be its broker. A node
  without an orchestrator to restart it — an edge node — says `0`.
- **Nothing waits at start.** A part that is configured before its
  broker is up is not a failed component; it becomes useful when the
  connection is there. The broker's sink is registered with the first
  connection, a contract served from configuration is announced once
  its topics are subscribed, and the RSA distribution offers itself
  only then — an export made after that is listening when it returns.
- **The envelope is its own too.** Every message is a CloudEvent, and
  the instance writes and reads it (`cloudEvents=structured`): this
  project hands it what the event says and the document it carries, and
  how that looks in bytes is the same on every protocol the messaging
  project binds. That is also what gives MQTT 3.1.1, which has no
  message properties, a reply address and a correlation. One visible
  difference to what this project wrote itself: an XMI document travels
  as `data_base64` rather than as a string — both are the same
  document, and the TypeScript track, which still writes the string,
  reads either ([Wire format](WIRE_FORMAT.md#the-envelope-cloudevents-10)).

The instances are named `fennec.services.broker.events`,
`fennec.services.client.events`, `fennec.services.invoker.<id>` and
`fennec.services.provider.<id>`, and show up under those names in
`MessageServiceRuntime`. A message is limited to 1 MiB, sent and
received, unless the connection's owner names a larger document
([How large a body may be](#how-large-a-body-may-be)).

One thing follows for a caller: an invoker opens its connection with
the first call to a broker and waits for it, up to the reply timeout.
A first call made while a component is being activated by a
configuration can run into that timeout — the instance is activated on
the thread that delivers configurations, and that thread is the one
waiting. Calls from a thread of the application's own are not affected.
The RSA example's consumers (`GreeterCaller`, `LedgerCaller` in
`…examples.rsa.consumer`) show the shape: `activate` starts a thread
that makes the call, `deactivate` interrupts it.

## `client.messaging` — events and calls over MQTT and AMQP

Registers one `EventSource`, and is **dormant until configured**: its
configuration policy requires a configuration. What it is follows from
the scheme of its broker URL — `ddsr.event.transport=mqtt` for
`tcp://`/`ssl://`, `ddsr.event.transport=amqp` for `amqp://`/`amqps://`
— and so does the spelling of its channels: `ddsr/events/#` on MQTT,
the routing key `ddsr.events.#` on the topic exchange on AMQP.

`org.eclipse.fennec.services.client.mqtt` (the event transport; the PID
kept the name it had when events travelled over MQTT only)

| Property | Default |
| --- | --- |
| `broker.url` | `tcp://localhost:1883`; `amqp://localhost:5672` for AMQP |
| `topic.prefix` | `ddsr/events` — must match the broker side. Written the MQTT way on either protocol; the transport spells it `ddsr.events` on AMQP |
| `username`, `.password` | empty — for a messaging broker that asks for them; never in the URL |
| `client.id` | empty — the node is then `ddsr-consumer-` and the first eight characters of its framework's UUID |
| `qos` | `0` |

Leave `client.id` empty unless your MQTT broker writes its access
rules against client ids. A broker disconnects the older of two
connections that show the same id, both reconnect, and two nodes
given one name throw each other out for as long as both run — which
looks like an event connection that keeps dropping. The derived id is
new with every start; nothing depends on it, because the transport
takes a snapshot on every connect.

Configuring it is not enough. The SDK must be pointed at it:

```json
"org.eclipse.fennec.services.client": {
  "eventSource.target": "(ddsr.event.transport=mqtt)"
}
```

Without that target the SDK binds whichever event source is present,
which in any launch that also has REST is the SSE one.

The same bundle also **calls** services announced over a messaging
broker (#98, #138) — with one invoker for MQTT and AMQP. Over messaging
the API is the same for both: publish the call to a channel, receive
the one answer that correlates. What differs is what the flavor says —
what a channel is called, where the broker is, and how the answer finds
its way back (in the envelope over MQTT 3.1.1, in the protocol's own
reply-to over AMQP). The invoker needs no address of its own — the
broker a flavor announces is where it dials, and the scheme of that URL
says which protocol — and is configured with how long to wait and who
the node is to a broker:

`org.eclipse.fennec.services.client.messaging.invoker` (required, may be
empty; a new one is taken while calls are under way, see
[Client components](CLIENT_COMPONENTS.md))

| Property | Default |
| --- | --- |
| `reply.timeout.seconds` | `10` — for the answer, and with a named reply tree for its subscription and the hand-over as well |
| `connect.timeout.seconds` | `30` — how long a call waits for the connection to the messaging broker; the first call to a broker opens it, and that is waited for on its own before the reply timeout starts (#286) |
| `broadcast.buffer` | `256` — how many values of a broadcast wait for a slow receiver before the contract's overflow policy decides |
| `max.body.bytes` | `0` — an answer's document up to 1 MiB |
| `stream.window` | `512` — how many values the streams of one MQTT connection may have waiting unread, together; `0` for no limit |
| `username`, `.password` | empty — the broker's default user |
| `credentials.brokers` | empty — the brokers that are shown the user name and the password: hosts, `host:port`, or broker URLs (a TLS one means TLS only) |
| `tls.keystore`, `tls.truststore` and their passwords | empty; used on a TLS URL (`ssl://`, `amqps://`) |

The RSA roles take the first three under the same names
([RSA](RSA.md)).

A user and a password are stated here and never in a broker URL: the
URL is what a flavor announces to every consumer.

Which broker a call goes to is what a provider announces, so a user name
and a password do not simply follow the URL. They are shown only to the
brokers in `credentials.brokers`; without that list, to the brokers this
node has a connection of its own to — for its events or for what it
serves. A node that calls over the one broker it is configured for needs
no setting; every other broker is connected to without them, and a log
line says so. The RSA roles name the brokers of the role. A client
certificate is not a secret and is presented as before.

An implementation that announces both an MQTT and an AMQP flavor is
called over the first whose binding this launch carries.

**How streams share a connection.** An MQTT broker queues what it could
not deliver to a connection yet, and drops what is beyond its limit
(`max_queued_messages` of Mosquitto, 1000 by default). So the streams of a
connection share `stream.window`: a new one gets half of what is left, at
least one, and its provider sends no further ahead of the reader than
that. More makes a stream faster over a slow line, the first one then has
half of the window under way. AMQP counts per subscription, so nothing is
shared there.

A value counts as delivered when it is in the reader's buffer. That needs
Gecko Messaging with geckoprojects-org/org.gecko.messaging#56; with an older one it is when the value
is taken, and a stream nobody reads then holds up the answers to other
calls on the connection. A node that has to stay on the older one sets
`stream.window` to `16`.

Which protocols the invoker can actually speak is a matter of what the
launch carries: the `mqtt3` binding with Paho, the `amqp` binding with
the RabbitMQ client, or both. That is the whole difference between an
MQTT and an AMQP deployment — configuration and dependencies.

The TypeScript track has the same shape. `@ddsr/transport-mqtt` (the
package kept its name) speaks both: `MqttFlavorPlugin`,
`MqttOperationServer` and `MqttEventSource` read the protocol off the
broker URL or the flavor, spell a channel accordingly and connect with
mqtt.js or — for `amqp://` and `amqps://` — with amqplib. A consumer
tells the broker one flavor kind per plugin, so a node that calls over
AMQP registers `new MqttFlavorPlugin({ protocol: 'AMQP' })`, and one
that calls over both registers the plugin twice. Where an AMQP flavor
names no place for answers, a TypeScript consumer listens on a routing
key of its own, `ddsr.reply.<consumer>.#`, bound to a queue only it
reads, and names the exact key in each call.

What the TypeScript side waits for is limited, too:

| Setting | Default | Limits |
| --- | --- | --- |
| `MqttFlavorPlugin` `connectTimeoutMs` | `30000` | the first connection to a messaging broker; one that failed is tried again by the next call |
| `MqttFlavorPlugin` `timeoutMs` | `10000` | a call from its first message to its answer, a stream until it is accepted, a broadcast until it is subscribed |
| `MqttOperationServer` `stopTimeoutMs` | `5000` | how long `stop()` waits for the calls being answered |
| `MqttEventSource` `resubscribeMs` | `10000` | how long until a refused subscription to the events is tried again |

`close()` of the plugin ends the calls, streams and broadcasts that still
wait, with an error. `stop()` of the server answers the calls it took and
tells the callers of its streams that they broke off.

Which transport a proxy uses is not configured at all: the SDK picks by
the flavors the service announces, in the order it announces them, from
the invokers this runtime has. A service reachable only over a
transport that is not installed fails with a message naming both sides
instead of a call going out the wrong way.

## `provider.messaging` — serving a contract over a messaging broker

The messaging twin of `provider.rest`, for MQTT and AMQP alike: one
subscription per operation of a flavor, a dispatcher that reads the
call, invokes the service and answers the way the call asks to be
answered — on the topic it named (MQTT), or on the reply address the
protocol carried (AMQP). Nothing in it is written per contract, and
nothing per protocol beyond that one distinction.

A service method that returns a stream — `PushStream<T>` or
`Flow.Publisher<T>`, `delivery="STREAM"` in the contract — is served in
duplex sessions of the messaging library: the operation's channel gets a
`ReplyToSessionHandler` instead of a plain subscription, and each value
is one message of the session
([Wire format](WIRE_FORMAT.md#a-stream-as-the-answer)). The next value
is asked for when the connection has taken the one before and the
caller has credit left: a slow caller holds the service back. When the
caller closes the session or goes silent for its lease, the service's
stream is closed. No transport carries a stream as an argument yet: such
a contract is refused when it is served, by slot
([Remote Service Admin](RSA.md#streams)).

A stream every receiver shares (`delivery="BROADCAST"`, #252) is not
called at all: the distribution asks the service for it once, when it
is connected, and publishes every value on the operation's channel; a
receiver subscribes there through a buffer of its own under the
contract's overflow policy
([Wire format](WIRE_FORMAT.md#a-stream-every-receiver-shares)).
It is asked again after the connection was lost, when the service is
replaced, and when a service arrives that was not there before. When the
contract is no longer served, the receivers are told and their streams
complete.

Nobody holds back a broadcast, so the messaging broker queues for a
receiver that reads slowly, and a full queue loses messages without a
word to either side (Mosquitto: `max_queued_messages`, 1000 by default).
Where every value counts, raise that limit or make it a `STREAM`, whose
provider never sends further ahead than the reader has room.

The service behind a contract is taken from the registry once and used
for all calls until it goes or a higher ranked one comes; a component of
prototype scope is one instance per contract, not one per call. An
answer goes only where the flavor names a place for answers: a call that
names another address there is dropped, and not carried out. A flavor
whose broker URL is of the other protocol, or whose channel has a
wildcard in it, is not served. While the messaging broker refuses one of
the contract's subscriptions, the contract is withdrawn; it is asked for
again every 30 seconds and with every new connection.

Over REST both kinds are Server-Sent Events: a `STREAM` is the answer to
its call, a `BROADCAST` goes from one run of the service to every open
connection, each with a buffer of its own
([Wire format](WIRE_FORMAT.md#a-stream-over-rest)). A TypeScript host
writes such an answer with `writeAnswer(answer, response)` from
`@ddsr/flavor-rest`, which waits for the connection and stops the
stream when it closes.

Connections are pooled per broker URL (and exchange), opened with the
first export and closed with the last. Who the node is to a broker is
the connection's to say:

`org.eclipse.fennec.services.provider.messaging.connection` (required, may
be empty)

| Property | Default |
| --- | --- |
| `max.open.streams` | `256` — how many streams this node serves at once; one more is refused with 503 |
| `failures.told` | empty — exception classes whose message reaches the caller though the contract does not declare them |
| `username`, `.password` | empty — the broker's default user |
| `tls.keystore`, `tls.truststore` and their passwords | empty; used on a TLS URL |
| `max.body.bytes` | `0` — a call's document up to 1 MiB |

Over AMQP the reply queue is exclusive to the connection that declared
it, so no other connection can consume from it. The answer is still
routed by a key on the topic exchange; a broker that should also keep
others from binding that key says so in its permissions.

Since #25 it also has the configuration-driven half, the twin of
`provider.rest`: one factory configuration serves one contract from a
model document and, if asked, announces it.

Factory PID `org.eclipse.fennec.services.provider.messaging`

| Property | Default | |
| --- | --- | --- |
| `service.filter` | — | **required**, usually `(ddsr.contract=<name>)` |
| `model.bundle` | `""` | the bundle carrying the document … |
| `model.entry` | `""` | … and the path inside it |
| `model.url` | `""` | … or where the document is read from when it is in no bundle (`file:`, `http:`) — a contract made at runtime (#301); exactly one of the two ways |
| `ddsr.contract` | `""` | the contract's name |
| `publish` | `false` | announce to a broker as well as serve |
| `messaging.broker` | `""` | where this instance listens — a URL of the protocol the document's flavor speaks; empty keeps what the document says |
| `broker.url` | `""` | only used to name the contract in the announcement |

**A service without a method per operation.** Both generic distributions
call the service behind `service.filter` by a method of the operation's
name and arity. A service that implements `OperationHandler` (api,
`invocation`, #301) is called with the operation's name and its arguments
by parameter name instead — for a contract made at runtime, such as one an
OpenAPI bridge mapped, which has no Java interface. It returns what a method
would (a value, a promise holder, a stream) and fails as a method would; a
`DeclaredFailure` (api, `common`) is the declared error of the code or name
it carries.

Topics, routing keys and QoS are **not** in that table, and that is the
point: they are the contract's, read from the same document that is
announced, whichever protocol its `MessagingFlavor` speaks. What
a deployment states is where it runs.

Unlike the REST twin it goes down in the right order by construction:
the withdrawal is awaited first and the subscription closed afterwards,
so a consumer is told while the topics still answer. A subscription can
do that; a whiteboard application cannot, because Declarative Services
unregisters it before the component's own deactivation runs.

## `client.java` — the SDK

Transport-agnostic, and it holds four collaborators, all mandatory and
static:

| Reference | Target |
| --- | --- |
| `eventSource` | none compiled in — set `eventSource.target` per deployment |
| `implementations` | `(ddsr.broker.transport=rest)` |
| `sessions` | `(ddsr.broker.transport=rest)` |
| `lookup` | `(ddsr.broker.transport=rest)` |

The three broker filters are fixed because an embedded broker
registers the same interfaces without a transport property, and a
client must not accidentally bind the in-process one.

`org.eclipse.fennec.services.client`

| Property | Default | |
| --- | --- | --- |
| `supported.flavors` | `REST` | comma-separated flavor kinds |
| `invokers.target` | `(fennec.invokers=REST)` | the invokers the client waits for — see below |
| `consumer.id` | generated | `consumer-<uuid>` when empty |
| `session.interval.seconds` | `600` | 0 switches sessions off |
| `provider.heartbeat.seconds` | `30` | 0 switches liveness off |

The client has no defaults to start on: it takes its configuration
with `ConfigurationPolicy.REQUIRE`, so a node without a
`org.eclipse.fennec.services.client` configuration has no client.

### A client waits for its invokers

A client tells the broker which flavors it speaks, and a lookup is
filtered by that. Saying it speaks a flavor it has no invoker for gets
it services it cannot call, so the two are tied together:

- One component, the `InvokerProvider`, collects every `ServiceInvoker`
  in the framework and publishes the flavors it has one for as a
  service property, `fennec.invokers` (a `String[]` of flavor kinds).
  An invoker is put in before its flavor is published and taken out
  after the flavor is withdrawn.
- The client has a reference to that service that is never injected —
  it is only waited for. `invokers.target` is its target, and it names
  the same flavors as `supported.flavors`:

  ```json
  "org.eclipse.fennec.services.client": {
      "supported.flavors": "REST,MQTT",
      "invokers.target": "(&(fennec.invokers=REST)(fennec.invokers=MQTT))"
  }
  ```

- Until there is an invoker for each of them the client is not
  activated — `scr:info` shows the reference `invokers` unsatisfied —
  and nothing has been said to the broker. When one of them goes, the
  target stops matching and the client goes with it, session and all.
- The proxy factory binds the same `InvokerProvider`, without a
  target, and asks it for the invoker of a service. A proxy needs a
  locator, and a locator comes from a client, so the client's
  condition covers the factory.

The messaging invoker is one service that speaks `MQTT` and `AMQP`,
and is listed under both. The RSA role writes both properties from
the flavors of the node; a hand-written configuration writes them
itself, as the examples do.

## A launch that only talks to a broker

`org.eclipse.fennec.services.api` carries the role interfaces of the
broker. A framework that only *talks* to a broker takes that bundle and
gets no broker: the implementation lives in `…broker.core`, and a launch
without it has none.

The client and the broker see to it that a JVM that is terminated from
outside stops the framework instead of dying, so that every
`@Deactivate` runs. A provider that gets a SIGTERM withdraws, and its
consumers are told. Nothing has to be installed for it.

## `broker.rest` — the broker's REST face

Only `/registry` and `/consumers` are hand-written resources.
`/catalog`, `/implementations`, `/references`, `/events` and `/models` are
factory configurations of the generic distribution below, serving the
broker's own contracts from model documents. The broker describes its
own wire the same way a provider does.

The bundle ships a configurator document. What a deployment usually
touches, all through environment variables:

| Variable | Default |
| --- | --- |
| `DDSR_HTTP_PORT` | `8887` |
| `DDSR_HTTP_HOST` | `0.0.0.0` |
| `DDSR_PUBLIC_URL` | `http://localhost:8887/ddsr/rest` |

The default base URL is the port plus the context path `ddsr` plus the
Jersey context `rest`. `DDSR_PUBLIC_URL` must be the address others can
actually reach, because it is written into the flavor the broker
publishes for itself. Behind a container port mapping or a proxy, that
is not the address it binds.

The event stream is the broker's fourth contract, `BrokerEvents`
(#252), served like the other three; its keepalive comes every 10 s of
silence, as for every broadcast over REST.

## `broker.mqtt` — the same events over a messaging broker

One `EventSink` per configuration, dormant until configured. The
scheme of `broker.url` says whether that is MQTT or AMQP; the events,
the envelope and the document are the same.

`org.eclipse.fennec.services.broker.mqtt` — given once, or as a factory
configuration per messaging broker (`…broker.mqtt~mqtt`,
`…broker.mqtt~amqp`), which is how the shipped broker carries both
and wakes the one whose URL is set. Each has a connection of its own.

| Property | Default |
| --- | --- |
| `broker.url` | `tcp://localhost:1883`; `amqp://…` for AMQP; empty publishes nothing |
| `topic.prefix` | `ddsr/events` — on AMQP the routing key prefix `ddsr.events` on `amq.topic` |
| `username`, `.password` | empty |
| `client.id` | empty — `ddsr-broker-` and the first eight characters of the framework's UUID, so two brokers on one MQTT broker never share one |
| `qos` | `0` |
| `publish.timeout.millis` | `5000` — how long to wait until the messaging broker has taken an event, before it counts as lost |

Production launches ship the MQTT and AMQP bindings unconfigured. See
[Eventing](EVENTING.md) for the topic layout and what is guaranteed.

## `provider.rest` — serving a contract with no generated code

One factory configuration serves one contract, read from a model
document in a bundle, and dispatches to whatever OSGi service a filter
selects.

Factory PID `org.eclipse.fennec.services.provider.rest`

| Property | Default | |
| --- | --- | --- |
| `service.filter` | — | **required**, usually `(ddsr.contract=<name>)` |
| `model.bundle` | `""` | the bundle carrying the document … |
| `model.entry` | `""` | … and the path inside it |
| `model.url` | `""` | … or where the document is read from when it is in no bundle (`file:`, `http:`) — a contract made at runtime (#301); exactly one of the two ways |
| `ddsr.contract` | `""` | the contract's name |
| `publish` | `false` | announce to a broker as well as serve |
| `public.url` | `""` | the address to announce; with `publish` an absolute URL, or the contract is not served |
| `broker.url` | `""` | only used to name the contract in the announcement |
| `osgi.jakartars.application.base` | `""` | empty takes the flavor's `basePath` |
| `max.body.bytes` | `0` | how much of a request body is read; `0` is 1 MiB |
| `body.timeout.seconds` | `0` | how long a request body may take to arrive; `0` is 60, negative is no limit |
| `answer.timeout.seconds` | `0` | how long a service that answers later may take; `0` is 600, negative is no limit |
| `max.streams` | `0` | how many streams of the contract may be open at once; `0` is 10 000, negative is no limit |
| `failures.told` | empty | exception classes whose message reaches the caller though the contract does not declare them ([RSA](RSA.md#what-a-caller-learns-of-a-failure)) |

**Serving and announcing are two components.** The distribution
serves. With `publish` it also says *when* what it serves may be
announced: it registers a condition (`ServedContract`, an OSGi
`Condition` with `osgi.condition.id=fennec.distribution.served`) whose
`publish` property is `false` until a whiteboard lists the application,
and `true` from then on. The announcing is done by a second component,
`ContractAnnouncement` in the client SDK bundle — the same one for
every transport — which binds three things as mandatory references —
that condition with a target on `publish=true`, the client, and the
broker's catalog over REST — announces when it comes up and withdraws
when it goes down.

So the order [Eventing](EVENTING.md) describes is the order
Declarative Services activates and deactivates in: served first, then
told; withdrawn first, then gone. And what an announcement is waiting
for is readable in the component runtime (`scr:info` on
`…client.announce.ContractAnnouncement`) — a missing broker client shows as
an unsatisfied reference instead of as an announcement that silently
never happens.

An announcement that fails — the broker is not up yet, the network
blinks — leaves the contract served and is **tried again** (#304):
after one second, doubling up to thirty, until it succeeds or the
component goes. A provider started before its broker is announced once
the broker is there, without a restart. A contract the broker refuses
is reported once at WARNING and asked again only every thirty seconds.

Nobody configures the announcement: the distribution derives its
configuration (factory PID `…client.announcement`) from its
own and deletes it again, which is why it needs Configuration Admin.
The messaging distribution does the same; there the condition turns
`true` once the messaging broker has the subscriptions.
A whiteboard that refuses the application is reported once, with the
runtime's own reason, and nothing is announced.
A node that is to serve over REST and has no whiteboard at all says so
once, thirty seconds after it was configured: whether the bundle is
missing or only its configuration. That holds for a generic distribution
and for an RSA node alike.

## How long a call may take, and how many streams may be open

A request occupies a thread of the HTTP server, so what it may wait for
has a limit:

- **A body** has 60 seconds to arrive, whatever its size
  (`body.timeout.seconds`), and is refused with `408` after that. The
  deadline is looked at whenever something arrives; a caller that sends
  nothing at all is ended by the idle timeout of the HTTP server.
- **A service that answers later** — it returns a `Promise`, a
  `CompletionStage` or a `Future` — does not keep the thread of the
  request. The answer is written when it is there. After ten minutes
  (`answer.timeout.seconds`) the caller is told `504` and the service is
  released; its work is not stopped. If the REST whiteboard reloads its
  applications in the meantime, as it does whenever one is registered or
  removed, the answer cannot be delivered any more: the provider logs
  it at WARNING, and the caller runs into its own timeout.
- **A service that blocks** in its method keeps the thread until it
  returns, and nothing here can end that. While it does, the whiteboard
  cannot reload its applications either, and requests that arrive during
  such a reload wait for it. A method that may take longer than a few
  seconds should return a `Promise` or a `CompletionStage`.
- **Open streams** are limited to 10 000 for each contract
  (`max.streams`); the next one is answered `503` with `Retry-After: 5`.

`HEAD` answers like `GET` without a body. For an operation that answers
with a stream it names the content type and does not call the service.

## How large a body may be

A body is attacker input, and how much of it a node holds in memory is
not the sender's decision. Every inbound document is therefore read
with a bound, and the bound is **1 MiB** wherever nobody says
otherwise — which is what broker traffic (catalog, publish, lookup)
needs and stays at. The one broker body that can be larger is a
payload model handed in with `PUT /models` (#256): `BrokerModels` is
served by the generic distribution like the other broker contracts
(#355), and its `max.body.bytes` comes from `DDSR_MODELS_MAX_BYTES`
(see [Deployment](DEPLOYMENT.md)), with the same 1 MiB when it is `0`
and the same `413` above it.

Wherever `max.body.bytes` asks for more than 1 MiB, the REST dispatcher
holds at most 64 MiB (a larger value is logged at WARNING and clamped)
and reads only one body beyond 1 MiB at a time; a second one is
answered `503` with `Retry-After: 5` — a few callers sending the
largest document allowed cannot hold that many times the limit in
memory (#333, generalised from `/models` in #355).

A deployment that serves an operation taking a large model raises it
where it configures the serving part, with `max.body.bytes`:

| Where | What it bounds |
| --- | --- |
| `…provider.rest` (factory) | the request body of the contract it serves |
| `…rsa.distribution.rest` | the request body of every export of this node |
| `…provider.messaging.connection` | the document of a call, and the messages of the connection |
| `…client.messaging.invoker` | the document of an answer, and the messages of the connections |
| `…client.rest` | an answer of the broker or of a provider, and one value of a stream |
| the RSA role (`…rsa.provider`, `…rsa.consumer`) | written into the four above; into the last one only where it is more than 1 MiB ([RSA](RSA.md#two-transports-and-splitting-them)) |

Over REST a body above the limit is refused with **413** before the
implementation is called; anything else the codec cannot read is 400.

Over a messaging broker two limits are in play. The messaging instance
bounds the *message*, the configuration names the *document*: a
document that is not text travels in the envelope as base64, four
bytes for every three, so the instance is configured with that much
more plus room for the envelope. And the messaging broker has a limit
of its own (`message_size_limit` in Mosquitto, `max_message_size` in
RabbitMQ) that this configuration cannot move. Some brokers do not
refuse a message above it but drop the connection of whoever sent it —
Moquette does, at 8092 bytes unless configured otherwise, which one
model answer already exceeds. The link then says which message it lost
the connection right after (`lost its connection … right after
publishing a document of N bytes on <channel>`), and a provider that
could not hand over an answer names its size.

The REST client reads a document up to 1 MiB and a text (`text/*`,
JSON) up to 16 MiB where nothing is configured, and either up to
`max.body.bytes` where it is. A larger answer fails the call and the
message names the setting; it is no transport failure, because the
provider did answer. A payload model fetched from the broker may have
the 64 MiB a broker can be configured to take.

The limit is a deployment's statement, not the contract's — a consumer
cannot read it off a flavor before calling.

## `flavor.rest` — the placement rules

No services, no configuration, no JAX-RS. A library of the rules three
parties have to agree on: which operation a method and path select
(more specific paths win), where each argument goes on the way out,
how to read them back on the way in, and which HTTP status a failure
travels as. Consumer, provider dispatcher and the code-generation
template all use this one copy, which is the point of it existing.

## The payload encoding is the contract's choice

How an argument or a result becomes bytes used to be decided inside
each transport, and nobody could say otherwise: XMI over REST, because
the wire resource was created as `ddsr-wire.xmi` and the extension
picked the factory; hand-rolled JSON over MQTT. The same operation
called two ways was two encodings.

Since #100 the codec asks the ResourceSet which factory serves a
content type. That is EMF's own mechanism, so **an encoding exists
exactly when someone registered a `Resource.Factory` for it** — there
is no serializer abstraction of ours on top, and adding a format is a
deployment decision rather than a code change.

Two rules make that safe to rely on:

- **An unregistered content type is refused**, never quietly served as
  XMI. A provider that declared one encoding and got another would be
  a wire bug that only surfaces at the far end.
- **The hardening moves with the format.** The size cap and the
  refusal to fetch what a document points at apply to every read —
  those are questions about what a body may cost and reach, not about
  XML. The XML parser features are set only for an XML resource. A new
  format brings its own exposure and has to bring its own answer.

The contract is where the choice is written down, and it already had
the words for it:

| Says | Means |
| --- | --- |
| `RestOperationFlavor.consumes` | how the provider reads the request body |
| `RestOperationFlavor.produces` | how it writes the response |
| `RestFlavor.contentTypes` | what the flavor speaks as a whole |

`consumes` and `produces` are two different questions: an operation may
take protobuf and answer XML. Empty means XMI, which is what every
caller had before.

### Protobuf, and where it is deliberately absent

`org.eclipse.fennec.protobuf` (Eclipse Fennec emf.util) registers an
EMF `Resource.Factory` for `application/x-protobuf`. It is in the
**client and provider runs and deliberately not in the broker's**.

That asymmetry is the point rather than an oversight. Broker traffic —
catalog, publish, lookup, events — is the cross-language contract, and
the TypeScript track has no protobuf-to-EMF binding. With the factory
absent from the broker, XMI there is a property of the deployment; with
it present, cross-language parity would depend on content negotiation
going right every single time, and a mistake would be a silent break.

An invocation is the opposite case: two parties the flavor names, and
what they agree on is nobody else's business.

**The limit that follows:** a contract that declares protobuf is one a
TypeScript consumer cannot read, and nothing in the registry stops it
being offered one. The `PersonStore` example is therefore Java on both
ends, and says so in the contract document itself.

### The example

`model/person-store.xmi` in `examples.payment` is the smallest thing
that shows it: one operation, a modelled argument and a modelled
result, `consumes`/`produces` = `application/x-protobuf`, and a BODY
binding. Nothing else. The provider side is a five-line service; the
generic distribution serves it from the document, and the consumer in
`examples.persons` calls it through an ordinary Java interface.

Neither side mentions an encoding. Change one word in the contract and
the same call travels as XMI — which is the only honest test of
whether the choice is really the contract's.

Scenario P of the host harness runs it and reads the result back:

```
[DDSR-Protobuf] stored Ada Lovelace and got id=… back
                — argument and result travelled as protobuf
```

The `PersonStore` interface of the example is written by hand. It can be
[generated](CODE_GENERATION.md) from the contract as well.

## And the envelope around it

Since [#101](https://github.com/eclipse-fennec/emf.services/issues/101)
every message — a lifecycle event, a call, an answer — travels in a
CloudEvents 1.0 envelope. The two content modes exist because the
transports differ, and this registry uses both for exactly that reason:

- **Binary mode over HTTP.** The attributes are `ce-*` headers, the
  body is the payload in whatever encoding the contract declared. The
  encoding is still the contract's choice, still announced as
  `Content-Type`, still selected the way this page describes — the
  envelope says *which* encoding was used, and changes nothing about
  it. Nothing had to move on the REST wire, and nothing did.
- **Structured mode where a transport carries only messages** — MQTT,
  an SSE frame, AMQP when it arrives. Envelope and payload in one JSON
  document. A textual encoding (XMI) rides as a JSON string; a binary
  one (protobuf) as `data_base64`, because that is what the JSON event
  format says to do.

The MQTT call path gained more than a wrapper: its payload is now
`ServiceInvocation` rather than a JSON bag of arguments, so a value
keeps the type its contract gave it and a **modelled** argument is
possible there at all — which is the same thing this page's protobuf
example proved for REST, arriving on the transport that had no way to
say it.

## Read next

- [Eventing](EVENTING.md) — what the two event transports guarantee
- [Code generation](CODE_GENERATION.md) — generating a resource from a flavor
- [Wire format reference](WIRE_FORMAT.md) — the documents on the wire
