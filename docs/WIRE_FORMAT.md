# Wire Format Reference

Everything that travels between broker, providers and consumers — the
REST endpoints, the XMI document conventions, the SSE and MQTT event
streams, and the MQTT invocation envelope. Concrete document examples
live in [ARCHITECTURE.md §3](ARCHITECTURE.md); this page is the
reference table.

All wire names below are **frozen** (they predate the
`org.eclipse.fennec.services` namespace and deliberately stayed
stable): base path `/ddsr/rest`, header `X-DDSR-Requestor`, property
prefix `ddsr.`, topic prefix `ddsr/events`. The SSE event name
`ddsr-service-event` is gone since #252: the events are a broadcast,
and a broadcast's SSE events are `value` and `end`.

## REST endpoints

Base URL: `http://<host>:8887/ddsr/rest` — everything speaks
`application/xml` (XMI) unless noted.

| Method & path | Purpose | Notes |
|---|---|---|
| `GET /registry` | full registry document | detached, consistent snapshot; multi-root: the registry, then the providers it names, so `implementations` and `providers` resolve within the document (#174) |
| `GET /catalog` | the registry incl. all catalog entries | the same document as `/registry` |
| `GET /catalog/{name}` | one catalog contract | with the `(name, sd1)` key several contracts may share a name: `?fingerprint=sd1:…` addresses one exactly; a bare ambiguous name answers **409** listing the coexisting fingerprints |
| `POST /catalog` | add a catalog entry | idempotent for identical content; a different contract under the same name **coexists**; the OK diagnostic returns the broker-computed sd1. The name addresses the entry in a path: one that is blank, `.`, `..` or has a `/`, `\` or `%` is refused (204) |
| `PUT /catalog/{name}/deprecate` | soft-deprecate | optional body with `deprecationReason`/`replacedBy`; optional `?fingerprint=` |
| `DELETE /catalog/{name}` | remove an entry | strict-reject while live (or cold-cached) implementations reference it; optional `?fingerprint=` |
| `POST /implementations?heartbeatIntervalSeconds=N` | publish an implementation | the parameter is optional: a provider that will send heartbeats says how often, and is supervised from this call on; body: `ServiceProvider` (with exactly one implementation) + contract siblings; response: `Diagnostic` |
| `PUT /implementations` | **modify in place** | same body as publish; the broker keeps the reference id and every lease and emits `MODIFIED` — consumers refresh, they do not rebind. The implemented contracts must be the same catalog entries: a changed contract answers **409** (code 214), that is a publish |
| `POST /implementations/withdraw` | **canonical withdraw** | a POST, not a body-carrying DELETE — Jersey's client refuses DELETE-with-entity, which silently broke the DELETE variant for the Java client |
| `DELETE /implementations` | legacy withdraw | kept for wire compatibility; do not use from Jersey clients |
| `GET /references?interface=…` | lookup | further params: `filter` (LDAP), `flavors` (CSV), `consumerId`, `fingerprint` (exact contract addressing). Envelope: `LocalServiceRegistry` with the hit references and provider copies that carry **only** the hit implementations, plus the contracts as sibling roots. A reference is paired with its implementation via the `ddsr.impl.fingerprint` decoration (im1) — the model has no direct pointer, and a provider may hold several versions |
| `PUT /references/{referenceId}/heartbeat?intervalSeconds=N` | **provider liveness** (#52) | no body. Opt-in per registration: the provider SDKs call it on a timer for every live registration; the broker retires a registration after two missed heartbeats (`2 × interval`) with `UNREGISTERING` + `RETIRED`, reason `PROVIDER_LOST`. **404** (code 212) = the broker no longer holds the registration, publish again; **400** (code 215) = non-positive interval |
| `PUT /consumers/{consumerId}` | session **full replace** | acquire = add a reference id and PUT, release = remove and PUT, heartbeat = unchanged PUT (idempotent) |
| `GET /consumers/{consumerId}` | what the broker believes | session + acquired reference-id stubs |
| `DELETE /consumers/{consumerId}` | shutdown-notify | releases all leases |
| `GET /events` | `BrokerEvents.events()`, a broadcast over SSE (#252) | optional `?consumerId=` ties the connection to that consumer's session |
| `PUT /models` | `BrokerModels.handIn` (#256, a contract since #355) | body: the Ecore of one package; `201` with the fingerprint the broker computed (`text/plain`); `400` (`ModelNotReadable`, code 240) for a document that defines no package; `413` for a document larger than the distribution's `max.body.bytes` (`DDSR_MODELS_MAX_BYTES`, 1 MiB by default), `503` with `Retry-After` while another document beyond 1 MiB is being read; needs `service-provider` |
| `GET /models?nsURI=…[&fingerprint=fp1:…]` | `BrokerModels.fetch` | the Ecore from the broker's model source (its own store, or the Model Atlas with `DDSR_MODELS=atlas`), `404` (`ModelNotFound`, code 241) when it has no such version; needs `service-consumer` |

Governance calls carry the caller identity in the `X-DDSR-Requestor`
header (default `anonymous`).

Diagnostics use stable numeric codes (see
`DdsrDiagnostics`): 200 catalog-has-live-impls, 201 not-found,
202 already-exists (historic, no longer produced), 203 **ambiguous**
(a name-only reference across coexisting contracts), 210
interface-not-in-catalog / contract drift, 211 ownership violation,
212 not published, 213 `replaces` names no live predecessor (warning,
publish went through), 214 a modify tried to change the contract, 230
session invalid, 300 interface deprecated (warning), 500 persistence
failed.

**Several values in one answer.** An operation that answers with several
models writes them as the roots of one document. Several values that are
no models — a `List<String>`, a `long[]` — are one
`ServiceInvocationResult` document in `application/xml`, whatever media
type the flavor names: the document they have over messaging. No values
at all are a `204` in both cases.

Not every error is a `Diagnostic`. When the request never reaches the
operation, the generic REST dispatcher answers with a reason as
`text/plain; charset=UTF-8`, whatever the operation `produces`. That
covers:

- no route: `404`;
- a body it cannot read as the contract declares: `400`, or `413` when
  the body is too large;
- a missing required argument: `400`;
- no implementation: `503`;
- a refused caller: `401` or `403`;
- an exception the service threw: `500` with a number under which the
  provider's log has the reason (over messaging the same text as a
  `Diagnostic`), or the status bound to a
  declared error.

A client reads such an answer as the reason in words and does not try
to parse it as a document (#353). The TypeScript dispatcher answers the
same way.

## Payload encoding

A body is XMI unless the contract says otherwise. Since #100 the
operation flavor decides: `consumes` for the request, `produces` for
the response, and they are two different questions — an operation may
take protobuf and answer XML. An encoding is available exactly when
the runtime has an EMF `Resource.Factory` registered for that content
type; one that nobody registered is **refused**, not quietly served as
XMI.

| Content type | Encoding | Registered by |
| --- | --- | --- |
| absent, `application/xml`, `text/xml`, `*+xml` | XMI, the hardened wire resource | always |
| `application/x-protobuf` | protobuf | `org.eclipse.fennec.protobuf` (emf.util) |

**Broker traffic is XMI and stays XMI.** The protobuf factory is in the
client and provider runs and deliberately not in the broker's: the
broker's documents are the cross-language contract and the TypeScript
track cannot read protobuf. A contract that declares protobuf is one
only a Java consumer can use — see
[Transports](TRANSPORTS.md#the-payload-encoding-is-the-contracts-choice).

The **fingerprints are unaffected**. `sd1` and `im1` are computed over
the model in memory, never over serialised bytes: a contract has one
address whatever encoding it happens to travel in, which is the whole
reason a consumer can address it at all.

## XMI document conventions

- **Multi-root documents** use an `xmi:XMI` wrapper; cross-references
  between roots are positional fragments (`/1`, `/1/@operations.0`) —
  never the value of an `iD` attribute. EMF would otherwise write
  `reference="<uuid>"` for a `ServiceReference` (its `id` is an ecore
  iD); the Java codec suppresses that (`XmiCodec.WireResource`) because
  the TypeScript loader resolves paths only, and every broker event
  names its reference this way.
- **Sibling stubs:** a publish body carries the provider root plus its
  contracts as sibling roots (full content — the broker addresses the
  catalog entry BY that content); a session PUT carries the
  `ConsumerSession` root plus `ServiceReference` id-stubs. The model's
  `acquisitions` reference is transient and never serialized.
- Alternatively a publish may reference its contract as a
  cross-document href to the canonical catalog URL
  (`<serviceInterfaces href=".../catalog/Payment"/>`); the broker
  resolves the name from the URL — under the `(name, sd1)` key this
  form requires the name to be unambiguous.
- **EMF default omission:** attributes at their model default are not
  written. Readers must apply model defaults; the fingerprint canonical
  forms render them explicitly.
- The broker rewires published implementations onto its **live catalog
  entries** and decorates every reference with the implementation's
  properties plus `ddsr.fingerprint`(`.…`) and `ddsr.impl.fingerprint`
  ([FINGERPRINTS.md](FINGERPRINTS.md)), `ddsr.origin` (how the system calls
  itself) and, when the publish was authenticated, `ddsr.principal.subject`
  and `ddsr.principal.issuer` (the account the broker verified). Only the
  broker writes these names: what a provider says under one of them, in any
  case, does not reach the reference. It stays in the implementation, which
  is the provider's document — read the broker's word from the reference.

### What a reader does not do for a document

A document that arrives is data. The Java codec, the broker's model
store and snapshot, and a consumer that fetches a payload model all read
with the same rules:

- **Nothing is fetched.** A reference is resolved when the document
  itself or a registered package answers it, and otherwise stays an
  unresolved reference. `xsi:schemaLocation` is ignored.
- **A namespace is the nsURI of a registered package**, and nothing else.
- **No class is loaded because a document names it.** A payload model
  may name any Java class as the instance class of a data type; it is
  loaded only for ordinary value types (`java.lang`, `java.math`,
  `java.time`, dates and collections, what Ecore and the XML types use)
  and for a class that a generated package of this framework uses. The
  name stays in the model either way, so its fingerprint is what it was;
  only values of such a type cannot be made.
- **Values of `EJavaObject` and `EJavaClass` are refused**, also as the
  default value of an attribute. An array type of a generated package
  has the serial form of Java as its literal; only an array of
  primitives, their boxed forms or strings is read from it.
- **A DOCTYPE is refused**, and elements may nest 200 deep.
- The size limit is `max.body.bytes`, 1 MiB unless configured; a model
  fetched from the broker may have 64 MiB, and one lookup brings at most
  1000 of them.

## SSE event stream

The broker's events are a contract since #252: `BrokerEvents`
(`broker-events-api.xmi`) with one operation, `events()`, a
`ServiceEvent` every receiver shares (`delivery = BROADCAST`, overflow
`FAIL`). The generic REST distribution serves it at `GET /events` like
any broadcast ([A stream over REST](#a-stream-over-rest)): every event
is a `value` frame whose data is a CloudEvent `broadcast` in structured
mode, holding a `ServiceInvocationResult` whose value is the event —
and beside it, as further roots, the reference, implementation,
provider and contracts it is about, so an `UNREGISTERING` is routable
even by a consumer that never saw the registration. When the broker
could not deliver an event it ends the stream (`end`), and every
receiver takes a fresh snapshot when it connects again (#124). A
`: keepalive` comment every 10 s keeps intermediaries from idling the
connection out and notices a receiver that went away. On every
(re)connect the client pulls a snapshot before processing events
(FR-Sync-Reconnect). A receiver may name its consumer
(`?consumerId=…`) to tie the connection to that consumer's session; it
filters by the flavors it speaks itself.

`MODIFIED` announces an in-place change of a registration — endpoint,
properties, capabilities — under the **same** reference id (PUT
`/implementations`); the document carries the refreshed reference, so
a consumer updates what it holds and keeps its lease. `REGISTERED`
after an `UNREGISTERING/REPLACED` is the other case: a new reference
id, re-lookup required.

Every `UNREGISTERING` carries a `reasonCode` telling why the service
went away: `WITHDRAWN` (the provider withdrew it, explicitly or through
its shutdown hook), `REPLACED` (a republish under the same (name,
version) retired the old copy; a `REGISTERED` for the successor follows
immediately), `COLDIFIED` (the idle sweep parked the entry in the cold
cache; it stays discoverable and rehydrates on the next lookup with a
fresh `REGISTERED`), `CUTOVER` (a HARD_CUTOVER grace window elapsed)
and `PROVIDER_LOST` (the provider stopped answering; two missed
heartbeats). `RESYNCED` never travels: a client gives it to the
listeners itself when, after a reconnect, it reads again and a
reference it knew is gone. `SESSION_EXPIRED` is the one constant that exists and is
never emitted — sessions raise no service events today. `REGISTERED`
and `MODIFIED` carry no reason; the attribute is additive and simply
absent when unset.

## MQTT event transport

The broker publishes the same broadcast on the one channel
`ddsr/events` ([A stream every receiver shares](#a-stream-every-receiver-shares)):
every event a `broadcast` message holding the result, the end of the
stream — the broker lost an event, take a fresh snapshot — a
`broadcast.end` (QoS 0 by default, never retained — an event is a
transition, not a state; late subscribers snapshot instead). Consumers
subscribe `ddsr/events/#`. Both sides are dormant OSGi components
(`configurationPolicy = REQUIRE`) with the PIDs
`org.eclipse.fennec.services.broker.mqtt` and
`org.eclipse.fennec.services.client.mqtt` (`broker.url`,
`topic.prefix`, `client.id`, `qos`, and on the broker side
`event.source`). Which transport the SDK uses is
said in the client's own configuration — `eventSource.target` against
the `ddsr.event.transport` property (`rest` or `mqtt`) — and
deliberately **not** by `service.ranking`. A deployment that configures
a client is describing the setup it expects, not entering a contest,
and a ranking handover would close the open stream and reopen another,
losing whatever is published in the gap. The podman harness scenario D
asserts that exactly one subscription exists and that it is the
configured one.

## What travels with an answer

An operation's contract says what it returns. It cannot say "and
whatever that value needs in order to be readable" — and a lookup
answer is exactly that case: the envelope's implementations point at
the contracts they serve, and a document carrying only the envelope
leaves those references pointing nowhere (#88).

So the wire says it, by a rule rather than a declaration:

> An answer travels with every object it references that belongs to
> nobody — no container and no resource — and, from those, with
> everything they reference on the same terms.

Both halves of "belongs to nobody" carry weight:

- **No container and no resource** describes a copy made for this
  answer. The lookup copies its hits precisely so that nothing live can
  be reached from the wire, and those copies are what would otherwise
  be lost.
- **Anything contained or in a resource** belongs to something that did
  not ask to travel. A live catalog entry sits in the broker's
  registry, so `GET /catalog/{name}` answers with one contract and not
  with the registry behind it.

A proxy is never followed. A cross-document href says the target lives
elsewhere and is not to be resolved here — the publish convention is
built on exactly that.

An answer that needs nothing stays a single root, byte for byte what it
was before the rule existed. One that needs something becomes a
multi-root document whose **first root is the answer**, which is what
both SDKs already read.

**Many values (#302).** An operation whose return value is model-typed
and many-valued (`upperBound` other than 1) answers over REST with one
document: the **values in their order**, followed by the context of all
of them, each object once. A reader takes **every root of the return
type** as the values, in document order — a root whose class is the
type or inherits from it; the type is compared as `<nsURI>#//<Name>`,
so an unresolved href works — and the other roots are context. An
empty list is `204`, as an absent value is, and a reader takes `204` for a
many-valued return as the empty list — never as null, so the caller gets
what it gets over messaging and locally (#351). Java: `ResultDocument.rootsOfAll`
/ `ResultDocument.values`; TypeScript: `resultRoots` / `resultValues` in
`@ddsr/client`. Over messaging the list is one `EObjectListProperty` (see
below).

## The envelope: CloudEvents 1.0

Since #101 every message this registry sends travels in a CloudEvents
envelope — a lifecycle event, a call and an answer alike. The model is
`io.cloudevents.model` from fennec.common.models; the Java helper is
`org.eclipse.fennec.services.cloudevents`, the TypeScript mirror
`@ddsr/client`'s `cloud-events.ts`.

Two content modes, as the specification defines them, chosen by what
the transport can carry:

| Transport | Mode | Where the attributes are |
|---|---|---|
| SSE, MQTT, AMQP | **structured**, JSON event format | in the message, beside `data` |
| HTTP | **binary** | `ce-*` headers, the body is the payload |

The binary mode is why the REST wire did not change: the body is byte
for byte the payload its contract declares, and the envelope is a
handful of headers around it. `datacontenttype` is the message's own
`Content-Type` there and is never written as a `ce-` header.

In structured mode, how the payload sits in the message is decided by
its content type — the JSON event format's own rule (§3.1), not ours:

| `datacontenttype` | In the message | Example |
|---|---|---|
| JSON (`*/json`, `+json`) | **directly as a JSON value** in `data`, never as a string holding a JSON document | `"data": {"name": "Ada"}` |
| other text (XML, `text/*`) | a JSON string in `data` | `"data": "<?xml …?>…"` — XMI stays readable |
| anything else | base64 in `data_base64` | protobuf |

A reader takes all three, and is lenient in two places where peers
differ. XML may arrive as `data_base64` — that is what Gecko Messaging
writes with `cloudEvents=structured`, treating everything that is not
`text/*` as binary, and it is the same document. And a JSON document
that arrives wrapped in a string is still read as that document, which
is what this codec wrote itself before it followed the format.

Who writes the envelope depends on the transport. Over SSE it is this
project's codec (`CloudEventCodec`, `cloud-events.ts`). Over MQTT and
AMQP a Java node leaves it to the messaging instance behind its
connection, so XMI travels there as `data_base64`; a TypeScript node
writes its own, with XMI as a string. Each reads the other — the
harness runs both directions.

The payload itself is not the envelope's business: it is whatever
`Resource.save` produced for that content type, and a reader hands it
to `Resource.load` of the resource factory registered for the same
content type — XMI by default, protobuf, or JSON where a codec such as
emf.codec registers `application/json`. The envelope says which
(`datacontenttype`) and of what (`dataschema`).

### The attributes this registry sets

| Attribute | On an event | On a call | On an answer |
|---|---|---|---|
| `type` | `org.eclipse.fennec.services.broadcast` | `…invoke` | `…invoke.reply` |
| `source` | the broker (`event.source`, default `/fennec/services/broker`) | `/consumer/<origin>` | `/provider/<contract>` |
| `subject` | the reference id | the operation, with its contract where the caller knows it | the call's subject |
| `time` | when the transition happened, not when it was sent | when the call was made | — |
| `datacontenttype` | `application/xml` | what the contract declares (#100) | likewise |
| `dataschema` | the namespace URI of the package the document's root belongs to — `http://eclipse.org/fennec/services/1.0` | likewise | likewise |

`dataschema` names the package and not a class in it: the attribute is
an absolute URI, which has no fragment, and it is the package whose URI
changes when the schema changes incompatibly. It is set wherever the
envelope carries a document. In structured mode that is every event,
call and answer. Over HTTP in binary mode it is the `ce-dataschema`
header of a call or an answer whose body is a model object; a call
whose arguments all travel in the query, or an answer that is a plain
value, has no schema to name and carries none.

The broker's events are a broadcast like any other
([Eventing](EVENTING.md)): each is one value, and which transition it
reports is the `type` of the `ServiceEvent` in the document, not of the
envelope. `org.eclipse.fennec.services.broadcast.end` says that the
broadcast is over and a subscriber has to read a fresh snapshot; it
carries no document.

Two extension attributes, because CloudEvents defines neither and MQTT
3.1.1 cannot supply them:

- `replyto` — the topic an answer is expected on
- `correlationid` — the id of the request an answer belongs to

### Where it appears on the REST side, and where it does not

A service invocation carries it in both directions: the consumer's
invoker sends the `ce-*` headers, the generic distribution's dispatcher
answers with the reply pair. Since the broker's own `/catalog` and
`/implementations` are served by that same distribution (#76), their
answers carry a reply envelope too.

What carries none: the SDK's broker proxies do not put an envelope on
their requests (a catalog read is not an invocation of a contract this
registry brokered), and the two hand-written resources — the lookup
answer and the event stream — are not dispatched, so no envelope is
added around them. None of that is load-bearing: binary mode is
additive, and every one of those answers is readable exactly as it was
before.

A reader that meets a `type` it does not know has an envelope it
understands carrying something it does not. Both SDKs skip such a
message and say so at FINE: sharing a transport with somebody else's
events is normal, not an error.

## MQTT invocation (request/response)

Peer-to-peer between consumer and provider over the MQTT broker
announced in `MessagingFlavor.brokers` — the DDSR broker is not involved
(discovery/acquisition only). A call is **two events**: the request and
its answer, held together by `correlationid` rather than by a
connection.

```
request channel: MessagingOperationFlavor.channel,
                 else <MessagingFlavor.channel><sep><operation.name>
                 (<sep> is "/" over MQTT, "." over AMQP)
reply channel:   named by the consumer in every call.
                 The flavor names a place for answers
                 (MessagingOperationFlavor.replyChannel
                 | MessagingFlavor.replyChannel):
                     <that><sep><consumer><sep><request id>
                 The flavor names none:
                     a channel only the consumer reads, provided by
                     its connection
request:         CloudEvent, structured mode
                 type = org.eclipse.fennec.services.invoke
                 replyto = the reply channel
                 data = a ServiceInvocation document
response:        CloudEvent, structured mode
                 type = org.eclipse.fennec.services.invoke.reply
                 correlationid = the request's id
                 data = a ServiceInvocationResult document
qos:             MessagingOperationFlavor.qos | MessagingFlavor.defaultQos
                 | AT_LEAST_ONCE, at most 1 over AMQP;   retained: never
```

The payload is the model, not a bag of JSON values.
`ServiceInvocation` names the operation and carries one `Argument` per
value, each in the `Property` that fits its declared type — so an `int`
stays an `int`, and a **modelled** argument is possible at all: an
`EObjectProperty` contains its value, and the model travels with the
message. Many models — a model-typed slot whose `upperBound` is not 1,
as an argument or as the answer — travel in one `EObjectListProperty`,
in order and contained the same way. A model is copied first (Java), so
containment never takes it from its owner, and the same object can be
sent again. An empty array from TypeScript says nothing about its
element type and travels as an empty `StringListProperty`; a Java proxy
whose method returns a `List` reads it as an empty list.

**Many values (#361, #362).** A slot typed by a data type (`long`,
`int`, `double`, `boolean`, `string`, a date, …) whose `upperBound` is not
1 travels in one `ValueListProperty`. It says the type of its values —
`type`, the neutral name the slot declares or else the one the values
have, and for a data type the neutral names do not cover `eType`, the
data type itself (Java only; the TS track writes no cross-document
reference) — and holds one literal per value in order:
`List<Long> [10003, 7, 7]` is `type="long"` with `["10003", "7", "7"]`,
never `"[10003, 7]"`. A value may repeat. A `null` is named in `nullAt`
(its zero-based position) and its literal is an empty placeholder; an
explicit list rather than a nil element, so every codec carries it the
same way. A Java array and any Java collection are written alike; models
mixed into values are refused before anything is sent. Because the type
travels, a receiver without a contract (an `OperationHandler`, a bridge)
reads numbers as numbers. A receiver with a contract still makes the
values its declared type: the Java provider by its own contract
(`Invocations.asDeclared`) and then by its method's signature
(`JavaValues.fit`: `List`, `Set`, `Collection` or an array, numbers
converted between widths); the Java proxy by its method's return type;
TypeScript by the declared type of the parameter or the return value
(`asDeclared` in `@ddsr/client`). Readers still take a
`StringListProperty` (the form before #362) the same way. Over REST the
same slot bound to `QUERY` is the parameter repeated,
`?areas=10003&areas=7`, which both dispatchers read as a list. A list
with a `null` in it cannot go there, and several values fit neither a
path nor a header; Java refuses both before it sends. Several plain
values as an **answer** over REST are the `ServiceInvocationResult`
document they are over messaging, in `application/xml`.

**A value arrives exactly or not at all.** Java converts between number
types only where the number stays the same: `3.0` is an `int`,
`3000000000` and `1.5` are not, and only `true` and `false` are a
boolean. Anything else is an error, which never repeats the value. The
data type a document names is not asked to read its values; only the
receiver's own contract decides that.

**Bytes.** A `byte[]` is a slot of type `byte` with `upperBound` -1 and
travels like any other list: `type="byte"` and one signed literal (-128
to 127) per byte. No bytes and none at all (`null`) are different: over
messaging the first is a list without values and the second an argument
without a value; in a query the first is one empty value (`?key=`) and
the second no parameter; as an answer over REST the first is a document
and the second `204`. A single text in such a slot is what a Java node
wrote before it knew this form; it says nothing about the bytes and is
refused. The other direction works: an older Java node reads this form
over messaging. Bytes in a query are part of the URL, which servers and
proxies like to log. Bind a secret to `BODY` beside another argument, or
use messaging. TypeScript takes a `Uint8Array` or an array of numbers and
hands over an array of numbers; `undefined` is none at all.

**A list of bytes** (`List<byte[]>`) needs a data type of `byte[]` in the
contract, for example `OctetString` of the service's own model, and is
then one literal per element. That literal is the one EMF's generated
code has always written for such a type, so old and new nodes understand
each other: in upper case hex, the 23 bytes
`ACED0005757200025B42ACF317F8060854E00200007870`, the length in four
bytes, and the bytes. It cannot be taken for a single byte. No other
content is read from it. Without a data type such a list is refused in
Java. TypeScript takes and hands over an array of `Uint8Array`.

**Large numbers in TypeScript.** A JavaScript number holds whole numbers
exactly up to 2^53 - 1. For a `long` beyond that a caller passes a
`bigint`, and it travels exactly; a number that large is refused with an
error that says so. A `long` that *arrives* and does not fit a number is
refused as well - the call fails instead of handing over a rounded value.
Only the properties of a service (`propertiesOf`) show such a long as its
text. In the same way a value outside its declared type (`128` for a
`byte`, `1.5` for an `int`) is refused before anything is sent.

**Values of an Ecore data type (#368).** A slot whose `eType` is an
`EDataType` without a `Property` of its own — `EDate`, an `EEnum`, a data
type of the service's own model — travels as the literal that data type
writes (`EcoreUtil.convertToString`), in a `StringProperty`, or one
literal per value in a `ValueListProperty` that names the data type. The reader's data type makes
it the value again (`EcoreUtil.createFromString`): a `java.util.Date` is
`2026-12-16T13:00:00.123+0100` on the wire, never what `toString()` says.
Java writes and reads it through `Invocations.asWritten` and
`Invocations.asDeclared`, for arguments and answers, over messaging and
over REST (query, path and header; a `text/plain` answer). A slot typed by
`EInt`, `EString` or another type with a `Property` of its own travels as
it always did. A many-valued slot reaches generated code as the `EList`
its signature declares (`JavaValues.fit`). TypeScript does not do this
yet.

The answer is a `ServiceInvocationResult`: a value, or a
`Diagnostic` that says why there is none, which is how this registry
reports failures everywhere else.
The Diagnostic's `code` is the `code` of the
declared error it is, where it is one — a messaging flavor binds
errors to nothing, the code is the whole statement
([Transports](TRANSPORTS.md#declared-errors)); `0` is an error the
contract did not announce.

The encoding is the contract's choice here as well (#100):
`datacontenttype` comes from the operation flavor's `consumes` for the
call and `produces` for the answer. The TypeScript side can write only
XMI on this path today, and a contract declaring anything else is
**refused** rather than served XMI under a label nobody checks — the
same rule the XMI codec applies to a content type nothing is
registered for. A refusal travels back as a `Diagnostic`, in XMI: it is
not the operation's declared result, so `produces` does not describe
it, and a caller that learns why beats one that waits out its timeout.

Because `ServiceInvocation` points at its operation and each `Argument`
at its parameter — by reference, deliberately — the document carries a
second root describing the operation being called, and the references
resolve inside it. Self-contained, like every other document on this
wire.

### A stream over REST

An operation whose return value is a stream (`delivery = STREAM` or
`BROADCAST`) answers `200` with `Content-Type: text/event-stream`, and
the body is one Server-Sent Event per value (`RestStreams` in Java,
`rest-streams.ts` in TypeScript):

| Event | Data |
| --- | --- |
| `value` | the next value: a `ServiceInvocationResult` in the encoding the flavor produces (XMI by default) — the document a value has over messaging |
| `error` | the last event of a stream that failed: the result holding the `Diagnostic`, a declared error under its `code` |
| `end` | the stream is over; no data |

A document in a textual encoding is the data as it is, one `data:` line
per line; any other encoding (Protobuf) is Base64 on one line. A
connection that closes without `end` broke off. The caller asks with
`Accept: text/event-stream` and ends a `STREAM` by closing the
connection; the provider asks its service for at most 16 values more
than the connection has taken, so TCP is the backpressure. For a `BROADCAST` every open
connection is a receiver of one run of the service, with a buffer of
its own on the provider's side: `DISCARD_OLDEST` drops its oldest
value, `FAIL` ends it with an `error` event that says it fell behind,
`BLOCK` asks the source for the next value only when every receiver has
room.

A stream begins with the comment `: connected`. For a `BROADCAST` it is
sent once the service has accepted the run, so a receiver misses nothing
from then on. Two more things end a stream with `error`: a value that
cannot be written (left out, the receivers would miss it and not know),
and a service that goes away while its stream runs. Whoever connects
again gets a new run, or `503` while no service is there.

### A stream every receiver shares

An operation whose return value is a `BROADCAST` is not called over a
messaging broker. The provider publishes on the operation's channel:

| Message | Envelope |
| --- | --- |
| a value | type `org.eclipse.fennec.services.broadcast`, a `ServiceInvocationResult` holding the one value |
| a failure | the same type, the result holding the `Diagnostic`; the last message |
| the end | type `org.eclipse.fennec.services.broadcast.end`, no document |

There is no correlation, no session and no credit. A receiver
subscribes to the channel through a buffer of its own: Gecko
Messaging's subscription extensions `osgi.messaging.bufferSize` and
`osgi.messaging.queuePolicy`, the policy being the contract's
`overflow`. A receiver that joins late hears what is sent from then on.
The end is also sent when the provider stops serving the contract.

### A stream as the answer

An operation whose return value is delivered as a stream
(`Parameter.delivery = STREAM`) is answered in a **duplex session** of
Gecko Messaging instead of with one answer. The control messages are
CloudEvents like every other message here; what makes one control is
the extension `replysession`. The names and rules are the messaging
library's, so Java and TypeScript nodes open sessions with each other
in either direction.

| Step | From | To | Envelope |
| --- | --- | --- | --- |
| open | caller | the operation's request channel | the call (`invoke`, its `ServiceInvocation` as the document), `correlationid` = the session id, `replyto` = the caller's session channel, `replysession` = `open`, `replysessionlease` = the lease asked for, `replysessiongranted` = `0`: this end knows totals |
| accept | provider | `replyto` | `replysession` = `accept`, `replysessionchannel` = the provider's session channel, `replysessionlease` = the lease granted (1 s to 5 min), `replysessiongranted` = the messages the caller may send, if the `open` carried it |
| ready | caller | `replysessionchannel` | `replysession` = `ready`, `replysessioncredit` = the values the caller can hold; the provider starts sending |
| credit | caller | `replysessionchannel` | `replysession` = `credit`, `replysessioncredit` = as many more as the caller's application took |
| a value | provider | `replyto` | `invoke.reply`, `correlationid` = the session id, a `ServiceInvocationResult` holding that one value |
| a failure | provider | `replyto` | the same, holding the `Diagnostic`, its `code` as for a single answer, and `replysessionreason` = `declared:<code>` or `failed`; the caller delivers it, ends the session with that reason and sends `close` |
| ping | either | the other's channel | `replysession` = `ping`, when it has sent nothing for a third of the lease |
| close | either | the other's channel | `replysession` = `close`; from the provider after the last value, with `replysessioncount` = the values it sent; from the caller when it leaves |

The credit is told twice. `replysessioncredit` is an increment: what the
caller's application took since the last `ready` or `credit`.
`replysessiongranted` is the total: how many values the provider may
have sent since the session began. `ready` and `credit` carry both, a
`ping` the total only. A provider that finds the total goes by it, takes
the highest it was told and ignores the increment beside it, so a credit
message that was lost or came twice is put right by the next message. A
value of 0 or less in either sets no limit.

Older ends know the increments only, and both work together: a provider
adds up the increments of a caller that names no total, and grants and
checks nothing in the other direction unless the `open` carried
`replysessiongranted`. A caller whose provider's `accept` names no total
counts its next `credit` from the last increment and not from the last
ping, since that provider learns nothing from a ping. A caller that keeps
only the latest value grants nothing, in none of its messages.

Every message of the session carries its id as `correlationid`, and
every message renews the lease. A side that hears nothing for a lease
ends the session; a provider whose caller went silent stops its stream.
A provider sends no more values than it was granted; a caller that
grants no credit (one that keeps only the latest) gets them as fast as
they come. A responder that refuses a session, or whose stream failed
in a way it did not describe, says so with `replyerror` and a short
fixed reason. A failure the service describes travels as the session's
last message, with its reason (Gecko Messaging's `SessionEndedException`).

A caller that received fewer values than `replysessioncount` names waits
for the rest until nothing came for the lease, and then fails the stream
("2 of 5 values received") instead of ending it as completed. A caller
that keeps only the latest accepts gaps and does not check. The last
message with a reason is not counted and carries no count, and a provider
that sends no count is not checked
(org.gecko.messaging#51, in TypeScript #423).

Where the session's messages go:

- **to the caller:** where the flavor names a reply tree, the caller's
  subtree there, a level below the answers to calls answered once —
  `<reply tree>/<consumer>/session/<id>`. A consumer listens for those
  answers on one level only (`<reply tree>/<consumer>/+`, on AMQP
  `.*`), so no message matches two of its subscriptions. A flavor that
  names no reply tree gets a channel the library generates,
  `osgi/messaging/reply/<name>/<uuid>`;
- **to the provider:** below the operation's request channel,
  `<request channel>/session/<id>` (`.session` on AMQP, the id after a
  `/`).

The caller checks the channel the provider names in `accept` before it
sends anything there: a generated one, or one below the operation's
`<request channel>/session` (Gecko Messaging's
`sessionChannelAllowed`, given per session). A provider that names
another channel ends the session.
The provider answers a session on any reply channel, as it answers a
call wherever it asks to be (`replyToAllowed` = `*` on the messaging
connection); what may be written where is the messaging broker's ACL.
Values arrive in the order they were sent — one publisher, one
channel, and QoS 1 where the flavor says so.

### Who may read what

The consumer's own segment in the reply topic is what makes the
separation enforceable. A topic separated only by an unguessable id
keeps peers apart by obscurity: a broker cannot be told who may read
what, because there is no name to write the rule against. With the
segment, an ACL is two lines:

```
consumer:  publish   <prefix>/req/#
           subscribe <prefix>/res/+/+/<me>/#
provider:  subscribe <prefix>/req/<its own name>/#
           publish   <prefix>/res/#
```

Requests and answers live in **separate trees** for the same reason —
"may call this provider" and "may read what it answered" are two
permissions, and nesting the answers under the request topic would make
them one. The RSA distribution names both (`<prefix>/req/…`,
`<prefix>/res/…`). A flavor that names no place for answers leaves the
reply channel to the consumer's connection: a Java node lets its
messaging instance provide one, the TypeScript track listens under
`ddsr/reply/<consumer>`. That works on any broker and cannot be
separated by an ACL written against the contract — a deployment that
wants one names the place in the flavor.

A name is sanitised before it becomes a topic level: `/`, `+`, `#` and
white space become `_`, so a consumer calling itself `a/#` cannot name a
subtree it was never given. A dot stays, so a host name as a certificate's
CN is the segment as it is. In an AMQP routing key it is `.`, `*`, `#` and
white space that are replaced. Both languages follow the same rule.

One subtree per consumer, not one topic per request: a caller
subscribes once and `correlationid` tells its calls apart, which is
also what lets several be in flight at once.

A subscription never sees a foreign answer, and `correlationid`
double-checks. A provider-side handler
failure answers with the Diagnostic instead of letting the consumer
time out. Reference implementation:
`ddsr-ts-client/packages/ddsr-transport-mqtt/src/mqtt-rpc.ts`
(consumer plugin `MqttFlavorPlugin`, provider dispatcher
`MqttOperationServer`), with the invocation codec in
`@ddsr/client`'s `invocation.ts`.

Both languages speak this path since #98. What differs is what each can
encode: the Java codec is content-type driven (#100), so a Java end
honours a contract declaring protobuf; the TypeScript end can write only
XMI on MQTT and **refuses** a contract that declares anything else
rather than sending XMI under another name.
