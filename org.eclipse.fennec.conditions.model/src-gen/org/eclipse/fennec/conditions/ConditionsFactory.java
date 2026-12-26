/*
 */
package org.eclipse.fennec.conditions;

import org.eclipse.emf.ecore.EFactory;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * The <b>Factory</b> for the model.
 * It provides a create method for each non-abstract class of the model.
 * <!-- end-user-doc -->
 * @see org.eclipse.fennec.conditions.ConditionsPackage
 * @generated
 */
@ProviderType
public interface ConditionsFactory extends EFactory {
	/**
	 * The singleton instance of the factory.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	ConditionsFactory eINSTANCE = org.eclipse.fennec.conditions.impl.ConditionsFactoryImpl.init();

	/**
	 * Returns a new object of class '<em>Condition Definition</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return a new object of class '<em>Condition Definition</em>'.
	 * @generated
	 */
	ConditionDefinition createConditionDefinition();

	/**
	 * Returns a new object of class '<em>Condition Property</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return a new object of class '<em>Condition Property</em>'.
	 * @generated
	 */
	ConditionProperty createConditionProperty();

	/**
	 * Returns a new object of class '<em>Service Match</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return a new object of class '<em>Service Match</em>'.
	 * @generated
	 */
	ServiceMatch createServiceMatch();

	/**
	 * Returns a new object of class '<em>Condition Expression</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return a new object of class '<em>Condition Expression</em>'.
	 * @generated
	 */
	ConditionExpression createConditionExpression();

	/**
	 * Returns a new object of class '<em>Expected Report</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return a new object of class '<em>Expected Report</em>'.
	 * @generated
	 */
	ExpectedReport createExpectedReport();

	/**
	 * Returns a new object of class '<em>Expected Condition</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return a new object of class '<em>Expected Condition</em>'.
	 * @generated
	 */
	ExpectedCondition createExpectedCondition();

	/**
	 * Returns a new object of class '<em>Reporter</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return a new object of class '<em>Reporter</em>'.
	 * @generated
	 */
	Reporter createReporter();

	/**
	 * Returns a new object of class '<em>Condition Report</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return a new object of class '<em>Condition Report</em>'.
	 * @generated
	 */
	ConditionReport createConditionReport();

	/**
	 * Returns a new object of class '<em>Condition State</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return a new object of class '<em>Condition State</em>'.
	 * @generated
	 */
	ConditionState createConditionState();

	/**
	 * Returns a new object of class '<em>Match State</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return a new object of class '<em>Match State</em>'.
	 * @generated
	 */
	MatchState createMatchState();

	/**
	 * Returns a new object of class '<em>Expression State</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return a new object of class '<em>Expression State</em>'.
	 * @generated
	 */
	ExpressionState createExpressionState();

	/**
	 * Returns a new object of class '<em>Report State</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return a new object of class '<em>Report State</em>'.
	 * @generated
	 */
	ReportState createReportState();

	/**
	 * Returns a new object of class '<em>Expected Condition State</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return a new object of class '<em>Expected Condition State</em>'.
	 * @generated
	 */
	ExpectedConditionState createExpectedConditionState();

	/**
	 * Returns the package supported by this factory.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the package supported by this factory.
	 * @generated
	 */
	ConditionsPackage getConditionsPackage();

} //ConditionsFactory
