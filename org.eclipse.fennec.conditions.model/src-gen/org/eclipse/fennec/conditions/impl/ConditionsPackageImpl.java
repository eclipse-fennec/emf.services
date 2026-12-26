/**
 */
package org.eclipse.fennec.conditions.impl;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EValidator;

import org.eclipse.emf.ecore.impl.EPackageImpl;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionExpression;
import org.eclipse.fennec.conditions.ConditionProperty;
import org.eclipse.fennec.conditions.ConditionReport;
import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.ConditionsFactory;
import org.eclipse.fennec.conditions.ConditionsPackage;
import org.eclipse.fennec.conditions.ExpectedCondition;
import org.eclipse.fennec.conditions.ExpectedConditionState;
import org.eclipse.fennec.conditions.ExpectedReport;
import org.eclipse.fennec.conditions.ExpressionState;
import org.eclipse.fennec.conditions.MatchState;
import org.eclipse.fennec.conditions.ReportState;
import org.eclipse.fennec.conditions.Reporter;
import org.eclipse.fennec.conditions.ServiceMatch;

import org.eclipse.fennec.conditions.util.ConditionsValidator;

/**
 * <!-- begin-user-doc -->
 * An implementation of the model <b>Package</b>.
 * <!-- end-user-doc -->
 * @generated
 */
public class ConditionsPackageImpl extends EPackageImpl implements ConditionsPackage {
	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass conditionDefinitionEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass conditionPropertyEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceMatchEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass conditionExpressionEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass expectedReportEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass expectedConditionEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass reporterEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass conditionReportEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass conditionStateEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass matchStateEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass expressionStateEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass reportStateEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass expectedConditionStateEClass = null;

	/**
	 * Creates an instance of the model <b>Package</b>, registered with
	 * {@link org.eclipse.emf.ecore.EPackage.Registry EPackage.Registry} by the package
	 * package URI value.
	 * <p>Note: the correct way to create the package is via the static
	 * factory method {@link #init init()}, which also performs
	 * initialization of the package, or returns the registered package,
	 * if one already exists.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.emf.ecore.EPackage.Registry
	 * @see org.eclipse.fennec.conditions.ConditionsPackage#eNS_URI
	 * @see #init()
	 * @generated
	 */
	private ConditionsPackageImpl() {
		super(eNS_URI, ConditionsFactory.eINSTANCE);
	}
	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private static boolean isInited = false;

