/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Load on the broker alone, spoken over HTTP so that no client of ours hides
 * what the broker does. One phase per start, see {@code run-broker.sh}:
 *
 * <pre>
 * fill from to            registers contracts and implementations
 * look count              looks implementations up and lists the catalog
 * change listeners rate seconds   registers and withdraws while listeners listen
 * nodes count seconds     nodes that keep a stream open and come back when it breaks
 * flood callers seconds   more lookups at once than the broker serves
 * </pre>
 */
public class BrokerLoad {

	private static final Pattern NAME = Pattern.compile("n(\\d+)-(\\d+)");
	private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(Duration.ofSeconds(5)).build();
	private static String broker;

	public static void main(String[] args) throws Exception {
		broker = args[0];
		switch (args[1]) {
		case "fill" -> fill(number(args[2]), number(args[3]));
		case "look" -> look(number(args[2]));
		case "change" -> change(number(args[2]), number(args[3]), number(args[4]));
		case "nodes" -> nodes(number(args[2]), number(args[3]));
		case "flood" -> flood(number(args[2]), number(args[3]));
		default -> throw new IllegalArgumentException(args[1]);
		}
		System.exit(0);
	}

	// ------------------------------------------------------------------

	private static void fill(int from, int to) throws Exception {
		Times times = new Times(2 * (to - from));
		long start = System.nanoTime();
		each(from, to, 8, i -> {
			times.time(() -> require(send("POST", "/catalog", contract("Load" + i)), i));
			times.time(() -> require(send("POST", "/implementations", implementation("Load" + i, "impl-" + i)), i));
		});
		say("fill %d..%d: %.0f documents/s, %s", from, to, 2e9 * (to - from) / (System.nanoTime() - start), times);
	}

	private static void look(int known) throws Exception {
		Times lookups = new Times(4000);
		long start = System.nanoTime();
		each(0, 4000, 16, i -> lookups.time(() -> {
			String answer = send("GET", "/references?interface=Load" + (i * 7919L % known), null);
			if (!answer.contains("impl-")) {
				throw new IllegalStateException("nothing found: " + answer);
			}
		}));
		say("lookups among %d: %.0f/s, %s", known, 4e12 / (System.nanoTime() - start), lookups);
		start = System.nanoTime();
		int size = send("GET", "/catalog", null).length();
		say("the whole catalog: %d KB in %d ms", size / 1024, (System.nanoTime() - start) / 1_000_000);
	}

	private static void change(int listeners, int rate, int seconds) throws Exception {
		require(send("POST", "/catalog", contract("Changing")), 0);
		int changes = rate * seconds;
		AtomicLongArray sent = new AtomicLongArray(changes);
		Times delays = new Times(changes * listeners);
		AtomicInteger connected = new AtomicInteger();
		AtomicBoolean stopped = new AtomicBoolean();
		ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
		for (int i = 0; i < listeners; i++) {
			threads.submit(() -> {
				listen(stopped, connected::incrementAndGet, line -> heard(line, sent, delays));
				return null;
			});
		}
		until(() -> connected.get() == listeners, 30);
		Times publishing = new Times(changes);
		long start = System.nanoTime();
		Semaphore open = new Semaphore(0);
		for (int i = 0; i < changes; i++) {
			long due = start + i * 1_000_000_000L / rate;
			Thread.sleep(Duration.ofNanos(Math.max(0, due - System.nanoTime())));
			int number = i;
			threads.submit(() -> {
				try {
					String document = implementation("Changing", "n" + number + "-0");
					sent.set(number, System.nanoTime());
					publishing.time(() -> require(send("POST", "/implementations", document), number));
					require(send("POST", "/implementations/withdraw", document), number);
				} catch (Exception e) {
					say("change %d failed: %s", number, e);
				} finally {
					open.release();
				}
			});
		}
		open.acquire(changes);
		double took = (System.nanoTime() - start) / 1e9;
		until(() -> delays.count() >= changes * listeners, 20);
		stopped.set(true);
		say("%d changes in %.1f s (asked for %d s) before %d listeners: publish %s", changes, took, seconds, listeners,
				publishing);
		say("events: %d of %d heard, delay %s", delays.count(), changes * listeners, delays);
	}

	private static void heard(String line, AtomicLongArray sent, Times delays) {
		Matcher name = NAME.matcher(line);
		if (!line.contains("UNREGISTERING") && name.find()) {
			delays.add(System.nanoTime() - sent.get(Integer.parseInt(name.group(1))));
		}
	}

