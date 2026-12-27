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

package org.eclipse.fennec.services.flavor.rest;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.ParameterBinding;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.RestParameterBinding;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.invocation.Invocations;
import org.eclipse.fennec.services.invocation.JavaValues;

/**
 * Where the arguments of one call travel, as the operation's flavor
 * declares it: {@code PATH} into a template segment, {@code QUERY} into
 * the query string, {@code HEADER} into a request header, {@code BODY}
 * into the payload — each under its {@code wireName} where one is given.
 *
 * <p>This is the rule both ends of a REST distribution obey, and the
 * reason it lives in one place: a consumer puts values where it says and
 * a provider reads them from there, so a second reading of the same
 * flavor would be a silent disagreement about the wire. The broker never
 * reads a flavor at all — a provider declares its own transport and a
 * consumer picks one it can speak.
 *
 * <p>An argument whose parameter carries <em>no</em> binding keeps the
 * convention the SDKs used before the bindings were driven: a single
 * {@link EObject} is the payload, unless a binding claims the body, and
 * anything else is a query parameter. The model names {@code BODY} as the default, but there is no encoding for
 * several primitive arguments in one payload, so an undeclared parameter
 * travels the way it always has until that wire shape exists.
 *
 * <p><strong>Several arguments bound to {@code BODY} (#365)</strong> travel
 * as one {@code ServiceInvocation} document, one {@code Argument} each -
 * the shape a call has over messaging, so models and values of any kind
 * fit. Whether a body is one is a statement of the flavor
 * ({@link #bodyIsAnInvocation}), read the same way by both ends. One body
 * argument that takes <em>several models</em> travels like that as well; a
 * flavor whose body is one model keeps the wire it always had.
 */
public final class RestPlacement {

	private final Map<String, Object> path = new LinkedHashMap<>();
	private final Map<String, Object> query = new LinkedHashMap<>();
	private final Map<String, Object> header = new LinkedHashMap<>();
	private final Map<String, Object> declaredBody = new LinkedHashMap<>();
	private final Map<String, Object> bodyByParameter = new LinkedHashMap<>();
	private final Map<String, Object> undeclared = new LinkedHashMap<>();
	private ServiceOperation invocationOf;

	private RestPlacement() {
	}

	/**
	 * Sort the arguments of one call, keyed by their model parameter name,
	 * into the places the flavor declares for them.
	 */
	public static RestPlacement of(RestOperationFlavor operationFlavor, Map<String, Object> arguments) {
		RestPlacement placement = new RestPlacement();
		if (operationFlavor == null || arguments == null) {
			return placement;
		}
		if (bodyIsAnInvocation(operationFlavor)) {
			placement.invocationOf = operationOf(operationFlavor);
		}
		String unboundBody = unboundBody(operationFlavor, arguments);
		for (Map.Entry<String, Object> argument : arguments.entrySet()) {
			RestParameterBinding binding = bindingFor(operationFlavor, argument.getKey());
			if (binding == null && argument.getKey().equals(unboundBody)) {
				placement.declaredBody.put(argument.getKey(), argument.getValue());
				placement.bodyByParameter.put(argument.getKey(), argument.getValue());
				continue;
			}
			ParameterBinding where = binding == null ? ParameterBinding.QUERY
					: binding.getBinding() != null ? binding.getBinding() : ParameterBinding.BODY;
			if (argument.getValue() == null && (where == ParameterBinding.QUERY || where == ParameterBinding.HEADER)) {
				// No value is not the word "null": the parameter stays away,
				// and the serving side applies its default.
				continue;
			}
			if (binding == null) {
				placement.undeclared.put(argument.getKey(), inQuery(operationFlavor, argument));
				continue;
			}
			String wireName = wireNameOf(binding, argument.getKey());
			switch (where) {
			case PATH -> placement.path.put(wireName, segment(argument));
			case QUERY -> placement.query.put(wireName, inQuery(operationFlavor, argument));
			case HEADER -> placement.header.put(wireName, single(argument, where));
			case BODY -> {
				placement.declaredBody.put(wireName, argument.getValue());
				placement.bodyByParameter.put(argument.getKey(), argument.getValue());
			}
			}
		}
		return placement;
	}

