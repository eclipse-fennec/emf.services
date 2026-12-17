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

package org.eclipse.fennec.services.invocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.Argument;
import org.eclipse.fennec.services.BoolProperty;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.DoubleProperty;
import org.eclipse.fennec.services.EObjectListProperty;
import org.eclipse.fennec.services.EObjectProperty;
import org.eclipse.fennec.services.FloatProperty;
import org.eclipse.fennec.services.IntProperty;
import org.eclipse.fennec.services.LongProperty;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.ServiceInvocation;
import org.eclipse.fennec.services.ServiceInvocationResult;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ShortProperty;
import org.eclipse.fennec.services.StringListProperty;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.ValueListProperty;

/**
 * A call as a message, and its answer — {@link ServiceInvocation} and
 * {@link ServiceInvocationResult}.
 *
 * <p>What the REST flavor spreads over path, query, header and body has
 * to have one form where a transport carries nothing but messages, and
 * the model has said what that form is since it was written. This class
 * is the Java side of filling it in; the TypeScript mirror is
 * {@code invocation.ts} in {@code @ddsr/client}, and the two produce the
 * same document because a call may cross languages.
 *
 * <p>Two things a call deliberately does <em>not</em> carry, by the
 * model's own documentation: the correlation and the reply address.
 * Those belong to the envelope, and since #101 there is one.
 *
 * <p><strong>The call description travels with the call.</strong> A
 * {@code ServiceInvocation} points at its operation and each
 * {@link Argument} at its parameter — by reference and not by name,
 * because a name is a convention two ends can read differently. So
 * {@link #roots(ServiceInvocation)} hands a writer a second root that
 * describes the operation, and the references resolve inside the
 * document. Self-contained, like everything else on this wire.
 *
 * <p>Nothing here serialises. Which encoding a call travels in is the
 * contract's choice (#100) and therefore the codec's business, not
 * this class's.
 */
public final class Invocations {

	private Invocations() {
	}

	private static final ServicesFactory FACTORY = ServicesFactory.eINSTANCE;

	/** The Java types a Property of its own carries: a data type of one of them needs no literal. */
	private static final Set<Class<?>> WITH_A_PROPERTY = Set.of(String.class, Boolean.class, Character.class,
			Byte.class, Short.class, Integer.class, Long.class, Float.class, Double.class);

	/**
	 * A call to {@code operation} with these arguments, ready to be
	 * written.
	 *
	 * <p>The operation is described rather than referenced: a copy of it
	 * carrying the parameters this call fills. A copy because putting a
	 * contained object into a resource takes it OUT of its container —
	 * a caller that serialised its own contract's operation would lose
	 * it from the contract.
	 *
	 * @param operation the operation being called
	 * @param arguments the values, by parameter name; a name the
	 *                  operation does not declare is still sent, because
	 *                  refusing it here would hide the mistake rather
	 *                  than report it
	 */
	public static ServiceInvocation invocation(ServiceOperation operation, Map<String, ?> arguments) {
		if (operation == null) {
			throw new IllegalArgumentException("a call needs the operation it calls");
		}
		ServiceOperation description = describe(operation, arguments);
		ServiceInvocation invocation = FACTORY.createServiceInvocation();
		invocation.setOperation(description);
		for (Parameter parameter : description.getParameters()) {
			Argument argument = FACTORY.createArgument();
			argument.setParameter(parameter);
			Object value = arguments == null ? null : arguments.get(parameter.getName());
			Parameter declared = declaredParameter(operation, parameter.getName());
			argument.setValue(property(parameter.getName(), asWritten(value, declared), parameter.getType(),
					dataTypeOf(declared)));
			invocation.getArguments().add(argument);
		}
		return invocation;
	}

	/**
	 * The roots of the document for one call: the invocation and the
	 * description of the operation it names, in that order.
	 */
	public static List<EObject> roots(ServiceInvocation invocation) {
		List<EObject> roots = new ArrayList<>();
		roots.add(invocation);
		if (invocation.getOperation() != null && invocation.getOperation().eContainer() == null) {
			roots.add(invocation.getOperation());
		}
		return roots;
	}

