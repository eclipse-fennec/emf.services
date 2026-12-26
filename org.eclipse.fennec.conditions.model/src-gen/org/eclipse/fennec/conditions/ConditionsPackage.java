/*
 */
package org.eclipse.fennec.conditions;


import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EReference;

import org.eclipse.fennec.emf.osgi.annotation.provide.EPackage;

import org.osgi.annotation.versioning.ProviderType;

/**
 * <!-- begin-user-doc -->
 * The <b>Package</b> for the model.
 * It contains accessors for the meta objects to represent
 * <ul>
 *   <li>each class,</li>
 *   <li>each feature of each class,</li>
 *   <li>each operation of each class,</li>
 *   <li>each enum,</li>
 *   <li>and each data type</li>
 * </ul>
 * <!-- end-user-doc -->
 * <!-- begin-model-doc -->
 * Conditions over services (#388): which services must be there, and which must not, before something may start. A condition is defined as data, tracked in the background, and holds or does not hold as services come and go. Follows the semantics of the OSGi Condition Factory design (osgi/osgi#168). The model knows no type of the services registry, so whatever evaluates a definition brings the services with it.
 * <!-- end-model-doc -->
 * @see org.eclipse.fennec.conditions.ConditionsFactory
 * @model kind="package"
 *        annotation="Version value='1.0'"
 *        annotation="http://www.eclipse.org/emf/2002/GenModel complianceLevel='17.0' oSGiCompatible='true' basePackage='org.eclipse.fennec' resource='XMI'"
 *        annotation="http://www.eclipse.org/emf/2002/Ecore validationDelegates='http://www.eclipse.org/fennec/m2x/ocl/1.0'"
 * @generated
 */
@ProviderType
@EPackage(uri = ConditionsPackage.eNS_URI, fingerprint = "fp1:5ffd123013b96cf8f18e0f691d6a1d8940704462dedcc8d5693cb9358103eebd", genModel = "/model/conditions.genmodel", genModelSourceLocations = {"model/conditions.genmodel","org.eclipse.fennec.conditions.model/model/conditions.genmodel"}, ecore = "/model/conditions.ecore", ecoreSourceLocations = "/model/conditions.ecore")
public interface ConditionsPackage extends org.eclipse.emf.ecore.EPackage {
	/**
	 * The package name.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	String eNAME = "conditions";

	/**
	 * The package namespace URI.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	String eNS_URI = "http://eclipse.org/fennec/conditions/1.0";

	/**
	 * The package namespace name.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	String eNS_PREFIX = "conditions";

	/**
	 * The singleton instance of the package.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	ConditionsPackage eINSTANCE = org.eclipse.fennec.conditions.impl.ConditionsPackageImpl.init();

	/**
	 * The meta object id for the '{@link org.eclipse.fennec.conditions.impl.ConditionDefinitionImpl <em>Condition Definition</em>}' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.fennec.conditions.impl.ConditionDefinitionImpl
	 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getConditionDefinition()
	 * @generated
	 */
	int CONDITION_DEFINITION = 0;

	/**
	 * The feature id for the '<em><b>Id</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_DEFINITION__ID = 0;

	/**
	 * The feature id for the '<em><b>Description</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_DEFINITION__DESCRIPTION = 1;

	/**
	 * The feature id for the '<em><b>Properties</b></em>' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_DEFINITION__PROPERTIES = 2;

	/**
	 * The feature id for the '<em><b>Match All</b></em>' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_DEFINITION__MATCH_ALL = 3;

	/**
	 * The feature id for the '<em><b>Match None</b></em>' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_DEFINITION__MATCH_NONE = 4;

	/**
	 * The feature id for the '<em><b>Expressions</b></em>' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_DEFINITION__EXPRESSIONS = 5;

	/**
	 * The feature id for the '<em><b>Hold Seconds</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_DEFINITION__HOLD_SECONDS = 6;

	/**
	 * The feature id for the '<em><b>Reports</b></em>' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_DEFINITION__REPORTS = 7;

	/**
	 * The feature id for the '<em><b>Conditions</b></em>' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_DEFINITION__CONDITIONS = 8;

	/**
	 * The number of structural features of the '<em>Condition Definition</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_DEFINITION_FEATURE_COUNT = 9;

	/**
	 * The number of operations of the '<em>Condition Definition</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_DEFINITION_OPERATION_COUNT = 0;

	/**
	 * The meta object id for the '{@link org.eclipse.fennec.conditions.impl.ConditionPropertyImpl <em>Condition Property</em>}' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.fennec.conditions.impl.ConditionPropertyImpl
	 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getConditionProperty()
	 * @generated
	 */
	int CONDITION_PROPERTY = 1;

	/**
	 * The feature id for the '<em><b>Name</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_PROPERTY__NAME = 0;

	/**
	 * The feature id for the '<em><b>Value</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_PROPERTY__VALUE = 1;

	/**
	 * The number of structural features of the '<em>Condition Property</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_PROPERTY_FEATURE_COUNT = 2;

	/**
	 * The number of operations of the '<em>Condition Property</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_PROPERTY_OPERATION_COUNT = 0;

	/**
	 * The meta object id for the '{@link org.eclipse.fennec.conditions.impl.ServiceMatchImpl <em>Service Match</em>}' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.fennec.conditions.impl.ServiceMatchImpl
	 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getServiceMatch()
	 * @generated
	 */
	int SERVICE_MATCH = 2;

	/**
	 * The feature id for the '<em><b>Contract</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int SERVICE_MATCH__CONTRACT = 0;

	/**
	 * The feature id for the '<em><b>Filter</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int SERVICE_MATCH__FILTER = 1;

	/**
	 * The feature id for the '<em><b>Minimum</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int SERVICE_MATCH__MINIMUM = 2;

	/**
	 * The number of structural features of the '<em>Service Match</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int SERVICE_MATCH_FEATURE_COUNT = 3;

	/**
	 * The number of operations of the '<em>Service Match</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int SERVICE_MATCH_OPERATION_COUNT = 0;

	/**
	 * The meta object id for the '{@link org.eclipse.fennec.conditions.impl.ConditionExpressionImpl <em>Condition Expression</em>}' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.fennec.conditions.impl.ConditionExpressionImpl
	 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getConditionExpression()
	 * @generated
	 */
	int CONDITION_EXPRESSION = 3;

