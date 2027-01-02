# Changelog

What a user of Fennec Services notices, newest first: new things, changed
behaviour, and what has to be done when updating. Internal changes are in the
git history.

Versions follow [semantic versioning](https://semver.org). Before 1.0 a minor
version may change an API or the wire; it says so here under **Changed**.

## 0.1.0 (not released yet)

The first release. There is nothing to migrate from; this is what it contains.

### The registry

- A broker with a catalog of contracts, implementations, lookup and events
  ([Overview](docs/OVERVIEW.md)). Its registry survives a restart.
- Contracts and implementations are addressed by their content, `sd1` and `im1`,
  computed alike in Java and TypeScript ([Fingerprints](docs/FINGERPRINTS.md)).
- A contract pins the Ecore models of its payload. The broker keeps them, or reads
  them from a Model Atlas, and consumers fetch what they lack. A Java provider
  hands in every model its contract pins and it has, also those no parameter names.
  A consumer follows a provider that registers with another version of a model it
  fetched.
- Consumers hear that a service goes before it is gone. Providers that promise a
  heartbeat are retired when it stops ([Eventing](docs/EVENTING.md)).
- A container image, configured by environment variables
  ([Deployment](docs/DEPLOYMENT.md)).
- A user guide by [use case](docs/USE_CASES.md), with pages of its own for
  [security](docs/SECURITY_SETUP.md), [conditions](docs/CONDITIONS_USE_CASES.md),
  [tags](docs/TAGS_USE_CASES.md) and [troubleshooting](docs/TROUBLESHOOTING.md), and a
  reference of every [rule and code](docs/CONTRACT_RULES.md).

### Calls

- Over REST, MQTT (3.1.1 and 5) and AMQP 0-9-1, and directly where caller and
  service share a framework or process ([Transports](docs/TRANSPORTS.md)).
- Payloads as XMI, Protobuf or JSON; the contract says which.
- Answers that come later, streams with flow control, and broadcasts that all
  receivers share.
- Declared errors arrive as the declared error on every transport. Of any other
  failure the caller learns a number, and the log has the reason.
- What a caller sends cannot begin a line of its own in the log.

### Clients

- SDKs for Java (OSGi) and TypeScript. The TypeScript packages are used from this
  repository; they are not on npm.
- OSGi Remote Service Admin, checked with the OSGi TCK: a service exported in one
  framework is injected in another ([Remote Service Admin](docs/RSA.md)). A node
  imports only the interfaces its `import.interfaces` names; without that list it
  imports whatever a bundle waits for, and warns.
- A contract served from its document with a configuration and no transport code;
  templates and generators for code in both languages
  ([Code generation](docs/CODE_GENERATION.md)).
- bnd libraries for other workspaces ([bnd libraries](docs/BND_LIBRARIES.md)).

### Security

- Bearer tokens (OpenID Connect) and mutual TLS, roles per operation stated in the
  contract, on every transport ([Security](docs/SECURITY.md)). The broker image is
  secured unless told otherwise.
- API keys for calls to endpoints outside Fennec Services.
- A reference names the account that registered the service, as the broker verified it
  ([Check who offers a service](docs/SECURITY_SETUP.md#check-who-offers-a-service)).

### Around it

- Tags over contracts and implementations, with rules, requests and a view of the
  broker per tag ([Tags](docs/TAGS.md)).
- Conditions over services, which a component waits for like for any OSGi
  `Condition` ([Conditions](docs/CONDITIONS.md)).

### Good to know

- Requires Java 21; the TypeScript side requires Node 24.
- A stream can be an answer, not an argument.
- One broker has one authentication mode and one domain. Brokers do not talk to each
  other.
- A remote call carries the identity of the calling node, not of its user.
- Over MQTT, a TypeScript consumer with a dot in its name now listens under that
  name, as a Java one does: `…/res/node.example.1/…`, no longer
  `…/res/node_example_1/…`. An ACL written for the old spelling has to be adapted.
  A `*` over MQTT, and `/` and `+` over AMQP, stay as well.
- Events have no history: after an interruption a client reads the current state and
  tells its listeners what changed.
- The OpenTelemetry integration is not part of this release; the interface it plugs
  into is.
