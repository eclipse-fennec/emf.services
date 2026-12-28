# Authentication for Jakarta REST

What a Jakarta REST application makes of a verified caller, as whiteboard
extensions. The design is in [docs/SECURITY.md](../docs/SECURITY.md) §7a.

| Piece | What |
| --- | --- |
| `SecurityNames` | the property and filter names. An application states its mode twice — `fennec.auth=<mode>` and `osgi.jakartars.extension.select=(osgi.jakartars.name=fennec-auth-<mode>)` — so that a bearer application on a node without a verifier, or without this bundle, is not deployed rather than deployed unguarded. |
| `BearerAuthFilter` | mode `bearer`: no token or a rejected one is `401` with `WWW-Authenticate: Bearer`; `503` with `Retry-After` while the issuer's keys are missing. Runs before matching. |
| `OptionalBearerAuthFilter` | mode `bearer-optional`: a token that is there must verify, but a request without one goes on with no principal. For applications whose every route is answered by the generic dispatcher, which holds each operation to its requirement. |
| `NoAuthFilter` | mode `none`: asks for nothing and clears `CallPrincipal`. "No authentication" is a stated mode, not the absence of a property. |
| `RolesAllowedFeature` | holds resource methods to `@RolesAllowed`, `@PermitAll` and `@DenyAll` on every application that verifies its callers. |
| `VerifiedCaller` | hands a verified principal on: as the request property `fennec.principal`, as the `SecurityContext`, and on the thread in `CallPrincipal`. The filter of mode `mtls` (`…security.mtls`) uses it too. |

Tokens are verified by
[`…services.security.jwt`](../org.eclipse.fennec.services.security.jwt/README.md);
the two bearer filters exist only while its `JwtVerifier` does.
