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

package org.eclipse.fennec.services.derive;

import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.eclipse.emf.common.notify.Notifier;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EOperation;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EParameter;
import org.eclipse.emf.ecore.ETypedElement;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.impl.EPackageImpl;
import org.eclipse.fennec.services.Delivery;
import org.eclipse.fennec.services.OverflowPolicy;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.ServiceException;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.invocation.AsyncReturns;

/**
 * The contract of a plain Java interface.
 *
 * <p>An OSGi service is a Java interface and some properties. To publish
 * one into this registry it has to be said as a contract, and saying it
 * by hand next to the interface is the drift every part of this project
 * has been removing. So it is derived — which is what lets the RSA
 * facade export an ordinary service (#24), and what lets any provider
 * skip writing a contract document.
 *
 * <p><strong>The derived contract has to be the same every time.</strong>
 * Its fingerprint identifies it, and a consumer built against one
 * fingerprint does not accept another. Two things in reflection are not
 * stable on their own and are therefore decided here:
 *
 * <ul>
 * <li>{@link Class#getMethods()} returns methods in no specified order —
 *     it differs between JVMs and even between runs. Operations are
 *     therefore sorted by name, and by parameter types where a name
 *     repeats.</li>
 * <li>Parameter names are only in the class file when it was compiled
 *     with {@code -parameters}. Without that they read {@code arg0},
 *     {@code arg1} — stable, but not the source names. A build that
 *     turns the flag on or off therefore changes the contract, which is
 *     worth knowing before it happens.</li>
 * </ul>
 *
 * <p><strong>An interface EMF generated</strong> (#364) is an
 * {@link EObject}, and reflection finds everything EObject and Notifier
 * declare along with it. None of that is an operation: the consumer
 * holds the same interface, its proxy is an EObject of its own, and only
 * what the interface itself declares crosses the wire. Where the
 * interface is the instance class of an {@link EClass} with EOperations,
 * those are the operations, and the model is asked what reflection
 * cannot answer — the parameter names, which are there without
 * {@code -parameters}, and which EDataType a Java type stands for.
 * Everything else, the security annotations and how a result is
 * delivered included, is still read from the Java method.
 *
 * <p>What it refuses, it refuses loudly. A contract that quietly says
 * less than the interface does is worse than none: the provider would
 * serve something no consumer can address.
 */
public final class JavaContracts {

    /** How a Java type is named when the model has no metamodel type for it. */
    private static final Map<Class<?>, String> NEUTRAL_TYPES = neutralTypes();

    /** Whose methods are how an EMF object works, not what a service offers. */
    private static final Set<Class<?>> EMF_OWN = Set.of(EObject.class, InternalEObject.class, Notifier.class);

    private JavaContracts() {
    }

    /**
     * Derive the contract of a service interface.
     *
     * @param service the interface an OSGi service is registered under
     * @param version the contract's version — a contract without one
     *                cannot be addressed, so it is asked for rather than
     *                invented
     */
    public static ServiceInterface contractOf(Class<?> service, String version) {
        return contractOf(service, version, JavaContracts::registeredEClass);
    }

    /**
     * Derive the contract, resolving model types through {@code types}.
     *
     * @param types what a Java class is in the metamodel, or {@code null}
     *              when it is not a modelled type. The default asks the
     *              EPackage registry; a caller that knows its packages can
     *              answer faster and without depending on what happens to
     *              be registered.
     */
    public static ServiceInterface contractOf(Class<?> service, String version,
            Function<Class<?>, EClassifier> types) {
        if (service == null || !service.isInterface()) {
            throw new IllegalArgumentException(
                    "a contract is derived from an interface, got " + (service == null ? "null" : service.getName()));
        }
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("a contract needs a version; " + service.getName() + " got none");
        }

        ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
        contract.setName(service.getSimpleName());
        contract.setVersion(version);
        contract.setSecurity(requirementOf(service));

