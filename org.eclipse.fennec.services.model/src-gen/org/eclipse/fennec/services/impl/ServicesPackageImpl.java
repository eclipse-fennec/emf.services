/**
 */
package org.eclipse.fennec.services.impl;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EOperation;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EValidator;

import org.eclipse.emf.ecore.impl.EPackageImpl;

import org.eclipse.fennec.services.ApiKeyLocation;
import org.eclipse.fennec.services.ApiKeyScheme;
import org.eclipse.fennec.services.ApiType;
import org.eclipse.fennec.services.Argument;
import org.eclipse.fennec.services.BearerTokenScheme;
import org.eclipse.fennec.services.BoolProperty;
import org.eclipse.fennec.services.Capability;
import org.eclipse.fennec.services.CatalogStatus;
import org.eclipse.fennec.services.CollectionSizeConstraint;
import org.eclipse.fennec.services.CollectionType;
import org.eclipse.fennec.services.ComponentConfiguration;
import org.eclipse.fennec.services.ComponentDescription;
import org.eclipse.fennec.services.ComponentReference;
import org.eclipse.fennec.services.ComponentState;
import org.eclipse.fennec.services.ConfigurationPolicy;
import org.eclipse.fennec.services.ConnectionScheme;
import org.eclipse.fennec.services.ConnectionState;
import org.eclipse.fennec.services.ConsumerCapability;
import org.eclipse.fennec.services.ConsumerSession;
import org.eclipse.fennec.services.Delivery;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.DiscoveryHook;
import org.eclipse.fennec.services.DistributionHook;
import org.eclipse.fennec.services.DoubleProperty;
import org.eclipse.fennec.services.EObjectListProperty;
import org.eclipse.fennec.services.EObjectProperty;
import org.eclipse.fennec.services.EnumerationConstraint;
import org.eclipse.fennec.services.ExpressionConstraint;
import org.eclipse.fennec.services.ExpressionLanguage;
import org.eclipse.fennec.services.FieldOption;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.FloatProperty;
import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.IntProperty;
import org.eclipse.fennec.services.Invariant;
import org.eclipse.fennec.services.JavaBinding;
import org.eclipse.fennec.services.LanguageBinding;
import org.eclipse.fennec.services.LifecycleHook;
import org.eclipse.fennec.services.LifecycleHookKind;
import org.eclipse.fennec.services.LocalServiceRegistry;
import org.eclipse.fennec.services.LongProperty;
import org.eclipse.fennec.services.MessagingFlavor;
import org.eclipse.fennec.services.MessagingOperationFlavor;
import org.eclipse.fennec.services.MessagingQos;
import org.eclipse.fennec.services.ModelReference;
import org.eclipse.fennec.services.MutualTlsScheme;
import org.eclipse.fennec.services.NamedElement;
import org.eclipse.fennec.services.NumericRangeConstraint;
import org.eclipse.fennec.services.OverflowPolicy;
import org.eclipse.fennec.services.PackageMapping;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.ParameterBinding;
import org.eclipse.fennec.services.ParameterConstraint;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.PublishHook;
import org.eclipse.fennec.services.PythonBinding;
import org.eclipse.fennec.services.ReferenceBinding;
import org.eclipse.fennec.services.ReferenceBindingKind;
import org.eclipse.fennec.services.ReferenceCardinality;
import org.eclipse.fennec.services.ReferencePolicy;
import org.eclipse.fennec.services.ReferencePolicyOption;
import org.eclipse.fennec.services.RegistryKind;
import org.eclipse.fennec.services.RemoteServiceRegistry;
import org.eclipse.fennec.services.RequiredConstraint;
import org.eclipse.fennec.services.Requirement;
import org.eclipse.fennec.services.RestExceptionBinding;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.RestParameterBinding;
import org.eclipse.fennec.services.SatisfiedReference;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.SecurityScheme;
import org.eclipse.fennec.services.SecuritySchemeKind;
import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.ServiceEventType;
import org.eclipse.fennec.services.ServiceException;
import org.eclipse.fennec.services.ServiceFlavor;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceInvocation;
import org.eclipse.fennec.services.ServiceInvocationResult;
import org.eclipse.fennec.services.ServiceListener;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServiceOperationFlavor;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.ServiceRegistration;
import org.eclipse.fennec.services.ServiceRegistry;
import org.eclipse.fennec.services.ServiceScope;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.ShortProperty;
import org.eclipse.fennec.services.StringListProperty;
import org.eclipse.fennec.services.StringPatternConstraint;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.TypeMapping;
import org.eclipse.fennec.services.TypeScriptBinding;
import org.eclipse.fennec.services.UnsatisfiedReference;
import org.eclipse.fennec.services.UpdatePolicy;
import org.eclipse.fennec.services.ValueListProperty;
import org.eclipse.fennec.services.VersionedElement;

import org.eclipse.fennec.services.util.ServicesValidator;

/**
 * <!-- begin-user-doc -->
 * An implementation of the model <b>Package</b>.
 * <!-- end-user-doc -->
 * @generated
 */