	/**
	 * The feature id for the '<em><b>Name</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_EXPRESSION__NAME = 0;

	/**
	 * The feature id for the '<em><b>Expression</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_EXPRESSION__EXPRESSION = 1;

	/**
	 * The number of structural features of the '<em>Condition Expression</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_EXPRESSION_FEATURE_COUNT = 2;

	/**
	 * The number of operations of the '<em>Condition Expression</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_EXPRESSION_OPERATION_COUNT = 0;

	/**
	 * The meta object id for the '{@link org.eclipse.fennec.conditions.impl.ExpectedReportImpl <em>Expected Report</em>}' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.fennec.conditions.impl.ExpectedReportImpl
	 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getExpectedReport()
	 * @generated
	 */
	int EXPECTED_REPORT = 4;

	/**
	 * The feature id for the '<em><b>Name</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPECTED_REPORT__NAME = 0;

	/**
	 * The feature id for the '<em><b>Reporters</b></em>' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPECTED_REPORT__REPORTERS = 1;

	/**
	 * The number of structural features of the '<em>Expected Report</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPECTED_REPORT_FEATURE_COUNT = 2;

	/**
	 * The number of operations of the '<em>Expected Report</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPECTED_REPORT_OPERATION_COUNT = 0;

	/**
	 * The meta object id for the '{@link org.eclipse.fennec.conditions.impl.ExpectedConditionImpl <em>Expected Condition</em>}' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.fennec.conditions.impl.ExpectedConditionImpl
	 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getExpectedCondition()
	 * @generated
	 */
	int EXPECTED_CONDITION = 5;

	/**
	 * The feature id for the '<em><b>Id</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPECTED_CONDITION__ID = 0;

	/**
	 * The number of structural features of the '<em>Expected Condition</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPECTED_CONDITION_FEATURE_COUNT = 1;

	/**
	 * The number of operations of the '<em>Expected Condition</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPECTED_CONDITION_OPERATION_COUNT = 0;

	/**
	 * The meta object id for the '{@link org.eclipse.fennec.conditions.impl.ReporterImpl <em>Reporter</em>}' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.fennec.conditions.impl.ReporterImpl
	 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getReporter()
	 * @generated
	 */
	int REPORTER = 6;

	/**
	 * The feature id for the '<em><b>Subject</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int REPORTER__SUBJECT = 0;

	/**
	 * The feature id for the '<em><b>Issuer</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int REPORTER__ISSUER = 1;

	/**
	 * The number of structural features of the '<em>Reporter</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int REPORTER_FEATURE_COUNT = 2;

	/**
	 * The number of operations of the '<em>Reporter</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int REPORTER_OPERATION_COUNT = 0;

	/**
	 * The meta object id for the '{@link org.eclipse.fennec.conditions.impl.ConditionReportImpl <em>Condition Report</em>}' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.fennec.conditions.impl.ConditionReportImpl
	 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getConditionReport()
	 * @generated
	 */
	int CONDITION_REPORT = 7;

	/**
	 * The feature id for the '<em><b>Name</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_REPORT__NAME = 0;

	/**
	 * The feature id for the '<em><b>Fulfilled</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_REPORT__FULFILLED = 1;

	/**
	 * The feature id for the '<em><b>Reason</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_REPORT__REASON = 2;

	/**
	 * The feature id for the '<em><b>Valid Seconds</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_REPORT__VALID_SECONDS = 3;

	/**
	 * The number of structural features of the '<em>Condition Report</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_REPORT_FEATURE_COUNT = 4;

	/**
	 * The number of operations of the '<em>Condition Report</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_REPORT_OPERATION_COUNT = 0;

	/**
	 * The meta object id for the '{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl <em>Condition State</em>}' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.fennec.conditions.impl.ConditionStateImpl
	 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getConditionState()
	 * @generated
	 */
	int CONDITION_STATE = 8;

	/**
	 * The feature id for the '<em><b>Condition Id</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__CONDITION_ID = 0;

	/**
	 * The feature id for the '<em><b>Satisfied</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__SATISFIED = 1;

	/**
	 * The feature id for the '<em><b>Since</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__SINCE = 2;

	/**
	 * The feature id for the '<em><b>Match All</b></em>' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__MATCH_ALL = 3;

	/**
	 * The feature id for the '<em><b>Match None</b></em>' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__MATCH_NONE = 4;

	/**
	 * The feature id for the '<em><b>Expressions</b></em>' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__EXPRESSIONS = 5;

	/**
	 * The feature id for the '<em><b>Revision</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__REVISION = 6;

	/**
	 * The feature id for the '<em><b>Removed</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__REMOVED = 7;

	/**
	 * The feature id for the '<em><b>Fingerprint</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__FINGERPRINT = 8;

	/**
	 * The feature id for the '<em><b>Reports</b></em>' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__REPORTS = 9;

	/**
	 * The feature id for the '<em><b>Known</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__KNOWN = 10;

	/**
	 * The feature id for the '<em><b>Conditions</b></em>' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__CONDITIONS = 11;

	/**
	 * The feature id for the '<em><b>Given</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__GIVEN = 12;

	/**
	 * The feature id for the '<em><b>Problem</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE__PROBLEM = 13;

	/**
	 * The number of structural features of the '<em>Condition State</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE_FEATURE_COUNT = 14;

	/**
	 * The number of operations of the '<em>Condition State</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int CONDITION_STATE_OPERATION_COUNT = 0;

	/**
	 * The meta object id for the '{@link org.eclipse.fennec.conditions.impl.MatchStateImpl <em>Match State</em>}' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.fennec.conditions.impl.MatchStateImpl
	 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getMatchState()
	 * @generated
	 */
	int MATCH_STATE = 9;

