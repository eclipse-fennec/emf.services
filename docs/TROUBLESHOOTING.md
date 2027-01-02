# Troubleshooting

By symptom. All log lines of Fennec Services begin with `[DDSR]`, `[DDSR-Client]`, `[DDSR-MSG]` or, in
TypeScript, `[ddsr…]`, so `grep -i "\[ddsr"` is the first thing to do, at the node as well as at the broker.

## First, three questions

```bash
B=http://broker:8887/ddsr/rest            # with -H "Authorization: Bearer $TOKEN" if it is secured

# 1. does the broker answer, and is it ready?
curl -i "$B/conditions/state?id=fennec.services.ready"
# 2. is the service there?
curl "$B/references?interface=Forecast"
# 3. does the address in the answer work from the machine of the caller?
curl -i -X POST "http://weather.example.com:8085/services/forecast/temperature?place=Jena"
```

If the second is empty, look at the provider. If the third fails, it is the
address, a network or a firewall. If all three are fine, look at the consumer.

## The service is not in the registry

Look for `announced <Contract> as …` in the log of the provider.

| The log says | Reason |
| --- | --- |
| nothing of an export | the component has no `service.exported.interfaces`, its interface is not visible, or `policy` is `manual` |
| `nothing exports … yet — it asks for …` | the service names a type in `service.exported.configs` that the node does not export: `flavor` or `export.flavors` |
| `intents … are not supported over …` | an interface with roles on a node without `issuer`, or another intent this transport does not have |
| `wrote nothing: … cannot stand beside …` | a named and an unnamed role in one framework. [Name them all](RSA.md#several-nodes-in-one-framework) |
| `belongs to the role … already` | two roles with the same name |
| `the … configuration cannot be used: …` | the message says which setting |
| `provider publishes … but the whiteboard serves …` | `public.url` is derived and does not fit; state it |
| an attempt "in … s", again and again | the broker is away, or refuses: [codes](CONTRACT_RULES.md#codes) |
| nothing at all, no `configured …` either | the role has no configuration, or `org.eclipse.fennec.services.rsa.config` or the Configurator is not in the launch |

## The service is there, but not imported

An `@Reference` stays unsatisfied. Look for
`is wanted here — watching for <Contract>`.

| The log says | Reason |
| --- | --- |
| `topology policy is manual — nothing is imported on its own` | `import.policy` is `manual`. The line `topology policy is promiscuous` next to it is no contradiction: it is about `policy`, the exports |
| `… is wanted here and not looked up: import.interfaces does not name it` (FINE) | add the interface or its package to `import.interfaces` |
| `every interface somebody waits for here may be served by another node` | `import.interfaces` is empty. Name what is meant to be remote |
| not `is wanted here` | nobody waits for it: the component is disabled or waits for something else first. Or its package is [never imported](RSA.md#topology) |
| `… cannot load …, which it asked for as an imported service` | the bundle does not import the package of the interface |
| `is wanted here`, then nothing | the implementation is offered over a transport this node does not import: `import.flavors`. Or the reference has a `target` that nothing fulfils |
| no `discovery ready` | the broker is not reached or refuses. A node without the role `service-consumer` gets `403` |
| `imported …`, but the component is not there | the component waits for something else as well: `scr:info` in the Gogo shell |

The contract is found by the simple name of the interface. Two interfaces of the same
name in different packages are the same contract name with different fingerprints.

## The client does not start

There is no `DdsrClient`, and no error. Then something it waits for is not there; Declarative
Services says what:

```
g! scr:list | grep -i ddsr
g! scr:info <id>
```

| Unsatisfied | Reason |
| --- | --- |
| no configuration | `org.eclipse.fennec.services.client`, `…client.rest` and `…client.rest.events` are required; an empty one is enough for the last ([setting it up](CLIENT_FRAMEWORK_GUIDE.md#setting-up-the-java-client)) |
| `invokers` | a transport in `supported.flavors` has no invoker: `client.messaging` is missing for MQTT and AMQP |
| `broker.tokens`, `provider.tokens` | the node is to show tokens, but there is no supplier: `token.uri` is empty, or `security.oauth` is not in the launch |
| a proxy of the broker | `…client.rest` has no configuration, or its key store cannot be read |
| nothing listed at all | a bundle is not started: `lb` |

A node without a Jakarta REST whiteboard needs `jakarta.ws.rs.ext.RuntimeDelegate` set
as a system property if it uses Jersey
([bnd libraries](BND_LIBRARIES.md)). More in
[How the client is wired](CLIENT_COMPONENTS.md).

## 401, 403, 404, 503

### 401 – who are you?

The log of the refusing node says the reason, the caller does not learn it.

| Reason | |
| --- | --- |
| no token was sent | the node has no `token.uri`, or its transport is not told to use it |
| `iss` is not the issuer | compared letter by letter: `http` and `https`, the port, a `/` at the end, internal and public address |
| no fitting audience | the token was made for another receiver. The broker wants its own, a provider its own |
| expired, or not valid yet | the clocks differ |
| the signature | another realm, or `jwks.uri` of another issuer. Only RS256 is taken |
| a certificate | expired, of another authority, or without a CN |

### 403 – you may not

| Reason | |
| --- | --- |
| a role is missing | the answer names it. If the account has it, it is not in the token: `DDSR_JWT_SCOPE_CLAIM` / `scope.claim` has to be `realm_access.roles` for Keycloak realm roles |
| code 211 or 231 | not a role but the [owner](CONTRACT_RULES.md#ownership) |
| a certificate without roles | the CN is not in `DDSR_MTLS_ROLES` |
| under `/scoped/…` | the facade wants `tags-consumer`, not `service-consumer`; the raw API the other way round |

### 404 – nothing here

| Where | Reason |
| --- | --- |
| everything at the broker | mode `bearer` without an issuer, or `mtls` without its configuration: it serves nothing rather than serving it open. Look for `no issuer configured` |
| everything at a node | the application waits for its check: `security.rest` is missing, or there is no verifier |
| one address | the context path. The broker is under `/ddsr/rest`; a node under `context.path` |
| behind a gateway | the prefix is removed or added on one side only |

### 503 – not now

Meant to pass. `Retry-After` says when it is worth asking again, and both clients keep
to it.

| Reason | |
| --- | --- |
| the issuer's keys cannot be fetched | `jwks.uri` from the view of the *checking* node, often a container that does not know the public name |
| the broker is still starting | wait for `fennec.services.ready` |
| too many open streams, or a second large upload | `max.streams`; try again |
| code 500, 302 or 312 | the disk |

## What a failed call means

| What you catch in Java | In TypeScript | Reached the provider? | `isRepeatable()` | As HTTP status of your own |
| --- | --- | --- | --- | --- |
| the exception your interface declares, or `DdsrServiceException` | `DdsrServiceError` | yes, and it said no | false | what the error means, often 4xx |
| `DdsrServiceUnavailableException` | `DdsrServiceUnavailableError` | no, there is no implementation | – | 503 |
| `DdsrException`, `isTransportFailure()`, no connection | `DdsrTransportError` | no | true | 503 |
| `DdsrException`, `isTransportFailure()`, no answer in time | `DdsrTransportError` | **maybe** | only for `GET`, `HEAD`, `PUT`, `DELETE` over REST | 504 |
| `DdsrException`, `isUnreadableAnswer()` | an `Error` naming what is unknown | yes, and the call was carried out | false | 502 |
| `DdsrException` otherwise | `DdsrClientError` | yes | false | 502 |

- **The third and fourth are a matter of the way, not of the service.** Do not report
  them as if the service had refused.
- **A repeatable call was repeated already**, once, if another implementation was there.
- **An answer that cannot be read** carries a model this node does not have, or has in
  another version. The log of the caller says `rejected wire body` and what was
  unknown. A consumer that fetched the model follows a provider that registers with
  another version ([Payload models](CLIENT_FRAMEWORK_GUIDE.md#payload-models-in-java));
  one with a generated model needs the new version of it installed.
- **"Maybe" is meant.** A call that moves money must be safe to receive twice, or the
  caller has to look before it asks again. Calls of a contract derived from a Java
  interface are `POST` and over a messaging broker none is known to be repeatable.
- A gateway in front of the provider that answers `502` by itself is an answer: it
  arrives in the last row, as `HTTP 502: …`.
- An unexpected failure in the provider is only a number to the caller; its log has the
  reason under this number.
### What the caller is told

| In the provider | The caller gets |
| --- | --- |
| an error the contract declares (`throws`, or a `DeclaredFailure`) | that error: its class or code, and its message unchanged |
| an exception whose class is in `failures.told` | a failure with that message, after the name of the operation. No code, no class to catch |
| any other exception | `… failed at the provider (3f2a91c0 in its log)`; the log of the provider has the reason under this number |
| a role is missing | `403`, naming the role |
| a token is refused | `401`, without the reason; that is in the log of the provider |
| the argument cannot be read | what is wrong with it, never the value |

If callers are to react to something, declare it. `failures.told` is for texts a person
reads.

### After a failure

- The next call goes to another implementation if there is one. The reference need not
  be looked up again.

## Things come and go

| What happens | What you see | What to do |
| --- | --- | --- |
| **nodes start before the broker** | they come up and ask again | nothing |
| **the token endpoint comes later than the node** | asked again every 2 to 3 seconds | nothing |
| **the broker is away** | calls go on; nothing new is found, nothing can be registered; conditions are unknown | nothing |
| **the broker restarts** | registrations are restored from the volume, the event stream reconnects within seconds | references may get another id, so keep `@Reference`s dynamic |
| **the broker lost its state** | providers announce again with their next heartbeat | tags and conditions are files of their own; restore them if they are gone as well |
| **a provider stops properly** | it withdraws, consumers hear it at once | – |
| **a provider dies** | calls fail; the registration goes after two missed heartbeats, about a minute by default | `provider.heartbeat.seconds` smaller, if that is too long. `0` means never |
| **a provider went and left something behind** | the same provider takes its registration over when it comes back under the same name and version | what comes back under another name leaves the old one until its heartbeats are missed |
| **the provider was set back to an older version** | its contract is another one again; both are in the catalog | nothing. A consumer that insists on the newer fingerprint finds none |
| **a reader is slower than a stream** | it holds the provider back, nothing is lost | – |
| **the messaging broker is away** | calls over it fail, connections come back by themselves | after 100 failed attempts a connection gives up: restart the node, or `reconnect.max.attempts=0` |
| **a provider is gone after a minute, though it runs** | its account lacks the role `service-consumer`: it cannot look up its own registration, so it sends no heartbeat. The log says `cannot be looked up at the broker` | give it both roles |
| **a certificate expires** | open connections go on, new ones fail | [renew in time](SECURITY_SETUP.md#renew-a-certificate) |
| **two nodes with the same MQTT client id** | they throw each other out, in turns | leave `client.id` out; the default is unique |
| **two nodes with the same consumer id** | sessions and own conditions go astray, `403` on a secured broker | a name for each |

## Calls are slow or stop

| Symptom | Reason |
| --- | --- |
| a call fails after 10 seconds | the default. `read.timeout.millis` at `…client.rest`, `reply.timeout.seconds` over messaging, `timeoutMillis` in TypeScript |
| the first call over MQTT takes long, or fails | it opens the connection. `connect.timeout.seconds`, 30 by default |
| every call over MQTT takes 40 or 80 milliseconds | TCP holds small packets back. Mosquitto needs `set_tcp_nodelay true` in its configuration ([transports](TRANSPORTS.md#the-messaging-connection)) |
| components hang at the start | a call from `activate`. Call from a thread of your own |
| `413` | the document is above 1 MiB: `max.body.bytes` |
| `the answer to … is larger than …` | the answer is above the limit of the caller, 1 MiB for a document: `max.body.bytes` at `…client.rest`, or on its RSA role |
| `414`, or a long text is cut off | plain arguments travel in the query. Use a model object, or a messaging broker |
| a stream ends when nothing happens | a gateway with an idle timeout below 5 seconds, or one that buffers |
| values are missing in a broadcast | its contract says `DISCARD_OLDEST`; `broadcast.buffer` is the room a listener has |
| a stream over MQTT fails with missing values | the messaging broker dropped them; its queue is too small ([topics](SECURITY_SETUP.md#protect-topics)) |

## Working on it: a change has no effect

- **bnd uses the snapshot it has.** As long as one is in `~/.m2`, it takes that. Look at
  the `Bundle-Version` inside the exported JAR; that is the only proof. For a build that
  has to be sure, use a local repository of its own (`-Dmaven.repo.local=…`).
- **Gradle does not export again** when only a bundle of the workspace changed. Run
  `./gradlew jar` first, then the export with `--rerun`. `--rerun` belongs to the one task
  before it.
- **The Configurator does not apply an unchanged document again.** Delete the persistent
  storage of the framework when in doubt.
- **An old process still answers.** `ss -ltnp` shows who has the port.

## What to put into a report

The `[DDSR]` lines of the node and of the broker for the same minute, the answer of
`GET /references?interface=…`, the version (`Bundle-Version`), and for a refused call the
claims `iss`, `aud`, `exp` and the roles of the token. Never the token itself.
