# Settings

Every setting of every component, with its default. This page is generated from the
metatype in the bundles (`tools/settings.py`); change the annotation in the code,
not this page.

A setting is a property of a configuration in Configuration Admin, under the PID
above its table. **Factory** means one configuration per instance: `<pid>~<name>`
in a configurator document. The RSA roles take a name in the same way when a
framework holds several nodes. A setting that begins with a dot is a secret:
Declarative Services keeps it out of the service properties, and the name without
the dot is not read.

An empty default means that the setting is optional and off. Some belong
together: with an `issuer`, `jwks.uri` and `audiences` are needed as well, and a
contract is read from either `model.bundle` with `model.entry` or `model.url`.
A component refuses what does not fit together with a message that says so.

## A node of Remote Service Admin

One of these two is usually all a node needs; they derive the settings of the parts below ([Remote Service Admin](RSA.md)).

### Fennec Services RSA Consumer Role

`org.eclipse.fennec.services.rsa.consumer` — bundle `org.eclipse.fennec.services.rsa.config`

Everything a node that only imports services has to decide. The individual configurations for the client, the discovery, the registry, the admin and the topology manager are derived from this one.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `amqp.url` | String | `amqp://localhost:5672` | The AMQP broker the broker's events arrive from, for a node that hears over fennec.amqp, e.g. amqp://localhost:5672. Where a call goes is said by the service that is called, not here. |
| `broadcast.buffer` | Integer | `0` | How many values of a broadcast this node holds before the contract's overflow policy decides; 0 or less (the default) leaves the invoker's own, 256. |
| `broker.authentication` | String | `token` | How this node proves itself to the broker: token, or certificate — the key store below, for a broker in mode mtls. With certificate the broker gets no token; calls to providers keep theirs. |
| `broker.url` | String | `http://localhost:8887/ddsr/rest` | Where the DDSR broker is. The client and the discovery both use it. |
| `client.id` | String |  | This node's client id at the identity provider — its identity, and its consumer id unless one is said above. |
| `.client.secret` | Password |  | The client's secret. |
| `conditions` | String[] |  | The ids of conditions at the broker this node follows (#407): each is an OSGi Condition here while it holds, after fennec.services.ready, which comes with them. Needs the bundle org.eclipse.fennec.conditions.client in the launch. Empty: none. |
| `connect.timeout.seconds` | Integer | `0` | How long a call waits for the connection to the messaging broker, which the first call opens; 0 or less (the default) leaves the invoker's own, 30 s. |
| `consumer.id` | String |  | How this node names itself to the broker. |
| `default.version` | String | `1.0.0` | The version a contract gets when it names none. |
| `discovery.flavor` | String |  | Which transport this node ANNOUNCES and HEARS over, when that is not the flavor above. The announcement is a publish to the broker either way; what this changes is where the events come from. |
| `flavor` | String | `fennec.rest` | The RSA configuration type this node speaks. |
| `import.flavors` | String[] |  | Which configuration types this node imports and calls over, when that is not the flavor above, e.g. fennec.rest, fennec.mqtt (#349): one admin each, and the client asks the broker for all of them and waits for an invoker of each. |
| `import.interfaces` | String[] |  | The interfaces this node may import: full names, or packages with everything below them as com.acme.api.\*. Everything else is served from this framework only. Empty: every interface somebody waits for, with a warning; \* says the same without it. |
| `import.policy` | String | `promiscuous` | promiscuous imports everything anyone waits for; manual imports nothing. |
| `max.body.bytes` | Long | `0` | How many bytes an answer may have. Zero leaves the default of one megabyte (text over REST: 16). A smaller limit than that holds for answers over a messaging broker only. |
| `mqtt.url` | String | `tcp://localhost:1883` | The MQTT broker used by the MQTT flavor — for calling services announced over it, for hearing events, or both. Ignored by a node that speaks only REST. |
| `mqtt.version` | Integer | `3` | Which MQTT this node's MQTT connections speak: 3 (MQTT 3.1.1, the default) or 5. Nodes need not agree — a broker carries messages between the two. Needs the MQTT 5 binding in the launch. |
| `policy` | String | `promiscuous` | Kept for completeness; a consumer has nothing to export, and its admin points at the distribution that exports nothing. |
| `provider.heartbeat.seconds` | Long | `30` | How often this node tells the broker it is still there. |
| `reconnect.max.attempts` | Integer | `-1` | Failed connect attempts in a row after which a messaging connection of this node gives up on its broker (#297) and what it served is withdrawn. 0 never gives up (a node without an orchestrator to restart it); less than 0 (the default) leaves the messaging library's own, 100. |
| `reconnect.max.delay.seconds` | Long | `-1` | The longest wait between two connect attempts; 0 or less (the default) leaves the messaging library's own, 30 s. |
| `registry.name` | String | `rsa-consumer` | What this node's local service registry is called. |
| `reply.timeout.seconds` | Integer | `0` | How long a call over a messaging broker waits for its answer (#394); 0 or less (the default) leaves the invoker's own, 10 s. |
| `scope` | String |  | Space-separated scopes to ask for; empty asks for the client's defaults. |
| `session.interval.seconds` | Long | `0` | The consumer session interval; 0 switches sessions off. |
| `start.conditions` | String[] |  | The same for conditions this node needs for its start only (#414): once such a condition held, it stays here until the node ends. No id is in both lists. Empty: none. |
| `tls.keystore` | String |  | This node's certificate and key (PKCS12). Its CN should be the client id, so the node is one name for the broker and for the providers it calls. |
| `.tls.keystore.password` | Password |  | The password of the key store and of its key. |
| `tls.truststore` | String |  | The authorities whose server certificates this node believes. Empty: the JVM's. |
| `.tls.truststore.password` | Password |  | The password of the trust store. |
| `token.uri` | String |  | The identity provider's token endpoint. With it this node calls the broker and the providers it imports with a token of its own (client credentials). Empty means it calls without one. |
| `topic.prefix` | String | `ddsr/rpc` | The prefix calls served over MQTT use. It has to match the providers' own. |

### Fennec Services RSA Provider Role

`org.eclipse.fennec.services.rsa.provider` — bundle `org.eclipse.fennec.services.rsa.config`

Everything a node that exports services has to decide. The individual configurations for the client, the transports, the registry, the admin and the topology manager are derived from this one.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `amqp.url` | String | `amqp://localhost:5672` | The AMQP broker a node that serves over fennec.amqp listens on, e.g. amqp://localhost:5672, with the virtual host as its path and without user or password — it is announced with every export. |
| `answer.timeout.seconds` | Integer | `0` | How many seconds a method that answers later (a Promise, a CompletionStage, a Future) may take over REST before the caller is told 504. Zero leaves the default of 600, a negative number sets no limit. |
| `audiences` | String[] |  | What a token for this node must carry one of — usually its own client id. |
| `body.timeout.seconds` | Integer | `0` | How many seconds the body of a call over REST may take to arrive before the call is refused with 408. Zero leaves the default of 60, a negative number sets no limit. |
| `broadcast.buffer` | Integer | `0` | How many values of a broadcast this node holds before the contract's overflow policy decides; 0 or less (the default) leaves the invoker's own, 256. |
| `broker.authentication` | String | `token` | How this node proves itself to the broker: token, or certificate — the key store below, for a broker in mode mtls. With certificate the broker gets no token; calls to providers keep theirs. |
| `broker.url` | String | `http://localhost:8887/ddsr/rest` | Where the DDSR broker is. The client and the discovery both use it, because discovery talks to the broker through that very client. |
| `client.id` | String |  | This node's client id at the identity provider — its identity, and its consumer id unless one is said above. |
| `.client.secret` | Password |  | The client's secret. |
| `conditions` | String[] |  | The ids of conditions at the broker this node follows (#407): each is an OSGi Condition here while it holds, after fennec.services.ready, which comes with them. Needs the bundle org.eclipse.fennec.conditions.client in the launch. Empty: none. |
| `connect.timeout.seconds` | Integer | `0` | How long a call waits for the connection to the messaging broker, which the first call opens; 0 or less (the default) leaves the invoker's own, 30 s. |
| `consumer.id` | String |  | How this node names itself to the broker. Empty lets the client choose. |
| `context.path` | String | `services` | The servlet context this node's endpoints live under. |
| `default.version` | String | `1.0.0` | The version a contract gets when it names none. |
| `discovery.flavor` | String |  | Which transport this node ANNOUNCES and HEARS over, when that is not the flavor above. The announcement is a publish to the broker either way; what this changes is where the events come from. |
| `encoding` | String |  | The content type calls and answers are encoded in where this node serves over a messaging broker (fennec.mqtt, fennec.amqp), e.g. application/json. Empty is XMI. The launch needs a resource factory registered for it — emf.codec for JSON. |
| `export.flavors` | String[] |  | Which configuration types this node EXPORTS over, when that is not the flavor above, e.g. fennec.rest, fennec.mqtt (#349). One distribution and one admin each; a service exported over several gets one endpoint per flavor. Serving and announcing are two halves and a deployment may split them — MQTT export with REST discovery, or the reverse. |
| `failures.told` | String[] |  | Exception classes, by their full name, whose message reaches the caller though the contract does not declare them. Only the class itself counts, not one derived from it. Name one only when its messages are written for whoever calls; the contract is the better place to say so. Empty: a caller is told a number, the reason is in the log. |
| `flavor` | String | `fennec.rest` | The RSA configuration type this node speaks, unless the export flavors, the import flavors or the discovery flavor below say otherwise. One admin is configured per flavor, which is what makes another one another configuration rather than a change to the admin. |
| `http.host` | String | `0.0.0.0` | The interface to bind. |
| `http.id` | String | `ddsrHttp` | Ties the whiteboard to the HTTP runtime this node writes. Only matters where several HTTP runtimes exist in one framework. |
| `http.port` | Integer | `8080` | The port this node serves its endpoints on. |
| `import.flavors` | String[] |  | Which configuration types this node IMPORTS and calls over, when that is not the flavor above, e.g. fennec.rest, fennec.mqtt (#349): what its client asks the broker for and waits for an invoker of. Independent of what it exports — a node may serve over REST and call a service offered only over MQTT. Calling over MQTT or AMQP needs the messaging client in the launch, not the bundle that serves over it. |
| `import.interfaces` | String[] |  | The interfaces this node may import: full names, or packages with everything below them as com.acme.api.\*. Everything else is served from this framework only. Empty: every interface somebody waits for, with a warning; \* says the same without it. |
| `import.policy` | String | `promiscuous` | promiscuous imports everything anyone waits for; manual imports nothing. |
| `issuer` | String |  | The issuer of the tokens this node accepts for what it serves. With it, a contract that demands authentication (@RolesAllowed) is exported; without it, it is not. Empty means this node verifies nothing. |
| `jwks.uri` | String |  | Where the issuer's signing keys are fetched. |
| `manage.http` | Boolean | `true` | Whether this node writes the HTTP runtime and whiteboard configurations. Turn it off where something else already owns them; then state the public URL. |
| `max.body.bytes` | Long | `0` | How many bytes the body of a call may have before it is refused (413 over REST). Zero leaves the default of one megabyte. Over a messaging broker the broker has a limit of its own. |
| `mqtt.url` | String | `tcp://localhost:1883` | The MQTT broker used by the MQTT flavor, e.g. tcp://localhost:1883 — for serving calls, for hearing events, or both. Ignored by a node that speaks only REST. |
| `mqtt.version` | Integer | `3` | Which MQTT this node's MQTT connections speak: 3 (MQTT 3.1.1, the default) or 5. Nodes need not agree — a broker carries messages between the two. Needs the MQTT 5 binding in the launch. |
| `policy` | String | `promiscuous` | promiscuous exports everything that asks; manual exports nothing on its own. |
| `provider.heartbeat.seconds` | Long | `30` | How often this node tells the broker it is still there. |
| `public.host` | String |  | The host name to derive the public URL from. Leave empty for localhost. |
| `public.url` | String |  | The address consumers should dial. Leave empty to derive it from the port and the context path, which is right unless something sits in front of this node. |
| `reconnect.max.attempts` | Integer | `-1` | Failed connect attempts in a row after which a messaging connection of this node gives up on its broker (#297) and what it served is withdrawn. 0 never gives up (a node without an orchestrator to restart it); less than 0 (the default) leaves the messaging library's own, 100. |
| `reconnect.max.delay.seconds` | Long | `-1` | The longest wait between two connect attempts; 0 or less (the default) leaves the messaging library's own, 30 s. |
| `registry.name` | String | `rsa-provider` | What this node's local service registry is called. |
| `reply.timeout.seconds` | Integer | `0` | How long a call over a messaging broker waits for its answer (#394); 0 or less (the default) leaves the invoker's own, 10 s. |
| `scope` | String |  | Space-separated scopes to ask for; empty asks for the client's defaults. |
| `scope.claim` | String | `scope` | Where scopes are read from: 'scope', or 'realm_access.roles' for roles. |
| `session.interval.seconds` | Long | `0` | The consumer session interval; 0 switches sessions off. |
| `start.conditions` | String[] |  | The same for conditions this node needs for its start only (#414): once such a condition held, it stays here until the node ends. No id is in both lists. Empty: none. |
| `subject.claim` | String | `sub` | Which claim names a caller: 'sub', or 'azp' for Keycloak client credentials. |
| `tls.keystore` | String |  | This node's certificate and key (PKCS12). Its CN should be the client id, so the node is one name for the broker and for the providers it calls. |
| `.tls.keystore.password` | Password |  | The password of the key store and of its key. |
| `tls.truststore` | String |  | The authorities whose server certificates this node believes. Empty: the JVM's. |
| `.tls.truststore.password` | Password |  | The password of the trust store. |
| `token.uri` | String |  | The identity provider's token endpoint. With it this node calls the broker and the providers it imports with a token of its own (client credentials). Empty means it calls without one. |
| `topic.prefix` | String | `ddsr/rpc` | Calls served over MQTT arrive under &lt;prefix&gt;/req/… and are answered under &lt;prefix&gt;/res/…. One prefix per deployment keeps two of them on one broker apart. |

## The client

### DDSR Java Client

`org.eclipse.fennec.services.client` — bundle `org.eclipse.fennec.services.client.java`

Transport-agnostic DDSR client SDK

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `consumer.id` | String |  | Symbolic identity attached to lookups and to the broker session. Generated (consumer-&lt;uuid&gt;) when empty. |
| `greedy.rebind` | Boolean | `false` | UPDATE_POLICY.md §3: rebind locators to the successor as soon as the broker announces UPGRADE_AVAILABLE (true), or keep the current registration until the broker retires it (false, default). |
| `invokers.target` | String | `(fennec.invokers=REST)` | LDAP filter over the flavors there is an invoker for (fennec.invokers). The client starts once it matches and stops when it no longer does. It should name the supported flavors, e.g. (&amp;(fennec.invokers=REST)(fennec.invokers=MQTT)). |
| `provider.heartbeat.seconds` | Long | `30` | Provider liveness (#52, UPDATE_POLICY.md §4): interval of the heartbeat sent for every live registration. The broker retires a registration after two missed heartbeats (PROVIDER_LOST); a registration the broker lost is published again. 0 disables heartbeats — the broker then never retires this provider for silence. |
| `session.interval.seconds` | Long | `600` | Interval of the idempotent session PUT (acquire+release+heartbeat in one, ACQUISITION.md §4). Should be half the broker's expiry. 0 disables sessions. |
| `supported.flavors` | String | `REST` | Comma-separated list of FlavorKind values the consumer can speak (REST, MQTT) |

### Fennec Services API key

`org.eclipse.fennec.services.client.rest.apikey` (factory) — bundle `org.eclipse.fennec.services.client.rest`

An API key this node presents to an endpoint whose flavor offers an ApiKeyScheme

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `host` | String | **required** | Required. Where the key goes, scheme://host[:port] as the endpoint's flavor names it. \* sends it to every endpoint that offers such a scheme |
| `.key` | Password | **required** | The key itself |
| `scheme` | String | `*` | The name of the ApiKeyScheme in the endpoint's flavor, e.g. api_key; \* for any |

### DDSR REST Event Source

`org.eclipse.fennec.services.client.rest.events` — bundle `org.eclipse.fennec.services.client.rest`

Subscription to the broker's SSE event stream

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `flavors` | String | `REST` | Comma-separated flavor kinds this consumer can speak. The broker sends every event; those of other flavors are left out here. Empty means no filter. |
| `reconnect.seconds` | Integer | `3` | How long the client waits before retrying a dropped stream, at least one. Doubled with every attempt that fails, up to 15 seconds or this value if it is larger. |

### DDSR REST Client Transport

`org.eclipse.fennec.services.client.rest` — bundle `org.eclipse.fennec.services.client.rest`

HTTP target for the BrokerCatalog/Implementations/Lookup REST proxies

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `answer.timeout.millis` | Long | `120000` | How long reading one answer may take in all, once its status is there. The read timeout starts again with every byte, so without this an answer sent byte by byte holds its caller for ever. Not for event streams. 0 = no limit. |
| `broker.tokens.target` | String | `(fennec.tokens=none)` | Which token supplier this node shows the broker a token of, as the target of the reference: (fennec.tokens=oauth) for the client-credentials supplier, (fennec.tokens=none) for a node that shows none — against an open broker, or one it proves itself to by certificate (the TLS key store below). |
| `broker.url` | String | `http://localhost:8887/ddsr/rest` | Base URL of the broker REST endpoint, e.g. http://localhost:8887/ddsr/rest |
| `connect.timeout.millis` | Long | `3000` | TCP connect timeout for broker and service calls (#59). 0 = transport default. |
| `max.body.bytes` | Long | `0` | The largest answer of the broker or a provider this node reads; a larger one is a failure. 0 = 1 MiB for a document, 16 MiB for text. Also bounds one value of a stream. |
| `origin.label` | String |  | Which system this is, for the X-DDSR-Origin header every call carries (#125): a deployment name such as payments-prod-eu. The other half of the origin is the framework UUID and is taken from the runtime. Deliberately not a host name — name the system, not the machine. |
| `provider.tokens.target` | String | `(fennec.tokens=none)` | Which token supplier calls to providers take their tokens from, asked per audience: (fennec.tokens=oauth) or (fennec.tokens=none). |
| `read.timeout.millis` | Long | `10000` | Time to wait for a response after the request was sent (#59). A registered provider that no longer answers surfaces as a transport failure instead of a hang. 0 = transport default. |
| `tls.keystore` | String |  | The certificate and key this node shows to a server that asks for one (mode mtls, SECURITY.md §7d). Empty: it shows none. |
| `.tls.keystore.password` | Password |  | The password of the key store and of its key. |
| `tls.keystore.type` | String | `PKCS12` | PKCS12 or JKS. |
| `tls.truststore` | String |  | The authorities whose server certificates this node believes. Empty: the JVM's own. |
| `.tls.truststore.password` | Password |  | The password of the trust store. |
| `tls.truststore.type` | String | `PKCS12` | PKCS12 or JKS. |

### Fennec Services Messaging Invoker

`org.eclipse.fennec.services.client.messaging.invoker` — bundle `org.eclipse.fennec.services.client.messaging`

How this runtime calls services announced over a messaging broker (MQTT, AMQP).

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `broadcast.buffer` | Integer | `256` | How many values of a stream every receiver shares (#252) this node holds before the contract's overflow policy decides: wait, drop the oldest, or fail. Zero or less leaves the messaging instance's own size. |
| `connect.timeout.seconds` | Integer | `30` | How long a call waits for the connection to the messaging broker before its answer is waited for. The first call to a broker opens that connection, and creating it and connecting can take longer than an answer may (#286); it is waited for on its own, so the reply timeout stays the time an answer may take. |
| `credentials.brokers` | String[] |  | The messaging brokers that get the user name and the password: a host, host:port, or a broker URL (a TLS one means TLS only). Which broker a call goes to is what a provider announces, so every other broker is connected to without them. Empty: the brokers this node has connections of its own to, for its events and for what it serves. |
| `max.body.bytes` | Long | `0` | How many bytes the document of an answer may have. Zero leaves the default of one megabyte per message; a larger value also raises what this node's connections accept and send. The messaging broker has a limit of its own. |
| `mqtt.version` | Integer | `3` | Which MQTT this connection speaks to an MQTT broker: 3 (MQTT 3.1.1, the default) or 5. A broker carries messages between the two, so nodes need not agree; 5 adds the broker's flow control (receiveMaximum) on this connection. Needs the MQTT 5 binding in the launch. Means nothing with an amqp:// URL. |
| `.password` | Password |  | The user's password. |
| `provider.tokens.target` | String | `(fennec.tokens=none)` | Which token supplier calls to providers whose flavor names a bearer scheme take their tokens from, asked per audience (#345): (fennec.tokens=oauth) or (fennec.tokens=none). The token travels in the envelope of the call. |
| `reconnect.max.attempts` | Integer | `-1` | Failed connect attempts in a row after which this connection gives up on its broker (#297): what it served is withdrawn and the runtime service shows the link as closed. 0 never gives up; less than 0 (the default) leaves the messaging library's own, 100. |
| `reconnect.max.delay.seconds` | Long | `-1` | The longest wait between two connect attempts; 0 or less (the default) leaves the messaging library's own, 30 s. |
| `reply.timeout.seconds` | Integer | `10` | How long a call waits for its answer before failing. The call was sent, so the proxy does not repeat it: the locator binds to another provider for the next call, and the caller learns that this one may have been carried out. |
| `stream.window` | Integer | `512` | How many values the streams of one MQTT connection may have waiting unread, together. Stay below what the broker queues for a connection (max_queued_messages of Mosquitto, 1000): it drops what is beyond without a word. Each new stream gets half of what is left, at least one. Zero or less for no limit. |
| `tls.keystore` | String |  | The certificate and key this node shows brokers announced with a TLS URL (ssl://, amqps://; PKCS12). Over MQTT its CN becomes the consumer segment of the reply topics — the name a broker's ACL lets read them. |
| `.tls.keystore.password` | Password |  | The password of the key store and of its key. |
| `tls.truststore` | String |  | The authorities whose broker certificates this node believes (PKCS12). Empty: the JVM's. |
| `.tls.truststore.password` | Password |  | The password of the trust store. |
| `username` | String |  | The user this node connects to brokers as. Empty: the broker's default. Stated here and never in a broker URL — the URL is what a flavor announces. Shown only to the brokers of credentials.brokers. |

### DDSR Client MQTT Event Transport

`org.eclipse.fennec.services.client.mqtt` — bundle `org.eclipse.fennec.services.client.messaging`

Receives lifecycle events over MQTT. Requires configuration to start.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `broker.url` | String | `tcp://localhost:1883` | e.g. tcp://localhost:1883 for MQTT or amqp://localhost:5672 for AMQP. The scheme says which, and with it what this source is: ddsr.event.transport=mqtt or =amqp. |
| `client.id` | String |  | MQTT client identifier of this consumer. Empty: ddsr-consumer- and the first characters of the framework's UUID, so that two nodes never share one — a broker disconnects the older of two connections with the same id. |
| `mqtt.version` | Integer | `3` | Which MQTT this connection speaks to an MQTT broker: 3 (MQTT 3.1.1, the default) or 5. A broker carries messages between the two, so nodes need not agree; 5 adds the broker's flow control (receiveMaximum) on this connection. Needs the MQTT 5 binding in the launch. Means nothing with an amqp:// URL. |
| `.password` | Password |  | The password of that user. |
| `qos` | Integer | `0` | Subscription quality of service. |
| `reconnect.max.attempts` | Integer | `-1` | Failed connect attempts in a row after which this connection gives up on its broker (#297): what it served is withdrawn and the runtime service shows the link as closed. 0 never gives up; less than 0 (the default) leaves the messaging library's own, 100. |
| `reconnect.max.delay.seconds` | Long | `-1` | The longest wait between two connect attempts; 0 or less (the default) leaves the messaging library's own, 30 s. |
| `tls.keystore` | String |  | The certificate and key this node shows the MQTT broker (PKCS12), with an ssl:// broker URL. Its CN is the node's name there — the user an ACL is written for. |
| `.tls.keystore.password` | Password |  | The password of the key store and of its key. |
| `tls.truststore` | String |  | The authorities whose MQTT broker certificate this node believes (PKCS12). Empty: the JVM's. |
| `.tls.truststore.password` | Password |  | The password of the trust store. |
| `topic.prefix` | String | `ddsr/events` | Must match the broker-side prefix; the source subscribes to &lt;prefix&gt;/#. Given the way MQTT writes it; on AMQP it is the routing key ddsr.events.#. |
| `username` | String |  | Who this node is to a messaging broker that asks for a name and a password. Never in the URL. |

## Serving a contract from its document

One factory configuration per contract ([Transports](TRANSPORTS.md)).

### Generic REST distribution

`org.eclipse.fennec.services.provider.rest` (factory) — bundle `org.eclipse.fennec.services.provider.rest`

Serves one contract over REST from its published model.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `answer.timeout.seconds` | Integer | `0` | How many seconds a service that answers later (a Promise, a CompletionStage, a Future) may take before the caller is told 504. Zero leaves the default of 600, a negative number sets no limit. |
| `audiences` | String[] |  | Mode bearer: the audiences a token for this endpoint carries; a caller asks for a token of the first. |
| `body.timeout.seconds` | Integer | `0` | How many seconds a request body may take to arrive before the call is refused with 408. Zero leaves the default of 60, a negative number sets no limit. |
| `broker.url` | String |  | Only used to name the contract in the publish body: the announcement references &lt;broker&gt;/catalog/&lt;name&gt; instead of carrying a second copy of the contract. The transport to the broker is configured on the client's REST proxy, not here. |
| `ddsr.contract` | String | **required** | Name of the contract this configuration serves. |
| `failures.told` | String[] |  | Exception classes, by their full name, whose message reaches the caller though the contract does not declare them. Only the class itself counts, not one derived from it. Name one only when its messages are written for whoever calls; the contract is the better place to say so. Empty: a caller is told a number, the reason is in the log. |
| `issuer` | String |  | Mode bearer: the issuer this node's verifier trusts, announced in the published flavor's bearer scheme when the document names none — so a caller knows which token to bring. |
| `jwks.uri` | String |  | Mode bearer: where the keys are. |
| `max.body.bytes` | Long | `0` | How many bytes of a request body are read before the call is refused with 413. Zero leaves the default of one megabyte. |
| `max.streams` | Integer | `0` | How many streams of this contract may be open at once before the next is refused with 503. Zero leaves the default of 10000, a negative number sets no limit. |
| `model.bundle` | String |  | Symbolic name of the bundle carrying the implementation document. The model travels with the provider that serves it, not with this component. |
| `model.entry` | String |  | Path of the document inside that bundle, e.g. model/binding-probe.xmi. It holds the ServiceProvider whose implementation is served, and the contract it references — one document, so every reference in it resolves wherever it is read. |
| `model.url` | String |  | Where the document is read from when it is in no bundle, e.g. file:/var/lib/bridge/petstore.xmi — a contract made at runtime (#301). Either this or model.bundle and model.entry. |
| `osgi.jakartars.application.base` | String |  | Where the Jakarta REST whiteboard mounts this application. Leave empty to take the flavor's basePath, which is the usual case. |
| `public.url` | String |  | Where consumers reach this deployment, e.g. http://host:9091/payments. Where an instance runs is deployment, not contract, so it is stated here and written into the published flavor — the modelled basePath is appended to it. Needed, and an absolute URL, where publish is true. |
| `publish` | Boolean | `false` | Whether this component also announces the implementation to the broker. With it, a provider is a configuration and a service and no code at all; without it, something else does the announcing and this only serves. |
| `scope.claim` | String |  | Mode bearer: where the verifier reads roles from. |
| `service.filter` | String | **required** | Which service implements the contract, as an LDAP filter — usually (ddsr.contract=&lt;name&gt;). A filter rather than a typed reference on purpose: an implementation registers under whatever interface it has, and a generic transport must not require it to be one this bundle knows. |
| `trusted.issuers` | String[] |  | Mode mtls: the DNs of the authorities this node accepts, announced in the flavor's client-certificate scheme. |

### Generic messaging distribution

`org.eclipse.fennec.services.provider.messaging` (factory) — bundle `org.eclipse.fennec.services.provider.messaging`

Serves one contract over a messaging broker (MQTT, AMQP) from its published model.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `audiences` | String[] |  | The audiences a token for this contract carries; a caller asks for a token of the first. |
| `broker.url` | String |  | Only used to name the contract in the publish body: the announcement references &lt;broker&gt;/catalog/&lt;name&gt; instead of carrying a second copy of it. |
| `ddsr.contract` | String | **required** | Name of the contract this configuration serves. |
| `issuer` | String |  | Checks callers per call (#345): the issuer this node's verifier trusts, announced in the flavor's bearer scheme when the document names none. Callers then carry a token in the envelope of every call, and each operation is held to its requirement. Empty: the document says who checks. |
| `jwks.uri` | String |  | Where the keys are. |
| `messaging.broker` | String | **required** | Where this deployment listens, e.g. tcp://localhost:1883 or amqp://localhost:5672 — a URL of the protocol the document's flavor speaks. Where an instance runs is deployment and not contract, so it is stated here and written into the announced flavor. Empty keeps what the document says. |
| `model.bundle` | String |  | Symbolic name of the bundle carrying the implementation document. |
| `model.entry` | String |  | Path of the document inside that bundle, e.g. model/payment-mqtt.xmi. |
| `model.url` | String |  | Where the document is read from when it is in no bundle, e.g. file:/var/lib/bridge/petstore.xmi — a contract made at runtime (#301). Either this or model.bundle and model.entry. |
| `publish` | Boolean | `false` | Whether this component also announces the implementation to the broker. |
| `scope.claim` | String |  | Where the verifier reads roles from, e.g. realm_access.roles. |
| `service.filter` | String | **required** | Which service implements the contract, as an LDAP filter — usually (ddsr.contract=&lt;name&gt;). A filter rather than a typed reference, for the reason the REST twin gives: an implementation registers under whatever interface it has, and a generic transport must not require it to be one this bundle knows. |

### Fennec Services Messaging Distribution Connection

`org.eclipse.fennec.services.provider.messaging.connection` — bundle `org.eclipse.fennec.services.provider.messaging`

Who this node is to the messaging brokers its flavors announce (MQTT, AMQP).

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `failures.told` | String[] |  | Exception classes, by their full name, whose message reaches the caller though the contract does not declare them. Only the class itself counts, not one derived from it. Name one only when its messages are written for whoever calls; the contract is the better place to say so. Empty: a caller is told a number, the reason is in the log. |
| `max.body.bytes` | Long | `0` | How many bytes the document of a call may have. Zero leaves the default of one megabyte per message; a larger value also raises what this node's connection accepts and sends. The messaging broker has a limit of its own. |
| `max.open.streams` | Integer | `256` | How many streams (operations that answer with many values) this node sends at once over all its messaging connections. One more is refused, and its caller told so. Zero or less for no limit. |
| `mqtt.version` | Integer | `3` | Which MQTT this connection speaks to an MQTT broker: 3 (MQTT 3.1.1, the default) or 5. A broker carries messages between the two, so nodes need not agree; 5 adds the broker's flow control (receiveMaximum) on this connection. Needs the MQTT 5 binding in the launch. Means nothing with an amqp:// URL. |
| `.password` | Password |  | The user's password. |
| `reconnect.max.attempts` | Integer | `-1` | Failed connect attempts in a row after which this connection gives up on its broker (#297): what it served is withdrawn and the runtime service shows the link as closed. 0 never gives up; less than 0 (the default) leaves the messaging library's own, 100. |
| `reconnect.max.delay.seconds` | Long | `-1` | The longest wait between two connect attempts; 0 or less (the default) leaves the messaging library's own, 30 s. |
| `tls.keystore` | String |  | The certificate and key this node shows brokers announced with a TLS URL (ssl://, amqps://; PKCS12). Over MQTT its CN is the provider's name there — the user an ACL lets read requests and write replies. |
| `.tls.keystore.password` | Password |  | The password of the key store and of its key. |
| `tls.truststore` | String |  | The authorities whose broker certificates this node believes (PKCS12). Empty: the JVM's. |
| `.tls.truststore.password` | Password |  | The password of the trust store. |
| `username` | String |  | The user this node connects to brokers as. Empty: the broker's default. Stated here and never in a broker URL — the URL is what a flavor announces. |

## Security

What each mode needs is in [Security](SECURITY.md).

### Fennec Services OAuth client credentials

`org.eclipse.fennec.services.security.oauth` — bundle `org.eclipse.fennec.services.security.oauth`

Obtains the bearer token a node shows the broker.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `client.id` | String |  | The node's client id — its identity. |
| `.client.secret` | Password |  | The client's secret. Never logged. |
| `scope` | String |  | Space-separated scopes to ask for; empty asks for the client's defaults. A provider that announces one of them as its audience is not shown a token: it is the broker's. |
| `token.uri` | String |  | The identity provider's token endpoint, e.g. http://keycloak:8080/realms/fennec/protocol/openid-connect/token. Empty means this node shows no token. |

### Fennec Services bearer token verifier

`org.eclipse.fennec.services.security.jwt` — bundle `org.eclipse.fennec.services.security.jwt`

Verifies bearer tokens of one issuer — the shape of a BearerTokenScheme in the model.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `audiences` | String[] |  | Accepted aud values; a token must carry at least one of them. |
| `clock.skew.seconds` | Integer | `30` | Tolerance on exp and nbf. |
| `issuer` | String |  | The expected iss claim, e.g. http://localhost:9080/auth/realms/dim. Empty means no verifier on this node. |
| `jwks.uri` | String |  | Where the signing keys are fetched; may be an internal address, e.g. http://keycloak:8080/auth/realms/dim/protocol/openid-connect/certs. |
| `scope.claim` | String | `scope` | Dot path of the claim that carries the scopes: 'scope' (OAuth, one space-separated string) or e.g. 'realm_access.roles' (Keycloak, a list). |
| `subject.claim` | String | `sub` | The claim that names the caller — what a registration's owner and a session's consumerId are held against. 'sub' is the standard; a client-credentials token from Keycloak carries the service account's generated id there, and 'azp' — the client id — is the stable, readable name of the node. |

### Fennec Services Caller Identity

`org.eclipse.fennec.services.security.identity` — bundle `org.eclipse.fennec.services.security.jwt`

Which token source stands for this node when it calls a service in its own framework.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `tokens.target` | String | `(fennec.tokens=oauth)` | Target filter on the TokenSupplier. |

### Fennec Services Client Certificate Verification

`org.eclipse.fennec.services.security.mtls` — bundle `org.eclipse.fennec.services.security.mtls`

How this node reads the client certificates of mode fennec.auth=mtls.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `gateway.addresses` | String[] |  | The remote addresses the gateway header is believed from. Empty with a header set: from nobody. |
| `gateway.header` | String |  | The request header a gateway that ended TLS puts the client certificate in (PEM, URL-encoded PEM or base64 DER). Empty: only the TLS session counts. |
| `roles` | String[] |  | subject=role,role per entry: the roles a certificate's CN holds here, whichever trusted issuer it is from. A certificate carries none of its own. |
| `trusted.issuers` | String[] |  | DNs of the authorities whose client certificates are accepted. Empty: whatever the TLS trust store (or the gateway) accepted. |

## Conditions and tags

[Conditions](CONDITIONS.md), [Tags](TAGS.md).

### Fennec conditions of this node

`org.eclipse.fennec.conditions.client` — bundle `org.eclipse.fennec.conditions.client`

Which conditions at the broker this node follows.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `conditions` | String[] |  | The ids of conditions registered at the broker. Each is registered here as an OSGi Condition with that osgi.condition.id while it holds, after fennec.services.ready, which is always followed. |
| `start.conditions` | String[] |  | The same, but needed for the start of this node only: once such a condition held, it stays here until the node ends, whatever becomes of it at the broker. No id is in both lists. |

### Fennec remote condition

`org.eclipse.fennec.conditions.client.condition` (factory) — bundle `org.eclipse.fennec.conditions.client`

Registers an OSGi Condition while a condition over distributed services holds. With match.all or match.none the condition is this node's own; without, the one of this id at the broker is followed.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `condition.id` | String | **required** | The osgi.condition.id of the Condition, and the id of the condition at the broker. |
| `hold.seconds` | Integer | `0` | How long the condition outlives an interruption. For this node's own conditions; one at the broker says it itself. |
| `match.all` | String[] |  | Services that must be there: a contract's name, then optionally ;minimum=&lt;number&gt; and ;filter=&lt;LDAP filter&gt;, the filter last. |
| `match.none` | String[] |  | Services that must not be there, written the same way. |

### Fennec condition service

`org.eclipse.fennec.conditions.service` — bundle `org.eclipse.fennec.conditions.service`

Conditions over services and where their definitions are kept.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `given.content` | String |  | The same as the content of such a file. Both may be used at once. Empty: none. |
| `given.file` | String |  | An XMI file with conditions that belong to this configuration: nobody replaces or removes them while the service runs, and they count over kept ones with the same id. If one of them cannot be taken, the service does not become ready. Empty: none. |
| `max.entries.per.owner` | Integer | `1000` | How many entries, services, conditions and reports, the conditions of one consumer session may have together. |
| `report.grace.seconds` | Integer | `60` | How long after the start a condition is unknown instead of not satisfied while only reports are missing. Reports do not survive a restart, so this has to be longer than reporters take to repeat theirs. |
| `store.file` | String | `conditions.xmi` | The XMI file the definitions are kept in; relative to the working directory. |

### Fennec conditions of consumer sessions

`org.eclipse.fennec.conditions.ddsr.session` — bundle `org.eclipse.fennec.conditions.ddsr`

Whether consumers may define conditions of their own

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `allowed` | Boolean | `true` | false: only who has the role condition-admin defines conditions, everybody else reads |

### Fennec tag service

`org.eclipse.fennec.tags.service` — bundle `org.eclipse.fennec.tags.service`

The tag overlay and where it keeps its tags.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `max.requests` | Integer | `10000` | How many requests for tags may wait for an administrator. Beyond it a request is not filed; it comes again with the next registration. |
| `max.tags.per.target` | Integer | `100` | How many of the tags one target asks for are looked at; the rest is ignored. |
| `store.file` | String | `tags.xmi` | The XMI file the tags are kept in; relative to the working directory. |

### Fennec tag facade

`org.eclipse.fennec.tags.ddsr.facade` — bundle `org.eclipse.fennec.tags.ddsr`

The broker's consumer API under a tag.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `auth.mode` | String | `bearer` | The broker's mode — bearer, bearer-optional, mtls or none — from the same placeholder. |

## The broker

The container image fills these from environment variables, which are listed in [Deployment](DEPLOYMENT.md).

### DDSR Broker Self-Publisher

`org.eclipse.fennec.services.broker.rest` — bundle `org.eclipse.fennec.services.broker.core`

Self-publication of the broker's REST endpoints into its own catalog

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `audiences` | String[] |  | The audiences a token for the broker carries. |
| `auth.mode` | String | `bearer` | The broker's mode, from the same placeholder as its applications: bearer, mtls or none. |
| `issuer` | String |  | The issuer the broker's verifier accepts. |
| `jwks.uri` | String |  | Where the issuer's signing keys are. |
| `public.url` | String | `http://localhost:8887/ddsr/rest` | External URL where the broker's REST endpoint is reachable. The authority part (scheme://host:port) becomes RestFlavor.host; the path becomes RestFlavor.basePath. Consumers use this to build operation URLs without any client-side fallback config. |
| `scope.claim` | String | `scope` | Where the verifier reads roles and scopes from. |
| `trusted.issuers` | String[] |  | Mode mtls: the DNs of the authorities whose client certificates the broker accepts, as its flavors announce them. Empty: the trust store decides. |

### DDSR Broker Core

`org.eclipse.fennec.services.broker.core` — bundle `org.eclipse.fennec.services.broker.core`

Configuration for the in-memory DDSR broker

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `catalog.max.contracts` | Integer | `20000` | The most contracts the catalog takes. 0 or less sets no limit. |
| `catalog.principal.max.contracts` | Integer | `5000` | The most contracts one principal may add to the catalog. 0 or less sets no limit. |
| `cold.after.seconds` | Long | `0` | Optional storage policy (ACQUISITION.md §10): a registration that held no lease and saw no lookup on its interfaces for this long is parked on disk but stays discoverable (the next lookup rehydrates it). The sweep runs at a quarter of this value. 0 (default) disables the policy. |
| `cutover.grace.seconds` | Long | `30` | UPDATE_POLICY.md §2.3: failover window of a HARD_CUTOVER when the successor leaves cutoverGraceMillis at 0. Both versions stay visible during the window. |
| `domain` | String |  | The one tenant or topology this broker serves (SECURITY.md §3), written onto every registration and session. Which callers belong to it is decided by the token verifier's issuer and audience, so a token of another domain is refused before it gets here. Empty is the single default domain. |
| `heartbeat.interval.max.seconds` | Long | `86400` | The longest interval a provider may promise its heartbeats in. One that promises a longer one is refused: until it is missed twice, a provider that is gone stays listed. 0 or less sets no limit. |
| `invariants.target` | String | `(&(osgi.condition.id=org.eclipse.fennec.emf.osgi.delegates)(emf.validation.delegate=http://www.eclipse.org/fennec/m2x/ocl/1.0))` | Filter on emf.osgi's delegates condition: the broker waits until it lists the validation delegate the gate asks, before it takes anything in. |
| `liveness.sweep.seconds` | Long | `5` | How often registrations whose provider promised heartbeats are checked for silence (#52, UPDATE_POLICY.md §4). A registration is retired with PROVIDER_LOST after two missed heartbeats. 0 disables the sweep; heartbeats are then accepted but never enforced. |
| `models.principal.max.bytes` | Long | `134217728` | The same for what one principal handed in since the start of the broker. 0 or less sets no limit. |
| `models.strict` | Boolean | `false` | Refuse a contract whose slots are typed with a payload model it does not pin in its models (#256). Pinned models must resolve in the model source either way. |
| `models.target` | String | `(fennec.models=embedded)` | Filter selecting the ModelSource: (fennec.models=embedded) for the broker's own store, (fennec.models=atlas) for the Model Atlas. |
| `models.total.max.bytes` | Long | `268435456` | The most the broker's own store of payload models takes; a model counts at least 4 KiB. When it is reached, models no contract of the catalog uses go first, if they were handed in more than an hour ago. 0 or less sets no limit. |
| `policy.sweep.seconds` | Long | `5` | How often pending DEPRECATE_AND_DRAIN drains and HARD_CUTOVER windows are checked (UPDATE_POLICY.md §2). 0 disables the sweep; policies are then never advanced. |
| `session.disconnect.grace.seconds` | Long | `60` | A consumer whose event connection went away loses its session this long afterwards, instead of waiting out the full expiry. An open connection is a free presence signal, so losing it is worth noticing sooner; a reconnect or a fresh PUT clears it, and the client reconnects within seconds, so this has to stay comfortably above that. Only transports the broker sees a connection for report this at all. 0 disables the shortcut. |
| `session.expiry.seconds` | Long | `1200` | A consumer session expires this long after its last PUT (renewal interval should be half of it, per UPDATE_POLICY/ACQUISITION: 600s renew, 1200s expire). The expiry sweep runs at a quarter of this value. 0 disables expiry. |
| `snapshot.path` | String | `./broker-state.xmi` | File system path of the XMI snapshot. Persisted synchronously after each mutation. |

### DDSR Embedded Model Store

`org.eclipse.fennec.services.broker.core.internal.EmbeddedModelStore` — bundle `org.eclipse.fennec.services.broker.core`

The broker's own store of the payload models providers hand in

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `directory` | String | `./broker-models` | Where the handed-in models are kept across restarts, relative to the working directory like the broker's snapshot. Empty keeps them in memory only. |

### DDSR Broker MQTT Event Transport

`org.eclipse.fennec.services.broker.mqtt` — bundle `org.eclipse.fennec.services.broker.mqtt`

Publishes lifecycle events to MQTT. Requires configuration to start.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `broker.url` | String | `tcp://localhost:1883` | e.g. tcp://localhost:1883 for MQTT or amqp://localhost:5672 for AMQP — the scheme says which. Empty means this broker publishes no events there at all: the deployment did not ask for them. |
| `client.id` | String |  | MQTT client identifier of the broker-side publisher. Empty: ddsr-broker- and the first characters of the framework's UUID, so that two brokers on one MQTT broker never share one and disconnect each other. |
| `event.source` | String | `/fennec/services/broker` | The CloudEvents 'source' attribute of every event this transport sends: the context the event happened in, as a URI reference. Together with the event id it is what makes an event identifiable, so a deployment running more than one broker gives each its own. |
| `mqtt.version` | Integer | `3` | Which MQTT this connection speaks to an MQTT broker: 3 (MQTT 3.1.1, the default) or 5. A broker carries messages between the two, so nodes need not agree; 5 adds the broker's flow control (receiveMaximum) on this connection. Needs the MQTT 5 binding in the launch. Means nothing with an amqp:// URL. |
| `.password` | Password |  | The password of that user. |
| `publish.timeout.millis` | Long | `5000` | How long to wait for the MQTT client to accept an event before treating it as lost (#124). Without a wait, a publish that fails after the call — a dropped connection, the in-flight limit — is never noticed at all. Costs delivery latency, never broker availability: this runs on the broker's delivery thread, not under its lock. |
| `qos` | Integer | `0` | 0 fits a stream whose consumers re-snapshot on reconnect anyway. |
| `reconnect.max.attempts` | Integer | `-1` | Failed connect attempts in a row after which this connection gives up on its broker (#297): what it served is withdrawn and the runtime service shows the link as closed. 0 never gives up; less than 0 (the default) leaves the messaging library's own, 100. |
| `reconnect.max.delay.seconds` | Long | `-1` | The longest wait between two connect attempts; 0 or less (the default) leaves the messaging library's own, 30 s. |
| `tls.keystore` | String |  | The certificate and key this node shows the MQTT broker (PKCS12), with an ssl:// broker URL. Its CN is the node's name there — the user an ACL is written for. |
| `.tls.keystore.password` | Password |  | The password of the key store and of its key. |
| `tls.truststore` | String |  | The authorities whose MQTT broker certificate this node believes (PKCS12). Empty: the JVM's. |
| `.tls.truststore.password` | Password |  | The password of the trust store. |
| `topic.prefix` | String | `ddsr/events` | The one channel all events are published on. Given the way MQTT writes it; on AMQP it is a routing key, ddsr.events. |
| `username` | String |  | Who this broker is to a messaging broker that asks for a name and a password. Never in the URL. |

### Fennec Services Model Atlas source

`org.eclipse.fennec.services.models.atlas` — bundle `org.eclipse.fennec.services.models.atlas`

Reads the payload models a broker's contracts pin from a Model Atlas

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `base.uri` | String |  | Base URI of the atlas REST API, e.g. http://atlas:8080/atlas/rest; empty = no atlas |
| `connect.timeout.ms` | Integer | `5000` | Connect timeout towards the atlas, in milliseconds |
| `read.timeout.ms` | Integer | `10000` | Read timeout towards the atlas, in milliseconds |
| `scope` | String |  | The atlas scope the models are read from |
| `stage` | String | `release` | The stage a model must have reached |

### Fennec Services Model Atlas source (in-process)

`org.eclipse.fennec.services.models.atlas` — bundle `org.eclipse.fennec.services.models.atlas.local`

Reads the payload models a broker's contracts pin from a Model Atlas in the same framework

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `scope` | String |  | The atlas scope the models are read from; empty = no source |
| `stage` | String | `release` | The stage a model must have reached |

## The parts of Remote Service Admin

Derived from the role. State them only on a node wired by hand.

### Fennec Services Remote Service Admin

`org.eclipse.fennec.services.rsa` (factory) — bundle `org.eclipse.fennec.services.rsa`

One admin per configuration type: which transport it exports over and which discovery announces it are named here, not searched for.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `imports` | Boolean | `true` | Whether this admin imports endpoints of its configuration type. |
| `remote.configs.supported` | String | `fennec.rest` | e.g. fennec.rest — must be one the targeted distribution supports. |

### Fennec Services Local Registry

`org.eclipse.fennec.services.rsa.registry` — bundle `org.eclipse.fennec.services.rsa`

The local view of what this framework provides and knows.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `default.version` | String | `1.0.0` | The version a derived contract gets when the service names none. |
| `registry.name` | String | `local` | Name of this framework's service registry, as it appears in the model. |

### Fennec Services RSA Topology

`org.eclipse.fennec.services.rsa.topology` — bundle `org.eclipse.fennec.services.rsa.topology`

Whether services are exported and imported automatically, or left to whoever calls the admin.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `import.interfaces` | String[] |  | The interfaces that may be imported: full names, or packages with everything below them as com.acme.api.\*. Everything else is served from this framework only. Empty: every interface somebody waits for, with a warning; \* says the same without it. |
| `import.policy` | String | `promiscuous` | promiscuous: import what is waited for and every endpoint a discovery reports. manual: import nothing on your own. One of `promiscuous`, `manual`. |
| `policy` | String | `promiscuous` | promiscuous: export what asks, import what is waited for. manual: do nothing on your own. One of `promiscuous`, `manual`. |

### Fennec Services RSA REST Distribution

`org.eclipse.fennec.services.rsa.distribution.rest` — bundle `org.eclipse.fennec.services.rsa.distribution.rest`

Where services exported over REST are reachable.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `answer.timeout.seconds` | Integer | `0` | How many seconds a service that answers later (a Promise, a CompletionStage, a Future) may take before the caller is told 504. Zero leaves the default of 600, a negative number sets no limit. |
| `audiences` | String[] |  | The audiences a token for this node must carry one of — what a consumer asks its identity provider for, per target. |
| `body.timeout.seconds` | Integer | `0` | How many seconds a request body may take to arrive before the call is refused with 408. Zero leaves the default of 60, a negative number sets no limit. |
| `failures.told` | String[] |  | Exception classes, by their full name, whose message reaches the caller though the contract does not declare them. Only the class itself counts, not one derived from it. Name one only when its messages are written for whoever calls; the contract is the better place to say so. Empty: a caller is told a number, the reason is in the log. |
| `issuer` | String |  | The issuer of the bearer tokens this node's verifier accepts. With it, this distribution promises the intent fennec.bearer and serves contracts that demand authentication; without it, such contracts are not exported. Empty means none. |
| `jwks.uri` | String |  | Where the issuer's signing keys are fetched. |
| `max.body.bytes` | Long | `0` | How many bytes of a request body are read before a call is refused with 413. Zero leaves the default of one megabyte. |
| `max.streams` | Integer | `0` | How many streams of one exported contract may be open at once before the next is refused with 503. Zero leaves the default of 10000, a negative number sets no limit. |
| `public.url` | String | **required** | Where consumers reach this deployment, e.g. http://host:9091/services. Every exported contract is served under its own path below it. |
| `scope.claim` | String | `scope` | Where the verifier reads scopes from: 'scope', or 'realm_access.roles' for roles. |

### Fennec Services RSA AMQP Distribution

`org.eclipse.fennec.services.rsa.distribution.amqp` — bundle `org.eclipse.fennec.services.rsa.distribution.messaging`

Which broker services exported over AMQP listen on, and under which routing keys.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `audiences` | String[] |  | The audiences a token for this node must carry one of — what a consumer asks its identity provider for. |
| `broker.url` | String | **required** | The AMQP broker this deployment serves on, e.g. amqp://localhost:5672 or amqps://…, with the virtual host as its path. It is announced with every export, because a consumer dials what the flavor says — so it carries no user and no password; those belong to the connection (…provider.messaging.connection). |
| `content.type` | String |  | What calls and answers of exported services are encoded in, e.g. application/json or application/x-protobuf. An exported interface has no contract document to say it, so the deployment may; empty is XMI. The launch needs a resource factory registered for that content type — emf.codec for JSON — and so does every consumer, which reads the encoding off the announced flavor. |
| `exchange` | String | `amq.topic` | The topic exchange calls are published to. The default exists on every AMQP 0-9-1 broker. |
| `issuer` | String |  | The issuer of the bearer tokens this node's verifier accepts (#347). With it, this distribution promises the intent fennec.bearer: a contract that demands a caller is served with a bearer scheme, each call carries a token in its envelope and is held to the operation's roles. Without it, such contracts are not exported. Empty means none. |
| `jwks.uri` | String |  | Where the issuer's signing keys are fetched. |
| `routing.prefix` | String | `ddsr.rpc` | Calls arrive under &lt;prefix&gt;.&lt;provider&gt;.&lt;contract&gt;.&lt;operation&gt;. |
| `scope.claim` | String | `scope` | Where the verifier reads scopes from: 'scope', or 'realm_access.roles' for roles. |

### Fennec Services RSA MQTT Distribution

`org.eclipse.fennec.services.rsa.distribution.mqtt` — bundle `org.eclipse.fennec.services.rsa.distribution.messaging`

Which broker services exported over MQTT listen on, and under which topics.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `audiences` | String[] |  | The audiences a token for this node must carry one of — what a consumer asks its identity provider for. |
| `broker.url` | String | **required** | The MQTT broker this deployment serves on, e.g. tcp://localhost:1883. It is announced with every export, because a consumer dials what the flavor says. |
| `content.type` | String |  | What calls and answers of exported services are encoded in, e.g. application/json or application/x-protobuf. An exported interface has no contract document to say it, so the deployment may; empty is XMI. The launch needs a resource factory registered for that content type — emf.codec for JSON — and so does every consumer, which reads the encoding off the announced flavor. |
| `issuer` | String |  | The issuer of the bearer tokens this node's verifier accepts (#347). With it, this distribution promises the intent fennec.bearer: a contract that demands a caller is served with a bearer scheme, each call carries a token in its envelope and is held to the operation's roles. Without it, such contracts are not exported. Empty means none. |
| `jwks.uri` | String |  | Where the issuer's signing keys are fetched. |
| `scope.claim` | String | `scope` | Where the verifier reads scopes from: 'scope', or 'realm_access.roles' for roles. |
| `topic.prefix` | String | `ddsr/rpc` | Calls arrive under &lt;prefix&gt;/req/&lt;provider&gt;/&lt;contract&gt;/&lt;operation&gt; and answers go to &lt;prefix&gt;/res/&lt;provider&gt;/&lt;contract&gt;/&lt;consumer&gt;/&lt;call&gt;. Two trees, so a broker ACL can say who may ask and who may hear: a provider subscribes req and publishes res, a consumer does the opposite and only under its own name. |

### Fennec Services RSA REST Discovery

`org.eclipse.fennec.services.rsa.discovery.rest` — bundle `org.eclipse.fennec.services.rsa.discovery.rest`

Which broker hears about exported services, and is asked about others'.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `broker.url` | String | **required** | Only used to name a contract in the publish body: the announcement references &lt;broker&gt;/catalog/&lt;name&gt; instead of carrying a second copy of the contract. The transport to the broker is configured on the client's REST proxy. |

### Fennec Services RSA AMQP Discovery

`org.eclipse.fennec.services.rsa.discovery.amqp` — bundle `org.eclipse.fennec.services.rsa.discovery.mqtt`

Which broker hears about exported services, with the events arriving over AMQP.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `broker.url` | String | **required** | Only used to name a contract in the publish body: the announcement references &lt;broker&gt;/catalog/&lt;name&gt; instead of carrying a second copy of the contract. Where the events arrive from is the event transport's own configuration — the same one, with an amqp:// broker URL. |

### Fennec Services RSA MQTT Discovery

`org.eclipse.fennec.services.rsa.discovery.mqtt` — bundle `org.eclipse.fennec.services.rsa.discovery.mqtt`

Which broker hears about exported services, with the events arriving over MQTT.

| Setting | Type | Default | What it does |
| --- | --- | --- | --- |
| `broker.url` | String | **required** | Only used to name a contract in the publish body: the announcement references &lt;broker&gt;/catalog/&lt;name&gt; instead of carrying a second copy of the contract. Where the events arrive from is the MQTT event transport's own configuration. |
