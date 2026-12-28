# Tags: use cases

What tags are for, one case after the other. How they work in detail is in
[Tags](TAGS.md).

Tags sort what the registry offers into a tree of categories,
`payment/method/card`. They do not change a contract or an implementation, no
fingerprint moves, and a consumer that knows nothing of them is not affected.

| You want to | Case |
| --- | --- |
| build the tree | [Set up categories](#set-up-categories) |
| find everything of a category | [Find by category](#find-by-category) |
| let providers sort themselves in | [A provider brings its tags](#a-provider-brings-its-tags) |
| decide what a provider may claim | [Approve tags](#approve-what-providers-ask-for) |
| sort by what a service says about itself | [Rules](#sort-by-a-rule) |
| give an application only its part of the registry | [The facade](#show-an-application-only-its-part) |
| decide who may see which part | [Access by group](#decide-who-sees-what) |
| rename or restructure | [Rename](#rename-without-breaking-anybody) |
| build a user interface for it | [Administration](#an-administrators-user-interface) |

**A tag or a property?** A property belongs to the provider and says a fact
(`region=eu`); a filter in the lookup finds it. A tag belongs to the registry and says
where something belongs. Use tags if somebody other than the provider decides, if there
is a hierarchy, or if access depends on it.

## What you need

Nothing at the broker: the image serves the contract `Tags`. Roles on a secured one:

| | |
| --- | --- |
| read the tree, find | `service-consumer` |
| change tags, rules, assignments; decide on requests | `service-admin` |
| ask for tags as a provider | `service-provider` |
| read through the facade | `tags-consumer` |

All examples use `B=http://broker:8887/ddsr/rest`; on a secured broker add the token.

## Set up categories

```bash
curl -X PUT "$B/tags/tag?id=payment&name=Payment"
curl -X PUT "$B/tags/tag?parent=payment&id=method"
curl -X PUT "$B/tags/tag?parent=payment/method&id=card&selfAssignable=true"
```

**Good to know**

- Parents first. `PUT` on one that is there changes it, so a script may run at every
  installation.
- Two dimensions are two branches, `payment/method` and `payment/terms`, rather than one
  deep one.
- `selfAssignable` belongs to the single tag and is not inherited.
- Do not use `references`, `events`, `catalog` or `consumers` as ids; the facade cannot
  serve them.
- Do not put anything secret into a name: everybody with `service-consumer` reads the
  tree.

## Find by category

```bash
curl "$B/tags/find?path=payment/method&kind=implementation"
curl "$B/tags/find?path=payment/method/card&path=payment/terms/instant&mode=ALL&kind=implementation"
```

A parent finds everything below it. The answer is keys
(`payments-java/Payment@1.2.0`); the services themselves come from the lookup, with a
filter `(ddsr.provider.name=payments-java)`.

**Good to know**

- `kind=contract` answers names of contracts. A tag at a contract does not make its
  implementations carry it.
- Only what is registered right now is found.
- A path that does not exist finds nothing and is no error. Check the spelling with
  `GET /tags/tree`.

## A provider brings its tags

```java
implementation.getTags().add("payment/method/card");
```

```ts
implementation.tags.push('payment/method/card');
```

It is written into the model, so in Java it is for providers that publish an
implementation themselves; the document of a contract served by configuration can carry
`tags` as well. A service exported by Remote Service Admin has no way to ask. Give it
public properties and use a [rule](#sort-by-a-rule), or let an administrator assign.

**Good to know**

- Carried at once if the tag exists and is `selfAssignable`. Otherwise it is a request,
  and the provider is not told.
- The registration itself never fails because of a tag.
- A changed list of tags is not a changed contract.

## Approve what providers ask for

```bash
curl "$B/tags/requests"
curl -X PUT    "$B/tags/request?path=payment/method/card&kind=implementation&key=card-provider/Payment"
curl -X DELETE "$B/tags/request?path=payment/method/card&kind=implementation&key=card-provider/Payment"
```

**Good to know**

- **If access depends on a tag, do not make it `selfAssignable`.** Otherwise every provider
  decides itself who sees it, and appears in a category people trust.
- Accepting creates the tag, with its parents, if it does not exist.
- An acceptance is for all versions of the implementation, later ones included.
- A discarded request comes back with the next registration. To be rid of it, change the
  provider.

## Sort by a rule

```bash
curl -G -X PUT "$B/tags/rule" --data-urlencode "path=payment/method/card" \
  --data-urlencode "kind=implementation" --data-urlencode "filter=(payment.scheme=card)"
```

What is there already is covered at once, and so is what comes later.

**Good to know**

- Rules are for implementations. A contract has no properties to look at.
- The provider sets the properties. A rule therefore trusts it as much as `selfAssignable`
  does. `(ddsr.provider.name=…)` is what the broker vouches for: such a registration can
  be changed only by its owner.
- An implementation can get a tag from a rule and from an administrator; removing one
  leaves the other. `GET /tags/of?kind=…&key=…` shows the origin of each.

## Show an application only its part

The application gets another broker address and needs no other change:

```
http://broker:8887/ddsr/rest/scoped/payment/method/card
```

It looks up, listens to events and holds its session there. It sees what carries the tag or
one below it.

**Good to know**

- **The role is `tags-consumer`, and not `service-consumer`.** Who has both sees
  everything at the raw address.
- **Without a gateway that decides, everybody with the role may use every tag**; the
  facade only narrows. See [the next case](#decide-who-sees-what).
- **It hides, it does not lock.** Who knows the address of a service can call it. The
  protection of a call is the [roles at the contract](SECURITY_SETUP.md#say-who-may-call).
- Read only: a provider registers at the raw address.
- A service that is tagged *after* it was registered is found by the next lookup; no event
  announces it.
- An RSA node works behind the facade as a consumer. Set `import.policy` and the roles
  accordingly, and let it export elsewhere.

## Decide who sees what

Groups in the identity provider mirror the tree, a gateway asks a policy whether a caller
may use a path. A member of `/tags/payment` may use `…/scoped/payment` and everything below
it, never above. The complete recipe with Keycloak, OPA and APISIX, and a table of test
cases to run against your own deployment, is in [Who sees which tag](TAGS_OPA.md).

**Good to know**

- The broker has to be reachable *only* through the gateway, otherwise the policy is
  optional.
- A renamed tag is another path for the policy: move the group too.
- A changed group membership takes effect with the next token.

## Rename without breaking anybody

```bash
curl -X POST "$B/tags/tag/move?path=payment/method/card&parent=payment/method&id=credit-card"
```

Assignments, rules and requests move with it, and the old path keeps working wherever a
path is taken. Answers name the new one.

**Good to know**

- The old path is free again. If a new tag takes it, the path means the new one.
- Removing is different: subtree, assignments and rules are gone, and there is no undo.
  Keep a copy of `broker-tags.xmi` before you clean up.

## An administrator's user interface

Listen to `GET /tags/changes` first, then read the tree, the rules and the requests. In
TypeScript, `getTags(client.consumer)` of `@ddsr/tags-stubs` has all operations and
`changes()` as an `AsyncIterable`.

**Good to know**

- There is no replay. After an interruption read everything again.
- The changes come over server-sent events only, not over MQTT or AMQP, and need
  `service-admin`.

## Edge cases

| What happens | |
| --- | --- |
| a provider goes and comes back | its assignments are still there; what it asks for is asked again |
| a provider is renamed | another key: assignments of the old name count for nobody. Assign anew, or use a rule |
| a contract changes | its key is the name, so tags stay |
| a new version of an implementation | tags assigned without a version hold for it, those with one do not |
| an implementation is parked in the cold cache | not found by a tag until a lookup brings it back |
| the broker starts with a tag file it cannot read | it starts without tags and says so as SEVERE. Whoever sees through the facade sees nothing then, rather than everything |
| `DDSR_MODELS_STRICT=true` | the contract `Tags` is not announced. The addresses above still work, a lookup for it does not |
| a filter in a URL | encode it, or use `--data-urlencode` |
