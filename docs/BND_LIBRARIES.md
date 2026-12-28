# Using Fennec Services from your own bnd workspace

Fennec Services ships two kinds of bnd library, the same way
[EMF OSGi](https://github.com/eclipse-fennec/emf.osgi) does: one for the
workspace, which makes the bundles resolvable, and nine for projects,
which say what a project compiles against and what a launch runs.

| Library | Kind | Gives you |
| --- | --- | --- |
| `fennecServices` | workspace | a Maven repository with every bundle the run lists below name, and the project libraries themselves |
| `enableFennecServicesClient` | project | the SDK: publish, look up, invoke |
| `enableFennecServicesRsa` | project | Remote Service Admin on the registry |
| `enableFennecServicesSecurity` | project | bearer tokens: supply them, verify them |
| `enableFennecServicesSecurityRest` | project | authentication on the REST applications a node serves |
| `enableFennecServicesMqtt` | project | the MQTT transport: call, hear events, serve a contract on topics |
| `enableFennecServicesRsaMqtt` | project | Remote Service Admin over MQTT |
| `enableFennecServicesAmqp` | project | the AMQP transport: call, serve a contract on routing keys |
| `enableFennecServicesM2T` | project | the code generator's inputs: the m2t templates and `services.ecore`, named by `${fennec.services.templates}` and `${fennec.services.ecore}` ([Code generation](CODE_GENERATION.md#in-your-own-workspace)) |
| `enableFennecServicesRsaAmqp` | project | Remote Service Admin over AMQP |
| `enableFennecServicesConditions` | project | [conditions over services](CONDITIONS.md) as OSGi Conditions of a node |

## In the workspace

Add the workspace library to the `-library` of your `cnf/build.bnd` (or
the file your workspace keeps it in), next to the libraries you already
use:

```properties
-library: \
	fennecServices,\
	jakartaREST
```

That puts one repository into the workspace — *Eclipse Fennec Services*,
indexed from Maven Central and its snapshot repository — with exactly
what the run lists name, plus
`…services.xmi.codec.jakartars.whiteboard` (see below).

## In a project

```properties
# bnd.bnd of a project that publishes or consumes services
-library: enableFennecServicesClient
```

`project.bnd` of each library adds a `-buildpath.fennec.services.<role>`:

| Library | Compiles against |
| --- | --- |
| `enableFennecServicesClient` | `…services.api`, `…model`, `…runtime`, `…client.java` |
| `enableFennecServicesRsa` | `org.osgi.service.remoteserviceadmin`, `…services.rsa` |
| `enableFennecServicesSecurity` | `…services.api` (`TokenSupplier`, `CallPrincipal`), `…security.jwt` (`JwtVerifier`) |
| `enableFennecServicesSecurityRest` | `…security.rest` (`SecurityNames`) |
| `enableFennecServicesMqtt` | `…flavor.messaging` (channels, where answers go, QoS), for a project that names placements itself |
| `enableFennecServicesRsaMqtt` | nothing — the flavor is a configuration |
| `enableFennecServicesAmqp` | `…flavor.messaging`, the same rules |
| `enableFennecServicesM2T` | nothing — it only names the generator's inputs; the generated interface compiles against `enableFennecServicesClient` |
| `enableFennecServicesRsaAmqp` | nothing — the flavor is a configuration |
| `enableFennecServicesConditions` | `…conditions.client` (`RemoteConditions`), `…conditions.model` |

A service exported through Remote Service Admin usually needs nothing at
compile time: it is a plain OSGi service with `service.exported.*`
properties, and `@RolesAllowed` on its interface if only some callers
may call it ([Remote Service Admin](RSA.md#who-may-call)).

## In a launch

```properties
# app.bndrun
-library: \
	enableJakartaREST,\
	enableFennecServicesClient,\
	enableFennecServicesSecurity,\
	enableFennecServicesSecurityRest

-runbundles: \
	… your own bundles, Declarative Services, a configuration stack …
```

`bndrun.bnd` of each library adds a `-runbundles.fennec.services.<role>`,
which bnd merges into the launch's `-runbundles`. The lists carry this
project's bundles and what they need directly — never an HTTP stack or
Jersey, which `enableJakartaREST` (or your own choice) brings, and never
a configuration stack, which every launch picks itself. That is on
purpose: a library that brings a second HTTP stack into a launch is a
launch that takes minutes to start.

A launch that only calls does not need a Jakarta REST whiteboard from
us: the XMI providers in `…xmi.codec.jakartars` are plain classes (#381).
What it still needs is a `jakarta.ws.rs.client.ClientBuilder` service.
`enableJakartaREST` brings one in `org.eclipse.osgitech.rest` (1.2.3),
together with the whiteboard and an HTTP server that this bundle
requires. The client alone, `org.eclipse.osgitech.rest.client`, comes with
OSGi Technology REST 1.3, which is **not released yet**: this workspace
runs a build of its own from `cnf/osgitech-local/`, so all launches and
tests here use 1.3, and 1.2.3 is not covered by them. With the client alone
the launch has to name the JAX-RS runtime, because the API does not find
Jersey in a framework and only the whiteboard sets it; without this line
everything resolves and no `ClientBuilder` ever appears:

```properties
-runproperties: \
	jakarta.ws.rs.ext.RuntimeDelegate=org.glassfish.jersey.internal.RuntimeDelegateImpl
```

A launch that serves resources straight from
the whiteboard (hand-written or generated by m2t) adds
`org.eclipse.fennec.services.xmi.codec.jakartars.whiteboard`, which
registers the providers as whiteboard extensions.

| Library | Runs |
| --- | --- |
| `enableFennecServicesClient` | the SDK and the REST transport, the wire codec, CloudEvents, EMF, protobuf |
| `enableFennecServicesRsa` | the RSA core, its role configuration, REST distribution and discovery, the topology manager, the generic REST distribution, the EObject registry, the RSA and Event Admin APIs — on top of the client |
| `enableFennecServicesSecurity` | the client-credentials token supplier, the JWT verifier, Nimbus JOSE+JWT. No Jakarta REST: a node that calls, or serves over messaging only, needs nothing else |
| `enableFennecServicesSecurityRest` | the filters of modes `bearer`, `bearer-optional` and `none`, `@RolesAllowed`, and the client-certificate filter of mode `mtls` — on top of `…Security`, for a node that serves over REST. Without it an application that states a mode is not served |
| `enableFennecServicesMqtt` | the messaging transport (`…client.messaging`, `…provider.messaging`, the flavor rules, the messaging link, Gecko Messaging `api` and `core`) with the `mqtt3` binding and the Paho build it drives — on top of the client. MQTT 5 (`mqtt.version=5`) is not in it: a launch that wants it adds `org.gecko.messaging.mqtt` and `org.eclipse.paho.mqttv5.client` |
| `enableFennecServicesRsaMqtt` | `…rsa.distribution.messaging` and the discovery that hears events over MQTT — on top of `…Rsa` and `…Mqtt` |
| `enableFennecServicesAmqp` | the same messaging transport with the `amqp` binding, the RabbitMQ client and the Netty 4.2 it requires — on top of the client |
| `enableFennecServicesRsaAmqp` | `…rsa.distribution.messaging` and the discovery that hears events over AMQP — on top of `…Rsa` and `…Amqp` |
| `enableFennecServicesConditions` | `…conditions.client` and `…conditions.model` — on top of the client. A node whose RSA role names `conditions` or `start.conditions` needs it |

The security components act only where configured or where an
application asks for their mode, so the security list is safe in a
launch that runs open. How a node is
configured — `DDSR_OAUTH_*`, `DDSR_JWT_*` — is in
[Getting started](GETTING_STARTED.md#open-or-secured) and
[Security](SECURITY.md).

MQTT comes in two lists, so that a client that speaks MQTT does not
pull Remote Service Admin: `enableFennecServicesMqtt` for the transport,
and `enableFennecServicesRsaMqtt` next to it and `…Rsa` for a node that
exports or imports over `fennec.mqtt`. Every MQTT part is dormant until
it is given a broker (`messaging.broker`, or the RSA role's `mqtt.url`), so
the transport list is safe in a launch that speaks only REST. A part
that is given a broker creates its connection as a messaging instance
by configuration, so such a launch needs the Configuration Admin
service — the one piece of the configuration stack the MQTT list does
count on. AMQP comes the same way, in `enableFennecServicesAmqp` and
`enableFennecServicesRsaAmqp`. A node with `flavor=fennec.amqp` hears the
broker's events over AMQP as well, unless `discovery.flavor` says
otherwise. The transport is the
same bundles in both lists — one invoker and one distribution for
every protocol — and what a list adds is its binding and that
binding's client library. They are named in both, so that either list
stands alone.
Gecko Messaging 2.0 is a snapshot for now, which the
`fennecServices` index resolves from the Central snapshot repository.
Which
flavor a node speaks is in [Remote Service Admin](RSA.md) and
[Transports](TRANSPORTS.md).

## Versions

Every list names this project's bundles as a range on the release line —
`[0.1.0,0.2.0)` today, `base-version` up to the next minor: a patch
release is picked up, a minor release is a decision. Third-party bundles
carry the range this project's own launches resolve to.

## How the lists are kept honest

The lists are written once, in
`org.eclipse.fennec.services.bnd.library.project/library/`, and used
twice: the library bundle ships those directories, and
`org.eclipse.fennec.services.bnd.library.itest` runs them — with
`-library: <dir>;version=file`, so nothing has to be published first —
in one framework together with an HTTP stack, Jersey and Declarative
Services. Its test, part of every `./gradlew build`, checks that every
bundle a list names is installed and resolves, that nothing in the
framework stays unresolved, that every range follows `base-version`,
and that every bundle of ours is in the `fennecServices` index. A bundle
missing from a list is a red build, not a downstream launch that does
not start.