	/**
	 * The feature id for the '<em><b>Contract</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int MATCH_STATE__CONTRACT = 0;

	/**
	 * The feature id for the '<em><b>Filter</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int MATCH_STATE__FILTER = 1;

	/**
	 * The feature id for the '<em><b>Minimum</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int MATCH_STATE__MINIMUM = 2;

	/**
	 * The feature id for the '<em><b>Found</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int MATCH_STATE__FOUND = 3;

	/**
	 * The feature id for the '<em><b>Fulfilled</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int MATCH_STATE__FULFILLED = 4;

	/**
	 * The number of structural features of the '<em>Match State</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int MATCH_STATE_FEATURE_COUNT = 5;

	/**
	 * The number of operations of the '<em>Match State</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int MATCH_STATE_OPERATION_COUNT = 0;

	/**
	 * The meta object id for the '{@link org.eclipse.fennec.conditions.impl.ExpressionStateImpl <em>Expression State</em>}' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.fennec.conditions.impl.ExpressionStateImpl
	 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getExpressionState()
	 * @generated
	 */
	int EXPRESSION_STATE = 10;

	/**
	 * The feature id for the '<em><b>Name</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPRESSION_STATE__NAME = 0;

	/**
	 * The feature id for the '<em><b>Fulfilled</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPRESSION_STATE__FULFILLED = 1;

	/**
	 * The feature id for the '<em><b>Problem</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPRESSION_STATE__PROBLEM = 2;

	/**
	 * The number of structural features of the '<em>Expression State</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPRESSION_STATE_FEATURE_COUNT = 3;

	/**
	 * The number of operations of the '<em>Expression State</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPRESSION_STATE_OPERATION_COUNT = 0;

	/**
	 * The meta object id for the '{@link org.eclipse.fennec.conditions.impl.ReportStateImpl <em>Report State</em>}' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.fennec.conditions.impl.ReportStateImpl
	 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getReportState()
	 * @generated
	 */
	int REPORT_STATE = 11;

	/**
	 * The feature id for the '<em><b>Name</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int REPORT_STATE__NAME = 0;

	/**
	 * The feature id for the '<em><b>Fulfilled</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int REPORT_STATE__FULFILLED = 1;

	/**
	 * The feature id for the '<em><b>Since</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int REPORT_STATE__SINCE = 2;

	/**
	 * The feature id for the '<em><b>Reason</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int REPORT_STATE__REASON = 3;

	/**
	 * The feature id for the '<em><b>Subject</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int REPORT_STATE__SUBJECT = 4;

	/**
	 * The feature id for the '<em><b>Issuer</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int REPORT_STATE__ISSUER = 5;

	/**
	 * The feature id for the '<em><b>Problem</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int REPORT_STATE__PROBLEM = 6;

	/**
	 * The number of structural features of the '<em>Report State</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int REPORT_STATE_FEATURE_COUNT = 7;

	/**
	 * The number of operations of the '<em>Report State</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int REPORT_STATE_OPERATION_COUNT = 0;

	/**
	 * The meta object id for the '{@link org.eclipse.fennec.conditions.impl.ExpectedConditionStateImpl <em>Expected Condition State</em>}' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see org.eclipse.fennec.conditions.impl.ExpectedConditionStateImpl
	 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getExpectedConditionState()
	 * @generated
	 */
	int EXPECTED_CONDITION_STATE = 12;

	/**
	 * The feature id for the '<em><b>Id</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPECTED_CONDITION_STATE__ID = 0;

	/**
	 * The feature id for the '<em><b>Fulfilled</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPECTED_CONDITION_STATE__FULFILLED = 1;

	/**
	 * The feature id for the '<em><b>Registered</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPECTED_CONDITION_STATE__REGISTERED = 2;

	/**
	 * The feature id for the '<em><b>Known</b></em>' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPECTED_CONDITION_STATE__KNOWN = 3;

	/**
	 * The number of structural features of the '<em>Expected Condition State</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPECTED_CONDITION_STATE_FEATURE_COUNT = 4;

	/**
	 * The number of operations of the '<em>Expected Condition State</em>' class.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 * @ordered
	 */
	int EXPECTED_CONDITION_STATE_OPERATION_COUNT = 0;


	/**
	 * Returns the meta object for class '{@link org.eclipse.fennec.conditions.ConditionDefinition <em>Condition Definition</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for class '<em>Condition Definition</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionDefinition
	 * @generated
	 */
	EClass getConditionDefinition();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionDefinition#getId <em>Id</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Id</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionDefinition#getId()
	 * @see #getConditionDefinition()
	 * @generated
	 */
	EAttribute getConditionDefinition_Id();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionDefinition#getDescription <em>Description</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Description</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionDefinition#getDescription()
	 * @see #getConditionDefinition()
	 * @generated
	 */
	EAttribute getConditionDefinition_Description();

	/**
	 * Returns the meta object for the containment reference list '{@link org.eclipse.fennec.conditions.ConditionDefinition#getProperties <em>Properties</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the containment reference list '<em>Properties</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionDefinition#getProperties()
	 * @see #getConditionDefinition()
	 * @generated
	 */
	EReference getConditionDefinition_Properties();

	/**
	 * Returns the meta object for the containment reference list '{@link org.eclipse.fennec.conditions.ConditionDefinition#getMatchAll <em>Match All</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the containment reference list '<em>Match All</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionDefinition#getMatchAll()
	 * @see #getConditionDefinition()
	 * @generated
	 */
	EReference getConditionDefinition_MatchAll();

	/**
	 * Returns the meta object for the containment reference list '{@link org.eclipse.fennec.conditions.ConditionDefinition#getMatchNone <em>Match None</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the containment reference list '<em>Match None</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionDefinition#getMatchNone()
	 * @see #getConditionDefinition()
	 * @generated
	 */
	EReference getConditionDefinition_MatchNone();

	/**
	 * Returns the meta object for the containment reference list '{@link org.eclipse.fennec.conditions.ConditionDefinition#getExpressions <em>Expressions</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the containment reference list '<em>Expressions</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionDefinition#getExpressions()
	 * @see #getConditionDefinition()
	 * @generated
	 */
	EReference getConditionDefinition_Expressions();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionDefinition#getHoldSeconds <em>Hold Seconds</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Hold Seconds</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionDefinition#getHoldSeconds()
	 * @see #getConditionDefinition()
	 * @generated
	 */
	EAttribute getConditionDefinition_HoldSeconds();

	/**
	 * Returns the meta object for the containment reference list '{@link org.eclipse.fennec.conditions.ConditionDefinition#getReports <em>Reports</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the containment reference list '<em>Reports</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionDefinition#getReports()
	 * @see #getConditionDefinition()
	 * @generated
	 */
	EReference getConditionDefinition_Reports();

