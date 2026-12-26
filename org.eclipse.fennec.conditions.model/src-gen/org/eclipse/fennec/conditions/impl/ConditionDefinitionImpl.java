/*
 */
package org.eclipse.fennec.conditions.impl;

import java.util.Collection;

import org.eclipse.emf.common.notify.Notification;
import org.eclipse.emf.common.notify.NotificationChain;

import org.eclipse.emf.common.util.EList;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.InternalEObject;

import org.eclipse.emf.ecore.impl.ENotificationImpl;
import org.eclipse.emf.ecore.impl.MinimalEObjectImpl;

import org.eclipse.emf.ecore.util.EObjectContainmentEList;
import org.eclipse.emf.ecore.util.InternalEList;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionExpression;
import org.eclipse.fennec.conditions.ConditionProperty;
import org.eclipse.fennec.conditions.ConditionsPackage;
import org.eclipse.fennec.conditions.ExpectedCondition;
import org.eclipse.fennec.conditions.ExpectedReport;
import org.eclipse.fennec.conditions.ServiceMatch;

/**
 * <!-- begin-user-doc -->
 * An implementation of the model object '<em><b>Condition Definition</b></em>'.
 * <!-- end-user-doc -->
 * <p>
 * The following features are implemented:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionDefinitionImpl#getId <em>Id</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionDefinitionImpl#getDescription <em>Description</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionDefinitionImpl#getProperties <em>Properties</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionDefinitionImpl#getMatchAll <em>Match All</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionDefinitionImpl#getMatchNone <em>Match None</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionDefinitionImpl#getExpressions <em>Expressions</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionDefinitionImpl#getHoldSeconds <em>Hold Seconds</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionDefinitionImpl#getReports <em>Reports</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionDefinitionImpl#getConditions <em>Conditions</em>}</li>
 * </ul>
 *
 * @generated
 */
public class ConditionDefinitionImpl extends MinimalEObjectImpl.Container implements ConditionDefinition {
	/**
	 * The default value of the '{@link #getId() <em>Id</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getId()
	 * @generated
	 * @ordered
	 */
	protected static final String ID_EDEFAULT = null;

	/**
	 * The cached value of the '{@link #getId() <em>Id</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getId()
	 * @generated
	 * @ordered
	 */
	protected String id = ID_EDEFAULT;

	/**
	 * The default value of the '{@link #getDescription() <em>Description</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getDescription()
	 * @generated
	 * @ordered
	 */
	protected static final String DESCRIPTION_EDEFAULT = null;

	/**
	 * The cached value of the '{@link #getDescription() <em>Description</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getDescription()
	 * @generated
	 * @ordered
	 */
	protected String description = DESCRIPTION_EDEFAULT;

	/**
	 * The cached value of the '{@link #getProperties() <em>Properties</em>}' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getProperties()
	 * @generated
	 * @ordered
	 */
	protected EList<ConditionProperty> properties;

	/**
	 * The cached value of the '{@link #getMatchAll() <em>Match All</em>}' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getMatchAll()
	 * @generated
	 * @ordered
	 */
	protected EList<ServiceMatch> matchAll;

	/**
	 * The cached value of the '{@link #getMatchNone() <em>Match None</em>}' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getMatchNone()
	 * @generated
	 * @ordered
	 */
	protected EList<ServiceMatch> matchNone;

	/**
	 * The cached value of the '{@link #getExpressions() <em>Expressions</em>}' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getExpressions()
	 * @generated
	 * @ordered
	 */
	protected EList<ConditionExpression> expressions;

	/**
	 * The default value of the '{@link #getHoldSeconds() <em>Hold Seconds</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getHoldSeconds()
	 * @generated
	 * @ordered
	 */
	protected static final int HOLD_SECONDS_EDEFAULT = 0;

	/**
	 * The cached value of the '{@link #getHoldSeconds() <em>Hold Seconds</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getHoldSeconds()
	 * @generated
	 * @ordered
	 */
	protected int holdSeconds = HOLD_SECONDS_EDEFAULT;

	/**
	 * The cached value of the '{@link #getReports() <em>Reports</em>}' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getReports()
	 * @generated
	 * @ordered
	 */
	protected EList<ExpectedReport> reports;

