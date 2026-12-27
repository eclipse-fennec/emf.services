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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.conditions.service.Expressions;
import org.eclipse.fennec.conditions.service.InvalidConditionException;
import org.eclipse.fennec.m2x.model.ocl.AnyType;
import org.eclipse.fennec.m2x.model.ocl.OclExpression;
import org.eclipse.fennec.m2x.model.ocl.OclFactory;
import org.eclipse.fennec.m2x.model.ocl.OperationCallExp;
import org.eclipse.fennec.m2x.model.ocl.PrimitiveType;
import org.eclipse.fennec.m2x.model.ocl.PropertyCallExp;
import org.eclipse.fennec.m2x.model.ocl.VariableExp;
import org.eclipse.fennec.m2x.ocl.api.OclContext;
import org.eclipse.fennec.m2x.ocl.api.OclEngine;
import org.eclipse.fennec.m2x.ocl.api.OclEvaluationOptions;
import org.eclipse.fennec.m2x.ocl.api.OclOperation;
import org.eclipse.fennec.m2x.ocl.api.OclParseException;
import org.eclipse.fennec.m2x.ocl.api.OclResult;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServicesPackage;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;

/**
 * OCL over the services registry, on the Fennec OCL engine.
 *
 * <p>{@code self} is the {@code RemoteServiceRegistry}. An implementation
 * has three operations beside what the model gives it:
 * <ul>
 * <li>{@code offers('Payment')} — whether it serves the contract;</li>
 * <li>{@code prop('region')} — a property's value, or {@code null};</li>
 * <li>{@code fulfils('(region=eu)')} — whether an LDAP filter matches its
 * properties.</li>
 * </ul>
 *
 * <p>An expression is an administrator's, but it runs beside the broker:
 * it gets a time limit and small bounds, and its answer counts only when
 * it is {@code true}. The operations with a regular expression
 * ({@code matches}, {@code match}, {@code replaceAll},
 * {@code replaceFirst}) are this class's own, because the engine's do not
 * end with the time limit.
 */
@Component(service = Expressions.class)
public final class OclExpressions implements Expressions {

	private static final Logger LOG = Logger.getLogger(OclExpressions.class.getName());

	private static final EClass ROOT = ServicesPackage.Literals.REMOTE_SERVICE_REGISTRY;

	private static final Duration TIME_LIMIT = Duration.ofSeconds(1);

	/** The operations of the engine that take a regular expression. */
	private static final Set<String> WITH_PATTERN = Set.of("matches", "match", "replaceAll", "replaceFirst");

	private static final String BOUNDED = "bounded_";

	private static final int MAX_COLLECTION_SIZE = 100_000;

	private final OclEngine engine;

	private final OclEvaluationOptions limits;

	private final List<OclOperation> operations;

	@Activate
	public OclExpressions(@Reference OclEngine engine) {
		this.engine = engine;
		AnyType any = OclFactory.eINSTANCE.createAnyType();
		any.setName("OclAny");
		this.operations = List.of(
				operation("offers", primitive("Boolean"), Implementations::offers),
				operation("prop", any, (implementation, name) -> Implementations.propertiesOf(implementation).get(name)),
				operation("fulfils", primitive("Boolean"), OclExpressions::fulfils));
		this.limits = OclEvaluationOptions.lenient().withTimeout(TIME_LIMIT)
				.withMaxCollectionSize(MAX_COLLECTION_SIZE).withMaxClosureIterations(MAX_COLLECTION_SIZE);
	}

	/** What an evaluation that begins now may use, and for how long. */
	private OclEvaluationOptions options() {
		long end = System.nanoTime() + TIME_LIMIT.toNanos();
		BooleanSupplier over = () -> System.nanoTime() - end > 0;
		List<OclOperation> all = new ArrayList<>(operations);
		all.add(onText(BOUNDED + "matches", 1, "Boolean", (text, with) -> BoundedText.matches(text, with[0], over)));
		all.add(onText(BOUNDED + "match", 1, "Boolean", (text, with) -> BoundedText.matches(text, with[0], over)));
		all.add(onText(BOUNDED + "replaceAll", 2, "String",
				(text, with) -> BoundedText.replace(text, with[0], with[1], true, over)));
		all.add(onText(BOUNDED + "replaceFirst", 2, "String",
				(text, with) -> BoundedText.replace(text, with[0], with[1], false, over)));
		return limits.withAdditionalProviders(List.of(() -> all));
	}

	/**
	 * The expression with its regular expressions on this class's
	 * operations. The engine asks its own library first, so they need names
	 * the library does not have.
	 */
	private static OclExpression bounded(OclExpression parsed) {
		OclExpression copy = EcoreUtil.copy(parsed);
		bound(copy);
		copy.eAllContents().forEachRemaining(OclExpressions::bound);
		return copy;
	}

