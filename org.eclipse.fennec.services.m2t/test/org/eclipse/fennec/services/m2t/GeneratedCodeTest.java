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

package org.eclipse.fennec.services.m2t;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import javax.tools.Diagnostic.Kind;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.fennec.m2x.m2t.api.M2tConfiguration;
import org.eclipse.fennec.m2x.m2t.api.M2tContext;
import org.eclipse.fennec.m2x.m2t.api.M2tEngine;
import org.eclipse.fennec.m2x.m2t.engine.FileSystemGenerationStrategy;
import org.eclipse.fennec.m2x.m2t.engine.M2tEngines;
import org.eclipse.fennec.m2x.m2t.generator.M2tModelLoader;
import org.eclipse.fennec.m2x.model.m2t.Module;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Whether what the templates write compiles, contract by contract.
 *
 * <p>The checked-in examples compile with the bundle, but they are three
 * friendly contracts. Each contract here has one thing a contract may
 * have and Java may stumble over, and all three templates are run on it
 * the way the bnd plugin runs them. Where there is no correct Java, the
 * generation has to say so instead.
 */
class GeneratedCodeTest {

	private static final Path TEMPLATES = Path.of("templates");

	private static final String SERVICES = "../org.eclipse.fennec.services.model/model/services.ecore";

	private static final String EXAMPLE = "../org.eclipse.fennec.services.examples.model/model/example.ecore";

	private static final String HEAD = "xmi:version=\"2.0\" xmlns:xmi=\"http://www.omg.org/XMI\""
			+ " xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\""
			+ " xmlns:ecore=\"http://www.eclipse.org/emf/2002/Ecore\""
			+ " xmlns:services=\"http://eclipse.org/fennec/services/1.0\"";

	private static final String TEXT = "<returnValue name=\"r\" type=\"string\"/>";

	@TempDir
	Path directory;

	/** A contract with one operation, and what serves it. */
	private record Probe(String name, String parameters, String returned, String places, String operation,
			String operationAttributes, String exceptions, String mappings, int flavors, String description) {

		static Probe of(String name, String parameters, String places) {
			return new Probe(name, parameters, TEXT, places, "find", "", "", "", 1, "d");
		}

		Probe answering(String returned) {
			return new Probe(name, parameters, returned, places, operation, operationAttributes, exceptions, mappings,
					flavors, description);
		}

		Probe called(String operation) {
			return new Probe(name, parameters, returned, places, operation, operationAttributes, exceptions, mappings,
					flavors, description);
		}

		Probe raising(String exceptions, String mappings) {
			return new Probe(name, parameters, returned, places, operation, " exceptions=\"//@exceptions.0\"",
					exceptions, mappings, flavors, description);
		}

		Probe inFlavors(int flavors) {
			return new Probe(name, parameters, returned, places, operation, operationAttributes, exceptions, mappings,
					flavors, description);
		}

		Probe described(String description) {
			return new Probe(name, parameters, returned, places, operation, operationAttributes, exceptions, mappings,
					flavors, description);
		}

		@Override
		public String toString() {
			return name;
		}
	}

	/** What was generated: the files by name, and what the generator had to complain about. */
	private record Generated(Map<String, String> files, List<Path> paths, List<String> complaints) {
	}

	private static String parameter(String name, int index, String type, String inside) {
		return "<parameters name=\"" + name + "\" index=\"" + index + "\" type=\"" + type + "\">" + inside + "</parameters>";
	}

	private static String typed(String name, int index, String attributes, String kind, String href) {
		return "<parameters name=\"" + name + "\" index=\"" + index + "\" " + attributes + ">" + eType(kind, href)
				+ "</parameters>";
	}

	private static String eType(String kind, String href) {
		return "<eType xsi:type=\"ecore:" + kind + "\" href=\"" + href + "\"/>";
	}

	private static String constraint(String type, String attributes) {
		return "<constraints xsi:type=\"services:" + type + "\" " + attributes + "/>";
	}

	private static final String ECORE = "http://www.eclipse.org/emf/2002/Ecore#//";

	private static final String FLAVOR_KIND = "http://eclipse.org/fennec/services/1.0#//FlavorKind";

	private static final String PERSON = "http://geckoprojects.org/ddsr/example#//Person";

