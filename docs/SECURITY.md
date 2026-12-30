# Security — who may publish, look up, and call

To set one up, with commands and configurations, read
[Securing a setup](SECURITY_SETUP.md). This page says how it is built and why.

The registry has three parties and the broker is never on the call
path: a consumer asks the broker who serves a contract, then calls the
provider directly. Security therefore splits into two questions with
two different enforcers:

| Question | Who enforces | Where it is written down |
| --- | --- | --- |
| who may publish, look up, hold a session, curate the catalog | the broker | the broker's own contract documents, plus two object-level rules in broker code |
| who may call an operation of a served contract | the serving node (a generic distribution, a hand-written resource, an MQTT broker's ACL) | the contract and its flavor |

What does **not** live here: data-level rules. Which rows a caller may
see is the business of the provider that owns the data, the way
row-level security stays with a database. The registry carries
documents; it does not interpret payloads (#100), and it does not
decide who sees which record.

This page describes the model, the validation gate on the broker, and the
enforcement at the broker and at the peers. All three are built; the
status table at the end names what is still open.

## 1. Identity: a peer is a client, provider and consumer are roles

Calls between nodes are backend-to-backend, so an identity is an OAuth
2.0 client with client credentials — a Keycloak client with a service
account, say — not a user. Every peer is one: a provider runtime, a
consumer process, an RSA node, a TypeScript service. What the token
carries is what the broker needs:

- **`sub` / `azp`**, the authenticated identity. Which of the two names
  the caller is the verifier's `subject.claim` (`DDSR_JWT_SUBJECT_CLAIM`):
  `sub` by default, `azp` for Keycloak client credentials, where `sub`
  is a generated service-account id and `azp` the client id a node is
  configured by — and the `consumerId` its session must carry;
- **`aud`**, one audience for the broker and one per target the peer
  calls, so a token minted for the broker cannot be replayed against a
  provider, nor one tenant's token against another's node;
- **roles**, coarse, like a realm role per party; anything finer is
  expressed as scopes of a contract and mapped to roles in the identity
  provider, never in a document.

*Provider* and *consumer* are not identities but roles a peer plays.
The same runtime is routinely both — the payment example consumes the
person store and provides payment; an RSA node exports and imports.
Identity answers "who are you", the role answers "what may you do".

What a client declares about itself stays a claim, checked against its
verified identity rather than replaced by it:

| Self-declared | On an authenticated broker |
| --- | --- |
| `consumerId` of a session | bound to the principal's subject; putting, reading or deleting the session of somebody else's id is refused, and an event stream that names one is not counted as that consumer's connection |
| `ServiceProvider.name` | belongs to the principal that holds a registration under it, in any version; a publish by another one is refused (211). It is free again when nothing is registered under it |
| `X-DDSR-Origin` (`ClientOrigin`, #125) | stays an audit label without a security claim; it names a deployment, not a person |
| `X-DDSR-Requestor` | frozen wire name (#4); the fallback when no token is present |

## 2. The model: what, how, who

The security aspect is part of `services.ecore`, not a transport
property, for one reason that outweighs typing: the broker's own
contracts are served generically from their documents (#88). A
requirement written in the document is enforced by the same generic
dispatcher on the broker and on every peer, in Java and in TypeScript,
from one ecore. OSGi intents remain the RSA projection of it
(section 6).

Three questions, three places:

| | Class | Hangs on | Says |
| --- | --- | --- | --- |
| **what** | `SecurityRequirement` — `authenticated`, `scopes[*]` | `ServiceInterface.security` (default), `ServiceOperation.security` (override) | what a caller must present; transport-neutral, part of the contract |
| **how** | `SecurityScheme` — abstract, `kind`, extensible like `ServiceFlavor` | `ServiceFlavor.securitySchemes[*]`, alternatives (OR) | how a principal is proven on this transport |
| **who** | `Principal` — `subject`, `issuer`, `scopes[*]` | `ServiceRegistration.principal`, `ConsumerSession.principal`, both with a `domain` | the verified identity; written by the broker, never read from a document |

Not security: `ServiceOperation.properties` (#380) can carry metadata
such as `matter.privilege=OPERATE`, which a service or a gateway may
read and enforce on its own. Fennec Services never interprets or
enforces it. What a caller must present is the `SecurityRequirement`,
and only that is checked by `CallGuard`.

The concrete schemes:

- **`BearerTokenScheme`** — `issuer` (required), `audiences[*]`,
  `jwksUri`, `scopeClaim`. The token travels in the `Authorization`
  header over REST and as the CloudEvents extension `bearertoken` of the
  call's envelope over MQTT and AMQP (#345). The serving node verifies signature, issuer, audience and
  lifetime itself on every call, whether or not a gateway in front of it
  already did.
- **`MutualTlsScheme`** — `trustedIssuers[*]`. The principal is the
  client certificate's subject. A certificate carries no scopes; a
  requirement that names scopes is then satisfied from the node's own
  mapping of subjects, not from the wire.
- **`ConnectionScheme`** — no attributes. Identity is established once
  per connection and enforced outside the service: an MQTT broker's
  authentication and ACL on the request and response topic trees (the
  consumer segment of a response topic binds to the connection's
  identity, which is why the trees are separate, #98), or a gateway in
  front of a REST node. The scheme says explicitly that the node checks
  nothing per call, so a document without any scheme is never mistaken
  for this one.
- **`ApiKeyScheme`** — `in` (`HEADER`, `QUERY`, `COOKIE`) and
  `parameterName` (#299). OpenAPI's `apiKey`: the caller presents a key
  the endpoint issued to it. It describes endpoints that are **not**
  Fennec Services nodes — what a bridge announces — and a Fennec Services
  node never serves with it: a flavor whose only scheme is an API key is
  refused, not served open. A key carries no scopes; like a
  `ConnectionScheme` it does not satisfy a requirement that names some.

  Which key a caller presents is its configuration, never a document: an
  `ApiKeySupplier` (api bundle) answers by the host a call goes to and the
  scheme's name — in Java one factory configuration per endpoint,

  ```json
  "org.eclipse.fennec.services.client.rest.apikey~petstore": {
    "host": "http://petstore:8080", "scheme": "api_key", ".key": "$[env:PETSTORE_KEY]" }
  ```

  in TypeScript the REST plugin's `apiKeys: (host, scheme) => key`. The
  key goes where the scheme says, on calls to that endpoint only, when no
  bearer token is used; a guarded call without one fails before it is
  sent, naming what to configure. In Java `host` is required: `*` sends
  the key to every endpoint that offers such a scheme, and is logged as a
  warning. When several keys fit, the one that names host and scheme most
  exactly is used.

Scopes are the contract's vocabulary, as in OpenAPI: `payment:write`
is a name the credential must carry. Mapping a scope to roles, groups
or clients is the identity provider's business and never touches a
document, so a policy change never moves a contract.

`principal` and `domain` are **transient**, like a session's
`acquisitions`: never on the wire in either direction. A client cannot
assert them in a document it sends, and a document returned to a
client does not carry them. An auditor sees them, like `publishedBy`,
only through a projection the broker chooses.

### The invariants

Three OCL constraints state what a document can state (fennec m2x
delegates, issue #7; see [Acquisition](ACQUISITION.md) §9):

| Constraint | On | Says |
| --- | --- | --- |
| `scopesImplyAuthenticated` | `SecurityRequirement` | scopes presuppose a principal to carry them |
| `authenticatedContractsHaveAScheme` | `ServiceImplementation` | a flavor serving an operation whose effective requirement (operation override, else interface default) demands authentication offers at least one scheme — the static half of *fail closed* |
| `scopesNeedAPerCallScheme` | `ServiceImplementation` | a flavor serving an operation whose effective requirement names scopes has a scheme other than `CONNECTION` |

They hang on the implementation, not on the flavor, because the model
avoids `eContainer()` and the implementation sees both sides,
interfaces and flavors — the same cut as `operationFlavorsCoverInterfaces`.

### What is deliberately not in the model

- the credential itself — a bearer is a header, not a model value;
- roles, groups, users — they belong to the identity provider;
- the object-level rules of section 3 — they compare two requests,
  which no document can;
- whether a contract without a requirement may be called anonymously
  — that is a decision of the serving node's configuration, never an
  implicit "open".

## 3. At the broker: role × role interface, plus ownership, plus domain

The api bundle already has the authorization matrix drawn, without
having meant to: four role interfaces. The token role is the other
axis:

| Token role | May | Object-level rule |
| --- | --- | --- |
| `service-provider` | everything on `BrokerImplementations`; heartbeat; add a contract | withdraw, modify and heartbeat only on registrations whose `principal` is its own |
| `service-consumer` | look up, `BrokerSessions` (`/consumers`), read the tags (`Tags`: tree, `find`, `tagsOf`) | only its own session |
| `service-admin` | curate the catalog (deprecate, remove), the registry snapshot (`/registry`), change the tags ([Tags](TAGS.md)) | everything |
| `condition-admin` | define and remove the conditions everybody can wait for ([Conditions](CONDITIONS.md)) | everything there |
| `condition-reporter` | report what conditions expect ([Conditions](CONDITIONS.md#reports)); not included in `condition-admin` | a condition can name whose word counts, by subject and issuer |
| `tags-consumer` | read the registry through the tag facade (`/scoped/<tag>/…`) — and nothing of the raw API | which tags: a policy in front of it ([OPA and a gateway](TAGS_OPA.md)) |
| *any authenticated caller* | read the catalog, the event stream | — |

Built (§7c): the names are what the token carries in the verifier's
`scope.claim` — Keycloak realm roles with `realm_access.roles`. Roles
are additive: a node that both provides and consumes holds both.
Reading the catalog and the event stream need only a principal, because
providers and consumers both do, and a requirement's scopes are all
required — the model has no "either" (§2).

The first two columns are expressed as requirements in the broker's own
contract documents and enforced by the generic dispatcher like on any
peer. The third column is the one rule no contract can state; it lives
in `Registrations` and `Sessions`, where `immutableAfterPublish` is
enforced too. It closes the session-takeover hole recorded in
[Acquisition](ACQUISITION.md) §7.

Whose a registration is also reaches the consumer: every reference carries
the verified account as `ddsr.principal.subject` and `ddsr.principal.issuer`.
`ServiceRegistration.principal` itself is runtime state and stays at the
broker. The names belong to the broker, which leaves out what a provider
says under them. Without an authenticated publish both are absent, and
absent means *not verified*.

A **domain** — a tenant, a topology — is a deployment fact in the first
version: an issuer-plus-audience pair. A broker is configured with the
domains it serves and refuses tokens of others; "one broker per domain,
enforced by the token". Several domains in one broker — a partitioned
catalog, events filtered per domain, a domain segment in the MQTT
topic — is the second version, and `ServiceRegistration.domain` /
`ConsumerSession.domain` are already where it will be written. A domain
never goes into a contract: contracts are domain-neutral, registrations
and sessions are domain-bound.

The first version is built. Which tokens belong to the broker's domain
is what its verifier already checks — the issuer exactly, and one of the
audiences (`DDSR_JWT_ISSUER`, `DDSR_JWT_AUDIENCES`; a verifier with an
issuer but no audience refuses to start) — so a token of another domain
is `401` before any resource sees it, even one of the same identity
provider with the broker's admin role. The broker names its domain
(`DDSR_DOMAIN`, empty for the single default domain), says it when it
starts, and writes it onto every registration and session it creates or
rebuilds from a snapshot. Both stay transient: nothing on the wire
carries a domain, in either direction. Both harnesses run the secured
broker as domain `fennec` and check the refusal from outside.

## 4. At the peers: the contract describes the wire, the peer enforces

The serving side needs three things from the registry, or every
provider builds its own:

1. **The flavor says what the wire requires** — section 2. Belongs to
   the implementation, not the interface: a provider that starts to
   demand a token is a different deployment of the same contract.
2. **The generic distributions enforce it generically.** Built for
   REST (slice 3, §7b): the dispatcher holds every operation to its
   effective requirement — `401` without a principal, `403` naming the
   missing scopes — and a served contract that demands authentication
   is not deployed without a verifier, rather than served open. Over
   MQTT and AMQP the same is decided per call from the token in the
   envelope (§4, below), or left to the messaging broker where the flavor
   says so with a `ConnectionScheme`. A JAX-RS resource — generated or written by hand — states
   who may call in the Jakarta annotations, and
   `RolesAllowedFeature` (`…security.rest`) holds it to them on every
   application of a bearer mode, read as the model means them:
   `@RolesAllowed({...})` needs **all** of the names (Jakarta itself
   reads them as alternatives), `@RolesAllowed("**")` any verified
   caller, `@PermitAll` lets the call through, a method's annotation
   overrides its class's; `401` without a principal, `403` naming the
   missing scopes, like the dispatcher. The m2t resource template
   writes each operation's effective requirement in exactly these
   annotations, and a generated resource whose contract says anything
   about callers selects a `fennec-auth-*` filter and `fennec-roles`, so
   an application that states no mode, or one whose roles nobody checks,
   does not serve it. `JavaContracts` reads `"**"`
   back as a requirement without scopes.
   The decision itself is made in one place (#346): `CallGuard` in the
   api bundle (`common`) holds an operation's requirement against the
   verified principal, or its absence. It answers with nothing, a `401`
   refusal, or a `403` refusal naming the missing scopes, and
   `CallGuard.as` makes the call with `CallPrincipal` bound. How the
   principal was established stays with each path, because it depends
   on where the credential travels: over REST the JAX-RS filters of the
   application's mode, in process the node's `CallerIdentity`. The
   generic REST dispatcher, `RolesAllowedFeature` and the LOCAL invoker
   ask the guard and turn its refusal into their own form. The
   TypeScript twin is `checkCall` in `@ddsr/client`, asked by the REST
   dispatcher, the messaging server and `LocalCalls`. `BrokerRoles` keeps its own reading
   on purpose: on the broker, no principal means mode `none`.
3. **Both SDKs get a credential seam.** For the broker this is built
   (slice 4): `TokenSupplier` in the api bundle, put on calls under the
   broker URL by `RestTransport`; `tokenSupplier` in the TypeScript
   client options, wrapped around the broker's own fetch and the event
   stream; a client-credentials implementation on both sides
   (`…services.security.oauth`, `clientCredentials(...)`) with the same
   cache and renewal. The broker's token goes to the broker only — the
   same client invokes providers, and a token for the broker's audience
   must not be replayable there. A provider gets a token of its own
   audience (§7b). See
   [Client framework](CLIENT_FRAMEWORK_GUIDE.md#talking-to-a-secured-broker).

A call to a service the caller's own framework serves skips the wire,
not the check (#340): the client's LOCAL flavor holds the operation's
requirement against the principal the node would arrive with —
`CallerIdentity`, i.e. its own token for the provider's audience,
verified by its own verifier — and does not call locally where it
cannot. The TypeScript client does the same (#341), with
`callerIdentity(tokens, verifier)` as the identity. See
[Client components](CLIENT_COMPONENTS.md).

Over MQTT and AMQP the messaging broker is the first enforcement point
(`ConnectionScheme`): identity on the connection, ACL on the topic
trees. Where a flavor also names a `BearerTokenScheme`, the serving node
checks each call itself (#345): the caller puts a token for the flavor's
audience into the envelope as the extension `bearertoken` (the same for
MQTT 3.1.1, MQTT 5 and AMQP, in Java and TypeScript), the dispatcher
verifies it through the `TokenVerifier` seam (`security.jwt` registers
one over its `JwtVerifier`; TS: `MqttOperationServer({ verifier })`) and
asks `CallGuard` about the operation — the decision REST makes. A token
that does not verify is `401` even for an open operation, a token on a
node without a verifier is `401`, the refusal reaches the caller as a
`Diagnostic` with code `401`/`403` (`503` while the signing keys are not
available, §7a) and the reason, and the handler is
never asked; a stream is refused at `open`, its session ends with the
same `Diagnostic`. A broadcast is not checked per message (nobody calls
it) and stays the ACL's. The generic messaging distribution announces
the scheme when its configuration names an `issuer` (`audiences`,
`jwks.uri`, `scope.claim` as for REST), and so do the RSA distributions.
Whoever calls `MessagingDistribution.serve` in code with a flavor of its
own names the scheme itself: `BearerSchemes.announce(flavor, issuer,
audiences, jwksUri, scopeClaim)` (api, `common`) before serving, or no
token is checked. A Java caller binds its token
supplier through `provider.tokens.target` on the messaging invoker
(default `(fennec.tokens=none)`), a TS caller passes `tokenSupplier` to
the plugin. The token is visible to the messaging broker in clear: run
such a flavor over TLS and keep the request trees under an ACL, so
nobody but the provider reads them. Proof: podman scenario P.

A gateway in front of the broker — the APISIX pattern — is a deployment
option, never a requirement. The broker verifies itself, like the
nodes behind such a gateway do.

## 5. Why bearer first and mutual TLS second

Mutual TLS covers REST, MQTT and AMQP alike, and the model has the
scheme for it. It is still the second step:

- the broker's own matrix and scopes per operation need claims, and a
  certificate carries only a subject;
- the verifier, the realm and the client-credentials flow exist already
  (the timetracking prototype); a certificate authority with issuance
  and rotation does not;
- server TLS is needed first anyway — a bearer must never travel in
  clear — and client certificates are then one more switch on the same
  infrastructure;
- the seam is neutral: a verifier yields a `Principal` whether from a
  token or a certificate, so mTLS later is a second verifier, not a
  redesign.

The one deployment where mTLS comes first: few peers, no identity
provider, no fine scopes.

Both are built now: bearer as described in §7a–§7c, mutual TLS for REST
and the Java client in §7d. The roles a certificate holder has come
from the serving node's mapping, which is exactly the "no fine scopes"
trade-off above.

## 6. Remote Service Admin: intents as the projection

An RSA node is a peer like any other; its role configuration (#109) is
the one place that takes its client credentials and derives them into
the client (tokens for broker calls) and the distribution (the verifier
for served endpoints). `registry.name`, `consumer.id` and
`ddsr.provider.name` are thereby bound to the client id, as
`consumerId` is to the principal.

The specification's vocabulary maps onto the model in both directions:

- **export**: `JavaContracts` derives the `SecurityRequirement` from an
  annotation on the Java interface; the scheme comes from the node's
  configuration into the flavor. `service.exported.intents` stays the
  fail-closed switch the admin already honours — a distribution that
  does not promise an intent does not export (`osgi.confidential` is
  promised honestly only with TLS).
- **import**: the endpoint description gets the requirement reflected as
  `service.intents`, so a specification-conformant consumer can filter
  on it; the proxy reads the scheme from the flavor and asks the SDK's
  token supplier.

The one RSA-specific question is transparency: an imported service is a
plain `@Reference`, the caller has no place to hand over a token. First
version: **node identity** — the proxy calls with the node's own client
credentials. A user on whose behalf the node calls travels as a claim
for audit (an "on behalf of" subject as a CloudEvents extension, like
the trace context), not as a credential. Token exchange (RFC 8693)
comes when a target provider has to enforce the user's identity, not
before.

## 7. The validation gate

The broker validates every document it takes in against the model's
armed invariants before touching any state: a contract on
`addCatalogEntry`, an implementation on `publishImplementation` and
`modifyImplementation`. A violation is refused with
`CODE_CATALOG_ENTRY_INVALID` (204) or `CODE_IMPL_INVALID` (216), 422
over REST, the constraint names in the message and in the broker log at
WARNING. That makes the security invariants of section 2 true where the
document arrives — and enforces the catalog's older invariants for the
first time.

Two things the gate knows about the broker it guards:

- **No engine, no check — said once.** Without the fennec OCL engine
  EMF does not skip a delegated constraint; it reports every one as
  violated at ERROR. The gate asks for the delegate first and, when it
  is missing, warns once and lets the document through. The broker
  launches carry the engine as a runrequire; a runtime without it
  checks nothing, honestly, instead of refusing everything. Since #321
  that is a runtime that says so: the broker component waits for
  emf.osgi's delegates condition to list the engine's validation
  delegate (`invariants.target`, emf.osgi#146), which it does only once
  the delegate is in EMF's registry, so a launch with the engine never
  takes a document in during the start-up window, its own contracts
  included. The engine is therefore required in every broker launch;
  the "not checked" path is left only for a broker embedded without
  the component.
- **A proxy into a payload model is no defect.** A contract types its
  parameters with `eType` from the payload model, which the broker does
  not have (#100). EMF's own every-proxy-resolves check is therefore
  not counted. A proxy where a reference *into the contract* belongs is
  still caught, because the broker rewires those to its catalog entry
  first and a proxy is never a member of the live contract.
- **A pinned payload model must resolve (#256).** A contract may pin
  the payload models it uses (`ServiceInterface.models`, nsURI and
  `fp1` fingerprint). The gate asks the broker's model source — its own
  store unless the configuration names another — and refuses a
  contract whose pins do not resolve there. With the Model Atlas as the
  source (`DDSR_MODELS=atlas`) that means: a contract may pin only a
  version the atlas has released (stage `release` unless configured
  otherwise). A model a provider hands in still goes to the broker's
  own store and counts for nothing until the atlas holds the same
  version — who publishes a model is not who registers a service. The
  broker computes the fingerprint of what the atlas answers again and
  takes no claim of the atlas's either. A strict broker
  (`models.strict`, `DDSR_MODELS_STRICT`) also refuses a contract whose
  slots are typed with a model it does not pin. Ecore and the
  registry's own model are on every node and never asked for. Who may
  hand a model in is `service-provider`, who may fetch one
  `service-consumer`; the broker computes the fingerprint of what it is
  handed and takes no claim of the sender's.

The second point found a gap on the gate's first run against the
harness: a Java publisher keeps its contract at the broker's
`/catalog/{name}` URL, so a binding's parameter arrives as an href the
codec refuses to follow, and only the operation reference was rewired
positionally. `CatalogStore.counterpart` now follows such an href along
its containment path into the live entry — parameters and exceptions
included.

## 7a. Enforcement: the verifier and the broker's mode

`org.eclipse.fennec.services.security.jwt` — see its
[README](../org.eclipse.fennec.services.security.jwt/README.md) — turns
a credential into a principal:

- `JwtVerifier.verify(token)` → `VerifiedPrincipal` (subject, issuer,
  scopes) or `TokenRejectedException`; `NimbusJwtVerifier` implements it,
  configured like a `BearerTokenScheme` (PID
  `org.eclipse.fennec.services.security.jwt`: `issuer`, `jwks.uri`,
  `audiences`, `scope.claim`, `clock.skew.seconds`) and only by
  configuration.
- While the issuer's signing keys cannot be fetched, a token can be
  neither accepted nor called wrong: the answer is `503` with
  `Retry-After: 1`, not `401` (#389). A failed fetch is repeated after a
  second at the earliest, so a node that started before its issuer
  accepts tokens shortly after the issuer is there. Successful fetches are
  limited to two in 30 seconds; the log says when the keys are missing
  and when they are back. The RSA export and the contract announcement of a
  Java node keep to the time a `503` names: they try again after two to
  three seconds (or the named time, if longer) instead of doubling their
  pause. They do the same while the node gets no token of its own because
  the token endpoint is unreachable or answers `5xx` or `404`, as a
  server does that is up before the issuer in it (#401); a refused client
  (`400`, `401`) still waits longer each time. The TypeScript verifier
  keeps the same pace.
- Both verifiers keep the issuer's key set for five minutes and then fetch
  it again, or earlier when a token names a key that is not in it. A key the
  issuer has withdrawn is therefore accepted for five minutes at most.
- Java and TypeScript judge a token by the same rules: signed with RS256;
  `typ` absent, `JWT`, or `at+jwt` as RFC 9068 has it; no `kid` means any
  of the issuer's keys; a header the token calls critical (`crit`) and the
  verifier does not know is refused; `iss` exact, one of the audiences,
  `exp` and `nbf` with the clock skew, `iat` present.
- `CallPrincipal` (api bundle, next to `CallOrigin`) carries the
  verified model `Principal` on the calling thread, for the broker core.

The verifier knows no transport. What a Jakarta REST application makes of
it — the filters and `RolesAllowedFeature` — is a bundle of its own,
`org.eclipse.fennec.services.security.rest`, which needs a Jakarta REST
whiteboard. A node that serves over MQTT or AMQP only runs `security.jwt`
without it. A node that serves over REST needs both: without
`security.rest` an application that states a mode is not deployed.

### An application states its mode

A Jakarta REST application that wants authentication says which, with
two properties, and needs both:

| Property | Why |
| --- | --- |
| `fennec.auth=bearer` | what the bearer filter selects, so it runs on the application |
| `osgi.jakartars.extension.select=(osgi.jakartars.name=fennec-auth-bearer)` | keeps the application down until that filter exists — fail closed |

Without the second, an application asking for bearer on a node without
a verifier would be deployed unguarded. With it, the whiteboard does
not deploy it at all. An application with hand-written resources that
carry `@RolesAllowed` selects `(osgi.jakartars.name=fennec-roles)` as
well: the roles are checked by an extension of its own.

An application that takes the place of the whiteboard's default one
(`osgi.jakartars.name=.default`, base `/`) has to wait for its filter
itself, as the broker's does with a mandatory reference whose target is
the filter's name (`authentication.target`). Otherwise it displaces the
built-in default while it cannot be served, and the servlet withdrawn for
that can end the start of Felix HTTP, which then answers 404 to every
address until the process is started again (#396).

`none` is a mode like any other: `fennec.auth=none` with a filter of
its own (`NoAuthFilter`, `fennec-auth-none`) that asks for nothing and
clears `CallPrincipal`, so a pooled thread does not lend the previous
caller's identity. Turning authentication off is therefore a stated
choice in the same words that turn it on, and both properties can come
from one placeholder.

### The broker (slice 2)

All of the broker's REST applications carry the mode, from the same
placeholder in `broker.rest/configs/config.json`:

```
$[env:DDSR_AUTH_MODE;default=$[prop:fennec.auth.mode;default=bearer]]
```

The environment wins, then the launch's framework property, then
**bearer**. `broker.bndrun` sets `fennec.auth.mode=none` — it is the
development broker. The container image says `bearer` out loud: the
jar inside it is exported from that development launch, and without the
line the image would inherit `none`.

The verifier is configured the same way, from the environment, in the
same `config.json`:

| Variable | Verifier attribute |
| --- | --- |
| `DDSR_JWT_ISSUER` | `issuer` — empty means **no verifier** |
| `DDSR_JWT_JWKS_URI` | `jwks.uri` |
| `DDSR_JWT_AUDIENCES` | `audiences`, comma-separated, default `ddsr-broker` |
| `DDSR_JWT_SCOPE_CLAIM` | `scope.claim`, default `scope` |
| `DDSR_JWT_SUBJECT_CLAIM` | `subject.claim`, default `sub` — which claim names the caller |

The configuration is always there; whether it amounts to a verifier
depends on the issuer. `NimbusJwtVerifier` registers its service itself,
and only with an issuer: in mode none the variables stay empty and the
log says once that there is no verifier, instead of a component failing
on every start. An issuer without keys or audiences is refused at
activation — half a configuration is not a verifier.

- The contracts the generic distribution serves (`/catalog`,
  `/implementations`, `/references`, `/events`, `/models`) get the two properties through
  their factory configuration: Declarative Services copies a component's
  configuration onto the application it registers, so no code changed.
- The hand-written resources (`/consumers`, `/registry`) live
  in the whiteboard's default application. `BrokerApplication` replaces
  it (`osgi.jakartars.name=.default`, base `/`), with the mode from its
  own configuration; paths and the default-application telemetry filter
  stay where they were. The two resources additionally select
  `(osgi.jakartars.name=fennec-auth-*)`: the whiteboard evaluates that
  per application, and a filter only counts for an application it
  selects — so if the replacement cannot be deployed and the built-in
  default comes back, the resources stay down there too.
- The ownership rule (§3) lives in `Ownership` and is asked by
  `Registrations` (publish over an existing registration, `replaces`,
  modify, withdraw), `Liveness` (heartbeat) and `Sessions` (put,
  delete). A registration records a copy of the caller's principal; a
  session's `consumerId` must be the caller's subject. Refusals are
  `CODE_IMPL_OWNERSHIP_VIOLATION` (211) and
  `CODE_SESSION_OWNERSHIP_VIOLATION` (231), both 403. An identity is
  subject and issuer together. After a 231 both clients say so and ask
  again only in the session interval, because the name does not become
  theirs by asking: a client that logs in later is created with its
  token, not before.
- A call without a principal (in process, or mode none) and a
  registration without one (published that way) are left alone: nothing
  was verified that a refusal could rest on. The next publish or
  modification by a verified caller claims such a registration.
- Whose a registration is survives a restart: subject and issuer are in
  `broker-state-owners.properties` beside the snapshot, for parked
  registrations too. A lookup that wakes a parked one does not make the
  caller its owner. After a change of the issuer the old owners are
  nobody who can still call; stop the broker and delete the file, or
  their providers are refused with 211 until the registrations are gone.

Verified against a running broker: without a verifier, mode bearer
serves nothing (404 throughout); with one, no token or a wrong
audience is 401 on every application and the SSE stream, a valid
token is 200, and a withdraw, re-publish or session PUT by a second
principal is 403 while the owner's goes through.

Not built, and deliberately: several domains behind one broker (§3). The
harness runs against the secured broker by default
([Harness](HARNESS.md#secured-by-default)).

## 7b. Roles per operation, and RSA (slice 3)

Who may call an operation is the contract's `SecurityRequirement` —
the operation's own, else the interface's. The model keeps the name
`scopes`: they are the names a caller's token must carry, read from the
verifier's `scope.claim`. With `realm_access.roles` they are Keycloak
realm roles, so roles and requirement names meet without a mapping.
`SecurityRequirements` (api) is the one place in Java that knows the
rule; `effectiveRequirement` / `demandsAuthentication` / `bearerScheme`
in `@ddsr/client` are its twin.

**Serving.** Whether a contract that demands a caller may be served, and
who checks, is one decision (`ServingModes` in the api bundle,
`callerCheckOf` and `statedMode` in `@ddsr/client`), the same for REST,
MQTT, AMQP and RSA, in both languages:

| The flavor offers | REST | MQTT, AMQP |
| --- | --- | --- |
| a `BearerTokenScheme` | the node checks the token | the node checks the token |
| a `MutualTlsScheme` | the node checks the certificate | not served: the node never sees the certificate |
| a `ConnectionScheme` | whatever is in front checks | the messaging broker checks |
| only an `ApiKeyScheme`, or nothing | not served | not served |

The mode of a configuration (`fennec.auth`, `auth` in TypeScript) is
`bearer`, `bearer-optional`, `mtls` or `none`. Any other value, a different
spelling or several values included, is refused with a message that lists
the four, and the contract is not served. Open is only what says `none` or
names a `ConnectionScheme`.

`RestDispatcher` checks right after routing, before the
body is read, and only in an application of a bearer mode — mode none
passes requirements over, as the deployment's explicit choice of an
open node, and says so once. How a served contract gets its mode:

| Served from | Mode |
| --- | --- |
| a document (`GenericRestDistribution`) | the configuration's `fennec.auth`; a guarded contract under no stated mode is not served — open has to be said |
| a flavor (`RestDistributionComponent`, the RSA path) | a bearer scheme on the flavor: `bearer` when every operation is guarded, `bearer-optional` when some are open; a guarded contract on a flavor without a scheme is refused, behind a `ConnectionScheme` it is served open |

`bearer-optional` (`OptionalBearerAuthFilter`) verifies a token when
there is one and rejects a bad one, but lets a request without one
through with no principal: it is what lets a `@PermitAll` operation sit
next to guarded ones, because the dispatcher answers every route. The
strict `bearer` stays for the broker's hand-written resources.

**Calling.** `TokenSupplier.token(audience)` asks for a token of one
target: the client-credentials supplier requests the scope of that
name, which the identity provider maps to the audience (Keycloak: an
optional client scope with an audience mapper), and keeps one token per
scope. The broker's token is asked for the same way (`scope=ddsr-broker`),
so no token carries another target's audience. Every transport asks one
rule which token a call carries, `ProviderTokens` in the api bundle and
`providerToken` in `@ddsr/client`: one of an audience the target flavor's
bearer scheme names, and never one of the node's own broker. What a
provider announces is the provider's statement, so it does not decide
alone what a node hands over. The node knows its broker's audiences from
its token configuration: the configured `scope`, or, where none is
configured, the `aud` of the token the broker is shown. A guarded operation
fails before anything is sent, with a message that says what is missing,
when the scheme names no audience, when it names only the broker's, or when
the node has no supplier for providers; an open operation is then called
without a token, which a node that has tokens logs once per provider. A
provider therefore needs an audience of its own.

The contracts served beside the broker (`Tags`, `Conditions`) carry the
broker's audience. They are called with the broker's token, by address:
the REST clients send it to what lies under their `broker.url`
(`brokerUrl`) and to nothing else. The broker may announce them under
another address (`DDSR_PUBLIC_URL`) than the one a client is configured
with, say behind a gateway: a call that asks for the broker's token then
goes to the client's own broker, with the announced path. So the path has
to be the same at both addresses; host, port and scheme may differ.

**RSA** (§6, now built). `JavaContracts` turns `@RolesAllowed` /
`@PermitAll` on the interface and its methods into the contract's
requirements (`@DenyAll` is refused). Annotations of the interfaces it
extends count too: a method without its own annotation has the one of the
interface that declares it, so a guarded method stays guarded where
another interface inherits it. If two of them say different things, the
export is refused with a message; annotate the method in the exported
interface to decide. The role configuration takes the
node's identity — client credentials, and for a serving node the issuer
it accepts — and derives the token supplier, the verifier and the
distribution's scheme from it, first in the plan; the client id becomes
the consumer id. The REST distribution — and since #347 the MQTT and
AMQP distributions, with the token in the envelope (§4) — promises
`fennec.bearer` with an issuer, puts the scheme into a guarded contract's flavor, and the
endpoint carries the intent where the contract demands a caller — on
export and on the endpoints the topology manager builds from the broker.
An imported proxy calls with the node's own credentials. See
[Remote Service Admin](RSA.md#who-may-call).

**TypeScript providers** hold calls the same way: `createJwtVerifier`
(`@ddsr/client`, RS256 on WebCrypto, no dependency) and
`restDispatcher(flavor, implementation, { verifier })`, with the same
modes and the same refusals. The host harness proves it in scenario T.

Proven in the podman harness, scenario K: a `Ledger` interface with
`@RolesAllowed("ledger-reader")`, `@RolesAllowed("ledger-writer")` on
`record` and `@PermitAll` on `version`, exported by one framework and
bound by `@Reference` in another whose client holds `ledger-reader`
only — version and balance go through, `record` is `403`, and a token
minted for the broker is `401` at the provider. The second part of the
scenario makes the same calls over MQTT, with the token in the envelope.
Scenario I shows that a node that names no issuer does not serve the
interface over MQTT at all.

## 7c. The broker's role matrix

The broker's contract documents state §3 operation by operation —
the catalog's default is "authenticated", `addCatalogEntry` asks for
`service-provider`, `deprecateCatalogEntry` and `removeCatalogEntry` for
`service-admin`; `BrokerImplementations` asks for `service-provider`;
`BrokerLookup` for `service-consumer`, with `heartbeat` overriding it
with `service-provider`. The generic dispatcher holds them like on any
peer (§7b). The hand-written resources ask `BrokerRoles` by the same
rule: `/consumers` needs `service-consumer`, and is about the caller's
own session only; `/registry` needs `service-admin`. The document of
`/events` asks for any verified caller.

Because the documents now demand authentication, the broker's
self-published flavors name how it is proven: in mode bearer the issuer
its verifier accepts, in mode none a `ConnectionScheme` — the model's
statement that this node checks nothing per call. The contracts, and
their sd1, are the same in both modes. A connection scheme cannot check
the roles those contracts name, which is what `scopesNeedAPerCallScheme`
refuses of any provider; for the open broker it is the documented state.
So in mode none the broker's self-publisher announces through a publish
that waives that one invariant, and only for a document every flavor of
which is behind `CONNECTION` schemes alone. Every other invariant still
holds, and every other publisher is held to all of them (#320). That
publish is no API: it is package-private in a private package of
broker.core, where the self-publisher lives, and served on no transport.
What remains is the documents the self-publisher announces: they come
as `BrokerApiDocument` services, the broker's own five from broker.rest,
so a bundle in the same framework that registers one gets the waiver
too. It can only announce endpoints on the broker itself — the
self-publisher sets host, base path and scheme from its own
configuration. The TypeScript
broker stubs (`@ddsr/stubs`) are regenerated from a catalog that carries
the same requirements.

A deployment gives its clients the roles they need, and points the
broker's verifier at where they are: `DDSR_JWT_SCOPE_CLAIM=realm_access.roles`
for Keycloak realm roles. The harness checks from outside that a
consumer may neither publish nor read the registry, while an admin may.

## 7d. Mutual TLS

The second authentication mode, `fennec.auth=mtls` (`DDSR_AUTH_MODE=mtls`
on the broker): the caller proves itself with a client certificate on
the TLS connection, and nothing in the request.

**Where TLS ends.** Either in the framework — Felix Jetty serves HTTPS
(`DDSR_HTTPS_ENABLE`, `DDSR_HTTPS_PORT`, a key store with the server's
certificate, a trust store with the authorities whose client
certificates it accepts, and `DDSR_HTTPS_CLIENT_CERTIFICATE=needs`) — or
in a gateway in front, which checks the client certificate and hands it
on in a request header. The header is believed only when the node names
it (`DDSR_MTLS_GATEWAY_HEADER`) and only from the addresses named
(`DDSR_MTLS_GATEWAY_ADDRESSES`); from anywhere else it is a claim, not a
certificate, and the call is `401`. PEM, URL-encoded PEM (nginx
`$ssl_client_escaped_cert`) and bare base64 DER are read. A certificate
from the TLS session wins over a header, so a gateway should connect to the
node without one of its own; a call that brings both is logged once as a
warning.

**Who the holder is.** `…services.security.mtls` turns the certificate
into the same verified principal a token yields, on the request, as the
`SecurityContext` and in `CallPrincipal`, so the dispatcher, the broker
core, `BrokerRoles` and `RolesAllowedFeature` read a certificate holder
as they read a token holder:

- the **subject** is the certificate's CN — the twin of a token's
  `azp`, and what `consumerId` and the owner of a registration are held
  against. Where a name has several, it is the most specific one: `alice`
  in `CN=alice,CN=Users,DC=ad,DC=example`. A certificate without a CN, or
  with two in one place (`CN=alice+CN=bob`), is `401`;
- the **issuer** is the issuing authority's DN — the same CN from
  another authority is somebody else;
- the **roles** are the node's own mapping, `DDSR_MTLS_ROLES`, one
  `subject=role,role` per entry, entries separated by `|`. A
  certificate carries no roles; an unmapped subject is authenticated and
  holds nothing. The mapping names the CN alone, and so does a session's
  `consumerId`: trust **one** issuer, or make sure that no two of the
  trusted ones issue the same CN. A node that maps roles and names several
  trusted issuers says so with a warning.

`DDSR_MTLS_TRUSTED_ISSUERS` (DNs separated by `|`) narrows what the
trust store admitted; empty leaves it to the trust store. DNs are compared
part by part, whatever the case and spacing, and written from either end:
`CN=Fennec CA,O=Fennec` and `O=Fennec, CN=Fennec CA` are one authority. A
certificate outside its validity or from another authority is `401`. Java
and TypeScript read names by the same rules.
A certificate belongs to the connection, so there is no optional
variant of the mode: on a listener that demands one nobody comes in
without it.

The filter requires its configuration
(`org.eclipse.fennec.services.security.mtls`; the broker brings one).
Without one an application in `mtls` mode is not served, rather than
served for every issuer until the narrower list arrives (#391).

**The broker** in mode `mtls` announces a `MutualTlsScheme` naming its
trusted issuers on its own flavors; the generic REST distribution serves
a flavor with such a scheme in mode `mtls`, and fails closed like in
bearer — no filter on the node, no application.

**The Java client** shows a key store and believes a trust store
(`tls.keystore`, `tls.truststore` on `…client.rest`, `DDSR_TLS_*` in the
example configurations). Unlike the broker's token, the certificate is
the node's identity rather than one target's audience, so the one TLS
context serves every call the client makes: broker, event stream and
providers.

**Discovery by certificate, calls by token.** The two modes combine,
and the split follows the granularity: what a node does at the broker
— publish, look up, hold a session, hear events — is a matter of three
coarse roles bound to the node's identity, which a certificate and the
broker's mapping state well; what a caller may do at a provider is a
matter of roles per operation and of audiences, which only a token
carries. So the broker runs in `mtls`, the providers in `bearer`, and a
node holds both credentials:

- the client binds the token supplier that has none for the broker
  (`broker.tokens.target=(fennec.tokens=none)` on the Java REST
  transport; `DDSR_BROKER_AUTHENTICATION=certificate` in the TypeScript
  examples): the broker gets the certificate and **no** token — it
  would ignore it, and a credential sent where it is not needed is one
  more place it can leak from;
- the token supplier stays, and serves the providers per audience
  exactly as before (`provider.tokens.target=(fennec.tokens=oauth)`,
  `TokenSupplier.token(audience)`); its own `scope`
  for the broker can stay empty, because the broker is shown none;
- a contract served in a mode from configuration announces the scheme
  its document cannot carry — the issuer and audiences the node trusts
  in `bearer`, the authorities in `mtls` — so a caller can tell from the
  catalog which token to bring;
- **one name, two proofs**: a node's certificate CN is its OAuth client
  id. The broker holds sessions and registrations against the CN, a
  provider sees the client id (`azp`); only when they are the same name
  is a node one party on both sides.

The registry then keeps working while the identity provider is away —
discovery, sessions and events need no token endpoint — and a stolen
token cannot register or withdraw anything.

The host harness proves it in scenario M with a CA issued for the run:
no connection without a certificate of that CA, the CN's mapped roles
decide (a consumer may not read the registry, the admin may), a
gateway's header counts from the gateway's address and nothing without
it, and the Java client subscribes and lists the catalog with its key
store. In the secured run it goes on with the combination: the Java
provider announces `PersonStore` over its certificate and serves it in
`bearer` for the audience `person-store`, the lookup names that scheme,
and the client finds the store by certificate and calls it with a token
of that audience.

RSA nodes take the same through their role configuration
(`broker.authentication`, `tls.keystore`, `tls.truststore` — the role
derives the two targets from it, see
[Remote Service Admin](RSA.md)); the harness runs scenario K's Ledger
over the mtls broker that way.

The TypeScript SDK takes the same through its `fetchFn` seams:
`tlsFetch` shows the node's certificate, and a client without a
`tokenSupplier` proves itself to the broker by certificate alone (see
[Client framework](CLIENT_FRAMEWORK_GUIDE.md)); scenario M runs the
TypeScript Payment provider against the mtls broker that way.

A TypeScript provider serves in mode `mtls` too:
`createCertificateVerifier` names the holder the way the Java node does,
and `restDispatcher` takes it with the peer certificate the host's
HTTPS server hands on (see [Client framework](CLIENT_FRAMEWORK_GUIDE.md));
scenario M serves the TypeScript ledger that way.

**Over MQTT** the certificate goes on the connection, and the messaging
broker does what §4 gives it to do: it demands a certificate of its CA,
takes the CN as the user and holds every topic to its ACL. Every MQTT
connection of a node can show the node's certificate — the broker's
event sink, the client's event source and invoker, and the generic MQTT
distribution — through the same key and trust store attributes
(`tls.keystore`, `tls.truststore`, PKCS12) and only on an `ssl://` URL.
They are handed to the messaging instance behind the connection, which
reads the stores when it is created and always checks the broker's host
name against its certificate; a store it cannot read fails that
instance, and the connection never comes up. The TypeScript transports take
the same as `tls` options (`pfx`, `ca`) on an `mqtts://` or `ssl://`
URL. `consumerId` (§8) becomes the certificate's name: a Java invoker
with a key store answers under the CN of its key, and a TypeScript
plugin under its `consumer` option. That is what makes the ACL
writable — request and response live in separate trees (#98):

```
user payment-java
topic read ddsr/rpc/binding-probe/+
topic write ddsr/rpc/binding-probe/+/reply/#

pattern write ddsr/rpc/+/+
pattern read ddsr/rpc/+/+/reply/%u/#
```

The provider reads the calls on its tree and answers into any reply
subtree; every certified node may call and reads only the answers
under its own name. RSA nodes get the same from their role
configuration: over MQTT, `tls.keystore` and `tls.truststore` reach the
invoker, the distribution's connection and the event source.

**A stream travels in a duplex session** of the messaging library
([Remote Service Admin](RSA.md#streams)), and its two channels stay in
the same trees: the provider listens for the caller's messages below
the operation's request channel
(`ddsr/rpc/<contract>/<operation>/session/<id>`), and the caller listens
in its own reply subtree, a level below the answers to calls answered
once (`…/reply/<cn>/session/<id>`, which the read rule above already
covers). Two more rules hold sessions to the same separation — the
provider reads its session channels, every certified node may write to
them:

```
user payment-java
topic read ddsr/rpc/binding-probe/+/session/#

pattern write ddsr/rpc/+/+/session/#
```

Scenario Q carries these rules; it runs no stream yet.

The podman harness proves it in scenario Q: a second mosquitto with
`require_certificate` and `use_identity_as_username`, the Java provider
serving `BindingProbe` over `ssl://`, the TypeScript probe calling it
with its certificate, no connection without one, and a third
certificate that subscribes to every reply receiving none.

## 7e. Secrets in configurations

Declarative Services copies every configuration property whose name
does not start with a dot into the service properties of the component
(OSGi Compendium 112.6), and every bundle that may see the service
reference reads them. `AttributeType.PASSWORD` only changes how a
metatype UI shows the field. Every secret a Fennec Services
configuration takes is therefore a private property:

| PID | Secrets |
| --- | --- |
| `…provider.messaging.connection`, `…client.messaging.invoker`, `…broker.mqtt`, `…client.mqtt` | `.password`, `.tls.keystore.password`, `.tls.truststore.password` |
| `…client.rest` | `.tls.keystore.password`, `.tls.truststore.password` |
| `…client.rest.apikey` | `.key` |
| `…security.oauth` | `.client.secret` |
| `…rsa.provider`, `…rsa.consumer` | `.client.secret`, `.tls.keystore.password`, `.tls.truststore.password` |

The RSA role writes the private names into the configurations it
derives, and `MessagingLink` hands them to Gecko Messaging as private
properties as well. The public spellings are not read any more.

The user name and the password of the messaging invoker are shown only to
the messaging brokers the node names itself (`credentials.brokers`, see
[Transports](TRANSPORTS.md)), not to any broker a flavor announces.

## 8. Decisions taken, decisions open

Taken, and written into the model's documentation annotations:

- `consumerId`, the consumer segment of an MQTT response topic and the
  client id are one and the same name;
- a contract without a requirement is not "open"; the serving node's
  configuration decides;
- a `ConnectionScheme` cannot check scopes, nor can an `ApiKeyScheme`;
- `principal` and `domain` never travel;
- the requirement is part of sd1 and the schemes are part of im1, by
  the schemes' extension rule (a line only where something is
  declared), so the tags stayed — see [Fingerprints](FINGERPRINTS.md);
- the broker's default mode is `bearer`; `none` is stated explicitly
  where it applies — the development launch (§7a).

Open, in the order they will come up:

| Question | Leaning |
| --- | --- |
| an SSE stream outlives its token | the stream ends with `exp`; the client reconnects anyway |
| the verifier's home | lifted into `…services.security.jwt` here; moves to emf.util once a second user exists (its README names the two cuts) |
| user identity through an RSA proxy | claim for audit first, token exchange when a target needs it |

## 9. Status

| Piece | State |
| --- | --- |
| model: requirement, scheme, principal, domain, three invariants | implemented |
| validation gate on the broker, codes, HTTP mapping | implemented |
| href rewiring of parameter and exception bindings | implemented |
| requirement in sd1, schemes in im1, cross-language goldens | implemented |
| bearer verifier (`…services.security.jwt`) and filter (`…services.security.rest`), `CallPrincipal` | implemented |
| the broker's applications state a mode (`DDSR_AUTH_MODE`, default bearer), ownership rule on registration, heartbeat and session | implemented — slice 2, see §7a |
| verifier configured from the environment (`DDSR_JWT_*`), image secured by default | implemented — slice 4 |
| token supplier for the broker in both SDKs (`TokenSupplier`, `…security.oauth`, `clientCredentials`) | implemented — slice 4 |
| Keycloak in both harnesses, harness secured by default, scenario N for the open path | implemented — slice 4, see [Harness](HARNESS.md#secured-by-default) |
| roles per operation enforced by the generic REST dispatcher, `bearer-optional`, fail-closed serving (REST and MQTT) | implemented — slice 3, see §7b |
| roles per operation over MQTT and AMQP: token in the envelope, checked by the serving node (Java and TS) | implemented — #345, see §4 |
| token per target audience in both SDKs | implemented — slice 3 |
| RSA: `@RolesAllowed` → requirement, node identity in the role configuration, `fennec.bearer` on export and import, the proxy calls with the node's token | implemented — slice 3, see §7b and [RSA](RSA.md#who-may-call) |
| role matrix on the broker's own contracts (`service-provider` / `service-consumer` / `service-admin`) | implemented — see §3 and §7c |
| TypeScript provider verifying tokens (`createJwtVerifier`, `restDispatcher` holding operations to their roles) | implemented — see [Client framework](CLIENT_FRAMEWORK_GUIDE.md#serving-a-contract-in-typescript) |
| `@RolesAllowed` emitted by the m2t resource template, enforced on JAX-RS resources by `RolesAllowedFeature` | implemented — see §4 |
| one domain per broker from issuer/audience, written onto registrations and sessions (`DDSR_DOMAIN`) | implemented — first version, see §3 |
| several domains in one broker (partitioned catalog, events per domain) | second version |
| `ApiKeyScheme` for endpoints outside Fennec Services (header, query, cookie), presented by both SDKs from configuration, never served by a node (#299) | implemented — see §2 |
| mutual TLS for REST: mode `mtls`, certificate from TLS or a trusted gateway, roles from the node's mapping, broker announces a `MutualTlsScheme`, Java client with key and trust store | implemented — see §7d |
| discovery by certificate, calls by token: `broker.authentication=certificate`, configured contracts announce their scheme, CN = client id | implemented — see §7d |
| RSA role configuration: the node's certificate and `broker.authentication`, derived into the client | implemented — see §7d and [RSA](RSA.md) |
| TypeScript SDK as a client of an mtls broker: `tlsFetch`, the examples' `DDSR_TLS_*` | implemented — see §7d |
| a TypeScript provider serving in mode `mtls` (`createCertificateVerifier`, `restDispatcher` with `certificates`) | implemented — see §7d |
| mutual TLS over MQTT: the node's certificate on every Java and mqtt.js MQTT connection, the CN as consumer segment, the messaging broker's ACL on the topic trees | implemented — see §7d |
