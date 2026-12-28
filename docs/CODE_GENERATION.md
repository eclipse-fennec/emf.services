# Code generation

Two generators run in this workspace, in opposite directions, and a
third path deliberately generates nothing at all.

- **Ecore to model code** — the `services.ecore` metamodel becomes the
  Java and TypeScript classes everything else is written against.
- **Model to text** — a contract becomes a Java interface, and a REST
  flavor becomes a JAX-RS resource.
- **Java to model** — an existing Java interface becomes a contract, by
  reflection, with no file written.

## Ecore to model code

The metamodel is `org.eclipse.fennec.services.model/model/services.ecore`,
and it is the canonical one. The TypeScript track keeps a copy whose
*content* is synced from it.

Generation is driven by bnd, not by an IDE:

```
-generate:\
	model/services.genmodel;\
		generate=fennecEMF;\
		genmodel=model/services.genmodel;\
		output=src-gen
```

```bash
./gradlew :org.eclipse.fennec.services.model:generate   # just the codegen
./gradlew build                                         # runs it as part of the build
```

On the TypeScript side:

```bash
cd ddsr-ts-client && pnpm --filter @ddsr/model generate
```

Two rules that are easy to get wrong:

- **`src-gen` is generated.** Never edit it. Anything you write there
  disappears on the next build.
- **The genmodel is not reconciled automatically.** Change the
  `.ecore` and the `.genmodel` does *not* follow on its own. It has to
  be maintained by hand in the same change, or generation will quietly
  produce the old shape.

**A second model: tags.** `org.eclipse.fennec.tags.model/model/tags.ecore`
(nsURI `http://eclipse.org/fennec/tags/1.0`, Java package
`org.eclipse.fennec.tags`) is the tag overlay of #272 — `Tag` with its
tree, assignments, rules and requested tags. It is generated the same
way (`./gradlew :org.eclipse.fennec.tags.model:generate`) and knows no
type of the services model: a target is a kind and a key, so the same
model could tag models in the Model Atlas. A tag's `path` is derived
in OCL (`if parent = null then id else parent.path + '/' + id endif`),
so it needs the Fennec OCL engine at runtime, as the broker launch has;
being derived, it never travels — a reader without an engine joins the
ids itself. Its TypeScript twin is `@ddsr/tags-model`, generated with
`pnpm --filter @ddsr/tags-model generate` from a copy kept byte-identical
by a test; `tagPath` there joins the ids the derived path is made of.