	/** Each node holds an event stream; where it breaks it comes back, looks up and says so. */
	private static void nodes(int count, int seconds) throws Exception {
		AtomicBoolean stopped = new AtomicBoolean();
		AtomicInteger there = new AtomicInteger();
		AtomicLong lost = new AtomicLong();
		AtomicLong tries = new AtomicLong();
		Map<Integer, Long> back = new ConcurrentHashMap<>();
		for (int i = 0; i < count; i++) {
			int node = i;
			Thread.ofVirtual().start(() -> {
				long wait = 1000;
				while (!stopped.get()) {
					boolean[] up = new boolean[1];
					try {
						tries.incrementAndGet();
						listen(stopped, () -> {
							send("GET", "/references?interface=Load" + node, null);
							up[0] = true;
							there.incrementAndGet();
							back.put(node, System.nanoTime());
						}, line -> { });
					} catch (Exception e) {
						// the broker is away
					}
					if (up[0]) {
						there.decrementAndGet();
						lost.compareAndSet(0, System.nanoTime());
						wait = 1000;
					}
					sleep(wait / 2 + (long) (Math.random() * wait / 2));
					wait = Math.min(30_000, wait * 2);
				}
			});
		}
		until(() -> there.get() == count, 60);
		say("NODES %d connected", there.get());
		until(() -> lost.get() != 0, seconds);
		back.clear();
		until(() -> there.get() == 0, 20);
		back.clear();
		tries.set(0);
		until(() -> there.get() == count, seconds);
		long first = back.values().stream().mapToLong(Long::longValue).min().orElse(0);
		long last = back.values().stream().mapToLong(Long::longValue).max().orElse(0);
		say("%d of %d nodes are back after %d tries: the first %.1f s after the break, the last %.1f s later",
				there.get(), count, tries.get(), (first - lost.get()) / 1e9, (last - first) / 1e9);
		stopped.set(true);
	}

	private static void flood(int callers, int seconds) throws Exception {
		Times before = quiet();
		Map<String, AtomicInteger> answers = new ConcurrentHashMap<>();
		Times times = new Times(5_000_000);
		long end = System.nanoTime() + seconds * 1_000_000_000L;
		each(0, callers, callers, i -> {
			while (System.nanoTime() < end) {
				long start = System.nanoTime();
				String what;
				try {
					what = String.valueOf(HTTP.send(request("GET", "/references?interface=Load1", null),
							BodyHandlers.ofByteArray()).statusCode());
				} catch (Exception e) {
					what = e.getClass().getSimpleName();
				}
				times.add(System.nanoTime() - start);
				answers.computeIfAbsent(what, key -> new AtomicInteger()).incrementAndGet();
			}
		});
		say("flood of %d callers for %d s: %s, %s", callers, seconds, answers, times);
		say("a single caller before: %s", before);
		say("a single caller afterwards: %s", quiet());
	}

	private static Times quiet() throws Exception {
		Times times = new Times(300);
		for (int i = 0; i < 300; i++) {
			times.time(() -> send("GET", "/references?interface=Load1", null));
		}
		return times;
	}

	// ------------------------------------------------------------------

	private interface Step {
		void run() throws Exception;
	}

	private interface Numbered {
		void run(int number) throws Exception;
	}

	private interface Line {
		void read(String line);
	}

	private interface Condition {
		boolean holds();
	}

	private static void listen(AtomicBoolean stopped, Step connected, Line each) throws Exception {
		var answer = HTTP.send(HttpRequest.newBuilder(URI.create(broker + "/events")).header("Accept", "text/event-stream")
				.build(), BodyHandlers.ofInputStream());
		try (BufferedReader lines = new BufferedReader(new InputStreamReader(answer.body()))) {
			if (answer.statusCode() != 200) {
				throw new IllegalStateException("events answered " + answer.statusCode());
			}
			for (String line = lines.readLine(); line != null && !stopped.get(); line = lines.readLine()) {
				if (connected != null) {
					connected.run();
					connected = null;
				}
				each.read(line);
			}
		}
	}

