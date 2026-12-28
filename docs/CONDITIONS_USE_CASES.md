# Conditions: use cases

What conditions are for, one case after the other, each with what to configure and what
to look out for. How they work in detail is in [Conditions](CONDITIONS.md).

A condition answers one question: **may this start now?** It is not a health check of a
running system, and a satisfied one is no promise that the next call works.

| You want to | Case |
| --- | --- |
| start a component when a service is registered | [Wait for a service](#wait-for-a-service) |
| start several applications one after the other | [Start applications in order](#start-applications-in-order) |
| keep running when what you waited for is updated | [Needed for the start only](#needed-for-the-start-only) |
| know that something *works*, not only that it is there | [Reports](#something-has-to-work-not-only-be-there) |
| have conditions before anybody defines them | [Given with the deployment](#give-the-first-conditions-with-the-deployment) |
| let one application define them for all | [One defines, all read](#one-application-defines-them-all) |
| wait for something only you care about | [A condition of your own](#a-condition-of-your-own) |
| wait outside OSGi: a script, a container host | [From outside](#wait-from-outside) |
| make sure something is *not* there | [Not while](#not-while-something-is-there) |

## What you need

- **At the broker**: nothing. The image serves the contract `Conditions`.
- **In a Java node**: `enableFennecServicesConditions` in the launch, and the settings
  `conditions` or `start.conditions`, at the RSA role or at
  `org.eclipse.fennec.conditions.client`.
- **In TypeScript**: `@ddsr/conditions`.
- **Roles** on a secured broker:

| | |
| --- | --- |
| wait | `service-consumer` |
| define for everybody | `condition-admin` |
| define for your own session | `service-consumer`, and a consumer id that is the name in the proof |
| report | `condition-reporter` |

If a component needs nothing but one service, and imports it anyway, a plain
`@Reference` to that service is enough. A condition is for what a reference cannot
say: several services at once, a minimum number, services you do not call, reports.

## Wait for a service

The administrator defines it once:

```bash
cat > shop.xmi <<'XML'
<conditions:ConditionDefinition xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI"
    xmlns:conditions="http://eclipse.org/fennec/conditions/1.0" id="shop" holdSeconds="10">
  <matchAll contract="Payment"/>
  <matchAll contract="Storage" filter="(region=eu)" minimum="2"/>
</conditions:ConditionDefinition>
XML
curl -X PUT -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/xml" \
  --data-binary @shop.xmi "$B/conditions/condition"
```

The node follows it:

```json
"org.eclipse.fennec.services.rsa.consumer": {
  "...": "...",
  "conditions": ["shop"]
}
```

And the component waits:

```java
@Component(immediate = true)
public class Shop {

	@Reference(target = "(osgi.condition.id=shop)")
	Condition ready;
```

It starts when the condition is satisfied and stops when it is not any more.

**Good to know**

- `holdSeconds` is what keeps a provider's restart from stopping everything. Give it a
  little more than such a restart takes.
- The filter judges one implementation at a time. For "Payment and Storage in the same
  region" use an [OCL expression](CONDITIONS.md#ocl).
- A condition nobody defined yet is no error. It is waited for.
- A misspelled contract is no error either, since it could still come. `GET
  /conditions/state?id=shop` shows for each entry how many were found.

## Start applications in order

Say each step as a condition of its own and put them together:

```xml
<conditions:ConditionDefinition id="platform-ready">
  <conditions id="fennec.services.ready"/>
  <conditions id="login-ready"/>
  <conditions id="store-ready"/>
</conditions:ConditionDefinition>
<conditions:ConditionDefinition id="heating-can-start">
  <conditions id="platform-ready"/>
  <matchAll contract="MessageBroker" filter="(ddsr.provider.name=mqtt-admin)"/>
</conditions:ConditionDefinition>
```

Each application waits for its own `…-can-start`. What it takes can be changed there,
without touching the application.

**Good to know**

- Parts may be defined in any order. A part that does not exist shows as
  `registered="false"`.
- A circle is refused.
- Whoever *starts* applications should have a limit of its own: "after ten minutes start
  anyway", or everything stands still because the registry does.
- What a node needs to reach the registry at all, its token above all, cannot be waited
  for here.

## Needed for the start only

An application that follows `platform-ready` stops with every update of the platform. If
it needs the platform just to come up, say so:

```json
"conditions": ["fennec.services.ready"],
"start.conditions": ["heating-can-start"]
```

Once it held, it stays for the life of the node. In TypeScript:

```ts
await conditions.whenSatisfied('heating-can-start');
```

**Good to know.** An id in both lists is an error, the node then follows nothing. After a
restart of the node the condition is looked at again.

## Something has to work, not only be there

A service that is registered may still fail: the login is there but the database behind it
is not. Somebody who can tell says it:

```xml
<conditions:ConditionDefinition id="login-ready">
  <reports name="login">
    <reporters subject="portal" issuer="https://id.example.com/realms/fennec"/>
  </reports>
</conditions:ConditionDefinition>
```

```java
@Reference
RemoteConditions conditions;

private Reporting login;

@Activate
void activate() {
	login = conditions.report("login");
	checks.scheduleWithFixedDelay(() -> login.set(works(), reason()), 0, 10, SECONDS);
}

@Deactivate
void deactivate() throws Exception {
	login.close();
}
```

**Good to know**

- `set` as often as you look, the client sends. It repeats the last word every 20
  seconds; if the reporter dies, it lapses after a minute.
- **A "no" outweighs every "yes".** Two instances that check the same: one that fails
  is enough.
- **Name the reporters.** Without them everybody with the role counts. The subject is the
  name the broker reads from the token, with the issuer as in the token.
- On a broker without authentication an entry with reporters is never fulfilled, because
  nobody is verified. For development leave them out.
- After a restart of the broker, conditions that lack only reports are *unknown* for a
  minute, not unsatisfied. Nothing stops.
- Keep the check itself cheap, and let it look at what users do, a sign-in with a test
  account rather than an open port.

## Give the first conditions with the deployment

The conditions that lead to the application that defines the others have to come from
somewhere. Hand them to the broker with its configuration:

```yaml
environment:
  DDSR_GIVEN_CONDITIONS: |
    <?xml version="1.0" encoding="UTF-8"?>
    <xmi:XMI xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI"
        xmlns:conditions="http://eclipse.org/fennec/conditions/1.0">
      <conditions:ConditionDefinition id="platform-ready">
        <conditions id="fennec.services.ready"/>
        <conditions id="login-ready"/>
      </conditions:ConditionDefinition>
      <conditions:ConditionDefinition id="login-ready">
        <reports name="login"/>
      </conditions:ConditionDefinition>
    </xmi:XMI>
```

or `DDSR_GIVEN_CONDITIONS_FILE` with a file.

**Good to know**

- Nobody can change or remove them while the broker runs. A change is a change of the
  deployment and a restart.
- One mistake in one of them keeps `fennec.services.ready` from holding, and with it
  everybody who follows any condition. `GET /conditions/state?id=fennec.services.ready` says
  what is wrong in `problem`. Look at it after every change.
- `DDSR_CONDITIONS_FILE` is something else: where the broker keeps those defined later.

## One application defines them all

An app store, an installer or an operator defines, everybody else reads.

```
DDSR_SESSION_CONDITIONS=false       # at the broker: nobody defines conditions of their own
```

Give `condition-admin` to its account and nobody else. At its start it compares what
should be there with what is:

```ts
const conditions = await getConditions(client.consumer);
const states = [...await conditions.getStates()];
const known = new Map(states.map(s => [s.conditionId, s.fingerprint]));
for (const wanted of definitions) {
  if (known.get(wanted.id) !== conditionFingerprint(wanted)) await conditions.register(wanted);
}
```

**Good to know**

- Definitions survive restarts of the broker. Remove those of applications that are gone;
  nobody else does.
- Leave out what is `given` and what begins with `fennec.`.
- Registering the same definition again tells nobody and stops nothing. A changed one is
  evaluated at once, and who runs with it may stop.
- A prefix per application (`heating-…`) keeps cleaning up simple.

## A condition of your own

No administrator is needed for what only this node waits for:

```json
"org.eclipse.fennec.conditions.client": {
  "conditions": []
},
"org.eclipse.fennec.conditions.client.condition~payment-there": {
  "condition.id": "payment-there",
  "match.all": ["Payment;minimum=2;filter=(region=eu)"]
}
```

or in code:

```java
ConditionDefinition wanted = ConditionsFactory.eINSTANCE.createConditionDefinition();
wanted.setId("payment-there");
ServiceMatch payment = ConditionsFactory.eINSTANCE.createServiceMatch();
payment.setContract("Payment");
wanted.getMatchAll().add(payment);

AutoCloseable following = conditions.declare(wanted, new ConditionListener() {

	@Override
	public void changed(ConditionState state) {
		if (state.isSatisfied()) {
			start();
		} else {
			stop();
		}
	}

	@Override
	public void unknown() {
		LOG.info("the broker does not answer, everything stays as it is");
	}
});
```

```ts
const definition = ConditionsFactory.eINSTANCE.createConditionDefinition();
// … as above
const stop = conditions.declare(definition, { changed: status => (status.satisfied ? start() : halt()), unknown: () => … });
```

`watch(id, listener)` is the same for one that is defined at the broker.

**Good to know**

- **It needs a session.** Nodes of an RSA role have none unless told so:
  `"session.interval.seconds": 600`.
- It goes with the session, and comes back by itself after an interruption.
- No OCL expressions; at most 100 for each session.
- `unknown` is no "no". Do not stop anything there.
- In OSGi, prefer the configuration: a `@Reference` to the condition does the rest.

## Wait from outside

A script, a container host or a health check asks over HTTP:

```bash
until curl -sf -H "Authorization: Bearer $TOKEN" \
    "$B/conditions/state?id=heating-can-start" | grep -q 'satisfied="true"'; do sleep 2; done
```

**Good to know**

- `404` is a condition nobody defined, not an unsatisfied one.
- An attribute with its default value is left out in XMI. `satisfied` missing means
  false, `found` missing means none, `known` missing means true.
- Who has to know at once listens to `GET /conditions/changes`, server-sent events. They
  exist over HTTP only, not over MQTT or AMQP.
- Give the wait an end.

## Not while something is there

```xml
<conditions:ConditionDefinition id="import-may-run">
  <matchNone contract="Maintenance"/>
</conditions:ConditionDefinition>
```

A service `Maintenance`, registered by whoever maintains, holds everybody back.

**Good to know.** Such a condition holds until something comes, so it is satisfied while
what it excludes is merely late. Combine it with `fennec.services.ready`. And it does not
lock anything: between the look and the start the other side may come up.

## Edge cases

| What happens | What a waiting node does |
| --- | --- |
| the broker is away | nothing stops, nothing new starts; asked again every 1 to 5 seconds |
| the broker restarts | conditions are unknown until it is ready, then as before |
| a condition is removed | the same as not satisfied, except for one that was needed for the start only |
| a definition is replaced | evaluated at once; whoever follows hears only if the result differs |
| a provider dies without a word | the condition holds until its heartbeats are missed, about a minute, plus `holdSeconds` |
| a provider without heartbeats dies | the condition holds on. Leave heartbeats on (the default) |
| the reporter restarts | its report lives for a minute; closing it properly lets it lapse as well |
| the disk of the broker is full | defining fails with `503`, what is defined keeps working |
| `fennec.services.ready` never holds | a given condition is wrong, or a contract of the broker could not be announced; the state says it |
