# Deployment

The deployable artifact of this repository is a **container image of the
broker**. Everything else — providers, consumers, the TS track — is a
library or an example: those run wherever your application runs and only
need the broker's URL. This document covers the image, its
configuration surface and the CI that publishes it. For running the
whole flow from source see [GETTING_STARTED.md](GETTING_STARTED.md).

## The image

| | |
|---|---|
| Docker Hub | `docker.io/eclipsefennec/emf.services` |
| GHCR | `ghcr.io/eclipse-fennec/emf.services` |
| Tags | `broker-snapshot` (branch `snapshot`), `broker-latest` (branch `main`), plus the immutable `broker-<bundle version>` of every build |
| Platforms | `linux/amd64`, `linux/arm64/v8` |
| Base | `gcr.io/distroless/java21-debian12:nonroot` — no shell, no package manager, runs as uid **65532** |
| Content | the bnd executable jar exported from `broker.bndrun` (REST + SSE, MQTT bundles present but dormant) |

The image contains exactly the `broker.jar` that was exported in the
same CI build that published the bundles to Maven, so an image tag and a
bundle version always describe the same code.

## Running it

```bash
docker run -d --name ddsr-broker \
  -p 8887:8887 \
  -v ddsr-broker-data:/opt/services/data \
  -e DDSR_PUBLIC_URL=http://broker.example.com:8887/ddsr/rest \
  -e DDSR_JWT_ISSUER=https://idp.example.com/realms/fennec \
  -e DDSR_JWT_JWKS_URI=https://idp.example.com/realms/fennec/protocol/openid-connect/certs \
  docker.io/eclipsefennec/emf.services:broker-snapshot

curl -i http://localhost:8887/ddsr/rest/catalog  # readiness: 401 without a token
```

The image runs the broker **secured** (`DDSR_AUTH_MODE=bearer`): every
call needs a bearer token of the configured issuer, see
[Security](SECURITY.md) §7a. The three `DDSR_JWT_*` variables tell it
whom to trust. Without them there is no verifier, and a bearer broker
without a verifier serves nothing at all — it fails closed, never open.
For a broker to develop against, say `-e DDSR_AUTH_MODE=none` instead.

A secured broker also asks for **roles**: a provider needs
`service-provider`, a consumer `service-consumer`, and curating the
catalog or reading the registry snapshot `service-admin`
([Security](SECURITY.md) §3). Give your clients those roles in the
identity provider and tell the verifier where they are — for Keycloak
realm roles `-e DDSR_JWT_SCOPE_CLAIM=realm_access.roles`. A client
without the role gets `403`, naming the role it lacks.

The broker is up as soon as `GET /ddsr/rest/catalog` answers — about
two seconds; `401` in bearer mode, `200` in mode none. A `404` that does
not go away means the applications were never deployed: bearer without
a verifier. There is no `HEALTHCHECK` in the image because the
distroless base ships neither a shell nor curl; wire that probe up in
your orchestrator instead (Kubernetes: an `httpGet` readiness probe on
`/ddsr/rest/catalog` that accepts 401, or a TCP probe on the port).

### Configuration

Every knob is an environment variable, read by the broker's
`OSGI-INF/configurator` JSON through the Felix ConfigAdmin
interpolation plugin. The defaults are the ones
[GETTING_STARTED.md](GETTING_STARTED.md) uses, so a host launch of
`broker.jar` behaves identically and honours the same variables.

