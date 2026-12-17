/*
 */
package org.eclipse.fennec.services;

import org.eclipse.emf.common.util.EList;

import org.eclipse.emf.ecore.EDataType;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * A representation of the model object '<em><b>Value List Property</b></em>'.
 * <!-- end-user-doc -->
 *
 * <!-- begin-model-doc -->
 * Property carrying an ordered list of values of one data type, for an argument or a result whose slot is typed by a data type and many-valued (upperBound other than 1). The twin of EObjectListProperty for values: the type travels with the values, so a receiver without a contract reads numbers as numbers. Each value is the literal of its data type (EcoreUtil.convertToString / createFromString); the list keeps its order and may hold the same value twice. Empty list = no values.
 * <!-- end-model-doc -->
 *
 * <p>
 * The following features are supported:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.services.ValueListProperty#getType <em>Type</em>}</li>
 *   <li>{@link org.eclipse.fennec.services.ValueListProperty#getEType <em>EType</em>}</li>
 *   <li>{@link org.eclipse.fennec.services.ValueListProperty#getValue <em>Value</em>}</li>
 *   <li>{@link org.eclipse.fennec.services.ValueListProperty#getNullAt <em>Null At</em>}</li>
 * </ul>
 *
 * @see org.eclipse.fennec.services.ServicesPackage#getValueListProperty()
 * @model annotation="http://www.eclipse.org/emf/2002/Ecore constraints='typeOrEType nullsWithinValues'"
 *        annotation="http://www.eclipse.org/fennec/m2x/ocl/1.0 typeOrEType='type &lt;&gt; null or eType &lt;&gt; null' nullsWithinValues='nullAt-&gt;forAll(i | i &gt;= 0 and i &lt; value-&gt;size())'"
 * @generated
 */
@ProviderType
public interface ValueListProperty extends Property {
	/**
	 * Returns the value of the '<em><b>Type</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Language-neutral type name of every value, as Parameter.type writes it ('long', 'int', 'double', 'boolean', 'string', …). A writer sets it whenever the type is one of these; 'eType' is the precise statement for any other data type. At least one of the two MUST be set.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Type</em>' attribute.
	 * @see #setType(String)
	 * @see org.eclipse.fennec.services.ServicesPackage#getValueListProperty_Type()
	 * @model
	 * @generated
	 */
	String getType();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.services.ValueListProperty#getType <em>Type</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Type</em>' attribute.
	 * @see #getType()
	 * @generated
	 */
	void setType(String value);

	/**
	 * Returns the value of the '<em><b>EType</b></em>' reference.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * The data type of every value, for a type the neutral names do not cover (an EDataType or EEnum of a payload model). Serialized as a cross-document href '<nsURI>#//<Name>'; a reader that cannot resolve it falls back to 'type', and without 'type' reads the literals as text.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>EType</em>' reference.
	 * @see #setEType(EDataType)
	 * @see org.eclipse.fennec.services.ServicesPackage#getValueListProperty_EType()
	 * @model
	 * @generated
	 */
	EDataType getEType();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.services.ValueListProperty#getEType <em>EType</em>}' reference.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>EType</em>' reference.
	 * @see #getEType()
	 * @generated
	 */
	void setEType(EDataType value);

	/**
	 * Returns the value of the '<em><b>Value</b></em>' attribute list.
	 * The list contents are of type {@link java.lang.String}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * One literal per position, in order. At a position named in 'nullAt' the entry is a placeholder (written as the empty string) and is not read.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Value</em>' attribute list.
	 * @see org.eclipse.fennec.services.ServicesPackage#getValueListProperty_Value()
	 * @model unique="false"
	 * @generated
	 */
	EList<String> getValue();

	/**
	 * Returns the value of the '<em><b>Null At</b></em>' attribute list.
	 * The list contents are of type {@link java.lang.Integer}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Zero-based positions in 'value' that hold null. Explicit rather than a nil element, so every codec (XMI, Protobuf, JSON, the TS track) carries it the same way. Empty = no null.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Null At</em>' attribute list.
	 * @see org.eclipse.fennec.services.ServicesPackage#getValueListProperty_NullAt()
	 * @model
	 * @generated
	 */
	EList<Integer> getNullAt();

} // ValueListProperty