	static Stream<Probe> servable() {
		return Stream.of(
				Probe.of("control", parameter("id", 0, "string", ""), "QUERY"),
				Probe.of("pattern", parameter("id", 0, "string",
						constraint("StringPatternConstraint", "pattern=\"\\d+&quot;?\" minLength=\"1\" maxLength=\"9\"")), "QUERY"),
				Probe.of("edate", typed("since", 0, "", "EDataType", ECORE + "EDate"), "QUERY")
						.answering("<returnValue name=\"r\">" + eType("EDataType", ECORE + "EDate") + "</returnValue>"),
				Probe.of("ebigdecimal", "<parameters name=\"amount\">" + eType("EDataType", ECORE + "EBigDecimal")
						+ constraint("NumericRangeConstraint", "min=\"1\" max=\"9999999999\" inclusiveMin=\"true\"")
						+ "</parameters>", "HEADER"),
				Probe.of("eenum", typed("kind", 0, "", "EEnum", FLAVOR_KIND)
						+ typed("others", 1, "upperBound=\"-1\" optional=\"true\"", "EEnum", FLAVOR_KIND), "QUERY QUERY")
						.answering("<returnValue name=\"r\" upperBound=\"-1\">" + eType("EEnum", FLAVOR_KIND) + "</returnValue>"),
				Probe.of("enumeration", parameter("id", 0, "string", constraint("EnumerationConstraint", "allowedValues=\"a b\""))
						+ parameter("n", 1, "int", constraint("EnumerationConstraint", "allowedValues=\"1 2\"")), "QUERY QUERY"),
				Probe.of("unbound", parameter("id", 0, "string", ""), ""),
				Probe.of("unboundmodel", parameter("id", 0, "string", "") + typed("person", 1, "", "EClass", PERSON), ""),
				Probe.of("onebody", parameter("n", 0, "int", ""), "BODY"),
				Probe.of("twobodies", parameter("a", 0, "string", "") + parameter("b", 1, "long", "")
						+ typed("person", 2, "", "EClass", PERSON) + typed("kind", 3, "", "EEnum", FLAVOR_KIND),
						"BODY BODY BODY BODY"),
				Probe.of("manymodels", typed("people", 0, "upperBound=\"-1\"", "EClass", PERSON), "BODY")
						.answering("<returnValue name=\"r\" upperBound=\"-1\">" + eType("EClass", PERSON) + "</returnValue>"),
				Probe.of("manyvalues", "<parameters name=\"ids\" type=\"long\" upperBound=\"-1\">"
						+ constraint("NumericRangeConstraint", "min=\"1\"") + "</parameters>", "QUERY")
						.answering("<returnValue name=\"r\" type=\"long\" upperBound=\"-1\"/>"),
				Probe.of("keyword", parameter("class", 0, "string", "") + parameter("import", 1, "int", ""), "QUERY PATH"),
				Probe.of("shadow", parameter("service", 0, "string", "") + parameter("result", 1, "string", "")
						+ parameter("failure", 2, "string", ""), "QUERY QUERY QUERY"),
				Probe.of("comment", parameter("id", 0, "string", ""), "QUERY").described("see /tmp/*/x and C:\\users"),
				Probe.of("longbound", parameter("n", 0, "long",
						constraint("NumericRangeConstraint", "max=\"9999999999\" inclusiveMax=\"true\"")), "QUERY"),
				Probe.of("exception", parameter("id", 0, "string", ""), "QUERY").raising(
						"<exceptions name=\"Io\" version=\"1.0.0\" type=\"io\"/>",
						"<typeMappings neutralType=\"io\" target=\"java.io.IOException\"/>"),
				Probe.of("constants", parameter("id", 0, "string", ""), "QUERY").raising(
						"<exceptions name=\"Gone\" version=\"1.0.0\" type=\"gone.Gone\">" + constants() + "</exceptions>",
						"<typeMappings neutralType=\"gone.Gone\" target=\"generated.constants.Gone\" generated=\"true\"/>"),
				Probe.of("twoflavors", parameter("id", 0, "string", ""), "QUERY").inFlavors(2));
	}

	/** Eleven, one more than {@code Map.of} takes. */
	private static String constants() {
		StringBuilder constants = new StringBuilder(
				"<properties xsi:type=\"services:StringListProperty\" name=\"list\"><value>a</value><value>b</value></properties>"
						+ "<properties xsi:type=\"services:StringProperty\" name=\"quoted\" value=\"a &quot;b&quot; \\c\"/>");
		for (int i = 0; i < 9; i++) {
			constants.append("<properties xsi:type=\"services:IntProperty\" name=\"n").append(i).append("\" value=\"")
					.append(i).append("\"/>");
		}
		return constants.toString();
	}

	@ParameterizedTest
	@MethodSource("servable")
	void compiles(Probe probe) throws Exception {
		Generated generated = generate(probe);

		assertThat(generated.complaints()).isEmpty();
		assertThat(generated.files().keySet())
				.as("the generator wrote the interface, the publisher and every resource")
				.contains("Probe.java", "ProbeImplPublisher.java")
				.filteredOn(file -> file.endsWith("RestResource.java")).hasSize(probe.flavors());
		assertThat(compile(generated.paths())).isEmpty();
	}

