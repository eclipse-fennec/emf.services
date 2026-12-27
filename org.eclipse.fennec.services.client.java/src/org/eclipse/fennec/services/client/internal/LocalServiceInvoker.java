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

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.BearerTokenScheme;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.ServiceException;
import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.client.DdsrServiceException;
import org.eclipse.fennec.services.client.ServiceInvoker;
import org.eclipse.fennec.services.client.ServiceLocator;
import org.eclipse.fennec.services.common.CallGuard;
import org.eclipse.fennec.services.common.CallGuard.Refusal;
import org.eclipse.fennec.services.common.CallerIdentity;
import org.eclipse.fennec.services.common.DeclaredErrors;
import org.eclipse.fennec.services.common.SecurityRequirements;
import org.eclipse.fennec.services.invocation.AsyncReturns;
import org.eclipse.fennec.services.invocation.Flows;
import org.eclipse.fennec.services.invocation.LocalEndpoint;
import org.eclipse.fennec.services.invocation.OperationHandler;
import org.eclipse.fennec.services.invocation.PushStreams;
import org.eclipse.fennec.services.invocation.ServiceMethods;
import org.eclipse.fennec.services.telemetry.CallSpan;
import org.eclipse.fennec.services.telemetry.CallTracer;
import org.eclipse.fennec.services.telemetry.TraceCarrier;

/**
 * The LOCAL flavor (#340): a call to a service this framework serves
 * itself, made directly instead of over a transport.
 *
 * <p>It is a flavor nobody announces. A serving side stamps its own key on
 * the implementation and registers a {@link LocalEndpoint} under it; when
 * a locator's implementation carries a key that is served here, the proxy
 * factory takes this invoker before anything the implementation
 * announces.
 *
 * <p>Skipping the transport skips nothing else:
 * <ul>
 * <li>the operation's security requirement is held against the principal
 *     this node would arrive with at the provider ({@link CallerIdentity}),
 *     and a missing scope fails the call as 403 would;</li>
 * <li>a span for calling and one for serving, the trace context handed
 *     from one to the other, so a local call is one trace as a remote one
 *     is;</li>
 * <li>model objects are copied in and out, as a transport copies them — a
 *     caller does not share its objects with the provider;</li>
 * <li>a declared error arrives as the same {@link DdsrServiceException},
 *     so the proxy throws the class the method declares.</li>
 * </ul>
 *
 * <p>Where the check cannot be made — the operation demands a caller and
 * the node has no identity, or the implementation is served by
 * certificate only — the implementation is not reached locally, and the
 * call travels over an announced flavor as before.
 */
final class LocalServiceInvoker implements ServiceInvoker {

	/** The name this flavor goes by in spans and logs. */
	static final String FLAVOR = "LOCAL";

	private final Map<String, LocalEndpoint> endpoints = new ConcurrentHashMap<>();

	private final Supplier<CallerIdentity> identity;

	private final Supplier<CallTracer> tracer;

	LocalServiceInvoker(Supplier<CallerIdentity> identity, Supplier<CallTracer> tracer) {
		this.identity = identity;
		this.tracer = tracer;
	}

	void add(String key, LocalEndpoint endpoint) {
		if (key != null) {
			endpoints.put(key, endpoint);
		}
	}

	void remove(String key, LocalEndpoint endpoint) {
		if (key != null) {
			endpoints.remove(key, endpoint);
		}
	}

	/**
	 * Whether this locator's implementation is served in this framework and
	 * can be called here with the same check the provider would make.
	 */
	boolean reaches(ServiceLocator locator) {
		ServiceImplementation implementation = locator == null ? null : locator.implementation();
		String key = LocalEndpoint.keyOf(implementation);
		if (key == null || !endpoints.containsKey(key)) {
			return false;
		}
		List<ServiceInterface> contracts = implementation.getServiceInterfaces();
		if (contracts.isEmpty()) {
			return false;
		}
		if (contracts.stream().noneMatch(SecurityRequirements::demandsAuthentication)) {
			return true;
		}
		return bearerScheme(implementation) != null && identity.get() != null;
	}

	@Override
	public boolean carriesStreams() {
		return true;
	}

	@Override
	public Object invoke(ServiceLocator locator, String operationName, Map<String, Object> args) {
		try {
			return copied(AsyncReturns.settled(call(locator, operationName, args)));
		} catch (InvocationTargetException failed) {
			throw failure(operationOf(locator, operationName), failed.getCause());
		}
	}

