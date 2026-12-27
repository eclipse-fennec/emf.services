# RSA load test

Measures calls between two Java nodes: one exports a service over Remote
Service Admin with the REST flavor, the other calls it as an ordinary OSGi
service. The broker only introduces the two and gets no load.

```bash
./gradlew :org.eclipse.fennec.services.examples.rsa.load:loadTest
```

It needs podman and takes about two minutes. **No build and no workflow
runs it**: the numbers belong to the machine they were taken on, and a
shared CI runner gives different ones every time. Run it by hand before
and after a change that could make calls slower or faster.

## What is called

| Call | What it stands for |
| --- | --- |
| `add` | the smallest call: two numbers there, one back |
| `person` | a small model object, there and back |
| `book-down` | an address book of 200 persons as the answer |
| `book-up` | the same book as the argument |
| `stream-1000` | a stream of 1000 numbers, counted as one answer |

Each of them with 1 and with 16 callers in a closed loop: a caller sends
its next call when it has the answer to the one before. Every answer is
checked.

## What it prints

Tab separated, also in `generated/load/results.tsv`: label, call, callers,
answers, **answers per second**, errors, median, 95th and 99th percentile and
longest time in µs, **CPU µs per answer of the provider** and of the caller.

Compare answers per second and CPU per answer. The provider runs with a
fixed share of the CPU, so under full load the high percentiles mostly show
that limit at work. The smallest call spread by a third between runs, the
others by about 10 %; a smaller difference says nothing. To compare two
variants, run them alternating and three times each.

## Settings

| Variable | Default | |
| --- | --- | --- |
| `LOAD_CALLERS` | `1,16` | callers, one measurement each |
| `LOAD_CALLS` | all | the calls to measure, for example `add,stream-1000` |
| `LOAD_WARMUP_SECONDS`, `LOAD_SECONDS` | `4`, `6` | per measurement |
| `LOAD_PROVIDER_CPUS`, `LOAD_DRIVER_CPUS` | `1.5`, `4` | CPU share of each node |
| `LOAD_JVM` | `-Xmx512m` | options of both nodes |
| `LOAD_JAVA_IMAGE` | `eclipse-temurin:21-jre-noble` | the Java both run on |
| `LOAD_BROKER_PORT`, `LOAD_HTTP_PORT` | `18887`, `19095` | ports on this host |
| `LOAD_LOGS` | | a directory for the logs of the containers |

`itest/load/run-load.sh <label> <broker.jar or image> <directory with load-*.jar>`
runs it with other jars, for example those of another branch.
