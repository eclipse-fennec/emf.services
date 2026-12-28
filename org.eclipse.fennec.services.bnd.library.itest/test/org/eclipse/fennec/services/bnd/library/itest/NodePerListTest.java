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
package org.eclipse.fennec.services.bnd.library.itest;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.framework.launch.FrameworkFactory;
import org.osgi.framework.wiring.BundleWiring;

/**
 * One framework per way of using the libraries, with the lists that way
 * names and nothing else. {@link RunListsTest} has all lists in one
 * framework, where a bundle one list forgot comes with another.
 *
 * <p>Each node is configured and has to come up: a list is complete when
 * what it is there for appears as a service, not when its bundles resolve.
 * No broker and no messaging broker runs, and none of these services waits
 * for one.
 */
class NodePerListTest {

	private static final Path LIBRARY = Path.of("../org.eclipse.fennec.services.bnd.library.project/library");
	private static final Pattern ENTRY = Pattern.compile("^\\s*([A-Za-z0-9_.\\-]+);version=");
	private static final String OURS = "org.eclipse.fennec.services.";
	private static final String NOWHERE = "http://localhost:1/ddsr/rest";

	private static final String CLIENT = "(objectClass=" + OURS + "client.DdsrClient)";
	private static final String ADMIN = "(objectClass=org.osgi.service.remoteserviceadmin.RemoteServiceAdmin)";
	private static final String VERIFIER = "(objectClass=" + OURS + "security.jwt.JwtVerifier)";
	private static final String TOKENS = "(fennec.tokens=oauth)";
	private static final String BEARER_FILTER = "(osgi.jakartars.name=fennec-auth-bearer)";
	private static final String MTLS_FILTER = "(osgi.jakartars.name=fennec-auth-mtls)";

	/**
	 * What a launch with the Jersey client and no whiteboard has to say
	 * (docs/BND_LIBRARIES.md): the client bundle asks the JAX-RS API for its
	 * runtime, and in a framework the API finds none by itself. The
	 * whiteboard sets it, so a node that serves needs no such property.
	 */
	private static final String RUNTIME = "jakarta.ws.rs.ext.RuntimeDelegate";

	@TempDir
	Path storage;

	@AfterEach
	void clearRuntime() {
		System.clearProperty(RUNTIME);
	}

	/** One node: the libraries of its launch, whether it serves over REST, its configuration, what it offers. */
	record Node(String name, List<String> libraries, boolean serves, Map<String, Map<String, Object>> configuration,
			List<String> offers) {

		@Override
		public String toString() {
			return name;
		}
	}

	static Stream<Node> nodes() {
		return Stream.of(
				new Node("calls over REST", List.of("client"), false, client("REST"), List.of(CLIENT)),
				new Node("calls over REST with tokens", List.of("client", "security"), false,
						with(client("REST"), tokens()), List.of(CLIENT, VERIFIER, TOKENS)),
				new Node("follows conditions", List.of("client", "conditions"), false,
						with(client("REST"), Map.of("org.eclipse.fennec.conditions.client", Map.of())),
						List.of(CLIENT, "(component.name=org.eclipse.fennec.conditions.client*)")),
				new Node("calls over MQTT, no REST server", List.of("client", "mqtt", "security"), false,
						with(client("MQTT"), tokens()),
						List.of(CLIENT, VERIFIER, "(objectClass=" + OURS + "common.TokenVerifier)")),
				new Node("calls over AMQP, no REST server", List.of("client", "amqp", "security"), false,
						with(client("AMQP"), tokens()),
						List.of(CLIENT, VERIFIER, "(objectClass=" + OURS + "common.TokenVerifier)")),
				new Node("remote services over REST", List.of("client", "rsa"), true, role("fennec.rest"),
						List.of(CLIENT, ADMIN)),
				new Node("remote services over REST, secured", List.of("client", "rsa", "security", "securityRest"),
						true, with(role("fennec.rest"), tokens(), Map.of(OURS + "security.mtls", Map.of())),
						List.of(CLIENT, ADMIN, VERIFIER, BEARER_FILTER, MTLS_FILTER)),
				// The admin offers a messaging type once the messaging broker is there.
				new Node("remote services over MQTT", List.of("client", "rsa", "mqtt", "rsaMqtt"), true,
						role("fennec.mqtt"), List.of(CLIENT)),
				new Node("remote services over AMQP", List.of("client", "rsa", "amqp", "rsaAmqp"), true,
						role("fennec.amqp"), List.of(CLIENT)));
	}

	@ParameterizedTest
	@MethodSource("nodes")
	void aNodeOfThisListComesUp(Node node) throws Exception {
		running(node, () -> { });
	}