	/** On the given threads, like a call over a transport: the caller gets its own back at once. */
	@Override
	public CompletionStage<Object> invokeAsync(ServiceLocator locator, String operationName,
			Map<String, Object> args, Executor blocking) {
		CompletableFuture<Object> outcome = new CompletableFuture<>();
		try {
			blocking.execute(() -> {
				try {
					Object returned = call(locator, operationName, args);
					AsyncReturns.whenDone(returned, (value, failure) -> {
						if (failure != null) {
							outcome.completeExceptionally(failure(operationOf(locator, operationName), failure));
						} else {
							outcome.complete(copied(value));
						}
					});
				} catch (RuntimeException | Error failed) {
					// Nobody else would see it: the caller waits for the outcome.
					outcome.completeExceptionally(failed);
				}
			});
		} catch (RejectedExecutionException closing) {
			outcome.completeExceptionally(DdsrException.notSent("'" + operationName
					+ "' was not called, this client is going down", closing));
		}
		return outcome;
	}

	/** The service is asked when somebody subscribes, and once for each who does. */
	@Override
	public Flow.Publisher<Object> invokeStream(ServiceLocator locator, String operationName,
			Map<String, Object> args) {
		return subscriber -> stream(locator, operationName, args).subscribe(subscriber);
	}

	private Flow.Publisher<Object> stream(ServiceLocator locator, String operationName, Map<String, Object> args) {
		Object returned;
		try {
			returned = call(locator, operationName, args);
		} catch (RuntimeException failed) {
			return Flows.failed(failed);
		}
		Flow.Publisher<Object> values = PushStreams.asPublisher(returned);
		if (values == null) {
			return Flows.failed(new DdsrException("'" + operationName + "' returned no stream"));
		}
		ServiceOperation operation = operationOf(locator, operationName);
		return Flows.mapFailure(Flows.map(values, LocalServiceInvoker::copied),
				failure -> failure(operation, failure));
	}

	/**
	 * One call: checked, traced, with copies going in and coming out. What
	 * the service returns is handed back as it is — a holder or a stream
	 * is the caller's to wait for or to read.
	 */
	private Object call(ServiceLocator locator, String operationName, Map<String, Object> args) {
		ServiceImplementation implementation = locator.implementation();
		LocalEndpoint endpoint = endpoints.get(LocalEndpoint.keyOf(implementation));
		if (endpoint == null) {
			// Gone between the choice and the call: the provider is no
			// longer served here, which a transport would also see as a
			// provider not answering — so the proxy rebinds (#59).
			throw DdsrException.notSent("'" + operationName + "' is no longer served in this framework", null);
		}
		ServiceOperation operation = operationOf(locator, operationName);
		ServiceInterface contract = (ServiceInterface) operation.eContainer();
		String subject = contract.getName() + "/" + operationName;
		CallTracer watching = tracer.get() == null ? CallTracer.NONE : tracer.get();
		Map<String, String> context = new HashMap<>();
		try (CallSpan calling = watching.calling(subject, TraceCarrier.over(context))) {
			calling.attribute("rpc.system", "fennec.services")
					.attribute("rpc.method", operationName)
					.attribute("fennec.flavor", FLAVOR);
			Principal caller;
			try {
				caller = callerFor(implementation, operation);
			} catch (RuntimeException refused) {
				calling.failed(refused);
				throw refused;
			}
			return CallGuard.as(caller, () -> {
				try (CallSpan serving = watching.serving(subject, TraceCarrier.over(context))) {
					serving.attribute("rpc.system", "fennec.services")
							.attribute("rpc.service", contract.getName())
							.attribute("fennec.flavor", FLAVOR);
					try {
						return endpoint.call(service -> dispatch(service, operation, args));
					} catch (IllegalStateException notThere) {
						// No implementation behind the endpoint right now: to the
						// caller what a provider not answering is (#59).
						DdsrException failed = DdsrException.notSent("'" + operationName
								+ "' has no implementation served here right now: " + notThere.getMessage(), notThere);
						serving.failed(failed);
						calling.failed(failed);
						throw failed;
					} catch (InvocationTargetException raised) {
						RuntimeException failed = failure(operation, raised.getCause());
						serving.failed(raised.getCause());
						calling.failed(failed);
						throw failed;
					} catch (ReflectiveOperationException unanswerable) {
						DdsrException failed = new DdsrException("'" + operationName
								+ "' cannot be called on the service served here: " + unanswerable.getMessage(),
								unanswerable);
						serving.failed(failed);
						calling.failed(failed);
						throw failed;
					}
				}
			});
		}
	}

