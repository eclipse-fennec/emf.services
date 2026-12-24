/*
 */
package org.eclipse.fennec.conditions;

import org.eclipse.emf.ecore.EObject;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * A representation of the model object '<em><b>Service Match</b></em>'.
 * <!-- end-user-doc -->
 *
 * <!-- begin-model-doc -->
 * One entry of a condition: matches while at least 'minimum' implementations of the contract fulfil the filter. A filter always judges one implementation; 'A and B' is two entries.
 * <!-- end-model-doc -->
 *
 * <p>
 * The following features are supported:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.ServiceMatch#getContract <em>Contract</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ServiceMatch#getFilter <em>Filter</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ServiceMatch#getMinimum <em>Minimum</em>}</li>
 * </ul>
 *
 * @see org.eclipse.fennec.conditions.ConditionsPackage#getServiceMatch()
 * @model annotation="http://www.eclipse.org/emf/2002/Ecore constraints='contractNotBlank minimumPositive'"
 *        annotation="http://www.eclipse.org/fennec/m2x/ocl/1.0 contractNotBlank='contract &lt;&gt; null and contract.matches(\'^.*[^ ].*$\')' minimumPositive='minimum &gt;= 1'"
 * @generated
 */
@ProviderType
public interface ServiceMatch extends EObject {
	/**
	 * Returns the value of the '<em><b>Contract</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Name of the contract, as in ServiceInterface.name of the services model.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Contract</em>' attribute.
	 * @see #setContract(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getServiceMatch_Contract()
	 * @model required="true"
	 * @generated
	 */
	String getContract();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ServiceMatch#getContract <em>Contract</em>}' attribute.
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
	 * An LDAP filter (RFC 4515, as in OSGi) over the implementation's properties, e.g. '(region=eu)'. Unset = every implementation of the contract.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Filter</em>' attribute.
	 * @see #setFilter(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getServiceMatch_Filter()
	 * @model
	 * @generated
	 */
	String getFilter();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ServiceMatch#getFilter <em>Filter</em>}' attribute.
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
	 * How many implementations are needed for a match.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Minimum</em>' attribute.
	 * @see #setMinimum(int)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getServiceMatch_Minimum()
	 * @model default="1"
	 * @generated
	 */
	int getMinimum();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ServiceMatch#getMinimum <em>Minimum</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Minimum</em>' attribute.
	 * @see #getMinimum()
	 * @generated
	 */
	void setMinimum(int value);

} // ServiceMatch
