# Fingerprint Specification — sd1 and im1

Content-based fingerprints make service contracts and implementations
comparable across languages, processes and time with a single string
comparison. Two frozen schemes exist:

| Scheme | Over | Answers | Value |
|---|---|---|---|
| **sd1** | `ServiceInterface` (the contract) | "do we speak the same contract?" | `sd1:<sha256-hex>` |
| **im1** | `ServiceImplementation` | "does the broker still hold my registration, unchanged?" | `im1:<sha256-hex>` |

Both schemes are **frozen with their tag**: any change to the canonical
form that would move an already computable value is a new tag (`sd2`,
`im2`), never a silent edit. New model state may be added to the grammar
only when every fingerprint that could be computed before stays
bit-identical — see [Typed slots and multiplicity](#typed-slots-and-multiplicity--and-why-the-tag-is-still-sd1). The reference
implementations live in
`org.eclipse.fennec.services.api` (Java,
`ServiceDescriptionFingerprint` / `ServiceImplementationFingerprint`)
and `ddsr-ts-client/packages/ddsr-client/src/fingerprint/` (TypeScript).
Cross-language golden fixtures under `itest/fixtures/fingerprint/` pin
both implementations to byte-identical canonical text and hashes —
divergence between the languages is a bug in one of them, never a
"dialect".

## Shared canonical rules

- Line-oriented traversal, 2/4-space indentation, lines joined with
  `\n`, **no trailing newline**; hash = SHA-256 over UTF-8.
- Escaping in every text field: `\` `|` LF CR are escaped; list
  elements additionally escape `,`.
- Lists render as `<count>:<e1,e2,…>`.
- `null` and the empty string both render empty.
- Enum and boolean attributes render their **model default explicitly**
  — EMF omits defaults on the wire, the canonical form does not
  (`FlavorKind → REST`, `HttpMethod → GET`, `MessagingFlavor.defaultQos →
  AT_LEAST_ONCE`, `MessagingOperationFlavor.qos → AT_MOST_ONCE`).
- Numeric property values: integers as exact decimal text;
  double/float as IEEE-754 bit patterns (`bits:<hex>`) so `0.1` is the
  same on every platform.
- **Doc text never moves a hash**: `description` fields are excluded
  everywhere; im1 additionally excludes `componentDescription`
  (deployment detail, not endpoint identity).
- **Tags never move a hash**: `ServiceInterface.tags` and
  `ServiceImplementation.tags` are requests to the tag overlay (#272),
  not part of what a contract or an implementation is — tagging
  something does not readdress it.

## sd1 — contract fingerprint

```
I|<name>|version=<version>|status=<literal>
  sec|authenticated=<bool>|scopes=<list>   only where the interface declares a requirement
  M|<nsURI>|fingerprint=<fp1>        pinned payload models, sorted by nsURI, only where any
  X|<name>|type=|version=            exceptions, sorted by name
    pr|<tag>|<name>|value=<value>      exception properties, sorted
  O|<name>|returnType=<type>[|returnEType=][|returnLower=|returnUpper=][|returnOptional=true][|returnDelivery=STREAM|BROADCAST[|returnOverflow=]]
    sec|authenticated=<bool>|scopes=<list>   only where the operation declares one
    p|<name>|type=|index=|optional=|defaultValue=[|eType=][|lower=|upper=][|delivery=STREAM]
    x|<exceptionName>                  op exceptions, sorted by name
    pr|<tag>|<name>|value=<value>      operation properties, sorted, only where any (#380)
```

The bracketed fields are the **extension fields** of issue #41; they are
appended in that order and only where they apply — see below.

**Operation properties (#380)** are metadata that Fennec Services does
not interpret and never enforces, e.g. `matter.privilege=OPERATE` for a
gateway that derives its permission list from the contract. They are
still contract: a gateway reads them, so another value is another
contract. They come last in the operation block, so an operation
without any hashes as before. What a caller must present to Fennec
Services is `sec`, not a property.

Property tags: `S` string, `i` int, `l` long, `d` double, `f` float,
`s` short, `b` bool, `SL` string list; an unknown subclass renders `?`
plus its eClass name (conservative: visible, the hash moves). A list and
a model render what is in them:

- `VL` list of values: `value=<count>:<e1,e2,…>|type=<type>`, then
  `|eType=<nsURI>#//<Name>` where the list names a data type, and
  `|nullAt=<count>:<positions>` where a position is `null`.
- `O` model object and `OL` list of them: the class (`<nsURI>#//<Name>`)
  of each, **not its content**. Two properties whose objects differ only
  in their features have the same fingerprint; put a value that has to
  count into a property of its own.

In every list the comma stands between two elements once there is text
before it: `["","a"]` is `2:a`. The number `-0.0` renders as `0.0`,
because EMF does not write it into a document. The golden fixture is
`property-values.{xmi,canonical.txt,sd1}`.

Operation **order is contract** (it renders in declared order);
exceptions are sorted by name (a set, not a sequence).

### Pinned payload models (#256)

A contract may list the payload models its slots are typed with
(`ServiceInterface.models`, each a `ModelReference` of nsURI and the
package's `fp1:` fingerprint — the value fennec EMF generates into every
`EPackageConfigurator` and the Model Atlas reports). Each renders as an
`M` line, sorted by nsURI because the list is a set. A different version
of a payload model is a different exchange, and pinned this way it moves
the sd1, which an `eType` href alone cannot: the href names the nsURI,
not the version behind it. A contract that pins nothing renders no
line and hashes as it did before.

A payload model is pinned **by its root package**, which carries its
sub-packages. A class of a nested package — an OpenAPI schema described
inline, which the OpenAPI codec puts into a sub-package `inline`
(nsURI `<root>/inline`) — is pinned with its root, and both languages
address it from the root, as EMF does: `<root nsURI>#//inline/<Name>`.
The broker's gate maps such an `eType` to its root, resolved or proxy.
A map (`additionalProperties`) is a class whose catch-all feature holds
the entries — of an entry class in the same package tree, pinned with
the root, or of Ecore's `EStringToStringMapEntry`, which needs no pin.

### Typed slots and multiplicity — and why the tag is still sd1

Since #41 a `Parameter` can name its metamodel type (`eType`, an EClass
or an Ecore EDataType) and its multiplicity (`lowerBound`/`upperBound`),
and an operation's return is a `Parameter` of its own
(`ServiceOperation.returnValue`) instead of a bare string. The canonical
form renders the new state **only where it says something the old model
could not express**, so no fingerprint that could be computed before
moves — which is the reason the tag did not have to become `sd2`:

- `returnType=` is the return slot's `type`, exactly where the old
  `ServiceOperation.returnType` string stood. No return slot renders the
  same empty field as a void operation did.
- `eType=` / `returnEType=` render `<nsURI>#//<Name>`, read from the
  **proxy URI** where the metamodel is not on the classpath — the normal
  case for a broker holding a foreign provider's contract. Resolving is
  never required, and a resolved classifier renders identically, by the
  nsURI of its root package and not by where it was loaded from. Absent
  where no `eType` is set.
- `lower=`/`upper=` render **as a pair and only for a multi-valued slot**
  (`upperBound ≠ 1`). For a single value the multiplicity is already
  fully stated by `optional`, and `lowerBound` would be a second, weaker
  copy of it: a factory-built `Parameter` answers the model default `1`,
  one parsed from a document written before the bounds existed answers
  nothing, and an optional parameter written consistently says `0`. All
  three mean the same thing, so none of them may move the hash — in
  either language.
- `returnOptional=true` renders only for a nullable result; the old model
  had no return-side optionality, so `false` stays silent.
- `delivery=STREAM` / `returnDelivery=STREAM` render only for a slot
  whose values arrive as a stream (`Parameter.delivery`). A stream is
  another exchange than a list of the same type — any number of values
  over time instead of all of them at once — so it is another contract.
  `VALUE` is the default and stays silent. **`PROMISE` stays silent as
  well, on purpose:** it says when one value comes and not what it is,
  so a contract that promises its answer and one that returns it have
  the same fingerprint, and a consumer may read either synchronously.
- `returnDelivery=BROADCAST|returnOverflow=<policy>` renders for a return
  value that every receiver shares (#252). A broadcast is another
  exchange than a stream — subscribed to, at the source's pace, with no
  backpressure — so it is another contract. Its overflow policy
  (`FAIL`, `DISCARD_OLDEST`, `BLOCK`) always renders with it, the default
  `FAIL` included: what a receiver may lose is part of what it is
  promised, and a contract that changes it is another contract. Only a
  broadcast renders the policy; on every other slot it stays at its
  default and silent.
- The return slot's **name never renders**. `NamedElement` forces one on
  it (`result` by convention in both SDKs), but unlike a parameter name
  it has no wire role — it is not an argument-map key — and emitting it
  would move the fingerprint of every contract migrated from the old
  string.

This is the one documented way to extend a frozen scheme: the grammar
grew, no computable value changed. An extension that cannot meet that
bar is an `sd2`.

### The security requirement — contract, by the same rule

Who may call an operation is part of what the contract promises (see
[Security](SECURITY.md) §2): two contracts that differ only in their
`SecurityRequirement` are not the same contract, and a consumer holding
the open one would call the secured one wrongly. The `sec` line renders
the interface-level requirement after the `I` line and an operation's
own after its `O` line — **only where one is declared**, so every
contract written before the feature existed hashes as it always did.
Scopes are a set (all of them are required), so they sort; the
`authenticated` boolean renders explicitly. The cross-language golden is
`secure-payment.{xmi,canonical.txt,sd1}`.

## im1 — implementation fingerprint

im1 **composes** over the sd1 values of the referenced interfaces (the
Merkle principle) instead of re-traversing them:

```
IM|<implementationId>|name=<name>|version=<version>
  c|<sd1-value>                        contracts, DECLARED order
  F|<eClass>|<name>|kind=<literal>…    flavors, DECLARED order
    sch|<eClass>|<name>|kind=<literal>…  security schemes, sorted by name, only where declared
    o|<eClass>|<name>|operation=|consumes=<list>|produces=<list>…
      pb|<parameter>|binding=<literal>|wireName=   parameter bindings, sorted by parameter
      xb|<exception>|status=<int>                  exception bindings, sorted by exception
  pr|<tag>|<name>|value=<value>        properties, sorted (sd1 rules)
```

The two binding lines render **only where the flavor declares any**, so an
implementation that binds nothing hashes exactly as it did before they
existed — the same extension rule as in sd1: the grammar may grow, no
computable value may change.

A scheme line is the HOW of security on this endpoint (see
[Security](SECURITY.md) §2): an implementation that starts to demand a
token is a different endpoint. Schemes are alternatives, a set, so they
sort by name; `BearerTokenScheme` adds
`|issuer=|audiences=<sorted list>|jwksUri=|scopeClaim=`,
`MutualTlsScheme` adds `|trustedIssuers=<sorted list>`, `ApiKeyScheme`
adds `|in=<literal>|parameterName=` (#299; `in` renders its default
`HEADER` explicitly), and `ConnectionScheme` adds nothing; an unknown subclass renders only its
eClass name. The `kind` renders its model default (`BEARER_TOKEN`)
explicitly. The golden is `secure-payment-impl.{xmi,canonical.txt,im1}`.

Flavor-specific fields: `RestFlavor` adds
`|host=|basePath=|contentTypes=<list>`, `MessagingFlavor` adds
`|brokers=<list>|channel=|replyChannel=|exchange=|defaultQos=`;
operation flavors add their REST (`|method=|path=|returnCodes=`) or
messaging (`|channel=|replyChannel=|qos=`)
fields. Unknown subclasses render only their eClass name.

## Outside both schemes — by design

Both canonical forms enumerate their features explicitly, so a model
extension does not move a hash unless the renderer is changed. The
following features (added with the update-policy / capability uptake)
are deliberately **not** rendered and are pinned as such by
`ServiceDescriptionFingerprintTest`, `ServiceImplementationFingerprintTest`
and `ContractAddressingTest`:

| Feature | Why it stays out |
|---|---|
| `ServiceInterface.updatePolicy`, `replacedBy`, `deprecationReason` | lifecycle metadata of a catalog entry, not the contract; a policy change must not move the address of every implementation |
| `ServiceImplementation.updatePolicy`, `replaces`, `cutoverGraceMillis` | input to the broker's update state machine, not "what is registered" |
| `ServiceImplementation.capabilities`, `ServiceFlavor.capabilities` | feed the lookup resolver; the registration itself is unchanged |
| `ServiceEvent.reasonCode` | events are not fingerprinted |

A provider that starts again and finds its im1 at the broker does not
publish again. A change to one of the features above, or to its tags,
therefore does not reach the broker that way: withdraw the
implementation and publish it anew.

`RestOperationFlavor.parameterBindings` used to stand in this table: a
binding nobody read was decoration, and im1 was frozen with its tag.
Since the SDKs place every argument where the binding says (#74), two
implementations differing only in bindings are **not** the same endpoint
— a consumer holding the older binding calls it wrongly — so the
fingerprint would have been wrong about the one thing it exists to
answer. `exceptionBindings` joins it for the same reason. The tag stayed
`im1` because no value that could be computed before has moved.

## Where fingerprints appear

- The broker decorates every `ServiceReference` with the catalog
  contract's sd1 (`ddsr.fingerprint`, or `ddsr.fingerprint.<name>` for
  multi-interface implementations) and the implementation's im1
  (`ddsr.impl.fingerprint`) — computed AFTER the publish path rewired
  the implementation onto the live catalog entries, so both values are
  catalog truth.
- Lookups filter by contract:
  `GET /references?interface=Payment&fingerprint=sd1:…` returns only
  implementations of exactly that contract.
- The catalog key is `(name, sd1)`: same-named contracts with different
  content **coexist** as separate entries. Addressing uses a
  *lifecycle-normalized* sd1 (status, deprecationReason and replacedBy
  neutralized) so deprecating an entry does not move its address.

## The three-valued reconnect check

A provider that restarts asks: *does the broker still hold my
registration, unchanged?* The answer is a fingerprint comparison
against the reference decoration:

| Comparison | Meaning | Action |
|---|---|---|
| im1 equal | everything unchanged | reuse the registration — publish is skipped, consumers see no churn |
| im1 differs, all sd1 equal | endpoint/property drift | **modify in place** (`PUT /implementations`, #55) — the broker keeps the reference id and the leases, refreshes the decoration and emits `MODIFIED`; falls back to publish if the broker refuses |
| an sd1 differs | **contract** drift | re-publish with a warning — a policy question, not just an update |

An exact im1 match under the same provider name IS the provider's own
registration: im1 covers the implementationId, the endpoints and the
contract tokens. Both SDKs implement this check inside `publish()`.

## What fingerprints do NOT provide

Identity, not compatibility: hashes are order-free — a
backwards-compatible addition changes sd1 exactly as much as a breaking
change. "Consumer of 1.4 may bind a 1.5 provider" needs declared
versions/ranges or explicit compatibility assertions; the fingerprint
then *verifies* what the version label *claims*. Conservatively
false-different, never false-equal.
