/*
 */
package org.eclipse.fennec.conditions;

import org.eclipse.emf.common.util.EList;

import org.eclipse.emf.ecore.EObject;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * A representation of the model object '<em><b>Condition Definition</b></em>'.
 * <!-- end-user-doc -->
 *
 * <!-- begin-model-doc -->
 * One condition. It is satisfied while every entry of matchAll matches, no entry of matchNone does, every expression holds, every report says so and every condition it expects is satisfied; with nothing listed it is always satisfied. A satisfied condition is a signal to start, not a guarantee: a call can still fail, so what it starts must be repeatable.
 * <!-- end-model-doc -->
 *
 * <p>
 * The following features are supported:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionDefinition#getId <em>Id</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionDefinition#getDescription <em>Description</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionDefinition#getProperties <em>Properties</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionDefinition#getMatchAll <em>Match All</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionDefinition#getMatchNone <em>Match None</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionDefinition#getExpressions <em>Expressions</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionDefinition#getHoldSeconds <em>Hold Seconds</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionDefinition#getReports <em>Reports</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.ConditionDefinition#getConditions <em>Conditions</em>}</li>
 * </ul>
 *
 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionDefinition()
 * @model annotation="http://www.eclipse.org/emf/2002/Ecore constraints='idNotBlank propertyNamesUnique expressionNamesUnique reportNamesUnique conditionIdsUnique holdNotNegative'"
 *        annotation="http://www.eclipse.org/fennec/m2x/ocl/1.0 idNotBlank='id &lt;&gt; null and id.matches(\'^.*[^ ].*$\')' propertyNamesUnique='properties-&gt;isUnique(p | p.name)' expressionNamesUnique='expressions-&gt;isUnique(e | e.name)' reportNamesUnique='reports-&gt;isUnique(r | r.name)' conditionIdsUnique='conditions-&gt;isUnique(c | c.id)' holdNotNegative='holdSeconds &gt;= 0'"
 * @generated
 */
@ProviderType
public interface ConditionDefinition extends EObject {
	/**
	 * Returns the value of the '<em><b>Id</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Identifies the condition to whoever waits for it. In OSGi the value of osgi.condition.id on the registered Condition service.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Id</em>' attribute.
	 * @see #setId(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionDefinition_Id()
	 * @model required="true"
	 * @generated
	 */
	String getId();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionDefinition#getId <em>Id</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Id</em>' attribute.
	 * @see #getId()
	 * @generated
	 */
	void setId(String value);

	/**
	 * Returns the value of the '<em><b>Description</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * What the condition is for, for people reading it.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Description</em>' attribute.
	 * @see #setDescription(String)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionDefinition_Description()
	 * @model
	 * @generated
	 */
	String getDescription();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionDefinition#getDescription <em>Description</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Description</em>' attribute.
	 * @see #getDescription()
	 * @generated
	 */
	void setDescription(String value);

	/**
	 * Returns the value of the '<em><b>Properties</b></em>' containment reference list.
	 * The list contents are of type {@link org.eclipse.fennec.conditions.ConditionProperty}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Extra properties the satisfied condition carries, for whoever selects conditions by filter.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Properties</em>' containment reference list.
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionDefinition_Properties()
	 * @model containment="true"
	 * @generated
	 */
	EList<ConditionProperty> getProperties();

	/**
	 * Returns the value of the '<em><b>Match All</b></em>' containment reference list.
	 * The list contents are of type {@link org.eclipse.fennec.conditions.ServiceMatch}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Every one of these must match.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Match All</em>' containment reference list.
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionDefinition_MatchAll()
	 * @model containment="true"
	 * @generated
	 */
	EList<ServiceMatch> getMatchAll();

	/**
	 * Returns the value of the '<em><b>Match None</b></em>' containment reference list.
	 * The list contents are of type {@link org.eclipse.fennec.conditions.ServiceMatch}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * None of these may match.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Match None</em>' containment reference list.
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionDefinition_MatchNone()
	 * @model containment="true"
	 * @generated
	 */
	EList<ServiceMatch> getMatchNone();

	/**
	 * Returns the value of the '<em><b>Expressions</b></em>' containment reference list.
	 * The list contents are of type {@link org.eclipse.fennec.conditions.ConditionExpression}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * What a filter cannot say, because it relates several services: every one of these must hold.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Expressions</em>' containment reference list.
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionDefinition_Expressions()
	 * @model containment="true"
	 * @generated
	 */
	EList<ConditionExpression> getExpressions();

	/**
	 * Returns the value of the '<em><b>Hold Seconds</b></em>' attribute.
	 * The default value is <code>"0"</code>.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * How long the condition stays satisfied after its entries stopped being fulfilled. If they are fulfilled again within that time, nobody is told. 0 = report at once. Becoming satisfied is never delayed.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Hold Seconds</em>' attribute.
	 * @see #setHoldSeconds(int)
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionDefinition_HoldSeconds()
	 * @model default="0"
	 * @generated
	 */
	int getHoldSeconds();

	/**
	 * Sets the value of the '{@link org.eclipse.fennec.conditions.ConditionDefinition#getHoldSeconds <em>Hold Seconds</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param value the new value of the '<em>Hold Seconds</em>' attribute.
	 * @see #getHoldSeconds()
	 * @generated
	 */
	void setHoldSeconds(int value);

	/**
	 * Returns the value of the '<em><b>Reports</b></em>' containment reference list.
	 * The list contents are of type {@link org.eclipse.fennec.conditions.ExpectedReport}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * What no service in the registry shows and somebody has to say, as 'the login works': each must be reported as fulfilled.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Reports</em>' containment reference list.
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionDefinition_Reports()
	 * @model containment="true"
	 * @generated
	 */
	EList<ExpectedReport> getReports();

	/**
	 * Returns the value of the '<em><b>Conditions</b></em>' containment reference list.
	 * The list contents are of type {@link org.eclipse.fennec.conditions.ExpectedCondition}.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * <!-- begin-model-doc -->
	 * Other conditions that must be satisfied, as whoever waits for them is told, their holdSeconds included. They may be registered later; until then this one is not satisfied. No condition may expect itself through others.
	 * <!-- end-model-doc -->
	 * @return the value of the '<em>Conditions</em>' containment reference list.
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#getConditionDefinition_Conditions()
	 * @model containment="true"
	 * @generated
	 */
	EList<ExpectedCondition> getConditions();

} // ConditionDefinition
