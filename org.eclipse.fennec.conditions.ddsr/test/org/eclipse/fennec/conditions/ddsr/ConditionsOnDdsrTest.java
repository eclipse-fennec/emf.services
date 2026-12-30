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

package org.eclipse.fennec.conditions.ddsr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.util.EcoreUtil.Copier;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.conditions.ConditionsPackage;
import org.eclipse.fennec.conditions.service.Expressions.Outcome;
import org.eclipse.fennec.conditions.service.InvalidConditionException;
import org.eclipse.fennec.conditions.service.ServiceSource.Offer;
import org.eclipse.fennec.m2x.ocl.api.OclEngine;
import org.eclipse.fennec.m2x.ocl.engine.OclEngines;
import org.eclipse.fennec.m2x.ocl.parser.OclParserSupport;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.RemoteServiceRegistry;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.junit.jupiter.api.Test;

/** The registry as source, OCL over it, and the contract document (#388). */
class ConditionsOnDdsrTest {

	private static final class FakeCatalog implements BrokerCatalog {

		final RemoteServiceRegistry registry = ServicesFactory.eINSTANCE.createRemoteServiceRegistry();

		@Override
		public Diagnostic addCatalogEntry(ServiceInterface serviceInterface, String requestor) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Diagnostic deprecateCatalogEntry(ServiceInterface serviceInterface, String requestor) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Diagnostic removeCatalogEntry(ServiceInterface serviceInterface, String requestor) {
			throw new UnsupportedOperationException();
		}

		@Override
		public RemoteServiceRegistry getRegistry() {
			// As the broker does: a copy for every call.
			Copier copier = new Copier();
			RemoteServiceRegistry copy = (RemoteServiceRegistry) copier.copy(registry);
			copier.copyAll(registry.getProviders());
			copier.copyReferences();
			return copy;
		}

		@Override
		public Diagnostic snapshot() {
			throw new UnsupportedOperationException();
		}
	}

	private static final String SAME_REGION = "self.implementations->exists(a | a.offers('A') and "
			+ "self.implementations->exists(b | b.offers('B') and b.prop('region') = a.prop('region')))";

	private final FakeCatalog catalog = new FakeCatalog();
	private final RegistryChanges changes = new RegistryChanges();
	private final RegistrySource source = new RegistrySource(catalog, changes);
	private final OclExpressions expressions = new OclExpressions(OclEngines.create(new OclParserSupport()));

	@Test
	void anImplementationIsOfferedOncePerContractWithItsProperties() {
		provide("one", "eu", "A", "B");

		assertThat(source.offers()).containsExactly(
				new Offer("A", Map.of("ddsr.provider.name", "one", "ddsr.implementation.name", "one-impl", "region", "eu")),
				new Offer("B", Map.of("ddsr.provider.name", "one", "ddsr.implementation.name", "one-impl", "region", "eu")));
	}

	@Test
	void anyEventOfTheBrokerIsAChange() throws Exception {
		int[] told = new int[1];
		AutoCloseable listening = source.onChange(() -> told[0]++);

		changes.publish(ServicesFactory.eINSTANCE.createServiceEvent());
		listening.close();
		changes.publish(ServicesFactory.eINSTANCE.createServiceEvent());

		assertThat(told[0]).isEqualTo(1);
	}

	@Test
	void theModelIsACopyThatLeadsNowhereElse() {
		provide("one", "eu", "A");

		RemoteServiceRegistry model = (RemoteServiceRegistry) source.model();

		assertThat(EcoreUtil.equals(model.getCatalog(), catalog.registry.getCatalog())).isTrue();
		ServiceImplementation implementation = model.getImplementations().get(0);
		assertThat(implementation).isNotSameAs(catalog.registry.getImplementations().get(0));
		assertThat(implementation.getServiceInterfaces().get(0)).isSameAs(model.getCatalog().get(0));
		assertThat(implementation.eContainer()).isSameAs(model.getProviders().get(0));
	}

