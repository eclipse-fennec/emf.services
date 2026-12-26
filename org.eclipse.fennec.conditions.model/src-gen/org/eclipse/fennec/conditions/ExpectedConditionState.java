/*
 */
package org.eclipse.fennec.conditions;

import org.eclipse.emf.ecore.EObject;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * A representation of the model object '<em><b>Expected Condition State</b></em>'.
 * <!-- end-user-doc -->
 *
 * <!-- begin-model-doc -->
 * One expected condition with how it stands. Why it stands so is in its own state.
 * <!-- end-model-doc -->
 *
 * <p>
 * The following features are supported:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.ExpectedConditionState#getId <em>Id</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ExpectedConditionState#isFulfilled <em>Fulfilled</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ExpectedConditionState#isRegistered <em>Registered</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ExpectedConditionState#isKnown <em>Known</em>}</li>
 * </ul>
 *
 * @see org.eclipse.fennec.conditions.ConditionsPackage#getExpectedConditionState()
 * @model
 * @generated
 */
@ProviderType
public interface ExpectedConditionState extends EObject {
	/**
	 * Returns the value of the '<em><b>Id</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * As in the entry.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Id</em>' attribute.
	 * @see #setId(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getExpectedConditionState_Id()
	 * @model required="true"
	 * @generated
	 */
	String getId();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ExpectedConditionState#getId <em>Id</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Id</em>' attribute.
	 * @see #getId()
	 * @generated
	 */
	void setId(String value);

	/**
	 * Returns the value of the '<em><b>Fulfilled</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Whether that condition is satisfied.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Fulfilled</em>' attribute.
	 * @see #setFulfilled(boolean)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getExpectedConditionState_Fulfilled()
	 * @model
	 * @generated
	 */
	boolean isFulfilled();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ExpectedConditionState#isFulfilled <em>Fulfilled</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Fulfilled</em>' attribute.
	 * @see #isFulfilled()
	 * @generated
	 */
	void setFulfilled(boolean value);

	/**
	 * Returns the value of the '<em><b>Registered</b></em>' attribute.
	 * The default value is <code>"true"</code>.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * False while there is no condition of that id, which is not the same as one that is not satisfied.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Registered</em>' attribute.
	 * @see #setRegistered(boolean)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getExpectedConditionState_Registered()
	 * @model default="true"
	 * @generated
	 */
	boolean isRegistered();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ExpectedConditionState#isRegistered <em>Registered</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Registered</em>' attribute.
	 * @see #isRegistered()
	 * @generated
	 */
	void setRegistered(boolean value);

	/**
	 * Returns the value of the '<em><b>Known</b></em>' attribute.
	 * The default value is <code>"true"</code>.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * As ConditionState.known of that condition.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Known</em>' attribute.
	 * @see #setKnown(boolean)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getExpectedConditionState_Known()
	 * @model default="true"
	 * @generated
	 */
	boolean isKnown();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ExpectedConditionState#isKnown <em>Known</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Known</em>' attribute.
	 * @see #isKnown()
	 * @generated
	 */
	void setKnown(boolean value);

} // ExpectedConditionState