	/** Which operation a call names, or {@code null} when it names none. */
	public static String operationNameOf(ServiceInvocation invocation) {
		return invocation == null || invocation.getOperation() == null
				? null
				: invocation.getOperation().getName();
	}

	/** The values of a call, by the names of the parameters they fill. */
	public static Map<String, Object> argumentsOf(ServiceInvocation invocation) {
		Map<String, Object> arguments = new LinkedHashMap<>();
		if (invocation == null) {
			return arguments;
		}
		for (Argument argument : invocation.getArguments()) {
			Parameter parameter = argument.getParameter();
			if (parameter != null && parameter.getName() != null) {
				arguments.put(parameter.getName(), value(argument.getValue()));
			}
		}
		return arguments;
	}

	/** An answer that has a value, or none for an operation that returns nothing. */
	public static ServiceInvocationResult result(Object value) {
		ServiceInvocationResult result = FACTORY.createServiceInvocationResult();
		if (value != null) {
			result.setValue(property("result", value, null));
		}
		return result;
	}

	private static ServiceInvocationResult result(Object value, String declaredType, EDataType dataType) {
		ServiceInvocationResult result = FACTORY.createServiceInvocationResult();
		if (value != null) {
			result.setValue(property("result", value, declaredType, dataType));
		}
		return result;
	}

	/**
	 * An answer whose value is written as its slot declares it
	 * ({@link #asWritten}).
	 *
	 * @param returned the operation's return slot, or {@code null}
	 */
	public static ServiceInvocationResult result(Object value, Parameter returned) {
		return result(asWritten(value, returned), returned == null ? null : returned.getType(), dataTypeOf(returned));
	}

	/**
	 * An answer that failed.
	 *
	 * <p>A {@link Diagnostic} because that is how this registry reports
	 * failures everywhere — a transport turns it into a status where it
	 * has one, and a message-only transport has none.
	 */
	public static ServiceInvocationResult failure(String message, int code) {
		ServiceInvocationResult result = FACTORY.createServiceInvocationResult();
		Diagnostic diagnostic = FACTORY.createDiagnostic();
		diagnostic.setSeverity(DiagnosticSeverity.ERROR);
		diagnostic.setMessage(message);
		diagnostic.setCode(code);
		result.setDiagnostic(diagnostic);
		return result;
	}

	/**
	 * An answer that failed, with the Diagnostic the operation returned
	 * for it — its code is what tells a caller which declared error
	 * this is. A copy: the Diagnostic may belong to whoever returned it.
	 */
	public static ServiceInvocationResult failure(Diagnostic diagnostic) {
		ServiceInvocationResult result = FACTORY.createServiceInvocationResult();
		result.setDiagnostic(EcoreUtil.copy(diagnostic));
		return result;
	}

	/** The value an answer carries, or {@code null} for none and for a failure. */
	public static Object valueOf(ServiceInvocationResult result) {
		return result == null || result.getDiagnostic() != null ? null : value(result.getValue());
	}

	/**
	 * The value, in the Property that fits it.
	 *
	 * <p>The parameter's declared type decides where it can: a {@code 1}
	 * sent for an {@code int} parameter must not arrive as a double,
	 * which is exactly the kind of quiet difference a JSON envelope
	 * could not express. Where the contract says nothing, the Java value
	 * decides.
	 *
	 * @param declaredType the model's type name, or {@code null}
	 */
	public static Property property(String name, Object value, String declaredType) {
		return property(name, value, declaredType, null);
	}

	private static Property property(String name, Object value, String declaredType, EDataType dataType) {
		Property property = typed(value, declaredType, dataType);
		if (property != null) {
			property.setName(name);
		}
		return property;
	}