	@Test
	void anExpressionRelatesTwoServices() {
		expressions.check(SAME_REGION);
		provide("one", "eu", "A");
		provide("two", "us", "B");
		assertThat(expressions.evaluate(SAME_REGION, source.model())).isEqualTo(new Outcome(false, null));

		provide("three", "eu", "B");
		assertThat(expressions.evaluate(SAME_REGION, source.model())).isEqualTo(new Outcome(true, null));
	}

	@Test
	void anExpressionCanUseAFilter() {
		provide("one", "eu", "A");

		assertThat(expressions.evaluate("self.implementations->exists(i | i.fulfils('(region=eu)'))", source.model()))
				.isEqualTo(new Outcome(true, null));
		assertThat(expressions.evaluate("self.implementations->exists(i | i.fulfils('(region=us)'))", source.model()))
				.isEqualTo(new Outcome(false, null));
	}

	@Test
	void anExpressionThatDoesNotFitTheModelIsRefused() {
		for (String wrong : new String[] { "self.implementations->exists(", "self.nothingLikeThat->isEmpty()",
				"self.implementations->exists(i | i.nam = 'x')", "self.implementations->exists(i | i.offerz('A'))",
				"nothing->isEmpty()" }) {
			assertThatThrownBy(() -> expressions.check(wrong)).as(wrong).isInstanceOf(InvalidConditionException.class);
		}
	}

	@Test
	void whatTheModelHasIsAccepted() {
		for (String right : new String[] { "implementations->notEmpty()", "self.providers->size() >= 2",
				"self.implementations->exists(i | not i.name.oclIsUndefined() and i.oclIsKindOf(ServiceImplementation))",
				"self.implementations->exists(i | i.properties->exists(p | p.oclAsType(StringProperty).value = 'x'))",
				"let r : String = 'eu' in self.implementations->exists(i | i.prop('region') = r)",
				"self.implementations->select(i | i.offers('B'))->collect(i | i.prop('region'))->asSet()->size() = 1" }) {
			expressions.check(right);
			assertThat(expressions.evaluate(right, source.model()).problem()).as(right).isNull();
		}
	}

	@Test
	void whatIsNoAnswerIsAProblem() {
		provide("one", "eu", "A");

		assertThat(expressions.evaluate("self.implementations->size()", source.model()))
				.satisfies(outcome -> assertThat(outcome.holds()).isFalse())
				.satisfies(outcome -> assertThat(outcome.problem()).contains("1"));
		assertThat(expressions.evaluate("1 / 0 > 1", source.model()).problem()).isNotBlank();
		assertThat(expressions.evaluate("self.implementations->exists(i | i.fulfils('(region'))", source.model()).problem())
				.isNotBlank();
	}

	@Test
	void aRegularExpressionEndsWithTheTimeLimit() {
		String text = "a".repeat(400);
		for (String operation : List.of("matches('a*a*a*a*a*a*b')", "match('a*a*a*a*a*a*b')",
				"replaceAll('a*a*a*a*a*a*b', 'x') = 'x'", "replaceFirst('a*a*a*a*a*a*b', 'x') = 'x'")) {
			Outcome outcome = assertTimeoutPreemptively(Duration.ofSeconds(20),
					() -> expressions.evaluate("'" + text + "'." + operation, source.model()));

			assertThat(outcome.holds()).as(operation).isFalse();
			assertThat(outcome.problem()).as(operation).isNotBlank();
		}
	}

	@Test
	void regularExpressionsAnswerAsTheyDid() {
		for (String right : List.of("'eu-west'.matches('eu-.*')", "'eu-west'.match('eu-.*')",
				"not 'us'.matches('eu-.*')", "'a1b2'.replaceAll('[0-9]', '#') = 'a#b#'",
				"'a1b2'.replaceFirst('([0-9])', '<$1>') = 'a<1>b2'")) {
			expressions.check(right);
			assertThat(expressions.evaluate(right, source.model())).as(right).isEqualTo(new Outcome(true, null));
		}
		assertThat(expressions.evaluate("'a'.matches('(')", source.model()).problem()).isNotBlank();
	}