	@Test
	@DisplayName("an argument no binding names is a query parameter, unless it is the one model")
	void unboundArguments() throws Exception {
		assertThat(resource("unbound")).contains("find(@QueryParam(\"id\") String id)");
		assertThat(resource("unboundmodel")).contains("find(@QueryParam(\"id\") String id, Person person)");
	}

	@Test
	@DisplayName("several arguments in the body, and several models, are one ServiceInvocation")
	void severalInTheBody() throws Exception {
		assertThat(resource("twobodies"))
				.contains("find(ServiceInvocation invocation)")
				.contains("a = argument(invocation, \"a\", new GenericType<String>() { });")
				.contains("person = argument(invocation, \"person\", new GenericType<Person>() { });");
		assertThat(resource("manymodels"))
				.contains("find(ServiceInvocation invocation)")
				.contains("people = argument(invocation, \"people\", new GenericType<List<Person>>() { });");
	}

	@Test
	@DisplayName("several models are answered as one document, several values as a ServiceInvocationResult")
	void severalAnswers() throws Exception {
		assertThat(resource("manymodels")).contains("Response.ok(new XmiBundle(ResultDocument.rootsOfAll(result)))");
		assertThat(resource("manyvalues")).contains("Response.ok(Invocations.result(result))");
	}

	@Test
	@DisplayName("an allowed value is compared as text, whatever the type of the argument")
	void enumeration() throws Exception {
		assertThat(resource("enumeration"))
				.contains("if (!List.of(\"a\", \"b\").contains(id)) {")
				.contains("if (!List.of(\"1\", \"2\").contains(String.valueOf(n))) {");
	}

	@Test
	@DisplayName("two flavors of one contract are two resources, each with its own path")
	void twoFlavors() throws Exception {
		Map<String, String> files = generate(probe("twoflavors")).files();

		assertThat(files.get("ProbeProbeImplRest0RestResource.java")).contains("@Path(\"/p0\")");
		assertThat(files.get("ProbeProbeImplRest1RestResource.java")).contains("@Path(\"/p1\")");
	}

	@Test
	@DisplayName("the constants of a declared error keep their values")
	void constantsOfAnError() throws Exception {
		assertThat(generate(probe("constants")).files().get("Gone.java"))
				.contains("Map.entry(\"list\", List.of(\"a\", \"b\"))")
				.contains("Map.entry(\"quoted\", \"a \\\"b\\\" \\\\c\")");
	}

	@Test
	@DisplayName("what a resource cannot carry is refused by name, and nothing is written for it")
	void streamsAndPromises() throws Exception {
		Probe id = Probe.of("delivery", parameter("id", 0, "string", ""), "QUERY");

		assertRefused(id.answering("<returnValue name=\"r\" type=\"string\" delivery=\"PROMISE\"/>"),
				"find answers with a promise");
		assertRefused(id.answering("<returnValue name=\"r\" type=\"string\" upperBound=\"-1\" delivery=\"STREAM\"/>"),
				"find answers with a stream");
		assertRefused(Probe.of("delivery", "", "").answering(
				"<returnValue name=\"r\" type=\"string\" upperBound=\"-1\" delivery=\"BROADCAST\" overflow=\"FAIL\"/>"),
				"find answers with a broadcast");
	}

	@Test
	void aModelOutsideTheBodyIsRefused() throws Exception {
		assertRefused(Probe.of("place", typed("person", 0, "", "EClass", PERSON), "QUERY"),
				"takes the model person outside the body");
	}

	@Test
	@DisplayName("an operation whose name is no Java name is refused: a call finds it by that name")
	void anOperationThatIsAKeyword() throws Exception {
		Generated generated = generate(Probe.of("name", "", "").called("import"));

		assertThat(generated.complaints()).anyMatch(complaint -> complaint
				.contains("Probe.import: the name of the operation is no Java name"));
		assertThat(generated.files()).doesNotContainKeys("Probe.java", "ProbeRestResource.java");
	}

	private void assertRefused(Probe probe, String why) throws Exception {
		Generated generated = generate(probe);
		assertThat(generated.complaints()).anyMatch(complaint -> complaint.contains(why));
		assertThat(generated.files()).containsKey("Probe.java").doesNotContainKey("ProbeRestResource.java");
	}

	private String resource(String probe) throws Exception {
		return generate(probe(probe)).files().get("ProbeRestResource.java");
	}

	private static Probe probe(String name) {
		return servable().filter(probe -> probe.name().equals(name)).findFirst().orElseThrow();
	}

	// ---------------------------------------------------------- generation