	/**
	 * The cached value of the '{@link #getConditions() <em>Conditions</em>}' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getConditions()
	 * @generated
	 * @ordered
	 */
	protected EList<ExpectedCondition> conditions;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected ConditionDefinitionImpl() {
		super();
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	protected EClass eStaticClass() {
		return ConditionsPackage.Literals.CONDITION_DEFINITION;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public String getId() {
		return id;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setId(String newId) {
		String oldId = id;
		id = newId;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_DEFINITION__ID, oldId, id));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public String getDescription() {
		return description;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setDescription(String newDescription) {
		String oldDescription = description;
		description = newDescription;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_DEFINITION__DESCRIPTION, oldDescription, description));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EList<ConditionProperty> getProperties() {
		if (properties == null) {
			properties = new EObjectContainmentEList<ConditionProperty>(ConditionProperty.class, this, ConditionsPackage.CONDITION_DEFINITION__PROPERTIES);
		}
		return properties;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EList<ServiceMatch> getMatchAll() {
		if (matchAll == null) {
			matchAll = new EObjectContainmentEList<ServiceMatch>(ServiceMatch.class, this, ConditionsPackage.CONDITION_DEFINITION__MATCH_ALL);
		}
		return matchAll;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EList<ServiceMatch> getMatchNone() {
		if (matchNone == null) {
			matchNone = new EObjectContainmentEList<ServiceMatch>(ServiceMatch.class, this, ConditionsPackage.CONDITION_DEFINITION__MATCH_NONE);
		}
		return matchNone;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EList<ConditionExpression> getExpressions() {
		if (expressions == null) {
			expressions = new EObjectContainmentEList<ConditionExpression>(ConditionExpression.class, this, ConditionsPackage.CONDITION_DEFINITION__EXPRESSIONS);
		}
		return expressions;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public int getHoldSeconds() {
		return holdSeconds;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setHoldSeconds(int newHoldSeconds) {
		int oldHoldSeconds = holdSeconds;
		holdSeconds = newHoldSeconds;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_DEFINITION__HOLD_SECONDS, oldHoldSeconds, holdSeconds));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EList<ExpectedReport> getReports() {
		if (reports == null) {
			reports = new EObjectContainmentEList<ExpectedReport>(ExpectedReport.class, this, ConditionsPackage.CONDITION_DEFINITION__REPORTS);
		}
		return reports;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EList<ExpectedCondition> getConditions() {
		if (conditions == null) {
			conditions = new EObjectContainmentEList<ExpectedCondition>(ExpectedCondition.class, this, ConditionsPackage.CONDITION_DEFINITION__CONDITIONS);
		}
		return conditions;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public NotificationChain eInverseRemove(InternalEObject otherEnd, int featureID, NotificationChain msgs) {
		switch (featureID) {
			case ConditionsPackage.CONDITION_DEFINITION__PROPERTIES:
				return ((InternalEList<?>)getProperties()).basicRemove(otherEnd, msgs);
			case ConditionsPackage.CONDITION_DEFINITION__MATCH_ALL:
				return ((InternalEList<?>)getMatchAll()).basicRemove(otherEnd, msgs);
			case ConditionsPackage.CONDITION_DEFINITION__MATCH_NONE:
				return ((InternalEList<?>)getMatchNone()).basicRemove(otherEnd, msgs);
			case ConditionsPackage.CONDITION_DEFINITION__EXPRESSIONS:
				return ((InternalEList<?>)getExpressions()).basicRemove(otherEnd, msgs);
			case ConditionsPackage.CONDITION_DEFINITION__REPORTS:
				return ((InternalEList<?>)getReports()).basicRemove(otherEnd, msgs);
			case ConditionsPackage.CONDITION_DEFINITION__CONDITIONS:
				return ((InternalEList<?>)getConditions()).basicRemove(otherEnd, msgs);
		}
		return super.eInverseRemove(otherEnd, featureID, msgs);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public Object eGet(int featureID, boolean resolve, boolean coreType) {
		switch (featureID) {
			case ConditionsPackage.CONDITION_DEFINITION__ID:
				return getId();
			case ConditionsPackage.CONDITION_DEFINITION__DESCRIPTION:
				return getDescription();
			case ConditionsPackage.CONDITION_DEFINITION__PROPERTIES:
				return getProperties();
			case ConditionsPackage.CONDITION_DEFINITION__MATCH_ALL:
				return getMatchAll();
			case ConditionsPackage.CONDITION_DEFINITION__MATCH_NONE:
				return getMatchNone();
			case ConditionsPackage.CONDITION_DEFINITION__EXPRESSIONS:
				return getExpressions();
			case ConditionsPackage.CONDITION_DEFINITION__HOLD_SECONDS:
				return getHoldSeconds();
			case ConditionsPackage.CONDITION_DEFINITION__REPORTS:
				return getReports();
			case ConditionsPackage.CONDITION_DEFINITION__CONDITIONS:
				return getConditions();
		}
		return super.eGet(featureID, resolve, coreType);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@SuppressWarnings("unchecked")
	@Override
	public void eSet(int featureID, Object newValue) {
		switch (featureID) {
			case ConditionsPackage.CONDITION_DEFINITION__ID:
				setId((String)newValue);
				return;
			case ConditionsPackage.CONDITION_DEFINITION__DESCRIPTION:
				setDescription((String)newValue);
				return;
			case ConditionsPackage.CONDITION_DEFINITION__PROPERTIES:
				getProperties().clear();
				getProperties().addAll((Collection<? extends ConditionProperty>)newValue);
				return;
			case ConditionsPackage.CONDITION_DEFINITION__MATCH_ALL:
				getMatchAll().clear();
				getMatchAll().addAll((Collection<? extends ServiceMatch>)newValue);
				return;
			case ConditionsPackage.CONDITION_DEFINITION__MATCH_NONE:
				getMatchNone().clear();
				getMatchNone().addAll((Collection<? extends ServiceMatch>)newValue);
				return;
			case ConditionsPackage.CONDITION_DEFINITION__EXPRESSIONS:
				getExpressions().clear();
				getExpressions().addAll((Collection<? extends ConditionExpression>)newValue);
				return;
			case ConditionsPackage.CONDITION_DEFINITION__HOLD_SECONDS:
				setHoldSeconds((Integer)newValue);
				return;
			case ConditionsPackage.CONDITION_DEFINITION__REPORTS:
				getReports().clear();
				getReports().addAll((Collection<? extends ExpectedReport>)newValue);
				return;
			case ConditionsPackage.CONDITION_DEFINITION__CONDITIONS:
				getConditions().clear();
				getConditions().addAll((Collection<? extends ExpectedCondition>)newValue);
				return;
		}
		super.eSet(featureID, newValue);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void eUnset(int featureID) {
		switch (featureID) {
			case ConditionsPackage.CONDITION_DEFINITION__ID:
				setId(ID_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_DEFINITION__DESCRIPTION:
				setDescription(DESCRIPTION_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_DEFINITION__PROPERTIES:
				getProperties().clear();
				return;
			case ConditionsPackage.CONDITION_DEFINITION__MATCH_ALL:
				getMatchAll().clear();
				return;
			case ConditionsPackage.CONDITION_DEFINITION__MATCH_NONE:
				getMatchNone().clear();
				return;
			case ConditionsPackage.CONDITION_DEFINITION__EXPRESSIONS:
				getExpressions().clear();
				return;
			case ConditionsPackage.CONDITION_DEFINITION__HOLD_SECONDS:
				setHoldSeconds(HOLD_SECONDS_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_DEFINITION__REPORTS:
				getReports().clear();
				return;
			case ConditionsPackage.CONDITION_DEFINITION__CONDITIONS:
				getConditions().clear();
				return;
		}
		super.eUnset(featureID);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public boolean eIsSet(int featureID) {
		switch (featureID) {
			case ConditionsPackage.CONDITION_DEFINITION__ID:
				return ID_EDEFAULT == null ? id != null : !ID_EDEFAULT.equals(id);
			case ConditionsPackage.CONDITION_DEFINITION__DESCRIPTION:
				return DESCRIPTION_EDEFAULT == null ? description != null : !DESCRIPTION_EDEFAULT.equals(description);
			case ConditionsPackage.CONDITION_DEFINITION__PROPERTIES:
				return properties != null && !properties.isEmpty();
			case ConditionsPackage.CONDITION_DEFINITION__MATCH_ALL:
				return matchAll != null && !matchAll.isEmpty();
			case ConditionsPackage.CONDITION_DEFINITION__MATCH_NONE:
				return matchNone != null && !matchNone.isEmpty();
			case ConditionsPackage.CONDITION_DEFINITION__EXPRESSIONS:
				return expressions != null && !expressions.isEmpty();
			case ConditionsPackage.CONDITION_DEFINITION__HOLD_SECONDS:
				return holdSeconds != HOLD_SECONDS_EDEFAULT;
			case ConditionsPackage.CONDITION_DEFINITION__REPORTS:
				return reports != null && !reports.isEmpty();
			case ConditionsPackage.CONDITION_DEFINITION__CONDITIONS:
				return conditions != null && !conditions.isEmpty();
		}
		return super.eIsSet(featureID);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public String toString() {
		if (eIsProxy()) return super.toString();

		StringBuilder result = new StringBuilder(super.toString());
		result.append(" (id: ");
		result.append(id);
		result.append(", description: ");
		result.append(description);
		result.append(", holdSeconds: ");
		result.append(holdSeconds);
		result.append(')');
		return result.toString();
	}

} //ConditionDefinitionImpl
