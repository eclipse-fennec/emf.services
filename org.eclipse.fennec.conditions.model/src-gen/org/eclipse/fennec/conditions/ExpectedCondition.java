/*
 */
package org.eclipse.fennec.conditions;

import org.eclipse.emf.ecore.EObject;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * A representation of the model object '<em><b>Expected Condition</b></em>'.
 * <!-- end-user-doc -->
 *
 * <!-- begin-model-doc -->
 * Another condition that has to be satisfied for this one to hold.
 * <!-- end-model-doc -->
 *
 * <p>
 * The following features are supported:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.ExpectedCondition#getId <em>Id</em>}</li>
 * </ul>
 *
 * @see org.eclipse.fennec.conditions.ConditionsPackage#getExpectedCondition()
 * @model annotation="http://www.eclipse.org/emf/2002/Ecore constraints='idNotBlank'"
 *        annotation="http://www.eclipse.org/fennec/m2x/ocl/1.0 idNotBlank='id &lt;&gt; null and id.matches(\'^.*[^ ].*$\')'"
 * @generated
 */
@ProviderType
public interface ExpectedCondition extends EObject {
	/**
	 * Returns the value of the '<em><b>Id</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * The ConditionDefinition.id of the other condition. Unique within one condition.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Id</em>' attribute.
	 * @see #setId(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getExpectedCondition_Id()
	 * @model required="true"
	 * @generated
	 */
	String getId();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ExpectedCondition#getId <em>Id</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Id</em>' attribute.
	 * @see #getId()
	 * @generated
	 */
	void setId(String value);

} // ExpectedCondition
