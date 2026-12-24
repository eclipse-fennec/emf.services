# Conditions

A condition says which services must be there, and which must not, before
something may start: an app, a container, a component. It is defined as
data, evaluated by a service beside the broker whenever a service comes,
changes or goes, and tells whoever listens when it becomes satisfied and
when it stops being so (#388).

What exists today: the model, and the `Conditions` contract served beside
the broker. The clients that turn a condition into an OSGi `Condition` or
a TypeScript callback, and conditions bound to a consumer session, are
the next steps of the issue.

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
| `holdSeconds` | how long it stays satisfied after its entries stopped being fulfilled, so a short interruption tells nobody. Default 0. Becoming satisfied is never delayed |
| `properties` | names and text values for whoever waits. Kept with the definition; the clients to come will hand them on |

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
is registered. An expression has one second; one that takes longer, or
fails, does not hold, and the state says why.

## The contract

`Conditions`, over REST under `<broker>/conditions`, announced in the
catalog like the broker's own contracts.

| Operation | REST | Role |
| --- | --- | --- |
| `register(definition)` | `PUT /condition` | `service-admin` |
| `unregister(id)` | `DELETE /condition?id=` | `service-admin` |
| `getState(id)` | `GET /state?id=` | `service-consumer` |
| `getStates()` | `GET /states` | `service-consumer` |
| `changes()` | `GET /changes`, server-sent events | `service-consumer` |

`register` answers the state the condition has right now. Registering the
same definition again changes nothing, so an app may do it at every
start; another definition under the same id replaces the old one.

Refused with 400: a definition that breaks an invariant, an unreadable
filter or expression. 404: no such condition. 503: the change could not
be written, and was not made.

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
the engine's report in `problem`. While `holdSeconds` runs, `satisfied` is
still true and the entry already shows what is missing.

## Listening

`changes()` sends a whole state when a condition is registered, replaced,
turns, or is removed (`removed="true"`). A different number of services
found is not told by itself. Nothing is sent on connect, so:

1. open `changes()`,
2. ask `getState`,
3. of two states, keep the one with the larger `revision`.

When the stream ends, start over and forget the revision: it begins again
when the service restarts.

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
States are evaluated, not kept.

The model and `org.eclipse.fennec.conditions.service` know no type of the
registry: services come through the `ServiceSource` seam, expressions
through `Expressions`, definitions through `ConditionStore`.
`org.eclipse.fennec.conditions.ddsr` brings the registry, OCL and the
contract.