	/** The value a Property carries, models included. */
	public static Object value(Property property) {
		if (property == null) {
			return null;
		}
		if (property instanceof StringProperty p) {
			return p.getValue();
		}
		if (property instanceof IntProperty p) {
			return p.getValue();
		}
		if (property instanceof LongProperty p) {
			return p.getValue();
		}
		if (property instanceof DoubleProperty p) {
			return p.getValue();
		}
		if (property instanceof FloatProperty p) {
			return p.getValue();
		}
		if (property instanceof ShortProperty p) {
			return p.getValue();
		}
		if (property instanceof BoolProperty p) {
			return p.isValue();
		}
		if (property instanceof StringListProperty p) {
			return p.getValue().toArray(String[]::new);
		}
		if (property instanceof ValueListProperty p) {
			return valuesOf(p);
		}
		if (property instanceof EObjectProperty p) {
			return p.getValue();
		}
		if (property instanceof EObjectListProperty p) {
			return new ArrayList<>(p.getValue());
		}
		return null;
	}

	private static ServiceOperation describe(ServiceOperation operation, Map<String, ?> arguments) {
		ServiceOperation description = FACTORY.createServiceOperation();
		description.setName(operation.getName());
		int index = 0;
		for (String name : arguments == null ? List.<String>of() : List.copyOf(arguments.keySet())) {
			Parameter declared = declaredParameter(operation, name);
			Parameter parameter = FACTORY.createParameter();
			parameter.setName(name);
			parameter.setIndex(declared != null ? declared.getIndex() : index);
			if (declared != null && declared.getType() != null) {
				parameter.setType(declared.getType());
			}
			description.getParameters().add(parameter);
			index++;
		}
		return description;
	}

	private static Parameter declaredParameter(ServiceOperation operation, String name) {
		for (Parameter parameter : operation.getParameters()) {
			if (name.equals(parameter.getName())) {
				return parameter;
			}
		}
		return null;
	}

	private static Property typed(Object value, String declaredType, EDataType dataType) {
		if (JavaValues.isSeveral(value)) {
			return several(JavaValues.elementsOf(value), declaredType, dataType);
		}
		if (value instanceof EObject model) {
			EObjectProperty property = FACTORY.createEObjectProperty();
			property.setValue(travelling(model));
			return property;
		}
		if (value == null) {
			return null;
		}
		String declared = declaredType == null ? "" : declaredType.toLowerCase();
		switch (declared) {
		case "int", "integer":
			return intProperty(asNumber(value).intValue());
		case "long":
			return longProperty(asNumber(value).longValue());
		case "short":
			return shortProperty(asNumber(value).shortValue());
		case "float":
			return floatProperty(asNumber(value).floatValue());
		case "double":
			return doubleProperty(asNumber(value).doubleValue());
		case "boolean", "bool":
			return boolProperty(value instanceof Boolean b ? b : Boolean.parseBoolean(value.toString()));
		case "string":
			return stringProperty(value.toString());
		default:
			break;
		}
		if (value instanceof Integer i) {
			return intProperty(i);
		}
		if (value instanceof Long l) {
			return longProperty(l);
		}
		if (value instanceof Short s) {
			return shortProperty(s);
		}
		if (value instanceof Float f) {
			return floatProperty(f);
		}
		if (value instanceof Double d) {
			return doubleProperty(d);
		}
		if (value instanceof Boolean b) {
			return boolProperty(b);
		}
		return stringProperty(value.toString());
	}

	/**
	 * Several values (a slot with {@code upperBound} other than 1): models
	 * in an {@link EObjectListProperty}, in order and contained like a
	 * single one; values in a {@link ValueListProperty} (#362), which says
	 * their type — the neutral name the slot declares, the slot's own data
	 * type where it has one, or else the one the Java values have — and
	 * holds one literal per value, a {@code null} named in
	 * {@code nullAt}. A list of {@code long} is {@code ["10003"]} with
	 * type {@code long}, never {@code "[10003]"}.
	 *
	 * <p>An empty list of no known type stays a list of models, as before:
	 * it carries no element to say otherwise, and every reader takes it as
	 * an empty list.
	 */
	private static Property several(List<Object> values, String declaredType, EDataType dataType) {
		boolean models = values.stream().anyMatch(EObject.class::isInstance);
		if (models) {
			if (!values.stream().allMatch(EObject.class::isInstance)) {
				throw new IllegalArgumentException("a list of models travels without "
						+ (values.contains(null) ? "null in it" : "values mixed into it"));
			}
			EObjectListProperty property = FACTORY.createEObjectListProperty();
			values.forEach(model -> property.getValue().add(travelling((EObject) model)));
			return property;
		}
		String type = elementClassOf(declaredType) != null ? declaredType.toLowerCase() : null;
		if (type == null && dataType == null) {
			if (values.isEmpty()) {
				return FACTORY.createEObjectListProperty();
			}
			type = values.stream().filter(v -> v != null).findFirst().map(Invocations::neutralTypeOf).orElse("string");
		}
		ValueListProperty property = FACTORY.createValueListProperty();
		property.setType(type);
		property.setEType(dataType);
		for (int i = 0; i < values.size(); i++) {
			Object value = values.get(i);
			if (value == null) {
				property.getNullAt().add(i);
				property.getValue().add("");
			} else {
				property.getValue().add(text(value, type));
			}
		}
		return property;
	}