	/**
	 * The principal the call is made as: none when the operation demands no
	 * caller — as at the provider, nobody is asked then — otherwise this
	 * node's own, verified, holding every scope the operation names.
	 */
	private Principal callerFor(ServiceImplementation implementation, ServiceOperation operation) {
		if (!SecurityRequirements.demandsAuthentication(operation)) {
			return null;
		}
		CallerIdentity self = identity.get();
		BearerTokenScheme scheme = bearerScheme(implementation);
		if (self == null || scheme == null) {
			throw new DdsrException("'" + operation.getName() + "' demands a caller, and this node has none to"
					+ " show here (401)");
		}
		String audience = scheme.getAudiences().isEmpty() ? null : scheme.getAudiences().get(0);
		Principal caller;
		try {
			caller = self.principal(audience);
		} catch (IllegalStateException unverified) {
			throw new DdsrException("'" + operation.getName() + "' demands a caller: " + unverified.getMessage()
					+ " (401)", unverified);
		}
		// The decision the provider's dispatcher would make (#346).
		Optional<Refusal> refused = CallGuard.check(operation, caller);
		if (refused.isPresent()) {
			throw new DdsrException("'" + operation.getName() + "' needs " + refused.get().missing() + ", and "
					+ caller.getSubject() + " does not hold them (" + refused.get().status() + ")");
		}
		return caller;
	}

	/**
	 * The call itself, as the generic dispatchers make it: arguments in the
	 * contract's order, by name to an {@link OperationHandler}.
	 */
	private static Object dispatch(Object service, ServiceOperation operation, Map<String, Object> args)
			throws ReflectiveOperationException {
		Map<String, Object> ordered = new LinkedHashMap<>();
		for (Parameter parameter : operation.getParameters()) {
			ordered.put(parameter.getName(), copied(args == null ? null : args.get(parameter.getName())));
		}
		if (service instanceof OperationHandler handler) {
			return ServiceMethods.call(handler, operation.getName(), ordered);
		}
		return ServiceMethods.require(service, operation.getName(), ordered.size())
				.invoke(service, ordered.values().toArray());
	}

	/** What a failure of the service is to the caller: its declared error, when it is one. */
	private static RuntimeException failure(ServiceOperation operation, Throwable failure) {
		if (failure instanceof DdsrException already) {
			return already;
		}
		Optional<ServiceException> declared = operation == null ? Optional.empty()
				: DeclaredErrors.raisedBy(operation, failure);
		String message = failure == null ? "the call failed"
				: failure.getMessage() == null ? String.valueOf(failure) : failure.getMessage();
		if (declared.isPresent()) {
			return new DdsrServiceException(message, declared.get(), 0);
		}
		return new DdsrException(message, failure);
	}

	/**
	 * A value as a transport would deliver it: a model object, or a list
	 * of them, as a copy, and so are bytes; anything else as it is.
	 */
	static Object copied(Object value) {
		if (value instanceof EObject object) {
			return EcoreUtil.copy(object);
		}
		if (value instanceof byte[] bytes) {
			// Whoever wipes a secret after use wipes its own.
			return bytes.clone();
		}
		if (value instanceof List<?> values
				&& values.stream().anyMatch(each -> each instanceof EObject || each instanceof byte[])) {
			List<Object> copies = new ArrayList<>(values.size());
			for (Object each : values) {
				copies.add(copied(each));
			}
			return copies;
		}
		return value;
	}

	private static ServiceOperation operationOf(ServiceLocator locator, String operationName) {
		for (ServiceInterface contract : locator.implementation().getServiceInterfaces()) {
			for (ServiceOperation operation : contract.getOperations()) {
				if (operationName.equals(operation.getName())) {
					return operation;
				}
			}
		}
		throw new DdsrException("no operation '" + operationName + "' in the contracts served here");
	}

	private static BearerTokenScheme bearerScheme(ServiceImplementation implementation) {
		for (ServiceFlavor flavor : implementation.getFlavors()) {
			BearerTokenScheme scheme = SecurityRequirements.bearerScheme(flavor);
			if (scheme != null) {
				return scheme;
			}
		}
		return null;
	}
}