| Variable | Default | Meaning |
|---|---|---|
| `DDSR_PUBLIC_URL` | `http://localhost:8887/ddsr/rest` | The address the broker **advertises for itself** in the catalog. Consumers dial exactly this URL, so in any deployment other than `--network=host` it must be the externally reachable one. |
| `DDSR_HTTP_PORT` | `8887` | Port the broker listens on (inside the container). |
| `DDSR_HTTP_HOST` | `0.0.0.0` | Interface the broker binds. |
| `DDSR_MODELS_STRICT` | `false` | Refuse a contract whose slots are typed with a payload model it does not pin in its `models` (#256). Pinned models must resolve in the broker's model source either way; see [Security](SECURITY.md) (the gate). |
| `DDSR_MODELS_MAX_BYTES` | `0` | The largest payload model `PUT /models` accepts, in bytes (`max.body.bytes` of the `BrokerModels` distribution, #355). `0` keeps the 1 MiB that bounds every other broker body; a larger model is refused with `413`. A model generated from a whole protocol can be several megabytes. The model is held in memory, so allow for it in the heap. The value is capped at 64 MiB (a larger one is logged at WARNING and clamped), and only one upload at a time may grow past 1 MiB; a second one is answered `503` with `Retry-After` (#333). |
| `DDSR_MODELS_TOTAL_MAX_BYTES` | `268435456` | What the broker's own store of payload models takes in all; each model counts at least 4 KiB. When it is reached, models that no contract of the catalog uses and that were handed in more than an hour ago are dropped. If that is not enough, the next model is refused (240, `400`). `0` sets no limit. |
| `DDSR_MODELS_PRINCIPAL_MAX_BYTES` | `134217728` | The same for what one principal handed in since the start of the broker. |
| `DDSR_CATALOG_MAX_CONTRACTS` | `20000` | The most contracts in the catalog; a further one is refused (204). `0` sets no limit. |
| `DDSR_CATALOG_PRINCIPAL_MAX_CONTRACTS` | `5000` | The most contracts one principal may add. |
| `DDSR_MODELS` | `embedded` | The broker's source of payload models (#256): `embedded`, the store in the broker that providers hand their models to, or `atlas`, a Model Atlas that holds the released ones (the next three rows). |
| `DDSR_MODELS_ATLAS_URI` | *(empty)* | Base URI of the Model Atlas REST API, e.g. `http://atlas:8080/atlas/rest`. Empty means no atlas source, without an error; with `DDSR_MODELS=atlas` the broker then waits for one. |
| `DDSR_MODELS_ATLAS_SCOPE` | *(empty)* | The atlas scope the payload models are read from. Required with a URI. |
| `DDSR_MODELS_ATLAS_STAGE` | `release` | The stage a model must have reached in the atlas before a contract may pin it. |
| `DDSR_HEARTBEAT_INTERVAL_MAX_SECONDS` | `86400` | The longest interval a provider may promise its heartbeats in; one that promises a longer one is refused with `400`. `0` sets no limit. |
| `DDSR_DOMAIN` | *(empty)* | The one domain this broker serves — a tenant, a topology (see [Security](SECURITY.md) §3). Which callers belong to it is the verifier's issuer and audience below; the name is written onto every registration and session. Empty is the single default domain. |
| `DDSR_AUTH_MODE` | `bearer` | `bearer`, `mtls` or `none`. Bearer needs the verifier below, `mtls` HTTPS with client certificates (the `DDSR_HTTPS_*` and `DDSR_MTLS_*` rows); `none` is an open broker, meant for development. See [Security](SECURITY.md) §7a and §7d. |
| `DDSR_JWT_ISSUER` | *(empty)* | The token issuer the broker trusts (`iss`), e.g. a Keycloak realm URL. Empty means no verifier — and in bearer mode a broker that serves nothing. |
| `DDSR_JWT_JWKS_URI` | *(empty)* | Where the issuer's signing keys are fetched. May be an internal address the broker reaches the identity provider by. Required with an issuer. |
| `DDSR_JWT_AUDIENCES` | `ddsr-broker` | Comma-separated `aud` values a token must carry one of. One audience for the broker keeps a token minted for somebody else from being replayed here. |
| `DDSR_JWT_SUBJECT_CLAIM` | `sub` | The claim that names the caller — what a registration's owner and a session's `consumerId` are held against. With Keycloak client credentials, `sub` is the service account's generated id; `azp` is the client id, the readable and stable name of a node. |
| `DDSR_JWT_SCOPE_CLAIM` | `scope` | Dot path of the claim carrying the scopes: `scope` (OAuth, space-separated) or e.g. `realm_access.roles` (Keycloak realm roles). |
| `DDSR_HTTP_ENABLE` | `true` | Whether the plain HTTP listener runs. Behind TLS in the framework, `false`; next to a gateway that ends TLS, it is where the gateway talks to. |
| `DDSR_HTTPS_ENABLE` | `false` | Whether the broker serves HTTPS itself (Felix Jetty). |
| `DDSR_HTTPS_PORT` | `8443` | Port of the HTTPS listener. |
| `DDSR_HTTPS_KEYSTORE` / `_PASSWORD` / `_TYPE` | *(empty)* / *(empty)* / `PKCS12` | The broker's own certificate and key. The password is also the key's. |
| `DDSR_HTTPS_TRUSTSTORE` / `_PASSWORD` / `_TYPE` | *(empty)* / *(empty)* / `PKCS12` | The authorities whose client certificates the TLS layer accepts. |
| `DDSR_HTTPS_CLIENT_CERTIFICATE` | `none` | `needs` for mode `mtls`: no TLS connection without a certificate; `wants` asks without requiring. |
| `DDSR_MTLS_TRUSTED_ISSUERS` | *(empty)* | Mode `mtls`: DNs of the accepted authorities, separated by `\|`; announced in the broker's `MutualTlsScheme`. Empty: the trust store decides. |
| `DDSR_MTLS_ROLES` | *(empty)* | Mode `mtls`: the roles per certificate CN, `subject=role,role`, entries separated by `\|`, e.g. `node-a=service-provider,service-consumer\|ops=service-admin`. |
| `DDSR_GIVEN_CONDITIONS` | *(empty)* | [Conditions](CONDITIONS.md#given-with-the-configuration) the broker is given at its start, as the content of an XMI document. |
| `DDSR_GIVEN_CONDITIONS_FILE` | *(empty)* | The same as a file. Not to be confused with `DDSR_CONDITIONS_FILE`, where the broker keeps those registered later. |
| `DDSR_TAGS_MAX_REQUESTS` | `10000` | How many requests for [tags](TAGS.md#tags-a-provider-brings) may wait for an administrator. |
| `DDSR_TAGS_MAX_PER_TARGET` | `100` | How many of the tags one contract or implementation asks for are looked at. |
| `DDSR_REPORT_GRACE_SECONDS` | `60` | How long after a start a condition that lacks nothing but [reports](CONDITIONS.md#reports) is unknown instead of not satisfied. Longer than reporters take to repeat theirs. |
| `DDSR_SESSION_CONDITIONS` | `true` | `false`: consumers define no conditions of their own, only the role `condition-admin` does ([Conditions](CONDITIONS.md)). |
| `DDSR_SESSION_CONDITIONS_MAX_ENTRIES` | `1000` | How many entries the conditions of one consumer session have together. |
| `DDSR_MTLS_GATEWAY_HEADER` | *(empty)* | Mode `mtls` behind a gateway that ends TLS: the header it puts the client certificate in (PEM, URL-encoded PEM or base64 DER). |
| `DDSR_MTLS_GATEWAY_ADDRESSES` | *(empty)* | The remote addresses that header is believed from, comma-separated. |

The context path (`/ddsr/rest`) is a frozen wire contract, not a
configuration — see the wire-name note in [CLAUDE.md](https://github.com/eclipse-fennec/emf.services/blob/snapshot/CLAUDE.md).

### Events over MQTT, when a deployment wants them

The image carries the MQTT event transport and leaves it asleep. One
variable turns it on; nothing else about the container changes, and
there is no second image:

```bash
docker run -d --name ddsr-broker \
  -p 8887:8887 \
  -e DDSR_PUBLIC_URL=http://broker.example.com:8887/ddsr/rest \
  -e DDSR_JWT_ISSUER=https://idp.example.com/realms/fennec \
  -e DDSR_JWT_JWKS_URI=https://idp.example.com/realms/fennec/protocol/openid-connect/certs \
  -e DDSR_MQTT_URL=tcp://mosquitto:1883 \
  docker.io/eclipsefennec/emf.services:broker-snapshot
```

| Variable | Default | Meaning |
|---|---|---|
| `DDSR_MQTT_URL` | *(empty)* | Where lifecycle events are published. **Empty means no MQTT at all**: the transport registers no sink, logs one line saying so, and the broker serves its events over SSE alone. |
| `DDSR_MQTT_TOPIC_PREFIX` | `ddsr/events` | The one channel all events go to. A frozen wire name until #4 — change it only if both sides of your deployment agree. |
| `DDSR_MQTT_CLIENT_ID` | *(empty)* | MQTT client identifier. Empty means `ddsr-broker-` plus the first eight characters of the framework's UUID — new with every start, and never the same for two brokers, which would otherwise disconnect each other. Name one only if your MQTT broker's access rules are written against client ids. |
| `DDSR_MQTT_EVENT_SOURCE` | `/fennec/services/broker` | The CloudEvents `source` of every event this broker sends — what a reader uses to tell two brokers apart. |
| `DDSR_MQTT_VERSION` | `3` | Which MQTT the broker speaks to the MQTT broker: `3` (3.1.1) or `5`. Subscribers need not speak the same. |
| `DDSR_MQTT_QOS` | `0` | Fits a stream whose consumers re-snapshot on reconnect anyway; raise it if your consumers do not. |
| `DDSR_MQTT_RECONNECT_MAX_ATTEMPTS` | `-1` | Failed connect attempts in a row after which the broker gives up on the MQTT broker (#297): it logs SEVERE, no longer counts the MQTT sink, and its runtime service shows the link as `gave-up` — a container health check or an orchestrator restarts it. `-1` is the messaging library's default (100), `0` never gives up. |
| `DDSR_MQTT_RECONNECT_MAX_DELAY_SECONDS` | `-1` | The longest wait between two attempts; `-1` is the default (30 s). |
| `DDSR_MQTT_TLS_KEYSTORE` / `_PASSWORD` | *(empty)* | PKCS12 key store with the certificate the broker shows the MQTT broker — for a messaging broker that demands client certificates ([Security](SECURITY.md) §7d). Used only with an `ssl://` URL. |
| `DDSR_MQTT_TLS_TRUSTSTORE` / `_PASSWORD` | *(empty)* | PKCS12 trust store with the authorities the broker believes for the MQTT broker's certificate; empty means the JVM's. |
| `DDSR_MQTT_USERNAME` / `_PASSWORD` | *(empty)* | For an MQTT broker that asks for a name and a password. |
| `DDSR_AMQP_URL` | *(empty)* | The same events over AMQP 0-9-1, e.g. `amqp://rabbit:5672` — published to the topic exchange `amq.topic` under the routing key `ddsr.events`. Empty means no AMQP. Independent of `DDSR_MQTT_URL`: a broker publishes on every messaging broker it is given. |
| `DDSR_AMQP_TOPIC_PREFIX`, `_CLIENT_ID`, `_EVENT_SOURCE`, `_QOS`, `_RECONNECT_*`, `_USERNAME`, `_PASSWORD`, `_TLS_*` | as their `DDSR_MQTT_` twins | The prefix is written the MQTT way (`ddsr/events`) and spelled as a routing key by the transport. The TLS stores are used with an `amqps://` URL. |

Both transports run side by side: a consumer that subscribes over SSE
and one that subscribes over MQTT see the same events, and
[EVENTING.md](EVENTING.md) says what each is guaranteed.

What the image does **not** carry is OpenTelemetry. The bundles it needs
have not been released, and this project's half is out of the build for
now, see [TELEMETRY.md](TELEMETRY.md).

### Payload models from a Model Atlas

By default the broker keeps the payload models providers hand in
(`DDSR_MODELS=embedded`). An organisation that runs the Model Atlas can
make it the authority instead: a contract may then pin only a model the
atlas has released. The published file image of the atlas is enough;
its scope comes from the environment, and models placed in a seed
folder under `scopes/<scope>/` land on stage `release`:

```bash
podman network create fennec

podman run -d --name atlas --network fennec -p 8080:8080 \
  -e MODEL_ATLAS_SCOPE=fennec -e INITIAL_MODELS_FOLDER=/initial-models \
  -v ./initial-models:/initial-models:ro,Z \
  docker.io/eclipsefennec/model.atlas:file-snapshot

podman run -d --name broker --network fennec -p 8887:8887 \
  -e DDSR_MODELS=atlas \
  -e DDSR_MODELS_ATLAS_URI=http://atlas:8080/atlas/rest \
  -e DDSR_MODELS_ATLAS_SCOPE=fennec \
  -e DDSR_JWT_ISSUER=… -e DDSR_JWT_JWKS_URI=… \
  docker.io/eclipsefennec/emf.services:broker-snapshot
```

How long the broker waits for the atlas is in the configuration
`org.eclipse.fennec.services.models.atlas`: `connect.timeout.ms` (5000) and
`read.timeout.ms` (10000).

The broker reads through the atlas's client library and computes the
fingerprint of every answer itself. It starts only once the atlas
source is configured: with `DDSR_MODELS=atlas` and no URI there is no
model source, and the broker waits for one. Harness scenario L runs
exactly this pair.

**Atlas and broker in one framework (#354).** A launch that runs the
atlas next to the broker adds
`org.eclipse.fennec.services.models.atlas.local`. It reads through the
atlas's own `RegistryReader` service instead of its REST API, and
nothing else changes:

- The configuration is the same PID, `org.eclipse.fennec.services.models.atlas`.
  It needs only `scope` (and `stage`); `base.uri` stays empty, so the REST
  variant does not register.
- It is also `fennec.models=atlas`. If both variants are there, the
  in-process one ranks higher.
- It exists only while the atlas's reader service does. Without a
  scope it registers nothing.

### State and the data volume

The broker persists its registry as a synchronous XMI snapshot after
every acknowledged mutation, to `broker-state.xmi` in its working
directory — which in the image **is** the volume mount point
`/opt/services/data`. On start it restores the snapshot if one is there,
so a restart keeps catalog, providers and implementations.
A file is written beside its target (`….tmp`), forced to the disk and
then renamed, so a broker that is killed while it saves finds the
document before the change or the one after it. That needs the
directory: mount the directory, not a single file.
The tags beside the broker ([Tags](TAGS.md)) are kept in a file of their
own on the same volume, `broker-tags.xmi` (`DDSR_TAGS_FILE` names
another); a registry snapshot that cannot be read any more does not take
them along. The definitions of [Conditions](CONDITIONS.md) are kept the
same way in `broker-conditions.xmi` (`DDSR_CONDITIONS_FILE`). A tag or
condition file that cannot be read is moved to
`<file>.unreadable-<timestamp>`, the log says so as SEVERE, and the broker
starts without its content; to go back, put a repaired copy in its place
while the broker is stopped.
Which providers send heartbeats, and at what interval, is kept in
`broker-state-liveness.properties` (#399). After a restart each of them
has two intervals to be heard from; one that does not come back is
retired as `PROVIDER_LOST` instead of staying listed.
Who registered what, and who added which contract (subject and issuer), is kept in
`broker-state-owners.properties`, so that after a restart nobody else
can change or take over a registration. A broker without authentication
does not write it. If you change the issuer of the tokens, stop the
broker and delete this file: its registrations belong to principals of
the old issuer. Registrations of a broker that did not have the file yet
are claimed by the next publish or modification.

An update keeps the volume. When one of the broker's own contracts has
changed, the new one is announced and the one of the version before is
removed from the catalog (#405).

Defining [conditions](CONDITIONS.md) needs the role `condition-admin`
since #406, no longer `service-admin`. Create it before the new broker
comes and give it to whoever defines them; in Keycloak, make
`service-admin` a composite role that includes it. Without that an
administrator gets 403 for conditions, and for nothing else.
Reporting what conditions expect takes the role `condition-reporter`
(#408), which no other role includes.

The payload models providers hand in ([Fingerprints](FINGERPRINTS.md),
#256) are kept on the same volume too, one file per model under
`broker-models/` (#376): the broker restores the registrations, and a
provider that stayed connected through the restart does not hand its
models in again. Without them, a consumer could not read that
provider's payloads.

A snapshot is only readable by the model version that wrote it. EMF
rejects a document carrying a feature the current model no longer has —
`ServiceOperation.returnType` became `returnValue` with issue #41, for
example — and the broker then logs a SEVERE message, renames the file to
`broker-state.xmi.unreadable-<timestamp>` and **starts with an empty
registry**. Upgrading across such a model change therefore means the
providers re-publish. Files of the cold cache, payload models and
the two `broker-state-….properties` are kept in the same way when they
cannot be read. The broker never deletes such a file; delete it when you
no longer need it. If the snapshot cannot be renamed, the broker does
not start, because its first change would overwrite it.

The mount has to be writable by uid 65532. A named volume inherits the
image's ownership and just works; a **bind-mounted host directory does
not** unless you chown it:

```bash
mkdir -p /srv/ddsr-broker && chown 65532:65532 /srv/ddsr-broker
docker run ... -v /srv/ddsr-broker:/opt/services/data ...
```

Getting this wrong fails in a way worth knowing about: a mutation whose
persist fails is **rolled back**, so the broker starts, answers, and
reports `cannot self-publish: at least one API interface is missing from
the catalog` — an empty catalog rather than a crash.

### Stopping

`docker stop` / `podman stop` sends SIGTERM to the JVM, which runs as
PID 1. A shutdown hook stops the OSGi framework, so the broker withdraws
cleanly and writes its state. Every open server-sent-event stream (the
event stream each client keeps open, a broadcast, a streamed answer) is
ended first, without an `end` frame (#378). A receiver therefore takes
the stream as aborted and connects again. Before #378, the HTTP
whiteboard waited for those streams, and a broker with connected
clients ran into the stop timeout and was killed.

### How many contracts

A lookup takes the same time with 100 contracts and with 2000. A change does
not: each registration, modification and withdrawal writes the whole state, so
that an acknowledged change is on the disk. On a PC with two cores the broker
takes about 100 changes per second with 100 contracts and 30 with 2000; on a
small device with an SD card count on a fraction of that. More changes than
that at once wait, none is lost.

A restart is not such a moment: the broker reads its state back, and
providers that stayed connected do not register anew. For thousands of
contracts that change often, use several brokers.
`itest/load/run-broker.sh` measures it on your machine.

## Building the image locally

```bash
./gradlew jar      # the export takes the bundles as they are, and does not build them
./gradlew :org.eclipse.fennec.services.broker.rest:export.broker \
          :docker:broker:prepareDocker
podman build -t emf.services/broker:local docker/broker/
```

`prepareDocker` stages `broker.jar` into `docker/broker/content/`, which
is the same layout the CI container job assembles — so a local build and
a CI build read the same `Dockerfile` with the same context.

### The image with SJRWS on Java 25

The same broker can serve REST with
[SJRWS](https://github.com/geckoprojects-org/sjrws) instead of Jersey. This image is
for trying it out and is **not published**; build it yourself:

```bash
./gradlew jar      # as above
./gradlew :org.eclipse.fennec.services.broker.sjrws:export.broker-sjrws
./gradlew :docker:broker:prepareDocker
podman build -t emf.services/broker:sjrws \
  --build-arg JAR=broker-sjrws.jar \
  --build-arg JAVA_IMAGE=gcr.io/distroless/java25-debian13:nonroot \
  docker/broker/
```

Our bundles, the environment variables and the data directory are the same, so
you can change the image in both directions. The launch is
`broker-sjrws.bndrun`; it takes `broker.bndrun` and replaces only the REST
implementation. It includes the client of the Model Atlas. The published
client accepts Jakarta REST 3.1 only, so the build repackages it with a wider
range; the code is unchanged. CI runs the host harness against this broker,
too (`HARNESS_BROKER=sjrws`).

## The CI pipeline

```
push to snapshot / main
  ├─ harness           main only: both harnesses and the RSA TCK; the
  │                    release waits for them as well
  └─ verify            (reusable-verify, eclipse-fennec/.github)
      └─ release       (reusable-release) — build + testOSGi + export.broker + publish
          │              uploads broker.jar and the broker.rest bundle jar as "release-jars"
          ├─ uploads    reads the release job's log, fails on a refused upload
          ├─ docs       (reusable-docs)
          └─ container  (reusable-container, eclipse-fennec/.github)
                         downloads "release-jars", reads Bundle-Version off the
                         bundle jar, buildx-builds docker/broker/ for amd64+arm64,
                         pushes to Docker Hub and GHCR
```

The container job never rebuilds the jar — that is what keeps the image
from drifting away from the published bundles.

**What a snapshot publishes (#261).** Only the bundles another
workspace uses: the examples, demos, tests and harness configuration
carry `-maven-release: local` (the RSA bundles were held back too for
a while and are published again). A snapshot carries the jar and its
pom, no sources and no javadoc (`cnf/ext/snapshot-release.bnd`); a
release keeps all of it, signed. Every file is a request, and since
2026-11-12 Maven Central answers a burst of them with HTTP 429
(Cloudflare 1015). bnd logs a refused upload and carries on, so the
`uploads` job reads the release job's log and fails the run, naming
every bundle that did not reach Central.

All jobs but `harness` and `uploads` are central workflows owned by `eclipse-fennec/.github`
and pinned here by commit. This repository states only what is its own:
the image name, the variant prefix, the build context and the two jar
names. The tags that come out are `broker-<label>` and
`broker-<Bundle-Version>`, in both registries.

A snapshot build can also be started by hand, for a push that did not
start one — an Actions outage can leave a run queued where it can be
neither cancelled nor re-run:

```
gh workflow run snapshot.yml --ref snapshot
gh workflow run harness.yml --ref snapshot
```

Started on any other ref, the snapshot workflow does nothing: a
snapshot is only ever published from the `snapshot` branch.

Prerequisites on the repository:

- secrets `DOCKER_USERNAME` and `DOCKER_API_TOKEN` (Docker Hub); GHCR
  uses the run's `GITHUB_TOKEN`, which is why the calling workflows
  raise `packages: write`.

### Trying a release without releasing

```
tools/release-dry-run.sh
```

builds this checkout as a release into a directory below `build/`, about a
minute. Nothing is signed or sent, and `~/.m2` stays as it is. Then
`tools/check-release.py` looks at the result the way Central and a user
will: release versions, complete poms, sources and javadoc with something in
them, and every dependency present on Central. It fails with the list of
what is wrong; the changes of a release are in
[CHANGELOG.md](https://github.com/eclipse-fennec/emf.services/blob/snapshot/CHANGELOG.md).

### What blocks a release

- **Snapshots among what our bundles need**, as the dry run lists them: EMF
  OSGi 1.1.0, Gecko Messaging 2.0.0, m2x 0.1.0 (its OCL, for the
  conditions), the CloudEvents model 1.0.2 of common.models, Fennec protobuf
  0.1.0 and the Model Atlas client 0.1.0. A released bundle must not name
  them.
- **OSGi Technology REST 1.3.0** is a build of our own in
  `cnf/osgitech-local/`, which nobody outside can resolve. The step to
  SJRWS ([#425](https://github.com/eclipse-fennec/emf.services/issues/425))
  removes this one.
- **Snapshots among what builds this workspace:** the bnd libraries of
  Fennec (codec, m2x, persistence and others in `cnf/ext/central.mvn`)
  and bnd itself with its update plugin (`gradle.properties`). A release
  built with them cannot be built again.
- **Dependencies without an IP review** by Eclipse:
  `tools/restricted-dependencies.txt` has to be empty.

To add a second variant, add a `docker/<variant>/` context with its
`Dockerfile` and `prepareDocker` task, then add a second `container-*`
job with that variant's `runtime-jar`/`docker-context`; the variants
then build in parallel and a broken one does not block the others.

A variant is for an image that is genuinely a different thing to run.
Something a deployment merely switches — a second transport, an
exporter, a port — belongs in an environment variable of the one image,
which is exactly why MQTT is a variable here and not a `broker-mqtt`
image: two images that differ by a configuration are two images to
build, scan, sign and keep in step.
