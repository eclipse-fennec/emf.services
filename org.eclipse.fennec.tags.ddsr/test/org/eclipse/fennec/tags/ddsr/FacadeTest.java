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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Flow;

import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.m2x.ocl.engine.internal.OclEngineImpl;
import org.eclipse.fennec.m2x.ocl.engine.internal.OclSettingDelegateFactory;
import org.eclipse.fennec.m2x.ocl.parser.OclParserSupport;
import org.eclipse.fennec.services.LocalServiceRegistry;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.RemoteServiceRegistry;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;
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
import org.eclipse.fennec.services.broker.core.BrokerSessions;
import org.eclipse.fennec.services.broker.core.exception.CatalogEntryNotFound;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.eclipse.fennec.services.fingerprint.ServiceDescriptionFingerprint;
import org.eclipse.fennec.services.fingerprint.ServiceImplementationFingerprint;
import org.eclipse.fennec.services.provider.rest.RestDispatcher;
import org.eclipse.fennec.tags.TagRegistry;
import org.eclipse.fennec.tags.TagsFactory;
import org.eclipse.fennec.tags.TagsPackage;
import org.eclipse.fennec.tags.service.TagStore;
import org.eclipse.fennec.tags.service.TagSubjects;
import org.eclipse.fennec.tags.service.core.TagServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.service.component.ComponentServiceObjects;

import jakarta.ws.rs.container.AsyncResponse;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

/**
 * The facade's pieces (#279): what a tag lets a caller see, the lookup and
 * the events narrowed to it, and the broker's own contracts answered at
 * the facade's address.
 */
class FacadeTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	@BeforeAll
	static void registerOcl() {
		EStructuralFeature.Internal.SettingDelegate.Factory.Registry.INSTANCE.put(
				"http://www.eclipse.org/fennec/m2x/ocl/1.0",
				new OclSettingDelegateFactory(new OclEngineImpl(new OclParserSupport())));
		((EStructuralFeature.Internal) TagsPackage.Literals.TAG__PATH).setSettingDelegate(null);
	}

	/** The broker's lookup adapter, as the facade calls it: by name and arity. */
	public static final class FakeLookup {
		final List<ServiceProvider> providers = new ArrayList<>();

		public LocalServiceRegistry getServiceReferences(String interfaceName, String filter, String flavors,
				String consumerId, String fingerprint) {
			LocalServiceRegistry answer = F.createLocalServiceRegistry();
			for (ServiceProvider provider : providers) {
				ServiceProvider copy = EcoreUtil.copy(provider);
				ServiceReference reference = F.createServiceReference();
				reference.setId("ref-" + provider.getName());
				for (ServiceInterface served : provider.getImplementations().get(0).getServiceInterfaces()) {
					StringProperty contractFingerprint = F.createStringProperty();
					contractFingerprint.setName("ddsr.fingerprint." + served.getName());
					contractFingerprint.setValue("sd1:" + served.getName());
					reference.getProperties().add(contractFingerprint);
				}
				reference.setProvider(copy);
				answer.getProviders().add(copy);
				answer.getReferences().add(reference);
			}
			return answer;
		}
	}

	/** The broker's events adapter: hands out a publisher the test drives. */
	public static final class FakeEvents {
		Flow.Subscriber<? super ServiceEvent> subscriber;

		public Flow.Publisher<ServiceEvent> events() {
			return s -> {
				subscriber = s;
				s.onSubscribe(new Flow.Subscription() {
					@Override
					public void request(long n) {
					}

					@Override
					public void cancel() {
					}
				});
			};
		}
	}

	private TagServiceImpl tags;

	@BeforeEach
	void setUp() {
		tags = new TagServiceImpl(new TagStore() {
			@Override
			public TagRegistry load() {
				return TagsFactory.eINSTANCE.createTagRegistry();
			}

			@Override
			public void save(TagRegistry registry) {
			}
		});
		tags.addSubjects(new TagSubjects() {
			@Override
			public Set<String> kinds() {
				return Set.of("contract", "implementation");
			}

			@Override
			public Collection<Subject> subjects(String kind) {
				return "implementation".equals(kind)
						? List.of(new Subject(kind, "card/Payment", Map.of(), List.of()),
								new Subject(kind, "paypal/Payment", Map.of(), List.of()))
						: List.of(new Subject(kind, "Payment", Map.of(), List.of()));
			}
		});
		tags.putTag(null, "payment", null, null, false);
		tags.putTag("payment", "card", null, null, false);
		tags.putTag(null, "other", null, null, false);
		tags.assign("payment/card", "implementation", "card/Payment");
	}

	@Test
	void aTagShowsWhatItsImplementationsOrContractsCarry() {
		Visibility card = Visibility.under(tags, "payment");

		assertThat(shown(card, provider("card", "Payment"))).containsExactly("Payment");
		assertThat(shown(card, provider("paypal", "Payment"))).isEmpty();
		assertThat(shown(card, provider("ddsr-broker", "BrokerLookup")))
				.as("the broker's own consumer contracts are always there").containsExactly("BrokerLookup");

		tags.assign("payment", "contract", "Payment");
		assertThat(shown(Visibility.under(tags, "payment"), provider("paypal", "Payment")))
				.as("a tagged contract shows every implementation of it").containsExactly("Payment");
	}

	private static Set<String> shown(Visibility visible, ServiceProvider provider) {
		return ScopedLookup.names(visible.contractsOf(provider.getImplementations().get(0)));
	}

	@Test
	void theLookupKeepsOnlyWhatTheTagCovers() throws Throwable {
		FakeLookup broker = new FakeLookup();
		broker.providers.add(provider("card", "Payment"));
		broker.providers.add(provider("paypal", "Payment"));
		Set<String> shown = ConcurrentHashMap.newKeySet();

		LocalServiceRegistry answer = new ScopedLookup(() -> broker, tags, "payment", shown)
				.getServiceReferences("Payment", null, null, null, null);

		assertThat(answer.getReferences()).extracting(ServiceReference::getId).containsExactly("ref-card");
		assertThat(answer.getProviders()).extracting(ServiceProvider::getName).containsExactly("card");
		assertThat(shown).containsExactly("ref-card");
		assertThat(new ScopedLookup(() -> broker, tags, "other", shown)
				.getServiceReferences("Payment", null, null, null, null).getReferences()).isEmpty();
	}

	@Test
	void theBrokersOwnContractsAreAnsweredAtTheFacade() throws Throwable {
		FakeLookup broker = new FakeLookup();
		ServiceProvider self = provider("ddsr-broker", "BrokerLookup");
		RestFlavor flavor = F.createRestFlavor();
		flavor.setBasePath("/ddsr/rest/references");
		self.getImplementations().get(0).getFlavors().add(flavor);
		broker.providers.add(self);

		LocalServiceRegistry answer = new ScopedLookup(() -> broker, tags, "payment/card", ConcurrentHashMap.newKeySet())
				.getServiceReferences("BrokerLookup", null, null, null, null);

		assertThat(((RestFlavor) answer.getProviders().get(0).getImplementations().get(0).getFlavors().get(0))
				.getBasePath()).isEqualTo("/ddsr/rest/scoped/payment/card/references");
	}

	@Test
	void theEventsPassWhatTheTagCoversAndWhatBecomesOfIt() throws Throwable {
		FakeEvents broker = new FakeEvents();
		Set<String> shown = ConcurrentHashMap.newKeySet();
		shown.add("ref-looked-up");
		List<ServiceEvent> heard = new ArrayList<>();
		new ScopedEvents(() -> broker, tags, "payment", shown).events().subscribe(new Flow.Subscriber<>() {
			@Override
			public void onSubscribe(Flow.Subscription subscription) {
			}

			@Override
			public void onNext(ServiceEvent item) {
				heard.add(item);
			}

			@Override
			public void onError(Throwable throwable) {
			}

			@Override
			public void onComplete() {
			}
		});

		broker.subscriber.onNext(event(ServiceEventType.REGISTERED, "ref-card", provider("card", "Payment")));
		broker.subscriber.onNext(event(ServiceEventType.REGISTERED, "ref-paypal", provider("paypal", "Payment")));
		broker.subscriber.onNext(event(ServiceEventType.UNREGISTERING, "ref-paypal", null));
		broker.subscriber.onNext(event(ServiceEventType.UNREGISTERING, "ref-card", null));
		broker.subscriber.onNext(event(ServiceEventType.UNREGISTERING, "ref-looked-up", null));

		assertThat(heard).extracting(e -> e.getType() + " " + e.getReference().getId()).containsExactly(
				"REGISTERED ref-card", "UNREGISTERING ref-card", "UNREGISTERING ref-looked-up");
	}

	@Test
	void theRoleIsAskedForBeforeTheTag() {
		tags.moveTag("payment/card", "payment", "cards");
		List<String> documentsRead = new ArrayList<>();
		TagFacade facade = facade(documentsRead);

		assertThat(status(facade, "payment")).as("nobody").isEqualTo(401);
		CallPrincipal.set(principal("service-provider"));
		assertThat(status(facade, "payment")).isEqualTo(403);
		assertThat(status(facade, "made-up")).as("the same as for a tag there is").isEqualTo(403);
		assertThat(documentsRead).as("nothing was made for any of them").isEmpty();

		CallPrincipal.set(principal(TagFacade.ROLE));
		assertThat(status(facade, "payment")).isEqualTo(200);
		assertThat(status(facade, "payment/cards")).isEqualTo(200);
		assertThat(status(facade, "payment/card")).as("a former path keeps working").isEqualTo(200);
		assertThat(status(facade, "made-up")).as("a tag that may still come covers nothing").isEqualTo(200);
		assertThat(documentsRead).as("one for all tags").hasSize(1);
	}

	@Test
	void aSessionIsReadByItsOwnConsumer() {
		TagFacade facade = facade(new ArrayList<>());

		assertThat(facade.getSession("payment", "orders").getStatus()).isEqualTo(401);
		CallPrincipal.set(principal(TagFacade.ROLE));
		assertThat(facade.getSession("payment", "orders").getStatus()).isEqualTo(403);
		assertThat(facade.getSession("payment", "shop").getStatus()).isEqualTo(404);
	}

	@AfterEach
	void nobodyIsCalling() {
		CallPrincipal.clear();
	}

	private static Principal principal(String role) {
		Principal principal = F.createPrincipal();
		principal.setSubject("shop");
		principal.getScopes().add(role);
		return principal;
	}

	/** The facade over the broker's own lookup document, an empty broker and no sessions. */
	private TagFacade facade(List<String> documentsRead) {
		FakeLookup lookup = new FakeLookup();
		Bundle bundle = fake(Bundle.class, (method, args) -> switch (method) {
			case "getSymbolicName" -> "org.eclipse.fennec.services.broker.rest";
			case "getEntry" -> {
				documentsRead.add((String) args[0]);
				yield Path.of("../org.eclipse.fennec.services.broker.rest/resources", (String) args[0]).toUri().toURL();
			}
			default -> null;
		});
		org.osgi.framework.ServiceReference<?> found = fake(org.osgi.framework.ServiceReference.class,
				(method, args) -> "getBundle".equals(method) ? bundle : null);
		BundleContext context = fake(BundleContext.class, (method, args) -> switch (method) {
			case "getBundles" -> new Bundle[] { bundle };
			case "getServiceReferences" -> new org.osgi.framework.ServiceReference<?>[] { found };
			case "getService" -> lookup;
			default -> null;
		});
		ComponentServiceObjects<ResourceSet> resourceSets = fake(ComponentServiceObjects.class, (method, args) -> {
			if (!"getService".equals(method)) {
				return null;
			}
			ResourceSet resourceSet = new ResourceSetImpl();
			resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap()
					.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());
			resourceSet.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
			return resourceSet;
		});
		BrokerSessions sessions = fake(BrokerSessions.class, (method, args) -> Optional.empty());
		TagFacade.Config config = fake(TagFacade.Config.class, (method, args) -> "bearer");
		return new TagFacade(config, context, tags, sessions, resourceSets);
	}

	private static int status(TagFacade facade, String tag) {
		List<Response> answers = new ArrayList<>();
		UriInfo uriInfo = fake(UriInfo.class, (method, args) -> new MultivaluedHashMap<>(Map.of("interface", "Payment")));
		HttpHeaders headers = fake(HttpHeaders.class, (method, args) -> null);
		facade.get(tag, "references", null, uriInfo, headers,
				fake(AsyncResponse.class, (method, args) -> answers.add((Response) args[0])));
		return answers.get(0).getStatus();
	}

	/** What a fake answers to a method, by its name. */
	private interface Answer {
		Object to(String method, Object[] args) throws Throwable;
	}

	@SuppressWarnings("unchecked")
	private static <T> T fake(Class<? super T> type, Answer answer) {
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
				(self, method, args) -> answer.to(method.getName(), args));
	}

	@Test
	void theFacadeAddressPutsTheTagBeforeTheMountPoint() {
		assertThat(ScopedLookup.scoped("/ddsr/rest/events", "iot/sensors")).isEqualTo("/ddsr/rest/scoped/iot/sensors/events");
	}

	// ------------------------------------------------------------------

	private static ServiceProvider provider(String name, String contract) {
		ServiceInterface served = F.createServiceInterface();
		served.setName(contract);
		ServiceImplementation implementation = F.createServiceImplementation();
		implementation.setName(name + "-impl");
		implementation.getServiceInterfaces().add(served);
		ServiceProvider provider = F.createServiceProvider();
		provider.setName(name);
		provider.getImplementations().add(implementation);
		return provider;
	}

	private static ServiceEvent event(ServiceEventType type, String id, ServiceProvider provider) {
		ServiceReference reference = F.createServiceReference();
		reference.setId(id);
		reference.setProvider(provider);
		ServiceEvent event = F.createServiceEvent();
		event.setType(type);
		event.setReference(reference);
		return event;
	}

	/** Binds an operation of each contract the implementation serves, as a flavor of its document does. */
	private static void bindAnOperationPerContract(ServiceImplementation implementation) {
		RestFlavor flavor = F.createRestFlavor();
		for (ServiceInterface contract : implementation.getServiceInterfaces()) {
			ServiceOperation operation = F.createServiceOperation();
			operation.setName("of" + contract.getName());
			contract.getOperations().add(operation);
			RestOperationFlavor bound = F.createRestOperationFlavor();
			bound.setOperation(operation);
			flavor.getOperationFlavors().add(bound);
		}
		implementation.getFlavors().add(flavor);
	}

	private static List<String> boundOperations(ServiceProvider provider) {
		return provider.getImplementations().get(0).getFlavors().get(0).getOperationFlavors().stream()
				.map(bound -> bound.getOperation().getName()).toList();
	}

	/** The broker's catalog adapter, as the facade calls it. */
	public static final class FakeCatalog {
		final RemoteServiceRegistry registry = F.createRemoteServiceRegistry();

		public RemoteServiceRegistry listCatalog() {
			return registry;
		}

		public ServiceInterface getCatalogEntry(String name, String fingerprint) {
			return registry.getCatalog().stream().filter(entry -> name.equals(entry.getName()) && (fingerprint == null
					|| fingerprint.equals(ServiceDescriptionFingerprint.fingerprint(entry)))).reduce((a, b) -> b).get();
		}
	}

	@Test
	void anImplementationShowsOnlyTheContractsTheTagCovers() throws Throwable {
		FakeCatalog broker = new FakeCatalog();
		ServiceInterface payment = F.createServiceInterface();
		payment.setName("Payment");
		ServiceInterface plan = F.createServiceInterface();
		plan.setName("InstallmentPlan");
		broker.registry.getCatalog().add(payment);
		broker.registry.getCatalog().add(plan);
		ServiceImplementation card = F.createServiceImplementation();
		card.setName("card-impl");
		card.getServiceInterfaces().add(payment);
		card.getServiceInterfaces().add(plan);
		bindAnOperationPerContract(card);
		ServiceProvider provider = F.createServiceProvider();
		provider.setName("card");
		provider.getImplementations().add(card);
		broker.registry.getProviders().add(provider);
		tags.assign("payment", "contract", "Payment");

		RemoteServiceRegistry seen = new ScopedCatalog(() -> broker, tags, "payment").listCatalog();

		assertThat(seen.getCatalog()).extracting(ServiceInterface::getName).containsExactly("Payment");
		assertThat(seen.getProviders().get(0).getImplementations().get(0).getServiceInterfaces())
				.extracting(ServiceInterface::getName).containsExactly("Payment");
		assertThat(boundOperations(seen.getProviders().get(0)))
				.as("an operation of a contract that does not travel cannot be written").containsExactly("ofPayment");
		assertThat(broker.registry.getCatalog()).as("the broker's own registry is untouched").hasSize(2);
	}

	@Test
	void theLookupAndTheEventsNameOnlyTheContractsTheTagCovers() throws Throwable {
		ServiceProvider card = provider("card", "Payment");
		ServiceInterface plan = F.createServiceInterface();
		plan.setName("InstallmentPlan");
		card.getImplementations().get(0).getServiceInterfaces().add(plan);
		bindAnOperationPerContract(card.getImplementations().get(0));
		tags.assign("payment", "contract", "Payment");

		FakeLookup lookup = new FakeLookup();
		lookup.providers.add(card);
		LocalServiceRegistry answer = new ScopedLookup(() -> lookup, tags, "payment", ConcurrentHashMap.newKeySet())
				.getServiceReferences("Payment", null, null, null, null);
		assertThat(answer.getProviders().get(0).getImplementations().get(0).getServiceInterfaces())
				.extracting(ServiceInterface::getName).containsExactly("Payment");
		assertThat(boundOperations(answer.getProviders().get(0))).containsExactly("ofPayment");
		assertThat(answer.getReferences().get(0).getProperties()).extracting(property -> property.getName())
				.containsExactly("ddsr.fingerprint.Payment");

		FakeEvents events = new FakeEvents();
		List<ServiceEvent> heard = new ArrayList<>();
		new ScopedEvents(() -> events, tags, "payment", ConcurrentHashMap.newKeySet()).events()
				.subscribe(new Flow.Subscriber<>() {
					@Override
					public void onSubscribe(Flow.Subscription subscription) {
					}

					@Override
					public void onNext(ServiceEvent item) {
						heard.add(item);
					}

					@Override
					public void onError(Throwable throwable) {
					}

					@Override
					public void onComplete() {
					}
				});
		ServiceEvent registered = event(ServiceEventType.REGISTERED, "ref-card", card);
		events.subscriber.onNext(registered);

		ServiceProvider shown = (ServiceProvider) heard.get(0).getReference().getProvider();
		assertThat(shown.getImplementations().get(0).getServiceInterfaces())
				.extracting(ServiceInterface::getName).containsExactly("Payment");
		assertThat(boundOperations(shown)).containsExactly("ofPayment");
		assertThat(card.getImplementations().get(0).getServiceInterfaces())
				.as("the event every receiver shares is untouched").hasSize(2);
	}

	// ------------------------------------------------------------ versions

	/** A provider with two versions of one implementation, the second tagged by itself. */
	private static ServiceProvider twoVersions() {
		ServiceProvider provider = provider("shop", "Payment");
		ServiceImplementation first = provider.getImplementations().get(0);
		first.setVersion("1.0.0");
		ServiceImplementation second = F.createServiceImplementation();
		second.setName(first.getName());
		second.setVersion("2.0.0");
		second.getServiceInterfaces().add(first.getServiceInterfaces().get(0));
		second.getTags().add("open");
		second.setReplaces(first);
		provider.getImplementations().add(second);
		return provider;
	}

	@Test
	void aTagOfOneVersionShowsOnlyThatVersion() throws Throwable {
		tags.putTag(null, "open", null, null, true);
		ServiceProvider shop = twoVersions();
		LocalServiceRegistry found = F.createLocalServiceRegistry();
		found.getProviders().add(shop);
		for (ServiceImplementation implementation : shop.getImplementations()) {
			ServiceReference reference = F.createServiceReference();
			reference.setId("ref-" + implementation.getVersion());
			reference.setProvider(shop);
			StringProperty im1 = F.createStringProperty();
			im1.setName("ddsr.impl.fingerprint");
			im1.setValue(ServiceImplementationFingerprint.fingerprint(implementation));
			reference.getProperties().add(im1);
			found.getReferences().add(reference);
		}

		LocalServiceRegistry answer = new ScopedLookup(() -> new LookupOf(found), tags, "open",
				ConcurrentHashMap.newKeySet()).getServiceReferences("Payment", null, null, null, null);

		assertThat(answer.getReferences()).extracting(ServiceReference::getId).containsExactly("ref-2.0.0");
		assertThat(answer.getProviders().get(0).getImplementations()).extracting(ServiceImplementation::getVersion)
				.containsExactly("2.0.0");
	}

	/** Answers one prepared document. */
	public record LookupOf(LocalServiceRegistry answer) {

		public LocalServiceRegistry getServiceReferences(String interfaceName, String filter, String flavors,
				String consumerId, String fingerprint) {
			return answer;
		}
	}

	@Test
	void aVersionThatIsNotShownIsNotReferredTo() throws Throwable {
		tags.putTag(null, "open", null, null, true);
		FakeCatalog broker = new FakeCatalog();
		ServiceProvider shop = twoVersions();
		broker.registry.getCatalog().add(shop.getImplementations().get(0).getServiceInterfaces().get(0));
		broker.registry.getProviders().add(shop);
		broker.registry.getImplementations().addAll(shop.getImplementations());

		RemoteServiceRegistry seen = new ScopedCatalog(() -> broker, tags, "open").listCatalog();

		assertThat(seen.getImplementations()).extracting(ServiceImplementation::getVersion).containsExactly("2.0.0");
		assertThat(seen.getImplementations().get(0).getReplaces()).as("it is not in this document").isNull();
		assertThat(shop.getImplementations().get(1).getReplaces()).as("the broker's own is untouched").isNotNull();
	}

	@Test
	void aContractIsShownInTheVersionTheTagCovers() throws Throwable {
		tags.putTag(null, "open", null, null, true);
		FakeCatalog broker = new FakeCatalog();
		ServiceInterface closed = F.createServiceInterface();
		closed.setName("Plan");
		closed.setVersion("1.0.0");
		ServiceInterface open = F.createServiceInterface();
		open.setName("Plan");
		open.setVersion("2.0.0");
		open.getTags().add("open");
		broker.registry.getCatalog().addAll(List.of(open, closed));
		ScopedCatalog catalog = new ScopedCatalog(() -> broker, tags, "open");

		assertThat(catalog.listCatalog().getCatalog()).extracting(ServiceInterface::getVersion).containsExactly("2.0.0");
		assertThat(catalog.getCatalogEntry("Plan", null).getVersion()).as("the one that is shown").isEqualTo("2.0.0");
		assertThatThrownBy(() -> catalog.getCatalogEntry("Plan", ServiceDescriptionFingerprint.fingerprint(closed)))
				.isInstanceOf(CatalogEntryNotFound.class);
	}

	// -------------------------------------------------------------- scopes

	private final List<String> built = new ArrayList<>();

	private TagScopes scopes() {
		TagScopes scopes = new TagScopes(tags, (api, tag, shown) -> {
			built.add(tag + " " + api);
			return RestDispatcher.serving(F.createRestFlavor(), new Object(), tag, null, "none");
		});
		tags.onChange(scopes::changed);
		return scopes;
	}

	@Test
	void aDispatcherIsKeptOnlyForAPathATagHas() {
		TagScopes scopes = scopes();

		assertThat(scopes.dispatcher("payment/card", "references")).isSameAs(scopes.dispatcher("/payment/card/", "references"));
		for (int i = 0; i < 100; i++) {
			assertThat(scopes.dispatcher("nowhere/" + i, "references")).isNotNull();
			assertThat(scopes.dispatcher("nowhere/" + i, "events")).isSameAs(scopes.dispatcher("elsewhere", "events"));
		}

		assertThat(scopes.size()).isEqualTo(1);
		assertThat(built).filteredOn(one -> one.endsWith("events")).as("one stream for all of them").hasSize(1);
	}

	@Test
	void whatIsKeptForATagGoesWithIt() {
		TagScopes scopes = scopes();
		RestDispatcher before = scopes.dispatcher("payment/card", "events");
		scopes.dispatcher("payment", "references");

		tags.moveTag("payment/card", "payment", "cards");
		assertThat(scopes.dispatcher("payment/card", "events")).as("the former path still names it").isSameAs(before);

		tags.removeTag("payment/cards");
		assertThat(scopes.size()).isEqualTo(1);
		assertThat(scopes.dispatcher("payment/card", "events")).isNotSameAs(before);
	}

	@Test
	void whoWaitsForATagIsServedAnewWhenItIsMade() {
		TagScopes scopes = scopes();
		RestDispatcher waiting = scopes.dispatcher("later", "events");

		tags.putTag(null, "later", null, null, false);

		assertThat(scopes.dispatcher("later", "events")).isNotSameAs(waiting);
		assertThat(scopes.dispatcher("still/later", "events")).isNotSameAs(waiting);
		assertThat(scopes.size()).isEqualTo(1);
	}
}
