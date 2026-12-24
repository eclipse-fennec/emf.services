/*
 */
package org.eclipse.fennec.conditions;

import org.eclipse.emf.ecore.EObject;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * A representation of the model object '<em><b>Match State</b></em>'.
 * <!-- end-user-doc -->
 *
 * <!-- begin-model-doc -->
 * One entry of a condition with what was found for it.
 * <!-- end-model-doc -->
 *
 * <p>
 * The following features are supported:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.MatchState#getContract <em>Contract</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.MatchState#getFilter <em>Filter</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.MatchState#getMinimum <em>Minimum</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.MatchState#getFound <em>Found</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.MatchState#isFulfilled <em>Fulfilled</em>}</li>
 * </ul>
 *
 * @see org.eclipse.fennec.conditions.ConditionsPackage#getMatchState()
 * @model
 * @generated
 */
@ProviderType
public interface MatchState extends EObject {
	/**
	 * Returns the value of the '<em><b>Contract</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * As in the entry.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Contract</em>' attribute.
	 * @see #setContract(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getMatchState_Contract()
	 * @model required="true"
	 * @generated
	 */
	String getContract();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.MatchState#getContract <em>Contract</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Contract</em>' attribute.
	 * @see #getContract()
	 * @generated
	 */
	void setContract(String value);

	/**
	 * Returns the value of the '<em><b>Filter</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * As in the entry.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Filter</em>' attribute.
	 * @see #setFilter(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getMatchState_Filter()
	 * @model
	 * @generated
	 */
	String getFilter();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.MatchState#getFilter <em>Filter</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Filter</em>' attribute.
	 * @see #getFilter()
	 * @generated
	 */
	void setFilter(String value);

	/**
	 * Returns the value of the '<em><b>Minimum</b></em>' attribute.
	 * The default value is <code>"1"</code>.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * As in the entry.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Minimum</em>' attribute.
	 * @see #setMinimum(int)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getMatchState_Minimum()
	 * @model default="1"
	 * @generated
	 */
	int getMinimum();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.MatchState#getMinimum <em>Minimum</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Minimum</em>' attribute.
	 * @see #getMinimum()
	 * @generated
	 */
	void setMinimum(int value);

	/**
	 * Returns the value of the '<em><b>Found</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * How many implementations match right now.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Found</em>' attribute.
	 * @see #setFound(int)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getMatchState_Found()
	 * @model
	 * @generated
	 */
	int getFound();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.MatchState#getFound <em>Found</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Found</em>' attribute.
	 * @see #getFound()
	 * @generated
	 */
	void setFound(int value);

	/**
	 * Returns the value of the '<em><b>Fulfilled</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Whether the entry is as the condition needs it: found >= minimum in matchAll, found < minimum in matchNone.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Fulfilled</em>' attribute.
	 * @see #setFulfilled(boolean)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getMatchState_Fulfilled()
	 * @model
	 * @generated
	 */
	boolean isFulfilled();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.MatchState#isFulfilled <em>Fulfilled</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Fulfilled</em>' attribute.
	 * @see #isFulfilled()
	 * @generated
	 */
	void setFulfilled(boolean value);

} // MatchState