	/**
	 * A value that stands in the path. Without one the request would be
	 * another operation's: {@code DELETE /persons/} instead of
	 * {@code DELETE /persons/42}, and a server resolves the two dots.
	 */
	private static Object segment(Map.Entry<String, Object> argument) {
		String parameter = argument.getKey();
		Object value = argument.getValue();
		String text = value == null ? "" : String.valueOf(value);
		if (text.isEmpty() || ".".equals(text) || "..".equals(text)) {
			throw new IllegalArgumentException(
					parameter + " is part of the path and cannot be " + (value == null ? "absent" : "'" + text + "'"));
		}
		return single(argument, ParameterBinding.PATH);
	}

	/** The argument that is the body though no binding says so, or {@code null}. */
	private static String unboundBody(RestOperationFlavor operationFlavor, Map<String, Object> arguments) {
		Parameter declared = unboundBodyParameter(operationFlavor);
		if (declared != null) {
			return declared.getName();
		}
		if (bindsTheBody(operationFlavor)) {
			return null;
		}
		// A contract that names no type for it: the value says what it is.
		List<String> models = arguments.entrySet().stream()
				.filter(argument -> argument.getValue() instanceof EObject
						&& bindingFor(operationFlavor, argument.getKey()) == null)
				.map(Map.Entry::getKey).toList();
		return models.size() == 1 ? models.get(0) : null;
	}

	/**
	 * The parameter that is the body though no binding says so: the only
	 * one that takes a model, where no binding claims the body.
	 */
	static Parameter unboundBodyParameter(RestOperationFlavor operationFlavor) {
		if (operationFlavor.getOperation() == null || bindsTheBody(operationFlavor)) {
			return null;
		}
		List<Parameter> models = operationFlavor.getOperation().getParameters().stream()
				.filter(parameter -> parameter.getEType() instanceof EClass
						&& bindingFor(operationFlavor, parameter.getName()) == null)
				.toList();
		return models.size() == 1 ? models.get(0) : null;
	}

	private static boolean bindsTheBody(RestOperationFlavor operationFlavor) {
		return operationFlavor.getParameterBindings().stream().anyMatch(RestPlacement::isBody);
	}

	private static boolean isBody(RestParameterBinding binding) {
		return binding.getBinding() == null || binding.getBinding() == ParameterBinding.BODY;
	}

	/**
	 * An argument in the query: several values are the parameter repeated.
	 * A list that is absent is read as an empty one; bytes that are absent
	 * are {@code null}, so no bytes travel as one empty value.
	 */
	private static Object inQuery(RestOperationFlavor operationFlavor, Map.Entry<String, Object> argument) {
		Object value = argument.getValue();
		if (!JavaValues.isSeveral(value)) {
			return value;
		}
		List<Object> values = JavaValues.elementsOf(value);
		if (values.contains(null)) {
			throw new IllegalStateException("the list '" + argument.getKey() + "' has a null in it, which a query"
					+ " cannot say; bind it to BODY beside another argument, or leave the null out");
		}
		return values.isEmpty() && Invocations.isBytes(parameterNamed(operationFlavor, argument.getKey()))
				? List.of("") : value;
	}

	/** An argument in a place that holds one value. */
	private static Object single(Map.Entry<String, Object> argument, ParameterBinding where) {
		if (JavaValues.isSeveral(argument.getValue())) {
			throw new IllegalStateException("'" + argument.getKey() + "' is bound to " + where
					+ ", which holds one value; it has several");
		}
		return argument.getValue();
	}

	private static Parameter parameterNamed(RestOperationFlavor operationFlavor, String name) {
		ServiceOperation operation = operationFlavor.getOperation();
		return operation == null ? null : operation.getParameters().stream()
				.filter(parameter -> name.equals(parameter.getName())).findFirst().orElse(null);
	}

	/** Whether {@link #body()} is a {@code ServiceInvocation} (#365). */
	public boolean bodyIsInvocation() {
		return invocationOf != null;
	}

	/** Values for the {@code {name}} segments of the operation's path. */
	public Map<String, Object> path() {
		return Collections.unmodifiableMap(path);
	}

	/** Request headers, keyed by their wire name. */
	public Map<String, Object> header() {
		return Collections.unmodifiableMap(header);
	}

	/**
	 * Everything that goes into the query string: what the flavor bound
	 * there, plus the undeclared arguments that did not become the body.
	 */
	public Map<String, Object> query() {
		Map<String, Object> all = new LinkedHashMap<>(query);
		all.putAll(undeclared);
		return Collections.unmodifiableMap(all);
	}

