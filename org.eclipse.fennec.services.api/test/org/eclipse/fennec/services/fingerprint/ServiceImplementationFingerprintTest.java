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
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.services.ApiKeyLocation;
import org.eclipse.fennec.services.ApiKeyScheme;
import org.eclipse.fennec.services.BearerTokenScheme;
import org.eclipse.fennec.services.Capability;
import org.eclipse.fennec.services.ConnectionScheme;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.MessagingFlavor;
import org.eclipse.fennec.services.MessagingOperationFlavor;
import org.eclipse.fennec.services.MessagingQos;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.ParameterBinding;
import org.eclipse.fennec.services.RestExceptionBinding;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.RestParameterBinding;
import org.eclipse.fennec.services.SecuritySchemeKind;
import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.ServiceException;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.UpdatePolicy;
import org.junit.jupiter.api.Test;

/**
 * The im1 scheme against the shared golden fixtures — see
 * {@link ServiceDescriptionFingerprintTest} for the parity contract
 * with the TS suite. Additionally pins the composition property (im1
 * folds sd1 in as opaque tokens) and the drift directions of the
 * three-valued reconnect check (ACQUISITION.md §11.1).
 */
class ServiceImplementationFingerprintTest {

	private static Path fixtureDir() {
		Path dir = Path.of("").toAbsolutePath();
		for (int up = 0; up < 4 && dir != null; up++, dir = dir.getParent()) {
			Path candidate = dir.resolve("itest/fixtures/fingerprint");
			if (Files.isDirectory(candidate)) {
				return candidate;
			}
		}
		throw new IllegalStateException("itest/fixtures/fingerprint not found");
	}

	private static String fixture(String name) throws Exception {
		String content = Files.readString(fixtureDir().resolve(name));
		return content.endsWith("\n") ? content.substring(0, content.length() - 1) : content;
	}

	private static ServiceImplementation loadFixtureImplementation() throws Exception {
		return loadFixtureImplementation("payment-impl.xmi");
	}

