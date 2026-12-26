/**
 */
package org.eclipse.fennec.conditions.util;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;

import org.eclipse.emf.ecore.util.Switch;

import org.eclipse.fennec.conditions.*;

/**
 * <!-- begin-user-doc -->
 * The <b>Switch</b> for the model's inheritance hierarchy.
 * It supports the call {@link #doSwitch(EObject) doSwitch(object)}
 * to invoke the <code>caseXXX</code> method for each class of the model,
 * starting with the actual class of the object
 * and proceeding up the inheritance hierarchy
 * until a non-null result is returned,
 * which is the result of the switch.
 * <!-- end-user-doc -->
 * @see org.eclipse.fennec.conditions.ConditionsPackage
 * @generated
 */
public class ConditionsSwitch<T> extends Switch<T> {
	/**
	 * The cached model package
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected static ConditionsPackage modelPackage;

	/**
	 * Creates an instance of the switch.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public ConditionsSwitch() {
		if (modelPackage == null) {
			modelPackage = ConditionsPackage.eINSTANCE;
		}
	}

	/**
	 * Checks whether this is a switch for the given package.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @param ePackage the package in question.
	 * @return whether this is a switch for the given package.
	 * @generated
	 */
	@Override
	protected boolean isSwitchFor(EPackage ePackage) {
		return ePackage == modelPackage;
	}

