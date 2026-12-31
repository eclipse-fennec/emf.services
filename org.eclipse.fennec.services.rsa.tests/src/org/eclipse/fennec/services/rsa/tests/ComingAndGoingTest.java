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
package org.eclipse.fennec.services.rsa.tests;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.eclipse.fennec.services.client.DdsrClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.cm.ConfigurationEvent;
import org.osgi.service.cm.ConfigurationListener;
import org.osgi.service.cm.ManagedService;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.annotation.InjectService;
import org.osgi.test.junit5.context.BundleContextExtension;
import org.osgi.test.junit5.service.ServiceExtension;

/**
 * Nodes, their configurations, their bundles and those who wait for a remote
 * service come and go in an order made up by a seed (docs/REVIEW.md, section
 * 6). Afterwards as much is there as before, after few rounds and after many:
 * what stays the same is a cache, what grows is a leak.
 *
 * <p>The build runs the short version. {@code FENNEC_DYNAMICS_ROUNDS=2000}
 * runs the long one, {@code FENNEC_DYNAMICS_SEED} repeats an order.
 */
@ExtendWith(BundleContextExtension.class)
@ExtendWith(ServiceExtension.class)
class ComingAndGoingTest {

	private static final String CONSUMER = "org.eclipse.fennec.services.rsa.consumer";

	/** Each of them takes other parts of a node with it. */
	private static final List<String> BUNDLES = List.of("org.eclipse.fennec.services.client.messaging",
			"org.eclipse.fennec.services.client.rest", "org.eclipse.fennec.services.rsa",
			"org.eclipse.fennec.services.rsa.config", "org.eclipse.fennec.services.rsa.topology",
			"org.eclipse.fennec.conditions.client");

	/** A configuration nobody uses: its event says that those before it were delivered. */
	private static final String MARKER = "org.eclipse.fennec.services.rsa.tests.marker";

	private static final int ROUNDS = setting("FENNEC_DYNAMICS_ROUNDS", 60);

	private static final int SEED = setting("FENNEC_DYNAMICS_SEED", new Random().nextInt(100_000));

	@InjectBundleContext
	BundleContext context;

	@InjectService
	ConfigurationAdmin configurations;

	private final Random random = new Random(SEED);

	private final Map<String, Configuration> nodes = new LinkedHashMap<>();

	private final List<ServiceListener> asking = new ArrayList<>();

	/** Whether configurations may be on their way out since {@link #whatWasDeletedIsGone()}. */
	private boolean deleting;

	@Test
	@DisplayName("nothing is left of what came and went")
	void whatGoesIsGone() throws Exception {
		System.out.println("[dynamics] seed " + SEED + ", " + ROUNDS + " rounds");
		oneOfEachKind();
		rounds(ROUNDS / 3);
		Left few = left();
		rounds(ROUNDS - ROUNDS / 3);
		Left many = left();

		System.out.println("[dynamics] after few: " + few.numbers() + "; after all: " + many.numbers());
		assertThat(many.services).as("services, seed " + SEED).isEqualTo(few.services);
		assertThat(many.configurations).as("configurations, seed " + SEED).isEqualTo(few.configurations);
		assertThat(many.threads.values().stream().mapToInt(Integer::intValue).sum())
				.as("threads, seed " + SEED + ": " + few.threads + " became " + many.threads)
				.isLessThanOrEqualTo(few.threads.values().stream().mapToInt(Integer::intValue).sum() + 5);
	}

	/**
	 * What a part sets up once, when it is first used, is there before anything
	 * is counted: on a slow machine the first rounds do not reach every part.
	 */
	private void oneOfEachKind() throws Exception {
		for (boolean messaging : new boolean[] { false, true }) {
			Configuration role = configurations.getFactoryConfiguration(CONSUMER, "first", "?");
			role.update(role("first", messaging, messaging));
			await("the first node is there", () -> !clients().isEmpty());
			role.delete();
			await("the first node is gone", () -> clients().isEmpty());
		}
	}

	/**
	 * Returns when everybody was told of the configurations deleted so far.
	 *
	 * <p>A bundle must not start in between: Felix SCR (2.3.0) reads the
	 * configurations of the components of a starting bundle, and when one is
	 * deleted before SCR has used it, the event comes too early. The component
	 * then runs with the deleted configuration until its bundle stops.
	 */
	private void whatWasDeletedIsGone() throws Exception {
		// Once for the role, whose part then deletes what it derived, and once for that.
		for (int i = 0; i < 2; i++) {
			CountDownLatch told = new CountDownLatch(1);
			ServiceRegistration<ConfigurationListener> listener = context.registerService(ConfigurationListener.class,
					event -> {
						if (MARKER.equals(event.getPid()) && event.getType() == ConfigurationEvent.CM_UPDATED) {
							told.countDown();
						}
					}, null);
			Dictionary<String, Object> now = new Hashtable<>();
			now.put("at", System.nanoTime());
			Configuration marker = configurations.getConfiguration(MARKER, "?");
			marker.update(now);
			assertThat(told.await(30, TimeUnit.SECONDS)).as("configuration events are delivered, seed " + SEED).isTrue();
			listener.unregister();
			marker.delete();
		}
		deleting = false;
	}

	private void rounds(int count) throws Exception {
		for (int i = 0; i < count; i++) {
			step();
			// Sometimes the next step meets a node half built, sometimes a whole one.
			Thread.sleep(random.nextInt(4) == 0 ? 300 : random.nextInt(20));
		}
		for (Configuration node : nodes.values()) {
			node.delete();
			deleting = true;
		}
		nodes.clear();
		asking.forEach(context::removeServiceListener);
		asking.clear();
	}