	private static ServiceImplementation loadFixtureImplementation(String file) throws Exception {
		ResourceSet rs = new ResourceSetImpl();
		rs.getResourceFactoryRegistry().getExtensionToFactoryMap()
				.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());
		rs.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
		Resource resource = rs.getResource(
				URI.createFileURI(fixtureDir().resolve(file).toString()), true);
		ServiceProvider provider = (ServiceProvider) resource.getContents().get(0);
		return provider.getImplementations().get(0);
	}

	// ------------------------------------------------------------------
	// Security schemes are endpoint — golden, and the extension rule
	// ------------------------------------------------------------------

	@Test
	void goldenSecuredCanonicalFormAndFingerprint() throws Exception {
		ServiceImplementation secured = loadFixtureImplementation("secure-payment-impl.xmi");

		assertThat(ServiceImplementationFingerprint.canonicalForm(secured))
				.as("the sch lines render where the flavor declares schemes, sorted by name")
				.isEqualTo(fixture("secure-payment-impl.canonical.txt"));
		assertThat(ServiceImplementationFingerprint.fingerprint(secured))
				.isEqualTo(fixture("secure-payment-impl.im1"));
	}

	@Test
	void aSchemeIsEndpointAndSchemesAreASet() throws Exception {
		ServiceImplementation open = loadFixtureImplementation();
		String before = ServiceImplementationFingerprint.fingerprint(open);
		RestFlavor flavor = (RestFlavor) open.getFlavors().get(0);
		BearerTokenScheme keycloak = ServicesFactory.eINSTANCE.createBearerTokenScheme();
		keycloak.setName("keycloak");
		keycloak.setIssuer("https://idp.example/realms/dim");
		ConnectionScheme gateway = ServicesFactory.eINSTANCE.createConnectionScheme();
		gateway.setName("gateway");
		gateway.setKind(SecuritySchemeKind.CONNECTION);
		flavor.getSecuritySchemes().addAll(List.of(keycloak, gateway));
		String declaredOneWay = ServiceImplementationFingerprint.fingerprint(open);

		assertThat(declaredOneWay)
				.as("how a caller proves itself is part of the endpoint")
				.isNotEqualTo(before);

		flavor.getSecuritySchemes().clear();
		flavor.getSecuritySchemes().addAll(List.of(gateway, keycloak));
		assertThat(ServiceImplementationFingerprint.fingerprint(open))
				.as("schemes are alternatives, their order says nothing")
				.isEqualTo(declaredOneWay);
	}

	@Test
	void anApiKeySaysWhereItTravels() throws Exception {
		ServiceImplementation open = loadFixtureImplementation();
		RestFlavor flavor = (RestFlavor) open.getFlavors().get(0);
		ApiKeyScheme key = ServicesFactory.eINSTANCE.createApiKeyScheme();
		key.setName("api_key");
		key.setKind(SecuritySchemeKind.API_KEY);
		key.setParameterName("api_key");
		flavor.getSecuritySchemes().add(key);

		assertThat(ServiceImplementationFingerprint.canonicalForm(open))
				.as("the TS twin renders the same line (service-implementation-fingerprint.test.ts)")
				.contains("    sch|ApiKeyScheme|api_key|kind=API_KEY|in=HEADER|parameterName=api_key\n");

		String inTheHeader = ServiceImplementationFingerprint.fingerprint(open);
		key.setIn(ApiKeyLocation.QUERY);
		assertThat(ServiceImplementationFingerprint.fingerprint(open))
				.as("a key in the query is called differently from one in a header")
				.isNotEqualTo(inTheHeader);
	}

	@Test
	void goldenCanonicalForm() throws Exception {
		assertThat(ServiceImplementationFingerprint.canonicalForm(loadFixtureImplementation()))
				.as("canonical text is frozen with the im1 tag")
				.isEqualTo(fixture("payment-impl.canonical.txt"));
	}

	@Test
	void goldenFingerprint() throws Exception {
		assertThat(ServiceImplementationFingerprint.fingerprint(loadFixtureImplementation()))
				.isEqualTo(fixture("payment-impl.im1"));
	}

	@Test
	void composesOverSd1NotOverTraversal() throws Exception {
		ServiceImplementation implementation = loadFixtureImplementation();
		String sd1 = ServiceDescriptionFingerprint.fingerprint(
				implementation.getServiceInterfaces().get(0));
		assertThat(ServiceImplementationFingerprint.canonicalForm(implementation))
				.contains("\n  c|" + sd1 + "\n");
	}

	@Test
	void contractDriftMovesTheHashThroughComposition() throws Exception {
		ServiceImplementation implementation = loadFixtureImplementation();
		String before = ServiceImplementationFingerprint.fingerprint(implementation);
		// contract drift only — nothing impl-specific changes
		implementation.getServiceInterfaces().get(0).getOperations().remove(1);
		assertThat(ServiceImplementationFingerprint.fingerprint(implementation)).isNotEqualTo(before);
	}

	@Test
	void endpointDriftMovesTheHashWithoutTouchingSd1() throws Exception {
		ServiceImplementation implementation = loadFixtureImplementation();
		String sd1Before = ServiceDescriptionFingerprint.fingerprint(
				implementation.getServiceInterfaces().get(0));
		String im1Before = ServiceImplementationFingerprint.fingerprint(implementation);

		org.eclipse.fennec.services.RestFlavor rest =
				(org.eclipse.fennec.services.RestFlavor) implementation.getFlavors().get(0);
		rest.setHost("http://elsewhere:8080");

		assertThat(ServiceDescriptionFingerprint.fingerprint(
				implementation.getServiceInterfaces().get(0)))
				.as("the contract is untouched — sd1 must not move")
				.isEqualTo(sd1Before);
		assertThat(ServiceImplementationFingerprint.fingerprint(implementation))
				.as("the endpoint moved — im1 must move (row 2 of the reconnect check)")
				.isNotEqualTo(im1Before);
	}

	@Test
	void updatePolicyReplacesAndGraceAreOutsideIm1() throws Exception {
		// #47: the lifecycle knobs from #44 are broker state machine
		// input, not "what is registered" — im1 must stay put.
		ServiceImplementation implementation = loadFixtureImplementation();
		String before = ServiceImplementationFingerprint.fingerprint(implementation);

		implementation.setUpdatePolicy(UpdatePolicy.DEPRECATE_AND_DRAIN);
		implementation.setCutoverGraceMillis(30_000L);
		ServiceImplementation predecessor = ServicesFactory.eINSTANCE.createServiceImplementation();
		predecessor.setName(implementation.getName());
		predecessor.setVersion("0.9.0");
		predecessor.setImplementationId(implementation.getImplementationId());
		implementation.setReplaces(predecessor);

		assertThat(ServiceImplementationFingerprint.fingerprint(implementation)).isEqualTo(before);
	}

	@Test
	void capabilitiesAreOutsideIm1() throws Exception {
		// #47: capabilities feed the lookup resolver, they do not change
		// the registration itself. Deliberate for im1; an im2 may revisit.
		ServiceImplementation implementation = loadFixtureImplementation();
		String before = ServiceImplementationFingerprint.fingerprint(implementation);

		implementation.getCapabilities().add(capability("services.contentType", "type", "application/xmi"));
		ServiceFlavor flavor = implementation.getFlavors().get(0);
		flavor.getCapabilities().add(capability("services.transport", "version", "http/1.1"));

		assertThat(ServiceImplementationFingerprint.fingerprint(implementation)).isEqualTo(before);
	}

	@Test
	void tagsAreOutsideIm1() throws Exception {
		// #273: tagging an implementation, or its contract, does not
		// change the registration.
		ServiceImplementation implementation = loadFixtureImplementation();
		String before = ServiceImplementationFingerprint.fingerprint(implementation);

		implementation.getTags().add("payment/method/card");
		implementation.getServiceInterfaces().get(0).getTags().add("payment/terms/instant");

		assertThat(ServiceImplementationFingerprint.fingerprint(implementation)).isEqualTo(before);
	}

	@Test
	void bindingsAreWireConfigurationAndMoveTheHash() throws Exception {
		// They used to be left out: im1 was frozen with its tag, and a
		// binding nobody read was decoration. Since #74 a consumer places
		// every argument where the binding says, so two implementations
		// differing only in bindings are NOT the same endpoint — and a
		// fingerprint that called them equal would be wrong about the one
		// thing it exists to answer.
		ServiceImplementation implementation = loadFixtureImplementation();
		RestFlavor rest = (RestFlavor) implementation.getFlavors().get(0);
		RestOperationFlavor operationFlavor = rest.getOperationFlavors().stream()
				.filter(RestOperationFlavor.class::isInstance)
				.map(RestOperationFlavor.class::cast)
				.findFirst()
				.orElseGet(() -> {
					RestOperationFlavor created = ServicesFactory.eINSTANCE.createRestOperationFlavor();
					created.setName("charge");
					created.setOperation(implementation.getServiceInterfaces().get(0).getOperations().get(0));
					rest.getOperationFlavors().add(created);
					return created;
				});
		String before = ServiceImplementationFingerprint.fingerprint(implementation);

		Parameter parameter = operationFlavor.getOperation().getParameters().isEmpty()
				? null
				: operationFlavor.getOperation().getParameters().get(0);
		RestParameterBinding binding = ServicesFactory.eINSTANCE.createRestParameterBinding();
		binding.setParameter(parameter);
		binding.setBinding(ParameterBinding.QUERY);
		binding.setWireName("cur");
		operationFlavor.getParameterBindings().add(binding);

		assertThat(ServiceImplementationFingerprint.fingerprint(implementation))
				.as("a declared binding is part of the registration")
				.isNotEqualTo(before);
		assertThat(ServiceImplementationFingerprint.canonicalForm(implementation))
				.contains("pb|" + parameter.getName() + "|binding=QUERY|wireName=cur");
	}

	@Test
	void anExceptionBindingSaysWhichStatusAnErrorTravelsAs() throws Exception {
		ServiceImplementation implementation = loadFixtureImplementation();
		RestFlavor rest = (RestFlavor) implementation.getFlavors().get(0);
		RestOperationFlavor operationFlavor = (RestOperationFlavor) rest.getOperationFlavors().get(0);
		String before = ServiceImplementationFingerprint.fingerprint(implementation);

		ServiceException declared = ServicesFactory.eINSTANCE.createServiceException();
		declared.setName("InsufficientFunds");
		declared.setType("example.InsufficientFunds");
		implementation.getServiceInterfaces().get(0).getExceptions().add(declared);
		RestExceptionBinding binding = ServicesFactory.eINSTANCE.createRestExceptionBinding();
		binding.setException(declared);
		binding.setStatus(409);
		operationFlavor.getExceptionBindings().add(binding);

		assertThat(ServiceImplementationFingerprint.canonicalForm(implementation))
				.contains("xb|InsufficientFunds|status=409");
		assertThat(ServiceImplementationFingerprint.fingerprint(implementation)).isNotEqualTo(before);
	}

	@Test
	void anImplementationWithoutBindingsHashesAsItAlwaysDid() throws Exception {
		// The extension rule of docs/FINGERPRINTS.md: the grammar may grow,
		// but nothing that was computable before may move. The golden
		// fixture declares no bindings, and its im1 is unchanged.
		ServiceImplementation implementation = loadFixtureImplementation();

		assertThat(ServiceImplementationFingerprint.canonicalForm(implementation))
				.doesNotContain("pb|")
				.doesNotContain("xb|");
	}

	private static Capability capability(String namespace, String key, String value) {
		Capability capability = ServicesFactory.eINSTANCE.createCapability();
		capability.setNamespace(namespace);
		StringProperty attribute = ServicesFactory.eINSTANCE.createStringProperty();
		attribute.setName(key);
		attribute.setValue(value);
		capability.getAttributes().add(attribute);
		return capability;
	}

	@Test
	void docTextDoesNotMoveTheHash() throws Exception {
		ServiceImplementation implementation = loadFixtureImplementation();
		String before = ServiceImplementationFingerprint.fingerprint(implementation);
		implementation.setDescription("now with a description");
		assertThat(ServiceImplementationFingerprint.fingerprint(implementation)).isEqualTo(before);
	}

	@Test
	void messagingFlavorFieldsAreCovered() {
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		implementation.setName("messaging-impl");
		implementation.setImplementationId("fixture:messaging:1");
		MessagingFlavor flavor = ServicesFactory.eINSTANCE.createMessagingFlavor();
		flavor.setName("mqtt");
		flavor.setKind(FlavorKind.MQTT);
		flavor.setChannel("ddsr/rpc/req/payments");
		flavor.setReplyChannel("ddsr/rpc/res/payments");
		flavor.setDefaultQos(MessagingQos.AT_LEAST_ONCE);
		flavor.getBrokers().add("tcp://localhost:1883");
		MessagingOperationFlavor charge = ServicesFactory.eINSTANCE.createMessagingOperationFlavor();
		charge.setName("charge");
		charge.setChannel("billing/debit");
		flavor.getOperationFlavors().add(charge);
		implementation.getFlavors().add(flavor);

		String canonical = ServiceImplementationFingerprint.canonicalForm(implementation);
		// The line both languages pin, character for character.
		assertThat(canonical).contains("F|MessagingFlavor|mqtt|kind=MQTT|brokers=1:tcp://localhost:1883"
				+ "|channel=ddsr/rpc/req/payments|replyChannel=ddsr/rpc/res/payments|exchange="
				+ "|defaultQos=AT_LEAST_ONCE");
		assertThat(canonical).contains("o|MessagingOperationFlavor|charge|operation=|consumes=0:|produces=0:"
				+ "|channel=billing/debit|replyChannel=|qos=AT_MOST_ONCE");
	}

	@Test
	void whereACallTravelsIsTheEndpoint() {
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		implementation.setName("messaging-impl");
		implementation.setImplementationId("fixture:messaging:2");
		MessagingFlavor flavor = ServicesFactory.eINSTANCE.createMessagingFlavor();
		flavor.setName("amqp");
		flavor.setKind(FlavorKind.AMQP);
		flavor.setChannel("ddsr.rpc.payments");
		flavor.getBrokers().add("amqp://localhost:5672");
		implementation.getFlavors().add(flavor);
		String before = ServiceImplementationFingerprint.fingerprint(implementation);

		// Another exchange, another place for answers, another protocol:
		// each is another endpoint, and the fingerprint moves.
		flavor.setExchange("calls");
		String otherExchange = ServiceImplementationFingerprint.fingerprint(implementation);
		assertThat(otherExchange).isNotEqualTo(before);

		flavor.setReplyChannel("ddsr.rpc.answers");
		String otherReply = ServiceImplementationFingerprint.fingerprint(implementation);
		assertThat(otherReply).isNotEqualTo(otherExchange);

		flavor.setKind(FlavorKind.MQTT);
		assertThat(ServiceImplementationFingerprint.fingerprint(implementation)).isNotEqualTo(otherReply);
	}

	@Test
	void nullYieldsNull() {
		assertThat(ServiceImplementationFingerprint.fingerprint(null)).isNull();
		assertThat(ServiceImplementationFingerprint.canonicalForm(null)).isNull();
	}

	@Test
	void theOrderInWhichBindingsAreListedDoesNotMatter() throws Exception {
		String oneWay = ServiceImplementationFingerprint.canonicalForm(bound(List.of("amount", "currency")));

		assertThat(ServiceImplementationFingerprint.canonicalForm(bound(List.of("currency", "amount"))))
				.isEqualTo(oneWay);
		assertThat(oneWay.lines().map(String::strip).filter(line -> line.startsWith("pb|") || line.startsWith("xb|")))
				.containsExactly("pb|amount|binding=QUERY|wireName=amount", "pb|currency|binding=QUERY|wireName=currency",
						"xb|amount|status=409", "xb|currency|status=409");
	}

	/** One operation whose parameters and errors of these names are bound in this order. */
	private static ServiceImplementation bound(List<String> names) {
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		implementation.setImplementationId("fixture:bound:1");
		RestFlavor flavor = ServicesFactory.eINSTANCE.createRestFlavor();
		RestOperationFlavor operation = ServicesFactory.eINSTANCE.createRestOperationFlavor();
		flavor.getOperationFlavors().add(operation);
		implementation.getFlavors().add(flavor);
		for (String name : names) {
			Parameter parameter = ServicesFactory.eINSTANCE.createParameter();
			parameter.setName(name);
			RestParameterBinding placed = ServicesFactory.eINSTANCE.createRestParameterBinding();
			placed.setParameter(parameter);
			placed.setBinding(ParameterBinding.QUERY);
			placed.setWireName(name);
			operation.getParameterBindings().add(placed);
			ServiceException declared = ServicesFactory.eINSTANCE.createServiceException();
			declared.setName(name);
			RestExceptionBinding answered = ServicesFactory.eINSTANCE.createRestExceptionBinding();
			answered.setException(declared);
			answered.setStatus(409);
			operation.getExceptionBindings().add(answered);
		}
		return implementation;
	}
}