	private static void bound(EObject part) {
		if (part instanceof OperationCallExp call && WITH_PATTERN.contains(call.getName())) {
			call.setName(BOUNDED + call.getName());
		}
	}

	private static OclOperation onText(String name, int arguments, String answer,
			BiFunction<String, String[], Object> body) {
		return new OclOperation(name, primitive("String"), Collections.nCopies(arguments, primitive("String")),
				primitive(answer), (self, given) -> body.apply((String) self,
						Arrays.stream(given).map(String::valueOf).toArray(String[]::new)));
	}

	@Override
	public void check(String expression) {
		try {
			OclExpression parsed = engine.parse(expression, ROOT);
			List<String> errors = new ArrayList<>(engine.validate(parsed, ROOT).stream()
					.filter(found -> found.getSeverity() >= Diagnostic.ERROR).map(Diagnostic::getMessage).toList());
			errors.addAll(unknownNames(parsed));
			if (!errors.isEmpty()) {
				throw new InvalidConditionException(String.join("; ", errors));
			}
		} catch (OclParseException unreadable) {
			throw new InvalidConditionException(unreadable.getMessage(), unreadable);
		}
	}

	/**
	 * Names the model does not have. The engine reports them only when an
	 * evaluation comes across them, which inside an iterator needs a service
	 * to be there — too late for whoever misspelled one.
	 */
	private List<String> unknownNames(OclExpression parsed) {
		List<String> unknown = new ArrayList<>();
		look(parsed, unknown);
		parsed.eAllContents().forEachRemaining(part -> look(part, unknown));
		return unknown;
	}

	private void look(EObject part, List<String> unknown) {
		if (part instanceof PropertyCallExp call && call.getReferredProperty() != null
				&& typeOf(call.getOwnedSource()) instanceof EClass owner) {
			String name = call.getReferredProperty().getName();
			if (owner.getEStructuralFeature(name) == null) {
				unknown.add(owner.getName() + " has no feature '" + name + "'");
			}
		} else if (part instanceof OperationCallExp call && call.getType() == null && !call.isIsArrow()
				&& typeOf(call.getOwnedSource()) instanceof EClass owner) {
			String name = call.getName();
			boolean ours = operations.stream().anyMatch(operation -> operation.name().equals(name));
			if (!ours && owner.getEAllOperations().stream().noneMatch(operation -> name.equals(operation.getName()))) {
				unknown.add(owner.getName() + " has no operation '" + name + "'");
			}
		} else if (part instanceof VariableExp use && use.getReferredVariable() != null
				&& use.getReferredVariable().eContainer() == null
				&& !"self".equals(use.getReferredVariable().getName())) {
			// A declared variable belongs to its iterator or let.
			unknown.add("nothing is called '" + use.getReferredVariable().getName() + "'");
		}
	}

	/** The model type of what a call is made on, or {@code null}. OCL's own types are objects too, but no {@code EClass}. */
	private static EClassifier typeOf(OclExpression source) {
		return source == null ? null : source.getType();
	}

	@Override
	public Outcome evaluate(String expression, EObject model) {
		try {
			OclExpression parsed = bounded(engine.parse(expression, ROOT));
			OclResult result = engine.evaluateWithDiagnostics(parsed, OclContext.of(model), options());
			if (result.value() instanceof Boolean answer && result.isSuccess()) {
				return new Outcome(answer, null);
			}
			// The same trouble turns up once per service looked at.
			String reported = String.join("; ",
					result.diagnostics().stream().map(Diagnostic::getMessage).distinct().toList());
			return new Outcome(false, reported.isEmpty() ? "answered " + result.value() + ", not true or false" : reported);
		} catch (OclParseException | RuntimeException failure) {
			return new Outcome(false, String.valueOf(failure.getMessage()));
		} catch (Error failure) {
			// An expression nested too deeply, say. It is this expression's problem and nobody else's.
			LOG.log(Level.WARNING, "[Conditions] an expression ended with an error", failure);
			return new Outcome(false, String.valueOf(failure));
		}
	}

	private static OclOperation operation(String name, EClassifier answer,
			BiFunction<ServiceImplementation, String, Object> body) {
		return new OclOperation(name, ServicesPackage.Literals.SERVICE_IMPLEMENTATION, List.of(primitive("String")),
				answer, (self, arguments) -> body.apply((ServiceImplementation) self, String.valueOf(arguments[0])));
	}

	private static PrimitiveType primitive(String name) {
		PrimitiveType type = OclFactory.eINSTANCE.createPrimitiveType();
		type.setName(name);
		return type;
	}

	private static Boolean fulfils(ServiceImplementation implementation, String filter) {
		try {
			return FrameworkUtil.createFilter(filter).matches(Implementations.propertiesOf(implementation));
		} catch (InvalidSyntaxException unreadable) {
			throw new IllegalArgumentException("the filter " + filter + " cannot be read", unreadable);
		}
	}
}