	/**
	 * Returns the meta object for the containment reference list '{@link org.eclipse.fennec.conditions.ConditionDefinition#getConditions <em>Conditions</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the containment reference list '<em>Conditions</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionDefinition#getConditions()
	 * @see #getConditionDefinition()
	 * @generated
	 */
	EReference getConditionDefinition_Conditions();

	/**
	 * Returns the meta object for class '{@link org.eclipse.fennec.conditions.ConditionProperty <em>Condition Property</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for class '<em>Condition Property</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionProperty
	 * @generated
	 */
	EClass getConditionProperty();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionProperty#getName <em>Name</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Name</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionProperty#getName()
	 * @see #getConditionProperty()
	 * @generated
	 */
	EAttribute getConditionProperty_Name();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionProperty#getValue <em>Value</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Value</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionProperty#getValue()
	 * @see #getConditionProperty()
	 * @generated
	 */
	EAttribute getConditionProperty_Value();

	/**
	 * Returns the meta object for class '{@link org.eclipse.fennec.conditions.ServiceMatch <em>Service Match</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for class '<em>Service Match</em>'.
	 * @see org.eclipse.fennec.conditions.ServiceMatch
	 * @generated
	 */
	EClass getServiceMatch();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ServiceMatch#getContract <em>Contract</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Contract</em>'.
	 * @see org.eclipse.fennec.conditions.ServiceMatch#getContract()
	 * @see #getServiceMatch()
	 * @generated
	 */
	EAttribute getServiceMatch_Contract();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ServiceMatch#getFilter <em>Filter</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Filter</em>'.
	 * @see org.eclipse.fennec.conditions.ServiceMatch#getFilter()
	 * @see #getServiceMatch()
	 * @generated
	 */
	EAttribute getServiceMatch_Filter();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ServiceMatch#getMinimum <em>Minimum</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Minimum</em>'.
	 * @see org.eclipse.fennec.conditions.ServiceMatch#getMinimum()
	 * @see #getServiceMatch()
	 * @generated
	 */
	EAttribute getServiceMatch_Minimum();

	/**
	 * Returns the meta object for class '{@link org.eclipse.fennec.conditions.ConditionExpression <em>Condition Expression</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for class '<em>Condition Expression</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionExpression
	 * @generated
	 */
	EClass getConditionExpression();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionExpression#getName <em>Name</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Name</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionExpression#getName()
	 * @see #getConditionExpression()
	 * @generated
	 */
	EAttribute getConditionExpression_Name();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionExpression#getExpression <em>Expression</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Expression</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionExpression#getExpression()
	 * @see #getConditionExpression()
	 * @generated
	 */
	EAttribute getConditionExpression_Expression();

	/**
	 * Returns the meta object for class '{@link org.eclipse.fennec.conditions.ExpectedReport <em>Expected Report</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for class '<em>Expected Report</em>'.
	 * @see org.eclipse.fennec.conditions.ExpectedReport
	 * @generated
	 */
	EClass getExpectedReport();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ExpectedReport#getName <em>Name</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Name</em>'.
	 * @see org.eclipse.fennec.conditions.ExpectedReport#getName()
	 * @see #getExpectedReport()
	 * @generated
	 */
	EAttribute getExpectedReport_Name();

	/**
	 * Returns the meta object for the containment reference list '{@link org.eclipse.fennec.conditions.ExpectedReport#getReporters <em>Reporters</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the containment reference list '<em>Reporters</em>'.
	 * @see org.eclipse.fennec.conditions.ExpectedReport#getReporters()
	 * @see #getExpectedReport()
	 * @generated
	 */
	EReference getExpectedReport_Reporters();

	/**
	 * Returns the meta object for class '{@link org.eclipse.fennec.conditions.ExpectedCondition <em>Expected Condition</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for class '<em>Expected Condition</em>'.
	 * @see org.eclipse.fennec.conditions.ExpectedCondition
	 * @generated
	 */
	EClass getExpectedCondition();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ExpectedCondition#getId <em>Id</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Id</em>'.
	 * @see org.eclipse.fennec.conditions.ExpectedCondition#getId()
	 * @see #getExpectedCondition()
	 * @generated
	 */
	EAttribute getExpectedCondition_Id();

	/**
	 * Returns the meta object for class '{@link org.eclipse.fennec.conditions.Reporter <em>Reporter</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for class '<em>Reporter</em>'.
	 * @see org.eclipse.fennec.conditions.Reporter
	 * @generated
	 */
	EClass getReporter();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.Reporter#getSubject <em>Subject</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Subject</em>'.
	 * @see org.eclipse.fennec.conditions.Reporter#getSubject()
	 * @see #getReporter()
	 * @generated
	 */
	EAttribute getReporter_Subject();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.Reporter#getIssuer <em>Issuer</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Issuer</em>'.
	 * @see org.eclipse.fennec.conditions.Reporter#getIssuer()
	 * @see #getReporter()
	 * @generated
	 */
	EAttribute getReporter_Issuer();

	/**
	 * Returns the meta object for class '{@link org.eclipse.fennec.conditions.ConditionReport <em>Condition Report</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for class '<em>Condition Report</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionReport
	 * @generated
	 */
	EClass getConditionReport();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionReport#getName <em>Name</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Name</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionReport#getName()
	 * @see #getConditionReport()
	 * @generated
	 */
	EAttribute getConditionReport_Name();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionReport#isFulfilled <em>Fulfilled</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Fulfilled</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionReport#isFulfilled()
	 * @see #getConditionReport()
	 * @generated
	 */
	EAttribute getConditionReport_Fulfilled();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionReport#getReason <em>Reason</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Reason</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionReport#getReason()
	 * @see #getConditionReport()
	 * @generated
	 */
	EAttribute getConditionReport_Reason();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionReport#getValidSeconds <em>Valid Seconds</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Valid Seconds</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionReport#getValidSeconds()
	 * @see #getConditionReport()
	 * @generated
	 */
	EAttribute getConditionReport_ValidSeconds();

