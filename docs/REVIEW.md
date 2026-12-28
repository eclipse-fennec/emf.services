# Review before the first release

The plan of the review, what it found, and what became of each finding.
It follows the review of SJRWS and adds what is particular to a registry
that spans two languages and several transports.

**State: the ten blocks are read and their findings fixed (wave 1).
Section 7 has the result, section 8 what is still to be checked.**

## 1. How it goes

1. Agree on this plan.
2. Meet the starting conditions and take the baseline (section 3).
3. Collect findings block by block (section 2). Nothing is changed yet. A
   finding of severity *high* is shown by a test, a measurement or a script
   before it enters the table.
4. Fix by severity: a test that is red first, then the fix, one subject per
   commit.
5. Repeat every test and measurement and put the numbers beside the
   baseline. Something that got worse is a finding.
6. A second opinion: a reviewer that does not know our reasons for
   resources, concurrency and security; a person for the architecture and
   everything of severity *high*.

The review is done when every check has a result, no finding of severity
*high* or *medium* is open, and all tests are green. "Does not apply" is a
result and needs a reason.

Severity: **high** is a security hole, a leak, a race, a wrong result or a
loss. **Medium** is needless cost, a misleading message or a difference to
the documentation. **Low** is readability.

A security hole stays out of commits, issues and this file until its fix is
published.

## 2. Blocks

Each block is read by a reviewer of its own, with the code, the
documentation and this plan, and without our opinion of it. The reviewer
reproduces what it finds wherever that is possible, in a throw-away test or
script; the table says for each finding whether it was **shown** or only
**read**. In the review of Gecko Messaging most of 144 findings had only
been read, and that made them hard to rank. Reading for its own sake found
little in SJRWS: neither a tool that looks for copies nor "is this SOLID"
without a concrete question. So every reviewer gets the checks below as
questions.

| Block | Bundles | Looks hardest at |
|---|---|---|
| A Broker | `broker.core`, `broker.rest`, `broker.mqtt` | state and persistence, liveness, sessions, ownership, validation gate |
| B REST provider | `provider.rest`, `flavor.rest`, `rsa.distribution.rest` | dispatch, streams, broadcasts, deployment order |
| C Client | `client.java`, `client.rest`, `models.atlas*` | proxies, rebind, sessions, leases, event stream |
| D Messaging | `messaging`, `flavor.messaging`, `client.messaging`, `provider.messaging`, `rsa.distribution.messaging`, `cloudevents` | links, replies, sessions of a stream, giving up |
| E Contract and wire | `services.api`, `services.model`, `xmi.codec*`, `runtime` | fingerprints, limits of what is read, derived contracts |
| F Security | `security.*` and every place that asks who is calling | tokens, certificates, roles, the way around the gateway |
| G RSA | `rsa`, `rsa.config`, `rsa.topology`, `rsa.discovery.*` | several nodes, derived configuration, import and export while things change |
| H Tags and conditions | `tags.*`, `conditions.*` | their own state, facade, OCL from outside, change streams |
| I TypeScript | `ddsr-ts-client` | same behaviour as Java, timers and sockets left open |
| J Delivery | bnd libraries, m2t templates, image, workflows, harness | what a user of the project receives |

Left out: generated code (`src-gen`, generated TypeScript), except that it
matches its source; the demos; `services.telemetry`, which is not built at
the moment. `telemetry.rest` belongs to block B.

## 3. Starting conditions and baseline

| | How |
|---|---|
| All tests green | full build, vitest, RSA TCK, host and container harness |
| Documentation matches the code | block reviewers note every difference |
| Load | `itest/load/run-load.sh`, Jersey and SJRWS, 1 and 16 callers |
| Memory, threads, start | broker, provider and consumer: RSS, heap after GC, threads by name, classes, time to the first call |
| Counted per call | allocation, thread switches, service lookups, parsers made (S-6) |
| Build | duration, warnings, test coverage |

## 4. Checks

### 4.1 Code

