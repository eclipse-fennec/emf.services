/**
 */
package org.eclipse.fennec.conditions.util;

import java.util.Map;

import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.common.util.DiagnosticChain;
import org.eclipse.emf.common.util.ResourceLocator;

import org.eclipse.emf.ecore.EPackage;

import org.eclipse.emf.ecore.util.EObjectValidator;

import org.eclipse.fennec.conditions.*;

/**
 * <!-- begin-user-doc -->
 * The <b>Validator</b> for the model.
 * <!-- end-user-doc -->
 * @see org.eclipse.fennec.conditions.ConditionsPackage
 * @generated
 */
public class ConditionsValidator extends EObjectValidator {
	/**
	 * The cached model package
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public static final ConditionsValidator INSTANCE = new ConditionsValidator();

	/**
	 * A constant for the {@link org.eclipse.emf.common.util.Diagnostic#getSource() source} of diagnostic {@link org.eclipse.emf.common.util.Diagnostic#getCode() codes} from this package.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.emf.common.util.Diagnostic#getSource()
	 * @see org.eclipse.emf.common.util.Diagnostic#getCode()
	 * @generated
	 */
	public static final String DIAGNOSTIC_SOURCE = "org.eclipse.fennec.conditions";

	/**
	 * A constant with a fixed name that can be used as the base value for additional hand written constants.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private static final int GENERATED_DIAGNOSTIC_CODE_COUNT = 0;

	/**
	 * A constant with a fixed name that can be used as the base value for additional hand written constants in a derived class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected static final int DIAGNOSTIC_CODE_COUNT = GENERATED_DIAGNOSTIC_CODE_COUNT;

	/**
	 * Creates an instance of the switch.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public ConditionsValidator() {
		super();
	}

	/**
	 * Returns the package of this validator switch.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	protected EPackage getEPackage() {
	  return ConditionsPackage.eINSTANCE;
	}

	/**
	 * Calls <code>validateXXX</code> for the corresponding classifier of the model.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	protected boolean validate(int classifierID, Object value, DiagnosticChain diagnostics, Map<Object, Object> context) {
		switch (classifierID) {
			case ConditionsPackage.CONDITION_DEFINITION:
				return validateConditionDefinition((ConditionDefinition)value, diagnostics, context);
			case ConditionsPackage.CONDITION_PROPERTY:
				return validateConditionProperty((ConditionProperty)value, diagnostics, context);
			case ConditionsPackage.SERVICE_MATCH:
				return validateServiceMatch((ServiceMatch)value, diagnostics, context);
			case ConditionsPackage.CONDITION_EXPRESSION:
				return validateConditionExpression((ConditionExpression)value, diagnostics, context);
			case ConditionsPackage.CONDITION_STATE:
				return validateConditionState((ConditionState)value, diagnostics, context);
			case ConditionsPackage.MATCH_STATE:
				return validateMatchState((MatchState)value, diagnostics, context);
			case ConditionsPackage.EXPRESSION_STATE:
				return validateExpressionState((ExpressionState)value, diagnostics, context);
			default:
				return true;
		}
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateConditionDefinition(ConditionDefinition conditionDefinition, DiagnosticChain diagnostics, Map<Object, Object> context) {
		if (!validate_NoCircularContainment(conditionDefinition, diagnostics, context)) return false;
		boolean result = validate_EveryMultiplicityConforms(conditionDefinition, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryDataValueConforms(conditionDefinition, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryReferenceIsContained(conditionDefinition, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryBidirectionalReferenceIsPaired(conditionDefinition, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryProxyResolves(conditionDefinition, diagnostics, context);
		if (result || diagnostics != null) result &= validate_UniqueID(conditionDefinition, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryKeyUnique(conditionDefinition, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryMapEntryUnique(conditionDefinition, diagnostics, context);
		if (result || diagnostics != null) result &= validateConditionDefinition_idNotBlank(conditionDefinition, diagnostics, context);
		if (result || diagnostics != null) result &= validateConditionDefinition_propertyNamesUnique(conditionDefinition, diagnostics, context);
		if (result || diagnostics != null) result &= validateConditionDefinition_expressionNamesUnique(conditionDefinition, diagnostics, context);
		if (result || diagnostics != null) result &= validateConditionDefinition_holdNotNegative(conditionDefinition, diagnostics, context);
		return result;
	}

	/**
	 * The cached validation expression for the idNotBlank constraint of '<em>Condition Definition</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected static final String CONDITION_DEFINITION__ID_NOT_BLANK__EEXPRESSION = "id <> null and id.matches('^.*[^ ].*$')";

	/**
	 * Validates the idNotBlank constraint of '<em>Condition Definition</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateConditionDefinition_idNotBlank(ConditionDefinition conditionDefinition, DiagnosticChain diagnostics, Map<Object, Object> context) {
		return
			validate
				(ConditionsPackage.Literals.CONDITION_DEFINITION,
				 conditionDefinition,
				 diagnostics,
				 context,
				 "http://www.eclipse.org/fennec/m2x/ocl/1.0",
				 "idNotBlank",
				 CONDITION_DEFINITION__ID_NOT_BLANK__EEXPRESSION,
				 Diagnostic.ERROR,
				 DIAGNOSTIC_SOURCE,
				 0);
	}

	/**
	 * The cached validation expression for the propertyNamesUnique constraint of '<em>Condition Definition</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected static final String CONDITION_DEFINITION__PROPERTY_NAMES_UNIQUE__EEXPRESSION = "properties->isUnique(p | p.name)";

	/**
	 * Validates the propertyNamesUnique constraint of '<em>Condition Definition</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateConditionDefinition_propertyNamesUnique(ConditionDefinition conditionDefinition, DiagnosticChain diagnostics, Map<Object, Object> context) {
		return
			validate
				(ConditionsPackage.Literals.CONDITION_DEFINITION,
				 conditionDefinition,
				 diagnostics,
				 context,
				 "http://www.eclipse.org/fennec/m2x/ocl/1.0",
				 "propertyNamesUnique",
				 CONDITION_DEFINITION__PROPERTY_NAMES_UNIQUE__EEXPRESSION,
				 Diagnostic.ERROR,
				 DIAGNOSTIC_SOURCE,
				 0);
	}

	/**
	 * The cached validation expression for the expressionNamesUnique constraint of '<em>Condition Definition</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected static final String CONDITION_DEFINITION__EXPRESSION_NAMES_UNIQUE__EEXPRESSION = "expressions->isUnique(e | e.name)";

	/**
	 * Validates the expressionNamesUnique constraint of '<em>Condition Definition</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateConditionDefinition_expressionNamesUnique(ConditionDefinition conditionDefinition, DiagnosticChain diagnostics, Map<Object, Object> context) {
		return
			validate
				(ConditionsPackage.Literals.CONDITION_DEFINITION,
				 conditionDefinition,
				 diagnostics,
				 context,
				 "http://www.eclipse.org/fennec/m2x/ocl/1.0",
				 "expressionNamesUnique",
				 CONDITION_DEFINITION__EXPRESSION_NAMES_UNIQUE__EEXPRESSION,
				 Diagnostic.ERROR,
				 DIAGNOSTIC_SOURCE,
				 0);
	}

	/**
	 * The cached validation expression for the holdNotNegative constraint of '<em>Condition Definition</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected static final String CONDITION_DEFINITION__HOLD_NOT_NEGATIVE__EEXPRESSION = "holdSeconds >= 0";

	/**
	 * Validates the holdNotNegative constraint of '<em>Condition Definition</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateConditionDefinition_holdNotNegative(ConditionDefinition conditionDefinition, DiagnosticChain diagnostics, Map<Object, Object> context) {
		return
			validate
				(ConditionsPackage.Literals.CONDITION_DEFINITION,
				 conditionDefinition,
				 diagnostics,
				 context,
				 "http://www.eclipse.org/fennec/m2x/ocl/1.0",
				 "holdNotNegative",
				 CONDITION_DEFINITION__HOLD_NOT_NEGATIVE__EEXPRESSION,
				 Diagnostic.ERROR,
				 DIAGNOSTIC_SOURCE,
				 0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateConditionProperty(ConditionProperty conditionProperty, DiagnosticChain diagnostics, Map<Object, Object> context) {
		return validate_EveryDefaultConstraint(conditionProperty, diagnostics, context);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateServiceMatch(ServiceMatch serviceMatch, DiagnosticChain diagnostics, Map<Object, Object> context) {
		if (!validate_NoCircularContainment(serviceMatch, diagnostics, context)) return false;
		boolean result = validate_EveryMultiplicityConforms(serviceMatch, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryDataValueConforms(serviceMatch, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryReferenceIsContained(serviceMatch, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryBidirectionalReferenceIsPaired(serviceMatch, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryProxyResolves(serviceMatch, diagnostics, context);
		if (result || diagnostics != null) result &= validate_UniqueID(serviceMatch, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryKeyUnique(serviceMatch, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryMapEntryUnique(serviceMatch, diagnostics, context);
		if (result || diagnostics != null) result &= validateServiceMatch_contractNotBlank(serviceMatch, diagnostics, context);
		if (result || diagnostics != null) result &= validateServiceMatch_minimumPositive(serviceMatch, diagnostics, context);
		return result;
	}

	/**
	 * The cached validation expression for the contractNotBlank constraint of '<em>Service Match</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected static final String SERVICE_MATCH__CONTRACT_NOT_BLANK__EEXPRESSION = "contract <> null and contract.matches('^.*[^ ].*$')";

	/**
	 * Validates the contractNotBlank constraint of '<em>Service Match</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateServiceMatch_contractNotBlank(ServiceMatch serviceMatch, DiagnosticChain diagnostics, Map<Object, Object> context) {
		return
			validate
				(ConditionsPackage.Literals.SERVICE_MATCH,
				 serviceMatch,
				 diagnostics,
				 context,
				 "http://www.eclipse.org/fennec/m2x/ocl/1.0",
				 "contractNotBlank",
				 SERVICE_MATCH__CONTRACT_NOT_BLANK__EEXPRESSION,
				 Diagnostic.ERROR,
				 DIAGNOSTIC_SOURCE,
				 0);
	}

	/**
	 * The cached validation expression for the minimumPositive constraint of '<em>Service Match</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected static final String SERVICE_MATCH__MINIMUM_POSITIVE__EEXPRESSION = "minimum >= 1";

	/**
	 * Validates the minimumPositive constraint of '<em>Service Match</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateServiceMatch_minimumPositive(ServiceMatch serviceMatch, DiagnosticChain diagnostics, Map<Object, Object> context) {
		return
			validate
				(ConditionsPackage.Literals.SERVICE_MATCH,
				 serviceMatch,
				 diagnostics,
				 context,
				 "http://www.eclipse.org/fennec/m2x/ocl/1.0",
				 "minimumPositive",
				 SERVICE_MATCH__MINIMUM_POSITIVE__EEXPRESSION,
				 Diagnostic.ERROR,
				 DIAGNOSTIC_SOURCE,
				 0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateConditionExpression(ConditionExpression conditionExpression, DiagnosticChain diagnostics, Map<Object, Object> context) {
		if (!validate_NoCircularContainment(conditionExpression, diagnostics, context)) return false;
		boolean result = validate_EveryMultiplicityConforms(conditionExpression, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryDataValueConforms(conditionExpression, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryReferenceIsContained(conditionExpression, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryBidirectionalReferenceIsPaired(conditionExpression, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryProxyResolves(conditionExpression, diagnostics, context);
		if (result || diagnostics != null) result &= validate_UniqueID(conditionExpression, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryKeyUnique(conditionExpression, diagnostics, context);
		if (result || diagnostics != null) result &= validate_EveryMapEntryUnique(conditionExpression, diagnostics, context);
		if (result || diagnostics != null) result &= validateConditionExpression_nameNotBlank(conditionExpression, diagnostics, context);
		if (result || diagnostics != null) result &= validateConditionExpression_expressionNotBlank(conditionExpression, diagnostics, context);
		return result;
	}

	/**
	 * The cached validation expression for the nameNotBlank constraint of '<em>Condition Expression</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected static final String CONDITION_EXPRESSION__NAME_NOT_BLANK__EEXPRESSION = "name <> null and name.matches('^.*[^ ].*$')";

	/**
	 * Validates the nameNotBlank constraint of '<em>Condition Expression</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateConditionExpression_nameNotBlank(ConditionExpression conditionExpression, DiagnosticChain diagnostics, Map<Object, Object> context) {
		return
			validate
				(ConditionsPackage.Literals.CONDITION_EXPRESSION,
				 conditionExpression,
				 diagnostics,
				 context,
				 "http://www.eclipse.org/fennec/m2x/ocl/1.0",
				 "nameNotBlank",
				 CONDITION_EXPRESSION__NAME_NOT_BLANK__EEXPRESSION,
				 Diagnostic.ERROR,
				 DIAGNOSTIC_SOURCE,
				 0);
	}

	/**
	 * The cached validation expression for the expressionNotBlank constraint of '<em>Condition Expression</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected static final String CONDITION_EXPRESSION__EXPRESSION_NOT_BLANK__EEXPRESSION = "expression <> null and expression.matches('^.*[^ ].*$')";

	/**
	 * Validates the expressionNotBlank constraint of '<em>Condition Expression</em>'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateConditionExpression_expressionNotBlank(ConditionExpression conditionExpression, DiagnosticChain diagnostics, Map<Object, Object> context) {
		return
			validate
				(ConditionsPackage.Literals.CONDITION_EXPRESSION,
				 conditionExpression,
				 diagnostics,
				 context,
				 "http://www.eclipse.org/fennec/m2x/ocl/1.0",
				 "expressionNotBlank",
				 CONDITION_EXPRESSION__EXPRESSION_NOT_BLANK__EEXPRESSION,
				 Diagnostic.ERROR,
				 DIAGNOSTIC_SOURCE,
				 0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateConditionState(ConditionState conditionState, DiagnosticChain diagnostics, Map<Object, Object> context) {
		return validate_EveryDefaultConstraint(conditionState, diagnostics, context);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateMatchState(MatchState matchState, DiagnosticChain diagnostics, Map<Object, Object> context) {
		return validate_EveryDefaultConstraint(matchState, diagnostics, context);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public boolean validateExpressionState(ExpressionState expressionState, DiagnosticChain diagnostics, Map<Object, Object> context) {
		return validate_EveryDefaultConstraint(expressionState, diagnostics, context);
	}

	/**
	 * Returns the resource locator that will be used to fetch messages for this validator's diagnostics.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ResourceLocator getResourceLocator() {
		// TODO
		// Specialize this to return a resource locator for messages specific to this validator.
		// Ensure that you remove @generated or mark it @generated NOT
		return super.getResourceLocator();
	}

} //ConditionsValidator