	/**
	 * Creates, registers, and initializes the <b>Package</b> for this model, and for any others upon which it depends.
	 *
	 * <p>This method is used to initialize {@link ConditionsPackage#eINSTANCE} when that field is accessed.
	 * Clients should not invoke it directly. Instead, they should simply access that field to obtain the package.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #eNS_URI
	 * @see #createPackageContents()
	 * @see #initializePackageContents()
	 * @generated
	 */
	public static ConditionsPackage init() {
		if (isInited) return (ConditionsPackage)EPackage.Registry.INSTANCE.getEPackage(ConditionsPackage.eNS_URI);

		// Obtain or create and register package
		Object registeredConditionsPackage = EPackage.Registry.INSTANCE.get(eNS_URI);
		ConditionsPackageImpl theConditionsPackage = registeredConditionsPackage instanceof ConditionsPackageImpl ? (ConditionsPackageImpl)registeredConditionsPackage : new ConditionsPackageImpl();

		isInited = true;

		// Create package meta-data objects
		theConditionsPackage.createPackageContents();

		// Initialize created meta-data
		theConditionsPackage.initializePackageContents();

		// Register package validator
		EValidator.Registry.INSTANCE.put
			(theConditionsPackage,
			 new EValidator.Descriptor() {
				 @Override
				 public EValidator getEValidator() {
					 return ConditionsValidator.INSTANCE;
				 }
			 });

		// Mark meta-data to indicate it can't be changed
		theConditionsPackage.freeze();

		// Update the registry and return the package
		EPackage.Registry.INSTANCE.put(ConditionsPackage.eNS_URI, theConditionsPackage);
		return theConditionsPackage;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getConditionDefinition() {
		return conditionDefinitionEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionDefinition_Id() {
		return (EAttribute)conditionDefinitionEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionDefinition_Description() {
		return (EAttribute)conditionDefinitionEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConditionDefinition_Properties() {
		return (EReference)conditionDefinitionEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConditionDefinition_MatchAll() {
		return (EReference)conditionDefinitionEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConditionDefinition_MatchNone() {
		return (EReference)conditionDefinitionEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConditionDefinition_Expressions() {
		return (EReference)conditionDefinitionEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionDefinition_HoldSeconds() {
		return (EAttribute)conditionDefinitionEClass.getEStructuralFeatures().get(6);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConditionDefinition_Reports() {
		return (EReference)conditionDefinitionEClass.getEStructuralFeatures().get(7);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConditionDefinition_Conditions() {
		return (EReference)conditionDefinitionEClass.getEStructuralFeatures().get(8);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getConditionProperty() {
		return conditionPropertyEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionProperty_Name() {
		return (EAttribute)conditionPropertyEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionProperty_Value() {
		return (EAttribute)conditionPropertyEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceMatch() {
		return serviceMatchEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceMatch_Contract() {
		return (EAttribute)serviceMatchEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceMatch_Filter() {
		return (EAttribute)serviceMatchEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceMatch_Minimum() {
		return (EAttribute)serviceMatchEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getConditionExpression() {
		return conditionExpressionEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionExpression_Name() {
		return (EAttribute)conditionExpressionEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionExpression_Expression() {
		return (EAttribute)conditionExpressionEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getExpectedReport() {
		return expectedReportEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getExpectedReport_Name() {
		return (EAttribute)expectedReportEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getExpectedReport_Reporters() {
		return (EReference)expectedReportEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getExpectedCondition() {
		return expectedConditionEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getExpectedCondition_Id() {
		return (EAttribute)expectedConditionEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getReporter() {
		return reporterEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getReporter_Subject() {
		return (EAttribute)reporterEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getReporter_Issuer() {
		return (EAttribute)reporterEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getConditionReport() {
		return conditionReportEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionReport_Name() {
		return (EAttribute)conditionReportEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionReport_Fulfilled() {
		return (EAttribute)conditionReportEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionReport_Reason() {
		return (EAttribute)conditionReportEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionReport_ValidSeconds() {
		return (EAttribute)conditionReportEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getConditionState() {
		return conditionStateEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionState_ConditionId() {
		return (EAttribute)conditionStateEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionState_Satisfied() {
		return (EAttribute)conditionStateEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionState_Since() {
		return (EAttribute)conditionStateEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConditionState_MatchAll() {
		return (EReference)conditionStateEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConditionState_MatchNone() {
		return (EReference)conditionStateEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConditionState_Expressions() {
		return (EReference)conditionStateEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionState_Revision() {
		return (EAttribute)conditionStateEClass.getEStructuralFeatures().get(6);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionState_Removed() {
		return (EAttribute)conditionStateEClass.getEStructuralFeatures().get(7);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionState_Fingerprint() {
		return (EAttribute)conditionStateEClass.getEStructuralFeatures().get(8);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConditionState_Reports() {
		return (EReference)conditionStateEClass.getEStructuralFeatures().get(9);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionState_Known() {
		return (EAttribute)conditionStateEClass.getEStructuralFeatures().get(10);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConditionState_Conditions() {
		return (EReference)conditionStateEClass.getEStructuralFeatures().get(11);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionState_Given() {
		return (EAttribute)conditionStateEClass.getEStructuralFeatures().get(12);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConditionState_Problem() {
		return (EAttribute)conditionStateEClass.getEStructuralFeatures().get(13);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getMatchState() {
		return matchStateEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMatchState_Contract() {
		return (EAttribute)matchStateEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMatchState_Filter() {
		return (EAttribute)matchStateEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMatchState_Minimum() {
		return (EAttribute)matchStateEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMatchState_Found() {
		return (EAttribute)matchStateEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMatchState_Fulfilled() {
		return (EAttribute)matchStateEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getExpressionState() {
		return expressionStateEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getExpressionState_Name() {
		return (EAttribute)expressionStateEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getExpressionState_Fulfilled() {
		return (EAttribute)expressionStateEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getExpressionState_Problem() {
		return (EAttribute)expressionStateEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getReportState() {
		return reportStateEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getReportState_Name() {
		return (EAttribute)reportStateEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getReportState_Fulfilled() {
		return (EAttribute)reportStateEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getReportState_Since() {
		return (EAttribute)reportStateEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getReportState_Reason() {
		return (EAttribute)reportStateEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getReportState_Subject() {
		return (EAttribute)reportStateEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getReportState_Issuer() {
		return (EAttribute)reportStateEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getReportState_Problem() {
		return (EAttribute)reportStateEClass.getEStructuralFeatures().get(6);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getExpectedConditionState() {
		return expectedConditionStateEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getExpectedConditionState_Id() {
		return (EAttribute)expectedConditionStateEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getExpectedConditionState_Fulfilled() {
		return (EAttribute)expectedConditionStateEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getExpectedConditionState_Registered() {
		return (EAttribute)expectedConditionStateEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getExpectedConditionState_Known() {
		return (EAttribute)expectedConditionStateEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ConditionsFactory getConditionsFactory() {
		return (ConditionsFactory)getEFactoryInstance();
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private boolean isCreated = false;

	/**
	 * Creates the meta-model objects for the package.  This method is
	 * guarded to have no affect on any invocation but its first.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public void createPackageContents() {
		if (isCreated) return;
		isCreated = true;

		// Create classes and their features
		conditionDefinitionEClass = createEClass(CONDITION_DEFINITION);
		createEAttribute(conditionDefinitionEClass, CONDITION_DEFINITION__ID);
		createEAttribute(conditionDefinitionEClass, CONDITION_DEFINITION__DESCRIPTION);
		createEReference(conditionDefinitionEClass, CONDITION_DEFINITION__PROPERTIES);
		createEReference(conditionDefinitionEClass, CONDITION_DEFINITION__MATCH_ALL);
		createEReference(conditionDefinitionEClass, CONDITION_DEFINITION__MATCH_NONE);
		createEReference(conditionDefinitionEClass, CONDITION_DEFINITION__EXPRESSIONS);
		createEAttribute(conditionDefinitionEClass, CONDITION_DEFINITION__HOLD_SECONDS);
		createEReference(conditionDefinitionEClass, CONDITION_DEFINITION__REPORTS);
		createEReference(conditionDefinitionEClass, CONDITION_DEFINITION__CONDITIONS);

		conditionPropertyEClass = createEClass(CONDITION_PROPERTY);
		createEAttribute(conditionPropertyEClass, CONDITION_PROPERTY__NAME);
		createEAttribute(conditionPropertyEClass, CONDITION_PROPERTY__VALUE);

		serviceMatchEClass = createEClass(SERVICE_MATCH);
		createEAttribute(serviceMatchEClass, SERVICE_MATCH__CONTRACT);
		createEAttribute(serviceMatchEClass, SERVICE_MATCH__FILTER);
		createEAttribute(serviceMatchEClass, SERVICE_MATCH__MINIMUM);

		conditionExpressionEClass = createEClass(CONDITION_EXPRESSION);
		createEAttribute(conditionExpressionEClass, CONDITION_EXPRESSION__NAME);
		createEAttribute(conditionExpressionEClass, CONDITION_EXPRESSION__EXPRESSION);

		expectedReportEClass = createEClass(EXPECTED_REPORT);
		createEAttribute(expectedReportEClass, EXPECTED_REPORT__NAME);
		createEReference(expectedReportEClass, EXPECTED_REPORT__REPORTERS);

		expectedConditionEClass = createEClass(EXPECTED_CONDITION);
		createEAttribute(expectedConditionEClass, EXPECTED_CONDITION__ID);

		reporterEClass = createEClass(REPORTER);
		createEAttribute(reporterEClass, REPORTER__SUBJECT);
		createEAttribute(reporterEClass, REPORTER__ISSUER);

		conditionReportEClass = createEClass(CONDITION_REPORT);
		createEAttribute(conditionReportEClass, CONDITION_REPORT__NAME);
		createEAttribute(conditionReportEClass, CONDITION_REPORT__FULFILLED);
		createEAttribute(conditionReportEClass, CONDITION_REPORT__REASON);
		createEAttribute(conditionReportEClass, CONDITION_REPORT__VALID_SECONDS);

		conditionStateEClass = createEClass(CONDITION_STATE);
		createEAttribute(conditionStateEClass, CONDITION_STATE__CONDITION_ID);
		createEAttribute(conditionStateEClass, CONDITION_STATE__SATISFIED);
		createEAttribute(conditionStateEClass, CONDITION_STATE__SINCE);
		createEReference(conditionStateEClass, CONDITION_STATE__MATCH_ALL);
		createEReference(conditionStateEClass, CONDITION_STATE__MATCH_NONE);
		createEReference(conditionStateEClass, CONDITION_STATE__EXPRESSIONS);
		createEAttribute(conditionStateEClass, CONDITION_STATE__REVISION);
		createEAttribute(conditionStateEClass, CONDITION_STATE__REMOVED);
		createEAttribute(conditionStateEClass, CONDITION_STATE__FINGERPRINT);
		createEReference(conditionStateEClass, CONDITION_STATE__REPORTS);
		createEAttribute(conditionStateEClass, CONDITION_STATE__KNOWN);
		createEReference(conditionStateEClass, CONDITION_STATE__CONDITIONS);
		createEAttribute(conditionStateEClass, CONDITION_STATE__GIVEN);
		createEAttribute(conditionStateEClass, CONDITION_STATE__PROBLEM);

		matchStateEClass = createEClass(MATCH_STATE);
		createEAttribute(matchStateEClass, MATCH_STATE__CONTRACT);
		createEAttribute(matchStateEClass, MATCH_STATE__FILTER);
		createEAttribute(matchStateEClass, MATCH_STATE__MINIMUM);
		createEAttribute(matchStateEClass, MATCH_STATE__FOUND);
		createEAttribute(matchStateEClass, MATCH_STATE__FULFILLED);

		expressionStateEClass = createEClass(EXPRESSION_STATE);
		createEAttribute(expressionStateEClass, EXPRESSION_STATE__NAME);
		createEAttribute(expressionStateEClass, EXPRESSION_STATE__FULFILLED);
		createEAttribute(expressionStateEClass, EXPRESSION_STATE__PROBLEM);

		reportStateEClass = createEClass(REPORT_STATE);
		createEAttribute(reportStateEClass, REPORT_STATE__NAME);
		createEAttribute(reportStateEClass, REPORT_STATE__FULFILLED);
		createEAttribute(reportStateEClass, REPORT_STATE__SINCE);
		createEAttribute(reportStateEClass, REPORT_STATE__REASON);
		createEAttribute(reportStateEClass, REPORT_STATE__SUBJECT);
		createEAttribute(reportStateEClass, REPORT_STATE__ISSUER);
		createEAttribute(reportStateEClass, REPORT_STATE__PROBLEM);

		expectedConditionStateEClass = createEClass(EXPECTED_CONDITION_STATE);
		createEAttribute(expectedConditionStateEClass, EXPECTED_CONDITION_STATE__ID);
		createEAttribute(expectedConditionStateEClass, EXPECTED_CONDITION_STATE__FULFILLED);
		createEAttribute(expectedConditionStateEClass, EXPECTED_CONDITION_STATE__REGISTERED);
		createEAttribute(expectedConditionStateEClass, EXPECTED_CONDITION_STATE__KNOWN);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private boolean isInitialized = false;

	/**
	 * Complete the initialization of the package and its meta-model.  This
	 * method is guarded to have no affect on any invocation but its first.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public void initializePackageContents() {
		if (isInitialized) return;
		isInitialized = true;

		// Initialize package
		setName(eNAME);
		setNsPrefix(eNS_PREFIX);
		setNsURI(eNS_URI);

		// Create type parameters

		// Set bounds for type parameters

		// Add supertypes to classes

		// Initialize classes, features, and operations; add parameters
		initEClass(conditionDefinitionEClass, ConditionDefinition.class, "ConditionDefinition", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getConditionDefinition_Id(), ecorePackage.getEString(), "id", null, 1, 1, ConditionDefinition.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionDefinition_Description(), ecorePackage.getEString(), "description", null, 0, 1, ConditionDefinition.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConditionDefinition_Properties(), this.getConditionProperty(), null, "properties", null, 0, -1, ConditionDefinition.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConditionDefinition_MatchAll(), this.getServiceMatch(), null, "matchAll", null, 0, -1, ConditionDefinition.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConditionDefinition_MatchNone(), this.getServiceMatch(), null, "matchNone", null, 0, -1, ConditionDefinition.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConditionDefinition_Expressions(), this.getConditionExpression(), null, "expressions", null, 0, -1, ConditionDefinition.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionDefinition_HoldSeconds(), ecorePackage.getEInt(), "holdSeconds", "0", 0, 1, ConditionDefinition.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConditionDefinition_Reports(), this.getExpectedReport(), null, "reports", null, 0, -1, ConditionDefinition.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConditionDefinition_Conditions(), this.getExpectedCondition(), null, "conditions", null, 0, -1, ConditionDefinition.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(conditionPropertyEClass, ConditionProperty.class, "ConditionProperty", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getConditionProperty_Name(), ecorePackage.getEString(), "name", null, 1, 1, ConditionProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionProperty_Value(), ecorePackage.getEString(), "value", null, 1, 1, ConditionProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(serviceMatchEClass, ServiceMatch.class, "ServiceMatch", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getServiceMatch_Contract(), ecorePackage.getEString(), "contract", null, 1, 1, ServiceMatch.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceMatch_Filter(), ecorePackage.getEString(), "filter", null, 0, 1, ServiceMatch.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceMatch_Minimum(), ecorePackage.getEInt(), "minimum", "1", 0, 1, ServiceMatch.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(conditionExpressionEClass, ConditionExpression.class, "ConditionExpression", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getConditionExpression_Name(), ecorePackage.getEString(), "name", null, 1, 1, ConditionExpression.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionExpression_Expression(), ecorePackage.getEString(), "expression", null, 1, 1, ConditionExpression.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(expectedReportEClass, ExpectedReport.class, "ExpectedReport", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getExpectedReport_Name(), ecorePackage.getEString(), "name", null, 1, 1, ExpectedReport.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getExpectedReport_Reporters(), this.getReporter(), null, "reporters", null, 0, -1, ExpectedReport.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(expectedConditionEClass, ExpectedCondition.class, "ExpectedCondition", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getExpectedCondition_Id(), ecorePackage.getEString(), "id", null, 1, 1, ExpectedCondition.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(reporterEClass, Reporter.class, "Reporter", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getReporter_Subject(), ecorePackage.getEString(), "subject", null, 1, 1, Reporter.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getReporter_Issuer(), ecorePackage.getEString(), "issuer", null, 1, 1, Reporter.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(conditionReportEClass, ConditionReport.class, "ConditionReport", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getConditionReport_Name(), ecorePackage.getEString(), "name", null, 1, 1, ConditionReport.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionReport_Fulfilled(), ecorePackage.getEBoolean(), "fulfilled", null, 0, 1, ConditionReport.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionReport_Reason(), ecorePackage.getEString(), "reason", null, 0, 1, ConditionReport.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionReport_ValidSeconds(), ecorePackage.getEInt(), "validSeconds", "60", 0, 1, ConditionReport.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(conditionStateEClass, ConditionState.class, "ConditionState", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getConditionState_ConditionId(), ecorePackage.getEString(), "conditionId", null, 1, 1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionState_Satisfied(), ecorePackage.getEBoolean(), "satisfied", null, 1, 1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionState_Since(), ecorePackage.getEDate(), "since", null, 0, 1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConditionState_MatchAll(), this.getMatchState(), null, "matchAll", null, 0, -1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConditionState_MatchNone(), this.getMatchState(), null, "matchNone", null, 0, -1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConditionState_Expressions(), this.getExpressionState(), null, "expressions", null, 0, -1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionState_Revision(), ecorePackage.getELong(), "revision", null, 1, 1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionState_Removed(), ecorePackage.getEBoolean(), "removed", null, 0, 1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionState_Fingerprint(), ecorePackage.getEString(), "fingerprint", null, 0, 1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConditionState_Reports(), this.getReportState(), null, "reports", null, 0, -1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionState_Known(), ecorePackage.getEBoolean(), "known", "true", 0, 1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConditionState_Conditions(), this.getExpectedConditionState(), null, "conditions", null, 0, -1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionState_Given(), ecorePackage.getEBoolean(), "given", null, 0, 1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConditionState_Problem(), ecorePackage.getEString(), "problem", null, 0, 1, ConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(matchStateEClass, MatchState.class, "MatchState", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getMatchState_Contract(), ecorePackage.getEString(), "contract", null, 1, 1, MatchState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getMatchState_Filter(), ecorePackage.getEString(), "filter", null, 0, 1, MatchState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getMatchState_Minimum(), ecorePackage.getEInt(), "minimum", "1", 0, 1, MatchState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getMatchState_Found(), ecorePackage.getEInt(), "found", null, 0, 1, MatchState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getMatchState_Fulfilled(), ecorePackage.getEBoolean(), "fulfilled", null, 0, 1, MatchState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(expressionStateEClass, ExpressionState.class, "ExpressionState", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getExpressionState_Name(), ecorePackage.getEString(), "name", null, 1, 1, ExpressionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getExpressionState_Fulfilled(), ecorePackage.getEBoolean(), "fulfilled", null, 0, 1, ExpressionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getExpressionState_Problem(), ecorePackage.getEString(), "problem", null, 0, 1, ExpressionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(reportStateEClass, ReportState.class, "ReportState", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getReportState_Name(), ecorePackage.getEString(), "name", null, 1, 1, ReportState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getReportState_Fulfilled(), ecorePackage.getEBoolean(), "fulfilled", null, 0, 1, ReportState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getReportState_Since(), ecorePackage.getEDate(), "since", null, 0, 1, ReportState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getReportState_Reason(), ecorePackage.getEString(), "reason", null, 0, 1, ReportState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getReportState_Subject(), ecorePackage.getEString(), "subject", null, 0, 1, ReportState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getReportState_Issuer(), ecorePackage.getEString(), "issuer", null, 0, 1, ReportState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getReportState_Problem(), ecorePackage.getEString(), "problem", null, 0, 1, ReportState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(expectedConditionStateEClass, ExpectedConditionState.class, "ExpectedConditionState", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getExpectedConditionState_Id(), ecorePackage.getEString(), "id", null, 1, 1, ExpectedConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getExpectedConditionState_Fulfilled(), ecorePackage.getEBoolean(), "fulfilled", null, 0, 1, ExpectedConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getExpectedConditionState_Registered(), ecorePackage.getEBoolean(), "registered", "true", 0, 1, ExpectedConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getExpectedConditionState_Known(), ecorePackage.getEBoolean(), "known", "true", 0, 1, ExpectedConditionState.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		// Create resource
		createResource(eNS_URI);

		// Create annotations
		// Version
		createVersionAnnotations();
		// http://www.eclipse.org/emf/2002/GenModel
		createGenModelAnnotations();
		// http://www.eclipse.org/emf/2002/Ecore
		createEcoreAnnotations();
		// http://www.eclipse.org/fennec/m2x/ocl/1.0
		create_1Annotations();
	}

	/**
	 * Initializes the annotations for <b>Version</b>.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected void createVersionAnnotations() {
		String source = "Version";
		addAnnotation
		  (this,
		   source,
		   new String[] {
			   "value", "1.0"
		   });
	}

	/**
	 * Initializes the annotations for <b>http://www.eclipse.org/emf/2002/GenModel</b>.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected void createGenModelAnnotations() {
		String source = "http://www.eclipse.org/emf/2002/GenModel";
		addAnnotation
		  (this,
		   source,
		   new String[] {
			   "complianceLevel", "17.0",
			   "oSGiCompatible", "true",
			   "basePackage", "org.eclipse.fennec",
			   "resource", "XMI",
			   "documentation", "Conditions over services (#388): which services must be there, and which must not, before something may start. A condition is defined as data, tracked in the background, and holds or does not hold as services come and go. Follows the semantics of the OSGi Condition Factory design (osgi/osgi#168). The model knows no type of the services registry, so whatever evaluates a definition brings the services with it."
		   });
		addAnnotation
		  (conditionDefinitionEClass,
		   source,
		   new String[] {
			   "documentation", "One condition. It is satisfied while every entry of matchAll matches, no entry of matchNone does, every expression holds, every report says so and every condition it expects is satisfied; with nothing listed it is always satisfied. A satisfied condition is a signal to start, not a guarantee: a call can still fail, so what it starts must be repeatable."
		   });
		addAnnotation
		  (getConditionDefinition_Id(),
		   source,
		   new String[] {
			   "documentation", "Identifies the condition to whoever waits for it. In OSGi the value of osgi.condition.id on the registered Condition service."
		   });
		addAnnotation
		  (getConditionDefinition_Description(),
		   source,
		   new String[] {
			   "documentation", "What the condition is for, for people reading it."
		   });
		addAnnotation
		  (getConditionDefinition_Properties(),
		   source,
		   new String[] {
			   "documentation", "Extra properties the satisfied condition carries, for whoever selects conditions by filter."
		   });
		addAnnotation
		  (getConditionDefinition_MatchAll(),
		   source,
		   new String[] {
			   "documentation", "Every one of these must match."
		   });
		addAnnotation
		  (getConditionDefinition_MatchNone(),
		   source,
		   new String[] {
			   "documentation", "None of these may match."
		   });
		addAnnotation
		  (getConditionDefinition_Expressions(),
		   source,
		   new String[] {
			   "documentation", "What a filter cannot say, because it relates several services: every one of these must hold."
		   });
		addAnnotation
		  (getConditionDefinition_HoldSeconds(),
		   source,
		   new String[] {
			   "documentation", "How long the condition stays satisfied after its entries stopped being fulfilled. If they are fulfilled again within that time, nobody is told. 0 = report at once. Becoming satisfied is never delayed."
		   });
		addAnnotation
		  (getConditionDefinition_Reports(),
		   source,
		   new String[] {
			   "documentation", "What no service in the registry shows and somebody has to say, as \'the login works\': each must be reported as fulfilled."
		   });
		addAnnotation
		  (getConditionDefinition_Conditions(),
		   source,
		   new String[] {
			   "documentation", "Other conditions that must be satisfied, as whoever waits for them is told, their holdSeconds included. They may be registered later; until then this one is not satisfied. No condition may expect itself through others."
		   });
		addAnnotation
		  (conditionPropertyEClass,
		   source,
		   new String[] {
			   "documentation", "A name and a text value."
		   });
		addAnnotation
		  (getConditionProperty_Name(),
		   source,
		   new String[] {
			   "documentation", "The property\'s name, unique within one condition."
		   });
		addAnnotation
		  (getConditionProperty_Value(),
		   source,
		   new String[] {
			   "documentation", "The property\'s value."
		   });
		addAnnotation
		  (serviceMatchEClass,
		   source,
		   new String[] {
			   "documentation", "One entry of a condition: matches while at least \'minimum\' implementations of the contract fulfil the filter. A filter always judges one implementation; \'A and B\' is two entries."
		   });
		addAnnotation
		  (getServiceMatch_Contract(),
		   source,
		   new String[] {
			   "documentation", "Name of the contract, as in ServiceInterface.name of the services model."
		   });
		addAnnotation
		  (getServiceMatch_Filter(),
		   source,
		   new String[] {
			   "documentation", "An LDAP filter (RFC 4515, as in OSGi) over the implementation\'s properties, e.g. \'(region=eu)\'. Unset = every implementation of the contract."
		   });
		addAnnotation
		  (getServiceMatch_Minimum(),
		   source,
		   new String[] {
			   "documentation", "How many implementations are needed for a match."
		   });
		addAnnotation
		  (conditionExpressionEClass,
		   source,
		   new String[] {
			   "documentation", "A named OCL expression over the registry the services come from. Answers true or false; anything else counts as false and is reported as a problem."
		   });
		addAnnotation
		  (getConditionExpression_Name(),
		   source,
		   new String[] {
			   "documentation", "What the expression checks, in words: a state shows it when the expression does not hold. Unique within one condition."
		   });
		addAnnotation
		  (getConditionExpression_Expression(),
		   source,
		   new String[] {
			   "documentation", "The OCL text. self is the root of the registry model."
		   });
		addAnnotation
		  (expectedReportEClass,
		   source,
		   new String[] {
			   "documentation", "Something that has to be reported for the condition to hold. It holds while at least one report that counts says it is fulfilled and none says it is not."
		   });
		addAnnotation
		  (getExpectedReport_Name(),
		   source,
		   new String[] {
			   "documentation", "What is reported, as in ConditionReport.name. Several conditions may expect the same. Unique within one condition."
		   });
		addAnnotation
		  (getExpectedReport_Reporters(),
		   source,
		   new String[] {
			   "documentation", "Whose reports count. Those of anybody else are ignored for this condition. Empty = everybody who may report at all."
		   });
		addAnnotation
		  (expectedConditionEClass,
		   source,
		   new String[] {
			   "documentation", "Another condition that has to be satisfied for this one to hold."
		   });
		addAnnotation
		  (getExpectedCondition_Id(),
		   source,
		   new String[] {
			   "documentation", "The ConditionDefinition.id of the other condition. Unique within one condition."
		   });
		addAnnotation
		  (reporterEClass,
		   source,
		   new String[] {
			   "documentation", "Who may report, as the broker verified them from their credential. Always the pair: the same subject from another issuer is somebody else."
		   });
		addAnnotation
		  (getReporter_Subject(),
		   source,
		   new String[] {
			   "documentation", "The subject of the token, or the common name of the client certificate."
		   });
		addAnnotation
		  (getReporter_Issuer(),
		   source,
		   new String[] {
			   "documentation", "The issuer (iss) of the token, or the distinguished name of the authority that signed the client certificate."
		   });
		addAnnotation
		  (conditionReportEClass,
		   source,
		   new String[] {
			   "documentation", "Says whether something conditions expect is fulfilled. It lapses unless it is repeated, so a reporter that crashed leaves nothing behind, and does not survive a restart of the service. Who reports is taken from the credential of the call and therefore not in here."
		   });
		addAnnotation
		  (getConditionReport_Name(),
		   source,
		   new String[] {
			   "documentation", "What is reported, as in ExpectedReport.name."
		   });
		addAnnotation
		  (getConditionReport_Fulfilled(),
		   source,
		   new String[] {
			   "documentation", "Whether it is fulfilled right now."
		   });
		addAnnotation
		  (getConditionReport_Reason(),
		   source,
		   new String[] {
			   "documentation", "Why, in words, for whoever looks at a state."
		   });
		addAnnotation
		  (getConditionReport_ValidSeconds(),
		   source,
		   new String[] {
			   "documentation", "How long the report counts, at most an hour. Repeat it about three times as often."
		   });
		addAnnotation
		  (conditionStateEClass,
		   source,
		   new String[] {
			   "documentation", "What a condition looks like right now: the answer to \'why does this not start?\'."
		   });
		addAnnotation
		  (getConditionState_ConditionId(),
		   source,
		   new String[] {
			   "documentation", "The ConditionDefinition.id this is the state of."
		   });
		addAnnotation
		  (getConditionState_Satisfied(),
		   source,
		   new String[] {
			   "documentation", "What whoever waits has been told. During holdSeconds this is still true although an entry is no longer fulfilled."
		   });
		addAnnotation
		  (getConditionState_Since(),
		   source,
		   new String[] {
			   "documentation", "When \'satisfied\' last changed; before the first change, when tracking began."
		   });
		addAnnotation
		  (getConditionState_MatchAll(),
		   source,
		   new String[] {
			   "documentation", "One per entry of ConditionDefinition.matchAll, in the same order."
		   });
		addAnnotation
		  (getConditionState_MatchNone(),
		   source,
		   new String[] {
			   "documentation", "One per entry of ConditionDefinition.matchNone, in the same order."
		   });
		addAnnotation
		  (getConditionState_Expressions(),
		   source,
		   new String[] {
			   "documentation", "One per entry of ConditionDefinition.expressions, in the same order."
		   });
		addAnnotation
		  (getConditionState_Revision(),
		   source,
		   new String[] {
			   "documentation", "Grows with every change of any condition. Of two states of one condition the one with the larger revision is the newer; the distance says nothing. Starts over when the service restarts, which ends every stream of changes: a client that lost the stream forgets the revision it knew."
		   });
		addAnnotation
		  (getConditionState_Removed(),
		   source,
		   new String[] {
			   "documentation", "Set on the last state that is sent for a condition: it is no longer registered, and nothing is known about it from here on."
		   });
		addAnnotation
		  (getConditionState_Fingerprint(),
		   source,
		   new String[] {
			   "documentation", "Which definition this is the state of, as cd1:<sha256>: the same after a restart as long as the definition is. Covers holdSeconds, properties, matchAll, matchNone, expressions, reports with their reporters and the ids in conditions, in any order; neither the id nor the description."
		   });
		addAnnotation
		  (getConditionState_Reports(),
		   source,
		   new String[] {
			   "documentation", "One per entry of ConditionDefinition.reports, in the same order."
		   });
		addAnnotation
		  (getConditionState_Known(),
		   source,
		   new String[] {
			   "documentation", "False while it cannot be said whether the condition holds: the service has just started, and all that is missing had no time to come yet: a report that is repeated every now and then, the service being ready, or a condition that is not known itself. \'satisfied\' is false then and means nothing: what runs should keep running, and nothing new should start."
		   });
		addAnnotation
		  (getConditionState_Conditions(),
		   source,
		   new String[] {
			   "documentation", "One per entry of ConditionDefinition.conditions, in the same order."
		   });
		addAnnotation
		  (getConditionState_Given(),
		   source,
		   new String[] {
			   "documentation", "Whether the service was given the condition with its configuration. Such a condition is neither replaced nor removed by anybody while the service runs."
		   });
		addAnnotation
		  (getConditionState_Problem(),
		   source,
		   new String[] {
			   "documentation", "Why the service is not ready although everything it needs is there; only on its own condition. Unset when there is nothing to say."
		   });
		addAnnotation
		  (matchStateEClass,
		   source,
		   new String[] {
			   "documentation", "One entry of a condition with what was found for it."
		   });
		addAnnotation
		  (getMatchState_Contract(),
		   source,
		   new String[] {
			   "documentation", "As in the entry."
		   });
		addAnnotation
		  (getMatchState_Filter(),
		   source,
		   new String[] {
			   "documentation", "As in the entry."
		   });
		addAnnotation
		  (getMatchState_Minimum(),
		   source,
		   new String[] {
			   "documentation", "As in the entry."
		   });
		addAnnotation
		  (getMatchState_Found(),
		   source,
		   new String[] {
			   "documentation", "How many implementations match right now."
		   });
		addAnnotation
		  (getMatchState_Fulfilled(),
		   source,
		   new String[] {
			   "documentation", "Whether the entry is as the condition needs it: found >= minimum in matchAll, found < minimum in matchNone."
		   });
		addAnnotation
		  (expressionStateEClass,
		   source,
		   new String[] {
			   "documentation", "One expression of a condition with how it was evaluated."
		   });
		addAnnotation
		  (getExpressionState_Name(),
		   source,
		   new String[] {
			   "documentation", "As in the entry."
		   });
		addAnnotation
		  (getExpressionState_Fulfilled(),
		   source,
		   new String[] {
			   "documentation", "Whether the expression holds."
		   });
		addAnnotation
		  (getExpressionState_Problem(),
		   source,
		   new String[] {
			   "documentation", "Why the expression could not be evaluated, as the OCL engine reported it. Unset when it simply does not hold."
		   });
		addAnnotation
		  (reportStateEClass,
		   source,
		   new String[] {
			   "documentation", "One expected report of a condition with what was reported."
		   });
		addAnnotation
		  (getReportState_Name(),
		   source,
		   new String[] {
			   "documentation", "As in the entry."
		   });
		addAnnotation
		  (getReportState_Fulfilled(),
		   source,
		   new String[] {
			   "documentation", "Whether a report that counts says so and none says otherwise."
		   });
		addAnnotation
		  (getReportState_Since(),
		   source,
		   new String[] {
			   "documentation", "Since when the report below says what it says. Unset without one."
		   });
		addAnnotation
		  (getReportState_Reason(),
		   source,
		   new String[] {
			   "documentation", "The reason given with that report."
		   });
		addAnnotation
		  (getReportState_Subject(),
		   source,
		   new String[] {
			   "documentation", "Who reported it. Unset without a report, or where callers are not verified."
		   });
		addAnnotation
		  (getReportState_Issuer(),
		   source,
		   new String[] {
			   "documentation", "Who vouches for that subject."
		   });
		addAnnotation
		  (getReportState_Problem(),
		   source,
		   new String[] {
			   "documentation", "Why there is no report that counts: none came, the last one lapsed, or it came from somebody the condition does not name."
		   });
		addAnnotation
		  (expectedConditionStateEClass,
		   source,
		   new String[] {
			   "documentation", "One expected condition with how it stands. Why it stands so is in its own state."
		   });
		addAnnotation
		  (getExpectedConditionState_Id(),
		   source,
		   new String[] {
			   "documentation", "As in the entry."
		   });
		addAnnotation
		  (getExpectedConditionState_Fulfilled(),
		   source,
		   new String[] {
			   "documentation", "Whether that condition is satisfied."
		   });
		addAnnotation
		  (getExpectedConditionState_Registered(),
		   source,
		   new String[] {
			   "documentation", "False while there is no condition of that id, which is not the same as one that is not satisfied."
		   });
		addAnnotation
		  (getExpectedConditionState_Known(),
		   source,
		   new String[] {
			   "documentation", "As ConditionState.known of that condition."
		   });
	}

	/**
	 * Initializes the annotations for <b>http://www.eclipse.org/emf/2002/Ecore</b>.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected void createEcoreAnnotations() {
		String source = "http://www.eclipse.org/emf/2002/Ecore";
		addAnnotation
		  (this,
		   source,
		   new String[] {
			   "validationDelegates", "http://www.eclipse.org/fennec/m2x/ocl/1.0"
		   });
		addAnnotation
		  (conditionDefinitionEClass,
		   source,
		   new String[] {
			   "constraints", "idNotBlank propertyNamesUnique expressionNamesUnique reportNamesUnique conditionIdsUnique holdNotNegative"
		   });
		addAnnotation
		  (serviceMatchEClass,
		   source,
		   new String[] {
			   "constraints", "contractNotBlank minimumPositive"
		   });
		addAnnotation
		  (conditionExpressionEClass,
		   source,
		   new String[] {
			   "constraints", "nameNotBlank expressionNotBlank"
		   });
		addAnnotation
		  (expectedReportEClass,
		   source,
		   new String[] {
			   "constraints", "nameNotBlank"
		   });
		addAnnotation
		  (expectedConditionEClass,
		   source,
		   new String[] {
			   "constraints", "idNotBlank"
		   });
		addAnnotation
		  (reporterEClass,
		   source,
		   new String[] {
			   "constraints", "subjectNotBlank issuerNotBlank"
		   });
		addAnnotation
		  (conditionReportEClass,
		   source,
		   new String[] {
			   "constraints", "nameNotBlank validSecondsInRange"
		   });
	}

	/**
	 * Initializes the annotations for <b>http://www.eclipse.org/fennec/m2x/ocl/1.0</b>.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected void create_1Annotations() {
		String source = "http://www.eclipse.org/fennec/m2x/ocl/1.0";
		addAnnotation
		  (conditionDefinitionEClass,
		   source,
		   new String[] {
			   "idNotBlank", "id <> null and id.matches(\'^.*[^ ].*$\')",
			   "propertyNamesUnique", "properties->isUnique(p | p.name)",
			   "expressionNamesUnique", "expressions->isUnique(e | e.name)",
			   "reportNamesUnique", "reports->isUnique(r | r.name)",
			   "conditionIdsUnique", "conditions->isUnique(c | c.id)",
			   "holdNotNegative", "holdSeconds >= 0"
		   });
		addAnnotation
		  (serviceMatchEClass,
		   source,
		   new String[] {
			   "contractNotBlank", "contract <> null and contract.matches(\'^.*[^ ].*$\')",
			   "minimumPositive", "minimum >= 1"
		   });
		addAnnotation
		  (conditionExpressionEClass,
		   source,
		   new String[] {
			   "nameNotBlank", "name <> null and name.matches(\'^.*[^ ].*$\')",
			   "expressionNotBlank", "expression <> null and expression.matches(\'^.*[^ ].*$\')"
		   });
		addAnnotation
		  (expectedReportEClass,
		   source,
		   new String[] {
			   "nameNotBlank", "name <> null and name.matches(\'^.*[^ ].*$\')"
		   });
		addAnnotation
		  (expectedConditionEClass,
		   source,
		   new String[] {
			   "idNotBlank", "id <> null and id.matches(\'^.*[^ ].*$\')"
		   });
		addAnnotation
		  (reporterEClass,
		   source,
		   new String[] {
			   "subjectNotBlank", "subject <> null and subject.matches(\'^.*[^ ].*$\')",
			   "issuerNotBlank", "issuer <> null and issuer.matches(\'^.*[^ ].*$\')"
		   });
		addAnnotation
		  (conditionReportEClass,
		   source,
		   new String[] {
			   "nameNotBlank", "name <> null and name.matches(\'^.*[^ ].*$\')",
			   "validSecondsInRange", "validSeconds >= 1 and validSeconds <= 3600"
		   });
	}

} //ConditionsPackageImpl
