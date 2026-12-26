/*
 */
package org.eclipse.fennec.conditions;

import org.eclipse.emf.ecore.EObject;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * A representation of the model object '<em><b>Reporter</b></em>'.
 * <!-- end-user-doc -->
 *
 * <!-- begin-model-doc -->
 * Who may report, as the broker verified them from their credential. Always the pair: the same subject from another issuer is somebody else.
 * <!-- end-model-doc -->
 *
 * <p>
 * The following features are supported:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.Reporter#getSubject <em>Subject</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.Reporter#getIssuer <em>Issuer</em>}</li>
 * </ul>
 *
 * @see org.eclipse.fennec.conditions.ConditionsPackage#getReporter()
 * @model annotation="http://www.eclipse.org/emf/2002/Ecore constraints='subjectNotBlank issuerNotBlank'"
 *        annotation="http://www.eclipse.org/fennec/m2x/ocl/1.0 subjectNotBlank='subject &lt;&gt; null and subject.matches(\'^.*[^ ].*$\')' issuerNotBlank='issuer &lt;&gt; null and issuer.matches(\'^.*[^ ].*$\')'"
 * @generated
 */
@ProviderType
public interface Reporter extends EObject {
	/**
	 * Returns the value of the '<em><b>Subject</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * The subject of the token, or the common name of the client certificate.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Subject</em>' attribute.
	 * @see #setSubject(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getReporter_Subject()
	 * @model required="true"
	 * @generated
	 */
	String getSubject();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.Reporter#getSubject <em>Subject</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Subject</em>' attribute.
	 * @see #getSubject()
	 * @generated
	 */
	void setSubject(String value);

	/**
	 * Returns the value of the '<em><b>Issuer</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * The issuer (iss) of the token, or the distinguished name of the authority that signed the client certificate.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Issuer</em>' attribute.
	 * @see #setIssuer(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getReporter_Issuer()
	 * @model required="true"
	 * @generated
	 */
	String getIssuer();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.Reporter#getIssuer <em>Issuer</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Issuer</em>' attribute.
	 * @see #getIssuer()
	 * @generated
	 */
	void setIssuer(String value);

} // Reporter
