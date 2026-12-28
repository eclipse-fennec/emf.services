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

package org.eclipse.fennec.services.fingerprint;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.services.Delivery;
import org.eclipse.fennec.services.IntProperty;
import org.eclipse.fennec.services.OverflowPolicy;
import org.eclipse.fennec.services.CatalogStatus;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.ModelReference;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.ServiceException;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.StringListProperty;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.UpdatePolicy;
import org.eclipse.fennec.services.FloatProperty;
import org.eclipse.fennec.services.DoubleProperty;
import org.junit.jupiter.api.Test;

/**
 * The {@code sd1} scheme. The golden test against
 * {@code itest/fixtures/fingerprint/} is the cross-language parity
 * anchor: the TS implementation must produce byte-identical canonical
 * text and the same hash for the same fixture — a drift on either side
 * fails one of the two suites.
 */
class ServiceDescriptionFingerprintTest {

	// ------------------------------------------------------------------
	// Golden fixture — shared with the TS test suite
	// ------------------------------------------------------------------

	private static Path fixtureDir() {
		Path dir = Path.of("").toAbsolutePath();
		for (int up = 0; up < 4 && dir != null; up++, dir = dir.getParent()) {
			Path candidate = dir.resolve("itest/fixtures/fingerprint");
			if (Files.isDirectory(candidate)) {
				return candidate;
			}
		}
		throw new IllegalStateException("itest/fixtures/fingerprint not found above " + Path.of("").toAbsolutePath());
	}

	private static String fixture(String name) throws Exception {
		String content = Files.readString(fixtureDir().resolve(name));
		// Editors and git may add a trailing newline; the canonical form
		// has none by definition.
		return content.endsWith("\n") ? content.substring(0, content.length() - 1) : content;
	}

	private static ServiceInterface loadFixtureInterface() throws Exception {
		return loadFixtureInterface("payment.xmi");
	}