        EClass model = modelOf(service, types);
        Map<String, ServiceException> errors = new LinkedHashMap<>();
        List<Method> operations = operations(service, model);
        requireOneErrorPerName(service, operations);
        for (Method method : operations) {
            ServiceOperation operation = operationOf(method, modelled(model, method), types, errors);
            operation.setSecurity(requirementOf(service, method));
            contract.getOperations().add(operation);
        }
        contract.getExceptions().addAll(errors.values());
        return contract;
    }

    /**
     * The methods that are operations, in the order the contract states
     * them.
     *
     * <p>Static methods are not part of what a service instance offers.
     * A {@code default} method is: a caller cannot tell it apart from
     * any other, and the service answers it.
     */
    private static List<Method> operations(Class<?> service, EClass model) {
        List<Method> methods = new ArrayList<>();
        for (Method method : service.getMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || EMF_OWN.contains(method.getDeclaringClass())) {
                continue;
            }
            // What the compiler adds where a method narrows a generic one
            // is the same operation again.
            if (method.isBridge()) {
                continue;
            }
            // Of a modelled interface only its EOperations: the accessors
            // of its features are how the object is read, like eGet.
            if (model == null || modelled(model, method) != null) {
                methods.add(method);
            }
        }
        methods.sort(Comparator.comparing(Method::getName).thenComparing(JavaContracts::signature)
                .thenComparing(method -> method.getDeclaringClass().getName()));
        // One method that two super-interfaces declare is one operation.
        for (int i = methods.size() - 1; i > 0; i--) {
            Method before = methods.get(i - 1);
            Method method = methods.get(i);
            if (before.getName().equals(method.getName()) && signature(before).equals(signature(method))
                    && before.getGenericReturnType().equals(method.getGenericReturnType())) {
                methods.remove(i);
            }
        }
        if (model != null) {
            for (EOperation declared : model.getEAllOperations()) {
                if (methods.stream().noneMatch(method -> matches(declared, method))) {
                    throw new IllegalArgumentException(service.getName() + " is modelled as " + model.getName()
                            + ", whose operation " + declared.getName() + " with " + declared.getEParameters().size()
                            + " parameter(s) the interface does not declare — the model and the generated code"
                            + " have drifted apart");
                }
            }
        }

        // An operation is addressed by name — in a flavor's path, in a
        // proxy's call, in the consumer's lookup. Two methods of one name
        // would be one name for two things, and whichever answered would
        // be luck. Rename one, or split the interface.
        Map<String, Long> byName = methods.stream()
                .collect(Collectors.groupingBy(Method::getName, Collectors.counting()));
        String overloaded = byName.entrySet().stream()
                .filter(e -> e.getValue() > 1)
                .map(e -> e.getKey() + " (" + e.getValue() + "×)")
                .sorted()
                .collect(Collectors.joining(", "));
        if (!overloaded.isEmpty()) {
            throw new IllegalArgumentException(service.getName()
                    + " cannot be a contract: an operation is addressed by name, and these are declared more than once: "
                    + overloaded);
        }
        return methods;
    }

    /**
     * The EClass a service interface was generated from, where that says
     * what it offers: it has to be the class of exactly this interface,
     * and to declare operations. A modelled type without any is a data
     * class someone registered as a service, and is read like any other
     * interface.
     */
    private static EClass modelOf(Class<?> service, Function<Class<?>, EClassifier> types) {
        if (types == null || !EObject.class.isAssignableFrom(service)) {
            return null;
        }
        return types.apply(service) instanceof EClass eClass
                && service.equals(eClass.getInstanceClass())
                && !eClass.getEAllOperations().isEmpty() ? eClass : null;
    }

    /** The EOperation a method implements, or {@code null} where the interface is not modelled. */
    private static EOperation modelled(EClass model, Method method) {
        if (model == null) {
            return null;
        }
        for (EOperation declared : model.getEAllOperations()) {
            if (matches(declared, method)) {
                return declared;
            }
        }
        return null;
    }

    /** By name and number of parameters — which is all an operation is addressed by. */
    private static boolean matches(EOperation declared, Method method) {
        return method.getName().equals(declared.getName())
                && method.getParameterCount() == declared.getEParameters().size();
    }

    /**
     * What the model says about a slot that the Java type cannot. The
     * type is the model's own — a java.util.Date is an EDate because the
     * model says so, not because something registered happens to have
     * that instance class — and so is how many values there may be.
     */
    private static Parameter modelled(Parameter slot, ETypedElement declared) {
        if (declared.isMany()) {
            slot.setUpperBound(declared.getUpperBound());
        }
        return slot;
    }

    /** The part of a signature that tells two same-named methods apart. */
    private static String signature(Method method) {
        return Arrays.stream(method.getParameterTypes()).map(Class::getName).collect(Collectors.joining(","));
    }

    /** An error is known by its simple name, so two classes of one name would be one error for both. */
    private static void requireOneErrorPerName(Class<?> service, List<Method> operations) {
        Map<String, Class<?>> known = new LinkedHashMap<>();
        for (Method method : operations) {
            for (Class<?> raised : method.getExceptionTypes()) {
                Class<?> other = known.putIfAbsent(raised.getSimpleName(), raised);
                if (other != null && other != raised) {
                    throw new IllegalArgumentException(service.getName() + " cannot be a contract: " + other.getName()
                            + " and " + raised.getName() + " would be one error, because an error is known by its"
                            + " simple name");
                }
            }
        }
    }

    private static ServiceOperation operationOf(Method method, EOperation declared,
            Function<Class<?>, EClassifier> types, Map<String, ServiceException> errors) {
        ServiceOperation operation = ServicesFactory.eINSTANCE.createServiceOperation();
        operation.setName(method.getName());

        java.lang.reflect.Parameter[] parameters = method.getParameters();
        for (int i = 0; i < parameters.length; i++) {
            if (declared == null) {
                operation.getParameters().add(parameterOf(parameters[i], parameters[i].getName(), i, method, types));
            } else {
                EParameter said = declared.getEParameters().get(i);
                operation.getParameters().add(modelled(
                        parameterOf(parameters[i], said.getName(), i, method, any -> said.getEType()), said));
            }
        }
        // A method that answers later returns what its holder holds
        // (osgi.async): Promise<String> is a string to the contract. That
        // the answer comes later is each end's own business, so a
        // synchronous and an asynchronous interface describe one contract.
        Class<?> returned = method.getReturnType();
        Type generic = method.getGenericReturnType();
        boolean promised = AsyncReturns.isHolder(returned);
        if (promised) {
            generic = AsyncReturns.valueType(generic);
            returned = AsyncReturns.rawOf(generic);
        }
        if (returned != void.class) {
            Parameter result = declared == null
                    ? slot("result", returned, generic, method, types)
                    : modelled(slot("result", returned, generic, method, any -> declared.getEType()), declared);
            if (promised && result.getDelivery() == Delivery.VALUE) {
                // Said in the contract, and not part of its identity: a
                // reader may still take the value synchronously (sd1
                // leaves PROMISE out), but one that generates code or
                // sets a timeout knows the answer is an event.
                result.setDelivery(Delivery.PROMISE);
            }
            Broadcast broadcast = method.getAnnotation(Broadcast.class);
            if (broadcast != null) {
                // A stream every receiver shares (#252): subscribed to,
                // so it takes nothing, and what a receiver may lose is
                // part of what it is promised.
                if (result.getDelivery() != Delivery.STREAM || method.getParameterCount() > 0) {
                    throw new IllegalArgumentException(method.getDeclaringClass().getSimpleName() + "."
                            + method.getName() + " is a @Broadcast, which is a stream returned by a method without"
                            + " arguments");
                }
                OverflowPolicy overflow = OverflowPolicy.get(broadcast.overflow());
                if (overflow == null) {
                    throw new IllegalArgumentException(method.getDeclaringClass().getSimpleName() + "."
                            + method.getName() + ": '" + broadcast.overflow()
                            + "' is no overflow policy — FAIL, DISCARD_OLDEST or BLOCK");
                }
                result.setDelivery(Delivery.BROADCAST);
                result.setOverflow(overflow);
            }
            operation.setReturnValue(result);
        }
        for (Class<?> raised : sorted(method.getExceptionTypes())) {
            operation.getExceptions().add(errors.computeIfAbsent(raised.getSimpleName(), name -> {
                ServiceException error = ServicesFactory.eINSTANCE.createServiceException();
                error.setName(name);
                // Symbolic, not the Java FQN: what a consumer in another
                // language sees on the wire is a name, not a class.
                error.setType(name);
                return error;
            }));
        }
        return operation;
    }

    /** The role Jakarta Security reserves for "any authenticated caller". */
    static final String ANY_AUTHENTICATED = "**";

    /**
     * Who may call one operation, where that is not what the contract says
     * for all of them. The method's own annotation decides. Without one,
     * whatever the interfaces above say about it counts as well: an
     * interface does not become open because another one extends it.
     *
     * @throws IllegalArgumentException when they say different things, and
     *         the method does not decide between them
     */
    private static SecurityRequirement requirementOf(Class<?> service, Method method) {
        Method own = declared(service, method);
        SecurityRequirement decided = own == null ? null : requirementOf(own);
        if (decided != null) {
            return decided;
        }
        Map<List<Object>, SecurityRequirement> said = new LinkedHashMap<>();
        Map<List<Object>, String> by = new LinkedHashMap<>();
        collect(service, method, said, by);
        if (said.size() > 1) {
            throw new IllegalArgumentException(service.getName() + "." + method.getName()
                    + " is annotated differently by " + String.join(" and ", by.values())
                    + ": annotate the method in " + service.getSimpleName() + " to say which counts");
        }
        SecurityRequirement forAll = requirementOf(service);
        SecurityRequirement one = said.isEmpty() ? null : said.values().iterator().next();
        return one == null || forAll != null && meaning(forAll).equals(meaning(one)) ? null : one;
    }

    /** What an interface that has the method, and those above it, say about who may call it. */
    private static void collect(Class<?> type, Method method, Map<List<Object>, SecurityRequirement> said,
            Map<List<Object>, String> by) {
        if (EMF_OWN.contains(type) || Arrays.stream(type.getMethods()).noneMatch(each -> isSame(each, method))) {
            return;
        }
        Method own = declared(type, method);
        SecurityRequirement decided = own == null ? null : requirementOf(own);
        String where = type.getName() + "." + method.getName();
        if (decided == null) {
            decided = requirementOf(type);
            where = type.getName();
        }
        if (decided != null) {
            said.putIfAbsent(meaning(decided), decided);
            by.putIfAbsent(meaning(decided), where);
        }
        if (own != null && requirementOf(own) != null) {
            return;
        }
        for (Class<?> above : type.getInterfaces()) {
            collect(above, method, said, by);
        }
    }

    private static List<Object> meaning(SecurityRequirement requirement) {
        return List.of(requirement.isAuthenticated(), Set.copyOf(requirement.getScopes()));
    }

    private static Method declared(Class<?> type, Method method) {
        return Arrays.stream(type.getDeclaredMethods())
                .filter(each -> !each.isBridge() && isSame(each, method)).findFirst().orElse(null);
    }

    /** By name and number of parameters: a contract has one operation of a name, and generics change the types. */
    private static boolean isSame(Method one, Method other) {
        return one.getName().equals(other.getName()) && one.getParameterCount() == other.getParameterCount();
    }

    /**
     * Who may call, as the interface or the method says it with the
     * Jakarta security annotations (SECURITY.md §6) — the same ones a
     * hand-written resource carries, so a service written for JAX-RS and
     * one exported through RSA are annotated alike:
     *
     * <ul>
     * <li>{@code @RolesAllowed({...})} — a principal carrying all of the
     *     names; they land in {@code scopes}, which the verifier reads from
     *     the token's scope claim, roles included. {@code "**"} is the
     *     Jakarta spelling of "any authenticated caller" and names no
     *     scope, so {@code @RolesAllowed("**")} is a requirement without
     *     scopes — what the m2t resource template writes for one;</li>
     * <li>{@code @PermitAll} — explicitly open, which on a method lifts
     *     the interface's default;</li>
     * <li>{@code @DenyAll} — not expressible: a contract describes what a
     *     caller may do, not an operation nobody may call. Leave it out of
     *     the interface instead.</li>
     * </ul>
     *
     * <p>Read by name, not by type, so that this bundle does not depend on
     * jakarta.annotation: an interface whose annotation classes are not
     * visible carries no annotations Java could report anyway.
     *
     * @return the requirement, or {@code null} when the element states none
     */
    static SecurityRequirement requirementOf(AnnotatedElement element) {
        for (Annotation annotation : element.getAnnotations()) {
            String name = annotation.annotationType().getName();
            switch (simpleSecurityName(name)) {
            case "RolesAllowed" -> {
                SecurityRequirement requirement = ServicesFactory.eINSTANCE.createSecurityRequirement();
                requirement.setAuthenticated(true);
                Arrays.stream(rolesOf(annotation))
                        .filter(role -> !ANY_AUTHENTICATED.equals(role))
                        .forEach(requirement.getScopes()::add);
                return requirement;
            }
            case "PermitAll" -> {
                SecurityRequirement requirement = ServicesFactory.eINSTANCE.createSecurityRequirement();
                requirement.setAuthenticated(false);
                return requirement;
            }
            case "DenyAll" -> throw new IllegalArgumentException(element
                    + " is @DenyAll: a contract cannot state an operation nobody may call — leave it out of the interface");
            default -> {
                // not a security annotation
            }
            }
        }
        return null;
    }

    /** The simple name of a Jakarta (or older javax) security annotation, or "". */
    private static String simpleSecurityName(String annotationType) {
        for (String prefix : List.of("jakarta.annotation.security.", "javax.annotation.security.")) {
            if (annotationType.startsWith(prefix)) {
                return annotationType.substring(prefix.length());
            }
        }
        return "";
    }

    private static String[] rolesOf(Annotation rolesAllowed) {
        try {
            return (String[]) rolesAllowed.annotationType().getMethod("value").invoke(rolesAllowed);
        } catch (ReflectiveOperationException | ClassCastException e) {
            throw new IllegalArgumentException("cannot read the roles of " + rolesAllowed, e);
        }
    }

    private static List<Class<?>> sorted(Class<?>[] types) {
        List<Class<?>> all = new ArrayList<>(List.of(types));
        all.sort(Comparator.<Class<?>, String>comparing(Class::getSimpleName)
                .thenComparing(Class::getName));
        return all;
    }

    private static Parameter parameterOf(java.lang.reflect.Parameter parameter, String name, int index,
            Method method, Function<Class<?>, EClassifier> types) {
        Parameter slot = slot(name, parameter.getType(), parameter.getParameterizedType(), method, types);
        slot.setIndex(index);
        return slot;
    }

    /**
     * One slot of an operation — a parameter or the return value.
     *
     * <p>A boxed primitive says the value may be absent, which is what
     * {@code optional} means here; the unboxed one cannot be null and is
     * therefore required. That is the same reading the templates use in
     * the other direction (#75).
     */
    private static Parameter slot(String name, Class<?> raw, Type generic, Method method,
            Function<Class<?>, EClassifier> types) {
        Parameter slot = ServicesFactory.eINSTANCE.createParameter();
        slot.setName(name);

        Class<?> element = raw;
        if (AsyncReturns.isStream(raw)) {
            // A stream of T: any number of values over time. Unbounded by
            // definition, and another contract than a list of T — which
            // arrives complete.
            Type carried = AsyncReturns.valueType(generic);
            if (!(carried instanceof Class<?> streamed) || streamed == void.class) {
                throw new IllegalArgumentException(method.getDeclaringClass().getSimpleName() + "."
                        + method.getName() + ": slot '" + name + "' is a stream without a single element type — "
                        + "a contract has to say what flows in it.");
            }
            element = streamed;
            slot.setUpperBound(-1);
            slot.setDelivery(Delivery.STREAM);
        } else if (raw.isArray()) {
            element = raw.getComponentType();
            slot.setUpperBound(-1);
        } else if (Collection.class.isAssignableFrom(raw)) {
            element = elementOf(generic, method, name);
            slot.setUpperBound(-1);
        }

        if (element.isPrimitive() && NEUTRAL_TYPES.containsKey(element)) {
            slot.setType(NEUTRAL_TYPES.get(element));
        } else if (NEUTRAL_TYPES.containsKey(element)) {
            slot.setType(NEUTRAL_TYPES.get(element));
            // Boxed, or a String: it can be null, so the contract says so.
            slot.setOptional(true);
        } else {
            EClassifier modelled = types == null || element.isPrimitive() ? null : types.apply(element);
            if (modelled == null) {
                throw new IllegalArgumentException(method.getDeclaringClass().getSimpleName() + "." + method.getName()
                        + ": no contract type for " + element.getName() + " (slot '" + name + "'). "
                        + "Primitives, their boxed forms, String and modelled EObject types can be derived; "
                        + "anything else has to be modelled first.");
            }
            slot.setEType(modelled);
            slot.setOptional(true);
        }
        return slot;
    }

    private static Class<?> elementOf(Type generic, Method method, String name) {
        if (generic instanceof ParameterizedType parameterized
                && parameterized.getActualTypeArguments().length == 1
                && parameterized.getActualTypeArguments()[0] instanceof Class<?> element) {
            return element;
        }
        throw new IllegalArgumentException(method.getDeclaringClass().getSimpleName() + "." + method.getName()
                + ": slot '" + name + "' is a collection without a single element type — "
                + "a contract has to say what travels in it.");
    }

    /**
     * The EClass a Java class stands for, asked of the packages that are
     * registered. Only what is loaded can answer, which is why a caller
     * that knows its own packages should say so rather than rely on this.
     */
    private static EClassifier registeredEClass(Class<?> candidate) {
        if (!EObject.class.isAssignableFrom(candidate)) {
            return null;
        }
        // The registry has no order of its own, and the choice is part of the
        // fingerprint: generated code before a copy somebody loaded, then by name.
        List<Object> packages = new ArrayList<>(EPackage.Registry.INSTANCE.values());
        packages.removeIf(registered -> !(registered instanceof EPackage));
        packages.sort(Comparator.comparing((Object registered) -> registered.getClass() == EPackageImpl.class)
                .thenComparing(registered -> String.valueOf(((EPackage) registered).getNsURI())));
        for (Object registered : packages) {
            if (!(registered instanceof EPackage ePackage)) {
                continue;
            }
            for (EClassifier classifier : ePackage.getEClassifiers()) {
                if (classifier instanceof EClass eClass && candidate.equals(eClass.getInstanceClass())) {
                    return eClass;
                }
            }
        }
        return null;
    }

    private static Map<Class<?>, String> neutralTypes() {
        Map<Class<?>, String> types = new LinkedHashMap<>();
        types.put(boolean.class, "boolean");
        types.put(Boolean.class, "boolean");
        types.put(byte.class, "byte");
        types.put(Byte.class, "byte");
        types.put(short.class, "short");
        types.put(Short.class, "short");
        types.put(int.class, "int");
        types.put(Integer.class, "int");
        types.put(long.class, "long");
        types.put(Long.class, "long");
        types.put(float.class, "float");
        types.put(Float.class, "float");
        types.put(double.class, "double");
        types.put(Double.class, "double");
        types.put(String.class, "string");
        return types;
    }
}
