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

package org.eclipse.fennec.services.xmi.codec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.impl.EFactoryImpl;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * A document from outside is data: reading it loads no class, opens
 * nothing, and costs no more than its size.
 */
class GuardedDocumentTest {

	private static final String HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<xmi:XMI xmi:version=\"2.0\""
			+ " xmlns:xmi=\"http://www.omg.org/XMI\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\""
			+ " xmlns:ecore=\"" + EcorePackage.eNS_URI + "\" xmlns:s=\"" + ServicesPackage.eNS_URI + "\">\n";

	private final WireSets sets = new WireSets();

	private List<EObject> read(String xml) throws IOException {
		return XmiCodec.readBundle(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), sets).roots();
	}

	private static String model(String classifiers) {
		return "<ecore:EPackage xmi:version=\"2.0\" xmlns:xmi=\"http://www.omg.org/XMI\""
				+ " xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xmlns:ecore=\"" + EcorePackage.eNS_URI
				+ "\" name=\"m\" nsURI=\"urn:m\" nsPrefix=\"m\">" + classifiers + "</ecore:EPackage>";
	}

	private static EPackage ecore(String classifiers) {
		return EcoreDocuments.read(model(classifiers).getBytes(StandardCharsets.UTF_8), URI.createURI("urn:m"),
				new ConfinedResourceSet());
	}

	private static String dataType(String name, String instanceClass) {
		return "<eClassifiers xsi:type=\"ecore:EDataType\" name=\"" + name + "\" instanceClassName=\"" + instanceClass
				+ "\"/>";
	}

	private static Object value(EPackage model, String type, String literal) {
		return EcoreUtil.createFromString((EDataType) model.getEClassifier(type), literal);
	}

	// ---- classes -------------------------------------------------------

	static final AtomicInteger INITIALISED = new AtomicInteger();

	static class NamedByADocument {
		static {
			INITIALISED.incrementAndGet();
		}

		public NamedByADocument(String text) {
			INITIALISED.incrementAndGet();
		}
	}

	@Test
	void aNamespaceLoadsNoClass() {
		String name = NamedByADocument.class.getName();

		assertThatThrownBy(() -> read(HEAD + "<x:Foo xmlns:x=\"java://" + name + "\"/></xmi:XMI>"))
				.isInstanceOf(XmiCodecException.class);

		assertThat(INITIALISED).hasValue(0);
	}

	@Test
	void aNamespaceIsNotAPackageOfTheDocumentItself() {
		String inside = "<ecore:EPackage name=\"m\" nsURI=\"urn:inside\" nsPrefix=\"m\">"
				+ "<eClassifiers xsi:type=\"ecore:EClass\" name=\"C\"/></ecore:EPackage>";

		assertThatThrownBy(() -> read(HEAD + inside + "<x:C xmlns:x=\"ddsr-wire.xmi#/0\"/></xmi:XMI>"))
				.isInstanceOf(XmiCodecException.class);
	}

	@Test
	void aModelNamesAClassAndNoneIsLoaded() throws IOException {
		String name = NamedByADocument.class.getName();
		EPackage fromTheWire = (EPackage) read(model(dataType("T", name))).get(0);
		EPackage asAnEcore = ecore(dataType("T", name));

		for (EPackage model : List.of(fromTheWire, asAnEcore)) {
			EDataType type = (EDataType) model.getEClassifier("T");
			assertThat(type.getInstanceClass()).isNull();
			assertThat(type.getInstanceClassName()).as("the model stays as it was handed in").isEqualTo(name);
			assertThat(value(model, "T", "text")).isNull();
		}
		assertThat(INITIALISED).hasValue(0);
	}

	@Test
	void theOrdinaryValueTypesAreReadAsBefore() {
		EPackage model = ecore(dataType("Amount", "java.math.BigDecimal") + dataType("When", "java.util.Date")
				+ dataType("Count", "int") + dataType("Bytes", "byte[]") + dataType("Names", "java.lang.String[]")
				+ dataType("Span", "java.time.Duration") + dataType("Diagnosis", "org.eclipse.emf.common.util.DiagnosticChain")
				+ "<eClassifiers xsi:type=\"ecore:EEnum\" name=\"Colour\"><eLiterals name=\"RED\"/>"
				+ "<eLiterals name=\"BLUE\" value=\"1\"/></eClassifiers>"
				+ "<eClassifiers xsi:type=\"ecore:EClass\" name=\"C\">"
				+ "<eStructuralFeatures xsi:type=\"ecore:EAttribute\" name=\"text\" defaultValueLiteral=\"d\""
				+ " eType=\"ecore:EDataType " + EcorePackage.eNS_URI + "#//EString\"/>"
				+ "<eStructuralFeatures xsi:type=\"ecore:EAttribute\" name=\"colour\" eType=\"#//Colour\""
				+ " defaultValueLiteral=\"BLUE\"/></eClassifiers>");

		assertThat(value(model, "Amount", "1.50")).isEqualTo(new BigDecimal("1.50"));
		assertThat(value(model, "When", "2026-12-27T10:00:00.000+0000")).isInstanceOf(Date.class);
		assertThat(value(model, "Count", "7")).isEqualTo(7);
		assertThat(model.getEClassifier("Bytes").getInstanceClass()).isEqualTo(byte[].class);
		assertThat(model.getEClassifier("Names").getInstanceClass()).isEqualTo(String[].class);
		assertThat(model.getEClassifier("Span").getInstanceClass()).isEqualTo(Duration.class);
		assertThat(model.getEClassifier("Diagnosis").getInstanceClass()).isNotNull();
		EObject made = EcoreUtil.create((EClass) model.getEClassifier("C"));
		assertThat(made.eGet(made.eClass().getEStructuralFeature("text"))).isEqualTo("d");
		assertThat(made.eGet(made.eClass().getEStructuralFeature("colour")))
				.isSameAs(((EEnum) model.getEClassifier("Colour")).getEEnumLiteral("BLUE"));
	}

	@Test
	void aClassOfAGeneratedPackageHereIsLoaded() {
		EPackage model = ecore(dataType("Kind", "org.eclipse.fennec.services.FlavorKind"));
		ServicesPackage.eINSTANCE.eClass();

		assertThat(model.getEClassifier("Kind").getInstanceClass()).isNotNull();
	}

	// ---- values that would be deserialised -----------------------------

	static final AtomicInteger DESERIALISED = new AtomicInteger();

	static class Marker implements Serializable {

		private static final long serialVersionUID = 1L;

		private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
			in.defaultReadObject();
			DESERIALISED.incrementAndGet();
		}
	}

	private static String serialised() throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
			out.writeObject(new Marker());
		}
		return HexFormat.of().formatHex(bytes.toByteArray());
	}

	private static String attributeOf(String type, String more) {
		return "<eClassifiers xsi:type=\"ecore:EClass\" name=\"C\"><eStructuralFeatures xsi:type=\"ecore:EAttribute\""
				+ " name=\"a\" eType=\"ecore:EDataType " + EcorePackage.eNS_URI + "#//" + type + "\"" + more
				+ "/></eClassifiers>";
	}

	@Test
	void aJavaObjectInADocumentIsRefused() throws IOException {
		EPackage model = ecore(attributeOf("EJavaObject", ""));
		EPackage.Registry.INSTANCE.put("urn:m", model);
		try {
			String document = HEAD + "<m:C xmlns:m=\"urn:m\" a=\"" + serialised() + "\"/></xmi:XMI>";

			assertThatThrownBy(() -> read(document)).isInstanceOf(XmiCodecException.class);
		} finally {
			EPackage.Registry.INSTANCE.remove("urn:m");
		}
		assertThat(DESERIALISED).hasValue(0);
	}

	@Test
	void aJavaObjectAsADefaultValueIsRefused() throws IOException {
		String literal = " defaultValueLiteral=\"" + serialised() + "\"";

		assertThatThrownBy(() -> ecore(attributeOf("EJavaObject", literal)))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("never read");
		assertThatThrownBy(() -> ecore(attributeOf("EJavaClass", " defaultValueLiteral=\"java.lang.String\"")))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("never read");
		assertThat(DESERIALISED).hasValue(0);
	}

	@Test
	void aTypeBasedOnAJavaObjectIsRefused() {
		assertThatThrownBy(() -> ecore("<eClassifiers xsi:type=\"ecore:EDataType\" name=\"T\">"
				+ "<eAnnotations source=\"http:///org/eclipse/emf/ecore/util/ExtendedMetaData\">"
				+ "<details key=\"baseType\" value=\"" + EcorePackage.eNS_URI + "#EJavaObject\"/>"
				+ "</eAnnotations></eClassifiers>")).hasMessageContaining("never read");
	}

	/** What EMF generates for a package with a data type of {@code byte[]}: the conversion it inherits deserialises. */
	private static final class GeneratedLike extends EFactoryImpl {

		@Override
		public Object createFromString(EDataType type, String literal) {
			return type.getInstanceClass().isArray() ? createFromString(literal) : super.createFromString(type, literal);
		}

		@Override
		public String convertToString(EDataType type, Object value) {
			return type.getInstanceClass().isArray() ? convertToString(value) : super.convertToString(type, value);
		}
	}

	private EPackage withOctets() {
		EDataType octets = EcoreFactory.eINSTANCE.createEDataType();
		octets.setName("Octets");
		octets.setInstanceClass(byte[].class);
		EAttribute a = EcoreFactory.eINSTANCE.createEAttribute();
		a.setName("a");
		a.setEType(octets);
		EClass c = EcoreFactory.eINSTANCE.createEClass();
		c.setName("C");
		c.getEStructuralFeatures().add(a);
		EPackage model = EcoreFactory.eINSTANCE.createEPackage();
		model.setName("m");
		model.setNsPrefix("m");
		model.setNsURI("urn:octets");
		model.getEClassifiers().addAll(List.of(octets, c));
		model.setEFactoryInstance(new GeneratedLike());
		return model;
	}

	@Test
	void anArrayOfAGeneratedTypeIsReadAndNothingElseInItsPlace() throws IOException {
		EPackage model = withOctets();
		EPackage.Registry.INSTANCE.put("urn:octets", model);
		try {
			EObject written = EcoreUtil.create((EClass) model.getEClassifier("C"));
			written.eSet(written.eClass().getEStructuralFeature("a"), new byte[] { 0, -84, -19, 127 });

			EObject arrived = read(write(written)).get(0);

			assertThat((byte[]) arrived.eGet(arrived.eClass().getEStructuralFeature("a")))
					.containsExactly(0, -84, -19, 127);
			for (String other : List.of(serialised(), serialised().toUpperCase(Locale.ROOT))) {
				assertThatThrownBy(() -> read(HEAD + "<m:C xmlns:m=\"urn:octets\" a=\"" + other + "\"/></xmi:XMI>"))
						.isInstanceOf(XmiCodecException.class);
			}
		} finally {
			EPackage.Registry.INSTANCE.remove("urn:octets");
		}
		assertThat(DESERIALISED).hasValue(0);
	}

	// ---- cost ----------------------------------------------------------

	@Test
	void aDocumentNestsOnlySoDeep() throws IOException {
		assertThat(read(nested(GuardedResource.MAX_DEPTH - 2))).hasSize(1);

		assertThatThrownBy(() -> read(nested(40_000))).isInstanceOf(XmiCodecException.class);
	}

	/** The limits of the JDK's own parser differ between Java versions; what a broker stores is large. */
	@Test
	void aLargeStoredDocumentIsRead() throws IOException {
		String one = "<children message=\"" + "x".repeat(900) + "\"/>";
		String document = HEAD + "<s:Diagnostic>" + "<children>".repeat(300) + "</children>".repeat(300)
				+ one.repeat(3_000) + "<children message=\""
				+ "y".repeat(700_000) + "\"/></s:Diagnostic></xmi:XMI>";
		ResourceSet confined = new ConfinedResourceSet();
		confined.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
		Resource stored = confined.createResource(URI.createURI("stored.xmi"));

		stored.load(new ByteArrayInputStream(document.getBytes(StandardCharsets.UTF_8)), null);

		assertThat(((Diagnostic) stored.getContents().get(0)).getChildren()).hasSize(3_002);
	}

	private static String nested(int depth) {
		return HEAD + "<s:Diagnostic>" + "<children>".repeat(depth) + "</children>".repeat(depth)
				+ "</s:Diagnostic></xmi:XMI>";
	}

	private final List<String> logged = new ArrayList<>();

	private final Handler lines = new Handler() {
		@Override
		public void publish(LogRecord line) {
			logged.add(line.getMessage());
		}

		@Override
		public void flush() {
			// nothing buffered
		}

		@Override
		public void close() {
			// nothing held
		}
	};

	@AfterEach
	void stopListening() {
		Logger.getLogger(XmiCodec.class.getName()).removeHandler(lines);
	}

	@Test
	@Timeout(20)
	void referencesToElsewhereStayAsTheyAreAndCostNothing() throws IOException {
		Logger.getLogger(XmiCodec.class.getName()).addHandler(lines);
		StringBuilder xml = new StringBuilder(HEAD).append("<s:ServiceImplementation name=\"i\">");
		for (int i = 0; i < 25_000; i++) {
			xml.append("<serviceInterfaces href=\"a:").append(i).append("#/\"/>");
		}

		ServiceImplementation read = (ServiceImplementation) read(
				xml.append("</s:ServiceImplementation></xmi:XMI>").toString()).get(0);

		assertThat(read.getServiceInterfaces()).hasSize(25_000).allMatch(EObject::eIsProxy);
		assertThat(logged).isEmpty();
	}

	@Test
	@Timeout(20)
	void identifiersThatNameNothingAreLookedUpOnce() {
		String nowhere = "x ".repeat(100_000);

		assertThatThrownBy(() -> read(HEAD + "<s:ServiceImplementation name=\"i\" serviceInterfaces=\"" + nowhere
				+ "\">" + "<properties xsi:type=\"s:StringProperty\"/>".repeat(10_000)
				+ "</s:ServiceImplementation></xmi:XMI>")).isInstanceOf(XmiCodecException.class);
	}

	@Test
	void referencesInsideTheDocumentAndToKnownPackagesResolve() throws IOException {
		List<EObject> roots = read(HEAD + "<s:ServiceImplementation name=\"i\" serviceInterfaces=\"/1\"/>"
				+ "<s:ServiceInterface name=\"I\"><operations name=\"op\">"
				+ "<parameters name=\"p\"><eType xsi:type=\"ecore:EDataType\" href=\"" + EcorePackage.eNS_URI
				+ "#//EString\"/></parameters></operations></s:ServiceInterface></xmi:XMI>");

		ServiceInterface contract = (ServiceInterface) roots.get(1);
		assertThat(((ServiceImplementation) roots.get(0)).getServiceInterfaces()).containsExactly(contract);
		assertThat(contract.getOperations().get(0).getParameters().get(0).getEType())
				.isSameAs(EcorePackage.Literals.ESTRING);
	}

	@Test
	void aRefusalLogsNoValue() {
		Logger.getLogger(XmiCodec.class.getName()).addHandler(lines);

		assertThatThrownBy(() -> read(HEAD + "<s:Diagnostic code=\"geheim\"/></xmi:XMI>"))
				.isInstanceOf(XmiCodecException.class);

		assertThat(logged).singleElement().asString().contains("code").doesNotContain("geheim");
	}

	// ---- a set that opens nothing --------------------------------------

	@Test
	void aConfinedSetOpensOnlyItsOwnFiles() {
		ConfinedResourceSet confined = new ConfinedResourceSet();
		ServiceImplementation held = ServicesFactory.eINSTANCE.createServiceImplementation();
		ServiceInterface elsewhere = ServicesFactory.eINSTANCE.createServiceInterface();
		((InternalEObject) elsewhere).eSetProxyURI(URI.createURI("http://127.0.0.1:1/contract.xmi#/"));
		held.getServiceInterfaces().add(elsewhere);
		confined.createResource(URI.createURI("held.xmi")).getContents().add(held);

		assertThat(held.getServiceInterfaces().get(0).eIsProxy()).isTrue();
		assertThat(confined.getResources()).hasSize(1);
	}

	@Test
	void anEcoreWithADoctypeIsRefused() {
		String document = "<!DOCTYPE x [<!ENTITY a \"aaaaaaaaaa\">]>"
				+ model("").replace("name=\"m\"", "name=\"&a;&a;\"");

		assertThatThrownBy(() -> EcoreDocuments.read(document.getBytes(StandardCharsets.UTF_8), URI.createURI("urn:m"),
				new ConfinedResourceSet())).isInstanceOf(IllegalArgumentException.class);
	}

	// ---- writing -------------------------------------------------------

	private String write(EObject... roots) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		XmiCodec.write(out, sets, roots);
		return out.toString(StandardCharsets.UTF_8);
	}

	@Test
	void writingAnObjectLeavesItInItsContainer() throws IOException {
		ServiceProvider owner = ServicesFactory.eINSTANCE.createServiceProvider();
		ServiceImplementation part = ServicesFactory.eINSTANCE.createServiceImplementation();
		part.setName("part");
		owner.getImplementations().add(part);

		assertThat(write(part)).contains("part");

		assertThat(owner.getImplementations()).containsExactly(part);
		assertThat(part.eResource()).isNull();
	}

	@Test
	void theSameObjectsAreWrittenTheSameAgain() throws IOException {
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		implementation.getServiceInterfaces().add(contract);

		String first = write(implementation, contract);

		assertThat(first).contains("serviceInterfaces=\"/1\"");
		assertThat(write(implementation, contract)).isEqualTo(first);
		new ConfinedResourceSet().createResource(URI.createURI("own.xmi")).getContents()
				.addAll(List.of(implementation, contract));
		assertThat(write(implementation, contract)).as("and when they belong to somebody").isEqualTo(first);
		assertThat(contract.eResource().getURI()).isEqualTo(URI.createURI("own.xmi"));
	}
}