	private static ServiceInterface loadFixtureInterface(String file) throws Exception {
		ResourceSet rs = new ResourceSetImpl();
		rs.getResourceFactoryRegistry().getExtensionToFactoryMap()
				.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());
		rs.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
		Resource resource = rs.getResource(
				URI.createFileURI(fixtureDir().resolve(file).toString()), true);
		return (ServiceInterface) resource.getContents().get(0);
	}

	// ------------------------------------------------------------------
	// The security requirement is contract — golden, and the extension rule
	// ------------------------------------------------------------------

	@Test
	void goldenSecuredCanonicalFormAndFingerprint() throws Exception {
		ServiceInterface secured = loadFixtureInterface("secure-payment.xmi");

		assertThat(ServiceDescriptionFingerprint.canonicalForm(secured))
				.as("the sec lines render where a requirement is declared, scopes sorted")
				.isEqualTo(fixture("secure-payment.canonical.txt"));
		assertThat(ServiceDescriptionFingerprint.fingerprint(secured))
				.isEqualTo(fixture("secure-payment.sd1"));
	}

	@Test
	void goldenPropertyValues() throws Exception {
		ServiceInterface contract = loadFixtureInterface("property-values.xmi");

		assertThat(ServiceDescriptionFingerprint.canonicalForm(contract))
				.as("each kind of list and model says what is in it")
				.isEqualTo(fixture("property-values.canonical.txt"));
		assertThat(ServiceDescriptionFingerprint.fingerprint(contract)).isEqualTo(fixture("property-values.sd1"));
	}

	/** A package may be loaded from a file or a bundle; its nsURI is what both languages know it by. */
	@Test
	void aResolvedTypeIsAddressedByItsNsUriWhereverItWasLoadedFrom() {
		EClass inner = EcoreFactory.eINSTANCE.createEClass();
		inner.setName("Order");
		EPackage inline = EcoreFactory.eINSTANCE.createEPackage();
		inline.setName("inline");
		inline.setNsURI("urn:shop/inline");
		inline.getEClassifiers().add(inner);
		EPackage shop = EcoreFactory.eINSTANCE.createEPackage();
		shop.setName("shop");
		shop.setNsURI("urn:shop");
		shop.getESubpackages().add(inline);
		new ResourceImpl(URI.createURI("file:/models/shop.ecore")).getContents().add(shop);

		assertThat(ServiceDescriptionFingerprint.eTypeUri(inner)).isEqualTo("urn:shop#//inline/Order");
	}

	@Test
	void aSecurityRequirementIsContract() {
		ServiceInterface open = minimal("Payment");
		open.getOperations().add(operation("charge", "double"));
		ServiceInterface secured = minimal("Payment");
		secured.getOperations().add(operation("charge", "double"));
		SecurityRequirement requirement = ServicesFactory.eINSTANCE.createSecurityRequirement();
		requirement.setAuthenticated(true);
		secured.setSecurity(requirement);

		assertThat(ServiceDescriptionFingerprint.fingerprint(secured))
				.as("who may call is part of what the contract promises")
				.isNotEqualTo(ServiceDescriptionFingerprint.fingerprint(open));
		assertThat(ServiceDescriptionFingerprint.canonicalForm(open))
				.as("a contract that states nothing renders no sec line — the extension rule")
				.doesNotContain("sec|");
	}

	@Test
	void scopesAreASet() {
		ServiceInterface a = minimal("Payment");
		SecurityRequirement ra = ServicesFactory.eINSTANCE.createSecurityRequirement();
		ra.setAuthenticated(true);
		ra.getScopes().addAll(List.of("payment:write", "payment:read"));
		a.setSecurity(ra);
		ServiceInterface b = minimal("Payment");
		SecurityRequirement rb = ServicesFactory.eINSTANCE.createSecurityRequirement();
		rb.setAuthenticated(true);
		rb.getScopes().addAll(List.of("payment:read", "payment:write"));
		b.setSecurity(rb);

		assertThat(ServiceDescriptionFingerprint.fingerprint(a))
				.as("all scopes are required, so their order says nothing")
				.isEqualTo(ServiceDescriptionFingerprint.fingerprint(b));
	}

	@Test
	void goldenCanonicalForm() throws Exception {
		ServiceInterface payment = loadFixtureInterface();

		assertThat(ServiceDescriptionFingerprint.canonicalForm(payment))
				.as("canonical text is frozen with the sd1 tag — a diff here is either "
						+ "a broken implementation or requires a new scheme tag")
				.isEqualTo(fixture("payment.canonical.txt"));
	}

	@Test
	void goldenFingerprint() throws Exception {
		ServiceInterface payment = loadFixtureInterface();

		assertThat(ServiceDescriptionFingerprint.fingerprint(payment))
				.isEqualTo(fixture("payment.sd1"));
	}

	// ------------------------------------------------------------------
	// Scheme rules
	// ------------------------------------------------------------------

	private static ServiceInterface minimal(String name) {
		ServiceInterface si = ServicesFactory.eINSTANCE.createServiceInterface();
		si.setName(name);
		si.setVersion("1.0.0");
		return si;
	}

	private static ServiceOperation operation(String name, String returnType) {
		ServiceOperation op = ServicesFactory.eINSTANCE.createServiceOperation();
		op.setName(name);
		Parameter result = ServicesFactory.eINSTANCE.createParameter();
		result.setName("result");
		result.setType(returnType);
		op.setReturnValue(result);
		return op;
	}

	/** An EClass nobody can resolve — a foreign provider's metamodel. */
	private static EClass proxyEClass(String uri) {
		EClass proxy = EcoreFactory.eINSTANCE.createEClass();
		((InternalEObject) proxy).eSetProxyURI(URI.createURI(uri));
		return proxy;
	}

	@Test
	void nullInterfaceHasNoFingerprint() {
		assertThat(ServiceDescriptionFingerprint.fingerprint(null)).isNull();
		assertThat(ServiceDescriptionFingerprint.canonicalForm(null)).isNull();
	}

	@Test
	void valueFormatIsTagColonSixtyFourHex() {
		String fingerprint = ServiceDescriptionFingerprint.fingerprint(minimal("A"));

		assertThat(fingerprint).matches("sd1:[0-9a-f]{64}");
	}

	@Test
	void descriptionsDoNotMoveTheHash() {
		ServiceInterface plain = minimal("Payment");
		ServiceInterface documented = minimal("Payment");
		documented.setDescription("doc text is not contract");

		assertThat(ServiceDescriptionFingerprint.fingerprint(documented))
				.isEqualTo(ServiceDescriptionFingerprint.fingerprint(plain));
	}

	@Test
	void tagsDoNotMoveTheHash() {
		// #273: tagging a contract does not change what it is.
		ServiceInterface plain = minimal("Payment");
		ServiceInterface tagged = minimal("Payment");
		tagged.getTags().add("payment/terms/instant");

		assertThat(ServiceDescriptionFingerprint.fingerprint(tagged))
				.isEqualTo(ServiceDescriptionFingerprint.fingerprint(plain));
	}

	@Test
	void deprecationMetadataDoesNotMoveTheHashButStatusDoes() {
		ServiceInterface plain = minimal("Payment");

		ServiceInterface withReason = minimal("Payment");
		withReason.setDeprecationReason("superseded");
		assertThat(ServiceDescriptionFingerprint.fingerprint(withReason))
				.as("deprecationReason is catalog state, not contract")
				.isEqualTo(ServiceDescriptionFingerprint.fingerprint(plain));

		ServiceInterface deprecated = minimal("Payment");
		deprecated.setStatus(CatalogStatus.DEPRECATED);
		assertThat(ServiceDescriptionFingerprint.fingerprint(deprecated))
				.as("status is part of the canonical form")
				.isNotEqualTo(ServiceDescriptionFingerprint.fingerprint(plain));
	}

	@Test
	void updatePolicyAndReplacedByAreOutsideTheSd1Grammar() {
		// #47: sd1 is frozen with its tag; lifecycle knobs added later
		// (#44) must not move it — otherwise a policy change would move
		// the catalog address of every implementation of the interface.
		ServiceInterface plain = minimal("Payment");

		ServiceInterface withPolicy = minimal("Payment");
		withPolicy.setUpdatePolicy(UpdatePolicy.HARD_CUTOVER);
		assertThat(ServiceDescriptionFingerprint.fingerprint(withPolicy))
				.as("updatePolicy is lifecycle metadata, not contract")
				.isEqualTo(ServiceDescriptionFingerprint.fingerprint(plain));

		ServiceInterface withSuccessor = minimal("Payment");
		withSuccessor.setReplacedBy(minimal("Payment2"));
		assertThat(ServiceDescriptionFingerprint.fingerprint(withSuccessor))
				.as("replacedBy is a migration hint, not contract")
				.isEqualTo(ServiceDescriptionFingerprint.fingerprint(plain));
	}

	@Test
	void operationOrderIsContract() {
		ServiceInterface ab = minimal("Payment");
		ab.getOperations().add(operation("a", "void"));
		ab.getOperations().add(operation("b", "void"));

		ServiceInterface ba = minimal("Payment");
		ba.getOperations().add(operation("b", "void"));
		ba.getOperations().add(operation("a", "void"));

		assertThat(ServiceDescriptionFingerprint.fingerprint(ab))
				.as("positional cross-refs (//@operations.N) make declared order meaningful")
				.isNotEqualTo(ServiceDescriptionFingerprint.fingerprint(ba));
	}

	@Test
	void exceptionOrderIsNot() {
		ServiceInterface first = minimal("Payment");
		first.getExceptions().add(exception("A"));
		first.getExceptions().add(exception("B"));

		ServiceInterface second = minimal("Payment");
		second.getExceptions().add(exception("B"));
		second.getExceptions().add(exception("A"));

		assertThat(ServiceDescriptionFingerprint.fingerprint(first))
				.isEqualTo(ServiceDescriptionFingerprint.fingerprint(second));
	}

	private static ServiceException exception(String name) {
		ServiceException ex = ServicesFactory.eINSTANCE.createServiceException();
		ex.setName(name);
		ex.setType("com.example." + name);
		return ex;
	}

	@Test
	void exceptionPropertiesSortByName() {
		ServiceException ex1 = exception("Boom");
		StringProperty z = ServicesFactory.eINSTANCE.createStringProperty();
		z.setName("z");
		z.setValue("1");
		StringProperty a = ServicesFactory.eINSTANCE.createStringProperty();
		a.setName("a");
		a.setValue("2");
		ex1.getProperties().add(z);
		ex1.getProperties().add(a);
		ServiceInterface first = minimal("Payment");
		first.getExceptions().add(ex1);

		ServiceException ex2 = exception("Boom");
		StringProperty a2 = ServicesFactory.eINSTANCE.createStringProperty();
		a2.setName("a");
		a2.setValue("2");
		StringProperty z2 = ServicesFactory.eINSTANCE.createStringProperty();
		z2.setName("z");
		z2.setValue("1");
		ex2.getProperties().add(a2);
		ex2.getProperties().add(z2);
		ServiceInterface second = minimal("Payment");
		second.getExceptions().add(ex2);

		assertThat(ServiceDescriptionFingerprint.fingerprint(first))
				.isEqualTo(ServiceDescriptionFingerprint.fingerprint(second));
	}

	@Test
	void parameterDetailsAreContract() {
		ServiceInterface base = minimal("Payment");
		ServiceOperation op = operation("charge", "double");
		Parameter p = ServicesFactory.eINSTANCE.createParameter();
		p.setName("amount");
		p.setType("double");
		p.setIndex(0);
		op.getParameters().add(p);
		base.getOperations().add(op);
		String baseFingerprint = ServiceDescriptionFingerprint.fingerprint(base);

		p.setOptional(true);

		assertThat(ServiceDescriptionFingerprint.fingerprint(base)).isNotEqualTo(baseFingerprint);
	}

	@Test
	void pipesAndBackslashesInNamesCannotForgeLines() {
		ServiceInterface tricky = minimal("Pay|ment\\");
		ServiceInterface other = minimal("Pay");

		String canonical = ServiceDescriptionFingerprint.canonicalForm(tricky);

		assertThat(canonical).startsWith("I|Pay\\|ment\\\\|version=");
		assertThat(ServiceDescriptionFingerprint.fingerprint(tricky))
				.isNotEqualTo(ServiceDescriptionFingerprint.fingerprint(other));
	}

	@Test
	void emptyStringListStaysDistinguishableFromSingleEmptyElement() {
		ServiceInterface withEmptyList = minimal("Payment");
		ServiceException exEmpty = exception("Boom");
		StringListProperty emptyList = ServicesFactory.eINSTANCE.createStringListProperty();
		emptyList.setName("tags");
		exEmpty.getProperties().add(emptyList);
		withEmptyList.getExceptions().add(exEmpty);

		ServiceInterface withEmptyElement = minimal("Payment");
		ServiceException exElement = exception("Boom");
		StringListProperty singleEmpty = ServicesFactory.eINSTANCE.createStringListProperty();
		singleEmpty.setName("tags");
		singleEmpty.getValue().add("");
		exElement.getProperties().add(singleEmpty);
		withEmptyElement.getExceptions().add(exElement);

		assertThat(ServiceDescriptionFingerprint.fingerprint(withEmptyList))
				.as("the count prefix keeps 0 elements apart from 1 empty element")
				.isNotEqualTo(ServiceDescriptionFingerprint.fingerprint(withEmptyElement));
	}

	// ------------------------------------------------------------------
	// Typed slots and multiplicity (#41)

	@Test
	void unresolvedMetamodelTypeRendersItsUri() {
		ServiceInterface si = minimal("DataSetService");
		ServiceOperation get = ServicesFactory.eINSTANCE.createServiceOperation();
		get.setName("get");
		Parameter result = ServicesFactory.eINSTANCE.createParameter();
		result.setName("result");
		result.setEType(proxyEClass("http://example.org/atlas/1.0#//DataSet"));
		get.setReturnValue(result);
		si.getOperations().add(get);

		assertThat(ServiceDescriptionFingerprint.canonicalForm(si))
				.as("a broker hashes a contract whose metamodel it does not have")
				.contains("O|get|returnType=|returnEType=http://example.org/atlas/1.0#//DataSet");
	}

	@Test
	void resolvedClassifierRendersTheSameUriAsAProxy() {
		ServiceInterface resolved = minimal("S");
		ServiceOperation opResolved = ServicesFactory.eINSTANCE.createServiceOperation();
		opResolved.setName("get");
		Parameter fromRegistry = ServicesFactory.eINSTANCE.createParameter();
		fromRegistry.setName("result");
		fromRegistry.setEType(ServicesPackage.eINSTANCE.getParameter());
		opResolved.setReturnValue(fromRegistry);
		resolved.getOperations().add(opResolved);

		ServiceInterface proxied = minimal("S");
		ServiceOperation opProxied = ServicesFactory.eINSTANCE.createServiceOperation();
		opProxied.setName("get");
		Parameter fromWire = ServicesFactory.eINSTANCE.createParameter();
		fromWire.setName("result");
		fromWire.setEType(proxyEClass(ServicesPackage.eNS_URI + "#//Parameter"));
		opProxied.setReturnValue(fromWire);
		proxied.getOperations().add(opProxied);

		assertThat(ServiceDescriptionFingerprint.fingerprint(resolved))
				.as("resolving the metamodel must not change what the contract IS")
				.isEqualTo(ServiceDescriptionFingerprint.fingerprint(proxied));
	}

	@Test
	void singleValuedSlotHashesTheSameHoweverItStatesItsLowerBound() {
		// A factory-built Parameter answers the model default 1, one
		// parsed from a document written before the bounds existed
		// answers nothing, and an optional parameter written consistently
		// says 0. All three mean "one value, may be omitted" — and
		// 'optional' already carries that.
		ServiceInterface silent = minimal("Payment");
		ServiceOperation opSilent = operation("charge", "double");
		Parameter pSilent = ServicesFactory.eINSTANCE.createParameter();
		pSilent.setName("currency");
		pSilent.setType("string");
		pSilent.setOptional(true);
		opSilent.getParameters().add(pSilent);
		silent.getOperations().add(opSilent);

		ServiceInterface consistent = minimal("Payment");
		ServiceOperation opConsistent = operation("charge", "double");
		Parameter pConsistent = ServicesFactory.eINSTANCE.createParameter();
		pConsistent.setName("currency");
		pConsistent.setType("string");
		pConsistent.setOptional(true);
		pConsistent.setLowerBound(0);
		opConsistent.getParameters().add(pConsistent);
		consistent.getOperations().add(opConsistent);

		assertThat(ServiceDescriptionFingerprint.fingerprint(silent))
				.isEqualTo(ServiceDescriptionFingerprint.fingerprint(consistent));
	}

	@Test
	void aListOfInstancesIsADifferentContractThanOneInstance() {
		ServiceInterface one = minimal("DataSetService");
		ServiceOperation getOne = operation("list", "DataSet");
		one.getOperations().add(getOne);

		ServiceInterface many = minimal("DataSetService");
		ServiceOperation getMany = operation("list", "DataSet");
		getMany.getReturnValue().setUpperBound(-1);
		many.getOperations().add(getMany);

		assertThat(ServiceDescriptionFingerprint.canonicalForm(many))
				.contains("|returnLower=1|returnUpper=-1");
		assertThat(ServiceDescriptionFingerprint.fingerprint(many))
				.as("the gap issue #41 closes: list and get were indistinguishable")
				.isNotEqualTo(ServiceDescriptionFingerprint.fingerprint(one));
	}

	/** The same slot as a value, as a promise and as a stream — the twin of the TypeScript cases. */
	private static ServiceInterface sensor(Delivery delivery, boolean asArgument) {
		ServiceInterface sensor = minimal("Sensor");
		ServiceOperation readings = ServicesFactory.eINSTANCE.createServiceOperation();
		readings.setName("readings");
		Parameter value = ServicesFactory.eINSTANCE.createParameter();
		value.setName(asArgument ? "samples" : "result");
		value.setType("double");
		value.setUpperBound(-1);
		if (delivery != null) {
			value.setDelivery(delivery);
		}
		if (asArgument) {
			readings.getParameters().add(value);
		} else {
			readings.setReturnValue(value);
		}
		sensor.getOperations().add(readings);
		return sensor;
	}

	@Test
	void aStreamIsAnotherContractThanAListOfTheSameType() {
		assertThat(ServiceDescriptionFingerprint.fingerprint(sensor(Delivery.STREAM, false)))
				.isNotEqualTo(ServiceDescriptionFingerprint.fingerprint(sensor(Delivery.VALUE, false)));
		assertThat(ServiceDescriptionFingerprint.canonicalForm(sensor(Delivery.STREAM, false)))
				.contains("|returnDelivery=STREAM");
		assertThat(ServiceDescriptionFingerprint.canonicalForm(sensor(Delivery.STREAM, true)))
				.contains("|delivery=STREAM");
	}

	/** A broadcast is another exchange than a stream, and what it may lose is part of it (#252). */
	@Test
	void aBroadcastRendersItsOverflowPolicyAndBothMoveTheHash() {
		ServiceInterface failing = sensor(Delivery.BROADCAST, false);
		assertThat(ServiceDescriptionFingerprint.canonicalForm(failing))
				.as("the default policy renders as well: it is what the receiver is promised")
				.contains("|returnDelivery=BROADCAST|returnOverflow=FAIL");
		assertThat(ServiceDescriptionFingerprint.fingerprint(failing))
				.isNotEqualTo(ServiceDescriptionFingerprint.fingerprint(sensor(Delivery.STREAM, false)));

		ServiceInterface latestWins = sensor(Delivery.BROADCAST, false);
		latestWins.getOperations().get(0).getReturnValue().setOverflow(OverflowPolicy.DISCARD_OLDEST);
		assertThat(ServiceDescriptionFingerprint.canonicalForm(latestWins))
				.contains("|returnDelivery=BROADCAST|returnOverflow=DISCARD_OLDEST");
		assertThat(ServiceDescriptionFingerprint.fingerprint(latestWins))
				.isNotEqualTo(ServiceDescriptionFingerprint.fingerprint(failing));
		assertThat(ServiceDescriptionFingerprint.canonicalForm(sensor(Delivery.STREAM, false)))
				.as("only a broadcast says what a receiver may lose")
				.doesNotContain("verflow");
	}

	@Test
	void aPromiseIsTheSameContractAsAValue() {
		assertThat(ServiceDescriptionFingerprint.fingerprint(sensor(Delivery.PROMISE, false)))
				.as("it says when the value comes, not what it is")
				.isEqualTo(ServiceDescriptionFingerprint.fingerprint(sensor(Delivery.VALUE, false)));
		assertThat(ServiceDescriptionFingerprint.canonicalForm(sensor(Delivery.PROMISE, false)))
				.doesNotContain("elivery");
	}

	@Test
	void aSlotThatSaysNothingIsAValueAndRendersNothing() {
		assertThat(ServiceDescriptionFingerprint.fingerprint(sensor(null, false)))
				.isEqualTo(ServiceDescriptionFingerprint.fingerprint(sensor(Delivery.VALUE, false)));
		assertThat(ServiceDescriptionFingerprint.canonicalForm(sensor(Delivery.VALUE, false)))
				.doesNotContain("elivery");
	}

	/**
	 * The payload models a contract pins (#256): one line each, sorted by
	 * nsURI — the same text the TypeScript side renders.
	 */
	@Test
	void thePinnedPayloadModelsAreRenderedSortedAndMoveTheHash() {
		ServiceInterface readings = ServicesFactory.eINSTANCE.createServiceInterface();
		readings.setName("Readings");
		readings.setVersion("1.0.0");
		String without = ServiceDescriptionFingerprint.fingerprint(readings);
		ModelReference b = ServicesFactory.eINSTANCE.createModelReference();
		b.setNsURI("http://b.example/1.0");
		ModelReference a = ServicesFactory.eINSTANCE.createModelReference();
		a.setNsURI("http://a.example/1.0");
		a.setFingerprint("fp1:aaa");
		readings.getModels().add(b);
		readings.getModels().add(a);

		assertThat(ServiceDescriptionFingerprint.canonicalForm(readings)).isEqualTo(
				"I|Readings|version=1.0.0|status=ACTIVE\n"
						+ "  M|http://a.example/1.0|fingerprint=fp1:aaa\n"
						+ "  M|http://b.example/1.0|fingerprint=");
		assertThat(ServiceDescriptionFingerprint.fingerprint(readings)).isNotEqualTo(without);

		String pinned = ServiceDescriptionFingerprint.fingerprint(readings);
		a.setFingerprint("fp1:bbb");
		assertThat(ServiceDescriptionFingerprint.fingerprint(readings))
				.as("another version of a payload model is another contract").isNotEqualTo(pinned);
	}

	/**
	 * #380: metadata per operation that nothing enforces is still
	 * contract — last in the operation block, sorted by name, and only
	 * where there is any. The TS test pins the same text.
	 */
	@Test
	void operationPropertiesAreContractSortedAndOnlyWhereThereAreAny() {
		ServiceInterface lights = minimal("Lights");
		ServiceException busy = exception("Busy");
		lights.getExceptions().add(busy);
		ServiceOperation toggle = ServicesFactory.eINSTANCE.createServiceOperation();
		toggle.setName("toggle");
		toggle.getExceptions().add(busy);
		lights.getOperations().add(toggle);
		String without = ServiceDescriptionFingerprint.fingerprint(lights);
		assertThat(ServiceDescriptionFingerprint.canonicalForm(lights))
				.as("an operation without properties renders as before").doesNotContain("pr|");

		IntProperty timed = ServicesFactory.eINSTANCE.createIntProperty();
		timed.setName("matter.timedInvoke");
		timed.setValue(1);
		StringProperty privilege = ServicesFactory.eINSTANCE.createStringProperty();
		privilege.setName("matter.privilege");
		privilege.setValue("OPERATE");
		toggle.getProperties().add(timed);
		toggle.getProperties().add(privilege);

		assertThat(ServiceDescriptionFingerprint.canonicalForm(lights)).isEqualTo(
				"I|Lights|version=1.0.0|status=ACTIVE\n"
						+ "  X|Busy|type=com.example.Busy|version=\n"
						+ "  O|toggle|returnType=\n"
						+ "    x|Busy\n"
						+ "    pr|S|matter.privilege|value=OPERATE\n"
						+ "    pr|i|matter.timedInvoke|value=1");
		String operate = ServiceDescriptionFingerprint.fingerprint(lights);
		assertThat(operate).isNotEqualTo(without);

		privilege.setValue("MANAGE");
		assertThat(ServiceDescriptionFingerprint.fingerprint(lights))
				.as("another value is another contract").isNotEqualTo(operate);
	}

	@Test
	void theOrderInWhichErrorsAreListedDoesNotMatter() {
		assertThat(ServiceDescriptionFingerprint.canonicalForm(raising("Busy", "Absent")))
				.isEqualTo(ServiceDescriptionFingerprint.canonicalForm(raising("Absent", "Busy")))
				.contains("    x|Absent\n    x|Busy");
	}

	private static ServiceInterface raising(String... errors) {
		ServiceInterface lights = ServicesFactory.eINSTANCE.createServiceInterface();
		lights.setName("Lights");
		ServiceOperation toggle = ServicesFactory.eINSTANCE.createServiceOperation();
		toggle.setName("toggle");
		lights.getOperations().add(toggle);
		for (String error : errors) {
			ServiceException declared = ServicesFactory.eINSTANCE.createServiceException();
			declared.setName(error);
			lights.getExceptions().add(declared);
			toggle.getExceptions().add(declared);
		}
		return lights;
	}

	@Test
	void minusZeroIsZero() {
		assertThat(ServiceDescriptionFingerprint.canonicalForm(weighing(-0.0f, -0.0)))
				.isEqualTo(ServiceDescriptionFingerprint.canonicalForm(weighing(0.0f, 0.0)));
		assertThat(ServiceDescriptionFingerprint.canonicalForm(weighing(1.5f, 2.5)))
				.contains("bits:3fc00000").contains("bits:4004000000000000");
	}

	private static ServiceInterface weighing(float single, double twice) {
		ServiceInterface scales = ServicesFactory.eINSTANCE.createServiceInterface();
		scales.setName("Scales");
		ServiceOperation weigh = ServicesFactory.eINSTANCE.createServiceOperation();
		weigh.setName("weigh");
		scales.getOperations().add(weigh);
		FloatProperty f = ServicesFactory.eINSTANCE.createFloatProperty();
		f.setName("f");
		f.setValue(single);
		DoubleProperty d = ServicesFactory.eINSTANCE.createDoubleProperty();
		d.setName("d");
		d.setValue(twice);
		weigh.getProperties().add(f);
		weigh.getProperties().add(d);
		return scales;
	}
}