	/**
	 * Calls <code>caseXXX</code> for each class of the model until one returns a non null result; it yields that result.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the first non-null result returned by a <code>caseXXX</code> call.
	 * @generated
	 */
	@Override
	protected T doSwitch(int classifierID, EObject theEObject) {
		switch (classifierID) {
			case ConditionsPackage.CONDITION_DEFINITION: {
				ConditionDefinition conditionDefinition = (ConditionDefinition)theEObject;
				T result = caseConditionDefinition(conditionDefinition);
				if (result == null) result = defaultCase(theEObject);
				return result;
			}
			case ConditionsPackage.CONDITION_PROPERTY: {
				ConditionProperty conditionProperty = (ConditionProperty)theEObject;
				T result = caseConditionProperty(conditionProperty);
				if (result == null) result = defaultCase(theEObject);
				return result;
			}
			case ConditionsPackage.SERVICE_MATCH: {
				ServiceMatch serviceMatch = (ServiceMatch)theEObject;
				T result = caseServiceMatch(serviceMatch);
				if (result == null) result = defaultCase(theEObject);
				return result;
			}
			case ConditionsPackage.CONDITION_EXPRESSION: {
				ConditionExpression conditionExpression = (ConditionExpression)theEObject;
				T result = caseConditionExpression(conditionExpression);
				if (result == null) result = defaultCase(theEObject);
				return result;
			}
			case ConditionsPackage.EXPECTED_REPORT: {
				ExpectedReport expectedReport = (ExpectedReport)theEObject;
				T result = caseExpectedReport(expectedReport);
				if (result == null) result = defaultCase(theEObject);
				return result;
			}
			case ConditionsPackage.EXPECTED_CONDITION: {
				ExpectedCondition expectedCondition = (ExpectedCondition)theEObject;
				T result = caseExpectedCondition(expectedCondition);
				if (result == null) result = defaultCase(theEObject);
				return result;
			}
			case ConditionsPackage.REPORTER: {
				Reporter reporter = (Reporter)theEObject;
				T result = caseReporter(reporter);
				if (result == null) result = defaultCase(theEObject);
				return result;
			}
			case ConditionsPackage.CONDITION_REPORT: {
				ConditionReport conditionReport = (ConditionReport)theEObject;
				T result = caseConditionReport(conditionReport);
				if (result == null) result = defaultCase(theEObject);
				return result;
			}
			case ConditionsPackage.CONDITION_STATE: {
				ConditionState conditionState = (ConditionState)theEObject;
				T result = caseConditionState(conditionState);
				if (result == null) result = defaultCase(theEObject);
				return result;
			}
			case ConditionsPackage.MATCH_STATE: {
				MatchState matchState = (MatchState)theEObject;
				T result = caseMatchState(matchState);
				if (result == null) result = defaultCase(theEObject);
				return result;
			}
			case ConditionsPackage.EXPRESSION_STATE: {
				ExpressionState expressionState = (ExpressionState)theEObject;
				T result = caseExpressionState(expressionState);
				if (result == null) result = defaultCase(theEObject);
				return result;
			}
			case ConditionsPackage.REPORT_STATE: {
				ReportState reportState = (ReportState)theEObject;
				T result = caseReportState(reportState);
				if (result == null) result = defaultCase(theEObject);
				return result;
			}
			case ConditionsPackage.EXPECTED_CONDITION_STATE: {
				ExpectedConditionState expectedConditionState = (ExpectedConditionState)theEObject;
				T result = caseExpectedConditionState(expectedConditionState);
				if (result == null) result = defaultCase(theEObject);
				return result;
			}
			default: return defaultCase(theEObject);
		}
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>Condition Definition</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>Condition Definition</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject) doSwitch(EObject)
	 * @generated
	 */
	public T caseConditionDefinition(ConditionDefinition object) {
		return null;
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>Condition Property</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>Condition Property</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject) doSwitch(EObject)
	 * @generated
	 */
	public T caseConditionProperty(ConditionProperty object) {
		return null;
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>Service Match</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>Service Match</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject) doSwitch(EObject)
	 * @generated
	 */
	public T caseServiceMatch(ServiceMatch object) {
		return null;
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>Condition Expression</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>Condition Expression</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject) doSwitch(EObject)
	 * @generated
	 */
	public T caseConditionExpression(ConditionExpression object) {
		return null;
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>Expected Report</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>Expected Report</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject) doSwitch(EObject)
	 * @generated
	 */
	public T caseExpectedReport(ExpectedReport object) {
		return null;
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>Expected Condition</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>Expected Condition</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject) doSwitch(EObject)
	 * @generated
	 */
	public T caseExpectedCondition(ExpectedCondition object) {
		return null;
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>Reporter</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>Reporter</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject) doSwitch(EObject)
	 * @generated
	 */
	public T caseReporter(Reporter object) {
		return null;
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>Condition Report</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>Condition Report</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject) doSwitch(EObject)
	 * @generated
	 */
	public T caseConditionReport(ConditionReport object) {
		return null;
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>Condition State</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>Condition State</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject) doSwitch(EObject)
	 * @generated
	 */
	public T caseConditionState(ConditionState object) {
		return null;
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>Match State</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>Match State</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject) doSwitch(EObject)
	 * @generated
	 */
	public T caseMatchState(MatchState object) {
		return null;
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>Expression State</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>Expression State</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject) doSwitch(EObject)
	 * @generated
	 */
	public T caseExpressionState(ExpressionState object) {
		return null;
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>Report State</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>Report State</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject) doSwitch(EObject)
	 * @generated
	 */
	public T caseReportState(ReportState object) {
		return null;
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>Expected Condition State</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>Expected Condition State</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject) doSwitch(EObject)
	 * @generated
	 */
	public T caseExpectedConditionState(ExpectedConditionState object) {
		return null;
	}

	/**
	 * Returns the result of interpreting the object as an instance of '<em>EObject</em>'.
	 * <!-- begin-user-doc -->
	 * This implementation returns null;
	 * returning a non-null result will terminate the switch, but this is the last case anyway.
	 * <!-- end-user-doc -->
	 * @param object the target of the switch.
	 * @return the result of interpreting the object as an instance of '<em>EObject</em>'.
	 * @see #doSwitch(org.eclipse.emf.ecore.EObject)
	 * @generated
	 */
	@Override
	public T defaultCase(EObject object) {
		return null;
	}

} //ConditionsSwitch