	/**
	 * Returns the meta object for class '{@link org.eclipse.fennec.conditions.ConditionState <em>Condition State</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for class '<em>Condition State</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState
	 * @generated
	 */
	EClass getConditionState();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionState#getConditionId <em>Condition Id</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Condition Id</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#getConditionId()
	 * @see #getConditionState()
	 * @generated
	 */
	EAttribute getConditionState_ConditionId();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionState#isSatisfied <em>Satisfied</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Satisfied</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#isSatisfied()
	 * @see #getConditionState()
	 * @generated
	 */
	EAttribute getConditionState_Satisfied();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionState#getSince <em>Since</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Since</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#getSince()
	 * @see #getConditionState()
	 * @generated
	 */
	EAttribute getConditionState_Since();

	/**
	 * Returns the meta object for the containment reference list '{@link org.eclipse.fennec.conditions.ConditionState#getMatchAll <em>Match All</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the containment reference list '<em>Match All</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#getMatchAll()
	 * @see #getConditionState()
	 * @generated
	 */
	EReference getConditionState_MatchAll();

	/**
	 * Returns the meta object for the containment reference list '{@link org.eclipse.fennec.conditions.ConditionState#getMatchNone <em>Match None</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the containment reference list '<em>Match None</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#getMatchNone()
	 * @see #getConditionState()
	 * @generated
	 */
	EReference getConditionState_MatchNone();

	/**
	 * Returns the meta object for the containment reference list '{@link org.eclipse.fennec.conditions.ConditionState#getExpressions <em>Expressions</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the containment reference list '<em>Expressions</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#getExpressions()
	 * @see #getConditionState()
	 * @generated
	 */
	EReference getConditionState_Expressions();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionState#getRevision <em>Revision</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Revision</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#getRevision()
	 * @see #getConditionState()
	 * @generated
	 */
	EAttribute getConditionState_Revision();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionState#isRemoved <em>Removed</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Removed</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#isRemoved()
	 * @see #getConditionState()
	 * @generated
	 */
	EAttribute getConditionState_Removed();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionState#getFingerprint <em>Fingerprint</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Fingerprint</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#getFingerprint()
	 * @see #getConditionState()
	 * @generated
	 */
	EAttribute getConditionState_Fingerprint();

	/**
	 * Returns the meta object for the containment reference list '{@link org.eclipse.fennec.conditions.ConditionState#getReports <em>Reports</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the containment reference list '<em>Reports</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#getReports()
	 * @see #getConditionState()
	 * @generated
	 */
	EReference getConditionState_Reports();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionState#isKnown <em>Known</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Known</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#isKnown()
	 * @see #getConditionState()
	 * @generated
	 */
	EAttribute getConditionState_Known();

	/**
	 * Returns the meta object for the containment reference list '{@link org.eclipse.fennec.conditions.ConditionState#getConditions <em>Conditions</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the containment reference list '<em>Conditions</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#getConditions()
	 * @see #getConditionState()
	 * @generated
	 */
	EReference getConditionState_Conditions();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionState#isGiven <em>Given</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Given</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#isGiven()
	 * @see #getConditionState()
	 * @generated
	 */
	EAttribute getConditionState_Given();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ConditionState#getProblem <em>Problem</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Problem</em>'.
	 * @see org.eclipse.fennec.conditions.ConditionState#getProblem()
	 * @see #getConditionState()
	 * @generated
	 */
	EAttribute getConditionState_Problem();

	/**
	 * Returns the meta object for class '{@link org.eclipse.fennec.conditions.MatchState <em>Match State</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for class '<em>Match State</em>'.
	 * @see org.eclipse.fennec.conditions.MatchState
	 * @generated
	 */
	EClass getMatchState();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.MatchState#getContract <em>Contract</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Contract</em>'.
	 * @see org.eclipse.fennec.conditions.MatchState#getContract()
	 * @see #getMatchState()
	 * @generated
	 */
	EAttribute getMatchState_Contract();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.MatchState#getFilter <em>Filter</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Filter</em>'.
	 * @see org.eclipse.fennec.conditions.MatchState#getFilter()
	 * @see #getMatchState()
	 * @generated
	 */
	EAttribute getMatchState_Filter();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.MatchState#getMinimum <em>Minimum</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Minimum</em>'.
	 * @see org.eclipse.fennec.conditions.MatchState#getMinimum()
	 * @see #getMatchState()
	 * @generated
	 */
	EAttribute getMatchState_Minimum();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.MatchState#getFound <em>Found</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Found</em>'.
	 * @see org.eclipse.fennec.conditions.MatchState#getFound()
	 * @see #getMatchState()
	 * @generated
	 */
	EAttribute getMatchState_Found();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.MatchState#isFulfilled <em>Fulfilled</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Fulfilled</em>'.
	 * @see org.eclipse.fennec.conditions.MatchState#isFulfilled()
	 * @see #getMatchState()
	 * @generated
	 */
	EAttribute getMatchState_Fulfilled();

	/**
	 * Returns the meta object for class '{@link org.eclipse.fennec.conditions.ExpressionState <em>Expression State</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for class '<em>Expression State</em>'.
	 * @see org.eclipse.fennec.conditions.ExpressionState
	 * @generated
	 */
	EClass getExpressionState();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ExpressionState#getName <em>Name</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Name</em>'.
	 * @see org.eclipse.fennec.conditions.ExpressionState#getName()
	 * @see #getExpressionState()
	 * @generated
	 */
	EAttribute getExpressionState_Name();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ExpressionState#isFulfilled <em>Fulfilled</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Fulfilled</em>'.
	 * @see org.eclipse.fennec.conditions.ExpressionState#isFulfilled()
	 * @see #getExpressionState()
	 * @generated
	 */
	EAttribute getExpressionState_Fulfilled();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ExpressionState#getProblem <em>Problem</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Problem</em>'.
	 * @see org.eclipse.fennec.conditions.ExpressionState#getProblem()
	 * @see #getExpressionState()
	 * @generated
	 */
	EAttribute getExpressionState_Problem();

