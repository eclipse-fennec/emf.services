# Securing a setup

How to get from an open development broker to a setup in which everybody
proves who they are: tokens, certificates, roles, topics. This page is the
way to do it. Why it is built like that is in [Security](SECURITY.md), and
every variable of the broker in [Deployment](DEPLOYMENT.md).

## What you decide

Four things are checked, each by somebody else and each configured on its own:

| | Who checks | Configured where |
| --- | --- | --- |
| who may use the **registry** | the broker | `DDSR_AUTH_MODE` at the broker |
| who may call an operation over **REST** | the node that serves it | roles on the contract, `issuer` at the node |
| who may call over **MQTT or AMQP** | the node, by token; the messaging broker, by topic | the same, and the ACL of the messaging broker |
| who sees which **category** of services | a gateway in front | [tags and OPA](TAGS_OPA.md) |

**Securing the broker does not secure a single service.** The two have nothing
to do with each other: a node that serves an unguarded contract is open to
whoever reaches its port, however strict the broker is.

Two proofs exist. A **token** (`bearer`) says who somebody is, which roles they
hold and for whom the token was made. A **certificate** (`mtls`) says who
somebody is, and the receiving node maps the name to roles.

| Setup | Choose |
| --- | --- |
| development on one machine | [open](#open-for-development) |
| users sign in, or there is an identity provider already | [tokens](#tokens-step-by-step) everywhere |
| devices and servers without an identity provider | [certificates](#certificates-step-by-step) at the broker |
| registry must work while the identity provider is away | [certificates for the broker, tokens for calls](#certificate-at-the-broker-token-at-providers) |
| calls over a messaging broker | tokens, and [certificates and an ACL](#protect-topics) there |

## The roles

Every caller of the broker needs one of these. The names are fixed.

| Role | May | Who gets it |
| --- | --- | --- |
| `service-provider` | announce, change, withdraw and keep alive implementations, add contracts, hand in payload models | nodes that offer something |
| `service-consumer` | look up, hold a session, fetch payload models, read conditions, define conditions of its own session, read tags | nodes that use something, and signed-in users of web pages |
| `service-admin` | deprecate and remove contracts, read the whole registry, change tags and rules | administrators |
| `condition-admin` | define conditions for everybody | the one application that defines them |
| `condition-reporter` | report what conditions expect | who can say that something works |
| `tags-consumer` | read the registry under a tag, through the facade | applications that may see only a part |

- **A node that offers needs both** `service-provider` and `service-consumer`:
  when it restarts, it looks up what it had registered, and it learns the
  reference it sends its heartbeats for the same way. So does every node of an
  RSA role. With `service-provider` alone it is registered, sends no heartbeat, and
  is taken away after two missed ones; the log of the provider says so.
- `service-admin` does not contain the others. It is common to let it contain
  `condition-admin` in the identity provider; the broker itself does not.
- Nothing contains `condition-reporter`. Whose report counts is also said by the
  condition itself.
- Roles of your own (`payment-user`, `ledger-writer`) are what your contracts
  ask for. The broker does not know them.

Beyond the role, two things belong to their owner: a **registration** can be
changed and withdrawn only by who made it (code 211), and a **session** only by
the caller of that name (code 231). Hence the rule that causes the most trouble
when it is missed: **the consumer id has to be the name the broker reads from the
proof**: the claim in `DDSR_JWT_SUBJECT_CLAIM`, or the CN of the certificate.

## Open, for development

```bash
docker run -d -p 127.0.0.1:8887:8887 -e DDSR_AUTH_MODE=none \
  docker.io/eclipsefennec/emf.services:broker-snapshot
```

Everybody may do everything, removing contracts included. Look at which address
the port is bound to before you start it (`ss -ltnp`): `0.0.0.0` is the whole
network. The variable has to be stated, because the image is secured by default.
Without an issuer it then serves nothing and answers `404`.

A node with its own HTTP server binds with `http.host`, a Felix HTTP you configure
yourself with `org.apache.felix.http.host`.

## Tokens, step by step

The example uses Keycloak. Any OAuth 2.0 server that signs JWTs with RS256
works. Assumed: the realm is `https://id.example.com/realms/fennec`, a provider
`weather` and a consumer `dashboard`.

### 1. Set up the identity provider

1. **Realm roles**: the six above that you use, and those of your contracts.
2. **One client scope per receiver**, named like its audience: `ddsr-broker`,
   `weather`. Each has one mapper of type *Audience* that adds the name as a
   custom audience to the access token.
3. **One confidential client per node**, `weather` and `dashboard`, with service
   accounts on and every login flow off. The scopes `basic` and `roles` are
   default scopes. The receivers this node talks to are *optional* scopes:
   `ddsr-broker` for both, `weather` for `dashboard`.
4. **Give the roles** to the service account of each client: `weather` gets
   `service-provider` and `service-consumer`, `dashboard` gets
   `service-consumer` and the roles of the contracts it calls.

Why a scope per receiver: a token is asked for one receiver at a time, so
nobody who receives one can use it elsewhere. **A provider must not use the
broker's audience.** Clients never send a token for the broker to a provider, and a
contract that names only this audience cannot be called.

### 2. Run the broker

```bash
docker run -d --name ddsr-broker -p 8887:8887 -v ddsr-broker-data:/opt/services/data \
  -e DDSR_PUBLIC_URL=http://registry.example.com:8887/ddsr/rest \
  -e DDSR_AUTH_MODE=bearer \
  -e DDSR_JWT_ISSUER=https://id.example.com/realms/fennec \
  -e DDSR_JWT_JWKS_URI=https://id.example.com/realms/fennec/protocol/openid-connect/certs \
  -e DDSR_JWT_AUDIENCES=ddsr-broker \
  -e DDSR_JWT_SCOPE_CLAIM=realm_access.roles \
  -e DDSR_JWT_SUBJECT_CLAIM=azp \
  docker.io/eclipsefennec/emf.services:broker-snapshot
```

- `DDSR_JWT_ISSUER` is compared letter by letter with `iss`. It is usually the
  public address, even if the broker cannot reach it.
- `DDSR_JWT_JWKS_URI` is fetched by the broker. An internal address is fine.
- `DDSR_JWT_SCOPE_CLAIM` defaults to `scope`. With Keycloak realm roles it has to
  be set, otherwise every call is a `403`.
- `DDSR_JWT_SUBJECT_CLAIM`: with `azp` the name of a caller is its client id.
  With the default `sub` it is a generated id for service accounts, and that id
  is then the consumer id. For signed-in users `sub` is the right one, since
  `azp` is the same for all users of a page. Choose one for the whole setup.

Check it:

```bash
TOKEN=$(curl -s -u dashboard:SECRET -d grant_type=client_credentials -d scope=ddsr-broker \
  https://id.example.com/realms/fennec/protocol/openid-connect/token | jq -r .access_token)
curl -i -H "Authorization: Bearer $TOKEN" \
  "http://registry.example.com:8887/ddsr/rest/references?interface=Forecast"
```

`200` is right, `401` a matter of the token, `403` of the role, `404` a broker
without a verifier ([what to look at](TROUBLESHOOTING.md#401-403-404-503)). To see
what is in a token: `cut -d. -f2 <<<"$TOKEN" | tr '_-' '/+' | base64 -d 2>/dev/null | jq`.

### 3. Give a node its identity

With an RSA role, on the consumer and the provider alike:

```json
"org.eclipse.fennec.services.rsa.consumer": {
  "broker.url": "http://registry.example.com:8887/ddsr/rest",
  "registry.name": "dashboard",
  "token.uri": "https://id.example.com/realms/fennec/protocol/openid-connect/token",
  "client.id": "dashboard",
  ".client.secret": "$[env:CLIENT_SECRET]",
  "scope": "ddsr-broker"
}
```

The dot in front of `.client.secret` matters. Without it the setting is not read,
and the secret would be visible to every bundle. The consumer id is the
client id, unless `consumer.id` says something else, which it has to if the broker
reads `sub`.

Without RSA the same is two configurations, `…security.oauth` and the targets
at `…client.rest` ([Client framework](CLIENT_FRAMEWORK_GUIDE.md#talking-to-a-secured-broker)).
In TypeScript it is `consumerId` and `tokenSupplier: clientCredentials({…})`.

### 4. A provider checks tokens

Two things are needed, and neither works alone.

**Say who may call**, on the interface:

```java
@RolesAllowed("forecast-reader")
public interface Forecast {

	double temperature(String place);

	@RolesAllowed("forecast-writer")
	void correct(String place, double temperature);

	@PermitAll
	String version();
}
```

**Say whose tokens count**, at the node:

```json
"org.eclipse.fennec.services.rsa.provider": {
  "...": "as above, with the client weather",
  "issuer": "https://id.example.com/realms/fennec",
  "jwks.uri": "https://id.example.com/realms/fennec/protocol/openid-connect/certs",
  "audiences": ["weather"],
  "scope.claim": "realm_access.roles",
  "subject.claim": "azp"
}
```

| The interface | The node | What happens |
| --- | --- | --- |
| has roles | names an issuer | checked, over REST, MQTT and AMQP |
| has roles | names none | not exported, and the log says why. Never served open |
| has none | names an issuer | **served open.** The issuer has nothing to guard |
| has none | names none | served open. The log says `no issuer configured`, which is fine then |

A contract served from its document (`…provider.rest~x`) carries `security` in the
document, and the configuration needs `"fennec.auth": "bearer"` with
`"osgi.jakartars.extension.select": "(osgi.jakartars.name=fennec-auth-bearer)"`,
and a configured verifier (`org.eclipse.fennec.services.security.jwt`).

#### Say who may call

- **Several roles in one annotation are all needed.** Jakarta reads them as
  alternatives, Fennec Services does not. If either of two roles shall do, put
  a role into the identity provider that both groups get.
- `@RolesAllowed("**")` is any caller with a valid token.
- An annotation at the method replaces the one at the interface.
- Annotations of an inherited interface count. If two contradict each other, the
  export is refused.
- **`@PermitAll` lets calls without a token in, not calls with a bad one.** An expired token or
  one for another receiver is refused with `401` for every operation. A client that does not
  renew its token therefore loses the open operations too.
- `@DenyAll` is refused; leave the method out of the interface.
- Required roles are part of the contract. Changing one changes its fingerprint.

### 5. Users of a web page

A user signs in at the identity provider, and the page's token has to name the
receivers: `ddsr-broker` and each provider the page calls. The user needs
`service-consumer` and the roles of the contracts. Everything else is in
[Call from a browser](USE_CASES.md#call-from-a-browser).

Behind a service there is no user any more: what it calls in turn, it calls with
the identity of its own node.

## Certificates, step by step

### 1. An authority and the certificates

One authority signs a certificate for the broker and one for each node. This is
the least that works, for a trial; use the tool of your organisation otherwise.

```bash
# the authority; ca.key stays where certificates are issued
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -days 3650 \
  -subj "/O=Example/CN=Example CA" -keyout ca.key -out ca.crt \
  -addext "basicConstraints=critical,CA:TRUE" -addext "keyUsage=critical,keyCertSign,cRLSign"

issue() { # name, extensions
  openssl req -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes \
    -subj "/O=Example/CN=$1" -keyout "$1.key" -out "$1.csr"
  printf '%s\n' "$2" > "$1.ext"
  openssl x509 -req -in "$1.csr" -CA ca.crt -CAkey ca.key -CAcreateserial -days 365 \
    -extfile "$1.ext" -out "$1.crt"
  openssl pkcs12 -export -name "$1" -inkey "$1.key" -in "$1.crt" -certfile ca.crt \
    -passout "pass:$STORE_PASSWORD" -out "$1.p12"
}

issue registry "subjectAltName=DNS:registry.example.com
extendedKeyUsage=serverAuth"
issue weather "extendedKeyUsage=clientAuth"
issue dashboard "extendedKeyUsage=clientAuth"

# whom the nodes and the broker believe
keytool -importcert -noprompt -alias example-ca -file ca.crt \
  -keystore truststore.p12 -storetype PKCS12 -storepass "$STORE_PASSWORD"
```

- **The CN of a node's certificate is its name.** It is its consumer id, its owner
  name and its entry in the role mapping. If the node also has an OAuth client, the
  CN is the client id.
- **A server certificate needs the host name** in `subjectAltName`, exactly as
  clients dial it. The name is always checked.
- **Trust one authority**, or make sure that no two of them issue the same CN. The
  role mapping sees only the CN.
- A trust store is made with `keytool`. One made with `openssl pkcs12` from a
  certificate without a key is empty for Java.

### 2. The broker

```bash
docker run -d --name ddsr-broker -p 8443:8443 \
  -v ddsr-broker-data:/opt/services/data -v /etc/fennec/tls:/tls:ro \
  -e DDSR_PUBLIC_URL=https://registry.example.com:8443/ddsr/rest \
  -e DDSR_AUTH_MODE=mtls \
  -e DDSR_HTTP_ENABLE=false -e DDSR_HTTPS_ENABLE=true \
  -e DDSR_HTTPS_KEYSTORE=/tls/registry.p12 -e DDSR_HTTPS_KEYSTORE_PASSWORD \
  -e DDSR_HTTPS_TRUSTSTORE=/tls/truststore.p12 -e DDSR_HTTPS_TRUSTSTORE_PASSWORD \
  -e DDSR_HTTPS_CLIENT_CERTIFICATE=needs \
  -e DDSR_MTLS_TRUSTED_ISSUERS="CN=Example CA,O=Example" \
  -e DDSR_MTLS_ROLES="weather=service-provider,service-consumer|dashboard=service-consumer" \
  docker.io/eclipsefennec/emf.services:broker-snapshot
```

The files have to be readable for the user `65532` of the image. A certificate
without an entry in `DDSR_MTLS_ROLES` is let in and may do nothing: `403`.

Check it:

```bash
curl -i --cacert ca.crt --cert dashboard.crt --key dashboard.key \
  "https://registry.example.com:8443/ddsr/rest/references?interface=Forecast"
```

### 3. The nodes

```json
"org.eclipse.fennec.services.rsa.consumer": {
  "broker.url": "https://registry.example.com:8443/ddsr/rest",
  "registry.name": "dashboard",
  "consumer.id": "dashboard",
  "broker.authentication": "certificate",
  "tls.keystore": "/etc/fennec/tls/dashboard.p12",
  ".tls.keystore.password": "$[env:STORE_PASSWORD]",
  "tls.truststore": "/etc/fennec/tls/truststore.p12",
  ".tls.truststore.password": "$[env:STORE_PASSWORD]"
}
```

In TypeScript, `tlsFetch({ pfx, passphrase, ca })` goes into the `fetchFn` of the
client and of the plugin. `ca` is the PEM file; Node reads no trust store.

A page in a browser cannot take part in a broker in mode `mtls` this way; let it
go through a gateway or use tokens.

### Certificate at the broker, token at providers

The configuration above plus the client of [step 3](#3-give-a-node-its-identity)
(`token.uri`, `client.id`, `.client.secret`). The broker is shown the certificate
and no token, each provider a token for itself. The registry then does not
depend on the identity provider.

### Behind a gateway

A gateway that ends TLS checks the client certificate itself and hands it on:

```
DDSR_MTLS_GATEWAY_HEADER=X-Client-Cert
DDSR_MTLS_GATEWAY_ADDRESSES=10.0.0.5
```

The broker then runs plain HTTP behind it. The gateway has to **overwrite** the
header on every request, also when there is no certificate, and the broker must not
be reachable around it. PEM, URL-encoded PEM and base64 DER are understood.

### Renew a certificate

| What | How |
| --- | --- |
| key store of a node | write the new one under a **new file name** and update the configuration. The path is what tells that something changed |
| node that calls over MQTT or AMQP | open calls and streams finish on the old connection, new ones use the new one |
| node that serves over a messaging broker | is withdrawn and announced again; consumers rebind |
| broker's own certificate | replace the file, restart the broker. Registrations are kept |
| role mapping, trusted issuers at the broker | variables, so a restart |
| signing keys of the identity provider | nothing to do. A new key is fetched when a token names it, a withdrawn one is accepted for five minutes at most |

- **Renew before the end.** An expired certificate is refused, with `401` or already
  by the TLS handshake. Open connections go on until they break, so a missed
  renewal shows up at the next restart rather than on the day itself.
- An unreadable new key store changes nothing for calls over a messaging broker, the
  old connection stays; over REST the client does not come up.
- **Withdraw a certificate** by taking its entry out of `DDSR_MTLS_ROLES`: without a
  role it can do nothing. There is no check of revocation lists.
- A new authority: first add it to all trust stores, then issue, then remove the old
  one.

A node that gets its certificate at runtime should not start without it:
[Several nodes in one framework](USE_CASES.md#several-nodes-in-one-framework).

## Check who offers a service

**When.** A caller must be sure that a service was registered by the account it
expects, not only that somebody with the role `service-provider` offers it.

The broker writes the account it verified onto every reference:

| Property | Content |
| --- | --- |
| `ddsr.principal.subject` | the name the broker read from the proof, as for the consumer id |
| `ddsr.principal.issuer` | the issuer of the token, or the CA of the certificate |

As a filter of the lookup:

```java
client.consumer().findFirst("AppStore",
	"(&(ddsr.principal.subject=app-store)(ddsr.principal.issuer=https://idp.example/realms/apps))");
```

or on what was found, in TypeScript:

```ts
const subject = propertyOf(locator.reference, PRINCIPAL_SUBJECT_PROPERTY);
const issuer = propertyOf(locator.reference, PRINCIPAL_ISSUER_PROPERTY);
```

**Good to know**

- Prefer the filter. A caller whose service goes away looks for another one with the same
  filter; a check in code has to be repeated after every such change.
- Compare both. The same subject from another issuer is somebody else.
- Absent means *not verified*: the broker runs without authentication, or the
  service is one of the broker's own. Do not treat it as a match.
- Read them from the **reference**. A provider cannot write them there; in the
  implementation that travels with it, a provider can write anything.
- Update the broker first. One from before these properties passes on whatever a
  provider says under the names.
- `ddsr.provider.name` is no proof: a provider name is free again once nothing is
  registered under it. `ddsr.origin` is what a system calls itself.
- Everybody who may look up sees these accounts.
- The proxies of Remote Service Admin do not carry them, as no `ddsr.` name.

## Protect topics

Over MQTT and AMQP a call passes a third party. Two protections complement each
other: the token in the call, checked by the provider as over REST, and the access
rules of the messaging broker. The second is also the only protection for
*reading* along, and for broadcasts, which nobody asks for a token.

A Mosquitto that takes the CN as the user name:

```
listener 8883
cafile   /mosquitto/config/tls/ca.crt
certfile /mosquitto/config/tls/server.crt
keyfile  /mosquitto/config/tls/server.key
require_certificate true
use_identity_as_username true
set_tcp_nodelay true
acl_file /mosquitto/config/tls/acl
```

The access rules follow from how topics are named. A service exported by an RSA
node has two trees, one for calls and one for answers
(`ddsr/rpc/req/<provider>/<contract>/<operation>` and
`ddsr/rpc/res/<provider>/<contract>/<consumer>/…`, contract in lower case):

```
# the provider weather reads calls for what it offers, and answers
user weather
topic read  ddsr/rpc/req/weather/#
topic write ddsr/rpc/res/weather/#

# every node may call, and reads only the answers under its own name
pattern write ddsr/rpc/req/+/+/+
pattern write ddsr/rpc/req/+/+/+/session/#
pattern read  ddsr/rpc/res/+/+/%u/#
```

`<provider>` is the `ddsr.provider.name` of the service. Name it like the
certificate, then one name appears everywhere.

- A contract served from its document names its topics itself. The exact ones are in the
  announcement of the service (`channel` and `replyChannel` of the flavor). Its flavor
  should name a `replyChannel`: without one the answers go to channels no rule can be
  written for.
- **Broadcasts** are published by the provider on the topic of the operation and read
  there by everybody: the provider needs `write`, the listeners `read` on it.
- Mosquitto denies whatever no rule allows. If the registry's **events** travel over the
  same broker, add them (`ddsr/events`): the broker writes, everybody reads. Nobody else may write there, or could invent services.
- The announced address must not contain a user or a password. A user name and
  password of the node are sent only to brokers it names itself
  (`credentials.brokers`).
- A Mosquitto drops what exceeds its queue. `max_queued_messages` should be above
  the 512 values streams of one connection may have on the way.

## Several tenants

One broker serves one domain, with one issuer. Two tenants are two brokers.
`DDSR_DOMAIN` writes the name on registrations; what separates them is that each
broker trusts only its own issuer or audience.

## Passwords and keys

- Every secret of a configuration begins with a dot: `.password`, `.key`,
  `.client.secret`, `.tls.keystore.password`, `.tls.truststore.password`.
- Take them from the environment (`$[env:NAME]`), or from mounted files with
  `$[secret:name]` if the launch names the directory they are in
  (`org.apache.felix.configadmin.plugin.interpolation.secretsdir`). Do not write them
  into the document.
- After a change of the issuer, stop the broker and delete
  `broker-state-owners.properties`: its registrations belong to names of the old one.

## Before going live

- [ ] `DDSR_AUTH_MODE` is `bearer` or `mtls`, and a lookup without a proof is refused.
- [ ] Every contract that is not meant for everybody has roles, and a call without
      a token is refused at the node itself, not only at the gateway.
- [ ] No provider uses the audience of the broker.
- [ ] Every node has an account of its own. Nobody holds `service-admin` that does not
      need it.
- [ ] A caller without the role gets `403`, one with the token of another receiver
      `401`.
- [ ] A node that imports nothing has `import.policy` set to `manual`. One that imports
      names the interfaces in `import.interfaces`, and its log has no warning about it
      ([why](USE_CASES.md#bind-a-remote-service)).
- [ ] The port of every node is reachable only where it should be (`ss -ltnp`).
- [ ] A client that is neither provider nor caller reads nothing on the messaging
      broker.
- [ ] Somebody is told before certificates expire.
