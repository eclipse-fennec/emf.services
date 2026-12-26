/*
 */
package org.eclipse.fennec.conditions;

import org.eclipse.emf.common.util.EList;

import org.eclipse.emf.ecore.EObject;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * A representation of the model object '<em><b>Expected Report</b></em>'.
 * <!-- end-user-doc -->
 *
 * <!-- begin-model-doc -->
 * Something that has to be reported for the condition to hold. It holds while at least one report that counts says it is fulfilled and none says it is not.
 * <!-- end-model-doc -->
 *
 * <p>
 * The following features are supported:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.ExpectedReport#getName <em>Name</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ExpectedReport#getReporters <em>Reporters</em>}</li>
 * </ul>
 *
 * @see org.eclipse.fennec.conditions.ConditionsPackage#getExpectedReport()
 * @model annotation="http://www.eclipse.org/emf/2002/Ecore constraints='nameNotBlank'"
 *        annotation="http://www.eclipse.org/fennec/m2x/ocl/1.0 nameNotBlank='name &lt;&gt; null and name.matches(\'^.*[^ ].*$\')'"
 * @generated
 */
@ProviderType
public interface ExpectedReport extends EObject {
	/**
	 * Returns the value of the '<em><b>Name</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * What is reported, as in ConditionReport.name. Several conditions may expect the same. Unique within one condition.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Name</em>' attribute.
	 * @see #setName(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getExpectedReport_Name()
	 * @model required="true"
	 * @generated
	 */
	String getName();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ExpectedReport#getName <em>Name</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Name</em>' attribute.
	 * @see #getName()
	 * @generated
	 */
	void setName(String value);

	/**
	 * Returns the value of the '<em><b>Reporters</b></em>' containment reference list.
	 * The list contents are of type {@link org.eclipse.fennec.conditions.Reporter}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Whose reports count. Those of anybody else are ignored for this condition. Empty = everybody who may report at all.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Reporters</em>' containment reference list.
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getExpectedReport_Reporters()
	 * @model containment="true"
	 * @generated
	 */
	EList<Reporter> getReporters();

} // ExpectedReport