	/**
	 * Returns the meta object for class '{@link org.eclipse.fennec.conditions.ReportState <em>Report State</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for class '<em>Report State</em>'.
	 * @see org.eclipse.fennec.conditions.ReportState
	 * @generated
	 */
	EClass getReportState();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ReportState#getName <em>Name</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Name</em>'.
	 * @see org.eclipse.fennec.conditions.ReportState#getName()
	 * @see #getReportState()
	 * @generated
	 */
	EAttribute getReportState_Name();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ReportState#isFulfilled <em>Fulfilled</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Fulfilled</em>'.
	 * @see org.eclipse.fennec.conditions.ReportState#isFulfilled()
	 * @see #getReportState()
	 * @generated
	 */
	EAttribute getReportState_Fulfilled();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ReportState#getSince <em>Since</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Since</em>'.
	 * @see org.eclipse.fennec.conditions.ReportState#getSince()
	 * @see #getReportState()
	 * @generated
	 */
	EAttribute getReportState_Since();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ReportState#getReason <em>Reason</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Reason</em>'.
	 * @see org.eclipse.fennec.conditions.ReportState#getReason()
	 * @see #getReportState()
	 * @generated
	 */
	EAttribute getReportState_Reason();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ReportState#getSubject <em>Subject</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Subject</em>'.
	 * @see org.eclipse.fennec.conditions.ReportState#getSubject()
	 * @see #getReportState()
	 * @generated
	 */
	EAttribute getReportState_Subject();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ReportState#getIssuer <em>Issuer</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Issuer</em>'.
	 * @see org.eclipse.fennec.conditions.ReportState#getIssuer()
	 * @see #getReportState()
	 * @generated
	 */
	EAttribute getReportState_Issuer();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ReportState#getProblem <em>Problem</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Problem</em>'.
	 * @see org.eclipse.fennec.conditions.ReportState#getProblem()
	 * @see #getReportState()
	 * @generated
	 */
	EAttribute getReportState_Problem();

	/**
	 * Returns the meta object for class '{@link org.eclipse.fennec.conditions.ExpectedConditionState <em>Expected Condition State</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for class '<em>Expected Condition State</em>'.
	 * @see org.eclipse.fennec.conditions.ExpectedConditionState
	 * @generated
	 */
	EClass getExpectedConditionState();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ExpectedConditionState#getId <em>Id</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Id</em>'.
	 * @see org.eclipse.fennec.conditions.ExpectedConditionState#getId()
	 * @see #getExpectedConditionState()
	 * @generated
	 */
	EAttribute getExpectedConditionState_Id();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ExpectedConditionState#isFulfilled <em>Fulfilled</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Fulfilled</em>'.
	 * @see org.eclipse.fennec.conditions.ExpectedConditionState#isFulfilled()
	 * @see #getExpectedConditionState()
	 * @generated
	 */
	EAttribute getExpectedConditionState_Fulfilled();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ExpectedConditionState#isRegistered <em>Registered</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Registered</em>'.
	 * @see org.eclipse.fennec.conditions.ExpectedConditionState#isRegistered()
	 * @see #getExpectedConditionState()
	 * @generated
	 */
	EAttribute getExpectedConditionState_Registered();

	/**
	 * Returns the meta object for the attribute '{@link org.eclipse.fennec.conditions.ExpectedConditionState#isKnown <em>Known</em>}'.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the meta object for the attribute '<em>Known</em>'.
	 * @see org.eclipse.fennec.conditions.ExpectedConditionState#isKnown()
	 * @see #getExpectedConditionState()
	 * @generated
	 */
	EAttribute getExpectedConditionState_Known();

	/**
	 * Returns the factory that creates the instances of the model.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @return the factory that creates the instances of the model.
	 * @generated
	 */
	ConditionsFactory getConditionsFactory();

	/**
	 * <!-- begin-user-doc -->
	 * Defines literals for the meta objects that represent
	 * <ul>
	 *   <li>each class,</li>
	 *   <li>each feature of each class,</li>
	 *   <li>each operation of each class,</li>
	 *   <li>each enum,</li>
	 *   <li>and each data type</li>
	 * </ul>
	 * <!-- end-user-doc -->
	 * @generated
	 */
	interface Literals {
		/**
		 * The meta object literal for the '{@link org.eclipse.fennec.conditions.impl.ConditionDefinitionImpl <em>Condition Definition</em>}' class.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @see org.eclipse.fennec.conditions.impl.ConditionDefinitionImpl
		 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getConditionDefinition()
		 * @generated
		 */
		EClass CONDITION_DEFINITION = eINSTANCE.getConditionDefinition();

		/**
		 * The meta object literal for the '<em><b>Id</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_DEFINITION__ID = eINSTANCE.getConditionDefinition_Id();

		/**
		 * The meta object literal for the '<em><b>Description</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_DEFINITION__DESCRIPTION = eINSTANCE.getConditionDefinition_Description();

		/**
		 * The meta object literal for the '<em><b>Properties</b></em>' containment reference list feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EReference CONDITION_DEFINITION__PROPERTIES = eINSTANCE.getConditionDefinition_Properties();

		/**
		 * The meta object literal for the '<em><b>Match All</b></em>' containment reference list feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EReference CONDITION_DEFINITION__MATCH_ALL = eINSTANCE.getConditionDefinition_MatchAll();

		/**
		 * The meta object literal for the '<em><b>Match None</b></em>' containment reference list feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EReference CONDITION_DEFINITION__MATCH_NONE = eINSTANCE.getConditionDefinition_MatchNone();

		/**
		 * The meta object literal for the '<em><b>Expressions</b></em>' containment reference list feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EReference CONDITION_DEFINITION__EXPRESSIONS = eINSTANCE.getConditionDefinition_Expressions();

		/**
		 * The meta object literal for the '<em><b>Hold Seconds</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_DEFINITION__HOLD_SECONDS = eINSTANCE.getConditionDefinition_HoldSeconds();

		/**
		 * The meta object literal for the '<em><b>Reports</b></em>' containment reference list feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EReference CONDITION_DEFINITION__REPORTS = eINSTANCE.getConditionDefinition_Reports();

		/**
		 * The meta object literal for the '<em><b>Conditions</b></em>' containment reference list feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EReference CONDITION_DEFINITION__CONDITIONS = eINSTANCE.getConditionDefinition_Conditions();

		/**
		 * The meta object literal for the '{@link org.eclipse.fennec.conditions.impl.ConditionPropertyImpl <em>Condition Property</em>}' class.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @see org.eclipse.fennec.conditions.impl.ConditionPropertyImpl
		 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getConditionProperty()
		 * @generated
		 */
		EClass CONDITION_PROPERTY = eINSTANCE.getConditionProperty();