	/** The neutral type name of a Java value, as a contract would write it. */
	private static String neutralTypeOf(Object value) {
		if (value instanceof Integer) {
			return "int";
		}
		if (value instanceof Long) {
			return "long";
		}
		if (value instanceof Short) {
			return "short";
		}
		if (value instanceof Float) {
			return "float";
		}
		if (value instanceof Double) {
			return "double";
		}
		if (value instanceof Boolean) {
			return "boolean";
		}
		return "string";
	}

	/**
	 * The values a {@link ValueListProperty} carries, each made its type
	 * again: by the data type where this side can resolve it, else by the
	 * neutral name, else as the literal itself. A position named in
	 * {@code nullAt} is {@code null}.
	 */
	private static List<Object> valuesOf(ValueListProperty property) {
		EDataType dataType = property.getEType() != null && !property.getEType().eIsProxy() ? property.getEType() : null;
		Class<?> element = elementClassOf(property.getType());
		List<Object> values = new ArrayList<>();
		for (int i = 0; i < property.getValue().size(); i++) {
			String literal = property.getValue().get(i);
			if (property.getNullAt().contains(i)) {
				values.add(null);
			} else if (dataType != null) {
				values.add(EcoreUtil.createFromString(dataType, literal));
			} else if (element != null) {
				values.add(JavaValues.fit(literal, element));
			} else {
				values.add(literal);
			}
		}
		return values;
	}

	/** One value of a list as text, in the form of its declared type where there is one. */
	private static String text(Object value, String declaredType) {
		String declared = declaredType == null ? "" : declaredType.toLowerCase();
		return switch (declared) {
		case "int", "integer" -> Integer.toString(asNumber(value).intValue());
		case "long" -> Long.toString(asNumber(value).longValue());
		case "short" -> Short.toString(asNumber(value).shortValue());
		case "float" -> Float.toString(asNumber(value).floatValue());
		case "double" -> Double.toString(asNumber(value).doubleValue());
		case "boolean", "bool" -> Boolean.toString(value instanceof Boolean b ? b : Boolean.parseBoolean(value.toString()));
		default -> value.toString();
		};
	}

	/**
	 * A value as the parameter that receives it declares it (#361): several
	 * values of a primitive type — a slot with {@code upperBound} other than
	 * 1, which travels as a {@link StringListProperty} — become a
	 * {@code List} of that type ({@code List<Long>} for {@code long}),
	 * whatever form they arrived in. Anything else is returned as it is.
	 *
	 * <p>The receiver's own contract decides, not the caller's description:
	 * it is the receiver that has to call something with the value.
	 */
	public static Object asDeclared(Object value, Parameter parameter) {
		EDataType dataType = dataTypeOf(parameter);
		if (dataType != null) {
			if (!JavaValues.isSeveral(value)) {
				return read(dataType, value);
			}
			List<Object> read = new ArrayList<>();
			for (Object one : JavaValues.elementsOf(value)) {
				read.add(read(dataType, one));
			}
			return read;
		}
		if (parameter == null || parameter.getUpperBound() == 1 || !JavaValues.isSeveral(value)) {
			return value;
		}
		Class<?> element = elementClassOf(parameter.getType());
		if (element == null) {
			return value;
		}
		List<Object> typed = new ArrayList<>();
		for (Object one : JavaValues.elementsOf(value)) {
			typed.add(JavaValues.fit(one, element));
		}
		return typed;
	}