	@Test
	void anErrorIsAProblemOfTheExpression() {
		OclEngine failing = (OclEngine) Proxy.newProxyInstance(OclEngine.class.getClassLoader(),
				new Class<?>[] { OclEngine.class }, (proxy, method, arguments) -> {
					throw new StackOverflowError();
				});

		Outcome outcome = new OclExpressions(failing).evaluate("true", source.model());

		assertThat(outcome.holds()).isFalse();
		assertThat(outcome.problem()).contains("StackOverflowError");
	}

	@Test
	void aPropertyDoesNotSayWhoTheProviderIs() {
		provide("one", "eu", "A");
		StringProperty claim = ServicesFactory.eINSTANCE.createStringProperty();
		claim.setName("DDSR.Provider.Name");
		claim.setValue("somebody-else");
		catalog.registry.getImplementations().get(0).getProperties().add(claim);

		assertThat(source.offers().iterator().next().properties()).containsEntry("ddsr.provider.name", "one")
				.doesNotContainValue("somebody-else");
	}

	@Test
	void aProviderCannotSayWhatOnlyTheBrokerSays() {
		provide("one", "eu", "A");
		StringProperty claim = ServicesFactory.eINSTANCE.createStringProperty();
		claim.setName("ddsr.principal.subject");
		claim.setValue("somebody-else");
		catalog.registry.getImplementations().get(0).getProperties().add(claim);

		assertThat(source.offers().iterator().next().properties()).doesNotContainKey("ddsr.principal.subject");
	}

	@Test
	void theSameProblemIsReportedOnce() {
		provide("one", "eu", "A");
		provide("two", "eu", "A");

		assertThat(expressions.evaluate("self.implementations->forAll(i | i.nam = 'x')", source.model()).problem())
				.containsOnlyOnce("nam");
	}

	@Test
	void theContractFitsTheEndpointAndTheModel() throws Exception {
		ServiceInterface contract = contractDocument();
		EcoreUtil.resolveAll(contract);

		assertThat(contract.getOperations()).hasSize(8);
		for (ServiceOperation operation : contract.getOperations()) {
			assertThat(Arrays.stream(ConditionsEndpoint.class.getMethods())
					.filter(method -> method.getName().equals(operation.getName())
							&& method.getParameterCount() == operation.getParameters().size()))
					.as(operation.getName()).hasSize(1);
		}
		assertThat(contract.getOperations().get(0).getParameters().get(0).getEType())
				.isSameAs(ConditionsPackage.Literals.CONDITION_DEFINITION);
		assertThat(contract.getOperations().get(4).getReturnValue().getEType())
				.isSameAs(ConditionsPackage.Literals.CONDITION_STATE);
	}

	// ------------------------------------------------------------------

	private void provide(String name, String region, String... contracts) {
		ServiceImplementation implementation = ServicesFactory.eINSTANCE.createServiceImplementation();
		implementation.setName(name + "-impl");
		for (String contract : contracts) {
			ServiceInterface entry = ServicesFactory.eINSTANCE.createServiceInterface();
			entry.setName(contract);
			catalog.registry.getCatalog().add(entry);
			implementation.getServiceInterfaces().add(entry);
		}
		StringProperty property = ServicesFactory.eINSTANCE.createStringProperty();
		property.setName("region");
		property.setValue(region);
		implementation.getProperties().add(property);
		ServiceProvider provider = ServicesFactory.eINSTANCE.createServiceProvider();
		provider.setName(name);
		provider.getImplementations().add(implementation);
		catalog.registry.getProviders().add(provider);
		catalog.registry.getImplementations().add(implementation);
	}

	private static ServiceInterface contractDocument() throws Exception {
		ResourceSet resourceSet = new ResourceSetImpl();
		resourceSet.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
		resourceSet.getPackageRegistry().put(ConditionsPackage.eNS_URI, ConditionsPackage.eINSTANCE);
		resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap().put("*", new XMIResourceFactoryImpl());
		Resource resource = resourceSet.createResource(URI.createURI("conditions-api.xmi"));
		// Read where it is authored: the bundle carries it, the test classpath does not.
		try (InputStream in = Files.newInputStream(Path.of("resources", "conditions-api.xmi"))) {
			resource.load(in, null);
		}
		return (ServiceInterface) resource.getContents().get(1);
	}
}