| ID | Check | How |
|---|---|---|
| E-1 | No dead code, unused parameters, comments that say nothing | reading, compiler warnings |
| E-2 | Nothing is done per call that is needed once: service lookups, factories, parsers, regular expressions, reflection. The JSON provider and the XML parser were two such cases (#428) | follow one call on each transport, profile, S-6 |
| E-3 | One change causes one rebuild, one event and one announcement | count `service.changecount`, activations and broker events per change |
| E-4 | Little duplicated code, above all between REST and messaging, generic and RSA distribution, Java and TypeScript | PMD CPD, reading |
| E-5 | A class has one task, and the core does not depend on a transport | package dependencies |
| E-6 | No exception disappears; every message names cause, consequence and remedy | every `catch`, every `throw`, every `.catch(` |

### 4.2 Resources and lifecycle

| ID | Check | How |
|---|---|---|
| E-10 | Everything taken is given back, also after an error: services, prototype instances, streams, links, threads, timers, clients | pairs of get and release, D-1 to D-6 |
| E-11 | A component starts once, in any order of its partners and its configuration | count activations over shuffled start orders |
| E-12 | Every thread has a reason and an end, and a name that says whose it is | list of threads idle and under load |
| E-13 | Memory has a bound: per call, per receiver, per session, per contract and in all | calculate from the limits, then run with a small heap |
| E-14 | What the broker holds shrinks again: catalog versions, models, sessions, tombstones, tags, liveness file | register and withdraw thousands, compare |

### 4.3 Concurrency

| ID | Check | How |
|---|---|---|
| E-20 | Every shared field is immutable, volatile with one writer, or guarded by one lock | table of all mutable fields |
| E-21 | No foreign code and no framework call under a lock. Known cases: `ImportWhatIsAskedFor`, `SharedLinks` (#427), `GenericRestDistribution` | read every lock; start and stop in a loop with a watchdog |
| E-22 | No wait without a limit, no pinned carrier thread | every `await`, `join`, `get`; JFR events of virtual threads |
| E-23 | Check and act are one step | every limit, counter and `containsKey` |
| E-25 | A call that is running when its payload model, implementation or resource set goes ends properly | take each away in the middle of a call |
| E-24 | The order of events holds: registered, modified, unregistered, across snapshot and reconnect | shuffled interleavings with a seed |

### 4.4 Promises under failure

The promises first, then the test that tries to break each one.

| ID | Promise | How |
|---|---|---|
| E-30 | A registration is found, or the provider knows it was refused | model-based test with a seed |
| E-31 | A consumer that was cut off ends with the same picture as one that was not | compare both after random breaks |
| E-32 | A provider that dies is gone after the promised time, and one that lives never is, across a broker restart and a clock that jumps | kill, freeze, move the clock |
| E-33 | Every call ends: result, declared error or failure, never hanging, on REST, MQTT and AMQP | bookkeeping of numbered calls, proxy that cuts, delays and halves connections |
| E-34 | A call is not carried out twice without the caller being able to know | the provider counts numbered calls while connections break |
| E-35 | A stream ends with all its values or with a reason | numbered values, breaks at random places, both languages |
| E-36 | A broadcast follows its overflow policy, and a slow receiver harms nobody else | receivers of different speed |
| E-37 | What the broker stores survives a kill at any moment | `kill -9` in a loop while it writes, then load |

### 4.5 Security

Checked against the OWASP Top 10 and ASVS; each entry says what was tried.

| ID | Check | How |
|---|---|---|
| E-40 | Names from outside cannot leave their place: headers, channels and routing keys, wildcards, paths, file names, LDAP filters, log lines | contracts, consumers, tags and conditions with hostile names |
| E-41 | Documents are bounded in size, depth, number of roots, numbers and references; no class is loaded and no URL fetched by a name from outside | hostile XMI, JSON, protobuf and Ecore |
| E-42 | OCL and regular expressions from outside have a bound in time and memory | expressions built to be expensive |
| E-43 | Nobody can fill the broker: sessions, contracts, models, tags, reports, streams, half-read and never-ending requests | one caller of each role tries |
| E-44 | A client bounds what a provider or a broker sends it | hostile server and hostile client on raw sockets: stop in the middle of a header, a body or a chunk, trickle, never read. In SJRWS this found most leaks and missing limits |
| E-45 | Every operation asks for its role, on every way to it: REST, messaging, local, RSA, facade, while the configuration changes | matrix of operation, way and caller |
| E-46 | A name belongs to one owner: provider, session, reply channel, report | second caller tries to take it over |
| E-47 | Tokens: algorithm, audience, expiry, clock skew, key change; no token reaches a host it is not for | crafted tokens, redirect, changed registration |
| E-48 | Certificates and host names are checked, and an insecure setting has to be chosen | wrong host, wrong CA, expired |
| E-49 | No secret in service properties, logs, error answers, snapshots or images | search in the output of all harness runs |
| E-50 | Supply chain: dependencies, SBOM, rights and pinned actions of the workflows | Trivy, Scorecard, reading |

### 4.6 Both languages, all ways

| ID | Check | How |
|---|---|---|
| E-55 | Java and TypeScript give the same result for the same input: fingerprints, envelopes, values, errors, placement | shared cases, generated at random, run through both |
| E-56 | Every kind of value survives every way: REST, MQTT, AMQP, local; one, many, none, `null`, large, special characters, border values | matrix, generated |
| E-57 | A local call behaves like a remote one | the same matrix, local against REST |
| E-58 | Jersey and SJRWS behave the same, also without an `Accept` header, for `@Produces` without a type, and for refused requests | the same requests to both |
| E-59 | Different versions work together: client and broker of the last snapshot against the current one | harness with mixed versions |

### 4.7 Interfaces and OSGi

| ID | Check | How |
|---|---|---|
| E-60 | Exported is what others need, and nothing internal shows in it | list of exported packages with a reason |
| E-61 | Import ranges fit, and nothing optional fails later | manifests, start with the smallest set of bundles |
| E-62 | Every bundle can be stopped, updated and started, under load, with nothing left behind | D-2 for each bundle |
| E-63 | Two brokers, several nodes and several distributions in one framework do not disturb each other | tests |
| E-64 | Felix and Equinox | OSGi tests on both |
| E-65 | Every setting exists in the code, is described, and says so when it is wrong | compare metatype, documentation and environment variables; start with each one broken |

### 4.8 Specification, tests, operation, formalities

| ID | Check | How |
|---|---|---|
| E-70 | Remote Services and Remote Service Admin: every "must" is met or listed as a difference; every excluded TCK test has a reason | list |
| E-71 | CloudEvents, W3C trace context, SSE: as their specifications say | foreign clients: `curl`, an official CloudEvents SDK, a browser |
| E-72 | The tests find mistakes | PIT for fingerprints, dispatch, liveness, roles |
| E-73 | Error branches are covered, or it says why not | JaCoCo |
| E-74 | No test depends on time or luck: 45 places in the tests sleep | 60 to 200 repetitions with CPU load beside them. Nearly every race in SJRWS showed only this way, one of them in every seventh run |
| E-76 | What others learned over years | the tests and issues of osgitech.rest, Jersey, Aries RSA and ECF as a list of scenarios |
| E-75 | Input nobody thought of | Jazzer for XMI, envelopes, placement, filters |
| E-80 | Logs: right level, no flood while something stays broken, understandable without the source | broker away for ten minutes, count lines |
| E-81 | Full disk, no free files, taken port, expired certificate, broker or issuer missing at start: it goes on or says why not | each one on purpose |
| E-82 | What the runtime services and gauges show is true | compare with the bookkeeping of a load run |
| E-83 | It runs on a Raspberry Pi for hours without growing | the long run of the portal |
| E-90 | Headers, licences, notice, dash list, `SECURITY.md`, changelog, release dry run without snapshots | tools, dry run |
| E-91 | Every example of the documentation works, from an empty workspace, with the published libraries | follow `GETTING_STARTED.md` and `BND_LIBRARIES.md` literally |
| E-92 | Generated code of the templates compiles and does what the generic way does | the same calls to both |

## 5. Load

By hand, never in the CI: `./gradlew …examples.rsa.load:loadTest` for calls
between two nodes, `itest/load/run-broker.sh` for the broker alone (S-1, S-2,
S-5, S-8). At least three rounds, variants alternating, median
and range. Every call carries a number, and at the end sent, answered, failed
and refused have to add up. Every run has a time limit and takes a thread dump
when it reaches it, and the open sockets with their unread bytes. A script touches only containers that carry its own name
prefix.

| ID | Scenario | Measured |
|---|---|---|
| S-1 | Many contracts, implementations and consumers: 100, 1000, 5000 | lookup, snapshot, memory, start of the broker with this state |
| S-2 | Many changes: 100 registrations per second with 200 listeners | delay of an event, cost of the snapshot file |
| S-3 | Calls over REST, MQTT, AMQP and local, 1, 16 and 128 callers | rate, p50, p99, CPU, allocation |
| S-4 | Streams and broadcasts, one fast source, many receivers | rate, memory, effect of a slow one |
| S-5 | Everyone at once: the broker restarts with 200 nodes connected | time until all are back, peak load |
| S-6 | Counting tests in the CI: allocation, service lookups, parsers, threads per call | fixed expectations |
| S-7 | Small: 256 MB and half a core; Raspberry Pi | the same as S-3 |
| S-9 | Narrow: messaging with a small window and a small buffer (30), streams beside single calls. This setup found the most in Gecko Messaging | losses, hanging calls, rate |
| S-8 | Beyond the limit | quick refusal, and normal work afterwards |

### Result

Calls between two Java nodes over RSA and REST (S-3 in part, S-4 streams),
Jersey on Java 21, variants alternating, compared with the state before the
review; answers per second:

| Call | Callers | Before | After |
|---|---|---|---|
| a small `POST`, two rounds | 1 | 632–697 | 554–634 |
| | 16 | 2276–2449 | 2096–2172 |
| a model object, two rounds | 1 | 539–692 | 532–581 |
| | 16 | 1896–2056 | 1704–2073 |
| a list of models as the answer, three rounds | 16 | 1221–1373 | 1461–1593 |
| a stream of 1000 values, three rounds | 16 | 98–106 | 105–107 |

The first run found what no functional test had shown. Sending a `POST` only
once had halved the rate of small calls, and one call in some thousand failed,
because the provider did not read the end of a body it had no use for. The
first is solved by a JVM option ([Transports](TRANSPORTS.md)), without which
small calls stay at that half; the second at the provider.

The broker alone (S-1, S-2, S-5, S-8), one run, two cores and 512 MB heap,
the state on a RAM disk:

| | 100 contracts | 1000 | 2000 |
|---|---|---|---|
| contracts and implementations accepted per second | 105 | 69 | 30 |
| lookups per second, 16 callers | 1389 | 2103 | 2170 |
| heap after GC | 33 MB | 36 MB | 40 MB |
| ready again after a restart | 6.8 s | 5.6 s | 7.1 s |

- 100 registrations per second before 200 listeners, with 2000 contracts
  there: all 200 000 events were heard, but the changes queued and took 58 s
  instead of 10.
- The broker restarts with 200 nodes connected: all were back 13.5 s after
  the break.
- 1000 callers at once: 3400 lookups per second, none failed, and a single
  caller afterwards was served as before.

Lookups do not depend on the size, changes do: each one writes the whole
state, about 20 µs per contract with its implementation on this machine.
That is what makes a change certain ([Architecture](ARCHITECTURE.md)), and it
is enough for some hundred contracts. See
[Deployment](DEPLOYMENT.md#how-many-contracts).

## 6. Coming and going

Under load, order and moment at random with a printed seed, two different
numbers of rounds: what stays the same is a cache, what grows is a leak.

| ID | What comes and goes |
|---|---|
| D-1 | services and their configurations |
| D-2 | bundles: stop, update, start |
| D-3 | the broker, the messaging broker, the token issuer, the Model Atlas |
| D-4 | providers and consumers, orderly and killed |
| D-5 | RSA nodes in one framework |
| D-6 | calls and streams, given up in the middle |

Compared before and after: threads, heap after GC, class loaders of stopped
bundles, registered and used services, open files, runtime DTOs, and what is
left at the broker and at the messaging broker. The calls of bystanders are
counted: none may be lost.

A short version of D-1, D-2 and D-5 runs in the build
(`ComingAndGoingTest`), the long one by hand with
`FENNEC_DYNAMICS_ROUNDS=1500`. D-3, D-4 and D-6 are scenarios of the two
harnesses.

1500 rounds with four nodes, their role configurations, six bundles and those
who wait for a service left as many services as before and no configuration, no
more threads, and 60 KB more heap. They found one mistake: a node that started
while another one went could give up, because it looked at a configuration
that had just been deleted. It comes up now.

## 7. Findings

Each block had a reviewer of its own, who did not know our reasons, and
then an author who wrote the fixes. Nearly every finding of severity *high* was
shown by a test before it was fixed; a test for the fix is in the build.

| Block | Findings | high | medium | low |
|---|---|---|---|---|
| A Broker | 25 | 13 | 9 | 3 |
| B REST provider | 33 | 12 | 18 | 3 |
| C Client | 45 | 16 | 22 | 7 |
| D Messaging | 33 | 16 | 14 | 3 |
| E Contract and wire | 32 | 11 | 15 | 6 |
| F Security | 23 | 7 | 12 | 4 |
| G RSA | 36 | 11 | 20 | 5 |
| H Tags and conditions | 22 | 5 | 10 | 7 |
| I TypeScript | 33 | 18 | 13 | 2 |
| J Delivery | 35 | 4 | 24 | 7 |

What was wrong most often, and what holds now:

- **State that was half written.** A change at the broker is stored whole or
  did not happen; a damaged file is put aside, not overwritten.
- **Interruptions that nobody noticed.** A consumer that was cut off ends
  with the same picture as one that was not, changes included.
- **Calls carried out twice.** A call is repeated only when it surely did
  not arrive or may be repeated by its nature.
- **Waiting without an end.** Requests, answers, streams, broker calls and
  event streams have a limit, each with a setting.
- **Growth without an end.** What is kept per caller, contract, tag,
  condition and stream has a bound.
- **Foreign code under a lock, or on a thread that others need.**
- **Values that changed on their way**: numbers out of range, `byte[]`,
  lists of models, empty against none, Java against TypeScript.
- **Checks in the build that could not fail**, among them a filter that hid
  nearly every error of bnd.

A finding that concerns security is not described here before a release
contains its fix.

### Not fixed, with the reason

| What | Reason |
|---|---|
| An answer that comes late is lost when the whiteboard reloads the application in the meantime | Jersey answers nothing through a replaced application; it is logged |
| A request that names a payload model without a fingerprint gets the version handed in last | refusing it would break consumers that pin nothing |
| Whether a message is delivered `AT_MOST_ONCE` by choice or by default does not show in the im1 | both forms would move the im1 of what exists |
| The content of a model object in a property is not part of the im1 | there is no text both languages would write alike; see [Fingerprints](FINGERPRINTS.md) |
| A contract added or removed does not evaluate a condition anew | the broker has no event for it; documented in [Conditions](CONDITIONS.md) |
| The filter of a service listener is not applied | the same in both languages, documented |

## 8. Second wave

- **Copied code** of the transports is written once, and a node without
  Jakarta REST can check tokens (`security.rest` is a bundle of its own).
- **One framework per library list** has to come up; it found a list that did
  not resolve alone.
- **A dry run of the release** ([Deployment](DEPLOYMENT.md)) found that every
  javadoc jar was empty.
- **Mutation tests** of the fingerprints, the token check, the call guard, the
  dispatcher, the codec and the broker core. What survived and mattered has a
  test now, above all that a modification is taken back when it cannot be
  saved. What still survives is a text, a log line or a second check of the
  same thing. The tool is not part of the build: it needs an hour of a whole
  machine and its result has to be read by a person.
- **Fuzzing** of the readers for XMI, Ecore and CloudEvents, Java and
  TypeScript, with some four million damaged documents. A broken document is
  refused as malformed now, whatever it breaks; before, some came out as a
  failure of the receiver. A small run with a fixed seed is in the build.
- **Every test repeated** on three cores with six at a time, Java four times
  and TypeScript six times on two: none failed.
- **A node listens where it is told.** The setting for the interface had no
  effect, because Felix calls it `org.apache.felix.http.host`.

## 9. Not checked

- Equinox (E-64), and the tests and issues of other projects as a list of
  scenarios (E-76).
- S-7, the small device, with this state.
- The second opinion of a person on architecture and the findings of
  severity *high*.
