/********************************************************************
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Data In Motion Consulting - initial implementation
 ********************************************************************/
package org.eclipse.fennec.services.examples.rsa.load;

import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.examples.model.ddsrexample.AddressBook;
import org.eclipse.fennec.services.examples.model.ddsrexample.Person;
import org.eclipse.fennec.services.examples.rsa.load.api.Workload;

/**
 * A closed loop: each caller sends its next call when it has the answer to
 * the one before. Every answer is checked, a wrong one counts as an error.
 *
 * <p>Prints one line per measurement, tab separated: {@code LOAD}, the
 * call, the callers, the answers, answers per second, errors, then the
 * median, the 95th and 99th percentile and the longest time in
 * microseconds.
 */
class Load {

	private static final Logger LOG = Logger.getLogger(Load.class.getName());

	private static final int BOOK = 200;

	private static final int STREAM = 1000;

	private final Workload workload;

	private final Consumer<String> out;

	/** The calls to measure; all of them when none is named. */
	private final List<String> calls = Arrays.stream(System.getenv().getOrDefault("LOAD_CALLS", "").split(","))
			.filter(Predicate.not(String::isBlank)).toList();

	private final int warmupSeconds = seconds("LOAD_WARMUP_SECONDS", 4);

	private final int measuredSeconds = seconds("LOAD_SECONDS", 6);

	private final int[] callers = Arrays.stream(System.getenv().getOrDefault("LOAD_CALLERS", "1,16").split(","))
			.mapToInt(Integer::parseInt).toArray();

	Load(Workload workload, Consumer<String> out) {
		this.workload = workload;
		this.out = out;
	}

	private static int seconds(String name, int otherwise) {
		return Integer.parseInt(System.getenv().getOrDefault(name, String.valueOf(otherwise)));
	}

	void run() throws Exception {
		out.accept("LOAD\tFIRST\t" + first());
		Person person = WorkloadImpl.personOf(7);
		AddressBook book = WorkloadImpl.bookOf(BOOK);
		measure("add", () -> workload.add(20, 22) == 42);
		measure("person", () -> EcoreUtil.equals(person, workload.person(EcoreUtil.copy(person))));
		measure("book-down", () -> workload.book(BOOK).getPersons().size() == BOOK);
		measure("book-up", () -> workload.size(EcoreUtil.copy(book)) == BOOK);
		measure("stream-" + STREAM, () -> workload.numbers(STREAM).count().getValue() == STREAM);
		out.accept("LOAD\tDONE");
	}

	/** What the very first call costs, in microseconds: connections, classes, everything. */
	private long first() {
		long before = System.nanoTime();
		workload.add(1, 1);
		return (System.nanoTime() - before) / 1000;
	}

	private void measure(String name, Callable<Boolean> call) throws Exception {
		if (!calls.isEmpty() && !calls.contains(name)) {
			return;
		}
		for (int count : callers) {
			loop(call, count, warmupSeconds);
			// Whoever reads along takes the processes' CPU time here.
			out.accept("LOAD\tWARM");
			Thread.sleep(200);
			Result result = loop(call, count, measuredSeconds);
			long[] times = result.times;
			out.accept(String.format(Locale.ROOT, "LOAD\t%s\t%d\t%d\t%.1f\t%d\t%d\t%d\t%d\t%d", name, count,
					times.length, times.length / result.seconds, result.errors, at(times, 50), at(times, 95), at(times, 99), at(times, 100)));
		}
	}

	private static long at(long[] sorted, int percent) {
		return sorted.length == 0 ? -1 : sorted[Math.min(sorted.length - 1, sorted.length * percent / 100)] / 1000;
	}

	private record Result(long[] times, long errors, double seconds) {
	}

	private Result loop(Callable<Boolean> call, int count, int seconds) throws Exception {
		CountDownLatch go = new CountDownLatch(1);
		try (ExecutorService threads = Executors.newFixedThreadPool(count)) {
			List<Future<Result>> results = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				results.add(threads.submit(() -> caller(call, go, seconds)));
			}
			long start = System.nanoTime();
			go.countDown();
			long errors = 0;
			List<long[]> all = new ArrayList<>();
			for (Future<Result> result : results) {
				all.add(result.get().times);
				errors += result.get().errors;
			}
			double elapsed = (System.nanoTime() - start) / 1e9;
			return new Result(all.stream().flatMapToLong(Arrays::stream).sorted().toArray(), errors, elapsed);
		}
	}

	private Result caller(Callable<Boolean> call, CountDownLatch go, int seconds) throws InterruptedException {
		long[] times = new long[1 << 14];
		int done = 0;
		long errors = 0;
		go.await();
		long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
		for (long now = System.nanoTime(); now < end;) {
			boolean right = false;
			try {
				right = call.call();
				if (!right) {
					LOG.warning("a wrong answer");
				}
			} catch (Exception failed) {
				if (errors < 3) {
					LOG.log(Level.WARNING, "a call failed", failed);
				}
			}
			long after = System.nanoTime();
			if (right) {
				if (done == times.length) {
					times = Arrays.copyOf(times, done * 2);
				}
				times[done++] = after - now;
			} else {
				errors++;
			}
			now = after;
		}
		return new Result(Arrays.copyOf(times, done), errors, seconds);
	}
}