	private Generated generate(Probe probe) throws Exception {
		Path models = Files.createTempDirectory(directory, probe.name());
		Path output = Files.createDirectory(models.resolve("out"));
		Path contract = models.resolve("api.xmi");
		Files.writeString(contract, "<services:ServiceInterface " + HEAD + " name=\"Probe\" version=\"1.0.0\" description=\""
				+ probe.description() + "\"><operations name=\"" + probe.operation() + "\" description=\""
				+ probe.description() + "\"" + probe.operationAttributes() + ">" + probe.parameters() + probe.returned()
				+ "</operations>" + probe.exceptions() + "</services:ServiceInterface>");
		Path binding = models.resolve("java.xmi");
		Files.writeString(binding, "<services:JavaBinding " + HEAD + " name=\"" + probe.name()
				+ "\" targetPackage=\"generated." + probe.name() + "\" apiType=\"PROVIDER\">"
				+ "<serviceInterfaces href=\"api.xmi#/\"/>" + probe.mappings()
				+ "<packageMappings nsURI=\"http://eclipse.org/fennec/services/1.0\" target=\"org.eclipse.fennec.services\"/>"
				+ "<packageMappings nsURI=\"http://geckoprojects.org/ddsr/example\""
				+ " target=\"org.eclipse.fennec.services.examples.model.ddsrexample\"/></services:JavaBinding>");
		StringBuilder flavors = new StringBuilder();
		for (int flavor = 0; flavor < probe.flavors(); flavor++) {
			flavors.append("<flavors xsi:type=\"services:RestFlavor\" name=\"rest-").append(flavor)
					.append("\" kind=\"REST\" host=\"http://localhost:1\" basePath=\"/p").append(flavor)
					.append("\"><operationFlavors xsi:type=\"services:RestOperationFlavor\" name=\"find\" method=\"POST\"")
					.append(" path=\"/x\" returnCodes=\"200\" operation=\"api.xmi#//@operations.0\">");
			String[] places = probe.places().isEmpty() ? new String[0] : probe.places().split(" ");
			for (int i = 0; i < places.length; i++) {
				flavors.append("<parameterBindings parameter=\"api.xmi#//@operations.0/@parameters.").append(i)
						.append("\" binding=\"").append(places[i]).append("\"/>");
			}
			flavors.append("</operationFlavors></flavors>");
		}
		Path provider = models.resolve("impl.xmi");
		Files.writeString(provider, "<services:ServiceProvider " + HEAD + " name=\"p\"><implementations name=\"probe-impl\""
				+ " version=\"1.0.0\" implementationId=\"probe:1\" serviceInterfaces=\"api.xmi#/\">" + flavors
				+ "</implementations></services:ServiceProvider>");

		List<String> complaints = new ArrayList<>();
		run("service-interface.mtl", output, complaints, binding);
		run("rest-resource.mtl", output, complaints, binding, provider);
		run("service-publisher.mtl", output, complaints, binding, provider);

		Map<String, String> files = new TreeMap<>();
		List<Path> paths;
		try (Stream<Path> all = Files.walk(output)) {
			paths = all.filter(Files::isRegularFile).toList();
		}
		for (Path path : paths) {
			files.put(path.getFileName().toString(), Files.readString(path));
		}
		return new Generated(files, paths, complaints);
	}

	/** One generation as the bnd plugin runs it; warnings count too, the templates give no reason for one. */
	private static void run(String template, Path output, List<String> complaints, Path... models) throws Exception {
		M2tModelLoader loader = new M2tModelLoader();
		loader.loadMetamodel(new File(SERVICES));
		loader.loadMetamodel(new File(EXAMPLE));
		List<EObject> roots = new ArrayList<>();
		for (Path model : models) {
			roots.addAll(loader.loadModel(model.toFile()));
		}
		M2tEngine engine = M2tEngines.create(M2tConfiguration.builder().resourceSet(loader.getResourceSet())
				.generationStrategy(new FileSystemGenerationStrategy(output)).build());
		Module main = parse(engine, template);
		complaints.addAll(engine.link(main, parse(engine, "java-types.mtl")));
		engine.execute(main, new M2tContext(roots, output)).diagnostics()
				.forEach(diagnostic -> complaints.add(diagnostic.getMessage()));
	}

	private static Module parse(M2tEngine engine, String template) throws Exception {
		return engine.parse(URI.createFileURI(TEMPLATES.resolve(template).toAbsolutePath().toString()));
	}

	/** What the compiler finds wrong, with the line it is about. */
	private List<String> compile(List<Path> sources) throws Exception {
		JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
		DiagnosticCollector<JavaFileObject> found = new DiagnosticCollector<>();
		try (StandardJavaFileManager files = compiler.getStandardFileManager(found, null, null)) {
			compiler.getTask(null, files, found,
					List.of("-proc:none", "-d", Files.createTempDirectory(directory, "classes").toString(), "-cp",
							System.getProperty("java.class.path")),
					null, files.getJavaFileObjectsFromPaths(sources)).call();
		}
		return found.getDiagnostics().stream()
				.filter(problem -> problem.getKind() == Kind.ERROR)
				.map(problem -> problem.toString()).toList();
	}
}