	private static HttpRequest request(String method, String path, String body) {
		return HttpRequest.newBuilder(URI.create(broker + path)).timeout(Duration.ofSeconds(60))
				.header("Content-Type", "application/xmi").header("Accept", "application/xmi")
				.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
						: HttpRequest.BodyPublishers.ofString(body))
				.build();
	}

	private static String send(String method, String path, String body) throws Exception {
		var answer = HTTP.send(request(method, path, body), BodyHandlers.ofString());
		if (answer.statusCode() >= 300) {
			throw new IllegalStateException(method + " " + path + " answered " + answer.statusCode() + " " + answer.body());
		}
		return answer.body();
	}

	private static void require(String diagnostic, int number) {
		if (diagnostic.contains("severity=\"ERROR\"")) {
			throw new IllegalStateException(number + ": " + diagnostic);
		}
	}

	private static void each(int from, int to, int atOnce, Numbered step) throws Exception {
		AtomicInteger next = new AtomicInteger(from);
		AtomicInteger failed = new AtomicInteger();
		try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
			for (int t = 0; t < atOnce; t++) {
				threads.submit(() -> {
					for (int i = next.getAndIncrement(); i < to; i = next.getAndIncrement()) {
						try {
							step.run(i);
						} catch (Exception e) {
							if (failed.incrementAndGet() == 1) {
								say("the first failure: %s", e);
							}
						}
					}
				});
			}
		}
		if (failed.get() > 0) {
			say("FAILED: %d", failed.get());
		}
	}

	private static void until(Condition condition, int seconds) {
		long end = System.nanoTime() + seconds * 1_000_000_000L;
		while (!condition.holds() && System.nanoTime() < end) {
			sleep(20);
		}
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static int number(String text) {
		return Integer.parseInt(text);
	}

	private static void say(String text, Object... values) {
		System.out.println(String.format(java.util.Locale.ROOT, text, values));
	}

	/** Durations, and what is said of them. */
	private static final class Times {

		private final AtomicLongArray nanos;
		private final AtomicInteger count = new AtomicInteger();

		Times(int most) {
			nanos = new AtomicLongArray(most);
		}

		void time(Step step) throws Exception {
			long start = System.nanoTime();
			step.run();
			add(System.nanoTime() - start);
		}

		void add(long duration) {
			int at = count.getAndIncrement();
			if (at < nanos.length()) {
				nanos.set(at, duration);
			}
		}

		int count() {
			return count.get();
		}

		@Override
		public String toString() {
			long[] sorted = new long[Math.min(count.get(), nanos.length())];
			Arrays.setAll(sorted, nanos::get);
			Arrays.sort(sorted);
			return sorted.length == 0 ? "nothing measured"
					: String.format(java.util.Locale.ROOT, "median %.1f ms, p99 %.1f ms, longest %.1f ms",
							sorted[sorted.length / 2] / 1e6, sorted[(int) (sorted.length * 0.99)] / 1e6,
							sorted[sorted.length - 1] / 1e6);
		}
	}

	// ------------------------------------------------------------------

	private static final String HEAD = """
			<?xml version="1.0" encoding="UTF-8"?>
			<xmi:XMI xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" \
			xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" \
			xmlns:services="http://eclipse.org/fennec/services/1.0">
			""";

	private static String slots(String element, String name) {
		return "<" + element + " name=\"" + name + "\" version=\"1.0.0\" description=\"a contract of the load test\">"
				+ "<operations name=\"charge\"><parameters name=\"amount\" type=\"double\"/>"
				+ "<parameters name=\"currency\" index=\"1\" type=\"string\" optional=\"true\"/>"
				+ "<returnValue name=\"result\" type=\"double\"/></operations></" + element + ">";
	}

	private static String contract(String name) {
		return slots("services:ServiceInterface", name).replace("<services:ServiceInterface ",
				"<?xml version=\"1.0\" encoding=\"UTF-8\"?><services:ServiceInterface xmi:version=\"2.0\""
						+ " xmlns:xmi=\"http://www.omg.org/XMI\" xmlns:services=\"http://eclipse.org/fennec/services/1.0\" ");
	}

	private static String implementation(String contract, String name) {
		return HEAD + "<services:ServiceProvider name=\"" + name + "\" version=\"1.0.0\"><implementations name=\"" + name
				+ "\" version=\"1.0.0\" implementationId=\"" + name + "\" serviceInterfaces=\"/1\">"
				+ "<flavors xsi:type=\"services:RestFlavor\" name=\"rest\" host=\"http://localhost:9\" basePath=\"/load\">"
				+ "<operationFlavors xsi:type=\"services:RestOperationFlavor\" name=\"charge\" method=\"POST\""
				+ " path=\"/charge\" operation=\"/1/@operations.0\"/></flavors></implementations></services:ServiceProvider>"
				+ slots("services:ServiceInterface", contract) + "</xmi:XMI>";
	}
}