**A third model: conditions.** `org.eclipse.fennec.conditions.model/model/conditions.ecore`
(nsURI `http://eclipse.org/fennec/conditions/1.0`, #388) with its
TypeScript twin `@ddsr/conditions-model`, generated and kept in step the
same way.

In TypeScript, an optional parameter is written `name?: T` only where
every parameter after it is optional too; before a required one it is
`name: T | undefined`, and the caller passes `undefined` to leave it out
(#280 — the `Tags` contract has such operations).

Generation runs only when the genmodel is newer than the generated
code: after an Ecore-only change, touch the genmodel (or run the task
with `--rerun-tasks`) and check that `src-gen` actually changed.

**Who changes the model.** The `.ecore` belongs to the model owner. A
change to it is a decision about the wire, about fingerprints and about
both languages at once, which is why it is not a routine edit.

## Model to text

The templates live in `org.eclipse.fennec.services.m2t/templates/`,
written in Acceleo, and they are the deliverable. The generated
sources checked in beside them exist to prove the templates compile.

| Template | Produces |
| --- | --- |
| `service-interface.mtl` | one Java interface per contract, plus `package-info` |
| `rest-resource.mtl` | one JAX-RS resource class per REST flavor and contract, delegating to that interface, each method annotated with who may call it |
| `service-publisher.mtl` | one component per implementation that has it announced while its endpoint is there |
| `java-types.mtl` | shared: type mapping, imports, file header |

What a slot becomes in Java is decided in this order: its `eType`
where it has one (an `EClass` or an enum by name, imported through the
binding's `packageMappings`; any other data type by its instance class,
imported), otherwise
its language-neutral `type` — first as the binding's `typeMappings` say
(`instant` as `java.time.Instant`, imported), then by the standard set
(`string`, `int`, `long`, `double`, …). A name neither knows is written
as it stands. A mapping says how the slot is written, not how its value
travels: the wire carries what the properties of an invocation can
carry.

How the value arrives is the contract's to say (`Parameter.delivery`)
and the binding's to name:

| `delivery` | Java | TypeScript |
| --- | --- | --- |
| `VALUE` (default) | the type itself, `List<T>` when multi-valued | `Promise<T>` — every call is one |
| `PROMISE` (return value only) | `CompletionStage<T>` | `Promise<T>`, as for a value |
| `STREAM` (return value or argument) | `Flow.Publisher<T>` | `AsyncIterable<T>` |
| `BROADCAST` (return value of an operation without arguments) | `@Broadcast(overflow = "…") Flow.Publisher<T>` | `AsyncIterable<T>` |

The Java types are the JDK's and need no dependency. A binding that
wants others names them with the mechanism it has — a `typeMapping`
for the neutral names `promise` and `stream`:

```xml
<typeMappings neutralType="stream"  target="org.osgi.util.pushstream.PushStream"/>
<typeMappings neutralType="promise" target="org.osgi.util.promise.Promise"/>
```

A generated resource answers a list as the generic distribution does:
model objects as one document with a root for each, other values as a
`ServiceInvocationResult`. A launch needs
`org.eclipse.fennec.services.xmi.codec.jakartars.whiteboard` for that.
A failure the contract does not declare is a 500 with a number; the reason
is in the provider's log under that number.

Generated code states the signature; what carries it is the transport.
A stream that comes back travels over every transport, in both
languages — over REST as Server-Sent Events, over messaging in a
session; a broadcast is published once for every receiver. A stream as
an argument is refused with a message naming the slot
(see [Remote Service Admin](RSA.md#streams)). The `@Broadcast`
annotation (`org.eclipse.fennec.services.derive`) carries the overflow
policy, so that a contract derived back from the generated interface is
the same contract; the TypeScript generator writes the policy into the
contract it builds.

Generation is again a bnd instruction, with the generator `fennecM2T`.
One caveat worth knowing before you add a second one: the fileset in
front of the attributes is the *key* of the instruction, so two
generations written with identical filesets collide and the later one
silently replaces the earlier. They also need separate `output`
directories, because bnd empties an output before a run.

The generator reads MOFM2T and OCL to the letter, and a template has
to as well. Nothing is coerced: `concat` takes a String, so a number
is written with `toString()`. `substitute` replaces the first
occurrence, `substituteAll` every one. `or` does not skip an invalid
operand, so test for an absent value in an `if` of its own before
touching it. A template that breaks one of these rules fails the build
with the template, the line and the file it was writing. bnd empties the
outputs of all generations first and stops at the first that fails, so
the files of the later ones are missing as well until it is repaired.

`GeneratedCodeTest` in `org.eclipse.fennec.services.m2t` runs all three
templates on some twenty small contracts, each with one thing Java may
stumble over — a pattern with a backslash, a keyword as a name, a list of
enums, two flavors — and compiles the result. A new construct in a
template belongs there.

### What a template refuses

Some contracts have no correct Java from these templates. The build fails
then and names the operation, instead of a file that does not compile:

- an operation or a contract whose name is no Java name (`import`) — a
  call finds an operation by its name, so it cannot be renamed. A
  *parameter* that is a keyword is called `class_`;
- a data type without an `instanceClassName`;
- in a REST resource: an answer that is a stream, a broadcast or a promise
  (the generic distribution serves those), a stream as an argument, a model
  bound outside the body, and a data type of a metamodel other than Ecore —
  only its own factory knows its text form.

### What tells the generator about your language

A **`LanguageBinding`** in a model document. It references the
contracts to generate (never contains them), names the target package,
carries the file header line by line, and maps types. `JavaBinding`
adds whether the result is a provider or a consumer API.

A binding is build-time configuration. It never travels on the wire and
it is not part of a fingerprint.

`TypeScriptBinding` adds nothing to `LanguageBinding` and needs nothing:
the TypeScript generator below reads the same four features the Java
templates do. `PythonBinding` is a discriminator with no generator yet.

### Contract stubs in TypeScript

Generated on the TypeScript side, by `@ddsr/codegen` — not by an `.mtl`
in the pnpm workspace (#151). It reads its contracts from one of three
places:

```bash
ddsr-codegen --binding model/example-ts.xmi --out <dir>   # a TypeScriptBinding
ddsr-codegen --catalog catalog.xmi --out <dir>            # a saved catalog
ddsr-codegen --broker http://localhost:8887/ddsr/rest --out <dir>
```

Per contract it writes the interface to call (with the sd1 fingerprint
and a `get<Name>()` that looks it up by that fingerprint), the provider
side (an implementation interface and a `build<Name>Interface()` that
reproduces the contract to the same fingerprint), and with `--tsm` a
module that injects it. From a binding it also takes:

| Binding feature | Becomes |
| --- | --- |
| `targetPackage` | the npm name of the generated package |
| `fileHeader` | a block comment on every file |
| `packageMappings` | imports for eTypes of a mapped metamodel: `Person` from `@ddsr/example-model`, not `unknown` |
| `typeMappings` | what a language-neutral type name is here, asked before the standard set: `instant` as `Date`, or `money.Money` as `@acme/money#Money` — the module in front of the name where it has to be imported |
| `typeMappings` with `generated` | a class per declared error; the generated proxy throws it, so a caller catches it by `instanceof` |

The text of a catalog stays text: a description cannot leave its
comment, and an operation whose name is no TypeScript identifier is a
quoted member (`'get-state'()`), so it is still called by its name. Two
versions of one contract would be the same file; the generator then
stops, and a binding names the one that is meant.

The same slot must mean the same type in both languages, and the
mapping now lives twice — `java-types.mtl` and `@ddsr/codegen`. So
`packages/ddsr-example-stubs/binding/example-ts.xmi` renders the same
contracts as `example-java.xmi`, and `type-pins.tsv` lists every slot
with its Java and its TypeScript type. The table lives in one neutral
place, `org.eclipse.fennec.services.m2t/model/`, beside the Java
binding, and both tracks read it: `TypePinsTest` holds the generated
Java to its column, `type-pins.test.ts` the generated TypeScript to its
own. The example contract `Clock` is in the table for the binding's
`typeMappings`: its `instant` is `Instant` in one column and `Date` in
the other. A change to a mapping on one side fails a test until the table —
and with it the other side — agrees. Gradle knows the table as an input
of the m2t tests, so a change to the table alone re-runs them.

### When you need generated code at all

Less often than it looks, and that is worth knowing before you generate
anything:

| You have | You need |
| --- | --- |
| a contract and an implementation, and no wish to write transport code | a factory configuration of the generic REST or MQTT distribution — it serves *and* announces from the document, with no code at all |
| a hand-written implementation you want served generically | the same configuration, with `service.filter` pointing at your service |
| an endpoint you write yourself | the JAX-RS resource template, and your own implementation behind it |
| a lifecycle of your own — publish once your endpoint serves, a version you supersede, your own configuration | the publisher template |
| to call a contract from Java | the interface template plus `ServiceProxyFactory.newProxy(Contract.class, locator)` — no stub is generated, and none is needed |

The wire of a generated resource is that of the generic distribution, so a
caller cannot tell the two apart: an argument no binding names is a query
parameter, unless it is the only model and nothing else claims the body;
several arguments in the body, or one that takes several models, are one
`ServiceInvocation` document; several models are answered as one document
with what they refer to, several values as a `ServiceInvocationResult`.
The class therefore needs `org.eclipse.fennec.services.api` and
`org.eclipse.fennec.services.xmi.codec` on its build path. It is called
`<Contract>RestResource`; where a provider serves one contract in several
REST flavors, implementation and flavor stand in between, and each flavor
has its own class.

A generated resource is served by the Jakarta REST whiteboard itself,
so it reads and writes model objects through the XMI providers
registered as whiteboard extensions: its launch carries
`org.eclipse.fennec.services.xmi.codec.jakartars.whiteboard` (#381).
Without that bundle the resource answers 415 or 500 for every model body.

### Who may call a generated resource

The resource template writes each operation's effective requirement —
its own, else the contract's — in the Jakarta annotations:
`@RolesAllowed({...})` for scopes, `@RolesAllowed("**")` for any
verified caller, `@PermitAll` for an open operation, nothing where the
contract says nothing. They are not decoration: `RolesAllowedFeature`
in `…security.rest` enforces them on every application of a bearer mode,
with the model's meaning — all the named scopes, not any one of them.
A resource whose contract says anything about callers also carries
`@JakartarsExtensionSelect` for a `fennec-auth-*` filter and for
`fennec-roles`, the extension that checks the roles, so the whiteboard
serves it only in an application that states an authentication mode and
only while somebody checks them (in mode `none` nobody has to); serve it in one, by its configuration's
`osgi.jakartars.application.select`. The details are in
[Security](SECURITY.md) §4.

### The publisher template

What it writes is the part that is easy to get subtly wrong: the moment.
The contract is announced once its endpoint is there and withdrawn when
the endpoint or the component goes, so that a consumer is not sent to an
address that answers 404 (FR-P3).

For a REST flavor the component reads that from the Jakarta REST
whiteboard, which lists what it serves. `endpoint.name` is the name to look
for (`osgi.jakartars.name` of a resource or an application); its default is
the name the generated resource has. For any other flavor nobody lists
endpoints: the endpoint registers an OSGi `Condition`, and
`endpoint.target` selects it.

The announcing itself is not generated. The component registers a
`ServedContract` and configures the `ContractAnnouncement` of the client
SDK for it, as the generic distributions do: the contract is named in the
catalog by its fingerprint, a broker that is away is asked again, and the
withdrawal is done when the condition goes. The launch needs Configuration
Admin for this.

What it does **not** write either is the contract. The component reads the
document that ships with its bundle — the same one a generic
distribution would serve from — so the contract is stated once and has
one fingerprint. Its configuration is deployment only: `model.bundle`
(required) and `model.entry`, `endpoint.name`, `public.url`, `broker.url`,
`update.policy` and `replaces.version`.

### What exists today, and what does not

Not built yet, part of the open issue #25:

- **TypeScript stubs** exist (see above). A declared error travels over
  REST and over MQTT in both directions: over REST under the status its
  flavor binds, as `RestDispatcher` does, over MQTT under its `code` in
  the answer's `Diagnostic` (see
  [Transports](TRANSPORTS.md#declared-errors)); the client recognises
  it either way and the generated stub throws the generated class.
- **No MQTT template.** There is no generated MQTT handler, and since
  the generic MQTT distribution arrived there is less reason for one:
  serving a contract over topics is a factory configuration.
- **The template tests assert on content, not on byte-pinned golden
  files** the way the fingerprint fixtures do. Deliberate: a golden file
  for a template churns on every whitespace change, and what protects
  here is that the generated output is checked in and compiles.

### In your own workspace

A bnd workspace that is not this one generates with the same templates
through the project library `enableFennecServicesM2T` (#303): it ships
the templates and the registry model they read (`services.ecore`) and
names them by macros — `${fennec.services.templates}` and
`${fennec.services.ecore}` — so nothing is copied and the templates are
the ones of the release the workspace uses. The generator is the
workspace library `fennecM2T`; the generated interface compiles against
`enableFennecServicesClient` (see [bnd libraries](BND_LIBRARIES.md)).

From a contract document to a compiled interface, a project needs the
contract (`model/my-api.xmi`), the Ecore of its payload
(`model/my.ecore`, generated to Java by `fennecEMF` as usual) and a
`JavaBinding` that names the packages (`model/my-java.xmi`, see the
binding above):

```properties
src=${^src},src-gen,src-gen-api

-library: enableEMF, enableFennecServicesClient, enableFennecServicesM2T

-generate: \
	model/my.ecore; \
		generate = fennecEMF; \
		ecore    = model/my.ecore; \
		output   = src-gen,\
	"model/my-api.xmi,model/my-java.xmi"; \
		output   = src-gen-api/; \
		generate = fennecM2T; \
		ecore    = "${fennec.services.ecore},model/my.ecore"; \
		model    = "model/my-java.xmi"; \
		template = "${fennec.services.templates}/service-interface.mtl"; \
		modules  = "${fennec.services.templates}/java-types.mtl"
```

Two things to know. The fileset in front of the attributes is the key
bnd decides "up to date" by, and it must be relative to the project —
the library's files are absolute paths in the workspace cache, so they
stay out of it, and a new library version does not by itself regenerate
(delete the output, or touch the binding). And each generation needs an
output directory of its own: bnd empties it before it runs.

The first user is the example consumer of the OpenAPI bridge
(eclipse-fennec/emf.services.bridges), which generates the interface of
a bridged Swagger Petstore this way and calls it through Remote Service
Admin.

### Why the demo provider does not use the generated resource

It did, briefly, and was moved back. Its endpoint is now served by the
generic REST distribution straight from the model document, with no
generated transport code at all.

That is not a retreat from generation, it is the same idea taken
further. If the model fully describes where every value travels — and
since parameter bindings became authoritative, it does — then a
dispatcher can read the model at runtime and needs no generated class.
Generation is for when you want a typed Java interface to implement or
to call. Serving does not require it.

The contract interface is still generated. Only the endpoint is not.

## Java to model

`org.eclipse.fennec.services.derive` goes the other way: hand it a Java
interface and a version, and it builds a `ServiceInterface` contract by
reflection.

```java
ServiceInterface contract = JavaContracts.contractOf(Greeter.class, "1.0.0");
```

This is what lets [Remote Service Admin](RSA.md) export an ordinary
OSGi service with no contract document anywhere.

**Determinism is the whole point.** The derived contract gets
fingerprinted, so the same interface must always produce the same
contract. `Class#getMethods()` has no defined order, so operations are
sorted by name and then by parameter types. Static methods are not
operations; `default` methods are.

One thing to know: parameter names are only in the class file when it
was compiled with `-parameters`. Without it you get `arg0`, `arg1`,
which is stable but not meaningful — and a build that flips that flag
changes the contract, and therefore its fingerprint.

## Read next

- [Fingerprints](FINGERPRINTS.md) — why determinism matters here
- [Transports](TRANSPORTS.md) — the generic distribution that needs no generated code
- [Remote Service Admin](RSA.md) — derivation in use
