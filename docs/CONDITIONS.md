# Conditions

A condition says which services must be there, and which must not, before
something may start: an app, a container, a component. It is defined as
data, evaluated by a service beside the broker whenever a service comes,
changes or goes, and tells whoever listens when it becomes satisfied and
when it stops being so (#388).

There are two kinds. An administrator's condition is kept at the broker
and is there for everybody. A node's own condition belongs to its session
and goes with it. In Java either becomes an OSGi `Condition` through a
configuration, in TypeScript a callback ([below](#in-java)).

This page says how conditions work. What they are used for, with everything to
configure, is in [Conditions: use cases](CONDITIONS_USE_CASES.md).

## A definition

```xml
<conditions:ConditionDefinition xmi:version="2.0"
    xmlns:xmi="http://www.omg.org/XMI"
    xmlns:conditions="http://eclipse.org/fennec/conditions/1.0"
    id="shop" holdSeconds="10">
  <matchAll contract="Payment"/>
  <matchAll contract="InstallmentPlan" filter="(payment.scheme=card)" minimum="2"/>
  <matchNone contract="Maintenance"/>
  <expressions name="payment and store in one region"
      expression="self.implementations->exists(a | a.offers('Payment') and
        self.implementations->exists(b | b.offers('Store') and b.prop('region') = a.prop('region')))"/>
</conditions:ConditionDefinition>
```

It is satisfied while everything listed holds; with nothing listed it
always is.

| | |
| --- | --- |
| `matchAll` | each must find at least `minimum` (1) implementations of the contract whose properties match the LDAP filter |
| `matchNone` | none may |
| `expressions` | named OCL expressions, each must be `true` |
| `conditions` | the ids of other conditions, each must be satisfied ([below](#conditions-of-conditions)) |
| `reports` | what no service shows and somebody has to say, each must be reported as fulfilled ([below](#reports)) |
| `holdSeconds` | how long it stays satisfied after its entries stopped being fulfilled, so a short interruption tells nobody. Default 0. Becoming satisfied is never delayed |
| `properties` | names and text values for whoever waits. Kept with the definition and not evaluated |

A filter always judges one implementation, so "A and B" is two entries.
Beside an implementation's own properties a filter can use
`ddsr.provider.name` and `ddsr.implementation.name`.

### OCL

An expression is for what relates several services. `self` is the registry
(`RemoteServiceRegistry` with `catalog`, `providers`, `implementations`),
and an implementation has three operations beside its features:

| | |
| --- | --- |
| `offers('Payment')` | whether it serves the contract |
| `prop('region')` | the value of a property, or `null` |
| `fulfils('(region=eu)')` | whether an LDAP filter matches its properties |

A misspelled feature, operation or variable is refused when the condition
is registered. An expression has one second, a regular expression in it
included; one that takes longer, or fails, does not hold, and the state
says why. A pattern has at most 1,000 characters.

Expressions are evaluated again when a service comes, changes or goes. A
change to the catalog alone, a contract that is deprecated say, is not
such an event: an expression about `self.catalog` sees it with the next one.

### Conditions of conditions

What takes several steps to be ready is best said in parts, each a
condition of its own:

```xml
<conditions:ConditionDefinition id="portal-ready" ...>
  <conditions id="fennec.services.ready"/>
  <conditions id="login-ready"/>
  <conditions id="store-ready"/>
</conditions:ConditionDefinition>
```

`portal-ready` holds while each of them does, beside everything else it may
list. Every part keeps its own state, so whoever looks sees which one is
missing, and others can wait for one part alone.

- What counts is what a part tells whoever waits for it, its `holdSeconds`
  included.
- Parts can be registered in any order, and be removed while they are
  expected. In the state of the whole, `registered="false"` says that a part
  does not exist, which is not the same as one that is not satisfied.
- While a part is unknown after a restart, so is the whole, unless
  something else is missing.
- A definition that would make a condition expect itself is refused, and so
  is one that expects the condition of a session. The other way round
  works: a session's own condition can expect those at the broker.

### Reports

"The login works" is no service in the registry. A condition names what it
expects to be told, and by whom:

```xml
<reports name="identity-ready">
  <reporters subject="login" issuer="https://id.example.org/realms/shop"/>
  <reporters subject="login" issuer="CN=Shop CA,O=Example"/>
</reports>
<reports name="store-ready"/>
```

A reporter is the caller as the broker verified them, always as the pair:
with a token its subject (the claim the broker takes the name from,
`DDSR_JWT_SUBJECT_CLAIM`) and `iss`, with a client certificate its common
name and the distinguished name of the authority that signed it. The same
name from another issuer is somebody else, and what anybody else reports
does not count here. Without `reporters` everybody with the role
`condition-reporter` counts. On a broker without authentication nobody is
verified, so there an entry with reporters is never fulfilled.

- A report is for a name, not for a condition: several can expect the same.
- It lapses after its `validSeconds` (60, at most 3600) unless repeated,
  so a reporter that crashed does not leave "ready" behind. `holdSeconds`
  applies to that as to everything else.
- One "not fulfilled" from a reporter that counts outweighs every "yes".
- Reports are not kept. For the first 60 seconds after a start
  (`DDSR_REPORT_GRACE_SECONDS`) a condition that lacks nothing but reports
  is *unknown*: `known="false"` in its state. Both clients take that as
  they take a broker that is away, so what runs keeps running and nothing
  new starts.

Both clients repeat a report by themselves, every 20 seconds:

```java
Reporting login = remoteConditions.report("identity-ready");
login.set(true, "signed in as a test user");      // as often as you look
```

```ts
const login = conditions.report('identity-ready');
login.set(false, 'the identity provider answers 503');
```

`close()` ends the repeating, and the last report lapses.

## The contract

`Conditions`, over REST under `<broker>/conditions`, announced in the
catalog like the broker's own contracts.

| Operation | REST | Role |
| --- | --- | --- |
| `register(definition)` | `PUT /condition` | `condition-admin` |
| `unregister(id)` | `DELETE /condition?id=` | `condition-admin` |
| `getState(id)` | `GET /state?id=` | `service-consumer` |
| `getStates()` | `GET /states` | `service-consumer` |
| `changes()` | `GET /changes`, server-sent events | `service-consumer` |
| `report(report)` | `PUT /report` | `condition-reporter` |
| `registerForSession(consumerId, definition)` | `PUT /session/condition?consumerId=` | `service-consumer` |
| `unregisterForSession(consumerId, id)` | `DELETE /session/condition?consumerId=&id=` | `service-consumer` |

`register` answers the state the condition has right now. Registering the
same definition again changes nothing, so an app may do it at every
start. Another order of its entries or another description is kept without
telling anybody; another definition under the same id replaces the old one.

Refused with 400: a definition that breaks an invariant, an unreadable
filter or expression, a condition of a session where the broker takes
none, a report without a name or with an impossible validity, another
definition for a [given](#given-with-the-configuration) condition. 404: no
such condition, or one that cannot be removed. 409: no session of that
consumer. 503: the change could not be written, and was not made.

### A condition of the session

A consumer may define conditions without being an administrator. They
belong to its session ([Acquisition](ACQUISITION.md)): on a secured broker
the session has to be the caller's own, which means that the consumer id
is the name in its token ([Security](SECURITY.md)), and within seconds of its end they
are removed. The broker names them `<consumerId>/<id>`, which is why no id
contains a `/`, and everybody who may read sees them.

They are not written to disk, a session holds at most 100 with 1,000
entries together (`DDSR_SESSION_CONDITIONS_MAX_ENTRIES`), no text in one is
longer than 4,000 characters, and they cannot have `expressions`: OCL sees the whole registry and costs the broker time,
so it stays with the administrator.

`DDSR_SESSION_CONDITIONS=false` at the broker refuses them altogether.
Then only who has the role `condition-admin` defines conditions, and
everybody else watches those.

### One application that defines them all

An app store, say, registers what the portal and the apps need, and
everybody else reads. It gets the role `condition-admin` and none of the
other rights of `service-admin`, and the broker runs with
`DDSR_SESSION_CONDITIONS=false`. Definitions survive a restart of either
side, so at its start it compares: `getStates()` answers a `fingerprint`
for each condition, and the same value is computed from a definition by
`ConditionFingerprint.fingerprint(definition)` in Java
(`org.eclipse.fennec.conditions.model`) and `conditionFingerprint(definition)`
in TypeScript (`@ddsr/conditions`). What differs or is missing it registers,
what it no longer knows it unregisters. Registering everything again works
as well, since the same definition changes nothing.

```ts
const conditions = await getConditions(client.consumer); // @ddsr/conditions-stubs
const known = new Map([...await conditions.getStates()].map(s => [s.conditionId, s.fingerprint]));
for (const wanted of definitions) {
  if (known.get(wanted.id) !== conditionFingerprint(wanted)) await conditions.register(wanted);
}
```

In Java the contract is `org.eclipse.fennec.conditions.client.api.Conditions`,
from the bundle `org.eclipse.fennec.conditions.client`:

```java
Conditions conditions = client.consumer().findFirst("Conditions", null)   // DdsrClient
		.map(found -> proxies.newProxy(Conditions.class, found))          // ServiceProxyFactory
		.orElseThrow();
conditions.register(definition);
```

### Given with the configuration

What a deployment waits for, it can hand to the broker at its start:
`DDSR_GIVEN_CONDITIONS` is the content of a document, and
`DDSR_GIVEN_CONDITIONS_FILE` names a file with one. Several definitions
stand in one document as in `broker-conditions.xmi`:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<xmi:XMI xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI"
    xmlns:conditions="http://eclipse.org/fennec/conditions/1.0">
  <conditions:ConditionDefinition id="portal-ready">
    <conditions id="fennec.services.ready"/>
    <conditions id="login-ready"/>
  </conditions:ConditionDefinition>
  <conditions:ConditionDefinition id="login-ready">
    <reports name="login"/>
  </conditions:ConditionDefinition>
</xmi:XMI>
```

- They are there before `fennec.services.ready` holds, and their state
  says `given="true"`.
- They belong to the configuration: while the broker runs nobody replaces
  or removes them, not even `condition-admin`. Registering the same
  definition again is accepted and changes nothing.
- They count over a kept one with the same id, which is dropped. They are
  not written to the store: one that is no longer given is gone after the
  next start.
- If one cannot be taken, the broker starts and the others count, but
  `fennec.services.ready` does not hold. Its state says why in `problem`,
  and so does the log.

## The state

```xml
<conditions:ConditionState conditionId="shop" since="…" revision="7">
  <matchAll contract="Payment" found="1" fulfilled="true"/>
  <matchAll contract="InstallmentPlan" filter="(payment.scheme=card)" minimum="2" found="1"/>
  <matchNone contract="Maintenance" fulfilled="true"/>
  <expressions name="payment and store in one region"/>
</conditions:ConditionState>
```

Not satisfied, and why: only one implementation of `InstallmentPlan`, and
nothing in one region. An expression that could not be evaluated carries
the engine's report in `problem`. `fingerprint` (`cd1:…`) says which
definition this is about: it covers the entries, expressions, hold time
and properties, the reports with their reporters and the ids of other
conditions, in any order, but neither the id nor the description.
While `holdSeconds` runs, `satisfied` is still true and the entry already
shows what is missing. `reports` shows for each entry who reported what,
since when and why, or in `problem` why nothing counts, for example that
the report came from somebody the condition does not name.
With `known="false"` the condition is neither satisfied nor not.

## Ready

`fennec.services.ready` is the broker's own condition and always among the
states. It holds once everything a client needs is announced, `Conditions`
included, and every kept condition was evaluated. Right after a start it is
unknown rather than not satisfied, so a restart stops nothing that expects
it. Nobody registers or removes it, and ids starting with `fennec.` are
refused.

It says that the broker can be used, not that every provider it restored
answers: one that is gone is found out by its missed heartbeats. Who waits
for an application as a whole defines a condition for that.

## Listening

`changes()` sends a whole state when a condition is registered, replaced,
turns, or is removed (`removed="true"`). A different number of services
found is not told by itself. Nothing is sent on connect, so:

1. open `changes()`,
2. ask `getState`,
3. of two states, keep the one with the larger `revision`.

The clients do this for you. The changes travel as server-sent events over HTTP
only, also where the registry's own events come over MQTT or AMQP.

When the stream ends, start over and forget the revision. After a restart
it goes on from the time of the start, so it is larger than before as long
as the broker's clock did not go back.

## In Java

`org.eclipse.fennec.conditions.client` beside the client bundles does all
of the above; in another bnd workspace `enableFennecServicesConditions`
brings it ([bnd libraries](BND_LIBRARIES.md)). It needs the configuration `org.eclipse.fennec.conditions.client`,
which lists the conditions at the broker this node follows, and may be
empty:

```json
"org.eclipse.fennec.conditions.client": {
  "conditions": ["shop", "portal"]
}
```

While a condition holds, an `org.osgi.service.condition.Condition` is
registered, and a component waits for it as for any other:

```java
@Reference(target = "(osgi.condition.id=shop)")
Condition shop;
```

`fennec.services.ready` is always followed, and the others only once it
held. That it no longer holds later does not take them away. Changing the
list at runtime leaves alone what stays on it.

An app that waits for the portal would stop with every update of it. What
a node needs for its start only goes into the second list instead:

```json
"org.eclipse.fennec.conditions.client": {
  "conditions": ["shop"],
  "start.conditions": ["portal"]
}
```

Once such a condition held, its `Condition` stays until the node ends,
whatever becomes of it at the broker. A node that starts while it does not
hold waits. An id in both lists is an error: a node that starts with it
follows nothing, and one that is given it at runtime goes on with the lists
it had.

A node that is configured by an RSA role says `conditions` and
`start.conditions` there ([RSA](RSA.md)). The role warns if
they are named and the bundle is not installed. Without either, the role
configures nothing here, and there is no `RemoteConditions`. A node that
only reports or defines conditions says
`"conditions": ["fennec.services.ready"]`.

A condition of the node's own, or one that is to carry properties, is a
configuration of the factory PID
`org.eclipse.fennec.conditions.client.condition` beside it:

```json
"org.eclipse.fennec.conditions.client.condition~payment-there": {
  "condition.id": "payment-there",
  "match.all": ["Payment", "InstallmentPlan;minimum=2;filter=(payment.scheme=card)"],
  "hold.seconds": 10
},
"org.eclipse.fennec.conditions.client.condition~shop": {
  "condition.id": "shop",
  "condition.properties.region": "eu"
}
```

The first has `match.all` or `match.none` and is the node's own; the
second names one at the broker. Properties starting with
`condition.properties.` go to the registered service without that prefix.

Every `Condition` carries `fennec.node` where the node has a name, so that
a component can say in its target whose it waits for.

In code the same is the service `RemoteConditions`: `watch(id, listener)`
for a condition at the broker and `declare(definition, listener)` for one of
the node's own. Closing what they return ends it.

```java
AutoCloseable following = conditions.watch("shop", new ConditionListener() {

	@Override
	public void changed(ConditionState state) {   // the first state, and every newer one
		if (state.isSatisfied()) {
			start();
		} else {
			stop();                               // state.isRemoved(): nobody defines it any more
		}
	}

	@Override
	public void unknown() {                       // the broker does not answer: leave everything as it is
	}
});
```

## In TypeScript

```ts
import { RemoteConditions } from '@ddsr/conditions';

const conditions = RemoteConditions.of(client);
const stop = conditions.watch('shop', {
  changed: status => (status.satisfied ? start() : halt()),
  unknown: () => console.log('the broker does not answer'),
});
await conditions.close(); // before client.close()
```

`follow(['shop', 'portal'], id => listener)` is the list: it follows
`fennec.services.ready` and, once that held, the others.
`await conditions.whenSatisfied('portal')` waits for one that is needed
for the start only, and does not follow it any further.
`declare(definition, listener)` takes a `ConditionDefinition` of
`@ddsr/conditions-model`.

## When the broker is away

A broker that does not answer says nothing about the services, so nothing
is stopped: a registered `Condition` stays, and a listener hears `unknown`.
Both clients try again after 1 to 5 seconds, and what turned meanwhile is
told then. A node's own conditions wait for its session, which a client
puts within 5 seconds of starting and again when its event stream comes
back. A client whose sessions are switched off
(`session.interval.seconds=0`) cannot have conditions of its own.

One the broker refuses is offered again every 30 seconds, since the reason
may pass: a session that had too many, or a broker that took none. The
log says it once, and until then it is `unknown`.

## What it does not say

- A satisfied condition is a signal to start, not a guarantee. The next
  call can still fail, so what it starts must be repeatable.
- It knows what is *registered*, not whether your node can reach it.
- A provider that dies silently is noticed after about 60 seconds, and
  only if it sends heartbeats ([Eventing](EVENTING.md)).
- An implementation parked in the broker's cold cache does not count
  until a lookup brings it back. The cold cache is off by default.
- What a node needs to reach the registry at all, a token above all,
  cannot be a condition here.

## Where it is kept

Definitions in `broker-conditions.xmi` beside the broker's state;
`DDSR_CONDITIONS_FILE` names another file ([Deployment](DEPLOYMENT.md)).
A definition in it that cannot be used, because its filter is unreadable or
its id is there twice, is left out and the others work. A file that cannot
be read as a whole counts as empty. In both cases the file as it was is
kept as `broker-conditions.xmi.unreadable-<timestamp>`, and the log says so
as SEVERE.
States are evaluated, not kept, and neither are reports.

The model and `org.eclipse.fennec.conditions.service` know no type of the
registry: services come through the `ServiceSource` seam, expressions
through `Expressions`, definitions through `ConditionStore`.
`org.eclipse.fennec.conditions.ddsr` brings the registry, OCL and the
contract, and ends the conditions of a session with it.