	private void step() throws Exception {
		String node = "n" + random.nextInt(4);
		switch (random.nextInt(6)) {
		case 0, 1 -> {
			Configuration role = configurations.getFactoryConfiguration(CONSUMER, node, "?");
			role.update(role(node, random.nextBoolean(), random.nextBoolean()));
			// Another role takes back what the one before derived.
			deleting |= nodes.put(node, role) != null;
		}
		case 2 -> {
			Configuration gone = nodes.remove(node);
			if (gone != null) {
				gone.delete();
				deleting = true;
			}
		}
		case 3 -> {
			ServiceListener asks = event -> { };
			context.addServiceListener(asks, "(objectClass=com.acme.Thing" + random.nextInt(5) + ")");
			asking.add(asks);
		}
		case 4 -> {
			if (!asking.isEmpty()) {
				context.removeServiceListener(asking.remove(random.nextInt(asking.size())));
			}
		}
		default -> {
			Bundle bundle = bundle(BUNDLES.get(random.nextInt(BUNDLES.size())));
			bundle.stop();
			Thread.sleep(random.nextInt(50));
			if (deleting) {
				whatWasDeletedIsGone();
			}
			bundle.start();
		}
		}
	}

	private static Dictionary<String, Object> role(String node, boolean messaging, boolean discoveryByMessaging) {
		Dictionary<String, Object> properties = new Hashtable<>();
		properties.put("broker.url", "http://localhost:1/ddsr/rest");
		properties.put("mqtt.url", "tcp://localhost:1");
		properties.put("registry.name", node);
		properties.put("flavor", messaging ? "fennec.mqtt" : "fennec.rest");
		properties.put("discovery.flavor", discoveryByMessaging ? "fennec.mqtt" : "fennec.rest");
		return properties;
	}

	private Bundle bundle(String name) {
		return Arrays.stream(context.getBundles()).filter(bundle -> name.equals(bundle.getSymbolicName())).findFirst()
				.orElseThrow(() -> new IllegalStateException(name + " is not in this launch"));
	}

	// ------------------------------------------------------------------

	/** What there is while no node is. */
	private record Left(Map<String, Integer> services, List<String> configurations, Map<String, Integer> threads,
			long heap) {

		String numbers() {
			return services.values().stream().mapToInt(Integer::intValue).sum() + " services, " + configurations.size()
					+ " configurations, " + threads.values().stream().mapToInt(Integer::intValue).sum() + " threads, "
					+ heap / 1024 + " KB heap";
		}
	}

	private Left left() throws Exception {
		await("every node is gone", () -> clients().isEmpty() && services("(fennec.node=*)").isEmpty());
		Left seen = look();
		long since = System.nanoTime();
		long until = since + 60_000_000_000L;
		// A connection that is given up needs a moment, and so does its thread.
		while (System.nanoTime() - since < 3_000_000_000L && System.nanoTime() < until) {
			Thread.sleep(200);
			Left now = look();
			if (!now.services.equals(seen.services) || !now.configurations.equals(seen.configurations)
					|| !now.threads.equals(seen.threads)) {
				since = System.nanoTime();
			}
			seen = now;
		}
		for (int i = 0; i < 3; i++) {
			System.gc();
			Thread.sleep(100);
		}
		return look();
	}

	private Left look() throws Exception {
		Map<String, Integer> services = new TreeMap<>();
		// Declarative Services registers one ManagedService without a PID for each
		// bundle, when its first configured component starts.
		services("(!(&(objectClass=" + ManagedService.class.getName() + ")(!(service.pid=*))))").forEach(service -> services.merge(
				String.join(",", (String[]) service.getProperty(Constants.OBJECTCLASS)), 1, Integer::sum));
		Configuration[] kept = configurations.listConfigurations(null);
		Map<String, Integer> threads = new TreeMap<>();
		// The JVM carries virtual threads on up to one thread per processor, as
		// many as were busy at once, and keeps them for a while.
		Thread.getAllStackTraces().keySet().stream()
				.filter(thread -> !"jdk.internal.misc.CarrierThread".equals(thread.getClass().getName()))
				.forEach(thread -> threads.merge(thread.getName().replaceAll("[0-9a-f]{4,}|\\d+", "#"), 1, Integer::sum));
		return new Left(services, kept == null ? List.of() : Arrays.stream(kept).map(Configuration::getPid).sorted()
				.toList(), threads, ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
	}

	private List<ServiceReference<?>> clients() {
		return services("(objectClass=" + DdsrClient.class.getName() + ")");
	}

	private List<ServiceReference<?>> services(String filter) {
		try {
			ServiceReference<?>[] found = context.getAllServiceReferences(null, filter);
			return found == null ? List.of() : List.of(found);
		} catch (Exception broken) {
			throw new IllegalArgumentException(broken);
		}
	}

	private void await(String what, BooleanSupplier condition) throws InterruptedException {
		long until = System.nanoTime() + 30_000_000_000L;
		while (!condition.getAsBoolean()) {
			assertThat(System.nanoTime() < until).as("waited 30 s: " + what + ", seed " + SEED + ", there are "
					+ clients() + " and " + services("(fennec.node=*)")).isTrue();
			Thread.sleep(50);
		}
	}

	private static int setting(String name, int otherwise) {
		String value = System.getenv(name);
		return value == null || value.isBlank() ? otherwise : Integer.parseInt(value.trim());
	}
}