	/** The name of the setting is Felix' own, and an unknown one is ignored: the node is then open to the network. */
	@Test
	void aNodeListensWhereItIsToldAndNowhereElse() throws Exception {
		int port;
		try (ServerSocket free = new ServerSocket(0)) {
			port = free.getLocalPort();
		}
		Map<String, Object> role = new Hashtable<>(role("fennec.rest").get(OURS + "rsa.provider"));
		role.put("http.port", String.valueOf(port));
		role.put("http.host", "127.0.0.1");
		running(new Node("bound", List.of("client", "rsa"), true, Map.of(OURS + "rsa.provider", role), List.of(ADMIN)),
				() -> {
					assertThat(within(10, () -> listens("127.0.0.1", port))).as("where it is told").isTrue();
					assertThat(listens("127.0.0.2", port)).as("on another address of this machine").isFalse();
				});
	}

	private static boolean listens(String host, int port) {
		try (Socket socket = new Socket()) {
			socket.connect(new InetSocketAddress(host, port), 1000);
			return true;
		} catch (IOException refused) {
			return false;
		}
	}

	private interface Check {
		void run() throws Exception;
	}

	/** Starts the node, waits for what it offers, looks at it, and stops it. */
	private void running(Node node, Check check) throws Exception {
		Set<String> names = new LinkedHashSet<>(container("base"));
		names.addAll(container("client"));
		if (node.serves()) {
			names.addAll(container("server"));
		} else {
			System.setProperty(RUNTIME, "org.glassfish.jersey.internal.RuntimeDelegateImpl");
		}
		for (String library : node.libraries()) {
			names.addAll(named(Files.readAllLines(LIBRARY.resolve(library).resolve("bndrun.bnd"))));
		}
		Thread thread = Thread.currentThread();
		ClassLoader own = thread.getContextClassLoader();
		// The bundles are on the class path too, and a service loader that
		// looks there would find what the lists forgot.
		thread.setContextClassLoader(ClassLoader.getPlatformClassLoader());
		Framework framework = framework();
		try {
			BundleContext context = framework.getBundleContext();
			List<String> failed = start(context, names);
			assertThat(failed).as("bundles that do not start with only these lists").isEmpty();
			configure(context, node.configuration());
			for (String offer : node.offers()) {
				boolean there = within(10, () -> offered(context, offer));
				assertThat(there).as("a service %s; waiting: %s", offer, there ? "" : waiting(context)).isTrue();
			}
			check.run();
		} finally {
			framework.stop();
			framework.waitForStop(20_000);
			thread.setContextClassLoader(own);
		}
	}

	private Framework framework() throws BundleException {
		FrameworkFactory factory = ServiceLoader.load(FrameworkFactory.class, NodePerListTest.class.getClassLoader()).findFirst().orElseThrow();
		Framework framework = factory.newFramework(Map.of(Constants.FRAMEWORK_STORAGE, storage.toString(),
				Constants.FRAMEWORK_STORAGE_CLEAN, Constants.FRAMEWORK_STORAGE_CLEAN_ONFIRSTINIT,
				"org.osgi.service.http.port", "-1"));
		framework.start();
		return framework;
	}

	private static List<String> start(BundleContext context, Set<String> names) throws BundleException {
		Map<String, Path> jars = jars();
		List<Bundle> bundles = new ArrayList<>();
		for (String name : names) {
			assertThat(jars).as("the test path has %s", name).containsKey(name);
			bundles.add(context.installBundle("reference:" + jars.get(name).toUri()));
		}
		List<String> failed = new ArrayList<>();
		for (Bundle bundle : bundles) {
			if (bundle.getHeaders().get(Constants.FRAGMENT_HOST) == null) {
				try {
					bundle.start();
				} catch (BundleException e) {
					failed.add(bundle.getSymbolicName() + ": " + e.getMessage());
				}
			}
		}
		return failed;
	}

	/** Configuration Admin by reflection: its package here is not the one in the framework. */
	private static void configure(BundleContext context, Map<String, Map<String, Object>> configuration)
			throws ReflectiveOperationException, InvalidSyntaxException {
		ServiceReference<?> reference = context.getAllServiceReferences("org.osgi.service.cm.ConfigurationAdmin", null)[0];
		Object admin = context.getService(reference);
		Class<?> type = reference.getBundle().adapt(BundleWiring.class).getClassLoader()
				.loadClass("org.osgi.service.cm.ConfigurationAdmin");
		Class<?> one = type.getClassLoader().loadClass("org.osgi.service.cm.Configuration");
		for (Map.Entry<String, Map<String, Object>> entry : configuration.entrySet()) {
			Object created = type.getMethod("getConfiguration", String.class, String.class).invoke(admin,
					entry.getKey(), "?");
			one.getMethod("update", Dictionary.class).invoke(created, new Hashtable<>(entry.getValue()));
		}
	}

