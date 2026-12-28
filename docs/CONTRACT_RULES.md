# Contract rules and refusals

What a contract, an implementation, a tag or a condition must satisfy, and what
every refusal means. The models state the rules as OCL constraints; the broker checks
each document it takes in before anything changes.

A refusal names the rule: `… violates the model's invariants: The 'streamIsUnbounded'
constraint is violated on …`. Look the name up here. A document that breaks a rule is answered
with `422` and code 204 (a contract) or 216 (an implementation), a condition with
`400` and code 311, a tag with `409` and code 301.

Contracts derived from a Java interface satisfy the rules by themselves. They
matter for documents you write.

## Rules for a contract

### Names and versions

| Rule | On | Says | If it is broken |
| --- | --- | --- | --- |
| `validSemver` | everything with a version | a version is `1.2.3` or `1.2.3-rc.1` | write three numbers; `1.0` and `v1.0.0` are none |
| `replacedByIsDeprecated` | `ServiceInterface` | only a deprecated contract names a successor | set `status="DEPRECATED"` as well |
| `modelsUnique` | `ServiceInterface` | a payload model is pinned once | remove the second `models` entry with the same `nsURI` |
| `immutableAfterPublish` | `ServiceInterface` | a contract is never changed, a different one is another entry | not a check on a document: add the changed contract, it stands beside the old one ([Change a contract](USE_CASES.md#change-a-contract)) |

A name is also part of an address, `catalog/{name}`: it is not blank, is not `.` or
`..`, and has no `/`, `\` or `%`. The broker refuses it with code 204, without the name
of a rule.

### Parameters and results

Both are a `Parameter`: a slot with a type and a number of values.

| Rule | Says | If it is broken |
| --- | --- | --- |
| `typeOrEType` | a slot has a `type` (a neutral name such as `string`) or an `eType` (a class or data type of a model). The same holds for a list of values | name one of them |
| `boundsOrdered` | `upperBound` is `-1` (any number) or at least `lowerBound` | correct the bounds |
| `requiredSlotHasLowerBound` | a slot that is not `optional` has a `lowerBound` of 1 or more | set `optional="true"`, or `lowerBound="1"`. A list that may be empty is optional |
| `streamIsUnbounded` | `delivery` `STREAM` or `BROADCAST` needs `upperBound="-1"` | set it |
| `overflowOnlyOnBroadcast` | `overflow` other than `FAIL` is said on a broadcast only | remove it, or make the slot a broadcast |
| `nullsWithinValues` | positions in `nullAt` are positions in `value` | written by the SDKs; correct a list written by hand |

### Operations

| Rule | Says | If it is broken |
| --- | --- | --- |
| `onlyAReturnValueIsPromised` | an argument cannot be delivered as a `PROMISE` | put `delivery` at the return value |
| `onlyAReturnValueIsBroadcast` | nor as a `BROADCAST` | the same |
| `broadcastTakesNoArguments` | an operation that answers with a broadcast has no parameters | use `STREAM`, or split it into one operation per choice |
| `scopesImplyAuthenticated` | a requirement that names roles demands a caller | set `authenticated="true"` |

A stream as an *argument* is valid in a contract, but no transport carries it. The
provider refuses to serve such a contract.

### Limits on values

A parameter can carry constraints on its value. **They are checked by resources
generated from the contract ([m2t](CODE_GENERATION.md)), not by the generic
distribution, RSA or the clients.** A service served by those checks its arguments
itself.

| Rule | On | Says |
| --- | --- | --- |
| `atLeastOneBound`, `rangeOrdered` | `NumericRangeConstraint` | `min` or `max` is there, and `min` is not above `max` |
| `lengthBoundsNonNegative`, `lengthBoundsOrdered` | `StringPatternConstraint` | `minLength` and `maxLength` are not negative and in order |
| `sizeBoundsNonNegative`, `sizeBoundsOrdered` | `CollectionSizeConstraint` | the same for `minSize` and `maxSize` |

## Rules for an implementation

| Rule | Says | If it is broken |
| --- | --- | --- |
| `atLeastOneInterface` | it implements a contract | name one in `serviceInterfaces` |
| `operationFlavorsCoverInterfaces` | an operation flavor belongs to an operation of one of its contracts | a flavor that points to another version of the contract is the usual reason |
| `authenticatedContractsHaveAScheme` | if a contract demands a caller, **every** flavor says in `securitySchemes` how callers prove themselves | add the scheme, or let the node's configuration do it (`fennec.auth`, `issuer`) |
| `scopesNeedAPerCallScheme` | if an operation names roles, that scheme works per call: a token or a client certificate, not `CONNECTION` or `API_KEY` | use a `BearerTokenScheme` or a `MutualTlsScheme` |
| `replacesIsNotSelf` | it does not replace itself | name the predecessor, or leave `replaces` out |
| `cutoverGraceNonNegative` | `cutoverGraceMillis` is not negative | `0` takes the broker's default, 30 seconds |

### REST

| Rule | On `RestOperationFlavor` | If it is broken |
| --- | --- | --- |
| `bindingsReferenceOperationParameters` | a binding belongs to a parameter of its own operation | the reference points elsewhere |
| `oneBindingPerParameter` | a parameter is bound once | remove one |
| `pathBindingsNeedPath` | who binds a parameter to `PATH` has a `path` | add the path with `{name}` |
| `exceptionBindingsReferenceOperationExceptions` | an exception that is bound to a status is one the operation declares | list it in `exceptions` of the operation |
| `oneBindingPerException` | an exception has one status | remove one |

Two errors of one operation should have different statuses. A caller over REST tells
them apart by the status only.

## Rules for tags

| Rule | Says |
| --- | --- |
| `idHasNoSlash` | an id is there and has no `/`. A path is made of the parents' ids |
| `childIdsUnique` | siblings have different ids |
| `rootIdsUnique` | so have the tags at the top |

## Rules for conditions

| Rule | On | Says |
| --- | --- | --- |
| `idNotBlank` | `ConditionDefinition`, `ExpectedCondition` | there is an id. The broker also refuses a `/` in it and ids beginning with `fennec.` |
| `contractNotBlank`, `minimumPositive` | `ServiceMatch` | an entry names a contract and asks for at least one. "None" is an entry of `matchNone` |
| `nameNotBlank` | `ConditionExpression`, `ExpectedReport`, `ConditionReport` | it has a name |
| `expressionNotBlank` | `ConditionExpression` | it has an expression |
| `propertyNamesUnique`, `expressionNamesUnique`, `reportNamesUnique`, `conditionIdsUnique` | `ConditionDefinition` | nothing is listed twice |
| `holdNotNegative` | `ConditionDefinition` | `holdSeconds` is not negative |
| `subjectNotBlank`, `issuerNotBlank` | `Reporter` | a reporter is always both, a name and who vouches for it |
| `validSecondsInRange` | `ConditionReport` | a report is valid for 1 to 3600 seconds |

## Rules about running systems

These describe the registry and a node, not a document you write. The broker keeps them
itself, and they are listed for completeness.

| Rule | On | Says |
| --- | --- | --- |
| `publishedImplsHaveFlavor` | `RemoteServiceRegistry` | what is published can be reached somehow |
| `publishedImplsReferenceCatalog` | `RemoteServiceRegistry` | its contracts are in the catalog |
| `publishedImplsOwnedByListedProvider` | `RemoteServiceRegistry` | it belongs to a provider that is listed |
| `unregisteredNotInRegistry` | `ServiceRegistration` | what was unregistered is not in a local registry |
| `failureOnlyWhenFailed` | `ComponentConfiguration` | a failure is reported exactly in the state `FAILED_ACTIVATION` |
| `attributeNamesUnique` | `Capability` | an attribute is named once |
| `uniqueTypeMappings`, `uniquePackageMappings` | `LanguageBinding` | the code generator finds one mapping per type and per model |

## Codes

The broker answers a refusal with a `Diagnostic`: a number, a severity and a message.
In Java it is `DdsrException.diagnostic()` or the return value, in TypeScript
`DdsrClientError`. Over HTTP the status says the kind of failure.

### The registry

| Code | HTTP | Means | What to do |
| --- | --- | --- | --- |
| 0 | 200 | done | – |
| 1 | 400 | the request cannot be read, or names not exactly one implementation | correct the document; the message says where |
| 100 | 503 | the broker could not be reached. Set by the client, not by the broker | wait; both clients try again |
| 200 | 409 | a contract cannot be removed, somebody still implements it | withdraw the implementation the message names, a parked one included |
| 201 | 404 | no such contract | check name and fingerprint |
| 202 | 409 | not used any more. An equal contract is accepted, a different one stands beside it | – |
| 203 | 409 | the name stands for several contracts | name the fingerprint: `?fingerprint=sd1:…` |
| 204 | 422 | the contract breaks a rule, pins a payload model the broker does not have, or there are too many contracts | the message names the rule; for a model, hand it in first ([Payload models](USE_CASES.md#payload-models)) |
| 210 | 422 | an implementation names a contract that is not in the catalog, or that has no name | add the contract first. The SDKs do it by themselves |
| 211 | 403 | the registration belongs to somebody else | see [below](#ownership) |
| 212 | 404 | nothing is registered under this name or reference, for a change, a withdrawal or a heartbeat | publish again. The clients do so by themselves after a heartbeat |
| 213 | 200, a warning | `replaces` names something that is not there; it was published without | nothing, usually: the predecessor is gone already |
| 214 | 409 | a change of a registration would change its contract | publish it as a new registration |
| 215 | 400 | the interval of a heartbeat is not positive, or longer than the broker takes (a day by default) | correct `provider.heartbeat.seconds` |
| 216 | 422 | the implementation breaks a rule, or it or its provider has no name | the message names the rule |
| 230 | 400 | a session without a consumer id | set it |
| 231 | 403 | the session belongs to somebody else | the consumer id is not the name in the proof, see [below](#ownership) |
| 300 | 200, a warning | the implementation uses a contract that is deprecated | plan the change to the successor |
| 500 | 503 | the change could not be written, and was not made | disk full or not writable; the volume has to belong to user `65532` |

### Beside the registry

| Code | HTTP | Contract | Means |
| --- | --- | --- | --- |
| 240 | 400 | `BrokerModels` | the payload model cannot be read, or the store is full |
| 241 | 404 | `BrokerModels` | no such payload model |
| 300 | 404 | `Tags` | no such tag, request or rule |
| 301 | 409 | `Tags` | the tag breaks a rule, would be under itself, or a filter cannot be read |
| 302 | 503 | `Tags` | the change could not be written, and was not made |
| 310 | 404 | `Conditions` | no such condition, or one that cannot be removed |
| 311 | 400 | `Conditions` | the definition breaks a rule, a filter or expression cannot be read, or the condition is given by the configuration |
| 312 | 503 | `Conditions` | the change could not be written, and was not made |
| 313 | 409 | `Conditions` | this consumer has no session |
| 314 | 400 | `Conditions` | the report has no name or an impossible validity |

A code belongs to its contract: 300 of `Tags` is something else than 300 of the
registry.

### Ownership

Codes 211 and 231 mean that name and proof do not match. In this order:

1. Is the consumer id the name the broker reads from the token (`DDSR_JWT_SUBJECT_CLAIM`)
   or the CN of the certificate? This is the usual reason for 231.
2. Do two nodes share a name? Give each its own.
3. Was the provider renamed, or does it have a new account? The old registration goes when
   its owner withdraws it, or when its heartbeats stay away.
4. Was the issuer changed? Then nobody is the old owner any more: stop the broker,
   delete `broker-state-owners.properties`, start it.

## Errors of your own

A contract declares its errors with a name and a `code`, and a REST flavor binds
them to a status. Choose the numbers freely; they mean something only in their
contract. The caller gets a declared error as the exception class its method
declares, or as `DdsrServiceException` (`DdsrServiceError` in TypeScript) with the
code. Anything else is an undeclared failure and tells the caller only a number
([RSA](RSA.md#what-a-caller-learns-of-a-failure)).

A contract derived from Java declares what is in the `throws` clause.