public class ServicesPackageImpl extends EPackageImpl implements ServicesPackage {
	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass namedElementEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass versionedElementEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass propertyEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass stringPropertyEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass intPropertyEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass longPropertyEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass doublePropertyEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass floatPropertyEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass shortPropertyEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass boolPropertyEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass stringListPropertyEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass eObjectPropertyEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass eObjectListPropertyEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass valueListPropertyEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceOperationEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass parameterEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass parameterConstraintEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass requiredConstraintEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass numericRangeConstraintEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass stringPatternConstraintEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass enumerationConstraintEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass expressionConstraintEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass invariantEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass collectionSizeConstraintEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceExceptionEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceInterfaceEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass modelReferenceEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass lifecycleHookEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass referenceBindingEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass componentReferenceEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass componentDescriptionEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceProviderEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceImplementationEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceFlavorEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass restFlavorEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass messagingFlavorEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceOperationFlavorEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass restOperationFlavorEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass restParameterBindingEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass restExceptionBindingEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass messagingOperationFlavorEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass securityRequirementEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass securitySchemeEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass bearerTokenSchemeEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass mutualTlsSchemeEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass connectionSchemeEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass apiKeySchemeEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass principalEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceReferenceEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceRegistrationEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass consumerSessionEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass componentConfigurationEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass satisfiedReferenceEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass unsatisfiedReferenceEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass diagnosticEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceEventEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceListenerEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceRegistryEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass localServiceRegistryEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass remoteServiceRegistryEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass capabilityEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass requirementEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass consumerCapabilityEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass publishHookEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass discoveryHookEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass distributionHookEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass languageBindingEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass typeMappingEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass packageMappingEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass javaBindingEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass typeScriptBindingEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass pythonBindingEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass argumentEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceInvocationEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EClass serviceInvocationResultEClass = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum serviceScopeEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum referenceCardinalityEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum referencePolicyEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum referencePolicyOptionEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum configurationPolicyEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum componentStateEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum serviceEventTypeEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum fieldOptionEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum collectionTypeEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum lifecycleHookKindEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum referenceBindingKindEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum diagnosticSeverityEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum flavorKindEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum httpMethodEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum parameterBindingEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum deliveryEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum overflowPolicyEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum messagingQosEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum registryKindEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum expressionLanguageEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum catalogStatusEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum updatePolicyEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum connectionStateEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum securitySchemeKindEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum apiKeyLocationEEnum = null;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	private EEnum apiTypeEEnum = null;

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
	 * @see org.eclipse.fennec.services.ServicesPackage#eNS_URI
	 * @see #init()
	 * @generated
	 */
	private ServicesPackageImpl() {
		super(eNS_URI, ServicesFactory.eINSTANCE);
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
	 * <p>This method is used to initialize {@link ServicesPackage#eINSTANCE} when that field is accessed.
	 * Clients should not invoke it directly. Instead, they should simply access that field to obtain the package.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #eNS_URI
	 * @see #createPackageContents()
	 * @see #initializePackageContents()
	 * @generated
	 */
	public static ServicesPackage init() {
		if (isInited) return (ServicesPackage)EPackage.Registry.INSTANCE.getEPackage(ServicesPackage.eNS_URI);

		// Obtain or create and register package
		Object registeredServicesPackage = EPackage.Registry.INSTANCE.get(eNS_URI);
		ServicesPackageImpl theServicesPackage = registeredServicesPackage instanceof ServicesPackageImpl ? (ServicesPackageImpl)registeredServicesPackage : new ServicesPackageImpl();

		isInited = true;

		// Create package meta-data objects
		theServicesPackage.createPackageContents();

		// Initialize created meta-data
		theServicesPackage.initializePackageContents();

		// Register package validator
		EValidator.Registry.INSTANCE.put
			(theServicesPackage,
			 new EValidator.Descriptor() {
				 @Override
				 public EValidator getEValidator() {
					 return ServicesValidator.INSTANCE;
				 }
			 });

		// Mark meta-data to indicate it can't be changed
		theServicesPackage.freeze();

		// Update the registry and return the package
		EPackage.Registry.INSTANCE.put(ServicesPackage.eNS_URI, theServicesPackage);
		return theServicesPackage;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getNamedElement() {
		return namedElementEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getNamedElement_Name() {
		return (EAttribute)namedElementEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getVersionedElement() {
		return versionedElementEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getVersionedElement_Version() {
		return (EAttribute)versionedElementEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getProperty() {
		return propertyEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getStringProperty() {
		return stringPropertyEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getStringProperty_Value() {
		return (EAttribute)stringPropertyEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getIntProperty() {
		return intPropertyEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getIntProperty_Value() {
		return (EAttribute)intPropertyEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getLongProperty() {
		return longPropertyEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getLongProperty_Value() {
		return (EAttribute)longPropertyEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getDoubleProperty() {
		return doublePropertyEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getDoubleProperty_Value() {
		return (EAttribute)doublePropertyEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getFloatProperty() {
		return floatPropertyEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getFloatProperty_Value() {
		return (EAttribute)floatPropertyEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getShortProperty() {
		return shortPropertyEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getShortProperty_Value() {
		return (EAttribute)shortPropertyEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getBoolProperty() {
		return boolPropertyEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getBoolProperty_Value() {
		return (EAttribute)boolPropertyEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getStringListProperty() {
		return stringListPropertyEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getStringListProperty_Value() {
		return (EAttribute)stringListPropertyEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getEObjectProperty() {
		return eObjectPropertyEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getEObjectProperty_Value() {
		return (EReference)eObjectPropertyEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getEObjectListProperty() {
		return eObjectListPropertyEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getEObjectListProperty_Value() {
		return (EReference)eObjectListPropertyEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getValueListProperty() {
		return valueListPropertyEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getValueListProperty_Type() {
		return (EAttribute)valueListPropertyEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getValueListProperty_EType() {
		return (EReference)valueListPropertyEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getValueListProperty_Value() {
		return (EAttribute)valueListPropertyEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getValueListProperty_NullAt() {
		return (EAttribute)valueListPropertyEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceOperation() {
		return serviceOperationEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceOperation_Description() {
		return (EAttribute)serviceOperationEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceOperation_Parameters() {
		return (EReference)serviceOperationEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceOperation_ReturnValue() {
		return (EReference)serviceOperationEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceOperation_Exceptions() {
		return (EReference)serviceOperationEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceOperation_Preconditions() {
		return (EReference)serviceOperationEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceOperation_Postconditions() {
		return (EReference)serviceOperationEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceOperation_Security() {
		return (EReference)serviceOperationEClass.getEStructuralFeatures().get(6);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceOperation_Properties() {
		return (EReference)serviceOperationEClass.getEStructuralFeatures().get(7);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getParameter() {
		return parameterEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getParameter_Index() {
		return (EAttribute)parameterEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getParameter_Type() {
		return (EAttribute)parameterEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getParameter_EType() {
		return (EReference)parameterEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getParameter_LowerBound() {
		return (EAttribute)parameterEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getParameter_UpperBound() {
		return (EAttribute)parameterEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getParameter_Optional() {
		return (EAttribute)parameterEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getParameter_DefaultValue() {
		return (EAttribute)parameterEClass.getEStructuralFeatures().get(6);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getParameter_Description() {
		return (EAttribute)parameterEClass.getEStructuralFeatures().get(7);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getParameter_Delivery() {
		return (EAttribute)parameterEClass.getEStructuralFeatures().get(8);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getParameter_Overflow() {
		return (EAttribute)parameterEClass.getEStructuralFeatures().get(9);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getParameter_Constraints() {
		return (EReference)parameterEClass.getEStructuralFeatures().get(10);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getParameterConstraint() {
		return parameterConstraintEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getRequiredConstraint() {
		return requiredConstraintEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getNumericRangeConstraint() {
		return numericRangeConstraintEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getNumericRangeConstraint_Min() {
		return (EAttribute)numericRangeConstraintEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getNumericRangeConstraint_Max() {
		return (EAttribute)numericRangeConstraintEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getNumericRangeConstraint_InclusiveMin() {
		return (EAttribute)numericRangeConstraintEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getNumericRangeConstraint_InclusiveMax() {
		return (EAttribute)numericRangeConstraintEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getStringPatternConstraint() {
		return stringPatternConstraintEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getStringPatternConstraint_Pattern() {
		return (EAttribute)stringPatternConstraintEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getStringPatternConstraint_MinLength() {
		return (EAttribute)stringPatternConstraintEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getStringPatternConstraint_MaxLength() {
		return (EAttribute)stringPatternConstraintEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getEnumerationConstraint() {
		return enumerationConstraintEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getEnumerationConstraint_AllowedValues() {
		return (EAttribute)enumerationConstraintEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getExpressionConstraint() {
		return expressionConstraintEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getExpressionConstraint_Language() {
		return (EAttribute)expressionConstraintEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getExpressionConstraint_Expression() {
		return (EAttribute)expressionConstraintEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getExpressionConstraint_Message() {
		return (EAttribute)expressionConstraintEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getInvariant() {
		return invariantEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getInvariant_Language() {
		return (EAttribute)invariantEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getInvariant_Expression() {
		return (EAttribute)invariantEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getInvariant_Message() {
		return (EAttribute)invariantEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getCollectionSizeConstraint() {
		return collectionSizeConstraintEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getCollectionSizeConstraint_MinSize() {
		return (EAttribute)collectionSizeConstraintEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getCollectionSizeConstraint_MaxSize() {
		return (EAttribute)collectionSizeConstraintEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceException() {
		return serviceExceptionEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceException_Description() {
		return (EAttribute)serviceExceptionEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceException_Type() {
		return (EAttribute)serviceExceptionEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceException_Properties() {
		return (EReference)serviceExceptionEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceInterface() {
		return serviceInterfaceEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceInterface_Description() {
		return (EAttribute)serviceInterfaceEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceInterface_Operations() {
		return (EReference)serviceInterfaceEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceInterface_Exceptions() {
		return (EReference)serviceInterfaceEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceInterface_Invariants() {
		return (EReference)serviceInterfaceEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceInterface_Status() {
		return (EAttribute)serviceInterfaceEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceInterface_DeprecationReason() {
		return (EAttribute)serviceInterfaceEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceInterface_AddedBy() {
		return (EAttribute)serviceInterfaceEClass.getEStructuralFeatures().get(6);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceInterface_DeprecatedBy() {
		return (EAttribute)serviceInterfaceEClass.getEStructuralFeatures().get(7);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceInterface_ReplacedBy() {
		return (EReference)serviceInterfaceEClass.getEStructuralFeatures().get(8);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceInterface_UpdatePolicy() {
		return (EAttribute)serviceInterfaceEClass.getEStructuralFeatures().get(9);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceInterface_Security() {
		return (EReference)serviceInterfaceEClass.getEStructuralFeatures().get(10);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceInterface_Models() {
		return (EReference)serviceInterfaceEClass.getEStructuralFeatures().get(11);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceInterface_Tags() {
		return (EAttribute)serviceInterfaceEClass.getEStructuralFeatures().get(12);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getModelReference() {
		return modelReferenceEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getModelReference_NsURI() {
		return (EAttribute)modelReferenceEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getModelReference_Fingerprint() {
		return (EAttribute)modelReferenceEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getLifecycleHook() {
		return lifecycleHookEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getLifecycleHook_Kind() {
		return (EAttribute)lifecycleHookEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getLifecycleHook_Parameter() {
		return (EAttribute)lifecycleHookEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getReferenceBinding() {
		return referenceBindingEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getReferenceBinding_Kind() {
		return (EAttribute)referenceBindingEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getReferenceBinding_FieldOption() {
		return (EAttribute)referenceBindingEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getComponentReference() {
		return componentReferenceEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentReference_InterfaceName() {
		return (EAttribute)componentReferenceEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentReference_Cardinality() {
		return (EAttribute)componentReferenceEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentReference_Policy() {
		return (EAttribute)componentReferenceEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentReference_PolicyOption() {
		return (EAttribute)componentReferenceEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentReference_Target() {
		return (EAttribute)componentReferenceEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentReference_Scope() {
		return (EAttribute)componentReferenceEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentReference_CollectionType() {
		return (EAttribute)componentReferenceEClass.getEStructuralFeatures().get(6);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentReference_Parameter() {
		return (EAttribute)componentReferenceEClass.getEStructuralFeatures().get(7);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getComponentReference_Bindings() {
		return (EReference)componentReferenceEClass.getEStructuralFeatures().get(8);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getComponentDescription() {
		return componentDescriptionEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentDescription_Factory() {
		return (EAttribute)componentDescriptionEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentDescription_Scope() {
		return (EAttribute)componentDescriptionEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentDescription_ImplementationId() {
		return (EAttribute)componentDescriptionEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentDescription_DefaultEnabled() {
		return (EAttribute)componentDescriptionEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentDescription_Immediate() {
		return (EAttribute)componentDescriptionEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentDescription_ConfigurationPolicy() {
		return (EAttribute)componentDescriptionEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentDescription_ConfigurationPid() {
		return (EAttribute)componentDescriptionEClass.getEStructuralFeatures().get(6);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getComponentDescription_ServiceInterfaces() {
		return (EReference)componentDescriptionEClass.getEStructuralFeatures().get(7);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getComponentDescription_Properties() {
		return (EReference)componentDescriptionEClass.getEStructuralFeatures().get(8);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getComponentDescription_FactoryProperties() {
		return (EReference)componentDescriptionEClass.getEStructuralFeatures().get(9);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getComponentDescription_References() {
		return (EReference)componentDescriptionEClass.getEStructuralFeatures().get(10);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getComponentDescription_LifecycleHooks() {
		return (EReference)componentDescriptionEClass.getEStructuralFeatures().get(11);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getComponentDescription_Provider() {
		return (EReference)componentDescriptionEClass.getEStructuralFeatures().get(12);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceProvider() {
		return serviceProviderEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceProvider_SymbolicName() {
		return (EAttribute)serviceProviderEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceProvider_Descriptions() {
		return (EReference)serviceProviderEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceProvider_Implementations() {
		return (EReference)serviceProviderEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceImplementation() {
		return serviceImplementationEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceImplementation_Description() {
		return (EAttribute)serviceImplementationEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceImplementation_ImplementationId() {
		return (EAttribute)serviceImplementationEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceImplementation_ServiceInterfaces() {
		return (EReference)serviceImplementationEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceImplementation_Flavors() {
		return (EReference)serviceImplementationEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceImplementation_Properties() {
		return (EReference)serviceImplementationEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceImplementation_ComponentDescription() {
		return (EReference)serviceImplementationEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceImplementation_UpdatePolicy() {
		return (EAttribute)serviceImplementationEClass.getEStructuralFeatures().get(6);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceImplementation_Replaces() {
		return (EReference)serviceImplementationEClass.getEStructuralFeatures().get(7);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceImplementation_CutoverGraceMillis() {
		return (EAttribute)serviceImplementationEClass.getEStructuralFeatures().get(8);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceImplementation_Capabilities() {
		return (EReference)serviceImplementationEClass.getEStructuralFeatures().get(9);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceImplementation_Tags() {
		return (EAttribute)serviceImplementationEClass.getEStructuralFeatures().get(10);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceFlavor() {
		return serviceFlavorEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceFlavor_Kind() {
		return (EAttribute)serviceFlavorEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceFlavor_OperationFlavors() {
		return (EReference)serviceFlavorEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceFlavor_Capabilities() {
		return (EReference)serviceFlavorEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceFlavor_SecuritySchemes() {
		return (EReference)serviceFlavorEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getRestFlavor() {
		return restFlavorEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getRestFlavor_Host() {
		return (EAttribute)restFlavorEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getRestFlavor_BasePath() {
		return (EAttribute)restFlavorEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getRestFlavor_ContentTypes() {
		return (EAttribute)restFlavorEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getMessagingFlavor() {
		return messagingFlavorEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMessagingFlavor_Brokers() {
		return (EAttribute)messagingFlavorEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMessagingFlavor_Channel() {
		return (EAttribute)messagingFlavorEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMessagingFlavor_ReplyChannel() {
		return (EAttribute)messagingFlavorEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMessagingFlavor_Exchange() {
		return (EAttribute)messagingFlavorEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMessagingFlavor_DefaultQos() {
		return (EAttribute)messagingFlavorEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceOperationFlavor() {
		return serviceOperationFlavorEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceOperationFlavor_Operation() {
		return (EReference)serviceOperationFlavorEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceOperationFlavor_Consumes() {
		return (EAttribute)serviceOperationFlavorEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceOperationFlavor_Produces() {
		return (EAttribute)serviceOperationFlavorEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getRestOperationFlavor() {
		return restOperationFlavorEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getRestOperationFlavor_Method() {
		return (EAttribute)restOperationFlavorEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getRestOperationFlavor_Path() {
		return (EAttribute)restOperationFlavorEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getRestOperationFlavor_ReturnCodes() {
		return (EAttribute)restOperationFlavorEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getRestOperationFlavor_ParameterBindings() {
		return (EReference)restOperationFlavorEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getRestOperationFlavor_ExceptionBindings() {
		return (EReference)restOperationFlavorEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getRestParameterBinding() {
		return restParameterBindingEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getRestParameterBinding_Parameter() {
		return (EReference)restParameterBindingEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getRestParameterBinding_Binding() {
		return (EAttribute)restParameterBindingEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getRestParameterBinding_WireName() {
		return (EAttribute)restParameterBindingEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getRestExceptionBinding() {
		return restExceptionBindingEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getRestExceptionBinding_Exception() {
		return (EReference)restExceptionBindingEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getRestExceptionBinding_Status() {
		return (EAttribute)restExceptionBindingEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getMessagingOperationFlavor() {
		return messagingOperationFlavorEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMessagingOperationFlavor_Channel() {
		return (EAttribute)messagingOperationFlavorEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMessagingOperationFlavor_ReplyChannel() {
		return (EAttribute)messagingOperationFlavorEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMessagingOperationFlavor_Qos() {
		return (EAttribute)messagingOperationFlavorEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getSecurityRequirement() {
		return securityRequirementEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getSecurityRequirement_Authenticated() {
		return (EAttribute)securityRequirementEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getSecurityRequirement_Scopes() {
		return (EAttribute)securityRequirementEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getSecurityScheme() {
		return securitySchemeEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getSecurityScheme_Kind() {
		return (EAttribute)securitySchemeEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getBearerTokenScheme() {
		return bearerTokenSchemeEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getBearerTokenScheme_Issuer() {
		return (EAttribute)bearerTokenSchemeEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getBearerTokenScheme_Audiences() {
		return (EAttribute)bearerTokenSchemeEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getBearerTokenScheme_JwksUri() {
		return (EAttribute)bearerTokenSchemeEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getBearerTokenScheme_ScopeClaim() {
		return (EAttribute)bearerTokenSchemeEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getMutualTlsScheme() {
		return mutualTlsSchemeEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getMutualTlsScheme_TrustedIssuers() {
		return (EAttribute)mutualTlsSchemeEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getConnectionScheme() {
		return connectionSchemeEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getApiKeyScheme() {
		return apiKeySchemeEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getApiKeyScheme_In() {
		return (EAttribute)apiKeySchemeEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getApiKeyScheme_ParameterName() {
		return (EAttribute)apiKeySchemeEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getPrincipal() {
		return principalEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getPrincipal_Subject() {
		return (EAttribute)principalEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getPrincipal_Issuer() {
		return (EAttribute)principalEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getPrincipal_Scopes() {
		return (EAttribute)principalEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceReference() {
		return serviceReferenceEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceReference_Id() {
		return (EAttribute)serviceReferenceEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceReference_Properties() {
		return (EReference)serviceReferenceEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceReference_Provider() {
		return (EReference)serviceReferenceEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceReference_Registration() {
		return (EReference)serviceReferenceEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getServiceReference__GetProperty__String() {
		return serviceReferenceEClass.getEOperations().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getServiceReference__GetPropertyKeys() {
		return serviceReferenceEClass.getEOperations().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceRegistration() {
		return serviceRegistrationEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceRegistration_Reference() {
		return (EReference)serviceRegistrationEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceRegistration_Unregistered() {
		return (EAttribute)serviceRegistrationEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceRegistration_Provider() {
		return (EReference)serviceRegistrationEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceRegistration_Implementation() {
		return (EReference)serviceRegistrationEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceRegistration_UsingSessions() {
		return (EReference)serviceRegistrationEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceRegistration_PublishedBy() {
		return (EAttribute)serviceRegistrationEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceRegistration_Principal() {
		return (EReference)serviceRegistrationEClass.getEStructuralFeatures().get(6);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceRegistration_Domain() {
		return (EAttribute)serviceRegistrationEClass.getEStructuralFeatures().get(7);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceRegistration_ConsumerCount() {
		return (EAttribute)serviceRegistrationEClass.getEStructuralFeatures().get(8);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getServiceRegistration__Unregister() {
		return serviceRegistrationEClass.getEOperations().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getServiceRegistration__SetProperties__EList() {
		return serviceRegistrationEClass.getEOperations().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getConsumerSession() {
		return consumerSessionEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConsumerSession_ConsumerId() {
		return (EAttribute)consumerSessionEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConsumerSession_Origin() {
		return (EAttribute)consumerSessionEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConsumerSession_Principal() {
		return (EReference)consumerSessionEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConsumerSession_Domain() {
		return (EAttribute)consumerSessionEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConsumerSession_LastRenewal() {
		return (EAttribute)consumerSessionEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConsumerSession_Capabilities() {
		return (EReference)consumerSessionEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConsumerSession_Acquisitions() {
		return (EReference)consumerSessionEClass.getEStructuralFeatures().get(6);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getComponentConfiguration() {
		return componentConfigurationEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentConfiguration_Id() {
		return (EAttribute)componentConfigurationEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getComponentConfiguration_Description() {
		return (EReference)componentConfigurationEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getComponentConfiguration_State() {
		return (EAttribute)componentConfigurationEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getComponentConfiguration_Properties() {
		return (EReference)componentConfigurationEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getComponentConfiguration_SatisfiedReferences() {
		return (EReference)componentConfigurationEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getComponentConfiguration_UnsatisfiedReferences() {
		return (EReference)componentConfigurationEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getComponentConfiguration_Failure() {
		return (EReference)componentConfigurationEClass.getEStructuralFeatures().get(6);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getComponentConfiguration_Service() {
		return (EReference)componentConfigurationEClass.getEStructuralFeatures().get(7);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getSatisfiedReference() {
		return satisfiedReferenceEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getSatisfiedReference_Name() {
		return (EAttribute)satisfiedReferenceEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getSatisfiedReference_Target() {
		return (EAttribute)satisfiedReferenceEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getSatisfiedReference_BoundServices() {
		return (EReference)satisfiedReferenceEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getUnsatisfiedReference() {
		return unsatisfiedReferenceEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getUnsatisfiedReference_Name() {
		return (EAttribute)unsatisfiedReferenceEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getUnsatisfiedReference_Target() {
		return (EAttribute)unsatisfiedReferenceEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getUnsatisfiedReference_TargetServices() {
		return (EReference)unsatisfiedReferenceEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getDiagnostic() {
		return diagnosticEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getDiagnostic_Severity() {
		return (EAttribute)diagnosticEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getDiagnostic_Message() {
		return (EAttribute)diagnosticEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getDiagnostic_Source() {
		return (EAttribute)diagnosticEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getDiagnostic_Code() {
		return (EAttribute)diagnosticEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getDiagnostic_Data() {
		return (EAttribute)diagnosticEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getDiagnostic_Children() {
		return (EReference)diagnosticEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceEvent() {
		return serviceEventEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceEvent_Type() {
		return (EAttribute)serviceEventEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceEvent_Reference() {
		return (EReference)serviceEventEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceEvent_Timestamp() {
		return (EAttribute)serviceEventEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceEvent_ReasonCode() {
		return (EAttribute)serviceEventEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceListener() {
		return serviceListenerEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceListener_Filter() {
		return (EAttribute)serviceListenerEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getServiceListener__ServiceChanged__ServiceEvent() {
		return serviceListenerEClass.getEOperations().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceRegistry() {
		return serviceRegistryEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getServiceRegistry_Kind() {
		return (EAttribute)serviceRegistryEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceRegistry_PublishHooks() {
		return (EReference)serviceRegistryEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceRegistry_DiscoveryHooks() {
		return (EReference)serviceRegistryEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceRegistry_DistributionHooks() {
		return (EReference)serviceRegistryEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getServiceRegistry__GetServiceReference__String() {
		return serviceRegistryEClass.getEOperations().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getServiceRegistry__GetServiceReferences__String_String_ConsumerCapability() {
		return serviceRegistryEClass.getEOperations().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getServiceRegistry__GetAllServiceReferences__String_String_ConsumerCapability() {
		return serviceRegistryEClass.getEOperations().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getServiceRegistry__AddServiceListener__ServiceListener() {
		return serviceRegistryEClass.getEOperations().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getServiceRegistry__RemoveServiceListener__ServiceListener() {
		return serviceRegistryEClass.getEOperations().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getLocalServiceRegistry() {
		return localServiceRegistryEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getLocalServiceRegistry_References() {
		return (EReference)localServiceRegistryEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getLocalServiceRegistry_Registrations() {
		return (EReference)localServiceRegistryEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getLocalServiceRegistry_Sessions() {
		return (EReference)localServiceRegistryEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getLocalServiceRegistry_Configurations() {
		return (EReference)localServiceRegistryEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getLocalServiceRegistry_Providers() {
		return (EReference)localServiceRegistryEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getLocalServiceRegistry_Listeners() {
		return (EReference)localServiceRegistryEClass.getEStructuralFeatures().get(5);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getLocalServiceRegistry_Remote() {
		return (EReference)localServiceRegistryEClass.getEStructuralFeatures().get(6);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getLocalServiceRegistry_ConnectionState() {
		return (EAttribute)localServiceRegistryEClass.getEStructuralFeatures().get(7);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getLocalServiceRegistry__RegisterService__ServiceProvider_ServiceImplementation_EList() {
		return localServiceRegistryEClass.getEOperations().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getLocalServiceRegistry__FireServiceEvent__ServiceEvent() {
		return localServiceRegistryEClass.getEOperations().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getRemoteServiceRegistry() {
		return remoteServiceRegistryEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getRemoteServiceRegistry_Endpoint() {
		return (EAttribute)remoteServiceRegistryEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getRemoteServiceRegistry_Catalog() {
		return (EReference)remoteServiceRegistryEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getRemoteServiceRegistry_Implementations() {
		return (EReference)remoteServiceRegistryEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getRemoteServiceRegistry_Providers() {
		return (EReference)remoteServiceRegistryEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getRemoteServiceRegistry__PublishImplementation__ServiceProvider_ServiceImplementation() {
		return remoteServiceRegistryEClass.getEOperations().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getRemoteServiceRegistry__WithdrawImplementation__ServiceProvider_ServiceImplementation() {
		return remoteServiceRegistryEClass.getEOperations().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getRemoteServiceRegistry__AddCatalogEntry__ServiceInterface_String() {
		return remoteServiceRegistryEClass.getEOperations().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getRemoteServiceRegistry__DeprecateCatalogEntry__ServiceInterface_String() {
		return remoteServiceRegistryEClass.getEOperations().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getRemoteServiceRegistry__RemoveCatalogEntry__ServiceInterface_String() {
		return remoteServiceRegistryEClass.getEOperations().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getCapability() {
		return capabilityEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getCapability_Namespace() {
		return (EAttribute)capabilityEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getCapability_Attributes() {
		return (EReference)capabilityEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getRequirement() {
		return requirementEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getRequirement_Namespace() {
		return (EAttribute)requirementEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getRequirement_Filter() {
		return (EAttribute)requirementEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getRequirement_Optional() {
		return (EAttribute)requirementEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getConsumerCapability() {
		return consumerCapabilityEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConsumerCapability_ConsumerId() {
		return (EAttribute)consumerCapabilityEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getConsumerCapability_SupportedFlavors() {
		return (EAttribute)consumerCapabilityEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConsumerCapability_Properties() {
		return (EReference)consumerCapabilityEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getConsumerCapability_Requirements() {
		return (EReference)consumerCapabilityEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getPublishHook() {
		return publishHookEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getPublishHook__OnPublish__ServiceProvider_ServiceImplementation() {
		return publishHookEClass.getEOperations().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getPublishHook__OnWithdraw__ServiceProvider_ServiceImplementation() {
		return publishHookEClass.getEOperations().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getDiscoveryHook() {
		return discoveryHookEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getDiscoveryHook__OnLookup__String_String_ConsumerCapability() {
		return discoveryHookEClass.getEOperations().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getDiscoveryHook__FilterReferences__ConsumerCapability_EList() {
		return discoveryHookEClass.getEOperations().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getDiscoveryHook__OnSubscribe__ServiceListener() {
		return discoveryHookEClass.getEOperations().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getDistributionHook() {
		return distributionHookEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getDistributionHook__OnOutbound__ServiceEvent() {
		return distributionHookEClass.getEOperations().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EOperation getDistributionHook__OnInbound__ServiceEvent() {
		return distributionHookEClass.getEOperations().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getLanguageBinding() {
		return languageBindingEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getLanguageBinding_ServiceInterfaces() {
		return (EReference)languageBindingEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getLanguageBinding_TargetPackage() {
		return (EAttribute)languageBindingEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getLanguageBinding_FileHeader() {
		return (EAttribute)languageBindingEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getLanguageBinding_TypeMappings() {
		return (EReference)languageBindingEClass.getEStructuralFeatures().get(3);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getLanguageBinding_PackageMappings() {
		return (EReference)languageBindingEClass.getEStructuralFeatures().get(4);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getTypeMapping() {
		return typeMappingEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getTypeMapping_NeutralType() {
		return (EAttribute)typeMappingEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getTypeMapping_Target() {
		return (EAttribute)typeMappingEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getTypeMapping_Generated() {
		return (EAttribute)typeMappingEClass.getEStructuralFeatures().get(2);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getPackageMapping() {
		return packageMappingEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getPackageMapping_NsURI() {
		return (EAttribute)packageMappingEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getPackageMapping_Target() {
		return (EAttribute)packageMappingEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getJavaBinding() {
		return javaBindingEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EAttribute getJavaBinding_ApiType() {
		return (EAttribute)javaBindingEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getTypeScriptBinding() {
		return typeScriptBindingEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getPythonBinding() {
		return pythonBindingEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getArgument() {
		return argumentEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getArgument_Parameter() {
		return (EReference)argumentEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getArgument_Value() {
		return (EReference)argumentEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceInvocation() {
		return serviceInvocationEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceInvocation_Operation() {
		return (EReference)serviceInvocationEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceInvocation_Arguments() {
		return (EReference)serviceInvocationEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EClass getServiceInvocationResult() {
		return serviceInvocationResultEClass;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceInvocationResult_Value() {
		return (EReference)serviceInvocationResultEClass.getEStructuralFeatures().get(0);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EReference getServiceInvocationResult_Diagnostic() {
		return (EReference)serviceInvocationResultEClass.getEStructuralFeatures().get(1);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getServiceScope() {
		return serviceScopeEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getReferenceCardinality() {
		return referenceCardinalityEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getReferencePolicy() {
		return referencePolicyEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getReferencePolicyOption() {
		return referencePolicyOptionEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getConfigurationPolicy() {
		return configurationPolicyEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getComponentState() {
		return componentStateEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getServiceEventType() {
		return serviceEventTypeEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getFieldOption() {
		return fieldOptionEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getCollectionType() {
		return collectionTypeEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getLifecycleHookKind() {
		return lifecycleHookKindEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getReferenceBindingKind() {
		return referenceBindingKindEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getDiagnosticSeverity() {
		return diagnosticSeverityEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getFlavorKind() {
		return flavorKindEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getHttpMethod() {
		return httpMethodEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getParameterBinding() {
		return parameterBindingEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getDelivery() {
		return deliveryEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getOverflowPolicy() {
		return overflowPolicyEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getMessagingQos() {
		return messagingQosEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getRegistryKind() {
		return registryKindEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getExpressionLanguage() {
		return expressionLanguageEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getCatalogStatus() {
		return catalogStatusEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getUpdatePolicy() {
		return updatePolicyEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getConnectionState() {
		return connectionStateEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getSecuritySchemeKind() {
		return securitySchemeKindEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getApiKeyLocation() {
		return apiKeyLocationEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EEnum getApiType() {
		return apiTypeEEnum;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public ServicesFactory getServicesFactory() {
		return (ServicesFactory)getEFactoryInstance();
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
		namedElementEClass = createEClass(NAMED_ELEMENT);
		createEAttribute(namedElementEClass, NAMED_ELEMENT__NAME);

		versionedElementEClass = createEClass(VERSIONED_ELEMENT);
		createEAttribute(versionedElementEClass, VERSIONED_ELEMENT__VERSION);

		propertyEClass = createEClass(PROPERTY);

		stringPropertyEClass = createEClass(STRING_PROPERTY);
		createEAttribute(stringPropertyEClass, STRING_PROPERTY__VALUE);

		intPropertyEClass = createEClass(INT_PROPERTY);
		createEAttribute(intPropertyEClass, INT_PROPERTY__VALUE);

		longPropertyEClass = createEClass(LONG_PROPERTY);
		createEAttribute(longPropertyEClass, LONG_PROPERTY__VALUE);

		doublePropertyEClass = createEClass(DOUBLE_PROPERTY);
		createEAttribute(doublePropertyEClass, DOUBLE_PROPERTY__VALUE);

		floatPropertyEClass = createEClass(FLOAT_PROPERTY);
		createEAttribute(floatPropertyEClass, FLOAT_PROPERTY__VALUE);

		shortPropertyEClass = createEClass(SHORT_PROPERTY);
		createEAttribute(shortPropertyEClass, SHORT_PROPERTY__VALUE);

		boolPropertyEClass = createEClass(BOOL_PROPERTY);
		createEAttribute(boolPropertyEClass, BOOL_PROPERTY__VALUE);

		stringListPropertyEClass = createEClass(STRING_LIST_PROPERTY);
		createEAttribute(stringListPropertyEClass, STRING_LIST_PROPERTY__VALUE);

		eObjectPropertyEClass = createEClass(EOBJECT_PROPERTY);
		createEReference(eObjectPropertyEClass, EOBJECT_PROPERTY__VALUE);

		eObjectListPropertyEClass = createEClass(EOBJECT_LIST_PROPERTY);
		createEReference(eObjectListPropertyEClass, EOBJECT_LIST_PROPERTY__VALUE);

		valueListPropertyEClass = createEClass(VALUE_LIST_PROPERTY);
		createEAttribute(valueListPropertyEClass, VALUE_LIST_PROPERTY__TYPE);
		createEReference(valueListPropertyEClass, VALUE_LIST_PROPERTY__ETYPE);
		createEAttribute(valueListPropertyEClass, VALUE_LIST_PROPERTY__VALUE);
		createEAttribute(valueListPropertyEClass, VALUE_LIST_PROPERTY__NULL_AT);

		serviceOperationEClass = createEClass(SERVICE_OPERATION);
		createEAttribute(serviceOperationEClass, SERVICE_OPERATION__DESCRIPTION);
		createEReference(serviceOperationEClass, SERVICE_OPERATION__PARAMETERS);
		createEReference(serviceOperationEClass, SERVICE_OPERATION__RETURN_VALUE);
		createEReference(serviceOperationEClass, SERVICE_OPERATION__EXCEPTIONS);
		createEReference(serviceOperationEClass, SERVICE_OPERATION__PRECONDITIONS);
		createEReference(serviceOperationEClass, SERVICE_OPERATION__POSTCONDITIONS);
		createEReference(serviceOperationEClass, SERVICE_OPERATION__SECURITY);
		createEReference(serviceOperationEClass, SERVICE_OPERATION__PROPERTIES);

		parameterEClass = createEClass(PARAMETER);
		createEAttribute(parameterEClass, PARAMETER__INDEX);
		createEAttribute(parameterEClass, PARAMETER__TYPE);
		createEReference(parameterEClass, PARAMETER__ETYPE);
		createEAttribute(parameterEClass, PARAMETER__LOWER_BOUND);
		createEAttribute(parameterEClass, PARAMETER__UPPER_BOUND);
		createEAttribute(parameterEClass, PARAMETER__OPTIONAL);
		createEAttribute(parameterEClass, PARAMETER__DEFAULT_VALUE);
		createEAttribute(parameterEClass, PARAMETER__DESCRIPTION);
		createEAttribute(parameterEClass, PARAMETER__DELIVERY);
		createEAttribute(parameterEClass, PARAMETER__OVERFLOW);
		createEReference(parameterEClass, PARAMETER__CONSTRAINTS);

		parameterConstraintEClass = createEClass(PARAMETER_CONSTRAINT);

		requiredConstraintEClass = createEClass(REQUIRED_CONSTRAINT);

		numericRangeConstraintEClass = createEClass(NUMERIC_RANGE_CONSTRAINT);
		createEAttribute(numericRangeConstraintEClass, NUMERIC_RANGE_CONSTRAINT__MIN);
		createEAttribute(numericRangeConstraintEClass, NUMERIC_RANGE_CONSTRAINT__MAX);
		createEAttribute(numericRangeConstraintEClass, NUMERIC_RANGE_CONSTRAINT__INCLUSIVE_MIN);
		createEAttribute(numericRangeConstraintEClass, NUMERIC_RANGE_CONSTRAINT__INCLUSIVE_MAX);

		stringPatternConstraintEClass = createEClass(STRING_PATTERN_CONSTRAINT);
		createEAttribute(stringPatternConstraintEClass, STRING_PATTERN_CONSTRAINT__PATTERN);
		createEAttribute(stringPatternConstraintEClass, STRING_PATTERN_CONSTRAINT__MIN_LENGTH);
		createEAttribute(stringPatternConstraintEClass, STRING_PATTERN_CONSTRAINT__MAX_LENGTH);

		enumerationConstraintEClass = createEClass(ENUMERATION_CONSTRAINT);
		createEAttribute(enumerationConstraintEClass, ENUMERATION_CONSTRAINT__ALLOWED_VALUES);

		expressionConstraintEClass = createEClass(EXPRESSION_CONSTRAINT);
		createEAttribute(expressionConstraintEClass, EXPRESSION_CONSTRAINT__LANGUAGE);
		createEAttribute(expressionConstraintEClass, EXPRESSION_CONSTRAINT__EXPRESSION);
		createEAttribute(expressionConstraintEClass, EXPRESSION_CONSTRAINT__MESSAGE);

		invariantEClass = createEClass(INVARIANT);
		createEAttribute(invariantEClass, INVARIANT__LANGUAGE);
		createEAttribute(invariantEClass, INVARIANT__EXPRESSION);
		createEAttribute(invariantEClass, INVARIANT__MESSAGE);

		collectionSizeConstraintEClass = createEClass(COLLECTION_SIZE_CONSTRAINT);
		createEAttribute(collectionSizeConstraintEClass, COLLECTION_SIZE_CONSTRAINT__MIN_SIZE);
		createEAttribute(collectionSizeConstraintEClass, COLLECTION_SIZE_CONSTRAINT__MAX_SIZE);

		serviceExceptionEClass = createEClass(SERVICE_EXCEPTION);
		createEAttribute(serviceExceptionEClass, SERVICE_EXCEPTION__DESCRIPTION);
		createEAttribute(serviceExceptionEClass, SERVICE_EXCEPTION__TYPE);
		createEReference(serviceExceptionEClass, SERVICE_EXCEPTION__PROPERTIES);

		serviceInterfaceEClass = createEClass(SERVICE_INTERFACE);
		createEAttribute(serviceInterfaceEClass, SERVICE_INTERFACE__DESCRIPTION);
		createEReference(serviceInterfaceEClass, SERVICE_INTERFACE__OPERATIONS);
		createEReference(serviceInterfaceEClass, SERVICE_INTERFACE__EXCEPTIONS);
		createEReference(serviceInterfaceEClass, SERVICE_INTERFACE__INVARIANTS);
		createEAttribute(serviceInterfaceEClass, SERVICE_INTERFACE__STATUS);
		createEAttribute(serviceInterfaceEClass, SERVICE_INTERFACE__DEPRECATION_REASON);
		createEAttribute(serviceInterfaceEClass, SERVICE_INTERFACE__ADDED_BY);
		createEAttribute(serviceInterfaceEClass, SERVICE_INTERFACE__DEPRECATED_BY);
		createEReference(serviceInterfaceEClass, SERVICE_INTERFACE__REPLACED_BY);
		createEAttribute(serviceInterfaceEClass, SERVICE_INTERFACE__UPDATE_POLICY);
		createEReference(serviceInterfaceEClass, SERVICE_INTERFACE__SECURITY);
		createEReference(serviceInterfaceEClass, SERVICE_INTERFACE__MODELS);
		createEAttribute(serviceInterfaceEClass, SERVICE_INTERFACE__TAGS);

		modelReferenceEClass = createEClass(MODEL_REFERENCE);
		createEAttribute(modelReferenceEClass, MODEL_REFERENCE__NS_URI);
		createEAttribute(modelReferenceEClass, MODEL_REFERENCE__FINGERPRINT);

		lifecycleHookEClass = createEClass(LIFECYCLE_HOOK);
		createEAttribute(lifecycleHookEClass, LIFECYCLE_HOOK__KIND);
		createEAttribute(lifecycleHookEClass, LIFECYCLE_HOOK__PARAMETER);

		referenceBindingEClass = createEClass(REFERENCE_BINDING);
		createEAttribute(referenceBindingEClass, REFERENCE_BINDING__KIND);
		createEAttribute(referenceBindingEClass, REFERENCE_BINDING__FIELD_OPTION);

		componentReferenceEClass = createEClass(COMPONENT_REFERENCE);
		createEAttribute(componentReferenceEClass, COMPONENT_REFERENCE__INTERFACE_NAME);
		createEAttribute(componentReferenceEClass, COMPONENT_REFERENCE__CARDINALITY);
		createEAttribute(componentReferenceEClass, COMPONENT_REFERENCE__POLICY);
		createEAttribute(componentReferenceEClass, COMPONENT_REFERENCE__POLICY_OPTION);
		createEAttribute(componentReferenceEClass, COMPONENT_REFERENCE__TARGET);
		createEAttribute(componentReferenceEClass, COMPONENT_REFERENCE__SCOPE);
		createEAttribute(componentReferenceEClass, COMPONENT_REFERENCE__COLLECTION_TYPE);
		createEAttribute(componentReferenceEClass, COMPONENT_REFERENCE__PARAMETER);
		createEReference(componentReferenceEClass, COMPONENT_REFERENCE__BINDINGS);

		componentDescriptionEClass = createEClass(COMPONENT_DESCRIPTION);
		createEAttribute(componentDescriptionEClass, COMPONENT_DESCRIPTION__FACTORY);
		createEAttribute(componentDescriptionEClass, COMPONENT_DESCRIPTION__SCOPE);
		createEAttribute(componentDescriptionEClass, COMPONENT_DESCRIPTION__IMPLEMENTATION_ID);
		createEAttribute(componentDescriptionEClass, COMPONENT_DESCRIPTION__DEFAULT_ENABLED);
		createEAttribute(componentDescriptionEClass, COMPONENT_DESCRIPTION__IMMEDIATE);
		createEAttribute(componentDescriptionEClass, COMPONENT_DESCRIPTION__CONFIGURATION_POLICY);
		createEAttribute(componentDescriptionEClass, COMPONENT_DESCRIPTION__CONFIGURATION_PID);
		createEReference(componentDescriptionEClass, COMPONENT_DESCRIPTION__SERVICE_INTERFACES);
		createEReference(componentDescriptionEClass, COMPONENT_DESCRIPTION__PROPERTIES);
		createEReference(componentDescriptionEClass, COMPONENT_DESCRIPTION__FACTORY_PROPERTIES);
		createEReference(componentDescriptionEClass, COMPONENT_DESCRIPTION__REFERENCES);
		createEReference(componentDescriptionEClass, COMPONENT_DESCRIPTION__LIFECYCLE_HOOKS);
		createEReference(componentDescriptionEClass, COMPONENT_DESCRIPTION__PROVIDER);

		serviceProviderEClass = createEClass(SERVICE_PROVIDER);
		createEAttribute(serviceProviderEClass, SERVICE_PROVIDER__SYMBOLIC_NAME);
		createEReference(serviceProviderEClass, SERVICE_PROVIDER__DESCRIPTIONS);
		createEReference(serviceProviderEClass, SERVICE_PROVIDER__IMPLEMENTATIONS);

		serviceImplementationEClass = createEClass(SERVICE_IMPLEMENTATION);
		createEAttribute(serviceImplementationEClass, SERVICE_IMPLEMENTATION__DESCRIPTION);
		createEAttribute(serviceImplementationEClass, SERVICE_IMPLEMENTATION__IMPLEMENTATION_ID);
		createEReference(serviceImplementationEClass, SERVICE_IMPLEMENTATION__SERVICE_INTERFACES);
		createEReference(serviceImplementationEClass, SERVICE_IMPLEMENTATION__FLAVORS);
		createEReference(serviceImplementationEClass, SERVICE_IMPLEMENTATION__PROPERTIES);
		createEReference(serviceImplementationEClass, SERVICE_IMPLEMENTATION__COMPONENT_DESCRIPTION);
		createEAttribute(serviceImplementationEClass, SERVICE_IMPLEMENTATION__UPDATE_POLICY);
		createEReference(serviceImplementationEClass, SERVICE_IMPLEMENTATION__REPLACES);
		createEAttribute(serviceImplementationEClass, SERVICE_IMPLEMENTATION__CUTOVER_GRACE_MILLIS);
		createEReference(serviceImplementationEClass, SERVICE_IMPLEMENTATION__CAPABILITIES);
		createEAttribute(serviceImplementationEClass, SERVICE_IMPLEMENTATION__TAGS);

		serviceFlavorEClass = createEClass(SERVICE_FLAVOR);
		createEAttribute(serviceFlavorEClass, SERVICE_FLAVOR__KIND);
		createEReference(serviceFlavorEClass, SERVICE_FLAVOR__OPERATION_FLAVORS);
		createEReference(serviceFlavorEClass, SERVICE_FLAVOR__CAPABILITIES);
		createEReference(serviceFlavorEClass, SERVICE_FLAVOR__SECURITY_SCHEMES);

		restFlavorEClass = createEClass(REST_FLAVOR);
		createEAttribute(restFlavorEClass, REST_FLAVOR__HOST);
		createEAttribute(restFlavorEClass, REST_FLAVOR__BASE_PATH);
		createEAttribute(restFlavorEClass, REST_FLAVOR__CONTENT_TYPES);

		messagingFlavorEClass = createEClass(MESSAGING_FLAVOR);
		createEAttribute(messagingFlavorEClass, MESSAGING_FLAVOR__BROKERS);
		createEAttribute(messagingFlavorEClass, MESSAGING_FLAVOR__CHANNEL);
		createEAttribute(messagingFlavorEClass, MESSAGING_FLAVOR__REPLY_CHANNEL);
		createEAttribute(messagingFlavorEClass, MESSAGING_FLAVOR__EXCHANGE);
		createEAttribute(messagingFlavorEClass, MESSAGING_FLAVOR__DEFAULT_QOS);

		serviceOperationFlavorEClass = createEClass(SERVICE_OPERATION_FLAVOR);
		createEReference(serviceOperationFlavorEClass, SERVICE_OPERATION_FLAVOR__OPERATION);
		createEAttribute(serviceOperationFlavorEClass, SERVICE_OPERATION_FLAVOR__CONSUMES);
		createEAttribute(serviceOperationFlavorEClass, SERVICE_OPERATION_FLAVOR__PRODUCES);

		restOperationFlavorEClass = createEClass(REST_OPERATION_FLAVOR);
		createEAttribute(restOperationFlavorEClass, REST_OPERATION_FLAVOR__METHOD);
		createEAttribute(restOperationFlavorEClass, REST_OPERATION_FLAVOR__PATH);
		createEAttribute(restOperationFlavorEClass, REST_OPERATION_FLAVOR__RETURN_CODES);
		createEReference(restOperationFlavorEClass, REST_OPERATION_FLAVOR__PARAMETER_BINDINGS);
		createEReference(restOperationFlavorEClass, REST_OPERATION_FLAVOR__EXCEPTION_BINDINGS);

		restParameterBindingEClass = createEClass(REST_PARAMETER_BINDING);
		createEReference(restParameterBindingEClass, REST_PARAMETER_BINDING__PARAMETER);
		createEAttribute(restParameterBindingEClass, REST_PARAMETER_BINDING__BINDING);
		createEAttribute(restParameterBindingEClass, REST_PARAMETER_BINDING__WIRE_NAME);

		restExceptionBindingEClass = createEClass(REST_EXCEPTION_BINDING);
		createEReference(restExceptionBindingEClass, REST_EXCEPTION_BINDING__EXCEPTION);
		createEAttribute(restExceptionBindingEClass, REST_EXCEPTION_BINDING__STATUS);

		messagingOperationFlavorEClass = createEClass(MESSAGING_OPERATION_FLAVOR);
		createEAttribute(messagingOperationFlavorEClass, MESSAGING_OPERATION_FLAVOR__CHANNEL);
		createEAttribute(messagingOperationFlavorEClass, MESSAGING_OPERATION_FLAVOR__REPLY_CHANNEL);
		createEAttribute(messagingOperationFlavorEClass, MESSAGING_OPERATION_FLAVOR__QOS);

		securityRequirementEClass = createEClass(SECURITY_REQUIREMENT);
		createEAttribute(securityRequirementEClass, SECURITY_REQUIREMENT__AUTHENTICATED);
		createEAttribute(securityRequirementEClass, SECURITY_REQUIREMENT__SCOPES);

		securitySchemeEClass = createEClass(SECURITY_SCHEME);
		createEAttribute(securitySchemeEClass, SECURITY_SCHEME__KIND);

		bearerTokenSchemeEClass = createEClass(BEARER_TOKEN_SCHEME);
		createEAttribute(bearerTokenSchemeEClass, BEARER_TOKEN_SCHEME__ISSUER);
		createEAttribute(bearerTokenSchemeEClass, BEARER_TOKEN_SCHEME__AUDIENCES);
		createEAttribute(bearerTokenSchemeEClass, BEARER_TOKEN_SCHEME__JWKS_URI);
		createEAttribute(bearerTokenSchemeEClass, BEARER_TOKEN_SCHEME__SCOPE_CLAIM);

		mutualTlsSchemeEClass = createEClass(MUTUAL_TLS_SCHEME);
		createEAttribute(mutualTlsSchemeEClass, MUTUAL_TLS_SCHEME__TRUSTED_ISSUERS);

		connectionSchemeEClass = createEClass(CONNECTION_SCHEME);

		apiKeySchemeEClass = createEClass(API_KEY_SCHEME);
		createEAttribute(apiKeySchemeEClass, API_KEY_SCHEME__IN);
		createEAttribute(apiKeySchemeEClass, API_KEY_SCHEME__PARAMETER_NAME);

		principalEClass = createEClass(PRINCIPAL);
		createEAttribute(principalEClass, PRINCIPAL__SUBJECT);
		createEAttribute(principalEClass, PRINCIPAL__ISSUER);
		createEAttribute(principalEClass, PRINCIPAL__SCOPES);

		serviceReferenceEClass = createEClass(SERVICE_REFERENCE);
		createEAttribute(serviceReferenceEClass, SERVICE_REFERENCE__ID);
		createEReference(serviceReferenceEClass, SERVICE_REFERENCE__PROPERTIES);
		createEReference(serviceReferenceEClass, SERVICE_REFERENCE__PROVIDER);
		createEReference(serviceReferenceEClass, SERVICE_REFERENCE__REGISTRATION);
		createEOperation(serviceReferenceEClass, SERVICE_REFERENCE___GET_PROPERTY__STRING);
		createEOperation(serviceReferenceEClass, SERVICE_REFERENCE___GET_PROPERTY_KEYS);

		serviceRegistrationEClass = createEClass(SERVICE_REGISTRATION);
		createEReference(serviceRegistrationEClass, SERVICE_REGISTRATION__REFERENCE);
		createEAttribute(serviceRegistrationEClass, SERVICE_REGISTRATION__UNREGISTERED);
		createEReference(serviceRegistrationEClass, SERVICE_REGISTRATION__PROVIDER);
		createEReference(serviceRegistrationEClass, SERVICE_REGISTRATION__IMPLEMENTATION);
		createEReference(serviceRegistrationEClass, SERVICE_REGISTRATION__USING_SESSIONS);
		createEAttribute(serviceRegistrationEClass, SERVICE_REGISTRATION__PUBLISHED_BY);
		createEReference(serviceRegistrationEClass, SERVICE_REGISTRATION__PRINCIPAL);
		createEAttribute(serviceRegistrationEClass, SERVICE_REGISTRATION__DOMAIN);
		createEAttribute(serviceRegistrationEClass, SERVICE_REGISTRATION__CONSUMER_COUNT);
		createEOperation(serviceRegistrationEClass, SERVICE_REGISTRATION___UNREGISTER);
		createEOperation(serviceRegistrationEClass, SERVICE_REGISTRATION___SET_PROPERTIES__ELIST);

		consumerSessionEClass = createEClass(CONSUMER_SESSION);
		createEAttribute(consumerSessionEClass, CONSUMER_SESSION__CONSUMER_ID);
		createEAttribute(consumerSessionEClass, CONSUMER_SESSION__ORIGIN);
		createEReference(consumerSessionEClass, CONSUMER_SESSION__PRINCIPAL);
		createEAttribute(consumerSessionEClass, CONSUMER_SESSION__DOMAIN);
		createEAttribute(consumerSessionEClass, CONSUMER_SESSION__LAST_RENEWAL);
		createEReference(consumerSessionEClass, CONSUMER_SESSION__CAPABILITIES);
		createEReference(consumerSessionEClass, CONSUMER_SESSION__ACQUISITIONS);

		componentConfigurationEClass = createEClass(COMPONENT_CONFIGURATION);
		createEAttribute(componentConfigurationEClass, COMPONENT_CONFIGURATION__ID);
		createEReference(componentConfigurationEClass, COMPONENT_CONFIGURATION__DESCRIPTION);
		createEAttribute(componentConfigurationEClass, COMPONENT_CONFIGURATION__STATE);
		createEReference(componentConfigurationEClass, COMPONENT_CONFIGURATION__PROPERTIES);
		createEReference(componentConfigurationEClass, COMPONENT_CONFIGURATION__SATISFIED_REFERENCES);
		createEReference(componentConfigurationEClass, COMPONENT_CONFIGURATION__UNSATISFIED_REFERENCES);
		createEReference(componentConfigurationEClass, COMPONENT_CONFIGURATION__FAILURE);
		createEReference(componentConfigurationEClass, COMPONENT_CONFIGURATION__SERVICE);

		satisfiedReferenceEClass = createEClass(SATISFIED_REFERENCE);
		createEAttribute(satisfiedReferenceEClass, SATISFIED_REFERENCE__NAME);
		createEAttribute(satisfiedReferenceEClass, SATISFIED_REFERENCE__TARGET);
		createEReference(satisfiedReferenceEClass, SATISFIED_REFERENCE__BOUND_SERVICES);

		unsatisfiedReferenceEClass = createEClass(UNSATISFIED_REFERENCE);
		createEAttribute(unsatisfiedReferenceEClass, UNSATISFIED_REFERENCE__NAME);
		createEAttribute(unsatisfiedReferenceEClass, UNSATISFIED_REFERENCE__TARGET);
		createEReference(unsatisfiedReferenceEClass, UNSATISFIED_REFERENCE__TARGET_SERVICES);

		diagnosticEClass = createEClass(DIAGNOSTIC);
		createEAttribute(diagnosticEClass, DIAGNOSTIC__SEVERITY);
		createEAttribute(diagnosticEClass, DIAGNOSTIC__MESSAGE);
		createEAttribute(diagnosticEClass, DIAGNOSTIC__SOURCE);
		createEAttribute(diagnosticEClass, DIAGNOSTIC__CODE);
		createEAttribute(diagnosticEClass, DIAGNOSTIC__DATA);
		createEReference(diagnosticEClass, DIAGNOSTIC__CHILDREN);

		serviceEventEClass = createEClass(SERVICE_EVENT);
		createEAttribute(serviceEventEClass, SERVICE_EVENT__TYPE);
		createEReference(serviceEventEClass, SERVICE_EVENT__REFERENCE);
		createEAttribute(serviceEventEClass, SERVICE_EVENT__TIMESTAMP);
		createEAttribute(serviceEventEClass, SERVICE_EVENT__REASON_CODE);

		serviceListenerEClass = createEClass(SERVICE_LISTENER);
		createEAttribute(serviceListenerEClass, SERVICE_LISTENER__FILTER);
		createEOperation(serviceListenerEClass, SERVICE_LISTENER___SERVICE_CHANGED__SERVICEEVENT);

		serviceRegistryEClass = createEClass(SERVICE_REGISTRY);
		createEAttribute(serviceRegistryEClass, SERVICE_REGISTRY__KIND);
		createEReference(serviceRegistryEClass, SERVICE_REGISTRY__PUBLISH_HOOKS);
		createEReference(serviceRegistryEClass, SERVICE_REGISTRY__DISCOVERY_HOOKS);
		createEReference(serviceRegistryEClass, SERVICE_REGISTRY__DISTRIBUTION_HOOKS);
		createEOperation(serviceRegistryEClass, SERVICE_REGISTRY___GET_SERVICE_REFERENCE__STRING);
		createEOperation(serviceRegistryEClass, SERVICE_REGISTRY___GET_SERVICE_REFERENCES__STRING_STRING_CONSUMERCAPABILITY);
		createEOperation(serviceRegistryEClass, SERVICE_REGISTRY___GET_ALL_SERVICE_REFERENCES__STRING_STRING_CONSUMERCAPABILITY);
		createEOperation(serviceRegistryEClass, SERVICE_REGISTRY___ADD_SERVICE_LISTENER__SERVICELISTENER);
		createEOperation(serviceRegistryEClass, SERVICE_REGISTRY___REMOVE_SERVICE_LISTENER__SERVICELISTENER);

		localServiceRegistryEClass = createEClass(LOCAL_SERVICE_REGISTRY);
		createEReference(localServiceRegistryEClass, LOCAL_SERVICE_REGISTRY__REFERENCES);
		createEReference(localServiceRegistryEClass, LOCAL_SERVICE_REGISTRY__REGISTRATIONS);
		createEReference(localServiceRegistryEClass, LOCAL_SERVICE_REGISTRY__SESSIONS);
		createEReference(localServiceRegistryEClass, LOCAL_SERVICE_REGISTRY__CONFIGURATIONS);
		createEReference(localServiceRegistryEClass, LOCAL_SERVICE_REGISTRY__PROVIDERS);
		createEReference(localServiceRegistryEClass, LOCAL_SERVICE_REGISTRY__LISTENERS);
		createEReference(localServiceRegistryEClass, LOCAL_SERVICE_REGISTRY__REMOTE);
		createEAttribute(localServiceRegistryEClass, LOCAL_SERVICE_REGISTRY__CONNECTION_STATE);
		createEOperation(localServiceRegistryEClass, LOCAL_SERVICE_REGISTRY___REGISTER_SERVICE__SERVICEPROVIDER_SERVICEIMPLEMENTATION_ELIST);
		createEOperation(localServiceRegistryEClass, LOCAL_SERVICE_REGISTRY___FIRE_SERVICE_EVENT__SERVICEEVENT);

		remoteServiceRegistryEClass = createEClass(REMOTE_SERVICE_REGISTRY);
		createEAttribute(remoteServiceRegistryEClass, REMOTE_SERVICE_REGISTRY__ENDPOINT);
		createEReference(remoteServiceRegistryEClass, REMOTE_SERVICE_REGISTRY__CATALOG);
		createEReference(remoteServiceRegistryEClass, REMOTE_SERVICE_REGISTRY__IMPLEMENTATIONS);
		createEReference(remoteServiceRegistryEClass, REMOTE_SERVICE_REGISTRY__PROVIDERS);
		createEOperation(remoteServiceRegistryEClass, REMOTE_SERVICE_REGISTRY___PUBLISH_IMPLEMENTATION__SERVICEPROVIDER_SERVICEIMPLEMENTATION);
		createEOperation(remoteServiceRegistryEClass, REMOTE_SERVICE_REGISTRY___WITHDRAW_IMPLEMENTATION__SERVICEPROVIDER_SERVICEIMPLEMENTATION);
		createEOperation(remoteServiceRegistryEClass, REMOTE_SERVICE_REGISTRY___ADD_CATALOG_ENTRY__SERVICEINTERFACE_STRING);
		createEOperation(remoteServiceRegistryEClass, REMOTE_SERVICE_REGISTRY___DEPRECATE_CATALOG_ENTRY__SERVICEINTERFACE_STRING);
		createEOperation(remoteServiceRegistryEClass, REMOTE_SERVICE_REGISTRY___REMOVE_CATALOG_ENTRY__SERVICEINTERFACE_STRING);

		capabilityEClass = createEClass(CAPABILITY);
		createEAttribute(capabilityEClass, CAPABILITY__NAMESPACE);
		createEReference(capabilityEClass, CAPABILITY__ATTRIBUTES);

		requirementEClass = createEClass(REQUIREMENT);
		createEAttribute(requirementEClass, REQUIREMENT__NAMESPACE);
		createEAttribute(requirementEClass, REQUIREMENT__FILTER);
		createEAttribute(requirementEClass, REQUIREMENT__OPTIONAL);

		consumerCapabilityEClass = createEClass(CONSUMER_CAPABILITY);
		createEAttribute(consumerCapabilityEClass, CONSUMER_CAPABILITY__CONSUMER_ID);
		createEAttribute(consumerCapabilityEClass, CONSUMER_CAPABILITY__SUPPORTED_FLAVORS);
		createEReference(consumerCapabilityEClass, CONSUMER_CAPABILITY__PROPERTIES);
		createEReference(consumerCapabilityEClass, CONSUMER_CAPABILITY__REQUIREMENTS);

		publishHookEClass = createEClass(PUBLISH_HOOK);
		createEOperation(publishHookEClass, PUBLISH_HOOK___ON_PUBLISH__SERVICEPROVIDER_SERVICEIMPLEMENTATION);
		createEOperation(publishHookEClass, PUBLISH_HOOK___ON_WITHDRAW__SERVICEPROVIDER_SERVICEIMPLEMENTATION);

		discoveryHookEClass = createEClass(DISCOVERY_HOOK);
		createEOperation(discoveryHookEClass, DISCOVERY_HOOK___ON_LOOKUP__STRING_STRING_CONSUMERCAPABILITY);
		createEOperation(discoveryHookEClass, DISCOVERY_HOOK___FILTER_REFERENCES__CONSUMERCAPABILITY_ELIST);
		createEOperation(discoveryHookEClass, DISCOVERY_HOOK___ON_SUBSCRIBE__SERVICELISTENER);

		distributionHookEClass = createEClass(DISTRIBUTION_HOOK);
		createEOperation(distributionHookEClass, DISTRIBUTION_HOOK___ON_OUTBOUND__SERVICEEVENT);
		createEOperation(distributionHookEClass, DISTRIBUTION_HOOK___ON_INBOUND__SERVICEEVENT);

		languageBindingEClass = createEClass(LANGUAGE_BINDING);
		createEReference(languageBindingEClass, LANGUAGE_BINDING__SERVICE_INTERFACES);
		createEAttribute(languageBindingEClass, LANGUAGE_BINDING__TARGET_PACKAGE);
		createEAttribute(languageBindingEClass, LANGUAGE_BINDING__FILE_HEADER);
		createEReference(languageBindingEClass, LANGUAGE_BINDING__TYPE_MAPPINGS);
		createEReference(languageBindingEClass, LANGUAGE_BINDING__PACKAGE_MAPPINGS);

		typeMappingEClass = createEClass(TYPE_MAPPING);
		createEAttribute(typeMappingEClass, TYPE_MAPPING__NEUTRAL_TYPE);
		createEAttribute(typeMappingEClass, TYPE_MAPPING__TARGET);
		createEAttribute(typeMappingEClass, TYPE_MAPPING__GENERATED);

		packageMappingEClass = createEClass(PACKAGE_MAPPING);
		createEAttribute(packageMappingEClass, PACKAGE_MAPPING__NS_URI);
		createEAttribute(packageMappingEClass, PACKAGE_MAPPING__TARGET);

		javaBindingEClass = createEClass(JAVA_BINDING);
		createEAttribute(javaBindingEClass, JAVA_BINDING__API_TYPE);

		typeScriptBindingEClass = createEClass(TYPE_SCRIPT_BINDING);

		pythonBindingEClass = createEClass(PYTHON_BINDING);

		argumentEClass = createEClass(ARGUMENT);
		createEReference(argumentEClass, ARGUMENT__PARAMETER);
		createEReference(argumentEClass, ARGUMENT__VALUE);

		serviceInvocationEClass = createEClass(SERVICE_INVOCATION);
		createEReference(serviceInvocationEClass, SERVICE_INVOCATION__OPERATION);
		createEReference(serviceInvocationEClass, SERVICE_INVOCATION__ARGUMENTS);

		serviceInvocationResultEClass = createEClass(SERVICE_INVOCATION_RESULT);
		createEReference(serviceInvocationResultEClass, SERVICE_INVOCATION_RESULT__VALUE);
		createEReference(serviceInvocationResultEClass, SERVICE_INVOCATION_RESULT__DIAGNOSTIC);

		// Create enums
		serviceScopeEEnum = createEEnum(SERVICE_SCOPE);
		referenceCardinalityEEnum = createEEnum(REFERENCE_CARDINALITY);
		referencePolicyEEnum = createEEnum(REFERENCE_POLICY);
		referencePolicyOptionEEnum = createEEnum(REFERENCE_POLICY_OPTION);
		configurationPolicyEEnum = createEEnum(CONFIGURATION_POLICY);
		componentStateEEnum = createEEnum(COMPONENT_STATE);
		serviceEventTypeEEnum = createEEnum(SERVICE_EVENT_TYPE);
		fieldOptionEEnum = createEEnum(FIELD_OPTION);
		collectionTypeEEnum = createEEnum(COLLECTION_TYPE);
		lifecycleHookKindEEnum = createEEnum(LIFECYCLE_HOOK_KIND);
		referenceBindingKindEEnum = createEEnum(REFERENCE_BINDING_KIND);
		diagnosticSeverityEEnum = createEEnum(DIAGNOSTIC_SEVERITY);
		flavorKindEEnum = createEEnum(FLAVOR_KIND);
		httpMethodEEnum = createEEnum(HTTP_METHOD);
		parameterBindingEEnum = createEEnum(PARAMETER_BINDING);
		deliveryEEnum = createEEnum(DELIVERY);
		overflowPolicyEEnum = createEEnum(OVERFLOW_POLICY);
		messagingQosEEnum = createEEnum(MESSAGING_QOS);
		registryKindEEnum = createEEnum(REGISTRY_KIND);
		expressionLanguageEEnum = createEEnum(EXPRESSION_LANGUAGE);
		catalogStatusEEnum = createEEnum(CATALOG_STATUS);
		updatePolicyEEnum = createEEnum(UPDATE_POLICY);
		connectionStateEEnum = createEEnum(CONNECTION_STATE);
		securitySchemeKindEEnum = createEEnum(SECURITY_SCHEME_KIND);
		apiKeyLocationEEnum = createEEnum(API_KEY_LOCATION);
		apiTypeEEnum = createEEnum(API_TYPE);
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
		propertyEClass.getESuperTypes().add(this.getNamedElement());
		stringPropertyEClass.getESuperTypes().add(this.getProperty());
		intPropertyEClass.getESuperTypes().add(this.getProperty());
		longPropertyEClass.getESuperTypes().add(this.getProperty());
		doublePropertyEClass.getESuperTypes().add(this.getProperty());
		floatPropertyEClass.getESuperTypes().add(this.getProperty());
		shortPropertyEClass.getESuperTypes().add(this.getProperty());
		boolPropertyEClass.getESuperTypes().add(this.getProperty());
		stringListPropertyEClass.getESuperTypes().add(this.getProperty());
		eObjectPropertyEClass.getESuperTypes().add(this.getProperty());
		eObjectListPropertyEClass.getESuperTypes().add(this.getProperty());
		valueListPropertyEClass.getESuperTypes().add(this.getProperty());
		serviceOperationEClass.getESuperTypes().add(this.getNamedElement());
		parameterEClass.getESuperTypes().add(this.getNamedElement());
		requiredConstraintEClass.getESuperTypes().add(this.getParameterConstraint());
		numericRangeConstraintEClass.getESuperTypes().add(this.getParameterConstraint());
		stringPatternConstraintEClass.getESuperTypes().add(this.getParameterConstraint());
		enumerationConstraintEClass.getESuperTypes().add(this.getParameterConstraint());
		expressionConstraintEClass.getESuperTypes().add(this.getParameterConstraint());
		expressionConstraintEClass.getESuperTypes().add(this.getNamedElement());
		invariantEClass.getESuperTypes().add(this.getNamedElement());
		collectionSizeConstraintEClass.getESuperTypes().add(this.getParameterConstraint());
		serviceExceptionEClass.getESuperTypes().add(this.getNamedElement());
		serviceExceptionEClass.getESuperTypes().add(this.getVersionedElement());
		serviceInterfaceEClass.getESuperTypes().add(this.getNamedElement());
		serviceInterfaceEClass.getESuperTypes().add(this.getVersionedElement());
		lifecycleHookEClass.getESuperTypes().add(this.getNamedElement());
		referenceBindingEClass.getESuperTypes().add(this.getNamedElement());
		componentReferenceEClass.getESuperTypes().add(this.getNamedElement());
		componentDescriptionEClass.getESuperTypes().add(this.getNamedElement());
		serviceProviderEClass.getESuperTypes().add(this.getNamedElement());
		serviceProviderEClass.getESuperTypes().add(this.getVersionedElement());
		serviceImplementationEClass.getESuperTypes().add(this.getNamedElement());
		serviceImplementationEClass.getESuperTypes().add(this.getVersionedElement());
		serviceFlavorEClass.getESuperTypes().add(this.getNamedElement());
		restFlavorEClass.getESuperTypes().add(this.getServiceFlavor());
		messagingFlavorEClass.getESuperTypes().add(this.getServiceFlavor());
		serviceOperationFlavorEClass.getESuperTypes().add(this.getNamedElement());
		restOperationFlavorEClass.getESuperTypes().add(this.getServiceOperationFlavor());
		messagingOperationFlavorEClass.getESuperTypes().add(this.getServiceOperationFlavor());
		securitySchemeEClass.getESuperTypes().add(this.getNamedElement());
		bearerTokenSchemeEClass.getESuperTypes().add(this.getSecurityScheme());
		mutualTlsSchemeEClass.getESuperTypes().add(this.getSecurityScheme());
		connectionSchemeEClass.getESuperTypes().add(this.getSecurityScheme());
		apiKeySchemeEClass.getESuperTypes().add(this.getSecurityScheme());
		componentConfigurationEClass.getESuperTypes().add(this.getNamedElement());
		serviceRegistryEClass.getESuperTypes().add(this.getNamedElement());
		localServiceRegistryEClass.getESuperTypes().add(this.getServiceRegistry());
		remoteServiceRegistryEClass.getESuperTypes().add(this.getServiceRegistry());
		languageBindingEClass.getESuperTypes().add(this.getNamedElement());
		javaBindingEClass.getESuperTypes().add(this.getLanguageBinding());
		typeScriptBindingEClass.getESuperTypes().add(this.getLanguageBinding());
		pythonBindingEClass.getESuperTypes().add(this.getLanguageBinding());

		// Initialize classes, features, and operations; add parameters
		initEClass(namedElementEClass, NamedElement.class, "NamedElement", IS_ABSTRACT, IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getNamedElement_Name(), ecorePackage.getEString(), "name", null, 1, 1, NamedElement.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(versionedElementEClass, VersionedElement.class, "VersionedElement", IS_ABSTRACT, IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getVersionedElement_Version(), ecorePackage.getEString(), "version", null, 0, 1, VersionedElement.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(propertyEClass, Property.class, "Property", IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);

		initEClass(stringPropertyEClass, StringProperty.class, "StringProperty", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getStringProperty_Value(), ecorePackage.getEString(), "value", null, 0, 1, StringProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(intPropertyEClass, IntProperty.class, "IntProperty", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getIntProperty_Value(), ecorePackage.getEInt(), "value", null, 0, 1, IntProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(longPropertyEClass, LongProperty.class, "LongProperty", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getLongProperty_Value(), ecorePackage.getELong(), "value", null, 0, 1, LongProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(doublePropertyEClass, DoubleProperty.class, "DoubleProperty", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getDoubleProperty_Value(), ecorePackage.getEDouble(), "value", null, 0, 1, DoubleProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(floatPropertyEClass, FloatProperty.class, "FloatProperty", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getFloatProperty_Value(), ecorePackage.getEFloat(), "value", null, 0, 1, FloatProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(shortPropertyEClass, ShortProperty.class, "ShortProperty", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getShortProperty_Value(), ecorePackage.getEShort(), "value", null, 0, 1, ShortProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(boolPropertyEClass, BoolProperty.class, "BoolProperty", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getBoolProperty_Value(), ecorePackage.getEBoolean(), "value", null, 0, 1, BoolProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(stringListPropertyEClass, StringListProperty.class, "StringListProperty", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getStringListProperty_Value(), ecorePackage.getEString(), "value", null, 0, -1, StringListProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, !IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(eObjectPropertyEClass, EObjectProperty.class, "EObjectProperty", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEReference(getEObjectProperty_Value(), ecorePackage.getEObject(), null, "value", null, 0, 1, EObjectProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(eObjectListPropertyEClass, EObjectListProperty.class, "EObjectListProperty", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEReference(getEObjectListProperty_Value(), ecorePackage.getEObject(), null, "value", null, 0, -1, EObjectListProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(valueListPropertyEClass, ValueListProperty.class, "ValueListProperty", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getValueListProperty_Type(), ecorePackage.getEString(), "type", null, 0, 1, ValueListProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getValueListProperty_EType(), ecorePackage.getEDataType(), null, "eType", null, 0, 1, ValueListProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getValueListProperty_Value(), ecorePackage.getEString(), "value", null, 0, -1, ValueListProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, !IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getValueListProperty_NullAt(), ecorePackage.getEInt(), "nullAt", null, 0, -1, ValueListProperty.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(serviceOperationEClass, ServiceOperation.class, "ServiceOperation", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getServiceOperation_Description(), ecorePackage.getEString(), "description", null, 0, 1, ServiceOperation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceOperation_Parameters(), this.getParameter(), null, "parameters", null, 0, -1, ServiceOperation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceOperation_ReturnValue(), this.getParameter(), null, "returnValue", null, 0, 1, ServiceOperation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceOperation_Exceptions(), this.getServiceException(), null, "exceptions", null, 0, -1, ServiceOperation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceOperation_Preconditions(), this.getInvariant(), null, "preconditions", null, 0, -1, ServiceOperation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceOperation_Postconditions(), this.getInvariant(), null, "postconditions", null, 0, -1, ServiceOperation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceOperation_Security(), this.getSecurityRequirement(), null, "security", null, 0, 1, ServiceOperation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceOperation_Properties(), this.getProperty(), null, "properties", null, 0, -1, ServiceOperation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(parameterEClass, Parameter.class, "Parameter", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getParameter_Index(), ecorePackage.getEInt(), "index", null, 1, 1, Parameter.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getParameter_Type(), ecorePackage.getEString(), "type", null, 0, 1, Parameter.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getParameter_EType(), ecorePackage.getEClassifier(), null, "eType", null, 0, 1, Parameter.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getParameter_LowerBound(), ecorePackage.getEInt(), "lowerBound", "1", 0, 1, Parameter.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getParameter_UpperBound(), ecorePackage.getEInt(), "upperBound", "1", 0, 1, Parameter.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getParameter_Optional(), ecorePackage.getEBoolean(), "optional", "false", 1, 1, Parameter.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getParameter_DefaultValue(), ecorePackage.getEString(), "defaultValue", null, 0, 1, Parameter.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getParameter_Description(), ecorePackage.getEString(), "description", null, 0, 1, Parameter.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getParameter_Delivery(), this.getDelivery(), "delivery", "VALUE", 1, 1, Parameter.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getParameter_Overflow(), this.getOverflowPolicy(), "overflow", "FAIL", 1, 1, Parameter.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getParameter_Constraints(), this.getParameterConstraint(), null, "constraints", null, 0, -1, Parameter.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(parameterConstraintEClass, ParameterConstraint.class, "ParameterConstraint", IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);

		initEClass(requiredConstraintEClass, RequiredConstraint.class, "RequiredConstraint", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);

		initEClass(numericRangeConstraintEClass, NumericRangeConstraint.class, "NumericRangeConstraint", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getNumericRangeConstraint_Min(), ecorePackage.getEDoubleObject(), "min", null, 0, 1, NumericRangeConstraint.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getNumericRangeConstraint_Max(), ecorePackage.getEDoubleObject(), "max", null, 0, 1, NumericRangeConstraint.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getNumericRangeConstraint_InclusiveMin(), ecorePackage.getEBoolean(), "inclusiveMin", "true", 1, 1, NumericRangeConstraint.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getNumericRangeConstraint_InclusiveMax(), ecorePackage.getEBoolean(), "inclusiveMax", "true", 1, 1, NumericRangeConstraint.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(stringPatternConstraintEClass, StringPatternConstraint.class, "StringPatternConstraint", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getStringPatternConstraint_Pattern(), ecorePackage.getEString(), "pattern", null, 1, 1, StringPatternConstraint.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getStringPatternConstraint_MinLength(), ecorePackage.getEIntegerObject(), "minLength", null, 0, 1, StringPatternConstraint.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getStringPatternConstraint_MaxLength(), ecorePackage.getEIntegerObject(), "maxLength", null, 0, 1, StringPatternConstraint.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(enumerationConstraintEClass, EnumerationConstraint.class, "EnumerationConstraint", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getEnumerationConstraint_AllowedValues(), ecorePackage.getEString(), "allowedValues", null, 1, -1, EnumerationConstraint.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(expressionConstraintEClass, ExpressionConstraint.class, "ExpressionConstraint", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getExpressionConstraint_Language(), this.getExpressionLanguage(), "language", "OCL", 1, 1, ExpressionConstraint.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getExpressionConstraint_Expression(), ecorePackage.getEString(), "expression", null, 1, 1, ExpressionConstraint.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getExpressionConstraint_Message(), ecorePackage.getEString(), "message", null, 0, 1, ExpressionConstraint.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(invariantEClass, Invariant.class, "Invariant", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getInvariant_Language(), this.getExpressionLanguage(), "language", "OCL", 1, 1, Invariant.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getInvariant_Expression(), ecorePackage.getEString(), "expression", null, 1, 1, Invariant.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getInvariant_Message(), ecorePackage.getEString(), "message", null, 0, 1, Invariant.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(collectionSizeConstraintEClass, CollectionSizeConstraint.class, "CollectionSizeConstraint", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getCollectionSizeConstraint_MinSize(), ecorePackage.getEIntegerObject(), "minSize", null, 0, 1, CollectionSizeConstraint.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getCollectionSizeConstraint_MaxSize(), ecorePackage.getEIntegerObject(), "maxSize", null, 0, 1, CollectionSizeConstraint.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(serviceExceptionEClass, ServiceException.class, "ServiceException", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getServiceException_Description(), ecorePackage.getEString(), "description", null, 0, 1, ServiceException.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceException_Type(), ecorePackage.getEString(), "type", null, 1, 1, ServiceException.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceException_Properties(), this.getProperty(), null, "properties", null, 0, -1, ServiceException.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(serviceInterfaceEClass, ServiceInterface.class, "ServiceInterface", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getServiceInterface_Description(), ecorePackage.getEString(), "description", null, 0, 1, ServiceInterface.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceInterface_Operations(), this.getServiceOperation(), null, "operations", null, 0, -1, ServiceInterface.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceInterface_Exceptions(), this.getServiceException(), null, "exceptions", null, 0, -1, ServiceInterface.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceInterface_Invariants(), this.getInvariant(), null, "invariants", null, 0, -1, ServiceInterface.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceInterface_Status(), this.getCatalogStatus(), "status", "ACTIVE", 1, 1, ServiceInterface.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceInterface_DeprecationReason(), ecorePackage.getEString(), "deprecationReason", null, 0, 1, ServiceInterface.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceInterface_AddedBy(), ecorePackage.getEString(), "addedBy", null, 0, 1, ServiceInterface.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceInterface_DeprecatedBy(), ecorePackage.getEString(), "deprecatedBy", null, 0, 1, ServiceInterface.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceInterface_ReplacedBy(), this.getServiceInterface(), null, "replacedBy", null, 0, 1, ServiceInterface.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceInterface_UpdatePolicy(), this.getUpdatePolicy(), "updatePolicy", null, 1, 1, ServiceInterface.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceInterface_Security(), this.getSecurityRequirement(), null, "security", null, 0, 1, ServiceInterface.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceInterface_Models(), this.getModelReference(), null, "models", null, 0, -1, ServiceInterface.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceInterface_Tags(), ecorePackage.getEString(), "tags", null, 0, -1, ServiceInterface.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(modelReferenceEClass, ModelReference.class, "ModelReference", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getModelReference_NsURI(), ecorePackage.getEString(), "nsURI", null, 1, 1, ModelReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getModelReference_Fingerprint(), ecorePackage.getEString(), "fingerprint", null, 0, 1, ModelReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(lifecycleHookEClass, LifecycleHook.class, "LifecycleHook", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getLifecycleHook_Kind(), this.getLifecycleHookKind(), "kind", null, 1, 1, LifecycleHook.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getLifecycleHook_Parameter(), ecorePackage.getEInt(), "parameter", null, 0, 1, LifecycleHook.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(referenceBindingEClass, ReferenceBinding.class, "ReferenceBinding", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getReferenceBinding_Kind(), this.getReferenceBindingKind(), "kind", null, 1, 1, ReferenceBinding.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getReferenceBinding_FieldOption(), this.getFieldOption(), "fieldOption", null, 0, 1, ReferenceBinding.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(componentReferenceEClass, ComponentReference.class, "ComponentReference", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getComponentReference_InterfaceName(), ecorePackage.getEString(), "interfaceName", null, 1, 1, ComponentReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentReference_Cardinality(), this.getReferenceCardinality(), "cardinality", "ONE", 1, 1, ComponentReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentReference_Policy(), this.getReferencePolicy(), "policy", "STATIC", 1, 1, ComponentReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentReference_PolicyOption(), this.getReferencePolicyOption(), "policyOption", "RELUCTANT", 1, 1, ComponentReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentReference_Target(), ecorePackage.getEString(), "target", null, 0, 1, ComponentReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentReference_Scope(), this.getServiceScope(), "scope", "BUNDLE", 1, 1, ComponentReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentReference_CollectionType(), this.getCollectionType(), "collectionType", null, 0, 1, ComponentReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentReference_Parameter(), ecorePackage.getEInt(), "parameter", null, 0, 1, ComponentReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getComponentReference_Bindings(), this.getReferenceBinding(), null, "bindings", null, 0, -1, ComponentReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(componentDescriptionEClass, ComponentDescription.class, "ComponentDescription", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getComponentDescription_Factory(), ecorePackage.getEString(), "factory", null, 0, 1, ComponentDescription.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentDescription_Scope(), this.getServiceScope(), "scope", "SINGLETON", 1, 1, ComponentDescription.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentDescription_ImplementationId(), ecorePackage.getEString(), "implementationId", null, 1, 1, ComponentDescription.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentDescription_DefaultEnabled(), ecorePackage.getEBoolean(), "defaultEnabled", "true", 1, 1, ComponentDescription.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentDescription_Immediate(), ecorePackage.getEBoolean(), "immediate", "false", 1, 1, ComponentDescription.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentDescription_ConfigurationPolicy(), this.getConfigurationPolicy(), "configurationPolicy", "OPTIONAL", 1, 1, ComponentDescription.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentDescription_ConfigurationPid(), ecorePackage.getEString(), "configurationPid", null, 0, -1, ComponentDescription.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getComponentDescription_ServiceInterfaces(), this.getServiceInterface(), null, "serviceInterfaces", null, 0, -1, ComponentDescription.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getComponentDescription_Properties(), this.getProperty(), null, "properties", null, 0, -1, ComponentDescription.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getComponentDescription_FactoryProperties(), this.getProperty(), null, "factoryProperties", null, 0, -1, ComponentDescription.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getComponentDescription_References(), this.getComponentReference(), null, "references", null, 0, -1, ComponentDescription.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getComponentDescription_LifecycleHooks(), this.getLifecycleHook(), null, "lifecycleHooks", null, 0, -1, ComponentDescription.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getComponentDescription_Provider(), this.getServiceProvider(), null, "provider", null, 0, 1, ComponentDescription.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(serviceProviderEClass, ServiceProvider.class, "ServiceProvider", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getServiceProvider_SymbolicName(), ecorePackage.getEString(), "symbolicName", null, 1, 1, ServiceProvider.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceProvider_Descriptions(), this.getComponentDescription(), null, "descriptions", null, 0, -1, ServiceProvider.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceProvider_Implementations(), this.getServiceImplementation(), null, "implementations", null, 0, -1, ServiceProvider.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(serviceImplementationEClass, ServiceImplementation.class, "ServiceImplementation", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getServiceImplementation_Description(), ecorePackage.getEString(), "description", null, 0, 1, ServiceImplementation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceImplementation_ImplementationId(), ecorePackage.getEString(), "implementationId", null, 1, 1, ServiceImplementation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceImplementation_ServiceInterfaces(), this.getServiceInterface(), null, "serviceInterfaces", null, 1, -1, ServiceImplementation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceImplementation_Flavors(), this.getServiceFlavor(), null, "flavors", null, 0, -1, ServiceImplementation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceImplementation_Properties(), this.getProperty(), null, "properties", null, 0, -1, ServiceImplementation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceImplementation_ComponentDescription(), this.getComponentDescription(), null, "componentDescription", null, 0, 1, ServiceImplementation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceImplementation_UpdatePolicy(), this.getUpdatePolicy(), "updatePolicy", null, 1, 1, ServiceImplementation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceImplementation_Replaces(), this.getServiceImplementation(), null, "replaces", null, 0, 1, ServiceImplementation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceImplementation_CutoverGraceMillis(), ecorePackage.getELong(), "cutoverGraceMillis", null, 0, 1, ServiceImplementation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceImplementation_Capabilities(), this.getCapability(), null, "capabilities", null, 0, -1, ServiceImplementation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceImplementation_Tags(), ecorePackage.getEString(), "tags", null, 0, -1, ServiceImplementation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(serviceFlavorEClass, ServiceFlavor.class, "ServiceFlavor", IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getServiceFlavor_Kind(), this.getFlavorKind(), "kind", null, 1, 1, ServiceFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceFlavor_OperationFlavors(), this.getServiceOperationFlavor(), null, "operationFlavors", null, 0, -1, ServiceFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceFlavor_Capabilities(), this.getCapability(), null, "capabilities", null, 0, -1, ServiceFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceFlavor_SecuritySchemes(), this.getSecurityScheme(), null, "securitySchemes", null, 0, -1, ServiceFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(restFlavorEClass, RestFlavor.class, "RestFlavor", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getRestFlavor_Host(), ecorePackage.getEString(), "host", null, 0, 1, RestFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getRestFlavor_BasePath(), ecorePackage.getEString(), "basePath", null, 1, 1, RestFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getRestFlavor_ContentTypes(), ecorePackage.getEString(), "contentTypes", null, 0, -1, RestFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(messagingFlavorEClass, MessagingFlavor.class, "MessagingFlavor", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getMessagingFlavor_Brokers(), ecorePackage.getEString(), "brokers", null, 1, -1, MessagingFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getMessagingFlavor_Channel(), ecorePackage.getEString(), "channel", null, 1, 1, MessagingFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getMessagingFlavor_ReplyChannel(), ecorePackage.getEString(), "replyChannel", null, 0, 1, MessagingFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getMessagingFlavor_Exchange(), ecorePackage.getEString(), "exchange", null, 0, 1, MessagingFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getMessagingFlavor_DefaultQos(), this.getMessagingQos(), "defaultQos", "AT_LEAST_ONCE", 1, 1, MessagingFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(serviceOperationFlavorEClass, ServiceOperationFlavor.class, "ServiceOperationFlavor", IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEReference(getServiceOperationFlavor_Operation(), this.getServiceOperation(), null, "operation", null, 1, 1, ServiceOperationFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceOperationFlavor_Consumes(), ecorePackage.getEString(), "consumes", null, 0, -1, ServiceOperationFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceOperationFlavor_Produces(), ecorePackage.getEString(), "produces", null, 0, -1, ServiceOperationFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(restOperationFlavorEClass, RestOperationFlavor.class, "RestOperationFlavor", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getRestOperationFlavor_Method(), this.getHttpMethod(), "method", null, 1, 1, RestOperationFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getRestOperationFlavor_Path(), ecorePackage.getEString(), "path", null, 0, 1, RestOperationFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getRestOperationFlavor_ReturnCodes(), ecorePackage.getEInt(), "returnCodes", null, 0, -1, RestOperationFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getRestOperationFlavor_ParameterBindings(), this.getRestParameterBinding(), null, "parameterBindings", null, 0, -1, RestOperationFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getRestOperationFlavor_ExceptionBindings(), this.getRestExceptionBinding(), null, "exceptionBindings", null, 0, -1, RestOperationFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(restParameterBindingEClass, RestParameterBinding.class, "RestParameterBinding", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEReference(getRestParameterBinding_Parameter(), this.getParameter(), null, "parameter", null, 1, 1, RestParameterBinding.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getRestParameterBinding_Binding(), this.getParameterBinding(), "binding", null, 1, 1, RestParameterBinding.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getRestParameterBinding_WireName(), ecorePackage.getEString(), "wireName", null, 0, 1, RestParameterBinding.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(restExceptionBindingEClass, RestExceptionBinding.class, "RestExceptionBinding", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEReference(getRestExceptionBinding_Exception(), this.getServiceException(), null, "exception", null, 1, 1, RestExceptionBinding.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getRestExceptionBinding_Status(), ecorePackage.getEInt(), "status", "500", 1, 1, RestExceptionBinding.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(messagingOperationFlavorEClass, MessagingOperationFlavor.class, "MessagingOperationFlavor", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getMessagingOperationFlavor_Channel(), ecorePackage.getEString(), "channel", null, 0, 1, MessagingOperationFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getMessagingOperationFlavor_ReplyChannel(), ecorePackage.getEString(), "replyChannel", null, 0, 1, MessagingOperationFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getMessagingOperationFlavor_Qos(), this.getMessagingQos(), "qos", null, 0, 1, MessagingOperationFlavor.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(securityRequirementEClass, SecurityRequirement.class, "SecurityRequirement", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getSecurityRequirement_Authenticated(), ecorePackage.getEBoolean(), "authenticated", null, 0, 1, SecurityRequirement.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getSecurityRequirement_Scopes(), ecorePackage.getEString(), "scopes", null, 0, -1, SecurityRequirement.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(securitySchemeEClass, SecurityScheme.class, "SecurityScheme", IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getSecurityScheme_Kind(), this.getSecuritySchemeKind(), "kind", null, 1, 1, SecurityScheme.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(bearerTokenSchemeEClass, BearerTokenScheme.class, "BearerTokenScheme", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getBearerTokenScheme_Issuer(), ecorePackage.getEString(), "issuer", null, 1, 1, BearerTokenScheme.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getBearerTokenScheme_Audiences(), ecorePackage.getEString(), "audiences", null, 0, -1, BearerTokenScheme.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getBearerTokenScheme_JwksUri(), ecorePackage.getEString(), "jwksUri", null, 0, 1, BearerTokenScheme.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getBearerTokenScheme_ScopeClaim(), ecorePackage.getEString(), "scopeClaim", null, 0, 1, BearerTokenScheme.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(mutualTlsSchemeEClass, MutualTlsScheme.class, "MutualTlsScheme", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getMutualTlsScheme_TrustedIssuers(), ecorePackage.getEString(), "trustedIssuers", null, 0, -1, MutualTlsScheme.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(connectionSchemeEClass, ConnectionScheme.class, "ConnectionScheme", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);

		initEClass(apiKeySchemeEClass, ApiKeyScheme.class, "ApiKeyScheme", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getApiKeyScheme_In(), this.getApiKeyLocation(), "in", null, 1, 1, ApiKeyScheme.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getApiKeyScheme_ParameterName(), ecorePackage.getEString(), "parameterName", null, 1, 1, ApiKeyScheme.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(principalEClass, Principal.class, "Principal", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getPrincipal_Subject(), ecorePackage.getEString(), "subject", null, 1, 1, Principal.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getPrincipal_Issuer(), ecorePackage.getEString(), "issuer", null, 0, 1, Principal.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getPrincipal_Scopes(), ecorePackage.getEString(), "scopes", null, 0, -1, Principal.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(serviceReferenceEClass, ServiceReference.class, "ServiceReference", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getServiceReference_Id(), ecorePackage.getEString(), "id", null, 1, 1, ServiceReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceReference_Properties(), this.getProperty(), null, "properties", null, 0, -1, ServiceReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceReference_Provider(), this.getServiceProvider(), null, "provider", null, 1, 1, ServiceReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceReference_Registration(), this.getServiceRegistration(), this.getServiceRegistration_Reference(), "registration", null, 0, 1, ServiceReference.class, IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		EOperation op = initEOperation(getServiceReference__GetProperty__String(), ecorePackage.getEJavaObject(), "getProperty", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, ecorePackage.getEString(), "key", 0, 1, IS_UNIQUE, IS_ORDERED);

		initEOperation(getServiceReference__GetPropertyKeys(), ecorePackage.getEString(), "getPropertyKeys", 0, -1, IS_UNIQUE, IS_ORDERED);

		initEClass(serviceRegistrationEClass, ServiceRegistration.class, "ServiceRegistration", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEReference(getServiceRegistration_Reference(), this.getServiceReference(), this.getServiceReference_Registration(), "reference", null, 1, 1, ServiceRegistration.class, IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceRegistration_Unregistered(), ecorePackage.getEBoolean(), "unregistered", "false", 1, 1, ServiceRegistration.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceRegistration_Provider(), this.getServiceProvider(), null, "provider", null, 1, 1, ServiceRegistration.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceRegistration_Implementation(), this.getServiceImplementation(), null, "implementation", null, 1, 1, ServiceRegistration.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceRegistration_UsingSessions(), this.getConsumerSession(), this.getConsumerSession_Acquisitions(), "usingSessions", null, 0, -1, ServiceRegistration.class, IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceRegistration_PublishedBy(), ecorePackage.getEString(), "publishedBy", null, 0, 1, ServiceRegistration.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceRegistration_Principal(), this.getPrincipal(), null, "principal", null, 0, 1, ServiceRegistration.class, IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceRegistration_Domain(), ecorePackage.getEString(), "domain", null, 0, 1, ServiceRegistration.class, IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceRegistration_ConsumerCount(), ecorePackage.getEInt(), "consumerCount", null, 0, 1, ServiceRegistration.class, IS_TRANSIENT, IS_VOLATILE, !IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, IS_DERIVED, IS_ORDERED);

		initEOperation(getServiceRegistration__Unregister(), null, "unregister", 0, 1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getServiceRegistration__SetProperties__EList(), null, "setProperties", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getProperty(), "props", 0, -1, IS_UNIQUE, IS_ORDERED);

		initEClass(consumerSessionEClass, ConsumerSession.class, "ConsumerSession", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getConsumerSession_ConsumerId(), ecorePackage.getEString(), "consumerId", null, 1, 1, ConsumerSession.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConsumerSession_Origin(), ecorePackage.getEString(), "origin", null, 0, 1, ConsumerSession.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConsumerSession_Principal(), this.getPrincipal(), null, "principal", null, 0, 1, ConsumerSession.class, IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConsumerSession_Domain(), ecorePackage.getEString(), "domain", null, 0, 1, ConsumerSession.class, IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConsumerSession_LastRenewal(), ecorePackage.getEDate(), "lastRenewal", null, 0, 1, ConsumerSession.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConsumerSession_Capabilities(), this.getConsumerCapability(), null, "capabilities", null, 0, 1, ConsumerSession.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConsumerSession_Acquisitions(), this.getServiceRegistration(), this.getServiceRegistration_UsingSessions(), "acquisitions", null, 0, -1, ConsumerSession.class, IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(componentConfigurationEClass, ComponentConfiguration.class, "ComponentConfiguration", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getComponentConfiguration_Id(), ecorePackage.getEString(), "id", null, 1, 1, ComponentConfiguration.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getComponentConfiguration_Description(), this.getComponentDescription(), null, "description", null, 1, 1, ComponentConfiguration.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getComponentConfiguration_State(), this.getComponentState(), "state", null, 1, 1, ComponentConfiguration.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getComponentConfiguration_Properties(), this.getProperty(), null, "properties", null, 0, -1, ComponentConfiguration.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getComponentConfiguration_SatisfiedReferences(), this.getSatisfiedReference(), null, "satisfiedReferences", null, 0, -1, ComponentConfiguration.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getComponentConfiguration_UnsatisfiedReferences(), this.getUnsatisfiedReference(), null, "unsatisfiedReferences", null, 0, -1, ComponentConfiguration.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getComponentConfiguration_Failure(), this.getDiagnostic(), null, "failure", null, 0, 1, ComponentConfiguration.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getComponentConfiguration_Service(), this.getServiceReference(), null, "service", null, 0, 1, ComponentConfiguration.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(satisfiedReferenceEClass, SatisfiedReference.class, "SatisfiedReference", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getSatisfiedReference_Name(), ecorePackage.getEString(), "name", null, 1, 1, SatisfiedReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getSatisfiedReference_Target(), ecorePackage.getEString(), "target", null, 0, 1, SatisfiedReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getSatisfiedReference_BoundServices(), this.getServiceReference(), null, "boundServices", null, 0, -1, SatisfiedReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(unsatisfiedReferenceEClass, UnsatisfiedReference.class, "UnsatisfiedReference", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getUnsatisfiedReference_Name(), ecorePackage.getEString(), "name", null, 1, 1, UnsatisfiedReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getUnsatisfiedReference_Target(), ecorePackage.getEString(), "target", null, 0, 1, UnsatisfiedReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getUnsatisfiedReference_TargetServices(), this.getServiceReference(), null, "targetServices", null, 0, -1, UnsatisfiedReference.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(diagnosticEClass, Diagnostic.class, "Diagnostic", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getDiagnostic_Severity(), this.getDiagnosticSeverity(), "severity", "OK", 1, 1, Diagnostic.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getDiagnostic_Message(), ecorePackage.getEString(), "message", null, 0, 1, Diagnostic.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getDiagnostic_Source(), ecorePackage.getEString(), "source", null, 0, 1, Diagnostic.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getDiagnostic_Code(), ecorePackage.getEInt(), "code", "0", 1, 1, Diagnostic.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getDiagnostic_Data(), ecorePackage.getEString(), "data", null, 0, -1, Diagnostic.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getDiagnostic_Children(), this.getDiagnostic(), null, "children", null, 0, -1, Diagnostic.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(serviceEventEClass, ServiceEvent.class, "ServiceEvent", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getServiceEvent_Type(), this.getServiceEventType(), "type", null, 1, 1, ServiceEvent.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceEvent_Reference(), this.getServiceReference(), null, "reference", null, 1, 1, ServiceEvent.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceEvent_Timestamp(), ecorePackage.getEDate(), "timestamp", null, 0, 1, ServiceEvent.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getServiceEvent_ReasonCode(), ecorePackage.getEString(), "reasonCode", null, 0, 1, ServiceEvent.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(serviceListenerEClass, ServiceListener.class, "ServiceListener", IS_ABSTRACT, IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getServiceListener_Filter(), ecorePackage.getEString(), "filter", null, 0, 1, ServiceListener.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		op = initEOperation(getServiceListener__ServiceChanged__ServiceEvent(), null, "serviceChanged", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceEvent(), "event", 0, 1, IS_UNIQUE, IS_ORDERED);

		initEClass(serviceRegistryEClass, ServiceRegistry.class, "ServiceRegistry", IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getServiceRegistry_Kind(), this.getRegistryKind(), "kind", null, 1, 1, ServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceRegistry_PublishHooks(), this.getPublishHook(), null, "publishHooks", null, 0, -1, ServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceRegistry_DiscoveryHooks(), this.getDiscoveryHook(), null, "discoveryHooks", null, 0, -1, ServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceRegistry_DistributionHooks(), this.getDistributionHook(), null, "distributionHooks", null, 0, -1, ServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		op = initEOperation(getServiceRegistry__GetServiceReference__String(), this.getServiceReference(), "getServiceReference", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, ecorePackage.getEString(), "interfaceName", 0, 1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getServiceRegistry__GetServiceReferences__String_String_ConsumerCapability(), this.getServiceReference(), "getServiceReferences", 0, -1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, ecorePackage.getEString(), "interfaceName", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, ecorePackage.getEString(), "filter", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getConsumerCapability(), "capability", 0, 1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getServiceRegistry__GetAllServiceReferences__String_String_ConsumerCapability(), this.getServiceReference(), "getAllServiceReferences", 0, -1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, ecorePackage.getEString(), "interfaceName", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, ecorePackage.getEString(), "filter", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getConsumerCapability(), "capability", 0, 1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getServiceRegistry__AddServiceListener__ServiceListener(), null, "addServiceListener", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceListener(), "listener", 0, 1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getServiceRegistry__RemoveServiceListener__ServiceListener(), null, "removeServiceListener", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceListener(), "listener", 0, 1, IS_UNIQUE, IS_ORDERED);

		initEClass(localServiceRegistryEClass, LocalServiceRegistry.class, "LocalServiceRegistry", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEReference(getLocalServiceRegistry_References(), this.getServiceReference(), null, "references", null, 0, -1, LocalServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getLocalServiceRegistry_Registrations(), this.getServiceRegistration(), null, "registrations", null, 0, -1, LocalServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getLocalServiceRegistry_Sessions(), this.getConsumerSession(), null, "sessions", null, 0, -1, LocalServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getLocalServiceRegistry_Configurations(), this.getComponentConfiguration(), null, "configurations", null, 0, -1, LocalServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getLocalServiceRegistry_Providers(), this.getServiceProvider(), null, "providers", null, 0, -1, LocalServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getLocalServiceRegistry_Listeners(), this.getServiceListener(), null, "listeners", null, 0, -1, LocalServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getLocalServiceRegistry_Remote(), this.getRemoteServiceRegistry(), null, "remote", null, 0, 1, LocalServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getLocalServiceRegistry_ConnectionState(), this.getConnectionState(), "connectionState", "OFFLINE", 1, 1, LocalServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		op = initEOperation(getLocalServiceRegistry__RegisterService__ServiceProvider_ServiceImplementation_EList(), this.getServiceRegistration(), "registerService", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceProvider(), "provider", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceImplementation(), "implementation", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getProperty(), "props", 0, -1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getLocalServiceRegistry__FireServiceEvent__ServiceEvent(), null, "fireServiceEvent", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceEvent(), "event", 0, 1, IS_UNIQUE, IS_ORDERED);

		initEClass(remoteServiceRegistryEClass, RemoteServiceRegistry.class, "RemoteServiceRegistry", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getRemoteServiceRegistry_Endpoint(), ecorePackage.getEString(), "endpoint", null, 0, 1, RemoteServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getRemoteServiceRegistry_Catalog(), this.getServiceInterface(), null, "catalog", null, 0, -1, RemoteServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getRemoteServiceRegistry_Implementations(), this.getServiceImplementation(), null, "implementations", null, 0, -1, RemoteServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getRemoteServiceRegistry_Providers(), this.getServiceProvider(), null, "providers", null, 0, -1, RemoteServiceRegistry.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		op = initEOperation(getRemoteServiceRegistry__PublishImplementation__ServiceProvider_ServiceImplementation(), this.getDiagnostic(), "publishImplementation", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceProvider(), "provider", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceImplementation(), "implementation", 0, 1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getRemoteServiceRegistry__WithdrawImplementation__ServiceProvider_ServiceImplementation(), this.getDiagnostic(), "withdrawImplementation", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceProvider(), "provider", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceImplementation(), "implementation", 0, 1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getRemoteServiceRegistry__AddCatalogEntry__ServiceInterface_String(), this.getDiagnostic(), "addCatalogEntry", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceInterface(), "serviceInterface", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, ecorePackage.getEString(), "requestor", 0, 1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getRemoteServiceRegistry__DeprecateCatalogEntry__ServiceInterface_String(), this.getDiagnostic(), "deprecateCatalogEntry", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceInterface(), "serviceInterface", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, ecorePackage.getEString(), "requestor", 0, 1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getRemoteServiceRegistry__RemoveCatalogEntry__ServiceInterface_String(), this.getDiagnostic(), "removeCatalogEntry", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceInterface(), "serviceInterface", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, ecorePackage.getEString(), "requestor", 0, 1, IS_UNIQUE, IS_ORDERED);

		initEClass(capabilityEClass, Capability.class, "Capability", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getCapability_Namespace(), ecorePackage.getEString(), "namespace", null, 1, 1, Capability.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getCapability_Attributes(), this.getProperty(), null, "attributes", null, 0, -1, Capability.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(requirementEClass, Requirement.class, "Requirement", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getRequirement_Namespace(), ecorePackage.getEString(), "namespace", null, 1, 1, Requirement.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getRequirement_Filter(), ecorePackage.getEString(), "filter", null, 0, 1, Requirement.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getRequirement_Optional(), ecorePackage.getEBoolean(), "optional", null, 0, 1, Requirement.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(consumerCapabilityEClass, ConsumerCapability.class, "ConsumerCapability", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getConsumerCapability_ConsumerId(), ecorePackage.getEString(), "consumerId", null, 0, 1, ConsumerCapability.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getConsumerCapability_SupportedFlavors(), this.getFlavorKind(), "supportedFlavors", null, 1, -1, ConsumerCapability.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConsumerCapability_Properties(), this.getProperty(), null, "properties", null, 0, -1, ConsumerCapability.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getConsumerCapability_Requirements(), this.getRequirement(), null, "requirements", null, 0, -1, ConsumerCapability.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(publishHookEClass, PublishHook.class, "PublishHook", IS_ABSTRACT, IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);

		op = initEOperation(getPublishHook__OnPublish__ServiceProvider_ServiceImplementation(), this.getDiagnostic(), "onPublish", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceProvider(), "provider", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceImplementation(), "implementation", 0, 1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getPublishHook__OnWithdraw__ServiceProvider_ServiceImplementation(), this.getDiagnostic(), "onWithdraw", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceProvider(), "provider", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceImplementation(), "implementation", 0, 1, IS_UNIQUE, IS_ORDERED);

		initEClass(discoveryHookEClass, DiscoveryHook.class, "DiscoveryHook", IS_ABSTRACT, IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);

		op = initEOperation(getDiscoveryHook__OnLookup__String_String_ConsumerCapability(), this.getDiagnostic(), "onLookup", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, ecorePackage.getEString(), "interfaceName", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, ecorePackage.getEString(), "filter", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getConsumerCapability(), "capability", 0, 1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getDiscoveryHook__FilterReferences__ConsumerCapability_EList(), this.getServiceReference(), "filterReferences", 0, -1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getConsumerCapability(), "capability", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceReference(), "references", 0, -1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getDiscoveryHook__OnSubscribe__ServiceListener(), this.getDiagnostic(), "onSubscribe", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceListener(), "listener", 0, 1, IS_UNIQUE, IS_ORDERED);

		initEClass(distributionHookEClass, DistributionHook.class, "DistributionHook", IS_ABSTRACT, IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);

		op = initEOperation(getDistributionHook__OnOutbound__ServiceEvent(), this.getDiagnostic(), "onOutbound", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceEvent(), "event", 0, 1, IS_UNIQUE, IS_ORDERED);

		op = initEOperation(getDistributionHook__OnInbound__ServiceEvent(), this.getDiagnostic(), "onInbound", 0, 1, IS_UNIQUE, IS_ORDERED);
		addEParameter(op, this.getServiceEvent(), "event", 0, 1, IS_UNIQUE, IS_ORDERED);

		initEClass(languageBindingEClass, LanguageBinding.class, "LanguageBinding", IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEReference(getLanguageBinding_ServiceInterfaces(), this.getServiceInterface(), null, "serviceInterfaces", null, 1, -1, LanguageBinding.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getLanguageBinding_TargetPackage(), ecorePackage.getEString(), "targetPackage", null, 1, 1, LanguageBinding.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getLanguageBinding_FileHeader(), ecorePackage.getEString(), "fileHeader", null, 0, -1, LanguageBinding.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, !IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getLanguageBinding_TypeMappings(), this.getTypeMapping(), null, "typeMappings", null, 0, -1, LanguageBinding.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getLanguageBinding_PackageMappings(), this.getPackageMapping(), null, "packageMappings", null, 0, -1, LanguageBinding.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(typeMappingEClass, TypeMapping.class, "TypeMapping", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getTypeMapping_NeutralType(), ecorePackage.getEString(), "neutralType", null, 1, 1, TypeMapping.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getTypeMapping_Target(), ecorePackage.getEString(), "target", null, 1, 1, TypeMapping.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getTypeMapping_Generated(), ecorePackage.getEBoolean(), "generated", "false", 1, 1, TypeMapping.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(packageMappingEClass, PackageMapping.class, "PackageMapping", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getPackageMapping_NsURI(), ecorePackage.getEString(), "nsURI", null, 1, 1, PackageMapping.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEAttribute(getPackageMapping_Target(), ecorePackage.getEString(), "target", null, 1, 1, PackageMapping.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(javaBindingEClass, JavaBinding.class, "JavaBinding", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEAttribute(getJavaBinding_ApiType(), this.getApiType(), "apiType", "PROVIDER", 1, 1, JavaBinding.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_UNSETTABLE, !IS_ID, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(typeScriptBindingEClass, TypeScriptBinding.class, "TypeScriptBinding", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);

		initEClass(pythonBindingEClass, PythonBinding.class, "PythonBinding", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);

		initEClass(argumentEClass, Argument.class, "Argument", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEReference(getArgument_Parameter(), this.getParameter(), null, "parameter", null, 1, 1, Argument.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getArgument_Value(), this.getProperty(), null, "value", null, 0, 1, Argument.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(serviceInvocationEClass, ServiceInvocation.class, "ServiceInvocation", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEReference(getServiceInvocation_Operation(), this.getServiceOperation(), null, "operation", null, 1, 1, ServiceInvocation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, !IS_COMPOSITE, IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceInvocation_Arguments(), this.getArgument(), null, "arguments", null, 0, -1, ServiceInvocation.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		initEClass(serviceInvocationResultEClass, ServiceInvocationResult.class, "ServiceInvocationResult", !IS_ABSTRACT, !IS_INTERFACE, IS_GENERATED_INSTANCE_CLASS);
		initEReference(getServiceInvocationResult_Value(), this.getProperty(), null, "value", null, 0, 1, ServiceInvocationResult.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);
		initEReference(getServiceInvocationResult_Diagnostic(), this.getDiagnostic(), null, "diagnostic", null, 0, 1, ServiceInvocationResult.class, !IS_TRANSIENT, !IS_VOLATILE, IS_CHANGEABLE, IS_COMPOSITE, !IS_RESOLVE_PROXIES, !IS_UNSETTABLE, IS_UNIQUE, !IS_DERIVED, IS_ORDERED);

		// Initialize enums and add enum literals
		initEEnum(serviceScopeEEnum, ServiceScope.class, "ServiceScope");
		addEEnumLiteral(serviceScopeEEnum, ServiceScope.SINGLETON);
		addEEnumLiteral(serviceScopeEEnum, ServiceScope.BUNDLE);
		addEEnumLiteral(serviceScopeEEnum, ServiceScope.PROTOTYPE);

		initEEnum(referenceCardinalityEEnum, ReferenceCardinality.class, "ReferenceCardinality");
		addEEnumLiteral(referenceCardinalityEEnum, ReferenceCardinality.ZERO_OR_ONE);
		addEEnumLiteral(referenceCardinalityEEnum, ReferenceCardinality.ONE);
		addEEnumLiteral(referenceCardinalityEEnum, ReferenceCardinality.ZERO_OR_MANY);
		addEEnumLiteral(referenceCardinalityEEnum, ReferenceCardinality.ONE_OR_MANY);

		initEEnum(referencePolicyEEnum, ReferencePolicy.class, "ReferencePolicy");
		addEEnumLiteral(referencePolicyEEnum, ReferencePolicy.STATIC);
		addEEnumLiteral(referencePolicyEEnum, ReferencePolicy.DYNAMIC);

		initEEnum(referencePolicyOptionEEnum, ReferencePolicyOption.class, "ReferencePolicyOption");
		addEEnumLiteral(referencePolicyOptionEEnum, ReferencePolicyOption.RELUCTANT);
		addEEnumLiteral(referencePolicyOptionEEnum, ReferencePolicyOption.GREEDY);

		initEEnum(configurationPolicyEEnum, ConfigurationPolicy.class, "ConfigurationPolicy");
		addEEnumLiteral(configurationPolicyEEnum, ConfigurationPolicy.OPTIONAL);
		addEEnumLiteral(configurationPolicyEEnum, ConfigurationPolicy.REQUIRE);
		addEEnumLiteral(configurationPolicyEEnum, ConfigurationPolicy.IGNORE);

		initEEnum(componentStateEEnum, ComponentState.class, "ComponentState");
		addEEnumLiteral(componentStateEEnum, ComponentState.UNSATISFIED_CONFIGURATION);
		addEEnumLiteral(componentStateEEnum, ComponentState.UNSATISFIED_REFERENCE);
		addEEnumLiteral(componentStateEEnum, ComponentState.SATISFIED);
		addEEnumLiteral(componentStateEEnum, ComponentState.ACTIVE);
		addEEnumLiteral(componentStateEEnum, ComponentState.FAILED_ACTIVATION);

		initEEnum(serviceEventTypeEEnum, ServiceEventType.class, "ServiceEventType");
		addEEnumLiteral(serviceEventTypeEEnum, ServiceEventType.UNSPECIFIED);
		addEEnumLiteral(serviceEventTypeEEnum, ServiceEventType.REGISTERED);
		addEEnumLiteral(serviceEventTypeEEnum, ServiceEventType.MODIFIED);
		addEEnumLiteral(serviceEventTypeEEnum, ServiceEventType.UNREGISTERING);
		addEEnumLiteral(serviceEventTypeEEnum, ServiceEventType.MODIFIED_ENDMATCH);
		addEEnumLiteral(serviceEventTypeEEnum, ServiceEventType.UPGRADE_AVAILABLE);
		addEEnumLiteral(serviceEventTypeEEnum, ServiceEventType.RETIRED);

		initEEnum(fieldOptionEEnum, FieldOption.class, "FieldOption");
		addEEnumLiteral(fieldOptionEEnum, FieldOption.REPLACE);
		addEEnumLiteral(fieldOptionEEnum, FieldOption.UPDATE);

		initEEnum(collectionTypeEEnum, CollectionType.class, "CollectionType");
		addEEnumLiteral(collectionTypeEEnum, CollectionType.SERVICE);
		addEEnumLiteral(collectionTypeEEnum, CollectionType.REFERENCE);
		addEEnumLiteral(collectionTypeEEnum, CollectionType.SERVICEOBJECTS);
		addEEnumLiteral(collectionTypeEEnum, CollectionType.PROPERTIES);
		addEEnumLiteral(collectionTypeEEnum, CollectionType.TUPLE);

		initEEnum(lifecycleHookKindEEnum, LifecycleHookKind.class, "LifecycleHookKind");
		addEEnumLiteral(lifecycleHookKindEEnum, LifecycleHookKind.ACTIVATE);
		addEEnumLiteral(lifecycleHookKindEEnum, LifecycleHookKind.DEACTIVATE);
		addEEnumLiteral(lifecycleHookKindEEnum, LifecycleHookKind.MODIFIED);
		addEEnumLiteral(lifecycleHookKindEEnum, LifecycleHookKind.ACTIVATION_FIELD);

		initEEnum(referenceBindingKindEEnum, ReferenceBindingKind.class, "ReferenceBindingKind");
		addEEnumLiteral(referenceBindingKindEEnum, ReferenceBindingKind.BIND);
		addEEnumLiteral(referenceBindingKindEEnum, ReferenceBindingKind.UNBIND);
		addEEnumLiteral(referenceBindingKindEEnum, ReferenceBindingKind.UPDATED);
		addEEnumLiteral(referenceBindingKindEEnum, ReferenceBindingKind.FIELD);

		initEEnum(diagnosticSeverityEEnum, DiagnosticSeverity.class, "DiagnosticSeverity");
		addEEnumLiteral(diagnosticSeverityEEnum, DiagnosticSeverity.OK);
		addEEnumLiteral(diagnosticSeverityEEnum, DiagnosticSeverity.INFO);
		addEEnumLiteral(diagnosticSeverityEEnum, DiagnosticSeverity.WARNING);
		addEEnumLiteral(diagnosticSeverityEEnum, DiagnosticSeverity.ERROR);
		addEEnumLiteral(diagnosticSeverityEEnum, DiagnosticSeverity.CANCEL);

		initEEnum(flavorKindEEnum, FlavorKind.class, "FlavorKind");
		addEEnumLiteral(flavorKindEEnum, FlavorKind.REST);
		addEEnumLiteral(flavorKindEEnum, FlavorKind.MQTT);
		addEEnumLiteral(flavorKindEEnum, FlavorKind.AMQP);

		initEEnum(httpMethodEEnum, HttpMethod.class, "HttpMethod");
		addEEnumLiteral(httpMethodEEnum, HttpMethod.GET);
		addEEnumLiteral(httpMethodEEnum, HttpMethod.POST);
		addEEnumLiteral(httpMethodEEnum, HttpMethod.PUT);
		addEEnumLiteral(httpMethodEEnum, HttpMethod.PATCH);
		addEEnumLiteral(httpMethodEEnum, HttpMethod.DELETE);
		addEEnumLiteral(httpMethodEEnum, HttpMethod.HEAD);
		addEEnumLiteral(httpMethodEEnum, HttpMethod.OPTIONS);

		initEEnum(parameterBindingEEnum, ParameterBinding.class, "ParameterBinding");
		addEEnumLiteral(parameterBindingEEnum, ParameterBinding.BODY);
		addEEnumLiteral(parameterBindingEEnum, ParameterBinding.QUERY);
		addEEnumLiteral(parameterBindingEEnum, ParameterBinding.HEADER);
		addEEnumLiteral(parameterBindingEEnum, ParameterBinding.PATH);

		initEEnum(deliveryEEnum, Delivery.class, "Delivery");
		addEEnumLiteral(deliveryEEnum, Delivery.VALUE);
		addEEnumLiteral(deliveryEEnum, Delivery.PROMISE);
		addEEnumLiteral(deliveryEEnum, Delivery.STREAM);
		addEEnumLiteral(deliveryEEnum, Delivery.BROADCAST);

		initEEnum(overflowPolicyEEnum, OverflowPolicy.class, "OverflowPolicy");
		addEEnumLiteral(overflowPolicyEEnum, OverflowPolicy.FAIL);
		addEEnumLiteral(overflowPolicyEEnum, OverflowPolicy.DISCARD_OLDEST);
		addEEnumLiteral(overflowPolicyEEnum, OverflowPolicy.BLOCK);

		initEEnum(messagingQosEEnum, MessagingQos.class, "MessagingQos");
		addEEnumLiteral(messagingQosEEnum, MessagingQos.AT_MOST_ONCE);
		addEEnumLiteral(messagingQosEEnum, MessagingQos.AT_LEAST_ONCE);
		addEEnumLiteral(messagingQosEEnum, MessagingQos.EXACTLY_ONCE);

		initEEnum(registryKindEEnum, RegistryKind.class, "RegistryKind");
		addEEnumLiteral(registryKindEEnum, RegistryKind.LOCAL);
		addEEnumLiteral(registryKindEEnum, RegistryKind.REMOTE);

		initEEnum(expressionLanguageEEnum, ExpressionLanguage.class, "ExpressionLanguage");
		addEEnumLiteral(expressionLanguageEEnum, ExpressionLanguage.OCL);

		initEEnum(catalogStatusEEnum, CatalogStatus.class, "CatalogStatus");
		addEEnumLiteral(catalogStatusEEnum, CatalogStatus.ACTIVE);
		addEEnumLiteral(catalogStatusEEnum, CatalogStatus.DEPRECATED);

		initEEnum(updatePolicyEEnum, UpdatePolicy.class, "UpdatePolicy");
		addEEnumLiteral(updatePolicyEEnum, UpdatePolicy.UNSPECIFIED);
		addEEnumLiteral(updatePolicyEEnum, UpdatePolicy.EVERGREEN);
		addEEnumLiteral(updatePolicyEEnum, UpdatePolicy.DEPRECATE_AND_DRAIN);
		addEEnumLiteral(updatePolicyEEnum, UpdatePolicy.HARD_CUTOVER);

		initEEnum(connectionStateEEnum, ConnectionState.class, "ConnectionState");
		addEEnumLiteral(connectionStateEEnum, ConnectionState.CONNECTED);
		addEEnumLiteral(connectionStateEEnum, ConnectionState.DEGRADED);
		addEEnumLiteral(connectionStateEEnum, ConnectionState.OFFLINE);

		initEEnum(securitySchemeKindEEnum, SecuritySchemeKind.class, "SecuritySchemeKind");
		addEEnumLiteral(securitySchemeKindEEnum, SecuritySchemeKind.BEARER_TOKEN);
		addEEnumLiteral(securitySchemeKindEEnum, SecuritySchemeKind.MUTUAL_TLS);
		addEEnumLiteral(securitySchemeKindEEnum, SecuritySchemeKind.CONNECTION);
		addEEnumLiteral(securitySchemeKindEEnum, SecuritySchemeKind.API_KEY);

		initEEnum(apiKeyLocationEEnum, ApiKeyLocation.class, "ApiKeyLocation");
		addEEnumLiteral(apiKeyLocationEEnum, ApiKeyLocation.HEADER);
		addEEnumLiteral(apiKeyLocationEEnum, ApiKeyLocation.QUERY);
		addEEnumLiteral(apiKeyLocationEEnum, ApiKeyLocation.COOKIE);

		initEEnum(apiTypeEEnum, ApiType.class, "ApiType");
		addEEnumLiteral(apiTypeEEnum, ApiType.PROVIDER);
		addEEnumLiteral(apiTypeEEnum, ApiType.CONSUMER);
		addEEnumLiteral(apiTypeEEnum, ApiType.NONE);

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
			   "documentation", "Gecko DDSR \u2014 Dynamic Distributed Service Registry. Language-neutral model of an OSGi-inspired service registry that spans Java, TypeScript, and Python. Combines OSGi DS (declarative components, references, lifecycle) with OSGi service-registry events and a UDDI-style central Broker (Remote Registry). The model is the contract between Java and TypeScript implementations \u2014 see REQUIREMENTS.md NFR-Behavioral-Parity."
		   });
		addAnnotation
		  (serviceScopeEEnum,
		   source,
		   new String[] {
			   "documentation", "OSGi service scope. SINGLETON = one instance shared by all consumers; BUNDLE = one instance per consuming bundle/provider; PROTOTYPE = a new instance per consumer request."
		   });
		addAnnotation
		  (referenceCardinalityEEnum,
		   source,
		   new String[] {
			   "documentation", "Cardinality of a ComponentReference. ZERO_OR_ONE = 0..1; ONE = 1..1; ZERO_OR_MANY = 0..*; ONE_OR_MANY = 1..*. Drives whether a missing reference leaves a component UNSATISFIED."
		   });
		addAnnotation
		  (referencePolicyEEnum,
		   source,
		   new String[] {
			   "documentation", "Reference rebinding policy. STATIC = component is deactivated and reactivated when a target service changes; DYNAMIC = component stays active and is notified via bind/unbind callbacks."
		   });
		addAnnotation
		  (referencePolicyOptionEEnum,
		   source,
		   new String[] {
			   "documentation", "Reference rebinding eagerness. RELUCTANT = keep current binding even if a higher-ranked target appears; GREEDY = switch to a higher-ranked target."
		   });
		addAnnotation
		  (configurationPolicyEEnum,
		   source,
		   new String[] {
			   "documentation", "Whether a component depends on Configuration Admin. OPTIONAL = activate without configuration if none is present; REQUIRE = activate only when configuration is present; IGNORE = never consult configuration."
		   });
		addAnnotation
		  (componentStateEEnum,
		   source,
		   new String[] {
			   "documentation", "Runtime state of a ComponentConfiguration. Values follow ComponentConfigurationDTO and are bitwise-combinable so the same int can express composite states in transit. UNSATISFIED_CONFIGURATION = required configuration missing; UNSATISFIED_REFERENCE = required service missing; SATISFIED = all dependencies present; ACTIVE = activate() succeeded; FAILED_ACTIVATION = activate() threw \u2014 failure detail in ComponentConfiguration.failure."
		   });
		addAnnotation
		  (serviceEventTypeEEnum,
		   source,
		   new String[] {
			   "documentation", "Lifecycle event types. Values follow org.osgi.framework.ServiceEvent and are bitwise-combinable so listener filters can subscribe to multiple types at once. UNSPECIFIED = no type set; exists only so that none of the meaningful literals is the EMF default, because EMF omits an attribute whose value equals the default and a required type would then be missing on the wire (see OPEN_ISSUES W4). REGISTERED = service appeared; MODIFIED = properties changed, still matches subscriber filter; UNREGISTERING = service is being removed; MODIFIED_ENDMATCH = properties changed, no longer matches subscriber filter. UPGRADE_AVAILABLE = a newer ServiceImplementation that declares replaces = the referenced one has been published under DEPRECATE_AND_DRAIN; the old service stays live, consumers should re-lookup and migrate at their own pace. RETIRED = the service has been fully removed from the registry after an UNREGISTERING; sessions still holding a lease on it are released. Both extend the OSGi set; see docs/UPDATE_POLICY.md. ServiceEvent.reasonCode tells why an UNREGISTERING / RETIRED happened."
		   });
		addAnnotation
		  (fieldOptionEEnum,
		   source,
		   new String[] {
			   "documentation", "Field-injection strategy for a dynamic ComponentReference. REPLACE = the entire collection field is replaced on each update; UPDATE = the collection is mutated in place."
		   });
		addAnnotation
		  (collectionTypeEEnum,
		   source,
		   new String[] {
			   "documentation", "Element type expected by a reference field/collection. SERVICE = injected service objects; REFERENCE = ServiceReferences; SERVICEOBJECTS = ComponentServiceObjects-like accessors; PROPERTIES = property maps; TUPLE = (props, service) tuples."
		   });
		addAnnotation
		  (lifecycleHookKindEEnum,
		   source,
		   new String[] {
			   "documentation", "Kind of lifecycle callback a component declares. Language-neutral renaming of OSGi DS activate/deactivate/modified/activation-fields/init."
		   });
		addAnnotation
		  (referenceBindingKindEEnum,
		   source,
		   new String[] {
			   "documentation", "Kind of binding callback for a ComponentReference. BIND = called when a target is bound; UNBIND = called when a target is unbound; UPDATED = called when target properties change; FIELD = the reference targets a field, not a method."
		   });
		addAnnotation
		  (diagnosticSeverityEEnum,
		   source,
		   new String[] {
			   "documentation", "Severity of a Diagnostic. Values are bitwise-combinable so aggregate diagnostics carry the maximum severity of their children. The numeric values follow the established Diagnostic-severity convention used in the EMF runtime (OK=0, INFO=1, WARNING=2, ERROR=4, CANCEL=8) so existing tooling on the Java side can map without ceremony."
		   });
		addAnnotation
		  (flavorKindEEnum,
		   source,
		   new String[] {
			   "documentation", "Identifier of a transport flavor. Reference values REST, MQTT and AMQP ship with the project. New flavors are added by extending ServiceFlavor and adding a literal here. Consumers attach FlavorKind values to their ConsumerCapability so the registry can filter implementations by transport compatibility."
		   });
		addAnnotation
		  (httpMethodEEnum,
		   source,
		   new String[] {
			   "documentation", "HTTP request method used by a RestOperationFlavor."
		   });
		addAnnotation
		  (parameterBindingEEnum,
		   source,
		   new String[] {
			   "documentation", "Where a Parameter of a ServiceOperation travels on a REST wire (RestParameterBinding). BODY = part of the request payload; this is the default, so a parameter without an explicit binding is BODY and the literal is omitted from the wire by EMF, which is intended here. QUERY = query parameter, key = wireName or the parameter name. HEADER = HTTP header, name = wireName or the parameter name. PATH = substituted into a \'{name}\' template segment of RestOperationFlavor.path. Transport-specific by design: it lives in the flavor layer (im1), not on the catalog Parameter (sd1), so a binding change never moves a contract address."
		   });
		addAnnotation
		  (deliveryEEnum,
		   source,
		   new String[] {
			   "documentation", "How the value of a slot arrives (Parameter.delivery). VALUE = at once and complete; the default, so a slot that says nothing is a value and the literal is not serialized. PROMISE = one value that arrives later, as an event: the operation may take its time, and a caller should not wait for it on a thread or with a short timeout. Only a return value can be a promise. It says WHEN the value comes and nothing about what it is, so it is not part of the sd1 fingerprint \u2014 the same contract may be read synchronously. STREAM = any number of values, one after the other, over time: their number is not known in advance, the stream ends or fails, and either end may stop it. A return value that is a stream flows from the provider to the caller, an argument that is one flows from the caller to the provider, and an operation may have both. STREAM changes what is exchanged and is part of the sd1 fingerprint. What the kinds are called in a language is the language\'s: Java PushStream or Flow.Publisher for a stream and Promise or CompletionStage for a promise, TypeScript AsyncIterable and Promise, Python AsyncIterator and Awaitable. BROADCAST = a stream that one source sends to every receiver at once, at its own pace (#252): it is subscribed to, not called, so it has no arguments and no session, and only a return value can be one. The source never learns how fast a receiver is \u2014 there is no backpressure \u2014 and each receiver protects itself with a buffer whose overflow the contract states (Parameter.overflow). BROADCAST is part of the sd1 fingerprint, together with the overflow policy."
		   });
		addAnnotation
		  (overflowPolicyEEnum,
		   source,
		   new String[] {
			   "documentation", "What a receiver of a BROADCAST does when its buffer is full (Parameter.overflow). The values follow the per-subscription buffer of Gecko Messaging. FAIL = the receiver must not lose a value: its subscription ends with an error and it starts over, e.g. from a snapshot; the default, so a contract that says nothing promises no loss. DISCARD_OLDEST = latest wins: the oldest buffered value is dropped for the new one, for readings where only the current value counts. BLOCK = the receiver holds up its own delivery until there is room; nothing is lost, but a messaging broker may drop or disconnect a receiver that stays slow. A receiver may make the policy stricter (replace DISCARD_OLDEST with FAIL or BLOCK), never looser."
		   });
		addAnnotation
		  (messagingQosEEnum,
		   source,
		   new String[] {
			   "documentation", "Quality-of-service level of a message. AT_MOST_ONCE (0, fire-and-forget); AT_LEAST_ONCE (1, acknowledged, redelivered \u2014 the default); EXACTLY_ONCE (2, where the protocol has it: MQTT does, AMQP 0-9-1 does not and refuses it)."
		   });
		addAnnotation
		  (registryKindEEnum,
		   source,
		   new String[] {
			   "documentation", "Discriminator on ServiceRegistry. LOCAL = in-process registry (LocalServiceRegistry); REMOTE = central broker (RemoteServiceRegistry). Duplicates the subclass relation but is handy for filtering heterogeneous registry lists."
		   });
		addAnnotation
		  (expressionLanguageEEnum,
		   source,
		   new String[] {
			   "documentation", "Identifier of the expression language used in an ExpressionConstraint or Invariant. Only OCL ships with the prototype; the discriminator is here so the model can later carry CEL / JSON-Logic / a homegrown sublanguage without a structural migration. Cross-language portability of expressions is a separate concern \u2014 see REQUIREMENTS NFR-Behavioral-Parity."
		   });
		addAnnotation
		  (catalogStatusEEnum,
		   source,
		   new String[] {
			   "documentation", "Lifecycle marker on a ServiceInterface in the API catalog. ACTIVE = freely publishable and lookupable. DEPRECATED = still usable (existing implementations stay live, lookups still resolve), but new publishImplementation calls return a WARNING diagnostic and the catalog UI flags the entry for migration. There is no further status \u2014 removeCatalogEntry rejects while implementations exist."
		   });
		addAnnotation
		  (updatePolicyEEnum,
		   source,
		   new String[] {
			   "documentation", "How the broker treats a ServiceImplementation once a successor for it is published (docs/UPDATE_POLICY.md). UNSPECIFIED = not set: on a ServiceInterface the broker default applies (DEPRECATE_AND_DRAIN), on a ServiceImplementation the policy of its ServiceInterface applies \u2014 it is the EMF default literal so that any explicit choice always reaches the wire (same reasoning as ServiceEventType.UNSPECIFIED, OPEN_ISSUES W4). EVERGREEN = old and new stay registered side by side indefinitely; retirement is a manual withdraw (broker API itself, infrastructure services). DEPRECATE_AND_DRAIN = the successor is published, the old one is flagged and lookups prefer the successor, consumers get UPGRADE_AVAILABLE, the old one is retired once the last ConsumerSession lease on it has been released or expired. HARD_CUTOVER = the successor is published, after cutoverGraceMillis the broker sends UNREGISTERING for the old one regardless of open leases (security fix, breaking change)."
		   });
		addAnnotation
		  (connectionStateEEnum,
		   source,
		   new String[] {
			   "documentation", "State of a LocalServiceRegistry\'s link to its Remote Registry. CONNECTED = snapshot received and event stream alive; DEGRADED = link lost, reconnect in progress, cached state still served to read-only consumers; OFFLINE = never connected, or reconnect has permanently failed. While DEGRADED or OFFLINE, write operations (publish / withdraw / catalog mutations) MUST be rejected with a Diagnostic; reads continue against the last known snapshot."
		   });
		addAnnotation
		  (securitySchemeKindEEnum,
		   source,
		   new String[] {
			   "documentation", "Discriminator of SecurityScheme, as FlavorKind is for ServiceFlavor. Projected as the \'kind\' attribute of the implied \'services.security\' capability, so a consumer can require a way of proving itself at lookup time."
		   });
		addAnnotation
		  (apiKeyLocationEEnum,
		   source,
		   new String[] {
			   "documentation", "Where an API key travels on an HTTP call, as OpenAPI\'s \'in\' of an apiKey scheme says."
		   });
		addAnnotation
		  (namedElementEClass,
		   source,
		   new String[] {
			   "documentation", "Mixin interface for anything carrying an identifying name. Names identify within their containment scope, not globally \u2014 multiple objects with the same name in the same XMI document are legal (e.g. a ServiceOperation \'listCatalog\' on the interface and a RestOperationFlavor \'listCatalog\' on a binding). Cross-references resolve via positional URI fragments, not by name."
		   });
		addAnnotation
		  (getNamedElement_Name(),
		   source,
		   new String[] {
			   "documentation", "Identifying name within the containment scope. Convention: symbolic, language-neutral (e.g. \'PaymentService\', \'com.example.payment.PaymentService\'), not a display label. Not an XMI iD \u2014 see the class docstring."
		   });
		addAnnotation
		  (versionedElementEClass,
		   source,
		   new String[] {
			   "documentation", "Mixin for elements that carry a semver version (ServiceInterface, ServiceProvider, ServiceImplementation, ServiceException). Together with NamedElement, (name, version) forms a stable identity across catalog releases."
		   });
		addAnnotation
		  (getVersionedElement_Version(),
		   source,
		   new String[] {
			   "documentation", "Semver string, e.g. \'1.4.2\' or \'2.0.0-rc1\'. Validated against the major.minor.micro[-qualifier] grammar via the validSemver invariant. Code Publisher derives artifact semver from this field (see REQUIREMENTS FR-CodeDist-Versioning)."
		   });
		addAnnotation
		  (propertyEClass,
		   source,
		   new String[] {
			   "documentation", "Abstract base for typed service properties. Replaces OSGi\'s Map<String, Object> properties with a containment hierarchy that survives wire serialization across languages. Each concrete subclass adds a typed \'value\' attribute."
		   });
		addAnnotation
		  (stringPropertyEClass,
		   source,
		   new String[] {
			   "documentation", "Property carrying a single string value."
		   });
		addAnnotation
		  (intPropertyEClass,
		   source,
		   new String[] {
			   "documentation", "Property carrying a 32-bit integer value."
		   });
		addAnnotation
		  (longPropertyEClass,
		   source,
		   new String[] {
			   "documentation", "Property carrying a 64-bit integer value."
		   });
		addAnnotation
		  (doublePropertyEClass,
		   source,
		   new String[] {
			   "documentation", "Property carrying a 64-bit IEEE-754 floating-point value."
		   });
		addAnnotation
		  (floatPropertyEClass,
		   source,
		   new String[] {
			   "documentation", "Property carrying a 32-bit IEEE-754 floating-point value."
		   });
		addAnnotation
		  (shortPropertyEClass,
		   source,
		   new String[] {
			   "documentation", "Property carrying a 16-bit integer value."
		   });
		addAnnotation
		  (boolPropertyEClass,
		   source,
		   new String[] {
			   "documentation", "Property carrying a boolean value."
		   });
		addAnnotation
		  (stringListPropertyEClass,
		   source,
		   new String[] {
			   "documentation", "Property carrying an ordered list of strings. Used where OSGi would use String[] (e.g. configuration PIDs, accepted content types). Empty list = no values; null = no value at all."
		   });
		addAnnotation
		  (eObjectPropertyEClass,
		   source,
		   new String[] {
			   "documentation", "Property carrying a model as its value, for an argument or a result that is itself an EObject rather than a scalar. Containment, because the value travels with the message: a reference would point at something the receiver does not have."
		   });
		addAnnotation
		  (getEObjectProperty_Value(),
		   source,
		   new String[] {
			   "documentation", "The model this property carries. What it is allowed to be is stated by the slot it fills - the Parameter\'s eType."
		   });
		addAnnotation
		  (eObjectListPropertyEClass,
		   source,
		   new String[] {
			   "documentation", "Property carrying an ordered list of models, for an argument or a result whose slot is model-typed and many-valued (upperBound other than 1). The twin of StringListProperty for models; containment for the reason EObjectProperty gives. Empty list = no values; a list keeps its order and may not hold the same object twice."
		   });
		addAnnotation
		  (getEObjectListProperty_Value(),
		   source,
		   new String[] {
			   "documentation", "The models this property carries, in order. What each is allowed to be is stated by the slot it fills - the Parameter\'s eType."
		   });
		addAnnotation
		  (valueListPropertyEClass,
		   source,
		   new String[] {
			   "documentation", "Property carrying an ordered list of values of one data type, for an argument or a result whose slot is typed by a data type and many-valued (upperBound other than 1). The twin of EObjectListProperty for values: the type travels with the values, so a receiver without a contract reads numbers as numbers. Each value is the literal of its data type (EcoreUtil.convertToString / createFromString); the list keeps its order and may hold the same value twice. Empty list = no values."
		   });
		addAnnotation
		  (getValueListProperty_Type(),
		   source,
		   new String[] {
			   "documentation", "Language-neutral type name of every value, as Parameter.type writes it (\'long\', \'int\', \'double\', \'boolean\', \'string\', \u2026). A writer sets it whenever the type is one of these; \'eType\' is the precise statement for any other data type. At least one of the two MUST be set."
		   });
		addAnnotation
		  (getValueListProperty_EType(),
		   source,
		   new String[] {
			   "documentation", "The data type of every value, for a type the neutral names do not cover (an EDataType or EEnum of a payload model). Serialized as a cross-document href \'<nsURI>#//<Name>\'; a reader that cannot resolve it falls back to \'type\', and without \'type\' reads the literals as text."
		   });
		addAnnotation
		  (getValueListProperty_Value(),
		   source,
		   new String[] {
			   "documentation", "One literal per position, in order. At a position named in \'nullAt\' the entry is a placeholder (written as the empty string) and is not read."
		   });
		addAnnotation
		  (getValueListProperty_NullAt(),
		   source,
		   new String[] {
			   "documentation", "Zero-based positions in \'value\' that hold null. Explicit rather than a nil element, so every codec (XMI, Protobuf, JSON, the TS track) carries it the same way. Empty = no null."
		   });
		addAnnotation
		  (serviceOperationEClass,
		   source,
		   new String[] {
			   "documentation", "A single language-neutral operation on a ServiceInterface: parameters in order, optional return type with constraints, declared exceptions. The Code Publisher uses ServiceOperations to emit typed method signatures in Java/TS/Python stub artifacts."
		   });
		addAnnotation
		  (getServiceOperation_Description(),
		   source,
		   new String[] {
			   "documentation", "Human-readable description; rendered as JavaDoc / TSDoc / Python docstring on the generated stub."
		   });
		addAnnotation
		  (getServiceOperation_Parameters(),
		   source,
		   new String[] {
			   "documentation", "Ordered list of input parameters. Order is the visible order in the generated stub signature and is determined by Parameter.index."
		   });
		addAnnotation
		  (getServiceOperation_ReturnValue(),
		   source,
		   new String[] {
			   "documentation", "The operation\'s return slot, expressed as a Parameter: type, multiplicity and constraints in one place. Unset = void/None/no return value. \'index\' is meaningless here and stays 0, \'optional\' says the result may be null, \'defaultValue\' has no meaning. Replaces the former \'returnType\' string and \'returnConstraints\' \u2014 a Parameter carries its own constraints."
		   });
		addAnnotation
		  (getServiceOperation_Exceptions(),
		   source,
		   new String[] {
			   "documentation", "ServiceExceptions this operation may raise. Non-containment: the actual ServiceException objects are owned by the enclosing ServiceInterface."
		   });
		addAnnotation
		  (getServiceOperation_Preconditions(),
		   source,
		   new String[] {
			   "documentation", "Conditions that MUST hold when the operation is called. Evaluation context: \'self\' = receiver, \'params\' = map of incoming parameter values by name, \'op\' = this ServiceOperation. Caller-side violations cause the framework to reject the call without invoking the implementation."
		   });
		addAnnotation
		  (getServiceOperation_Postconditions(),
		   source,
		   new String[] {
			   "documentation", "Conditions that MUST hold after the operation returns successfully. Evaluation context: as preconditions, plus \'result\' = the return value (null if the operation has no return). Violations are framework bugs / implementation-contract breaches and are surfaced as ERROR diagnostics."
		   });
		addAnnotation
		  (getServiceOperation_Security(),
		   source,
		   new String[] {
			   "documentation", "What a caller must present before THIS operation runs. Overrides ServiceInterface.security for the one operation; null = the interface-level requirement applies. Read by whoever serves the operation \u2014 the generic REST/MQTT dispatcher takes it from the document, a hand-written resource is expected to honour it \u2014 and by the caller\'s SDK, which knows from it that a credential has to travel."
		   });
		addAnnotation
		  (getServiceOperation_Properties(),
		   source,
		   new String[] {
			   "documentation", "Constant metadata of this operation that Fennec Services does not interpret and never enforces, e.g. matter.privilege=OPERATE for a gateway that derives its permission list from the contract. A Property carries a name AND a value, and sd1 hashes that value \u2014 another value is another contract. Whoever gives a key a meaning (the service itself, a gateway) also enforces it; what a caller must present to Fennec Services is \'security\', not this. Empty = the operation carries no metadata."
		   });
		addAnnotation
		  (parameterEClass,
		   source,
		   new String[] {
			   "documentation", "A typed, named, positional input to a ServiceOperation \u2014 and, as ServiceOperation.returnValue, its return slot. Constraints attach as containments. The parameter name appears as the argument name in generated stubs (subject to language-specific keyword escaping)."
		   });
		addAnnotation
		  (getParameter_Index(),
		   source,
		   new String[] {
			   "documentation", "Zero-based position in the operation signature. Independent of the name so that renaming a parameter does not reorder others."
		   });
		addAnnotation
		  (getParameter_Type(),
		   source,
		   new String[] {
			   "documentation", "Language-neutral type name. Code Publisher maps to the idiomatic language type (e.g. \'string\' \u2192 Java String / TS string / Python str). Custom types reference other ServiceInterfaces by qualified name. For EMF values \'eType\' is the precise statement: where it is set it wins for stub generation and \'type\' may be omitted. At least one of the two MUST be set."
		   });
		addAnnotation
		  (getParameter_EType(),
		   source,
		   new String[] {
			   "documentation", "Metamodel type of this value: an EClass for EObject values, an Ecore EDataType for primitives (EString, EInt, EDouble, \u2026). Serialized as a cross-document href \'<nsURI>#//<Name>\' and NOT required to be resolvable by the reader \u2014 broker, fingerprint and stub generators read the proxy URI, so a catalog document parses and hashes without the provider\'s domain metamodel on the classpath."
		   });
		addAnnotation
		  (getParameter_LowerBound(),
		   source,
		   new String[] {
			   "documentation", "Minimum number of values, inclusive, with the same meaning as ETypedElement.lowerBound: 1 = one value required, 0 = may be absent. Precedence: for a SINGLE-valued slot (upperBound = 1) \'optional\' is authoritative and this value is ignored \u2014 by the sd1 canonical form as well, which is why a contract written before the bounds existed keeps its fingerprint. It earns its keep on multi-valued slots (\'at least two elements\'). Only the genuine contradiction is rejected: a slot that is not optional cannot have a lower bound of 0."
		   });
		addAnnotation
		  (getParameter_UpperBound(),
		   source,
		   new String[] {
			   "documentation", "Maximum number of values, inclusive. 1 = single value (the default), -1 = unbounded. Whether an unbounded slot is a collection that arrives complete or a stream over time is said by \'delivery\'. As soon as it deviates from 1 the slot is multi-valued, and the sd1 canonical form renders both bounds."
		   });
		addAnnotation
		  (getParameter_Optional(),
		   source,
		   new String[] {
			   "documentation", "If true, the caller may omit this parameter. Generated stubs render optional parameters with their language-idiomatic mechanism (Java overloads/Optional, TS \'?:\', Python default values)."
		   });
		addAnnotation
		  (getParameter_DefaultValue(),
		   source,
		   new String[] {
			   "documentation", "String-encoded default value (parsed per type by the implementation). Only meaningful when optional = true."
		   });
		addAnnotation
		  (getParameter_Description(),
		   source,
		   new String[] {
			   "documentation", "Doc text; rendered as @param JavaDoc / TSDoc tag / Python docstring entry."
		   });
		addAnnotation
		  (getParameter_Delivery(),
		   source,
		   new String[] {
			   "documentation", "How the value of this slot arrives: VALUE (the default) at once, PROMISE later as one event, STREAM as any number of values over time. On ServiceOperation.returnValue it describes what comes back; on a parameter it describes what the caller hands over, where only VALUE and STREAM make sense. A STREAM slot is unbounded (upperBound = -1): how many values there will be is exactly what a stream does not say in advance. It differs from a multi-valued VALUE slot \u2014 a list \u2014 in that a list arrives complete. BROADCAST, only on a return value of an operation without arguments, is a stream shared by every receiver; it is unbounded as well."
		   });
		addAnnotation
		  (getParameter_Overflow(),
		   source,
		   new String[] {
			   "documentation", "What a receiver of a BROADCAST may lose when it falls behind: FAIL (the default) nothing, it fails and starts over; DISCARD_OLDEST the oldest buffered values, latest wins; BLOCK nothing, it holds up its own delivery. Only meaningful on a BROADCAST slot and left at the default everywhere else (constraint overflowOnlyOnBroadcast). It is the receiver\'s default for its buffer, which a receiver may only make stricter, and it is part of the sd1 fingerprint of a BROADCAST slot."
		   });
		addAnnotation
		  (getParameter_Constraints(),
		   source,
		   new String[] {
			   "documentation", "Validity constraints. Multiple constraints AND together \u2014 a value must satisfy all of them."
		   });
		addAnnotation
		  (parameterConstraintEClass,
		   source,
		   new String[] {
			   "documentation", "Abstract base for validity constraints on Parameter values or ServiceOperation return values. Constraints are positional under their parameter (not separately named), so they do NOT mix in NamedElement."
		   });
		addAnnotation
		  (requiredConstraintEClass,
		   source,
		   new String[] {
			   "documentation", "Marker constraint: parameter MUST NOT be null/None/undefined. Redundant with Parameter.optional = false (and with lowerBound = 1) but explicit \u2014 a publisher that states nullability through constraints rather than through the flag says the same thing."
		   });
		addAnnotation
		  (numericRangeConstraintEClass,
		   source,
		   new String[] {
			   "documentation", "Numeric range. EDouble is used for all numeric types \u2014 the implementation casts back into the parameter\'s actual numeric type for comparison. Unset min = no lower bound; unset max = no upper bound. At least one of min/max should be set (OCL invariant TODO)."
		   });
		addAnnotation
		  (getNumericRangeConstraint_Min(),
		   source,
		   new String[] {
			   "documentation", "Lower bound. Unset = -\u221e \u2014 an object type on purpose: this class compares its bounds against null in its own constraints, and a primitive EDouble could never be null. A generator has to be able to tell \"no bound\" from \"the bound zero\"."
		   });
		addAnnotation
		  (getNumericRangeConstraint_Max(),
		   source,
		   new String[] {
			   "documentation", "Upper bound. Unset = +\u221e."
		   });
		addAnnotation
		  (getNumericRangeConstraint_InclusiveMin(),
		   source,
		   new String[] {
			   "documentation", "true = value >= min allowed (default); false = strict greater-than."
		   });
		addAnnotation
		  (getNumericRangeConstraint_InclusiveMax(),
		   source,
		   new String[] {
			   "documentation", "true = value <= max allowed (default); false = strict less-than."
		   });
		addAnnotation
		  (stringPatternConstraintEClass,
		   source,
		   new String[] {
			   "documentation", "String-valued parameter constraint. Pattern uses ECMA-262 regex syntax (natively supported in TS, accepted by Java java.util.regex and Python re with the same minimal subset). Length bounds apply to the unicode code-point length."
		   });
		addAnnotation
		  (getStringPatternConstraint_Pattern(),
		   source,
		   new String[] {
			   "documentation", "ECMA-262 regex. Anchors (^, $) are NOT implicit \u2014 to match the entire string, write them explicitly."
		   });
		addAnnotation
		  (getStringPatternConstraint_MinLength(),
		   source,
		   new String[] {
			   "documentation", "Minimum string length, inclusive. Unset = 0."
		   });
		addAnnotation
		  (getStringPatternConstraint_MaxLength(),
		   source,
		   new String[] {
			   "documentation", "Maximum string length, inclusive. Unset = unbounded."
		   });
		addAnnotation
		  (enumerationConstraintEClass,
		   source,
		   new String[] {
			   "documentation", "Closed list of permitted stringified values. The implementation compares the parameter\'s stringified form against allowedValues with case-sensitive equality."
		   });
		addAnnotation
		  (getEnumerationConstraint_AllowedValues(),
		   source,
		   new String[] {
			   "documentation", "Allowed stringified values. At least one entry required."
		   });
		addAnnotation
		  (expressionConstraintEClass,
		   source,
		   new String[] {
			   "documentation", "Open-ended constraint expressed as an expression in a given language (OCL in the prototype). Use when the typed constraints (Required, NumericRange, StringPattern, Enumeration, CollectionSize) do not fit \u2014 e.g. cross-parameter checks (\'amount <= account.balance\'), conditional rules (\'if currency = EUR then amount <= 1000\'), or domain logic. Has identity (NamedElement) so engines can report violations by name. Evaluation context: \'self\' is the runtime value of the parameter/return value; \'op\' is the enclosing ServiceOperation; \'params\' is a map from parameter name to runtime value (only available where multiple parameters are in scope \u2014 i.e. preconditions/postconditions)."
		   });
		addAnnotation
		  (getExpressionConstraint_Language(),
		   source,
		   new String[] {
			   "documentation", "Expression language. Only OCL ships with the prototype, but the discriminator is in place so the model can later carry alternative languages without structural migration."
		   });
		addAnnotation
		  (getExpressionConstraint_Expression(),
		   source,
		   new String[] {
			   "documentation", "The expression text. For OCL: a boolean expression returning true if the constraint is satisfied. Multi-line allowed."
		   });
		addAnnotation
		  (getExpressionConstraint_Message(),
		   source,
		   new String[] {
			   "documentation", "Optional human-readable explanation shown when the constraint is violated. May reference parameter values via implementation-defined placeholders (e.g. \'{amount}\' \u2014 exact placeholder syntax is an implementation concern)."
		   });
		addAnnotation
		  (invariantEClass,
		   source,
		   new String[] {
			   "documentation", "Operation-level pre/postcondition or interface-level always-true expression. Same expression shape as ExpressionConstraint but NOT a ParameterConstraint \u2014 invariants are not attached to a single parameter or return value, they describe a contract on the enclosing operation or interface. Evaluation context depends on host: in Operation.preconditions / postconditions, \'self\' is the receiver service object and \'params\'/\'result\' are the call\'s parameters/return value; in ServiceInterface.invariants, \'self\' is any instance of the interface."
		   });
		addAnnotation
		  (getInvariant_Language(),
		   source,
		   new String[] {
			   "documentation", "Expression language. See ExpressionConstraint.language."
		   });
		addAnnotation
		  (getInvariant_Expression(),
		   source,
		   new String[] {
			   "documentation", "The expression text. Boolean. Multi-line allowed."
		   });
		addAnnotation
		  (getInvariant_Message(),
		   source,
		   new String[] {
			   "documentation", "Optional human-readable explanation shown when the invariant is violated."
		   });
		addAnnotation
		  (collectionSizeConstraintEClass,
		   source,
		   new String[] {
			   "documentation", "Bounds on collection-typed parameters (lists, arrays, sets). Implementation rejects values whose count is outside [minSize, maxSize]. Distinct from Parameter.lowerBound/upperBound: those declare the multiplicity of the slot and are part of the contract signature (they reach the sd1 fingerprint and the generated stub), this constraint is a runtime validity check inside a declared multiplicity."
		   });
		addAnnotation
		  (getCollectionSizeConstraint_MinSize(),
		   source,
		   new String[] {
			   "documentation", "Minimum element count, inclusive. Unset = 0."
		   });
		addAnnotation
		  (getCollectionSizeConstraint_MaxSize(),
		   source,
		   new String[] {
			   "documentation", "Maximum element count, inclusive. Unset = unbounded."
		   });
		addAnnotation
		  (serviceExceptionEClass,
		   source,
		   new String[] {
			   "documentation", "A declared error a ServiceOperation can raise. Defined once per ServiceInterface and referenced by the operations that may raise it. Carries typed properties for the exception payload, so consumers can extract structured data instead of parsing a message."
		   });
		addAnnotation
		  (getServiceException_Description(),
		   source,
		   new String[] {
			   "documentation", "Doc text; rendered as @throws JavaDoc / TSDoc tag / Python docstring entry."
		   });
		addAnnotation
		  (getServiceException_Type(),
		   source,
		   new String[] {
			   "documentation", "Symbolic exception type (FQN-style), e.g. \'com.example.payment.InsufficientFundsException\'. Distinct from name: \'name\' is the catalog identifier, \'type\' is what consumers/providers see on the wire."
		   });
		addAnnotation
		  (getServiceException_Properties(),
		   source,
		   new String[] {
			   "documentation", "Constant metadata of this error, e.g. code=202 or retryable=false. A Property carries a name AND a value, and sd1 hashes that value \u2014 so what stands here is part of the contract and the same for every occurrence of the error, not per-instance data. Per-instance payload is deliberately not modelled: a value that differs per occurrence could never be part of a contract fingerprint. Empty = the error carries nothing but its identity."
		   });
		addAnnotation
		  (serviceInterfaceEClass,
		   source,
		   new String[] {
			   "documentation", "The core catalog citizen: a versioned, identified service contract carrying operations and exceptions. Lives containment in RemoteServiceRegistry.catalog. Providers reference it (non-containment) from their ServiceImplementations; consumers look up services by its name."
		   });
		addAnnotation
		  (getServiceInterface_Description(),
		   source,
		   new String[] {
			   "documentation", "Doc text; rendered as the type-level doc on the generated stub."
		   });
		addAnnotation
		  (getServiceInterface_Operations(),
		   source,
		   new String[] {
			   "documentation", "Operations the interface exposes. Empty = marker interface (rare; useful for tagging)."
		   });
		addAnnotation
		  (getServiceInterface_Exceptions(),
		   source,
		   new String[] {
			   "documentation", "ServiceExceptions declared at interface level. Individual ServiceOperations reference (non-containment) the ones they may throw."
		   });
		addAnnotation
		  (getServiceInterface_Invariants(),
		   source,
		   new String[] {
			   "documentation", "Conditions that MUST hold for every instance of this interface, before and after every operation. Evaluation context: \'self\' = the receiver service object. Used for whole-interface contracts (e.g. \'self.balance >= 0 implies self.status = ACTIVE\')."
		   });
		addAnnotation
		  (getServiceInterface_Status(),
		   source,
		   new String[] {
			   "documentation", "Catalog lifecycle status. Set to DEPRECATED by RemoteServiceRegistry.deprecateCatalogEntry; cannot transition back to ACTIVE (deprecation is one-way \u2014 a re-introduction is a new ServiceInterface with a new name/version)."
		   });
		addAnnotation
		  (getServiceInterface_DeprecationReason(),
		   source,
		   new String[] {
			   "documentation", "Free-form explanation set when status transitions to DEPRECATED. Surfaced in the WARNING Diagnostic that publishImplementation returns against a deprecated interface and in catalog browsers."
		   });
		addAnnotation
		  (getServiceInterface_AddedBy(),
		   source,
		   new String[] {
			   "documentation", "Which system put this contract into the catalog, as the client origin token \'label/runtimeId\' (issue #125). Written by the broker from the X-DDSR-Origin header, never by the client body; a call that carried no origin records \'anonymous\'. Catalog governance state like status/deprecationReason/replacedBy: NOT part of the sd1 fingerprint, so recording it does not move the catalog address of any contract."
		   });
		addAnnotation
		  (getServiceInterface_DeprecatedBy(),
		   source,
		   new String[] {
			   "documentation", "Which system deprecated this contract, as the client origin token \'label/runtimeId\' (issue #125). Set on the transition to DEPRECATED, alongside deprecationReason. There is deliberately no removedBy: a removed entry is gone, and an audit field on a deleted object has nowhere to live \u2014 a removal is only visible in the broker log. Not part of the sd1 fingerprint."
		   });
		addAnnotation
		  (getServiceInterface_ReplacedBy(),
		   source,
		   new String[] {
			   "documentation", "Optional migration hint: another ServiceInterface that supersedes this one. Non-containment. Lets tooling chain deprecated \u2192 successor \u2192 successor for multi-step migration trails."
		   });
		addAnnotation
		  (getServiceInterface_UpdatePolicy(),
		   source,
		   new String[] {
			   "documentation", "Default update policy for every ServiceImplementation of this interface; an implementation may override it via ServiceImplementation.updatePolicy. UNSPECIFIED = broker default (DEPRECATE_AND_DRAIN). Lifecycle metadata like status/deprecationReason/replacedBy: not part of the sd1 fingerprint and to be neutralized by contract addressing, so changing the policy does not move the catalog address."
		   });
		addAnnotation
		  (getServiceInterface_Security(),
		   source,
		   new String[] {
			   "documentation", "Default requirement for every operation of this contract; an operation may override it via ServiceOperation.security. Part of the contract, not of a deployment: it states WHAT a caller must be, transport-neutral. HOW that is proven is the flavor\'s business (ServiceFlavor.securitySchemes). Absent here and on every operation = the contract states no requirement; whether such a contract may then be called anonymously is a decision of the serving node\'s configuration, never an implicit \'open\'. The broker\'s own contracts carry these too (#88): the broker\'s access matrix \u2014 publish, consume, curate \u2014 is expressed and enforced with the same mechanism as on every peer."
		   });
		addAnnotation
		  (getServiceInterface_Models(),
		   source,
		   new String[] {
			   "documentation", "The payload models this contract\'s slots are typed with (Parameter.eType), each pinned to the version it means by its fingerprint. Part of the contract: a payload model that changes under the same nsURI is a different exchange, and with the fingerprint here the sd1 moves with it. A broker with a model source checks that every eType\'s package is listed and resolves at its fingerprint; a consumer fetches what it does not have. Empty = the contract pins no model (eType references still travel as hrefs)."
		   });
		addAnnotation
		  (getServiceInterface_Tags(),
		   source,
		   new String[] {
			   "documentation", "Tag paths the contract asks for, e.g. \'payment/terms/instant\' (#272). Only a request: the tag service assigns a tag that exists and is self-assignable, and files every other one for an administrator to accept or discard. Not part of the sd1 fingerprint \u2014 tagging something does not change what it is."
		   });
		addAnnotation
		  (modelReferenceEClass,
		   source,
		   new String[] {
			   "documentation", "One payload model a contract uses: its namespace URI and the fingerprint of the version meant. The fingerprint is the one fennec EMF generates for a package (fp1:..., EPackageConfigurator.FINGERPRINT, @EPackage(fingerprint)) and the one the Model Atlas reports, so a reference resolves the same everywhere."
		   });
		addAnnotation
		  (getModelReference_NsURI(),
		   source,
		   new String[] {
			   "documentation", "Namespace URI of the EPackage, as in the eType hrefs of the contract\'s slots."
		   });
		addAnnotation
		  (getModelReference_Fingerprint(),
		   source,
		   new String[] {
			   "documentation", "Fingerprint of the package version meant (fp1:...). Absent = any version under the nsURI; a broker with a model source may then pin the one it resolves."
		   });
		addAnnotation
		  (lifecycleHookEClass,
		   source,
		   new String[] {
			   "documentation", "Language-neutral handle on a lifecycle callback. Replaces OSGi DS activate/deactivate/modified/activationFields/init annotations. The framework invokes the implementation method whose name matches \'name\' at the appropriate lifecycle point."
		   });
		addAnnotation
		  (getLifecycleHook_Kind(),
		   source,
		   new String[] {
			   "documentation", "Which lifecycle event triggers this hook."
		   });
		addAnnotation
		  (getLifecycleHook_Parameter(),
		   source,
		   new String[] {
			   "documentation", "Zero-based constructor parameter index, only meaningful when kind is part of constructor injection (init in DS 1.4)."
		   });
		addAnnotation
		  (referenceBindingEClass,
		   source,
		   new String[] {
			   "documentation", "Language-neutral handle on a reference callback or field-injection point. Replaces OSGi DS bind/unbind/updated/field annotations. The framework invokes the implementation method (or sets the field) whose name matches \'name\' when the corresponding ComponentReference changes."
		   });
		addAnnotation
		  (getReferenceBinding_Kind(),
		   source,
		   new String[] {
			   "documentation", "Which reference event triggers this binding."
		   });
		addAnnotation
		  (getReferenceBinding_FieldOption(),
		   source,
		   new String[] {
			   "documentation", "Only meaningful when kind = FIELD: how a collection field is mutated when the reference set changes."
		   });
		addAnnotation
		  (componentReferenceEClass,
		   source,
		   new String[] {
			   "documentation", "A declared dependency of a component on another service. Models org.osgi.service.component.runtime.dto.ReferenceDTO. Drives whether a ComponentConfiguration becomes SATISFIED."
		   });
		addAnnotation
		  (getComponentReference_InterfaceName(),
		   source,
		   new String[] {
			   "documentation", "Name of the required ServiceInterface (matches ServiceInterface.name)."
		   });
		addAnnotation
		  (getComponentReference_Cardinality(),
		   source,
		   new String[] {
			   "documentation", "How many targets are needed/allowed."
		   });
		addAnnotation
		  (getComponentReference_Policy(),
		   source,
		   new String[] {
			   "documentation", "Rebinding strategy when targets change."
		   });
		addAnnotation
		  (getComponentReference_PolicyOption(),
		   source,
		   new String[] {
			   "documentation", "Whether to switch to a higher-ranked target when one appears."
		   });
		addAnnotation
		  (getComponentReference_Target(),
		   source,
		   new String[] {
			   "documentation", "LDAP filter narrowing the set of acceptable targets, e.g. \'(currency=EUR)\'. Empty/unset = any target of the named interface."
		   });
		addAnnotation
		  (getComponentReference_Scope(),
		   source,
		   new String[] {
			   "documentation", "Scope at which the target is obtained from a ServiceFactory/PrototypeServiceFactory."
		   });
		addAnnotation
		  (getComponentReference_CollectionType(),
		   source,
		   new String[] {
			   "documentation", "Only meaningful for multi-cardinality references with field-injection: element type expected by the collection field."
		   });
		addAnnotation
		  (getComponentReference_Parameter(),
		   source,
		   new String[] {
			   "documentation", "DS 1.4: zero-based constructor parameter index when the reference is injected via the constructor."
		   });
		addAnnotation
		  (getComponentReference_Bindings(),
		   source,
		   new String[] {
			   "documentation", "Callback / field hooks for this reference. Empty = the component is happy to be activated without explicit binding callbacks."
		   });
		addAnnotation
		  (componentDescriptionEClass,
		   source,
		   new String[] {
			   "documentation", "Declarative blueprint of a component, before it has been instantiated as a ComponentConfiguration. Models org.osgi.service.component.runtime.dto.ComponentDescriptionDTO. Owns the references the component needs and the services it can publish."
		   });
		addAnnotation
		  (getComponentDescription_Factory(),
		   source,
		   new String[] {
			   "documentation", "Factory name if this is a DS factory component; null otherwise."
		   });
		addAnnotation
		  (getComponentDescription_Scope(),
		   source,
		   new String[] {
			   "documentation", "Service scope at which instances of this component are handed to consumers."
		   });
		addAnnotation
		  (getComponentDescription_ImplementationId(),
		   source,
		   new String[] {
			   "documentation", "Language-neutral symbolic id of the implementation class/module/file. Replaces OSGi \'implementationClass: String\' to avoid Java FQN assumptions."
		   });
		addAnnotation
		  (getComponentDescription_DefaultEnabled(),
		   source,
		   new String[] {
			   "documentation", "Whether the component is enabled at bundle start. Disable via the (future) ServiceComponentRuntime.disableComponent."
		   });
		addAnnotation
		  (getComponentDescription_Immediate(),
		   source,
		   new String[] {
			   "documentation", "If true, activate as soon as satisfied; if false, only activate when a consumer first requests the service."
		   });
		addAnnotation
		  (getComponentDescription_ConfigurationPolicy(),
		   source,
		   new String[] {
			   "documentation", "Behavior when Configuration Admin has no matching configuration."
		   });
		addAnnotation
		  (getComponentDescription_ConfigurationPid(),
		   source,
		   new String[] {
			   "documentation", "PIDs this component consumes from Configuration Admin. Empty = component name is the default PID."
		   });
		addAnnotation
		  (getComponentDescription_ServiceInterfaces(),
		   source,
		   new String[] {
			   "documentation", "ServiceInterfaces this component publishes. Non-containment: shared with the catalog and other ComponentDescriptions / ServiceImplementations."
		   });
		addAnnotation
		  (getComponentDescription_Properties(),
		   source,
		   new String[] {
			   "documentation", "Declared component/service properties (service.ranking, custom properties, target attributes for references)."
		   });
		addAnnotation
		  (getComponentDescription_FactoryProperties(),
		   source,
		   new String[] {
			   "documentation", "Factory-specific properties (DS 1.4). Only meaningful if factory != null."
		   });
		addAnnotation
		  (getComponentDescription_References(),
		   source,
		   new String[] {
			   "documentation", "Other services this component needs."
		   });
		addAnnotation
		  (getComponentDescription_LifecycleHooks(),
		   source,
		   new String[] {
			   "documentation", "Activate/deactivate/modified callbacks plus DS 1.4 activation fields. Replaces the flat OSGi DS attributes (activate, deactivate, modified, activationFields, init)."
		   });
		addAnnotation
		  (getComponentDescription_Provider(),
		   source,
		   new String[] {
			   "documentation", "The provider that owns this description. Non-containment: the containing relation runs the other way via ServiceProvider.descriptions."
		   });
		addAnnotation
		  (serviceProviderEClass,
		   source,
		   new String[] {
			   "documentation", "Language-neutral equivalent of an OSGi Bundle: a deployment unit that owns component descriptions and registers services. Identifies who has registered what in the registry; used by PDP for authorization (subject = provider)."
		   });
		addAnnotation
		  (getServiceProvider_SymbolicName(),
		   source,
		   new String[] {
			   "documentation", "OSGi-style Bundle-SymbolicName, e.g. \'com.example.payments.rest\'. Used as the wire-identifier for the provider."
		   });
		addAnnotation
		  (getServiceProvider_Descriptions(),
		   source,
		   new String[] {
			   "documentation", "DS component descriptions owned by this provider. Containment: descriptions live and die with the provider."
		   });
		addAnnotation
		  (getServiceProvider_Implementations(),
		   source,
		   new String[] {
			   "documentation", "Concrete service implementations owned by this provider. Containment: ownership and authority for publish/withdraw flow from the provider that contains the implementation."
		   });
		addAnnotation
		  (serviceImplementationEClass,
		   source,
		   new String[] {
			   "documentation", "A concrete realization of one or more ServiceInterfaces by a single provider, optionally reachable over one or more transport flavors. Distinct from ComponentDescription because not all implementations are DS-driven (plain Java services, hand-wired TS modules, ad-hoc Python objects). When DS-driven, componentDescription points back to the description."
		   });
		addAnnotation
		  (getServiceImplementation_Description(),
		   source,
		   new String[] {
			   "documentation", "Doc text."
		   });
		addAnnotation
		  (getServiceImplementation_ImplementationId(),
		   source,
		   new String[] {
			   "documentation", "Language-neutral symbolic id of the backing class/module/file."
		   });
		addAnnotation
		  (getServiceImplementation_ServiceInterfaces(),
		   source,
		   new String[] {
			   "documentation", "ServiceInterfaces this implementation satisfies. At least one. Non-containment: interfaces are owned by the catalog."
		   });
		addAnnotation
		  (getServiceImplementation_Flavors(),
		   source,
		   new String[] {
			   "documentation", "Transport flavors over which this implementation is reachable. Empty = local-only (no remote consumers). When publishing to RemoteServiceRegistry, MUST be non-empty (OCL invariant TODO)."
		   });
		addAnnotation
		  (getServiceImplementation_Properties(),
		   source,
		   new String[] {
			   "documentation", "Implementation-specific properties (service.ranking, region, tenant, \u2026). Visible to consumers via lookup filters."
		   });
		addAnnotation
		  (getServiceImplementation_ComponentDescription(),
		   source,
		   new String[] {
			   "documentation", "Back-link to the DS ComponentDescription, if this implementation is DS-driven. Non-containment; can be null for plain (non-DS) implementations."
		   });
		addAnnotation
		  (getServiceImplementation_UpdatePolicy(),
		   source,
		   new String[] {
			   "documentation", "Per-implementation override of ServiceInterface.updatePolicy. UNSPECIFIED = inherit from the interface (the common case). Evaluated by the broker when a successor declaring replaces = this implementation is published. Not part of the im1 fingerprint."
		   });
		addAnnotation
		  (getServiceImplementation_Replaces(),
		   source,
		   new String[] {
			   "documentation", "The registered ServiceImplementation this one supersedes, typically the previous version under the same name. Non-containment, resolved by the broker via (name, version) like serviceInterfaces are resolved against the catalog. Null = plain publish (today\'s behaviour: same (name, version) is deduplicated synchronously, a different one simply coexists). Set = the effective update policy decides what happens to the predecessor: nothing (EVERGREEN), UPGRADE_AVAILABLE + drain (DEPRECATE_AND_DRAIN), or UNREGISTERING after cutoverGraceMillis (HARD_CUTOVER)."
		   });
		addAnnotation
		  (getServiceImplementation_CutoverGraceMillis(),
		   source,
		   new String[] {
			   "documentation", "HARD_CUTOVER only: failover window in milliseconds between publishing this implementation and the broker retiring the one named in replaces. 0 / unset = broker default. Ignored for the other policies."
		   });
		addAnnotation
		  (getServiceImplementation_Capabilities(),
		   source,
		   new String[] {
			   "documentation", "Implementation-level capabilities, valid for every flavor of this implementation (content types, encodings, tenant/region, \u2026). Transport-specific ones belong on the ServiceFlavor. The broker derives a \'services.transport\' capability per flavor from ServiceFlavor.kind automatically, so plain publishers need not declare anything here."
		   });
		addAnnotation
		  (getServiceImplementation_Tags(),
		   source,
		   new String[] {
			   "documentation", "Tag paths the implementation asks for, e.g. \'payment/terms/instant\' (#272). Only a request: the tag service assigns a tag that exists and is self-assignable, and files every other one for an administrator to accept or discard. Not part of the im1 fingerprint \u2014 tagging something does not change what it is."
		   });
		addAnnotation
		  (serviceFlavorEClass,
		   source,
		   new String[] {
			   "documentation", "Abstract base for a transport binding. Concrete subclasses (RestFlavor, MessagingFlavor, \u2026) add transport-specific defaults. Operation-level bindings live in operationFlavors. Extended by third-party flavor plugins."
		   });
		addAnnotation
		  (getServiceFlavor_Kind(),
		   source,
		   new String[] {
			   "documentation", "Discriminator that matches ConsumerCapability.supportedFlavors. Redundant with the concrete subclass but useful when filtering heterogeneous flavor lists at the registry."
		   });
		addAnnotation
		  (getServiceFlavor_OperationFlavors(),
		   source,
		   new String[] {
			   "documentation", "Per-operation transport bindings (HTTP method+path for REST, request/reply channel for a messaging broker, \u2026). Empty = the flavor\'s interface-level defaults apply to every operation."
		   });
		addAnnotation
		  (getServiceFlavor_Capabilities(),
		   source,
		   new String[] {
			   "documentation", "Transport-level capabilities of this flavor (MQTT protocol version, QoS ceiling, TLS, supported media types, \u2026). Added to the implementation\'s effective capability set when matching Requirements. The \'services.transport\' capability with kind = this flavor\'s kind is implied and need not be listed."
		   });
		addAnnotation
		  (getServiceFlavor_SecuritySchemes(),
		   source,
		   new String[] {
			   "documentation", "How a caller proves a principal on this transport \u2014 the HOW that satisfies the contract\'s SecurityRequirement. Several schemes are alternatives (OR): a caller satisfies any one of them. Empty = the flavor says nothing about proof; combined with a requirement that demands authentication, the serving node cannot serve the flavor and must refuse to, rather than run open (fail closed). Implied in the effective capability set as namespace \'services.security\' with kind = each scheme\'s kind; not to be listed in capabilities by hand."
		   });
		addAnnotation
		  (restFlavorEClass,
		   source,
		   new String[] {
			   "documentation", "HTTP/REST transport. Operations map to (HTTP method, base path + operation path) tuples; bodies are encoded with the listed content types."
		   });
		addAnnotation
		  (getRestFlavor_Host(),
		   source,
		   new String[] {
			   "documentation", "Optional host (scheme://host[:port]). When null, consumers receive the host from the ServiceReference at lookup time (allows the same model to describe many deployment endpoints)."
		   });
		addAnnotation
		  (getRestFlavor_BasePath(),
		   source,
		   new String[] {
			   "documentation", "Path prefix shared by all operations of this flavor, e.g. \'/api/v1/payment\'. Operations append their own path on top."
		   });
		addAnnotation
		  (getRestFlavor_ContentTypes(),
		   source,
		   new String[] {
			   "documentation", "Default Accept / Content-Type values that operations inherit. Empty = \'application/json\' assumed."
		   });
		addAnnotation
		  (messagingFlavorEClass,
		   source,
		   new String[] {
			   "documentation", "A transport over a messaging broker, whichever protocol the broker speaks. Over messaging the API is one \u2014 publish to a channel, subscribe to a channel, a request and its answer \u2014 so one flavor describes it: where the broker is, which channel each operation is reached on, and where answers go. The protocol is the flavor\'s kind (MQTT, AMQP) and the scheme of its broker URLs; it decides what a channel is called (a topic with \'/\' levels, a routing key with \'.\' segments) and nothing about the shape of this class."
		   });
		addAnnotation
		  (getMessagingFlavor_Brokers(),
		   source,
		   new String[] {
			   "documentation", "One or more broker URLs \u2014 tcp://, ssl://, ws://, wss:// for MQTT, amqp:// or amqps:// (the virtual host as the path) for AMQP. Without user or password: the flavor is announced to every consumer. Multiple brokers indicate a high-availability cluster; the client picks one and fails over."
		   });
		addAnnotation
		  (getMessagingFlavor_Channel(),
		   source,
		   new String[] {
			   "documentation", "Base channel for incoming calls: a topic over MQTT, a routing key over AMQP. An operation is reached on <channel><separator><operation name> \u2014 \'/\' over MQTT, \'.\' over AMQP \u2014 unless its MessagingOperationFlavor.channel says otherwise."
		   });
		addAnnotation
		  (getMessagingFlavor_ReplyChannel(),
		   source,
		   new String[] {
			   "documentation", "Base channel for answers. Set: a consumer listens on a subtree of its own name below it and names the exact channel in each call, which is what lets a broker\'s ACL say who may read which answers. Null: the flavor names no place for answers and the consumer\'s connection provides one \u2014 a reply channel only it reads, named in the call."
		   });
		addAnnotation
		  (getMessagingFlavor_Exchange(),
		   source,
		   new String[] {
			   "documentation", "The exchange calls are published to, where the protocol has exchanges (AMQP). Null = the topic exchange every AMQP 0-9-1 broker declares, amq.topic. Meaningless over MQTT."
		   });
		addAnnotation
		  (getMessagingFlavor_DefaultQos(),
		   source,
		   new String[] {
			   "documentation", "Default QoS for operations. Per-operation override possible via MessagingOperationFlavor.qos."
		   });
		addAnnotation
		  (serviceOperationFlavorEClass,
		   source,
		   new String[] {
			   "documentation", "Abstract transport-binding refinement for a single operation. Concrete subclasses (RestOperationFlavor, MessagingOperationFlavor) add transport-specific fields."
		   });
		addAnnotation
		  (getServiceOperationFlavor_Operation(),
		   source,
		   new String[] {
			   "documentation", "The ServiceOperation this flavor binding applies to. Non-containment: the operation is owned by its ServiceInterface."
		   });
		addAnnotation
		  (getServiceOperationFlavor_Consumes(),
		   source,
		   new String[] {
			   "documentation", "Content-Types of accepted request bodies. Overrides the flavor-level default for this operation."
		   });
		addAnnotation
		  (getServiceOperationFlavor_Produces(),
		   source,
		   new String[] {
			   "documentation", "Content-Types of produced response bodies. Overrides the flavor-level default for this operation."
		   });
		addAnnotation
		  (restOperationFlavorEClass,
		   source,
		   new String[] {
			   "documentation", "REST binding for one operation: HTTP method + path under the RestFlavor.basePath + expected success status codes + optional per-parameter wire placement (parameterBindings) + the status a declared error travels as (exceptionBindings). An operation whose return value is a stream (Delivery::STREAM or Delivery::BROADCAST) is served as Server-Sent Events: a STREAM as the response to the call, one event per value, ended by the provider or by the caller closing the connection; a BROADCAST to every open subscription, at the provider\'s pace, each receiver buffering by its overflow policy."
		   });
		addAnnotation
		  (getRestOperationFlavor_Method(),
		   source,
		   new String[] {
			   "documentation", "HTTP method (GET, POST, \u2026)."
		   });
		addAnnotation
		  (getRestOperationFlavor_Path(),
		   source,
		   new String[] {
			   "documentation", "Path appended to RestFlavor.basePath. Null = operation lives directly at basePath. Path templates (\'/payments/{id}\') are allowed; the framework substitutes path parameters by name from the operation\'s Parameters."
		   });
		addAnnotation
		  (getRestOperationFlavor_ReturnCodes(),
		   source,
		   new String[] {
			   "documentation", "HTTP status codes that count as a successful response (typically [200] or [200, 204]). Any other status is mapped to one of the operation\'s ServiceExceptions. Empty = [200]: that is how the dispatcher, the resource template and the fingerprint read it, and how every publisher that never names a code is to be read."
		   });
		addAnnotation
		  (getRestOperationFlavor_ParameterBindings(),
		   source,
		   new String[] {
			   "documentation", "Where each Parameter of the operation travels on the wire. Lets a REST binding express GET /payments/{id}?currency=EUR with a tenant header instead of forcing everything into the body (OPEN_ISSUES W3). A parameter without an entry keeps the convention the SDKs used before the bindings were driven: a single EObject is the payload, anything else a query parameter. The model names BODY as the default, but there is no encoding for several primitive arguments in one payload, so an undeclared parameter travels the older way until that wire shape exists."
		   });
		addAnnotation
		  (getRestOperationFlavor_ExceptionBindings(),
		   source,
		   new String[] {
			   "documentation", "Which HTTP status each declared error of the operation travels as. returnCodes says which statuses mean success; this says what the others mean. An exception without an entry is a 500 \u2014 it is still the exception it is, just without a status of its own. Transport-specific by design, like ParameterBinding: it lives in the flavor layer, so a status change never moves a contract address, and an MQTT flavor answers with a reason code instead."
		   });
		addAnnotation
		  (restParameterBindingEClass,
		   source,
		   new String[] {
			   "documentation", "Wire placement of one operation Parameter inside a RestOperationFlavor. Owned by the flavor, so it is implementation-specific (im1 layer) and never touches the catalog contract (sd1)."
		   });
		addAnnotation
		  (getRestParameterBinding_Parameter(),
		   source,
		   new String[] {
			   "documentation", "The Parameter of the bound ServiceOperation. Non-containment: parameters are owned by the catalog operation, same resolution rule as ServiceOperationFlavor.operation."
		   });
		addAnnotation
		  (getRestParameterBinding_Binding(),
		   source,
		   new String[] {
			   "documentation", "BODY / QUERY / HEADER / PATH. PATH requires a matching \'{parameterName}\' segment in RestOperationFlavor.path; the broker checks that on publish (the static OCL only checks that a path exists)."
		   });
		addAnnotation
		  (getRestParameterBinding_WireName(),
		   source,
		   new String[] {
			   "documentation", "Name used on the wire when it differs from the Parameter name: query key, header name (\'X-Tenant\') or path template variable. Null = the Parameter name."
		   });
		addAnnotation
		  (restExceptionBindingEClass,
		   source,
		   new String[] {
			   "documentation", "The HTTP status one declared ServiceException of an operation travels as. Owned by the flavor, so it is implementation-specific (im1 layer) and never touches the catalog contract (sd1) \u2014 the same layering as RestParameterBinding. Without such a binding an error is a 500."
		   });
		addAnnotation
		  (getRestExceptionBinding_Exception(),
		   source,
		   new String[] {
			   "documentation", "The declared error of the bound ServiceOperation. Non-containment: exceptions are owned by the catalog ServiceInterface, same resolution rule as RestParameterBinding.parameter."
		   });
		addAnnotation
		  (getRestExceptionBinding_Status(),
		   source,
		   new String[] {
			   "documentation", "HTTP status this error is answered with, e.g. 409 for a conflict or 404 for something not found. A plain int rather than an enum: the set of codes in use is not ours to close, and a provider that answers with 418 is stating a fact, not asking permission."
		   });
		addAnnotation
		  (messagingOperationFlavorEClass,
		   source,
		   new String[] {
			   "documentation", "How one operation is reached over a messaging broker. Each value overrides the MessagingFlavor default when set."
		   });
		addAnnotation
		  (getMessagingOperationFlavor_Channel(),
		   source,
		   new String[] {
			   "documentation", "The full channel of this operation. Null = <MessagingFlavor.channel><separator><operation name>."
		   });
		addAnnotation
		  (getMessagingOperationFlavor_ReplyChannel(),
		   source,
		   new String[] {
			   "documentation", "Overrides MessagingFlavor.replyChannel for this operation."
		   });
		addAnnotation
		  (getMessagingOperationFlavor_Qos(),
		   source,
		   new String[] {
			   "documentation", "Overrides MessagingFlavor.defaultQos for this operation. Unsettable, and that is what makes the override expressible at all (issue #81): without it EMF reports the enum\'s first literal for an operation that said nothing, and the flavor default could never apply."
		   });
		addAnnotation
		  (securityRequirementEClass,
		   source,
		   new String[] {
			   "documentation", "The WHAT of security: what a caller must present before an operation runs. Transport-neutral and part of the contract (ServiceInterface.security, ServiceOperation.security), unlike a SecurityScheme, which is the HOW and lives on the flavor. Scopes are the contract\'s vocabulary, as in OpenAPI: a name the caller\'s credential must carry. Mapping a scope to roles, groups or clients is the identity provider\'s business and never touches the document. What this class cannot say, by design: object-level rules such as \'only the registration you published\' or \'only your own session\' \u2014 those stay with the serving code, the way row-level rules stay with a database."
		   });
		addAnnotation
		  (getSecurityRequirement_Authenticated(),
		   source,
		   new String[] {
			   "documentation", "True = the caller must be an authenticated principal; an anonymous call is refused before the operation runs. False with scopes present is a contradiction and invalid."
		   });
		addAnnotation
		  (getSecurityRequirement_Scopes(),
		   source,
		   new String[] {
			   "documentation", "Scope names the caller\'s credential must carry, ALL of them (AND). Alternatives are expressed as separate operations or separate contracts, not here. Empty with authenticated = true means \'any authenticated principal\'. Spelled the way the identity provider will see them, e.g. \'payment:write\', so the document is what a scope-to-role mapping is generated from."
		   });
		addAnnotation
		  (securitySchemeEClass,
		   source,
		   new String[] {
			   "documentation", "The HOW of security: one way a caller proves a principal on one transport. Abstract base extended like ServiceFlavor \u2014 concrete subclasses here, further ones by third parties. Contained by the flavor (ServiceFlavor.securitySchemes), because proof is a property of the wire: the same contract may be served with a bearer token over REST and with the connection\'s identity over MQTT. The name identifies the scheme within the flavor, like an OpenAPI securitySchemes key. Which credentials a CALLER uses to satisfy a scheme is configuration of the calling node and never part of any document."
		   });
		addAnnotation
		  (getSecurityScheme_Kind(),
		   source,
		   new String[] {
			   "documentation", "Discriminator, redundant with the concrete subclass; this is what the implied \'services.security\' capability carries and what a consumer filters on."
		   });
		addAnnotation
		  (bearerTokenSchemeEClass,
		   source,
		   new String[] {
			   "documentation", "An OAuth 2.0 / OpenID Connect bearer token (RFC 6750), the backend-to-backend case being a client-credentials token of the calling node. Over REST it travels in the Authorization header; over MQTT 5 as a user property of the request message, the connection\'s own authentication being the messaging broker\'s business (ConnectionScheme). The serving node verifies signature, issuer, audience and lifetime itself on every call, whether or not something in front of it already did (defense in depth). The principal is the token\'s subject."
		   });
		addAnnotation
		  (getBearerTokenScheme_Issuer(),
		   source,
		   new String[] {
			   "documentation", "The expected \'iss\' claim \u2014 the identity provider (realm) the serving node trusts. Required: a scheme without an issuer cannot be verified and is invalid."
		   });
		addAnnotation
		  (getBearerTokenScheme_Audiences(),
		   source,
		   new String[] {
			   "documentation", "Accepted \'aud\' values; the token must carry at least one of them. This is what stops a token minted for the broker from being replayed against a provider, or one tenant\'s token against another\'s node. Empty = the serving node\'s configured audience applies."
		   });
		addAnnotation
		  (getBearerTokenScheme_JwksUri(),
		   source,
		   new String[] {
			   "documentation", "Where the verifier fetches the signing keys. Null = discovered from the issuer\'s well-known configuration."
		   });
		addAnnotation
		  (getBearerTokenScheme_ScopeClaim(),
		   source,
		   new String[] {
			   "documentation", "The claim that carries the scopes of SecurityRequirement.scopes, as the identity provider spells it: \'scope\' (space-separated, the OAuth default) or e.g. \'roles\'. Null = \'scope\'."
		   });
		addAnnotation
		  (mutualTlsSchemeEClass,
		   source,
		   new String[] {
			   "documentation", "The caller proves itself with a client certificate on the TLS connection; the principal is the certificate\'s subject. Scopes of a SecurityRequirement are then taken from the serving node\'s mapping of certificate subjects, not from the wire."
		   });
		addAnnotation
		  (getMutualTlsScheme_TrustedIssuers(),
		   source,
		   new String[] {
			   "documentation", "Distinguished names of the certificate authorities whose client certificates are accepted. Empty = the serving node\'s trust store decides."
		   });
		addAnnotation
		  (connectionSchemeEClass,
		   source,
		   new String[] {
			   "documentation", "Identity is established once per connection and enforced OUTSIDE the service: a messaging broker\'s authentication and ACL on the request and response topic trees (the consumer segment of a response topic is bound to the connection\'s identity, which is why request and response live in separate trees, #98), or a gateway that terminates authentication in front of a REST node. The serving node verifies nothing per call and this scheme says so explicitly, so that a document without any scheme is never mistaken for this one. Scopes cannot be checked per call under this scheme; a requirement that names scopes is therefore not satisfiable by it alone."
		   });
		addAnnotation
		  (apiKeySchemeEClass,
		   source,
		   new String[] {
			   "documentation", "The caller presents a key the endpoint issued to it, in a header, a query parameter or a cookie \u2014 OpenAPI\'s apiKey scheme (#299). Describes endpoints that are not Fennec Services nodes, such as those a bridge announces; a Fennec Services node never serves with it, and a flavor whose only scheme is an API key is refused rather than served open. Which key a caller presents is configuration of the calling node (ApiKeySupplier), never part of a document. A key identifies a caller and carries no scopes: a requirement that names scopes is not satisfiable by it alone, as with a ConnectionScheme."
		   });
		addAnnotation
		  (getApiKeyScheme_In(),
		   source,
		   new String[] {
			   "documentation", "Where the key travels."
		   });
		addAnnotation
		  (getApiKeyScheme_ParameterName(),
		   source,
		   new String[] {
			   "documentation", "The name of the header, query parameter or cookie that carries the key, e.g. \'X-API-Key\' or \'api_key\'. Required: without it a caller cannot tell where to put the key."
		   });
		addAnnotation
		  (principalEClass,
		   source,
		   new String[] {
			   "documentation", "The WHO: an authenticated identity as the broker or a serving node established it from a verified credential \u2014 never taken from a request body, a path segment or a self-declared header. Contrast with the origin token (ClientOrigin, #125): that is an audit label a client chooses, and it stays one. A principal is runtime state like the registration or session it hangs on; it is in no catalog document and in no snapshot."
		   });
		addAnnotation
		  (getPrincipal_Subject(),
		   source,
		   new String[] {
			   "documentation", "Who: the credential\'s subject \u2014 the OIDC \'sub\' of a bearer token, the subject of a client certificate. For a node this is its client identity, and it is what consumerId, the consumer segment of an MQTT response topic and a provider\'s claim of authorship are checked against."
		   });
		addAnnotation
		  (getPrincipal_Issuer(),
		   source,
		   new String[] {
			   "documentation", "Who vouched for it: the token\'s \'iss\' or the certificate issuer. Together with subject it is the identity; the same subject from another issuer is somebody else."
		   });
		addAnnotation
		  (getPrincipal_Scopes(),
		   source,
		   new String[] {
			   "documentation", "The scopes the credential carried, as verified. Kept so that an authorization decision after the call \u2014 a drain, an event delivery \u2014 can be made without the credential still being at hand."
		   });
		addAnnotation
		  (serviceReferenceEClass,
		   source,
		   new String[] {
			   "documentation", "Consumer-side handle to a registered service, equivalent to org.osgi.framework.ServiceReference. The id is the language-neutral counterpart of OSGi service.id (UUID rather than long). Properties are typed (Property containments) instead of an untyped map."
		   });
		addAnnotation
		  (getServiceReference__GetProperty__String(),
		   source,
		   new String[] {
			   "documentation", "Looks up a property value by key. Returns null when no property with that name exists. Return type is EJavaObject because the concrete value type depends on the Property subclass.",
			   "body", "for (Property property : getProperties()) {\n\tif (key != null && key.equals(property.getName())) {\n\t\t<%org.eclipse.emf.ecore.EStructuralFeature%> value = property.eClass().getEStructuralFeature(\"value\");\n\t\treturn value == null ? null : property.eGet(value);\n\t}\n}\nreturn null;"
		   });
		addAnnotation
		  ((getServiceReference__GetProperty__String()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "Property name. Case-sensitive."
		   });
		addAnnotation
		  (getServiceReference__GetPropertyKeys(),
		   source,
		   new String[] {
			   "documentation", "Returns the names of all defined properties, in undefined order. Empty list if no properties are set.",
			   "body", "<%org.eclipse.emf.common.util.EList%><String> keys = new <%org.eclipse.emf.common.util.BasicEList%><String>();\nfor (Property property : getProperties()) {\n\tif (property.getName() != null) {\n\t\tkeys.add(property.getName());\n\t}\n}\nreturn keys;"
		   });
		addAnnotation
		  (getServiceReference_Id(),
		   source,
		   new String[] {
			   "documentation", "UUID assigned by the registry at registration time. Replaces OSGi \'service.id: long\' to remain stable across processes."
		   });
		addAnnotation
		  (getServiceReference_Properties(),
		   source,
		   new String[] {
			   "documentation", "Service properties at the time of registration / last setProperties call. Includes both framework properties (service.id, service.ranking, \u2026) and provider-supplied properties."
		   });
		addAnnotation
		  (getServiceReference_Provider(),
		   source,
		   new String[] {
			   "documentation", "Provider that registered the service. Replaces OSGi \'bundle: long\'."
		   });
		addAnnotation
		  (getServiceReference_Registration(),
		   source,
		   new String[] {
			   "documentation", "Provider-side handle on the same service, paired via eOpposite. Null only during the brief window between unregister() and removal. TRANSIENT: broker-side registrations are runtime handles without a containment home in the persisted registry \u2014 a serialized link would tear every snapshot apart."
		   });
		addAnnotation
		  (serviceRegistrationEClass,
		   source,
		   new String[] {
			   "documentation", "Provider-side handle to a registered service, equivalent to org.osgi.framework.ServiceRegistration. The provider holds onto this to unregister later or to modify properties."
		   });
		addAnnotation
		  (getServiceRegistration__Unregister(),
		   source,
		   new String[] {
			   "documentation", "Removes the service from the registry. Fires UNREGISTERING BEFORE removal (OSGi semantics, consumers get one last chance to release the service). Then removes from registry and propagates withdrawal to the Remote Registry asynchronously."
		   });
		addAnnotation
		  (getServiceRegistration__SetProperties__EList(),
		   source,
		   new String[] {
			   "documentation", "Replaces the property set on the registration. Fires MODIFIED to listeners whose filter still matches, MODIFIED_ENDMATCH to listeners whose filter no longer matches."
		   });
		addAnnotation
		  ((getServiceRegistration__SetProperties__EList()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "The new property set. Empty list = clear all provider-supplied properties (framework properties remain)."
		   });
		addAnnotation
		  (getServiceRegistration_Reference(),
		   source,
		   new String[] {
			   "documentation", "Consumer-side view of the same service, paired via eOpposite. Both Registration and Reference are owned (containment) by the LocalServiceRegistry, not by each other."
		   });
		addAnnotation
		  (getServiceRegistration_Unregistered(),
		   source,
		   new String[] {
			   "documentation", "Becomes true after unregister() has run. Operations on an unregistered registration are no-ops (OCL TODO: forbid in references list of the registry once true)."
		   });
		addAnnotation
		  (getServiceRegistration_Provider(),
		   source,
		   new String[] {
			   "documentation", "The provider that materialised this registration by publishing the implementation (ACQUISITION.md par.8). Non-containment: the registration records the fact, it does not own the provider. Replaces the broker-internal implByRegistration side-map."
		   });
		addAnnotation
		  (getServiceRegistration_Implementation(),
		   source,
		   new String[] {
			   "documentation", "The published implementation this registration stands for. Non-containment \u2014 the implementation stays contained in its provider."
		   });
		addAnnotation
		  (getServiceRegistration_UsingSessions(),
		   source,
		   new String[] {
			   "documentation", "Derived view of the acquisition relation (ACQUISITION.md par.3): the sessions currently holding a lease on this registration. The OWNING side is ConsumerSession.acquisitions \u2014 the lease lifecycle follows the consumer. The usage count is a query (usingSessions size), never stored: stored counters drift on consumer crash. TRANSIENT by design: sessions are runtime state outside the persisted resource \u2014 a serialized link would tear every registry save/copy apart (not contained in a resource)."
		   });
		addAnnotation
		  (getServiceRegistration_PublishedBy(),
		   source,
		   new String[] {
			   "documentation", "Which system published this registration, as the client origin token \'label/runtimeId\' (issue #125). Written by the broker from the X-DDSR-Origin header of the publish call and carried by a modify in place, so the field always names the system responsible for what is registered now. Runtime state, like the registration itself: registrations are in no snapshot and in no wire document, so this field alone could be written but never read back. It is therefore PROJECTED onto the reference as the property ddsr.origin, which is where a lookup, an event and an auditor can see it \u2014 one source, one projection. After a broker restart the providers re-publish and the field is written again. A withdraw has no counterpart here: the registration is gone with it, and only the broker log keeps that."
		   });
		addAnnotation
		  (getServiceRegistration_Principal(),
		   source,
		   new String[] {
			   "documentation", "Who published this registration, as verified by the broker (S2). The provider\'s symbolicName and the origin token are claims; this is what they are checked against. withdraw, modify and heartbeat are accepted only from the same principal \u2014 the object-level rule no contract can state. Null only on a broker that runs without authentication, which is a deployment\'s explicit choice, never a default. TRANSIENT like acquisitions: never on the wire in either direction \u2014 a client cannot assert it in a document it sends, and a document returned to a client does not carry it. An auditor sees it, like publishedBy, only through a projection the broker chooses."
		   });
		addAnnotation
		  (getServiceRegistration_Domain(),
		   source,
		   new String[] {
			   "documentation", "The tenant or topology this registration belongs to. Registrations and sessions are domain-bound, contracts are not: the same ServiceInterface may be served in several domains. A lookup only ever sees the registrations of the caller\'s domain, and an event only reaches the sessions of its domain. Taken by the broker from the verified credential (an audience or a claim), never from the document. Null = the broker\'s single default domain. TRANSIENT like acquisitions: never on the wire in either direction \u2014 a client cannot assert it in a document it sends, and a document returned to a client does not carry it. An auditor sees it, like publishedBy, only through a projection the broker chooses."
		   });
		addAnnotation
		  (getServiceRegistration_ConsumerCount(),
		   source,
		   new String[] {
			   "documentation", "Derived usage count (ACQUISITION.md par.9): the number of sessions currently holding a lease. Computed via the OCL setting delegate \u2014 never stored (stored counters drift on consumer crash). Runtime-only like the relation it derives from: volatile/transient, requires the Fennec OCL engine to be present; without a registered delegate factory the getter fails rather than lying."
		   });
		addAnnotation
		  (consumerSessionEClass,
		   source,
		   new String[] {
			   "documentation", "Consumer-side counterpart of ServiceRegistration (ACQUISITION.md): the session OWNS the acquisition leases, because their lifecycle follows the consumer \u2014 one heartbeat renews all of them, one shutdown or crash releases all of them. Maintained by an idempotent full-replace (PUT /consumers/{consumerId}); a lease expires after 2x the renewal interval. Acquisition is a cooperative protocol, not enforcement: invocation runs peer-to-peer past the broker."
		   });
		addAnnotation
		  (getConsumerSession_ConsumerId(),
		   source,
		   new String[] {
			   "documentation", "The identity the consumer calls itself by, and one name for three things: this session, the consumer segment of its MQTT response topics, and \u2014 on an authenticated broker \u2014 the subject of its principal. The broker refuses a PUT whose id is not the caller\'s own (ACQUISITION.md par.7), which closes the session-takeover hole of an unauthenticated id."
		   });
		addAnnotation
		  (getConsumerSession_Origin(),
		   source,
		   new String[] {
			   "documentation", "Where the consumer behind this session came from, as the client origin token \'label/runtimeId\' (issue #125). The consumerId says WHO claims to be calling and is chosen by the client; this says which deployment and which run of it the call actually reached the broker from. Session-scoped by construction: the runtime id half is the framework UUID, so it is new after every restart and identifies no person and no durable machine."
		   });
		addAnnotation
		  (getConsumerSession_Principal(),
		   source,
		   new String[] {
			   "documentation", "The verified identity behind this session (S2). The session is bound to it: only the same principal renews or deletes it, and what is served to it \u2014 lookups, events \u2014 is filtered by its domain. Null only on a broker that runs without authentication. TRANSIENT like acquisitions: never on the wire in either direction \u2014 a client cannot assert it in a document it sends, and a document returned to a client does not carry it. An auditor sees it, like publishedBy, only through a projection the broker chooses."
		   });
		addAnnotation
		  (getConsumerSession_Domain(),
		   source,
		   new String[] {
			   "documentation", "The tenant or topology this consumer acts in, taken from its verified credential; see ServiceRegistration.domain. Null = the broker\'s single default domain. TRANSIENT like acquisitions: never on the wire in either direction \u2014 a client cannot assert it in a document it sends, and a document returned to a client does not carry it. An auditor sees it, like publishedBy, only through a projection the broker chooses."
		   });
		addAnnotation
		  (getConsumerSession_LastRenewal(),
		   source,
		   new String[] {
			   "documentation", "Broker-side timestamp of the last session PUT. The lease of every acquisition expires after 2x the renewal interval without one."
		   });
		addAnnotation
		  (getConsumerSession_Capabilities(),
		   source,
		   new String[] {
			   "documentation", "What this consumer can speak (flavors, greediness, ...). Owned by the session so lookups and drain decisions can consult it without a separate transport."
		   });
		addAnnotation
		  (getConsumerSession_Acquisitions(),
		   source,
		   new String[] {
			   "documentation", "The registrations this consumer claims to be using \u2014 the OWNING side of the acquisition relation. Points at the stable ServiceRegistration, not at the ServiceReference: references are the wire artefact and their ids regenerate on broker restart. Over-claiming is harmless (delays drain), under-claiming only hurts the consumer itself (loses drain protection). TRANSIENT: the wire form of a session carries sibling ServiceReference id-stubs instead (same convention as publish)."
		   });
		addAnnotation
		  (componentConfigurationEClass,
		   source,
		   new String[] {
			   "documentation", "Runtime instance of a ComponentDescription with resolved configuration and references. Models org.osgi.service.component.runtime.dto.ComponentConfigurationDTO. The id attribute carries OSGi component.id; it is intentionally NOT marked iD=true because NamedElement.name is already the XMI identifier."
		   });
		addAnnotation
		  (getComponentConfiguration_Id(),
		   source,
		   new String[] {
			   "documentation", "OSGi component.id, runtime-assigned. Unique within the LocalServiceRegistry but not necessarily across the federation."
		   });
		addAnnotation
		  (getComponentConfiguration_Description(),
		   source,
		   new String[] {
			   "documentation", "The ComponentDescription this configuration is an instance of. Non-containment."
		   });
		addAnnotation
		  (getComponentConfiguration_State(),
		   source,
		   new String[] {
			   "documentation", "Current lifecycle state. The Java/TS DDSR runtime MUST agree on the same transitions for the same observable events (NFR-Behavioral-Parity)."
		   });
		addAnnotation
		  (getComponentConfiguration_Properties(),
		   source,
		   new String[] {
			   "documentation", "Effective properties at this point in time (Description.properties merged with Configuration Admin overrides)."
		   });
		addAnnotation
		  (getComponentConfiguration_SatisfiedReferences(),
		   source,
		   new String[] {
			   "documentation", "ComponentReferences whose cardinality is currently satisfied."
		   });
		addAnnotation
		  (getComponentConfiguration_UnsatisfiedReferences(),
		   source,
		   new String[] {
			   "documentation", "ComponentReferences whose cardinality is not currently met (the reason the configuration is UNSATISFIED_REFERENCE, if applicable)."
		   });
		addAnnotation
		  (getComponentConfiguration_Failure(),
		   source,
		   new String[] {
			   "documentation", "Structured failure information when state = FAILED_ACTIVATION. Must be null in any other state (OCL invariant TODO)."
		   });
		addAnnotation
		  (getComponentConfiguration_Service(),
		   source,
		   new String[] {
			   "documentation", "The ServiceReference the configuration publishes when ACTIVE. Null if the component is not a service publisher (e.g. immediate=true with no provided service)."
		   });
		addAnnotation
		  (satisfiedReferenceEClass,
		   source,
		   new String[] {
			   "documentation", "Snapshot of a satisfied ComponentReference at runtime: the declared reference name plus the actual ServiceReferences currently bound."
		   });
		addAnnotation
		  (getSatisfiedReference_Name(),
		   source,
		   new String[] {
			   "documentation", "ComponentReference.name this snapshot belongs to."
		   });
		addAnnotation
		  (getSatisfiedReference_Target(),
		   source,
		   new String[] {
			   "documentation", "LDAP target filter that was effective at binding time."
		   });
		addAnnotation
		  (getSatisfiedReference_BoundServices(),
		   source,
		   new String[] {
			   "documentation", "Currently bound ServiceReferences."
		   });
		addAnnotation
		  (unsatisfiedReferenceEClass,
		   source,
		   new String[] {
			   "documentation", "Snapshot of a ComponentReference that does not meet its cardinality. Lists candidate target services (may be empty) so operators can see which targets exist but were rejected, e.g. by a target filter."
		   });
		addAnnotation
		  (getUnsatisfiedReference_Name(),
		   source,
		   new String[] {
			   "documentation", "ComponentReference.name this snapshot belongs to."
		   });
		addAnnotation
		  (getUnsatisfiedReference_Target(),
		   source,
		   new String[] {
			   "documentation", "LDAP target filter in effect."
		   });
		addAnnotation
		  (getUnsatisfiedReference_TargetServices(),
		   source,
		   new String[] {
			   "documentation", "Services that match the interface but did not satisfy the cardinality / filter / scope. May be empty."
		   });
		addAnnotation
		  (diagnosticEClass,
		   source,
		   new String[] {
			   "documentation", "Language-neutral diagnostic record. Structure follows the standard Diagnostic pattern (severity / message / source / code / data / children) so EMF-shaped tooling on the Java side feels native, but it is DDSR\'s own EClass so TypeScript and Python implementations are not bound to any host-language Diagnostic runtime. Diagnostics nest (children) to carry causation chains."
		   });
		addAnnotation
		  (getDiagnostic_Severity(),
		   source,
		   new String[] {
			   "documentation", "Severity of this diagnostic. An aggregate diagnostic typically carries the maximum severity of its children."
		   });
		addAnnotation
		  (getDiagnostic_Message(),
		   source,
		   new String[] {
			   "documentation", "Human-readable description of the diagnostic. Should be plain text; structured data goes in data."
		   });
		addAnnotation
		  (getDiagnostic_Source(),
		   source,
		   new String[] {
			   "documentation", "Originating subsystem identifier, e.g. \'org.gecko.ddsr.runtime\'. Useful when diagnostics from multiple sources are aggregated."
		   });
		addAnnotation
		  (getDiagnostic_Code(),
		   source,
		   new String[] {
			   "documentation", "Stable numeric code, source-namespaced. 0 = unclassified."
		   });
		addAnnotation
		  (getDiagnostic_Data(),
		   source,
		   new String[] {
			   "documentation", "Stringified contextual data. EMF\'s Diagnostic uses List<Object> here; DDSR uses strings to stay language-neutral on the wire."
		   });
		addAnnotation
		  (getDiagnostic_Children(),
		   source,
		   new String[] {
			   "documentation", "Causation chain (nested diagnostics). Empty for atomic diagnostics."
		   });
		addAnnotation
		  (serviceEventEClass,
		   source,
		   new String[] {
			   "documentation", "Notification about a service lifecycle change. Models org.osgi.framework.ServiceEvent. Delivered synchronously to local ServiceListeners; the Remote Registry sync mechanism may deliver an asynchronous echo across the federation (see REQUIREMENTS \u00a78 Q1)."
		   });
		addAnnotation
		  (getServiceEvent_Type(),
		   source,
		   new String[] {
			   "documentation", "Which lifecycle transition this event reports."
		   });
		addAnnotation
		  (getServiceEvent_Reference(),
		   source,
		   new String[] {
			   "documentation", "The service the event is about."
		   });
		addAnnotation
		  (getServiceEvent_Timestamp(),
		   source,
		   new String[] {
			   "documentation", "When the event was generated. Optional in OSGi semantics; useful for audit trails and event-stream ordering across the federation."
		   });
		addAnnotation
		  (getServiceEvent_ReasonCode(),
		   source,
		   new String[] {
			   "documentation", "Why the transition happened; lets a consumer tell \'gone for good\' from \'replaced\' from \'parked\'. Short stable upper-case token, null for plain REGISTERED / MODIFIED. Broker vocabulary: WITHDRAWN (provider withdrew), REPLACED (same (name, version) republished, or DEPRECATE_AND_DRAIN drain finished), CUTOVER (HARD_CUTOVER grace elapsed), COLDIFIED (idle sweep moved the entry to the cold cache, it is still discoverable and rehydrates on demand), SESSION_EXPIRED, PROVIDER_LOST. Free-form so transports and future policies can add tokens without a model change."
		   });
		addAnnotation
		  (serviceListenerEClass,
		   source,
		   new String[] {
			   "documentation", "Interface a consumer implements to receive ServiceEvents. Equivalent to org.osgi.framework.ServiceListener."
		   });
		addAnnotation
		  (getServiceListener__ServiceChanged__ServiceEvent(),
		   source,
		   new String[] {
			   "documentation", "Called by the registry for each ServiceEvent that matches this listener\'s filter. The framework guarantees that this is called synchronously relative to the operation that produced the event (so consumers see REGISTERED before the registering operation returns)."
		   });
		addAnnotation
		  ((getServiceListener__ServiceChanged__ServiceEvent()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "The event being delivered. Non-null."
		   });
		addAnnotation
		  (getServiceListener_Filter(),
		   source,
		   new String[] {
			   "documentation", "Optional LDAP filter limiting which services trigger serviceChanged. Null = receive events for all services."
		   });
		addAnnotation
		  (serviceRegistryEClass,
		   source,
		   new String[] {
			   "documentation", "Abstract registry base. Holds the shared lookup operations that work the same for local and remote registries. Concrete subclasses are LocalServiceRegistry (in-process, OSGi-like) and RemoteServiceRegistry (the central broker holding the API catalog and global implementation index)."
		   });
		addAnnotation
		  (getServiceRegistry__GetServiceReference__String(),
		   source,
		   new String[] {
			   "documentation", "Returns one ServiceReference for the given interface, picking by service.ranking (descending) and service.id (ascending) on tie. Null if no match."
		   });
		addAnnotation
		  ((getServiceRegistry__GetServiceReference__String()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "ServiceInterface.name."
		   });
		addAnnotation
		  (getServiceRegistry__GetServiceReferences__String_String_ConsumerCapability(),
		   source,
		   new String[] {
			   "documentation", "Returns all matching ServiceReferences ordered by ranking. Honors the consumer\'s flavor capability \u2014 references whose ServiceImplementation has no flavor in capability.supportedFlavors are filtered out."
		   });
		addAnnotation
		  ((getServiceRegistry__GetServiceReferences__String_String_ConsumerCapability()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "ServiceInterface.name."
		   });
		addAnnotation
		  ((getServiceRegistry__GetServiceReferences__String_String_ConsumerCapability()).getEParameters().get(1),
		   source,
		   new String[] {
			   "documentation", "LDAP filter over service properties. Null = no filter."
		   });
		addAnnotation
		  ((getServiceRegistry__GetServiceReferences__String_String_ConsumerCapability()).getEParameters().get(2),
		   source,
		   new String[] {
			   "documentation", "Consumer\'s capability bag (supported flavors etc.). For purely in-process lookup on a LocalServiceRegistry this can be null (no flavor filtering needed)."
		   });
		addAnnotation
		  (getServiceRegistry__GetAllServiceReferences__String_String_ConsumerCapability(),
		   source,
		   new String[] {
			   "documentation", "Like getServiceReferences but ignores ServiceReference visibility constraints (returns even references the caller would not normally see, e.g. across PDP boundaries). Use for administrative tooling and audit."
		   });
		addAnnotation
		  ((getServiceRegistry__GetAllServiceReferences__String_String_ConsumerCapability()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "ServiceInterface.name."
		   });
		addAnnotation
		  ((getServiceRegistry__GetAllServiceReferences__String_String_ConsumerCapability()).getEParameters().get(1),
		   source,
		   new String[] {
			   "documentation", "LDAP filter. Null = no filter."
		   });
		addAnnotation
		  ((getServiceRegistry__GetAllServiceReferences__String_String_ConsumerCapability()).getEParameters().get(2),
		   source,
		   new String[] {
			   "documentation", "Consumer\'s capability bag. Null permitted in administrative context."
		   });
		addAnnotation
		  (getServiceRegistry__AddServiceListener__ServiceListener(),
		   source,
		   new String[] {
			   "documentation", "Registers a listener. Idempotent: adding the same listener twice is a no-op."
		   });
		addAnnotation
		  ((getServiceRegistry__AddServiceListener__ServiceListener()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "Listener to add. Non-null."
		   });
		addAnnotation
		  (getServiceRegistry__RemoveServiceListener__ServiceListener(),
		   source,
		   new String[] {
			   "documentation", "Removes a listener. No-op if not registered."
		   });
		addAnnotation
		  ((getServiceRegistry__RemoveServiceListener__ServiceListener()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "Listener to remove. Non-null."
		   });
		addAnnotation
		  (getServiceRegistry_Kind(),
		   source,
		   new String[] {
			   "documentation", "Discriminator. Duplicates the subclass relationship but simplifies filtering of heterogeneous registry lists."
		   });
		addAnnotation
		  (getServiceRegistry_PublishHooks(),
		   source,
		   new String[] {
			   "documentation", "Plugged-in PublishHook implementations. Consulted in order before publishImplementation / withdrawImplementation accepts a request; if any hook returns a Diagnostic of severity ERROR or CANCEL, the action is rejected and the diagnostic is propagated. Non-containment because hook implementations are usually owned by the integrator\'s adapter component."
		   });
		addAnnotation
		  (getServiceRegistry_DiscoveryHooks(),
		   source,
		   new String[] {
			   "documentation", "Plugged-in DiscoveryHook implementations. Consulted in order before lookup / subscribe operations and to filter result lists."
		   });
		addAnnotation
		  (getServiceRegistry_DistributionHooks(),
		   source,
		   new String[] {
			   "documentation", "Plugged-in DistributionHook implementations. Consulted in order whenever an event crosses the local\u2194remote boundary (outbound from local, inbound from broker)."
		   });
		addAnnotation
		  (localServiceRegistryEClass,
		   source,
		   new String[] {
			   "documentation", "In-process registry. Owns local registrations and listeners, runs the synchronous lifecycle/event semantics, and (when \'remote\' is set) propagates registrations to the Remote Registry asynchronously."
		   });
		addAnnotation
		  (getLocalServiceRegistry__RegisterService__ServiceProvider_ServiceImplementation_EList(),
		   source,
		   new String[] {
			   "documentation", "Provider-facing registration entry point. Step order (REQUIREMENTS FR-Lifecycle-Register): (1) validate against catalog if remote is non-null; (2) allocate service.id and create ServiceReference; (3) add to local references/registrations synchronously; (4) deliver REGISTERED to matching local listeners synchronously, before returning; (5) hand off to async worker that publishes to remote (with retry)."
		   });
		addAnnotation
		  ((getLocalServiceRegistry__RegisterService__ServiceProvider_ServiceImplementation_EList()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "The provider that owns the registration. Used for PDP subject and as the back-link from ServiceReference.provider."
		   });
		addAnnotation
		  ((getLocalServiceRegistry__RegisterService__ServiceProvider_ServiceImplementation_EList()).getEParameters().get(1),
		   source,
		   new String[] {
			   "documentation", "The implementation being registered. Its serviceInterfaces and flavors are advertised in the resulting ServiceReference."
		   });
		addAnnotation
		  ((getLocalServiceRegistry__RegisterService__ServiceProvider_ServiceImplementation_EList()).getEParameters().get(2),
		   source,
		   new String[] {
			   "documentation", "Additional properties at registration time, merged on top of implementation.properties."
		   });
		addAnnotation
		  (getLocalServiceRegistry__FireServiceEvent__ServiceEvent(),
		   source,
		   new String[] {
			   "documentation", "Delivers an event to local listeners that match its filter. Synchronous; returns when all listeners have been notified."
		   });
		addAnnotation
		  ((getLocalServiceRegistry__FireServiceEvent__ServiceEvent()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "The event to deliver."
		   });
		addAnnotation
		  (getLocalServiceRegistry_References(),
		   source,
		   new String[] {
			   "documentation", "All locally registered service references."
		   });
		addAnnotation
		  (getLocalServiceRegistry_Registrations(),
		   source,
		   new String[] {
			   "documentation", "Provider-side handles paired with each reference via eOpposite."
		   });
		addAnnotation
		  (getLocalServiceRegistry_Sessions(),
		   source,
		   new String[] {
			   "documentation", "Consumer sessions holding acquisition leases (ACQUISITION.md par.3/par.4). Runtime state by design: sessions are deliberately NOT persisted to the broker snapshot \u2014 after a broker restart consumers rebuild them via their regular session PUTs (FR-Sync-Reconnect philosophy)."
		   });
		addAnnotation
		  (getLocalServiceRegistry_Configurations(),
		   source,
		   new String[] {
			   "documentation", "Active component configurations (instances of declared components)."
		   });
		addAnnotation
		  (getLocalServiceRegistry_Providers(),
		   source,
		   new String[] {
			   "documentation", "Providers known to this local registry."
		   });
		addAnnotation
		  (getLocalServiceRegistry_Listeners(),
		   source,
		   new String[] {
			   "documentation", "Registered listeners (non-containment because listeners are typically owned by the consumer that wrote them)."
		   });
		addAnnotation
		  (getLocalServiceRegistry_Remote(),
		   source,
		   new String[] {
			   "documentation", "The Remote Registry this local registry is connected to, if any. Null = standalone (no federation, no catalog lookup, no remote publication)."
		   });
		addAnnotation
		  (getLocalServiceRegistry_ConnectionState(),
		   source,
		   new String[] {
			   "documentation", "Health of the link to the Remote Registry. Consumers can read this to know whether lookup results are live (CONNECTED) or possibly stale (DEGRADED / OFFLINE). While DEGRADED or OFFLINE, reads are served from the last known snapshot+event-replay and writes (publishImplementation, withdrawImplementation, catalog mutations) are rejected with a Diagnostic. On reconnect, the registry pulls a fresh snapshot and synthesises ServiceEvents for the diff so local listeners see a consistent transition."
		   });
		addAnnotation
		  (remoteServiceRegistryEClass,
		   source,
		   new String[] {
			   "documentation", "The central Broker. Holds the API catalog (ServiceInterface containments) and the global implementation index (non-containment references back to ServiceImplementations that live under their providers). Provider/consumer wire traffic does NOT flow through here \u2014 only directory traffic."
		   });
		addAnnotation
		  (getRemoteServiceRegistry__PublishImplementation__ServiceProvider_ServiceImplementation(),
		   source,
		   new String[] {
			   "documentation", "Adds an implementation to the global index. Validates that all referenced ServiceInterfaces exist in the catalog. Authorization flows through the PublishHook chain. If any of the referenced ServiceInterfaces has status = DEPRECATED, the call succeeds but the returned Diagnostic carries severity = WARNING with the deprecationReason (so the provider knows it is publishing against a deprecated interface). Returns OK (severity) on plain success."
		   });
		addAnnotation
		  ((getRemoteServiceRegistry__PublishImplementation__ServiceProvider_ServiceImplementation()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "The owning provider. Used as PDP subject."
		   });
		addAnnotation
		  ((getRemoteServiceRegistry__PublishImplementation__ServiceProvider_ServiceImplementation()).getEParameters().get(1),
		   source,
		   new String[] {
			   "documentation", "The implementation to publish. MUST be contained in \'provider.implementations\'."
		   });
		addAnnotation
		  (getRemoteServiceRegistry__WithdrawImplementation__ServiceProvider_ServiceImplementation(),
		   source,
		   new String[] {
			   "documentation", "Symmetric to publishImplementation. The provider parameter is required so that PDP authorization, audit logging, and ownership checks (implementation must belong to provider) can run unambiguously, even though the implementation\'s container is reachable via eContainer()."
		   });
		addAnnotation
		  ((getRemoteServiceRegistry__WithdrawImplementation__ServiceProvider_ServiceImplementation()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "The provider that owns the implementation. Authority and audit subject."
		   });
		addAnnotation
		  ((getRemoteServiceRegistry__WithdrawImplementation__ServiceProvider_ServiceImplementation()).getEParameters().get(1),
		   source,
		   new String[] {
			   "documentation", "The implementation to withdraw. MUST be contained in \'provider.implementations\' (OCL invariant)."
		   });
		addAnnotation
		  (getRemoteServiceRegistry__AddCatalogEntry__ServiceInterface_String(),
		   source,
		   new String[] {
			   "documentation", "Adds a new ServiceInterface to the catalog. Authorization flows through the PDP \u2014 typically only the Governance officer is permitted. On success, triggers the Code Publisher to emit JAR / npm / wheel artifacts (REQUIREMENTS FR-CodeDist-Publisher)."
		   });
		addAnnotation
		  ((getRemoteServiceRegistry__AddCatalogEntry__ServiceInterface_String()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "The interface to add."
		   });
		addAnnotation
		  ((getRemoteServiceRegistry__AddCatalogEntry__ServiceInterface_String()).getEParameters().get(1),
		   source,
		   new String[] {
			   "documentation", "Identity that requested the change. Used as PDP subject."
		   });
		addAnnotation
		  (getRemoteServiceRegistry__DeprecateCatalogEntry__ServiceInterface_String(),
		   source,
		   new String[] {
			   "documentation", "Soft-deprecation. Sets status = DEPRECATED on the ServiceInterface; optionally records deprecationReason and replacedBy. Existing ServiceImplementations stay live, lookups continue to resolve, ServiceListeners continue to fire. Subsequent publishImplementation calls against this interface succeed but return a WARNING diagnostic that consumers can inspect. The transition is one-way: once DEPRECATED, the entry cannot return to ACTIVE \u2014 a revival is a new ServiceInterface entry."
		   });
		addAnnotation
		  ((getRemoteServiceRegistry__DeprecateCatalogEntry__ServiceInterface_String()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "The interface to deprecate."
		   });
		addAnnotation
		  ((getRemoteServiceRegistry__DeprecateCatalogEntry__ServiceInterface_String()).getEParameters().get(1),
		   source,
		   new String[] {
			   "documentation", "Identity that requested the change."
		   });
		addAnnotation
		  (getRemoteServiceRegistry__RemoveCatalogEntry__ServiceInterface_String(),
		   source,
		   new String[] {
			   "documentation", "Strict-Reject removal. Refuses with Diagnostic(severity=ERROR, code=CATALOG_HAS_LIVE_IMPLS) as long as ANY ServiceImplementation in the registry references the interface. The governance officer must first ensure all providers have withdrawn their implementations (typically: deprecate the interface, wait for the migration window, then remove). Returns OK only when the catalog entry is gone."
		   });
		addAnnotation
		  ((getRemoteServiceRegistry__RemoveCatalogEntry__ServiceInterface_String()).getEParameters().get(0),
		   source,
		   new String[] {
			   "documentation", "The interface to remove."
		   });
		addAnnotation
		  ((getRemoteServiceRegistry__RemoveCatalogEntry__ServiceInterface_String()).getEParameters().get(1),
		   source,
		   new String[] {
			   "documentation", "Identity that requested the change."
		   });
		addAnnotation
		  (getRemoteServiceRegistry_Endpoint(),
		   source,
		   new String[] {
			   "documentation", "Address clients connect to (e.g. cluster VIP). May be null on the server side instance."
		   });
		addAnnotation
		  (getRemoteServiceRegistry_Catalog(),
		   source,
		   new String[] {
			   "documentation", "The curated API catalog. Mutations go through addCatalogEntry / deprecateCatalogEntry / removeCatalogEntry, all of which flow through the PDP."
		   });
		addAnnotation
		  (getRemoteServiceRegistry_Implementations(),
		   source,
		   new String[] {
			   "documentation", "Index of currently published implementations. Non-containment: each implementation is owned (containment) by its ServiceProvider."
		   });
		addAnnotation
		  (getRemoteServiceRegistry_Providers(),
		   source,
		   new String[] {
			   "documentation", "Providers known to the broker. Non-containment: providers also live under their LocalServiceRegistry."
		   });
		addAnnotation
		  (capabilityEClass,
		   source,
		   new String[] {
			   "documentation", "Something a ServiceImplementation or ServiceFlavor offers, modelled like an OSGi Provide-Capability: a namespace plus typed attributes. Matched against Requirement entries of a ConsumerCapability at lookup time (docs/WIRE_CHANNELS.md \u00a76): a Requirement is satisfied when a Capability with the same namespace exists whose attributes match the Requirement\'s LDAP filter. The effective capability set of an implementation is its own capabilities plus those of its flavors. Namespace conventions (proposal, extensible): \'services.transport\' with attributes kind (REST|MQTT) and version; \'services.contentType\' with type; \'services.encoding\' with format (XMI|JSON). Providers may add their own namespaces (\'acme.region\')."
		   });
		addAnnotation
		  (getCapability_Namespace(),
		   source,
		   new String[] {
			   "documentation", "Capability namespace, dotted lower-case (\'services.transport\'). Matching is exact and case-sensitive."
		   });
		addAnnotation
		  (getCapability_Attributes(),
		   source,
		   new String[] {
			   "documentation", "Typed attributes of the capability (the same Property hierarchy the registry already evaluates LDAP filters against). Property.name is the attribute key; keys are unique within one capability. An empty list means \'present, no further detail\' and satisfies any Requirement in the namespace that carries no filter."
		   });
		addAnnotation
		  (requirementEClass,
		   source,
		   new String[] {
			   "documentation", "Something a consumer needs from a candidate implementation, modelled like an OSGi Require-Capability. Satisfied when the candidate\'s effective capability set contains a Capability in the same namespace whose attributes match filter (null filter = namespace presence is enough). All requirements of a ConsumerCapability must be satisfied for a ServiceReference to be returned by getServiceReferences; getAllServiceReferences ignores requirements like it ignores supportedFlavors."
		   });
		addAnnotation
		  (getRequirement_Namespace(),
		   source,
		   new String[] {
			   "documentation", "Namespace to look for, matched exactly against Capability.namespace."
		   });
		addAnnotation
		  (getRequirement_Filter(),
		   source,
		   new String[] {
			   "documentation", "OSGi/LDAP filter evaluated against the attributes of a Capability in the namespace, e.g. \'(&(kind=MQTT)(version>=5))\' or \'(type=application/*)\'. Null = any capability in the namespace satisfies the requirement."
		   });
		addAnnotation
		  (getRequirement_Optional(),
		   source,
		   new String[] {
			   "documentation", "OSGi resolution:=optional. False (default) = hard requirement, unmatched candidates are dropped. True = preference: candidates that satisfy it rank before candidates that do not, none is dropped."
		   });
		addAnnotation
		  (consumerCapabilityEClass,
		   source,
		   new String[] {
			   "documentation", "Bag of capabilities a consumer attaches to a lookup. NOT persistent \u2014 created per request and passed through getServiceReferences / getAllServiceReferences. The registry uses supportedFlavors and requirements to filter implementations the consumer cannot actually invoke; supportedFlavors is the coarse transport switch, requirements the general mechanism (a supportedFlavors entry REST is equivalent to a requirement \'services.transport\' with filter \'(kind=REST)\')."
		   });
		addAnnotation
		  (getConsumerCapability_ConsumerId(),
		   source,
		   new String[] {
			   "documentation", "Optional consumer identity (auditing, policy). Null = anonymous."
		   });
		addAnnotation
		  (getConsumerCapability_SupportedFlavors(),
		   source,
		   new String[] {
			   "documentation", "Flavors the consumer can invoke. At least one \u2014 a consumer without any flavor client plugin cannot consume anything."
		   });
		addAnnotation
		  (getConsumerCapability_Properties(),
		   source,
		   new String[] {
			   "documentation", "Additional capability hints (accepted content types, encoding preferences, \u2026). Open-ended bag."
		   });
		addAnnotation
		  (getConsumerCapability_Requirements(),
		   source,
		   new String[] {
			   "documentation", "Requirements every returned implementation must satisfy (all of them, AND). Empty = no constraint beyond supportedFlavors and the LDAP filter of the lookup. Several requirements in the same namespace are allowed and all apply."
		   });
		addAnnotation
		  (publishHookEClass,
		   source,
		   new String[] {
			   "documentation", "Callback for provider-side intervention. Consulted by the framework before a publishImplementation or withdrawImplementation succeeds. Hook can veto by returning a Diagnostic with severity ERROR or CANCEL."
		   });
		addAnnotation
		  (getPublishHook__OnPublish__ServiceProvider_ServiceImplementation(),
		   source,
		   new String[] {
			   "documentation", "Called before the broker accepts a new ServiceImplementation for publication. Return OK to proceed. Return ERROR/CANCEL to abort; the broker propagates the returned Diagnostic to the caller of publishImplementation."
		   });
		addAnnotation
		  (getPublishHook__OnWithdraw__ServiceProvider_ServiceImplementation(),
		   source,
		   new String[] {
			   "documentation", "Called before the broker withdraws an existing ServiceImplementation. Same semantics as onPublish."
		   });
		addAnnotation
		  (discoveryHookEClass,
		   source,
		   new String[] {
			   "documentation", "Callback for consumer-side intervention. Consulted by the framework when a consumer looks up services or subscribes to events. Hook can veto, log, or shape the result set."
		   });
		addAnnotation
		  (getDiscoveryHook__OnLookup__String_String_ConsumerCapability(),
		   source,
		   new String[] {
			   "documentation", "Called before the registry runs a lookup. Return OK to proceed; ERROR/CANCEL to deny the lookup entirely (caller receives the diagnostic instead of references)."
		   });
		addAnnotation
		  (getDiscoveryHook__FilterReferences__ConsumerCapability_EList(),
		   source,
		   new String[] {
			   "documentation", "Called after the registry has assembled a candidate result list but before returning it to the consumer. Returns the (potentially) pruned list. Returning an empty list = no matches visible to this consumer."
		   });
		addAnnotation
		  (getDiscoveryHook__OnSubscribe__ServiceListener(),
		   source,
		   new String[] {
			   "documentation", "Called before addServiceListener installs a listener. Can deny subscription based on listener.filter, consumer identity, or context."
		   });
		addAnnotation
		  (distributionHookEClass,
		   source,
		   new String[] {
			   "documentation", "Callback for traffic between LocalServiceRegistry and RemoteServiceRegistry. Lets an integrator intervene at the federation boundary \u2014 e.g. mask sensitive properties before they cross into the broker, or drop inbound events that target unauthorized tenants."
		   });
		addAnnotation
		  (getDistributionHook__OnOutbound__ServiceEvent(),
		   source,
		   new String[] {
			   "documentation", "Called before the local registry forwards an event (REGISTERED / MODIFIED / UNREGISTERING) to the broker. Return OK to proceed; ERROR/CANCEL to suppress the outbound event."
		   });
		addAnnotation
		  (getDistributionHook__OnInbound__ServiceEvent(),
		   source,
		   new String[] {
			   "documentation", "Called when the local registry receives an event from the broker (over the SSE stream or initial snapshot). Return OK to deliver to local listeners; ERROR/CANCEL to drop the event silently for this local."
		   });
		addAnnotation
		  (apiTypeEEnum,
		   source,
		   new String[] {
			   "documentation", "Which OSGi API annotation a generated Java interface carries. PROVIDER = @ProviderType, the default for a service contract that providers implement; CONSUMER = @ConsumerType for a callback contract that consumers implement; NONE = no annotation."
		   });
		addAnnotation
		  (languageBindingEClass,
		   source,
		   new String[] {
			   "documentation", "How the contracts of a catalog are rendered in one programming language. A binding is build-time configuration, NOT part of a contract: it REFERENCES the ServiceInterfaces it renders instead of being contained in them, it lives in its own document in the generating project, and it never travels on the wire. That keeps the catalog language-neutral and keeps every binding out of the sd1 fingerprint \u2014 two providers of the same contract in different languages still see the same contract. The binding classes live in this metamodel so a toolchain in any language needs nothing but services.ecore."
		   });
		addAnnotation
		  (getLanguageBinding_ServiceInterfaces(),
		   source,
		   new String[] {
			   "documentation", "The contracts this binding renders. Non-containment: the ServiceInterfaces are owned by the catalog, the binding only points at them \u2014 typically as a cross-document href into the published contract document."
		   });
		addAnnotation
		  (getLanguageBinding_TargetPackage(),
		   source,
		   new String[] {
			   "documentation", "Where the generated code lives, in the naming of the target language: a package for Java (\'org.acme.payment\'), a module path for TypeScript (\'@acme/payment\'), a module for Python (\'acme.payment\'). The output DIRECTORY is not part of this \u2014 that is the build\'s business (bnd\'s \'output\' attribute); the generator derives the path inside it from this name."
		   });
		addAnnotation
		  (getLanguageBinding_FileHeader(),
		   source,
		   new String[] {
			   "documentation", "Header text placed at the top of every generated file, one entry per line and WITHOUT comment markers \u2014 the generator wraps the lines in the comment syntax of its own language, so the same header serves Java, TypeScript and Python. Empty = no header. One entry per line on purpose: a header does not end up as escaped newlines inside one attribute, and a template can prefix and indent each line the way its language wants."
		   });
		addAnnotation
		  (getLanguageBinding_TypeMappings(),
		   source,
		   new String[] {
			   "documentation", "Overrides for Parameter.type, the language-neutral type name, and the names of declared errors (ServiceException.type). A generator knows the standard set (\'string\', \'int\', \'double\', \u2026) on its own; only what it cannot know is stated here, e.g. \'money.Money\' to \'com.acme.money.Money\'. An entry is asked BEFORE the standard set, for a parameter and a return value alike, so it may also say that a standard name is something else in this binding. It decides how a slot is written in the generated code and nothing about how its value travels."
		   });
		addAnnotation
		  (getLanguageBinding_PackageMappings(),
		   source,
		   new String[] {
			   "documentation", "Where the generated types of a referenced metamodel live in this language. Resolves Parameter.eType: the contract names an EClass by nsURI, and only the target language\'s own code generator knows the package it ended up in \u2014 for Java that is the genmodel\'s basePackage, which the .ecore does not carry."
		   });
		addAnnotation
		  (typeMappingEClass,
		   source,
		   new String[] {
			   "documentation", "One language-neutral type name and what it is called in the target language \u2014 a Parameter.type, or the symbolic ServiceException.type. Positional under its binding, so it does NOT mix in NamedElement. Without a mapping a generator falls back to the last segment of the symbolic name, in the binding\'s targetPackage, and generates nothing: a contract names types symbolically, and only the binding knows what they are called in a language."
		   });
		addAnnotation
		  (getTypeMapping_NeutralType(),
		   source,
		   new String[] {
			   "documentation", "The value of Parameter.type this entry matches."
		   });
		addAnnotation
		  (getTypeMapping_Target(),
		   source,
		   new String[] {
			   "documentation", "The type name emitted for it, qualified as the target language needs it. Java: the fully qualified class name (\'java.time.Instant\'); the generator imports it and writes the simple name. TypeScript: the type name, with the module in front where it has to be imported (\'@acme/money#Money\'); a name without a module (\'Date\') is written as it stands."
		   });
		addAnnotation
		  (getTypeMapping_Generated(),
		   source,
		   new String[] {
			   "documentation", "Whether the target type is written by the generator or already exists. False (the default) means the type is there \u2014 a hand-written class, or one another generator owns, such as the EMF class behind an eType; the generated code only refers to it. True means the contract owns it and the generator writes it, which is how a declared ServiceException becomes a class in the target language: name, version, doc and typed payload all come from the contract, so no hand-written copy can drift from it."
		   });
		addAnnotation
		  (packageMappingEClass,
		   source,
		   new String[] {
			   "documentation", "One metamodel and the package/module its generated types live in, in the target language. Positional under its binding."
		   });
		addAnnotation
		  (getPackageMapping_NsURI(),
		   source,
		   new String[] {
			   "documentation", "Namespace URI of the EPackage, as Parameter.eType names it."
		   });
		addAnnotation
		  (getPackageMapping_Target(),
		   source,
		   new String[] {
			   "documentation", "Package or module prefix for that metamodel\'s types; the classifier name is appended."
		   });
		addAnnotation
		  (javaBindingEClass,
		   source,
		   new String[] {
			   "documentation", "Java rendering: targetPackage is the Java package, and the generated interface is named after the ServiceInterface."
		   });
		addAnnotation
		  (getJavaBinding_ApiType(),
		   source,
		   new String[] {
			   "documentation", "Which OSGi API annotation the generated interface carries."
		   });
		addAnnotation
		  (typeScriptBindingEClass,
		   source,
		   new String[] {
			   "documentation", "TypeScript rendering: targetPackage is the npm name of the generated package. It has no attributes of its own and needs none \u2014 targetPackage, fileHeader, typeMappings and packageMappings from LanguageBinding are all the TypeScript generator reads. The class exists so that a binding document says which language it is for."
		   });
		addAnnotation
		  (pythonBindingEClass,
		   source,
		   new String[] {
			   "documentation", "Python rendering: targetPackage is the module. There is no Python generator yet; like TypeScriptBinding it says which language a binding document is for, and gains attributes only if that generator turns out to need some."
		   });
		addAnnotation
		  (argumentEClass,
		   source,
		   new String[] {
			   "documentation", "One value of a call, and the parameter it fills. By reference and not by name: a name would be a convention the two ends could read differently, which is exactly what the parameter bindings stopped doing for the REST wire. The contract has to be resolvable for this to be readable - the message says which one through its envelope."
		   });
		addAnnotation
		  (getArgument_Parameter(),
		   source,
		   new String[] {
			   "documentation", "The parameter this value is for."
		   });
		addAnnotation
		  (getArgument_Value(),
		   source,
		   new String[] {
			   "documentation", "The value itself, in the Property that fits its type. Absent means the argument was not given - which is only allowed where the parameter is optional."
		   });
		addAnnotation
		  (serviceInvocationEClass,
		   source,
		   new String[] {
			   "documentation", "A call, as a message. What the REST flavor spreads over path, query, header and body has to have one form where a transport carries nothing but messages - MQTT, AMQP - and this is it. It says which operation and the values, and nothing about how it travels: correlation and reply address belong to the envelope, not here."
		   });
		addAnnotation
		  (getServiceInvocation_Operation(),
		   source,
		   new String[] {
			   "documentation", "The operation being called. A reference rather than a name and a signature: a contract cannot have two operations of one name, so nothing else is needed to tell them apart."
		   });
		addAnnotation
		  (getServiceInvocation_Arguments(),
		   source,
		   new String[] {
			   "documentation", "The values, one per parameter that is given. Order does not matter - each one names the parameter it fills."
		   });
		addAnnotation
		  (serviceInvocationResultEClass,
		   source,
		   new String[] {
			   "documentation", "What a call answered. Either a value or a failure, and an operation that returns nothing answers with neither. The failure is a Diagnostic because that is how this registry reports failures everywhere - a transport turns it into a status where it has one."
		   });
		addAnnotation
		  (getServiceInvocationResult_Value(),
		   source,
		   new String[] {
			   "documentation", "The result, in the Property that fits the operation\'s return type. Absent for an operation that returns nothing, and for a failure."
		   });
		addAnnotation
		  (getServiceInvocationResult_Diagnostic(),
		   source,
		   new String[] {
			   "documentation", "Why the call did not produce a value. Absent on success. Its code is what a declared error of the contract is recognised by."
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
			   "settingDelegates", "http://www.eclipse.org/fennec/m2x/ocl/1.0",
			   "validationDelegates", "http://www.eclipse.org/fennec/m2x/ocl/1.0"
		   });
		addAnnotation
		  (versionedElementEClass,
		   source,
		   new String[] {
			   "constraints", "validSemver"
		   });
		addAnnotation
		  (valueListPropertyEClass,
		   source,
		   new String[] {
			   "constraints", "typeOrEType nullsWithinValues"
		   });
		addAnnotation
		  (serviceOperationEClass,
		   source,
		   new String[] {
			   "constraints", "onlyAReturnValueIsPromised onlyAReturnValueIsBroadcast broadcastTakesNoArguments"
		   });
		addAnnotation
		  (parameterEClass,
		   source,
		   new String[] {
			   "constraints", "typeOrEType boundsOrdered requiredSlotHasLowerBound streamIsUnbounded overflowOnlyOnBroadcast"
		   });
		addAnnotation
		  (numericRangeConstraintEClass,
		   source,
		   new String[] {
			   "constraints", "atLeastOneBound rangeOrdered"
		   });
		addAnnotation
		  (stringPatternConstraintEClass,
		   source,
		   new String[] {
			   "constraints", "lengthBoundsNonNegative lengthBoundsOrdered"
		   });
		addAnnotation
		  (collectionSizeConstraintEClass,
		   source,
		   new String[] {
			   "constraints", "sizeBoundsNonNegative sizeBoundsOrdered"
		   });
		addAnnotation
		  (serviceInterfaceEClass,
		   source,
		   new String[] {
			   "constraints", "replacedByIsDeprecated modelsUnique"
		   });
		addAnnotation
		  (serviceImplementationEClass,
		   source,
		   new String[] {
			   "constraints", "atLeastOneInterface operationFlavorsCoverInterfaces replacesIsNotSelf cutoverGraceNonNegative authenticatedContractsHaveAScheme scopesNeedAPerCallScheme"
		   });
		addAnnotation
		  (restOperationFlavorEClass,
		   source,
		   new String[] {
			   "constraints", "bindingsReferenceOperationParameters oneBindingPerParameter pathBindingsNeedPath exceptionBindingsReferenceOperationExceptions oneBindingPerException"
		   });
		addAnnotation
		  (securityRequirementEClass,
		   source,
		   new String[] {
			   "constraints", "scopesImplyAuthenticated"
		   });
		addAnnotation
		  (serviceRegistrationEClass,
		   source,
		   new String[] {
			   "constraints", "unregisteredNotInRegistry"
		   });
		addAnnotation
		  (componentConfigurationEClass,
		   source,
		   new String[] {
			   "constraints", "failureOnlyWhenFailed"
		   });
		addAnnotation
		  (remoteServiceRegistryEClass,
		   source,
		   new String[] {
			   "constraints", "publishedImplsHaveFlavor publishedImplsReferenceCatalog publishedImplsOwnedByListedProvider"
		   });
		addAnnotation
		  (capabilityEClass,
		   source,
		   new String[] {
			   "constraints", "attributeNamesUnique"
		   });
		addAnnotation
		  (languageBindingEClass,
		   source,
		   new String[] {
			   "constraints", "uniqueTypeMappings uniquePackageMappings"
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
		  (versionedElementEClass,
		   source,
		   new String[] {
			   "validSemver", "version = null or version.matches(\'^\\\\d+\\\\.\\\\d+\\\\.\\\\d+(-[0-9A-Za-z.-]+)?$\')"
		   });
		addAnnotation
		  (valueListPropertyEClass,
		   source,
		   new String[] {
			   "typeOrEType", "type <> null or eType <> null",
			   "nullsWithinValues", "nullAt->forAll(i | i >= 0 and i < value->size())"
		   });
		addAnnotation
		  (serviceOperationEClass,
		   source,
		   new String[] {
			   "onlyAReturnValueIsPromised", "parameters->forAll(p | p.delivery <> Delivery::PROMISE)",
			   "onlyAReturnValueIsBroadcast", "parameters->forAll(p | p.delivery <> Delivery::BROADCAST)",
			   "broadcastTakesNoArguments", "returnValue = null or returnValue.delivery <> Delivery::BROADCAST or parameters->isEmpty()"
		   });
		addAnnotation
		  (parameterEClass,
		   source,
		   new String[] {
			   "typeOrEType", "type <> null or eType <> null",
			   "boundsOrdered", "upperBound = -1 or upperBound >= lowerBound",
			   "requiredSlotHasLowerBound", "optional or lowerBound >= 1",
			   "streamIsUnbounded", "(delivery <> Delivery::STREAM and delivery <> Delivery::BROADCAST) or upperBound = -1",
			   "overflowOnlyOnBroadcast", "delivery = Delivery::BROADCAST or overflow = OverflowPolicy::FAIL"
		   });
		addAnnotation
		  (numericRangeConstraintEClass,
		   source,
		   new String[] {
			   "atLeastOneBound", "min <> null or max <> null",
			   "rangeOrdered", "min = null or max = null or min <= max"
		   });
		addAnnotation
		  (stringPatternConstraintEClass,
		   source,
		   new String[] {
			   "lengthBoundsNonNegative", "(minLength = null or minLength >= 0) and (maxLength = null or maxLength >= 0)",
			   "lengthBoundsOrdered", "minLength = null or maxLength = null or minLength <= maxLength"
		   });
		addAnnotation
		  (collectionSizeConstraintEClass,
		   source,
		   new String[] {
			   "sizeBoundsNonNegative", "(minSize = null or minSize >= 0) and (maxSize = null or maxSize >= 0)",
			   "sizeBoundsOrdered", "minSize = null or maxSize = null or minSize <= maxSize"
		   });
		addAnnotation
		  (serviceInterfaceEClass,
		   source,
		   new String[] {
			   "immutableAfterPublish", "-- ServiceInterface is conceptually immutable once added to the catalog (semver: changes mean a new entry, old one optionally deprecated). Enforced at addCatalogEntry / mutation operations, not as a static invariant \u2014 placeholder.",
			   "replacedByIsDeprecated", "replacedBy = null or status.toString() = \'DEPRECATED\'",
			   "modelsUnique", "models->isUnique(m | m.nsURI)"
		   });
		addAnnotation
		  (serviceImplementationEClass,
		   source,
		   new String[] {
			   "atLeastOneInterface", "serviceInterfaces->notEmpty()",
			   "operationFlavorsCoverInterfaces", "flavors->forAll(f | f.operationFlavors->forAll(of | serviceInterfaces->exists(si | si.operations->includes(of.operation))))",
			   "replacesIsNotSelf", "replaces = null or replaces <> self",
			   "authenticatedContractsHaveAScheme", "flavors->forAll(f | f.securitySchemes->notEmpty() or serviceInterfaces->forAll(si | si.operations->forAll(op | (op.security <> null and not op.security.authenticated) or (op.security = null and (si.security = null or not si.security.authenticated)))))",
			   "scopesNeedAPerCallScheme", "flavors->forAll(f | f.securitySchemes->exists(s | s.kind.toString() <> \'CONNECTION\' and s.kind.toString() <> \'API_KEY\') or serviceInterfaces->forAll(si | si.operations->forAll(op | (op.security <> null and op.security.scopes->isEmpty()) or (op.security = null and (si.security = null or si.security.scopes->isEmpty())))))",
			   "cutoverGraceNonNegative", "cutoverGraceMillis >= 0"
		   });
		addAnnotation
		  (restOperationFlavorEClass,
		   source,
		   new String[] {
			   "bindingsReferenceOperationParameters", "parameterBindings->forAll(b | operation.parameters->includes(b.parameter))",
			   "oneBindingPerParameter", "parameterBindings->isUnique(b | b.parameter)",
			   "pathBindingsNeedPath", "parameterBindings->forAll(b | b.binding.toString() <> \'PATH\' or path <> null)",
			   "exceptionBindingsReferenceOperationExceptions", "exceptionBindings->forAll(b | operation.exceptions->includes(b.exception))",
			   "oneBindingPerException", "exceptionBindings->isUnique(b | b.exception)"
		   });
		addAnnotation
		  (securityRequirementEClass,
		   source,
		   new String[] {
			   "scopesImplyAuthenticated", "scopes->isEmpty() or authenticated"
		   });
		addAnnotation
		  (serviceRegistrationEClass,
		   source,
		   new String[] {
			   "unregisteredNotInRegistry", "not unregistered or LocalServiceRegistry.allInstances()->forAll(r | not r.registrations->includes(self))"
		   });
		addAnnotation
		  (getServiceRegistration_ConsumerCount(),
		   source,
		   new String[] {
			   "derivation", "self.usingSessions->size()"
		   });
		addAnnotation
		  (componentConfigurationEClass,
		   source,
		   new String[] {
			   "failureOnlyWhenFailed", "(state.toString() = \'FAILED_ACTIVATION\') = (failure <> null)"
		   });
		addAnnotation
		  (remoteServiceRegistryEClass,
		   source,
		   new String[] {
			   "publishedImplsHaveFlavor", "implementations->forAll(i | i.flavors->notEmpty())",
			   "publishedImplsReferenceCatalog", "implementations->forAll(i | i.serviceInterfaces->forAll(si | catalog->includes(si)))",
			   "publishedImplsOwnedByListedProvider", "implementations->forAll(i | providers->exists(p | p.implementations->includes(i)))"
		   });
		addAnnotation
		  (capabilityEClass,
		   source,
		   new String[] {
			   "attributeNamesUnique", "attributes->isUnique(a | a.name)"
		   });
		addAnnotation
		  (languageBindingEClass,
		   source,
		   new String[] {
			   "uniqueTypeMappings", "typeMappings->isUnique(neutralType)",
			   "uniquePackageMappings", "packageMappings->isUnique(nsURI)"
		   });
	}

} //ServicesPackageImpl
