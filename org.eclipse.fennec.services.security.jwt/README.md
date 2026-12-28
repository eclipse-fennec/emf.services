# Bearer token verification

A bearer token in, a verified principal out. This bundle is the
verifier half of the design in [docs/SECURITY.md](../docs/SECURITY.md):
it establishes the **who** from a credential, so that the broker and a
serving node can hold the **what** of a contract against it.

## Destined for emf.util

Nothing here is specific to the service registry: a JWT verifier
configured by issuer, audiences and JWKS. It lives in this
repository until the second user exists, then it moves to
[emf.util](https://github.com/eclipse-fennec/emf.util) as
`org.eclipse.fennec.util.security.jwt` (or whatever name that
repository settles on), and this bundle becomes a dependency. Two
things will have to move with it, or be cut at the seam:

- the principal it produces is `VerifiedPrincipal`, a plain value;
  the registry's model `Principal` is made from it by `model()`, which
  is the only place the model is touched;
- `CallPrincipal` (the thread-local twin of `CallOrigin`) stays in the
  registry's api bundle, because it carries the model's `Principal`.
  The filters in `…security.rest` set it.

Until then: keep the dependency on `…services.model` to `model()` and
`CallPrincipal`, and nothing else.

## What it does

| Piece | What |
| --- | --- |
| `JwtVerifier` | `verify(compactJwt)` → `VerifiedPrincipal`, or `TokenRejectedException` with the reason. The one seam a different proof (mutual TLS, later) implements too. |
| `NimbusJwtVerifier` | the implementation on Nimbus JOSE+JWT: RS256 pinned (`none` and HMAC fail by construction), JWKS fetched and cached from the configured URI, `iss` exact, `aud` one of the configured, `exp`/`nbf` with a clock skew, `iat` required, `typ` absent, `JWT` or `at+jwt` (RFC 9068), an unknown critical header refused, scopes read from a configurable claim. A DS component with `ConfigurationPolicy.REQUIRE` that registers the `JwtVerifier` service itself, and only when an `issuer` is configured: without a configuration, or with an empty issuer, there is no verifier, and without a verifier the filters of `…security.rest` are not registered — fail closed. The empty issuer is what lets a deployment carry the configuration unconditionally, filled from the environment. An issuer without `jwks.uri` or audiences is refused at activation. |
| `JwtTokenVerifier`, `TokenCallerIdentity` | the same verifier behind the registry's own seams: `TokenVerifier` for calls over MQTT and AMQP, and who this node is when it calls a service in its own framework. |

What a Jakarta REST application makes of a verifier — the filters, the
modes and `@RolesAllowed` — is in
[`…services.security.rest`](../org.eclipse.fennec.services.security.rest/README.md).
A node that serves over messaging only runs this bundle without it.

The configuration of the verifier is the shape of a `BearerTokenScheme`
in the model — issuer, audiences, JWKS URI, scope claim — so that what
a flavor announces and what the node verifies cannot drift apart:

```json
"org.eclipse.fennec.services.security.jwt": {
  "issuer": "http://localhost:9080/auth/realms/dim",
  "jwks.uri": "http://keycloak:8080/auth/realms/dim/protocol/openid-connect/certs",
  "audiences": ["ddsr-broker"],
  "scope.claim": "scope"
}
```

`scope.claim` is a dot path. `scope` is the OAuth default (one string,
space-separated); `realm_access.roles` is where Keycloak puts realm
roles (a list). Both forms are read.

## What it is not

- Not a role filter. Which scopes an operation needs is the contract's
  business (`SecurityRequirement`) and enforced where the contract is
  served; this bundle only says who is calling and what scopes they
  carry.
- Not a token client. Obtaining a token is the calling node's business
  (the SDKs' token supplier, SECURITY.md §4).
- Not a gateway. It verifies on the node, whether or not something in
  front of it already did.
