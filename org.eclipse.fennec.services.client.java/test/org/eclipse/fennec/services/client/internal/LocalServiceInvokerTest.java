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

package org.eclipse.fennec.services.client.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.fennec.services.BearerTokenScheme;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.IntProperty;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.ServiceException;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.client.DdsrServiceException;
import org.eclipse.fennec.services.client.ServiceInvoker;
import org.eclipse.fennec.services.client.ServiceLocator;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.eclipse.fennec.services.common.CallerIdentity;
import org.eclipse.fennec.services.invocation.LocalEndpoint;
import org.eclipse.fennec.services.telemetry.CallSpan;
import org.eclipse.fennec.services.telemetry.CallTracer;
import org.eclipse.fennec.services.telemetry.TraceCarrier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The LOCAL flavor (#340): a service this framework serves, called
 * without a transport — and without skipping the check, the trace or the
 * copy a transport would make.
 */
class LocalServiceInvokerTest {

	private static final ServicesFactory F = ServicesFactory.eINSTANCE;

	/** Not enough money. */
	public static final class InsufficientFundsException extends Exception {

		private static final long serialVersionUID = 1L;

		public InsufficientFundsException(String message) {
			super(message);
		}
	}

	/** The service as its provider wrote it. */
	public static final class Ledger {

		final List<Object> received = new ArrayList<>();

		volatile Principal calledAs;

		public double balance(String account) {
			calledAs = CallPrincipal.current();
			return 42.0;
		}

		public ServiceReference keep(ServiceReference reference) {
			received.add(reference);
			return reference;
		}

		public double withdraw(double amount) throws InsufficientFundsException {
			throw new InsufficientFundsException("only 42 left");
		}

		public CompletionStage<String> later() {
			return CompletableFuture.completedFuture("soon");
		}
	}

	/** Spans as they were opened, and the context the serving one found. */
	private static final class Watching implements CallTracer {

		final List<String> opened = new ArrayList<>();

		volatile String servedWithin;

		@Override
		public CallSpan calling(String operation, TraceCarrier outbound) {
			opened.add("calling " + operation);
			outbound.set("traceparent", "00-trace-span-01");
			return CallSpan.NONE;
		}

		@Override
		public CallSpan serving(String operation, TraceCarrier inbound) {
			opened.add("serving " + operation);
			servedWithin = inbound.get("traceparent");
			return CallSpan.NONE;
		}
	}

	private static final class FixedLocator implements ServiceLocator {

		private final ServiceImplementation implementation;

		FixedLocator(ServiceImplementation implementation) {
			this.implementation = implementation;
		}

		@Override
		public ServiceReference reference() {
			ServiceReference reference = F.createServiceReference();
			reference.setId("ref-1");
			return reference;
		}

		@Override
		public ServiceImplementation implementation() {
			return implementation;
		}

		@Override
		public Optional<RestFlavor> restFlavor() {
			return Optional.empty();
		}

		@Override
		public Optional<URI> urlFor(String operationName) {
			return Optional.empty();
		}
	}

	private final Ledger ledger = new Ledger();

	private final AtomicReference<CallerIdentity> identity = new AtomicReference<>();

	private final Watching tracer = new Watching();

	private final LocalServiceInvoker local = new LocalServiceInvoker(identity::get, () -> tracer);

	@AfterEach
	void noPrincipalLeftBehind() {
		assertThat(CallPrincipal.current()).as("the call leaves the thread as it found it").isNull();
	}

	@Test
	@DisplayName("an implementation served here is reached and called directly")
	void servedHereIsCalledDirectly() {
		ServiceLocator locator = new FixedLocator(servedHere(contract(null)));

		assertThat(local.reaches(locator)).isTrue();
		assertThat(local.invoke(locator, "balance", Map.of("account", "acc-1"))).isEqualTo(42.0);
	}

	@Test
	@DisplayName("an implementation without a key, or with a key not served here, is not reached")
	void elsewhereIsNotReached() {
		ServiceImplementation unstamped = implementation(contract(null));
		ServiceImplementation foreign = implementation(contract(null));
		LocalEndpoint.stamp(foreign, "served-by-another-node");

		assertThat(local.reaches(new FixedLocator(unstamped))).isFalse();
		assertThat(local.reaches(new FixedLocator(foreign))).isFalse();
	}

	@Test
	@DisplayName("a model object goes in and comes out as a copy, as a transport would deliver it")
	void modelObjectsAreCopied() {
		ServiceLocator locator = new FixedLocator(servedHere(contract(null)));
		ServiceReference handed = F.createServiceReference();
		handed.setId("mine");

		Object answered = local.invoke(locator, "keep", Map.of("reference", handed));

		assertThat(ledger.received).singleElement().isNotSameAs(handed)
				.satisfies(received -> assertThat(((ServiceReference) received).getId()).isEqualTo("mine"));
		assertThat(answered).isNotSameAs(handed).isNotSameAs(ledger.received.get(0));
	}

	@Test
	@DisplayName("bytes are the receiver's own, and no bytes are not none")
	void bytesAreCopied() {
		byte[] pin = { 1, 2 };

		assertThat((byte[]) LocalServiceInvoker.copied(pin)).isEqualTo(pin).isNotSameAs(pin);
		assertThat((List<?>) LocalServiceInvoker.copied(List.of(pin))).singleElement().isNotSameAs(pin);
		assertThat((byte[]) LocalServiceInvoker.copied(new byte[0])).isEmpty();
		assertThat(LocalServiceInvoker.copied(null)).isNull();
	}

	@Test
	@DisplayName("one trace: a calling and a serving span, the context handed from one to the other")
	void oneTrace() {
		ServiceLocator locator = new FixedLocator(servedHere(contract(null)));

		local.invoke(locator, "balance", Map.of("account", "acc-1"));

		assertThat(tracer.opened).containsExactly("calling Ledger/balance", "serving Ledger/balance");
		assertThat(tracer.servedWithin).isEqualTo("00-trace-span-01");
	}

	@Test
	@DisplayName("an operation that demands a role is called as this node, verified, and only with the role")
	void theRoleIsChecked() {
		ServiceLocator locator = new FixedLocator(servedHere(contract("ledger-reader")));

		assertThat(local.reaches(locator)).as("without an identity: over the network as before").isFalse();

		List<String> audiences = new ArrayList<>();
		identity.set(audience -> {
			audiences.add(audience);
			return principal("portal", "ledger-reader");
		});
		assertThat(local.reaches(locator)).isTrue();
		assertThat(local.invoke(locator, "balance", Map.of("account", "acc-1"))).isEqualTo(42.0);
		assertThat(ledger.calledAs.getSubject()).as("the service sees who called").isEqualTo("portal");
		assertThat(audiences).containsExactly("ledger");

		identity.set(audience -> principal("portal", "something-else"));
		assertThatThrownBy(() -> local.invoke(locator, "balance", Map.of("account", "acc-1")))
				.isInstanceOf(DdsrException.class).hasMessageContaining("ledger-reader").hasMessageContaining("403");
	}

	@Test
	@DisplayName("the caller's own principal is back on the thread after the call")
	void theCallersPrincipalIsRestored() {
		ServiceLocator locator = new FixedLocator(servedHere(contract("ledger-reader")));
		identity.set(audience -> principal("portal", "ledger-reader"));
		Principal outer = principal("end-user", "shop");
		CallPrincipal.set(outer);
		try {
			local.invoke(locator, "balance", Map.of("account", "acc-1"));
			assertThat(CallPrincipal.current()).isSameAs(outer);
		} finally {
			CallPrincipal.clear();
		}
	}

	@Test
	@DisplayName("a declared error arrives as the declared error, with its code")
	void declaredErrors() {
		ServiceLocator locator = new FixedLocator(servedHere(contract(null)));

		assertThatThrownBy(() -> local.invoke(locator, "withdraw", Map.of("amount", 100.0)))
				.isInstanceOfSatisfying(DdsrServiceException.class,
						declared -> assertThat(declared.declared().getName()).isEqualTo("InsufficientFunds"))
				.hasMessageContaining("only 42 left");
	}

	@Test
	@DisplayName("an answer that comes later is handed through without a thread waiting for it")
	void later() throws Exception {
		ServiceLocator locator = new FixedLocator(servedHere(contract(null)));

		CompletionStage<Object> answer = local.invokeAsync(locator, "later", Map.of(), Runnable::run);

		assertThat(answer.toCompletableFuture().get(5, TimeUnit.SECONDS)).isEqualTo("soon");
	}

	@Test
	@DisplayName("an asynchronous call is made on the threads it is given, not on the caller's")
	void laterIsNotCalledOnTheCallersThread() throws Exception {
		ServiceLocator locator = new FixedLocator(servedHere(contract(null)));
		List<Runnable> handedOver = new ArrayList<>();

		CompletionStage<Object> answer = local.invokeAsync(locator, "later", Map.of(), handedOver::add);

		assertThat(tracer.opened).as("not called yet").isEmpty();
		handedOver.get(0).run();
		assertThat(answer.toCompletableFuture().get(5, TimeUnit.SECONDS)).isEqualTo("soon");
	}

	@Test
	@DisplayName("a stream asks the service when somebody subscribes")
	void aStreamStartsWithItsSubscriber() {
		ServiceLocator locator = new FixedLocator(servedHere(contract(null)));

		Flow.Publisher<Object> stream = local.invokeStream(locator, "balance", Map.of("account", "acc-1"));

		assertThat(tracer.opened).isEmpty();
		stream.subscribe(new Flow.Subscriber<>() {

			@Override
			public void onSubscribe(Flow.Subscription subscription) {
				subscription.request(1);
			}

			@Override
			public void onNext(Object value) {
				// this operation is no stream
			}

			@Override
			public void onError(Throwable failure) {
				// which is what it says
			}

			@Override
			public void onComplete() {
				// not reached
			}
		});
		assertThat(tracer.opened).contains("calling Ledger/balance");
	}

	@Test
	@DisplayName("every contract of an implementation is served here, and any of them may demand a caller")
	void allContractsCount() {
		ServiceImplementation implementation = servedHere(contract(null));
		ServiceInterface empty = F.createServiceInterface();
		empty.setName("Empty");
		implementation.getServiceInterfaces().add(0, empty);
		ServiceLocator locator = new FixedLocator(implementation);

		assertThat(local.invoke(locator, "balance", Map.of("account", "acc-1"))).isEqualTo(42.0);
		assertThat(tracer.opened).contains("serving Ledger/balance");

		implementation.getServiceInterfaces().add(contract("ledger-reader"));
		assertThat(local.reaches(locator)).as("this node has no identity to show").isFalse();
	}

	@Test
	@DisplayName("an endpoint with nothing behind it is a provider not answering, which the proxy rebinds from")
	void nothingBehindIsATransportFailure() {
		ServiceImplementation implementation = implementation(contract(null));
		LocalEndpoint.stamp(implementation, "empty");
		local.add("empty", call -> {
			throw new IllegalStateException("no service matches (ddsr.contract=Ledger)");
		});

		assertThatThrownBy(() -> local.invoke(new FixedLocator(implementation), "balance", Map.of()))
				.isInstanceOfSatisfying(DdsrException.class,
						failed -> assertThat(failed.isTransportFailure()).isTrue());
	}

	@Test
	@DisplayName("the proxy factory takes LOCAL before any announced flavor")
	void theProxyFactoryPrefersLocal() {
		InvokerRegistry registry = new InvokerRegistry();
		List<String> overTheNetwork = new ArrayList<>();
		registry.addInvoker((ServiceInvoker) (locator, operation, args) -> {
			overTheNetwork.add(operation);
			return 0.0;
		}, Map.of(ServiceInvoker.FLAVOR_PROPERTY, "REST"));
		ReflectiveServiceProxyFactory factory = new ReflectiveServiceProxyFactory();
		factory.invokers = registry;
		ServiceImplementation implementation = implementation(contract(null));
		LocalEndpoint.stamp(implementation, "here");
		factory.addLocal(ledgerEndpoint, Map.of(LocalEndpoint.PROPERTY, "here"));

		BalanceOnly proxy = factory.newProxy(BalanceOnly.class, new FixedLocator(implementation));
		assertThat(proxy.balance("acc-1")).isEqualTo(42.0);
		assertThat(overTheNetwork).isEmpty();

		// No longer served here: the same proxy goes over the network.
		factory.removeLocal(ledgerEndpoint, Map.of(LocalEndpoint.PROPERTY, "here"));
		assertThat(proxy.balance("acc-1")).isEqualTo(0.0);
		assertThat(overTheNetwork).containsExactly("balance");
	}

	/** What a consumer's generated interface would look like. */
	public interface BalanceOnly {

		double balance(String account);
	}

	private final LocalEndpoint ledgerEndpoint = call -> call.on(ledger);

	/** Served in this framework: stamped and registered under one key. */
	private ServiceImplementation servedHere(ServiceInterface contract) {
		ServiceImplementation implementation = implementation(contract);
		String key = LocalEndpoint.newKey();
		LocalEndpoint.stamp(implementation, key);
		local.add(key, ledgerEndpoint);
		return implementation;
	}

	private static ServiceImplementation implementation(ServiceInterface contract) {
		ServiceImplementation implementation = F.createServiceImplementation();
		implementation.setName("ledger");
		implementation.getServiceInterfaces().add(contract);
		RestFlavor rest = F.createRestFlavor();
		rest.setKind(FlavorKind.REST);
		rest.setName("ledger-rest");
		BearerTokenScheme bearer = F.createBearerTokenScheme();
		bearer.setName("bearer");
		bearer.setIssuer("http://issuer");
		bearer.getAudiences().add("ledger");
		rest.getSecuritySchemes().add(bearer);
		implementation.getFlavors().add(rest);
		return implementation;
	}

	/** The Ledger contract; {@code role} on every operation when given. */
	private static ServiceInterface contract(String role) {
		ServiceInterface contract = F.createServiceInterface();
		contract.setName("Ledger");
		contract.getOperations().add(operation("balance", "account"));
		contract.getOperations().add(operation("keep", "reference"));
		ServiceOperation withdraw = operation("withdraw", "amount");
		ServiceException insufficient = F.createServiceException();
		insufficient.setName("InsufficientFunds");
		insufficient.setType("InsufficientFunds");
		IntProperty code = F.createIntProperty();
		code.setName("code");
		code.setValue(402);
		insufficient.getProperties().add(code);
		withdraw.getExceptions().add(insufficient);
		contract.getOperations().add(withdraw);
		contract.getOperations().add(operation("later"));
		if (role != null) {
			SecurityRequirement requirement = F.createSecurityRequirement();
			requirement.getScopes().add(role);
			contract.setSecurity(requirement);
		}
		return contract;
	}

	private static ServiceOperation operation(String name, String... parameters) {
		ServiceOperation operation = F.createServiceOperation();
		operation.setName(name);
		for (String parameterName : parameters) {
			Parameter parameter = F.createParameter();
			parameter.setName(parameterName);
			operation.getParameters().add(parameter);
		}
		return operation;
	}

	private static Principal principal(String subject, String... scopes) {
		Principal principal = F.createPrincipal();
		principal.setSubject(subject);
		principal.setIssuer("http://issuer");
		principal.getScopes().addAll(List.of(scopes));
		return principal;
	}
}