		/**
		 * The meta object literal for the '<em><b>Name</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_PROPERTY__NAME = eINSTANCE.getConditionProperty_Name();

		/**
		 * The meta object literal for the '<em><b>Value</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_PROPERTY__VALUE = eINSTANCE.getConditionProperty_Value();

		/**
		 * The meta object literal for the '{@link org.eclipse.fennec.conditions.impl.ServiceMatchImpl <em>Service Match</em>}' class.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @see org.eclipse.fennec.conditions.impl.ServiceMatchImpl
		 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getServiceMatch()
		 * @generated
		 */
		EClass SERVICE_MATCH = eINSTANCE.getServiceMatch();

		/**
		 * The meta object literal for the '<em><b>Contract</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute SERVICE_MATCH__CONTRACT = eINSTANCE.getServiceMatch_Contract();

		/**
		 * The meta object literal for the '<em><b>Filter</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute SERVICE_MATCH__FILTER = eINSTANCE.getServiceMatch_Filter();

		/**
		 * The meta object literal for the '<em><b>Minimum</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute SERVICE_MATCH__MINIMUM = eINSTANCE.getServiceMatch_Minimum();

		/**
		 * The meta object literal for the '{@link org.eclipse.fennec.conditions.impl.ConditionExpressionImpl <em>Condition Expression</em>}' class.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @see org.eclipse.fennec.conditions.impl.ConditionExpressionImpl
		 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getConditionExpression()
		 * @generated
		 */
		EClass CONDITION_EXPRESSION = eINSTANCE.getConditionExpression();

		/**
		 * The meta object literal for the '<em><b>Name</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_EXPRESSION__NAME = eINSTANCE.getConditionExpression_Name();

		/**
		 * The meta object literal for the '<em><b>Expression</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_EXPRESSION__EXPRESSION = eINSTANCE.getConditionExpression_Expression();

		/**
		 * The meta object literal for the '{@link org.eclipse.fennec.conditions.impl.ExpectedReportImpl <em>Expected Report</em>}' class.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @see org.eclipse.fennec.conditions.impl.ExpectedReportImpl
		 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getExpectedReport()
		 * @generated
		 */
		EClass EXPECTED_REPORT = eINSTANCE.getExpectedReport();

		/**
		 * The meta object literal for the '<em><b>Name</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute EXPECTED_REPORT__NAME = eINSTANCE.getExpectedReport_Name();

		/**
		 * The meta object literal for the '<em><b>Reporters</b></em>' containment reference list feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EReference EXPECTED_REPORT__REPORTERS = eINSTANCE.getExpectedReport_Reporters();

		/**
		 * The meta object literal for the '{@link org.eclipse.fennec.conditions.impl.ExpectedConditionImpl <em>Expected Condition</em>}' class.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @see org.eclipse.fennec.conditions.impl.ExpectedConditionImpl
		 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getExpectedCondition()
		 * @generated
		 */
		EClass EXPECTED_CONDITION = eINSTANCE.getExpectedCondition();

		/**
		 * The meta object literal for the '<em><b>Id</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute EXPECTED_CONDITION__ID = eINSTANCE.getExpectedCondition_Id();

		/**
		 * The meta object literal for the '{@link org.eclipse.fennec.conditions.impl.ReporterImpl <em>Reporter</em>}' class.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @see org.eclipse.fennec.conditions.impl.ReporterImpl
		 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getReporter()
		 * @generated
		 */
		EClass REPORTER = eINSTANCE.getReporter();

		/**
		 * The meta object literal for the '<em><b>Subject</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute REPORTER__SUBJECT = eINSTANCE.getReporter_Subject();

		/**
		 * The meta object literal for the '<em><b>Issuer</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute REPORTER__ISSUER = eINSTANCE.getReporter_Issuer();

		/**
		 * The meta object literal for the '{@link org.eclipse.fennec.conditions.impl.ConditionReportImpl <em>Condition Report</em>}' class.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @see org.eclipse.fennec.conditions.impl.ConditionReportImpl
		 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getConditionReport()
		 * @generated
		 */
		EClass CONDITION_REPORT = eINSTANCE.getConditionReport();

		/**
		 * The meta object literal for the '<em><b>Name</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_REPORT__NAME = eINSTANCE.getConditionReport_Name();

		/**
		 * The meta object literal for the '<em><b>Fulfilled</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_REPORT__FULFILLED = eINSTANCE.getConditionReport_Fulfilled();

		/**
		 * The meta object literal for the '<em><b>Reason</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_REPORT__REASON = eINSTANCE.getConditionReport_Reason();

		/**
		 * The meta object literal for the '<em><b>Valid Seconds</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_REPORT__VALID_SECONDS = eINSTANCE.getConditionReport_ValidSeconds();

		/**
		 * The meta object literal for the '{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl <em>Condition State</em>}' class.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @see org.eclipse.fennec.conditions.impl.ConditionStateImpl
		 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getConditionState()
		 * @generated
		 */
		EClass CONDITION_STATE = eINSTANCE.getConditionState();

