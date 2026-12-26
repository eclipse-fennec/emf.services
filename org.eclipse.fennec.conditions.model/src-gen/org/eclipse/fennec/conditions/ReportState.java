/*
 */
package org.eclipse.fennec.conditions;

import java.util.Date;

import org.eclipse.emf.ecore.EObject;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * A representation of the model object '<em><b>Report State</b></em>'.
 * <!-- end-user-doc -->
 *
 * <!-- begin-model-doc -->
 * One expected report of a condition with what was reported.
 * <!-- end-model-doc -->
 *
 * <p>
 * The following features are supported:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.ReportState#getName <em>Name</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ReportState#isFulfilled <em>Fulfilled</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ReportState#getSince <em>Since</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ReportState#getReason <em>Reason</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ReportState#getSubject <em>Subject</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ReportState#getIssuer <em>Issuer</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ReportState#getProblem <em>Problem</em>}</li>
 * </ul>
 *
 * @see org.eclipse.fennec.conditions.ConditionsPackage#getReportState()
 * @model
 * @generated
 */
@ProviderType
public interface ReportState extends EObject {
	/**
	 * Returns the value of the '<em><b>Name</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * As in the entry.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Name</em>' attribute.
	 * @see #setName(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getReportState_Name()
	 * @model required="true"
	 * @generated
	 */
	String getName();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ReportState#getName <em>Name</em>}' attribute.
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
	 * Whether a report that counts says so and none says otherwise.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Fulfilled</em>' attribute.
	 * @see #setFulfilled(boolean)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getReportState_Fulfilled()
	 * @model
	 * @generated
	 */
	boolean isFulfilled();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ReportState#isFulfilled <em>Fulfilled</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Fulfilled</em>' attribute.
	 * @see #isFulfilled()
	 * @generated
	 */
	void setFulfilled(boolean value);

	/**
	 * Returns the value of the '<em><b>Since</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Since when the report below says what it says. Unset without one.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Since</em>' attribute.
	 * @see #setSince(Date)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getReportState_Since()
	 * @model
	 * @generated
	 */
	Date getSince();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ReportState#getSince <em>Since</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Since</em>' attribute.
	 * @see #getSince()
	 * @generated
	 */
	void setSince(Date value);

	/**
	 * Returns the value of the '<em><b>Reason</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * The reason given with that report.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Reason</em>' attribute.
	 * @see #setReason(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getReportState_Reason()
	 * @model
	 * @generated
	 */
	String getReason();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ReportState#getReason <em>Reason</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Reason</em>' attribute.
	 * @see #getReason()
	 * @generated
	 */
	void setReason(String value);

	/**
	 * Returns the value of the '<em><b>Subject</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Who reported it. Unset without a report, or where callers are not verified.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Subject</em>' attribute.
	 * @see #setSubject(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getReportState_Subject()
	 * @model
	 * @generated
	 */
	String getSubject();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ReportState#getSubject <em>Subject</em>}' attribute.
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
	 * Who vouches for that subject.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Issuer</em>' attribute.
	 * @see #setIssuer(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getReportState_Issuer()
	 * @model
	 * @generated
	 */
	String getIssuer();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ReportState#getIssuer <em>Issuer</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Issuer</em>' attribute.
	 * @see #getIssuer()
	 * @generated
	 */
	void setIssuer(String value);

	/**
	 * Returns the value of the '<em><b>Problem</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Why there is no report that counts: none came, the last one lapsed, or it came from somebody the condition does not name.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Problem</em>' attribute.
	 * @see #setProblem(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getReportState_Problem()
	 * @model
	 * @generated
	 */
	String getProblem();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ReportState#getProblem <em>Problem</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Problem</em>' attribute.
	 * @see #getProblem()
	 * @generated
	 */
	void setProblem(String value);

} // ReportState