	/**
	 * The payload, or empty for a call without one: the argument bound to
	 * the body, otherwise a single undeclared {@link EObject}, as it always
	 * was. A value that is no model is its text, which is how the serving
	 * side reads it.
	 *
	 * @throws IllegalStateException if several values that are no models
	 *         are bound to the body — there is no wire encoding for that,
	 *         and sending something else silently would be worse than
	 *         saying so
	 */
	public Optional<Object> body() {
		if (invocationOf != null) {
			return Optional.of(Invocations.invocation(invocationOf, bodyByParameter));
		}
		Map.Entry<String, Object> only = declaredBody.isEmpty() ? null : declaredBody.entrySet().iterator().next();
		if (only == null || only.getValue() == null) {
			return Optional.empty();
		}
		if (JavaValues.isSeveral(only.getValue())) {
			throw new IllegalStateException(only.getKey() + " is bound to the body and takes several values that are"
					+ " no models — there is no wire encoding for that; bind it as QUERY");
		}
		return Optional.of(only.getValue() instanceof EObject ? only.getValue() : String.valueOf(only.getValue()));
	}

	/**
	 * Whether the body of this operation is a {@code ServiceInvocation}
	 * (#365): it is when the flavor binds more than one parameter to
	 * {@code BODY}, and when the one it has there takes several models. A
	 * request has one body, and that document is the one shape that holds
	 * several arguments of any kind.
	 */
	public static boolean bodyIsAnInvocation(RestOperationFlavor operationFlavor) {
		if (operationFlavor == null) {
			return false;
		}
		List<RestParameterBinding> bound = operationFlavor.getParameterBindings().stream()
				.filter(RestPlacement::isBody).toList();
		if (bound.size() > 1) {
			return true;
		}
		Parameter only = bound.isEmpty() ? unboundBodyParameter(operationFlavor)
				: boundParameter(operationFlavor, bound.get(0));
		return only != null && only.getEType() instanceof EClass && only.getUpperBound() != 1;
	}

	/** The operation a call names: the flavor's own, or one of the flavor's name where it is not at hand. */
	private static ServiceOperation operationOf(RestOperationFlavor operationFlavor) {
		ServiceOperation operation = operationFlavor.getOperation();
		if (operation != null && !operation.eIsProxy()) {
			return operation;
		}
		ServiceOperation named = ServicesFactory.eINSTANCE.createServiceOperation();
		named.setName(operationFlavor.getName());
		return named;
	}

	/**
	 * The parameter a binding refers to. It reaches a consumer as an
	 * unresolved proxy: the flavor travels in the lookup envelope while the
	 * contract stays behind its catalog URL, so the reference is a
	 * cross-document one and its fragment is positional
	 * ({@code …#//@operations.N/@parameters.M}). Resolving it by position
	 * against the operation the flavor already points at keeps the binding
	 * readable without fetching the contract — the same positional rule the
	 * rest of this wire format uses.
	 */
	public static Parameter boundParameter(RestOperationFlavor operationFlavor, RestParameterBinding binding) {
		Parameter bound = binding.getParameter();
		if (bound == null || !bound.eIsProxy()) {
			return bound;
		}
		URI proxyURI = ((InternalEObject) bound).eProxyURI();
		if (proxyURI == null || operationFlavor.getOperation() == null) {
			return bound;
		}
		int index = positionalIndex(proxyURI.fragment());
		List<Parameter> declared = operationFlavor.getOperation().getParameters();
		return index >= 0 && index < declared.size() ? declared.get(index) : bound;
	}

	/** The name a parameter travels under: its binding's, or its own. */
	public static String wireNameOf(RestParameterBinding binding, String parameterName) {
		return binding.getWireName() != null && !binding.getWireName().isBlank()
				? binding.getWireName()
				: parameterName;
	}

	/** The binding for a parameter of this operation, or {@code null}. */
	public static RestParameterBinding bindingFor(RestOperationFlavor operationFlavor, String parameterName) {
		for (RestParameterBinding binding : operationFlavor.getParameterBindings()) {
			Parameter bound = boundParameter(operationFlavor, binding);
			if (bound != null && parameterName.equals(bound.getName())) {
				return binding;
			}
		}
		return null;
	}

	/** The {@code N} of a trailing {@code @parameters.N} in a URI fragment, or -1. */
	private static int positionalIndex(String fragment) {
		if (fragment == null) {
			return -1;
		}
		int at = fragment.lastIndexOf("@parameters.");
		if (at < 0) {
			return -1;
		}
		try {
			return Integer.parseInt(fragment.substring(at + "@parameters.".length()));
		} catch (NumberFormatException notPositional) {
			return -1;
		}
	}
}