	/**
	 * A value as it travels (#368): one typed by an Ecore data type — a
	 * date, an enum, a data type of the service's own model — as the
	 * literal of that type, several of them as one literal each. Only the
	 * data type knows that form; {@code toString()} of a Date is nothing a
	 * reader can take back. {@link #asDeclared} is the other direction.
	 *
	 * <p>Anything else is returned as it is, and so is a value of a data
	 * type that has a Property of its own: a slot typed by EInt travels as
	 * the int it always was.
	 *
	 * @param slot the parameter or return value that declares the type,
	 *             or {@code null}
	 */
	public static Object asWritten(Object value, Parameter slot) {
		EDataType dataType = dataTypeOf(slot);
		if (dataType == null || value == null) {
			return value;
		}
		if (!JavaValues.isSeveral(value)) {
			return written(dataType, value);
		}
		List<Object> written = new ArrayList<>();
		for (Object one : JavaValues.elementsOf(value)) {
			written.add(written(dataType, one));
		}
		return written;
	}

	private static Object written(EDataType dataType, Object value) {
		return dataType.isInstance(value) ? EcoreUtil.convertToString(dataType, value) : value;
	}

	private static Object read(EDataType dataType, Object value) {
		return value instanceof String literal ? EcoreUtil.createFromString(dataType, literal) : value;
	}

	/**
	 * The data type that writes and reads a slot's values, or {@code null}
	 * where there is none to ask: no slot, a slot typed by a class or by
	 * a neutral name, a type this side cannot resolve, and a type whose
	 * values a Property of their own carries.
	 */
	private static EDataType dataTypeOf(Parameter slot) {
		if (slot == null || !(slot.getEType() instanceof EDataType dataType) || dataType.eIsProxy()) {
			return null;
		}
		if (dataType instanceof EEnum) {
			return dataType;
		}
		Class<?> instance = dataType.getInstanceClass();
		return instance == null || instance.isPrimitive() || WITH_A_PROPERTY.contains(instance) ? null : dataType;
	}

	private static Class<?> elementClassOf(String declaredType) {
		String declared = declaredType == null ? "" : declaredType.toLowerCase();
		return switch (declared) {
		case "int", "integer" -> Integer.class;
		case "long" -> Long.class;
		case "short" -> Short.class;
		case "float" -> Float.class;
		case "double" -> Double.class;
		case "boolean", "bool" -> Boolean.class;
		case "string" -> String.class;
		default -> null;
		};
	}

	/**
	 * A model as it can travel: the property contains its value, and
	 * containment is exclusive — a live object that belongs to a resource
	 * or a container is copied rather than taken away from its owner.
	 */
	private static EObject travelling(EObject model) {
		return model.eResource() == null && model.eContainer() == null ? model : EcoreUtil.copy(model);
	}

	private static Number asNumber(Object value) {
		return value instanceof Number number ? number : Double.valueOf(value.toString());
	}

	private static Property intProperty(int value) {
		IntProperty property = FACTORY.createIntProperty();
		property.setValue(value);
		return property;
	}

	private static Property longProperty(long value) {
		LongProperty property = FACTORY.createLongProperty();
		property.setValue(value);
		return property;
	}

	private static Property shortProperty(short value) {
		ShortProperty property = FACTORY.createShortProperty();
		property.setValue(value);
		return property;
	}

	private static Property floatProperty(float value) {
		FloatProperty property = FACTORY.createFloatProperty();
		property.setValue(value);
		return property;
	}

	private static Property doubleProperty(double value) {
		DoubleProperty property = FACTORY.createDoubleProperty();
		property.setValue(value);
		return property;
	}

	private static Property boolProperty(boolean value) {
		BoolProperty property = FACTORY.createBoolProperty();
		property.setValue(value);
		return property;
	}

	private static Property stringProperty(String value) {
		StringProperty property = FACTORY.createStringProperty();
		property.setValue(value);
		return property;
	}
}
