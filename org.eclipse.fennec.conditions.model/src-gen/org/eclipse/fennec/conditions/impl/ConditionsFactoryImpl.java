/**
 */
package org.eclipse.fennec.conditions.impl;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;

import org.eclipse.emf.ecore.impl.EFactoryImpl;

import org.eclipse.emf.ecore.plugin.EcorePlugin;

import org.eclipse.fennec.conditions.*;

/**
 * <!-- begin-user-doc -->
 * An implementation of the model <b>Factory</b>.
 * <!-- end-user-doc -->
 * @generated
 */
public class ConditionsFactoryImpl extends EFactoryImpl implements ConditionsFactory {
	/**
	 * Creates the default factory implementation.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public static ConditionsFactory init() {
		try {
			ConditionsFactory theConditionsFactory = (ConditionsFactory)EPackage.Registry.INSTANCE.getEFactory(ConditionsPackage.eNS_URI);
			if (theConditionsFactory != null) {
				return theConditionsFactory;
			}
		}
		catch (Exception exception) {
			EcorePlugin.INSTANCE.log(exception);
		}
		return new ConditionsFactoryImpl();
	}

	/**
	 * Creates an instance of the factory.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public ConditionsFactoryImpl() {
		super();
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EObject create(EClass eClass) {
		switch (eClass.getClassifierID()) {
			case ConditionsPackage.CONDITION_DEFINITION: return createConditionDefinition();
			case ConditionsPackage.CONDITION_PROPERTY: return createConditionProperty();
			case ConditionsPackage.SERVICE_MATCH: return createServiceMatch();
			case ConditionsPackage.CONDITION_EXPRESSION: return createConditionExpression();
			case ConditionsPackage.EXPECTED_REPORT: return createExpectedReport();
			case ConditionsPackage.EXPECTED_CONDITION: return createExpectedCondition();
			case ConditionsPackage.REPORTER: return createReporter();
			case ConditionsPackage.CONDITION_REPORT: return createConditionReport();
			case ConditionsPackage.CONDITION_STATE: return createConditionState();
			case ConditionsPackage.MATCH_STATE: return createMatchState();
			case ConditionsPackage.EXPRESSION_STATE: return createExpressionState();
			case ConditionsPackage.REPORT_STATE: return createReportState();
			case ConditionsPackage.EXPECTED_CONDITION_STATE: return createExpectedConditionState();
			default:
				throw new IllegalArgumentException("The class '" + eClass.getName() + "' is not a valid classifier");
		}
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ConditionDefinition createConditionDefinition() {
		ConditionDefinitionImpl conditionDefinition = new ConditionDefinitionImpl();
		return conditionDefinition;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ConditionProperty createConditionProperty() {
		ConditionPropertyImpl conditionProperty = new ConditionPropertyImpl();
		return conditionProperty;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ServiceMatch createServiceMatch() {
		ServiceMatchImpl serviceMatch = new ServiceMatchImpl();
		return serviceMatch;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ConditionExpression createConditionExpression() {
		ConditionExpressionImpl conditionExpression = new ConditionExpressionImpl();
		return conditionExpression;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ExpectedReport createExpectedReport() {
		ExpectedReportImpl expectedReport = new ExpectedReportImpl();
		return expectedReport;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ExpectedCondition createExpectedCondition() {
		ExpectedConditionImpl expectedCondition = new ExpectedConditionImpl();
		return expectedCondition;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public Reporter createReporter() {
		ReporterImpl reporter = new ReporterImpl();
		return reporter;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ConditionReport createConditionReport() {
		ConditionReportImpl conditionReport = new ConditionReportImpl();
		return conditionReport;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ConditionState createConditionState() {
		ConditionStateImpl conditionState = new ConditionStateImpl();
		return conditionState;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public MatchState createMatchState() {
		MatchStateImpl matchState = new MatchStateImpl();
		return matchState;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ExpressionState createExpressionState() {
		ExpressionStateImpl expressionState = new ExpressionStateImpl();
		return expressionState;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ReportState createReportState() {
		ReportStateImpl reportState = new ReportStateImpl();
		return reportState;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ExpectedConditionState createExpectedConditionState() {
		ExpectedConditionStateImpl expectedConditionState = new ExpectedConditionStateImpl();
		return expectedConditionState;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ConditionsPackage getConditionsPackage() {
		return (ConditionsPackage)getEPackage();
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @deprecated
	 * @generated
	 */
	@Deprecated
	public static ConditionsPackage getPackage() {
		return ConditionsPackage.eINSTANCE;
	}

} //ConditionsFactoryImpl
