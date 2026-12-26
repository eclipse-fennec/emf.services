/*
 */
package org.eclipse.fennec.conditions;

import java.util.Date;

import org.eclipse.emf.common.util.EList;

import org.eclipse.emf.ecore.EObject;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * A representation of the model object '<em><b>Condition State</b></em>'.
 * <!-- end-user-doc -->
 *
 * <!-- begin-model-doc -->
 * What a condition looks like right now: the answer to 'why does this not start?'.
 * <!-- end-model-doc -->
 *
 * <p>
 * The following features are supported:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#getConditionId <em>Condition Id</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#isSatisfied <em>Satisfied</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#getSince <em>Since</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#getMatchAll <em>Match All</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#getMatchNone <em>Match None</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#getExpressions <em>Expressions</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#getRevision <em>Revision</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#isRemoved <em>Removed</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#getFingerprint <em>Fingerprint</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#getReports <em>Reports</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#isKnown <em>Known</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#getConditions <em>Conditions</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#isGiven <em>Given</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionState#getProblem <em>Problem</em>}</li>
 * </ul>
 *
 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState()
 * @model
 * @generated
 */
@ProviderType
public interface ConditionState extends EObject {
	/**
	 * Returns the value of the '<em><b>Condition Id</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * The ConditionDefinition.id this is the state of.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Condition Id</em>' attribute.
	 * @see #setConditionId(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_ConditionId()
	 * @model required="true"
	 * @generated
	 */
	String getConditionId();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionState#getConditionId <em>Condition Id</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Condition Id</em>' attribute.
	 * @see #getConditionId()
	 * @generated
	 */
	void setConditionId(String value);

	/**
	 * Returns the value of the '<em><b>Satisfied</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * What whoever waits has been told. During holdSeconds this is still true although an entry is no longer fulfilled.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Satisfied</em>' attribute.
	 * @see #setSatisfied(boolean)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_Satisfied()
	 * @model required="true"
	 * @generated
	 */
	boolean isSatisfied();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionState#isSatisfied <em>Satisfied</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Satisfied</em>' attribute.
	 * @see #isSatisfied()
	 * @generated
	 */
	void setSatisfied(boolean value);

	/**
	 * Returns the value of the '<em><b>Since</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * When 'satisfied' last changed; before the first change, when tracking began.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Since</em>' attribute.
	 * @see #setSince(Date)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_Since()
	 * @model
	 * @generated
	 */
	Date getSince();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionState#getSince <em>Since</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Since</em>' attribute.
	 * @see #getSince()
	 * @generated
	 */
	void setSince(Date value);

	/**
	 * Returns the value of the '<em><b>Match All</b></em>' containment reference list.
	 * The list contents are of type {@link org.eclipse.fennec.conditions.MatchState}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * One per entry of ConditionDefinition.matchAll, in the same order.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Match All</em>' containment reference list.
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_MatchAll()
	 * @model containment="true"
	 * @generated
	 */
	EList<MatchState> getMatchAll();

	/**
	 * Returns the value of the '<em><b>Match None</b></em>' containment reference list.
	 * The list contents are of type {@link org.eclipse.fennec.conditions.MatchState}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * One per entry of ConditionDefinition.matchNone, in the same order.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Match None</em>' containment reference list.
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_MatchNone()
	 * @model containment="true"
	 * @generated
	 */
	EList<MatchState> getMatchNone();

	/**
	 * Returns the value of the '<em><b>Expressions</b></em>' containment reference list.
	 * The list contents are of type {@link org.eclipse.fennec.conditions.ExpressionState}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * One per entry of ConditionDefinition.expressions, in the same order.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Expressions</em>' containment reference list.
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_Expressions()
	 * @model containment="true"
	 * @generated
	 */
	EList<ExpressionState> getExpressions();