		/**
		 * The meta object literal for the '<em><b>Condition Id</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_STATE__CONDITION_ID = eINSTANCE.getConditionState_ConditionId();

		/**
		 * The meta object literal for the '<em><b>Satisfied</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_STATE__SATISFIED = eINSTANCE.getConditionState_Satisfied();

		/**
		 * The meta object literal for the '<em><b>Since</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_STATE__SINCE = eINSTANCE.getConditionState_Since();

		/**
		 * The meta object literal for the '<em><b>Match All</b></em>' containment reference list feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EReference CONDITION_STATE__MATCH_ALL = eINSTANCE.getConditionState_MatchAll();

		/**
		 * The meta object literal for the '<em><b>Match None</b></em>' containment reference list feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EReference CONDITION_STATE__MATCH_NONE = eINSTANCE.getConditionState_MatchNone();

		/**
		 * The meta object literal for the '<em><b>Expressions</b></em>' containment reference list feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EReference CONDITION_STATE__EXPRESSIONS = eINSTANCE.getConditionState_Expressions();

		/**
		 * The meta object literal for the '<em><b>Revision</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_STATE__REVISION = eINSTANCE.getConditionState_Revision();

		/**
		 * The meta object literal for the '<em><b>Removed</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_STATE__REMOVED = eINSTANCE.getConditionState_Removed();

		/**
		 * The meta object literal for the '<em><b>Fingerprint</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_STATE__FINGERPRINT = eINSTANCE.getConditionState_Fingerprint();

		/**
		 * The meta object literal for the '<em><b>Reports</b></em>' containment reference list feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EReference CONDITION_STATE__REPORTS = eINSTANCE.getConditionState_Reports();

		/**
		 * The meta object literal for the '<em><b>Known</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_STATE__KNOWN = eINSTANCE.getConditionState_Known();

		/**
		 * The meta object literal for the '<em><b>Conditions</b></em>' containment reference list feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EReference CONDITION_STATE__CONDITIONS = eINSTANCE.getConditionState_Conditions();

		/**
		 * The meta object literal for the '<em><b>Given</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_STATE__GIVEN = eINSTANCE.getConditionState_Given();

		/**
		 * The meta object literal for the '<em><b>Problem</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute CONDITION_STATE__PROBLEM = eINSTANCE.getConditionState_Problem();

		/**
		 * The meta object literal for the '{@link org.eclipse.fennec.conditions.impl.MatchStateImpl <em>Match State</em>}' class.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @see org.eclipse.fennec.conditions.impl.MatchStateImpl
		 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getMatchState()
		 * @generated
		 */
		EClass MATCH_STATE = eINSTANCE.getMatchState();

		/**
		 * The meta object literal for the '<em><b>Contract</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute MATCH_STATE__CONTRACT = eINSTANCE.getMatchState_Contract();

		/**
		 * The meta object literal for the '<em><b>Filter</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute MATCH_STATE__FILTER = eINSTANCE.getMatchState_Filter();

		/**
		 * The meta object literal for the '<em><b>Minimum</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute MATCH_STATE__MINIMUM = eINSTANCE.getMatchState_Minimum();

		/**
		 * The meta object literal for the '<em><b>Found</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute MATCH_STATE__FOUND = eINSTANCE.getMatchState_Found();

		/**
		 * The meta object literal for the '<em><b>Fulfilled</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute MATCH_STATE__FULFILLED = eINSTANCE.getMatchState_Fulfilled();

		/**
		 * The meta object literal for the '{@link org.eclipse.fennec.conditions.impl.ExpressionStateImpl <em>Expression State</em>}' class.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @see org.eclipse.fennec.conditions.impl.ExpressionStateImpl
		 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getExpressionState()
		 * @generated
		 */
		EClass EXPRESSION_STATE = eINSTANCE.getExpressionState();

		/**
		 * The meta object literal for the '<em><b>Name</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute EXPRESSION_STATE__NAME = eINSTANCE.getExpressionState_Name();

		/**
		 * The meta object literal for the '<em><b>Fulfilled</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute EXPRESSION_STATE__FULFILLED = eINSTANCE.getExpressionState_Fulfilled();

		/**
		 * The meta object literal for the '<em><b>Problem</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute EXPRESSION_STATE__PROBLEM = eINSTANCE.getExpressionState_Problem();

		/**
		 * The meta object literal for the '{@link org.eclipse.fennec.conditions.impl.ReportStateImpl <em>Report State</em>}' class.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @see org.eclipse.fennec.conditions.impl.ReportStateImpl
		 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getReportState()
		 * @generated
		 */
		EClass REPORT_STATE = eINSTANCE.getReportState();

		/**
		 * The meta object literal for the '<em><b>Name</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute REPORT_STATE__NAME = eINSTANCE.getReportState_Name();

		/**
		 * The meta object literal for the '<em><b>Fulfilled</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute REPORT_STATE__FULFILLED = eINSTANCE.getReportState_Fulfilled();

		/**
		 * The meta object literal for the '<em><b>Since</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute REPORT_STATE__SINCE = eINSTANCE.getReportState_Since();

		/**
		 * The meta object literal for the '<em><b>Reason</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute REPORT_STATE__REASON = eINSTANCE.getReportState_Reason();

		/**
		 * The meta object literal for the '<em><b>Subject</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute REPORT_STATE__SUBJECT = eINSTANCE.getReportState_Subject();

		/**
		 * The meta object literal for the '<em><b>Issuer</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute REPORT_STATE__ISSUER = eINSTANCE.getReportState_Issuer();

		/**
		 * The meta object literal for the '<em><b>Problem</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute REPORT_STATE__PROBLEM = eINSTANCE.getReportState_Problem();

		/**
		 * The meta object literal for the '{@link org.eclipse.fennec.conditions.impl.ExpectedConditionStateImpl <em>Expected Condition State</em>}' class.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @see org.eclipse.fennec.conditions.impl.ExpectedConditionStateImpl
		 * @see org.eclipse.fennec.conditions.impl.ConditionsPackageImpl#getExpectedConditionState()
		 * @generated
		 */
		EClass EXPECTED_CONDITION_STATE = eINSTANCE.getExpectedConditionState();

		/**
		 * The meta object literal for the '<em><b>Id</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute EXPECTED_CONDITION_STATE__ID = eINSTANCE.getExpectedConditionState_Id();

		/**
		 * The meta object literal for the '<em><b>Fulfilled</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute EXPECTED_CONDITION_STATE__FULFILLED = eINSTANCE.getExpectedConditionState_Fulfilled();

		/**
		 * The meta object literal for the '<em><b>Registered</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute EXPECTED_CONDITION_STATE__REGISTERED = eINSTANCE.getExpectedConditionState_Registered();

		/**
		 * The meta object literal for the '<em><b>Known</b></em>' attribute feature.
		 * <!-- begin-user-doc -->
		 * <!-- end-user-doc -->
		 * @generated
		 */
		EAttribute EXPECTED_CONDITION_STATE__KNOWN = eINSTANCE.getExpectedConditionState_Known();

	}

} //ConditionsPackage