	/** The components of ours that wait for a reference, and for which. */
	private static List<String> waiting(BundleContext context) throws ReflectiveOperationException,
			InvalidSyntaxException {
		ServiceReference<?> reference = context
				.getAllServiceReferences("org.osgi.service.component.runtime.ServiceComponentRuntime", null)[0];
		Object runtime = context.getService(reference);
		Class<?> type = reference.getBundle().adapt(BundleWiring.class).getClassLoader()
				.loadClass("org.osgi.service.component.runtime.ServiceComponentRuntime");
		List<String> waiting = new ArrayList<>();
		for (Object component : (Collection<?>) type.getMethod("getComponentDescriptionDTOs", Bundle[].class)
				.invoke(runtime, (Object) new Bundle[0])) {
			for (Object one : (Collection<?>) type.getMethod("getComponentConfigurationDTOs", component.getClass())
					.invoke(runtime, component)) {
				for (Object open : (Object[]) one.getClass().getField("unsatisfiedReferences").get(one)) {
					waiting.add(component.getClass().getField("name").get(component) + " -> "
							+ open.getClass().getField("name").get(open) + " "
							+ open.getClass().getField("target").get(open));
				}
			}
		}
		return waiting;
	}

	private static boolean offered(BundleContext context, String filter) {
		try {
			return context.getAllServiceReferences(null, filter) != null;
		} catch (InvalidSyntaxException e) {
			throw new IllegalArgumentException(filter, e);
		}
	}

	private static boolean within(int seconds, BooleanSupplier there) throws InterruptedException {
		long until = System.nanoTime() + seconds * 1_000_000_000L;
		while (!there.getAsBoolean()) {
			if (System.nanoTime() - until > 0) {
				return false;
			}
			Thread.sleep(20);
		}
		return true;
	}

	// ------------------------------------------------------------------
	// configurations

	private static Map<String, Map<String, Object>> client(String flavor) {
		Map<String, Map<String, Object>> all = new LinkedHashMap<>();
		all.put(OURS + "client.rest", Map.of("broker.url", NOWHERE));
		all.put(OURS + "client.rest.events", Map.of("flavors", flavor));
		all.put(OURS + "client.messaging.invoker", Map.of());
		all.put(OURS + "client", Map.of("supported.flavors", flavor, "invokers.target", "(fennec.invokers=" + flavor
				+ ")", "consumer.id", "library-test"));
		return all;
	}

	private static Map<String, Map<String, Object>> role(String flavor) {
		return Map.of(OURS + "rsa.provider", Map.of("broker.url", NOWHERE, "registry.name", "library-test",
				"flavor", flavor, "discovery.flavor", "fennec.rest", "http.port", "0", "public.url", "http://localhost:1/services",
				"mqtt.url", "tcp://localhost:1", "amqp.url", "amqp://localhost:1"));
	}

	private static Map<String, Map<String, Object>> tokens() {
		return Map.of(
				OURS + "security.jwt", Map.of("issuer", "http://localhost:1/issuer", "jwks.uri",
						"http://localhost:1/certs", "audiences", "library-test"),
				OURS + "security.oauth", Map.of("token.uri", "http://localhost:1/token", "client.id", "library-test",
						".client.secret", "library-test"));
	}

	@SafeVarargs
	private static Map<String, Map<String, Object>> with(Map<String, Map<String, Object>>... parts) {
		Map<String, Map<String, Object>> all = new LinkedHashMap<>();
		Stream.of(parts).forEach(all::putAll);
		return all;
	}

	// ------------------------------------------------------------------
	// lists and jars

	private static List<String> container(String part) throws IOException {
		List<String> lines = Files.readAllLines(Path.of("container.bnd"));
		int from = lines.indexOf("container." + part + ": \\");
		assertThat(from).as("container.%s", part).isNotNegative();
		int to = from + 1;
		while (to < lines.size() && !lines.get(to).isBlank()) {
			to++;
		}
		return named(lines.subList(from, to));
	}

	private static List<String> named(List<String> lines) {
		return lines.stream().map(ENTRY::matcher).filter(Matcher::find).map(entry -> entry.group(1)).toList();
	}

	/** The bundles on the class path, by symbolic name. */
	private static Map<String, Path> jars() {
		Map<String, Path> jars = new LinkedHashMap<>();
		for (String element : System.getProperty("java.class.path").split(File.pathSeparator)) {
			if (element.endsWith(".jar") && Files.isRegularFile(Path.of(element))) {
				try (JarFile jar = new JarFile(element)) {
					Manifest manifest = jar.getManifest();
					String name = manifest == null ? null
							: manifest.getMainAttributes().getValue(Constants.BUNDLE_SYMBOLICNAME);
					if (name != null) {
						jars.putIfAbsent(name.split(";")[0].strip(), Path.of(element).toAbsolutePath());
					}
				} catch (IOException e) {
					throw new IllegalStateException(element, e);
				}
			}
		}
		return jars;
	}
}
