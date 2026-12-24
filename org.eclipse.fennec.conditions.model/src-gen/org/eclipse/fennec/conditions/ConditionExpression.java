/*
 */
package org.eclipse.fennec.conditions;

import org.eclipse.emf.ecore.EObject;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * A representation of the model object '<em><b>Condition Expression</b></em>'.
 * <!-- end-user-doc -->
 *
 * <!-- begin-model-doc -->
 * A named OCL expression over the registry the services come from. Answers true or false; anything else counts as false and is reported as a problem.
 * <!-- end-model-doc -->
 *
 * <p>
 * The following features are supported:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionExpression#getName <em>Name</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionExpression#getExpression <em>Expression</em>}</li>
 * </ul>
 *
 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionExpression()
 * @model annotation="http://www.eclipse.org/emf/2002/Ecore constraints='nameNotBlank expressionNotBlank'"
 *        annotation="http://www.eclipse.org/fennec/m2x/ocl/1.0 nameNotBlank='name &lt;&gt; null and name.matches(\'^.*[^ ].*$\')' expressionNotBlank='expression &lt;&gt; null and expression.matches(\'^.*[^ ].*$\')'"
 * @generated
 */
@ProviderType
public interface ConditionExpression extends EObject {
	/**
	 * Returns the value of the '<em><b>Name</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * What the expression checks, in words: a state shows it when the expression does not hold. Unique within one condition.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Name</em>' attribute.
	 * @see #setName(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionExpression_Name()
	 * @model required="true"
	 * @generated
	 */
	String getName();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionExpression#getName <em>Name</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Name</em>' attribute.
	 * @see #getName()
	 * @generated
	 */
	void setName(String value);

	/**
	 * Returns the value of the '<em><b>Expression</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * The OCL text. self is the root of the registry model.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Expression</em>' attribute.
	 * @see #setExpression(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionExpression_Expression()
	 * @model required="true"
	 * @generated
	 */
	String getExpression();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionExpression#getExpression <em>Expression</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Expression</em>' attribute.
	 * @see #getExpression()
	 * @generated
	 */
	void setExpression(String value);

} // ConditionExpression
