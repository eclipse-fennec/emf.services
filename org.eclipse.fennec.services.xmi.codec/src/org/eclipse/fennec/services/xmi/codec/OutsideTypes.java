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

package org.eclipse.fennec.services.xmi.codec;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.emf.ecore.EAnnotation;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.impl.EClassImpl;
import org.eclipse.emf.ecore.impl.EDataTypeImpl;
import org.eclipse.emf.ecore.impl.EEnumImpl;
import org.eclipse.emf.ecore.impl.EPackageImpl;
import org.eclipse.emf.ecore.util.ExtendedMetaData;
import org.eclipse.emf.ecore.xml.type.XMLTypePackage;

/**
 * Which Java classes a type may stand for when its definition was read
 * from a document, and which values are never read at all.
 *
 * <p>A classifier names its Java class as text, and EMF loads whatever is
 * named there. For a model that came from outside only the ordinary value
 * types are loaded: those of the Java language, numbers and dates, what
 * EMF's own packages use, and what a data type of a generated package in
 * this framework stands for. Any other name stays what it is, a text: the
 * model is complete and is written as it was read, only no value of that
 * type can be made, exactly as with a class that is not installed.
 */
final class OutsideTypes {

	private static final Set<String> JAVA = Set.of(
			"java.lang.Boolean", "java.lang.Byte", "java.lang.Character", "java.lang.Double", "java.lang.Float",
			"java.lang.Integer", "java.lang.Long", "java.lang.Short", "java.lang.String", "java.lang.Object",
			"java.lang.Number", "java.lang.CharSequence", "java.lang.Iterable", "java.lang.Enum",
			"java.math.BigDecimal", "java.math.BigInteger", "java.net.URI",
			"java.time.Duration", "java.time.Instant", "java.time.LocalDate", "java.time.LocalDateTime",
			"java.time.LocalTime", "java.time.OffsetDateTime", "java.time.Period", "java.time.ZonedDateTime",
			"java.util.Calendar", "java.util.Collection", "java.util.Date", "java.util.Iterator", "java.util.List",
			"java.util.Locale", "java.util.Map", "java.util.Map$Entry", "java.util.Set", "java.util.UUID");

	/** What Ecore and the XML types of EMF use themselves. */
	private static final Set<String> EMF = new HashSet<>();

	static {
		for (EPackage own : List.of(EcorePackage.eINSTANCE, XMLTypePackage.eINSTANCE)) {
			for (EClassifier classifier : own.getEClassifiers()) {
				if (classifier.getInstanceClassName() != null) {
					EMF.add(classifier.getInstanceClassName());
				}
			}
		}
	}

	private OutsideTypes() {
	}

	/**
	 * Whether values of this type are never read from text: EMF would
	 * deserialise an {@code EJavaObject} and load an {@code EJavaClass}.
	 */
	static boolean neverRead(EClassifier type) {
		return type == EcorePackage.Literals.EJAVA_OBJECT || type == EcorePackage.Literals.EJAVA_CLASS;
	}

	/** Ecore's own elements as this bundle makes them when it reads one, or {@code null} for any other type. */
	static EObject create(EClassifier type) {
		if (type == EcorePackage.Literals.EDATA_TYPE) {
			return new OutsideDataType();
		}
		if (type == EcorePackage.Literals.EENUM) {
			return new OutsideEnum();
		}
		return type == EcorePackage.Literals.ECLASS ? new OutsideClass() : null;
	}

	/**
	 * Refuses a definition through which a value that is never read would
	 * be read after all: as the default value of an attribute, or as the
	 * type another data type is based on.
	 */
	static void check(EObject element) {
		if (element instanceof EAttribute attribute && attribute.getDefaultValueLiteral() != null
				&& neverRead(typeOf(attribute))) {
			throw new IllegalArgumentException("attribute " + attribute.getName()
					+ " gives a default value for a type whose values are never read");
		}
		if (element instanceof EDataType dataType) {
			EAnnotation extended = dataType.getEAnnotation(ExtendedMetaData.ANNOTATION_URI);
			if (extended == null) {
				return;
			}
			for (String based : extended.getDetails().values()) {
				if (based != null && (based.contains(EcorePackage.eNS_URI + "#EJavaObject")
						|| based.contains(EcorePackage.eNS_URI + "#EJavaClass"))) {
					throw new IllegalArgumentException(
							"data type " + dataType.getName() + " is based on a type whose values are never read");
				}
			}
		}
	}

	/** The attribute's type without resolving anything but a type of Ecore itself. */
	private static EClassifier typeOf(EAttribute attribute) {
		EObject type = (EObject) attribute.eGet(EcorePackage.Literals.ETYPED_ELEMENT__ETYPE, false);
		if (type instanceof InternalEObject proxy && proxy.eIsProxy()
				&& EcorePackage.eNS_URI.equals(proxy.eProxyURI().trimFragment().toString())) {
			type = EcorePackage.eINSTANCE.eResource().getEObject(proxy.eProxyURI().fragment());
		}
		return type instanceof EClassifier classifier ? classifier : null;
	}

	/** The class of this name if a model from outside may stand for it. */
	private static boolean mayLoad(String name) {
		String component = name;
		if (component.startsWith("[")) {
			component = component.substring(component.lastIndexOf('[') + 1);
			if (component.length() == 1) {
				return true;
			}
			component = component.substring(1, component.length() - 1);
		}
		return JAVA.contains(component) || EMF.contains(component);
	}

	/** What a data type of a generated package here stands for under this name. */
	private static Class<?> ofGeneratedPackage(String name) {
		for (Object registered : List.copyOf(EPackage.Registry.INSTANCE.values())) {
			if (!(registered instanceof EPackage ePackage) || ePackage.getClass() == EPackageImpl.class) {
				continue;
			}
			for (EClassifier classifier : ePackage.getEClassifiers()) {
				if (name.equals(classifier.getInstanceClassName()) && !(classifier instanceof Outside)) {
					return classifier.getInstanceClass();
				}
			}
		}
		return null;
	}

	/** Marks a classifier whose definition was read from a document. */
	private interface Outside {
	}

	private static Class<?> generatedOrNone(String name) throws ClassNotFoundException {
		Class<?> known = ofGeneratedPackage(name);
		if (known == null) {
			throw new ClassNotFoundException(name);
		}
		return known;
	}

	private static final class OutsideDataType extends EDataTypeImpl implements Outside {

		@Override
		protected Class<?> getClassForName(String name) throws ClassNotFoundException {
			return mayLoad(name) ? super.getClassForName(name) : generatedOrNone(name);
		}
	}

	private static final class OutsideEnum extends EEnumImpl implements Outside {

		@Override
		protected Class<?> getClassForName(String name) throws ClassNotFoundException {
			return mayLoad(name) ? super.getClassForName(name) : generatedOrNone(name);
		}
	}

	private static final class OutsideClass extends EClassImpl implements Outside {

		@Override
		protected Class<?> getClassForName(String name) throws ClassNotFoundException {
			return mayLoad(name) ? super.getClassForName(name) : generatedOrNone(name);
		}
	}
}
