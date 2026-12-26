/*
 */
package org.eclipse.fennec.conditions;

import org.eclipse.emf.ecore.EObject;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * A representation of the model object '<em><b>Condition Report</b></em>'.
 * <!-- end-user-doc -->
 *
 * <!-- begin-model-doc -->
 * Says whether something conditions expect is fulfilled. It lapses unless it is repeated, so a reporter that crashed leaves nothing behind, and does not survive a restart of the service. Who reports is taken from the credential of the call and therefore not in here.
 * <!-- end-model-doc -->
 *
 * <p>
 * The following features are supported:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionReport#getName <em>Name</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionReport#isFulfilled <em>Fulfilled</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionReport#getReason <em>Reason</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionReport#getValidSeconds <em>Valid Seconds</em>}</li>
 * </ul>
 *
 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionReport()
 * @model annotation="http://www.eclipse.org/emf/2002/Ecore constraints='nameNotBlank validSecondsInRange'"
 *        annotation="http://www.eclipse.org/fennec/m2x/ocl/1.0 nameNotBlank='name &lt;&gt; null and name.matches(\'^.*[^ ].*$\')' validSecondsInRange='validSeconds &gt;= 1 and validSeconds &lt;= 3600'"
 * @generated
 */
@ProviderType
public interface ConditionReport extends EObject {
	/**
	 * Returns the value of the '<em><b>Name</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * What is reported, as in ExpectedReport.name.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Name</em>' attribute.
	 * @see #setName(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionReport_Name()
	 * @model required="true"
	 * @generated
	 */
	String getName();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionReport#getName <em>Name</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Name</em>' attribute.
	 * @see #getName()
	 * @generated
	 */
	void setName(String value);

	/**
	 * Returns the value of the '<em><b>Fulfilled</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Whether it is fulfilled right now.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Fulfilled</em>' attribute.
	 * @see #setFulfilled(boolean)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionReport_Fulfilled()
	 * @model
	 * @generated
	 */
	boolean isFulfilled();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionReport#isFulfilled <em>Fulfilled</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Fulfilled</em>' attribute.
	 * @see #isFulfilled()
	 * @generated
	 */
	void setFulfilled(boolean value);

	/**
	 * Returns the value of the '<em><b>Reason</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Why, in words, for whoever looks at a state.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Reason</em>' attribute.
	 * @see #setReason(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionReport_Reason()
	 * @model
	 * @generated
	 */
	String getReason();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionReport#getReason <em>Reason</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Reason</em>' attribute.
	 * @see #getReason()
	 * @generated
	 */
	void setReason(String value);

	/**
	 * Returns the value of the '<em><b>Valid Seconds</b></em>' attribute.
	 * The default value is <code>"60"</code>.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * How long the report counts, at most an hour. Repeat it about three times as often.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Valid Seconds</em>' attribute.
	 * @see #setValidSeconds(int)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionReport_ValidSeconds()
	 * @model default="60"
	 * @generated
	 */
	int getValidSeconds();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionReport#getValidSeconds <em>Valid Seconds</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Valid Seconds</em>' attribute.
	 * @see #getValidSeconds()
	 * @generated
	 */
	void setValidSeconds(int value);

} // ConditionReport