	/**
	 * Returns the value of the '<em><b>Revision</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Grows with every change of any condition. Of two states of one condition the one with the larger revision is the newer; the distance says nothing. Starts over when the service restarts, which ends every stream of changes: a client that lost the stream forgets the revision it knew.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Revision</em>' attribute.
	 * @see #setRevision(long)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_Revision()
	 * @model required="true"
	 * @generated
	 */
	long getRevision();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionState#getRevision <em>Revision</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Revision</em>' attribute.
	 * @see #getRevision()
	 * @generated
	 */
	void setRevision(long value);

	/**
	 * Returns the value of the '<em><b>Removed</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Set on the last state that is sent for a condition: it is no longer registered, and nothing is known about it from here on.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Removed</em>' attribute.
	 * @see #setRemoved(boolean)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_Removed()
	 * @model
	 * @generated
	 */
	boolean isRemoved();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionState#isRemoved <em>Removed</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Removed</em>' attribute.
	 * @see #isRemoved()
	 * @generated
	 */
	void setRemoved(boolean value);

	/**
	 * Returns the value of the '<em><b>Fingerprint</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Which definition this is the state of, as cd1:<sha256>: the same after a restart as long as the definition is. Covers holdSeconds, properties, matchAll, matchNone, expressions, reports with their reporters and the ids in conditions, in any order; neither the id nor the description.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Fingerprint</em>' attribute.
	 * @see #setFingerprint(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_Fingerprint()
	 * @model
	 * @generated
	 */
	String getFingerprint();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionState#getFingerprint <em>Fingerprint</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Fingerprint</em>' attribute.
	 * @see #getFingerprint()
	 * @generated
	 */
	void setFingerprint(String value);

	/**
	 * Returns the value of the '<em><b>Reports</b></em>' containment reference list.
	 * The list contents are of type {@link org.eclipse.fennec.conditions.ReportState}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * One per entry of ConditionDefinition.reports, in the same order.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Reports</em>' containment reference list.
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_Reports()
	 * @model containment="true"
	 * @generated
	 */
	EList<ReportState> getReports();

	/**
	 * Returns the value of the '<em><b>Known</b></em>' attribute.
	 * The default value is <code>"true"</code>.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * False while it cannot be said whether the condition holds: the service has just started, and all that is missing had no time to come yet: a report that is repeated every now and then, the service being ready, or a condition that is not known itself. 'satisfied' is false then and means nothing: what runs should keep running, and nothing new should start.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Known</em>' attribute.
	 * @see #setKnown(boolean)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_Known()
	 * @model default="true"
	 * @generated
	 */
	boolean isKnown();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionState#isKnown <em>Known</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Known</em>' attribute.
	 * @see #isKnown()
	 * @generated
	 */
	void setKnown(boolean value);

	/**
	 * Returns the value of the '<em><b>Conditions</b></em>' containment reference list.
	 * The list contents are of type {@link org.eclipse.fennec.conditions.ExpectedConditionState}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * One per entry of ConditionDefinition.conditions, in the same order.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Conditions</em>' containment reference list.
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_Conditions()
	 * @model containment="true"
	 * @generated
	 */
	EList<ExpectedConditionState> getConditions();

	/**
	 * Returns the value of the '<em><b>Given</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Whether the service was given the condition with its configuration. Such a condition is neither replaced nor removed by anybody while the service runs.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Given</em>' attribute.
	 * @see #setGiven(boolean)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_Given()
	 * @model
	 * @generated
	 */
	boolean isGiven();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionState#isGiven <em>Given</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Given</em>' attribute.
	 * @see #isGiven()
	 * @generated
	 */
	void setGiven(boolean value);

	/**
	 * Returns the value of the '<em><b>Problem</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Why the service is not ready although everything it needs is there; only on its own condition. Unset when there is nothing to say.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Problem</em>' attribute.
	 * @see #setProblem(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionState_Problem()
	 * @model
	 * @generated
	 */
	String getProblem();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionState#getProblem <em>Problem</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Problem</em>' attribute.
	 * @see #getProblem()
	 * @generated
	 */
	void setProblem(String value);

} // ConditionState
