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


package org.eclipse.fennec.tags.ddsr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.Flow;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.m2x.ocl.engine.internal.OclEngineImpl;
import org.eclipse.fennec.m2x.ocl.engine.internal.OclSettingDelegateFactory;
import org.eclipse.fennec.m2x.ocl.parser.OclParserSupport;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.RemoteServiceRegistry;
import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.ServiceEventType;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.eclipse.fennec.services.invocation.ServiceMethods;
import org.eclipse.fennec.tags.EffectiveTag;
import org.eclipse.fennec.tags.MatchMode;
import org.eclipse.fennec.tags.TagChange;
import org.eclipse.fennec.tags.TagChangeKind;
import org.eclipse.fennec.tags.TagOrigin;
import org.eclipse.fennec.tags.TagRegistry;
import org.eclipse.fennec.tags.TagsFactory;
import org.eclipse.fennec.tags.TagsPackage;
import org.eclipse.fennec.tags.service.TagStore;
import org.eclipse.fennec.tags.service.TagSubjects.Subject;
import org.eclipse.fennec.tags.service.core.TagServiceImpl;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The tags on the services registry (#275): the registry's contracts and
 * implementations as targets, and the Tags contract over the service —
 * including that every operation the document declares finds the method
 * the generic distribution will call.
 */
class TagsOnDdsrTest {

	@BeforeAll
	static void registerOcl() {
		EStructuralFeature.Internal.SettingDelegate.Factory.Registry.INSTANCE.put(
				"http://www.eclipse.org/fennec/m2x/ocl/1.0",
				new OclSettingDelegateFactory(new OclEngineImpl(new OclParserSupport())));
		((EStructuralFeature.Internal) TagsPackage.Literals.TAG__PATH).setSettingDelegate(null);
	}

	/** A catalog holding a registry the test builds. */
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
			return registry;
		}

		@Override
		public Diagnostic snapshot() {
			throw new UnsupportedOperationException();
		}
	}

	private static final class MemoryStore implements TagStore {
		@Override
		public TagRegistry load() {
			return TagsFactory.eINSTANCE.createTagRegistry();
		}

		@Override
		public void save(TagRegistry registry) {
		}
	}

	private final FakeCatalog catalog = new FakeCatalog();
	private final RegistrationEvents events = new RegistrationEvents(Runnable::run);
	private TagsEndpoint endpoint;

	@BeforeEach
	void setUp() {
		ServiceInterface payment = contract("Payment");
		payment.getTags().add("payment/terms/instant");
		catalog.registry.getCatalog().add(payment);
		catalog.registry.getCatalog().add(contract("InstallmentPlan"));

		ServiceProvider provider = ServicesFactory.eINSTANCE.createServiceProvider();
		provider.setName("payments-card");
		ServiceImplementation card = ServicesFactory.eINSTANCE.createServiceImplementation();
		card.setName("card-rest");
		card.getServiceInterfaces().add(payment);
		card.getServiceInterfaces().add(catalog.registry.getCatalog().get(1));
		card.getTags().add("payment/method/card");
		StringProperty scheme = ServicesFactory.eINSTANCE.createStringProperty();
		scheme.setName("payment.scheme");
		scheme.setValue("card");
		card.getProperties().add(scheme);
		provider.getImplementations().add(card);
		catalog.registry.getProviders().add(provider);
		catalog.registry.getImplementations().add(card);

		TagServiceImpl service = new TagServiceImpl(new MemoryStore());
		service.addSubjects(new DdsrTagSubjects(catalog, events));
		service.putTag(null, "payment", null, null, false);
		service.putTag("payment", "method", null, null, false);
		service.putTag("payment/method", "card", null, null, true);
		service.putTag("payment", "terms", null, null, false);
		service.putTag("payment/terms", "instant", null, null, true);
		service.putTag("payment/terms", "installment", null, null, false);
		endpoint = new TagsEndpoint(service);
	}

	@Test
	void contractsAreKeyedByNameAndImplementationsByProviderAndContract() {
		DdsrTagSubjects subjects = new DdsrTagSubjects(catalog, events);

		assertThat(subjects.subjects(DdsrTagSubjects.CONTRACT)).extracting(Subject::key)
				.containsExactly("Payment", "InstallmentPlan");
		assertThat(subjects.subjects(DdsrTagSubjects.IMPLEMENTATION)).extracting(Subject::key)
				.containsExactly("payments-card/Payment", "payments-card/InstallmentPlan");
		assertThat(subjects.subjects(DdsrTagSubjects.IMPLEMENTATION).iterator().next().properties())
				.containsEntry("payment.scheme", "card")
				.containsEntry("ddsr.provider.name", "payments-card");
	}

	@Test
	void anImplementationWithAVersionIsKeyedWithIt() {
		catalog.registry.getImplementations().get(0).setVersion("1.2.0");

		assertThat(new DdsrTagSubjects(catalog, events).subjects(DdsrTagSubjects.IMPLEMENTATION))
				.extracting(Subject::key, Subject::family).containsExactly(
						tuple("payments-card/Payment@1.2.0", "payments-card/Payment"),
						tuple("payments-card/InstallmentPlan@1.2.0", "payments-card/InstallmentPlan"));
		assertThat(endpoint.find(List.of("payment/method"), MatchMode.ANY, "implementation").getKeys())
				.containsExactly("payments-card/InstallmentPlan@1.2.0", "payments-card/Payment@1.2.0");
		assertThat(endpoint.tagsOf("implementation", "payments-card/Payment").getTags()).hasSize(1);
	}

	@Test
	void aPropertyDoesNotSayWhoTheProviderIs() {
		for (String name : List.of("ddsr.provider.name", "DDSR.Implementation.Name", "ddsr.principal.subject")) {
			StringProperty claim = ServicesFactory.eINSTANCE.createStringProperty();
			claim.setName(name);
			claim.setValue("somebody-else");
			catalog.registry.getImplementations().get(0).getProperties().add(claim);
		}

		endpoint.putRule("payment/terms/instant", "implementation",
				"(|(ddsr.provider.name=somebody-else)(ddsr.implementation.name=somebody-else)"
						+ "(ddsr.principal.subject=somebody-else))");

		assertThat(endpoint.find(List.of("payment/terms/instant"), MatchMode.ANY, "implementation").getKeys()).isEmpty();
	}

	@Test
	void registrationsAreHandedOnTogetherAndNeverOnTheThreadThatReportsThem() {
		Queue<Runnable> work = new ArrayDeque<>();
		RegistrationEvents apart = new RegistrationEvents(work::add);
		List<Integer> batches = new ArrayList<>();
		int[] missed = new int[1];
		apart.onRegistered(new RegistrationEvents.Listener() {
			@Override
			public void registered(List<ServiceProvider> providers) {
				batches.add(providers.size());
			}

			@Override
			public void missed() {
				missed[0]++;
			}
		});
		ServiceEvent event = registered(catalog.registry.getImplementations().get(0));

		apart.publish(event);
		apart.publish(event);
		assertThat(batches).as("the broker's thread did nothing").isEmpty();
		assertThat(work).hasSize(1);
		work.remove().run();
		assertThat(batches).containsExactly(2);

		for (int i = 0; i <= RegistrationEvents.MOST_WAITING; i++) {
			apart.publish(event);
		}
		work.remove().run();
		assertThat(missed[0]).as("more than it keeps: look at everything").isEqualTo(1);
		assertThat(batches).hasSize(1);

		apart.resyncRequired();
		work.remove().run();
		assertThat(missed[0]).as("the broker lost an event").isEqualTo(2);
	}

	@Test
	void afterAMissedRegistrationEverythingThereIsAsks() {
		List<Subject> heard = new ArrayList<>();
		new DdsrTagSubjects(catalog, events).onRegistered(heard::addAll);

		events.resyncRequired();

		assertThat(heard).extracting(Subject::key).containsExactly("Payment", "InstallmentPlan",
				"payments-card/Payment", "payments-card/InstallmentPlan");
	}

	@Test
	void whatTheRegistryAsksForIsCarriedWhereTheTagAllowsIt() {
		assertThat(endpoint.tagsOf("contract", "Payment").getTags())
				.extracting(EffectiveTag::getPath, EffectiveTag::getOrigin)
				.containsExactly(tuple("payment/terms/instant", TagOrigin.SOURCE));
		assertThat(endpoint.find(List.of("payment/method"), MatchMode.ANY, "implementation").getKeys())
				.containsExactly("payments-card/InstallmentPlan", "payments-card/Payment");
	}

	@Test
	void anAdministratorTagsAContractTheRegistryHolds() {
		endpoint.assign("payment/terms/installment", "contract", "InstallmentPlan");

		assertThat(endpoint.find(List.of("payment/terms"), MatchMode.ANY, "contract").getKeys())
				.containsExactly("InstallmentPlan", "Payment");
		assertThat(endpoint.find(List.of("payment/terms/installment"), null, "contract").getKeys())
				.as("no mode means ANY").containsExactly("InstallmentPlan");
	}

	@Test
	void theTreeTravelsAsOneRegistryWithoutAssignments() {
		endpoint.assign("payment/terms/installment", "contract", "InstallmentPlan");

		TagRegistry tree = endpoint.tags();

		assertThat(tree.getTags()).hasSize(1);
		assertThat(tree.getAssignments()).isEmpty();
	}

	@Test
	void everyOperationOfTheContractFindsItsMethod() throws Exception {
		ServiceInterface contract = contractDocument();

		assertThat(contract.getOperations()).hasSize(15);
		for (ServiceOperation operation : contract.getOperations()) {
			Optional<?> method = ServiceMethods.find(endpoint, operation.getName(), operation.getParameters().size());
			assertThat(method).as(operation.getName()).isPresent();
		}
	}

	@Test
	void theContractsTypesResolveToTheTagModel() throws Exception {
		ServiceInterface contract = contractDocument();
		EcoreUtil.resolveAll(contract);

		ServiceOperation find = contract.getOperations().get(6);
		assertThat(find.getParameters().get(1).getEType()).isSameAs(TagsPackage.Literals.MATCH_MODE);
		assertThat(find.getReturnValue().getEType()).isSameAs(TagsPackage.Literals.FOUND_TARGETS);
	}

	// ------------------------------------------------------------------

	private static ServiceInterface contract(String name) {
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		contract.setName(name);
		contract.setVersion("1.0.0");
		return contract;
	}

	private static ServiceInterface contractDocument() throws Exception {
		ResourceSet resourceSet = new ResourceSetImpl();
		resourceSet.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
		resourceSet.getPackageRegistry().put(TagsPackage.eNS_URI, TagsPackage.eINSTANCE);
		resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap().put("*", new XMIResourceFactoryImpl());
		Resource resource = resourceSet.createResource(URI.createURI("tags-api.xmi"));
		// Read where it is authored: the bundle carries it, the test classpath does not.
		try (InputStream in = Files.newInputStream(Path.of("resources", "tags-api.xmi"))) {
			resource.load(in, null);
		}
		return (ServiceInterface) resource.getContents().get(1);
	}

	@Test
	void aRegistrationAsksForTheTagsOfItsImplementationAndContracts() {
		DdsrTagSubjects subjects = new DdsrTagSubjects(catalog, events);
		List<Subject> heard = new ArrayList<>();
		subjects.onRegistered(heard::addAll);

		events.publish(registered(catalog.registry.getImplementations().get(0)));

		assertThat(heard).extracting(Subject::kind, Subject::key, Subject::requestedTags).contains(
				tuple("implementation", "payments-card/Payment", List.of("payment/method/card")),
				tuple("contract", "Payment", List.of("payment/terms/instant")));
	}

	@Test
	void whatARegistrationMayNotGiveItselfBecomesARequest() {
		TagServiceImpl service = new TagServiceImpl(new MemoryStore());
		DdsrTagSubjects subjects = new DdsrTagSubjects(catalog, events);
		service.addSubjects(subjects);
		service.putTag(null, "payment", null, null, false);
		TagsEndpoint tags = new TagsEndpoint(service);
		assertThat(tags.requestedTags().getRequests()).extracting(r -> r.getPath() + " " + r.getTarget().getKey())
				.as("present when the source arrived: nothing exists yet, everything is asked — once per target")
				.containsExactlyInAnyOrder("payment/method/card payments-card/Payment",
						"payment/method/card payments-card/InstallmentPlan", "payment/terms/instant Payment");

		tags.discardRequestedTag("payment/terms/instant", "contract", "Payment");
		tags.acceptRequestedTag("payment/method/card", "implementation", "payments-card/Payment");
		tags.acceptRequestedTag("payment/method/card", "implementation", "payments-card/InstallmentPlan");
		assertThat(tags.requestedTags().getRequests()).isEmpty();
		assertThat(tags.tagsOf("implementation", "payments-card/Payment").getTags())
				.extracting(EffectiveTag::getPath).contains("payment/method/card");

		events.publish(registered(catalog.registry.getImplementations().get(0)));
		assertThat(tags.requestedTags().getRequests()).extracting(r -> r.getPath())
				.as("the discarded one comes back with the next registration").containsExactly("payment/terms/instant");
	}

	private static ServiceEvent registered(ServiceImplementation implementation) {
		ServiceProvider copy = EcoreUtil.copy((ServiceProvider) implementation.eContainer());
		ServiceReference reference = ServicesFactory.eINSTANCE.createServiceReference();
		reference.setId("ref-1");
		reference.setProvider(copy);
		ServiceEvent event = ServicesFactory.eINSTANCE.createServiceEvent();
		event.setType(ServiceEventType.REGISTERED);
		event.setReference(reference);
		return event;
	}

	@Test
	void aRuleReadsTheImplementationsProperties() {
		endpoint.putRule("payment/method/card", "implementation", "(payment.scheme=card)");

		assertThat(endpoint.tagsOf("implementation", "payments-card/Payment").getTags())
				.extracting(EffectiveTag::getPath, EffectiveTag::getOrigin)
				.contains(tuple("payment/method/card", TagOrigin.RULE));
		assertThat(endpoint.rules().getRules()).hasSize(1);
	}

	@Test
	void theChangesReachEveryReceiverInOrder() {
		List<TagChange> first = new ArrayList<>();
		List<TagChange> second = new ArrayList<>();
		endpoint.changes().subscribe(receiver(first));
		endpoint.changes().subscribe(receiver(second));

		endpoint.assign("payment/terms/installment", "contract", "InstallmentPlan");
		endpoint.putRule("payment/method/card", "implementation", "(payment.scheme=card)");

		assertThat(first).extracting(TagChange::getKind).containsExactly(TagChangeKind.ASSIGNED, TagChangeKind.RULE_PUT);
		assertThat(second).extracting(TagChange::getKind).containsExactly(TagChangeKind.ASSIGNED, TagChangeKind.RULE_PUT);
	}

	@Test
	void aReceiverGetsOnlyWhatItAskedFor() {
		List<TagChange> slow = new ArrayList<>();
		Flow.Subscription[] subscription = new Flow.Subscription[1];
		endpoint.changes().subscribe(new Flow.Subscriber<>() {
			@Override
			public void onSubscribe(Flow.Subscription s) {
				subscription[0] = s;
			}

			@Override
			public void onNext(TagChange item) {
				slow.add(item);
			}

			@Override
			public void onError(Throwable throwable) {
			}

			@Override
			public void onComplete() {
			}
		});

		endpoint.assign("payment/terms/installment", "contract", "InstallmentPlan");
		assertThat(slow).isEmpty();
		subscription[0].request(1);
		assertThat(slow).hasSize(1);
	}

	private static Flow.Subscriber<TagChange> receiver(List<TagChange> into) {
		return new Flow.Subscriber<>() {
			@Override
			public void onSubscribe(Flow.Subscription subscription) {
				subscription.request(Long.MAX_VALUE);
			}

			@Override
			public void onNext(TagChange item) {
				into.add(item);
			}

			@Override
			public void onError(Throwable throwable) {
			}

			@Override
			public void onComplete() {
			}
		};
	}
}
