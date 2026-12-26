/*
 */
package org.eclipse.fennec.conditions.impl;

import org.eclipse.emf.common.notify.Notification;

import org.eclipse.emf.ecore.EClass;

import org.eclipse.emf.ecore.impl.ENotificationImpl;
import org.eclipse.emf.ecore.impl.MinimalEObjectImpl;

import org.eclipse.fennec.conditions.ConditionReport;
import org.eclipse.fennec.conditions.ConditionsPackage;

/**
 * <!-- begin-user-doc -->
 * An implementation of the model object '<em><b>Condition Report</b></em>'.
 * <!-- end-user-doc -->
 * <p>
 * The following features are implemented:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionReportImpl#getName <em>Name</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionReportImpl#isFulfilled <em>Fulfilled</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionReportImpl#getReason <em>Reason</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionReportImpl#getValidSeconds <em>Valid Seconds</em>}</li>
 * </ul>
 *
 * @generated
 */
public class ConditionReportImpl extends MinimalEObjectImpl.Container implements ConditionReport {
	/**
	 * The default value of the '{@link #getName() <em>Name</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getName()
	 * @generated
	 * @ordered
	 */
	protected static final String NAME_EDEFAULT = null;

	/**
	 * The cached value of the '{@link #getName() <em>Name</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getName()
	 * @generated
	 * @ordered
	 */
	protected String name = NAME_EDEFAULT;

	/**
	 * The default value of the '{@link #isFulfilled() <em>Fulfilled</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #isFulfilled()
	 * @generated
	 * @ordered
	 */
	protected static final boolean FULFILLED_EDEFAULT = false;

	/**
	 * The cached value of the '{@link #isFulfilled() <em>Fulfilled</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #isFulfilled()
	 * @generated
	 * @ordered
	 */
	protected boolean fulfilled = FULFILLED_EDEFAULT;

	/**
	 * The default value of the '{@link #getReason() <em>Reason</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getReason()
	 * @generated
	 * @ordered
	 */
	protected static final String REASON_EDEFAULT = null;

	/**
	 * The cached value of the '{@link #getReason() <em>Reason</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getReason()
	 * @generated
	 * @ordered
	 */
	protected String reason = REASON_EDEFAULT;

	/**
	 * The default value of the '{@link #getValidSeconds() <em>Valid Seconds</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getValidSeconds()
	 * @generated
	 * @ordered
	 */
	protected static final int VALID_SECONDS_EDEFAULT = 60;

	/**
	 * The cached value of the '{@link #getValidSeconds() <em>Valid Seconds</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getValidSeconds()
	 * @generated
	 * @ordered
	 */
	protected int validSeconds = VALID_SECONDS_EDEFAULT;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected ConditionReportImpl() {
		super();
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	protected EClass eStaticClass() {
		return ConditionsPackage.Literals.CONDITION_REPORT;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public String getName() {
		return name;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setName(String newName) {
		String oldName = name;
		name = newName;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_REPORT__NAME, oldName, name));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public boolean isFulfilled() {
		return fulfilled;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setFulfilled(boolean newFulfilled) {
		boolean oldFulfilled = fulfilled;
		fulfilled = newFulfilled;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_REPORT__FULFILLED, oldFulfilled, fulfilled));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public String getReason() {
		return reason;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setReason(String newReason) {
		String oldReason = reason;
		reason = newReason;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_REPORT__REASON, oldReason, reason));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public int getValidSeconds() {
		return validSeconds;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setValidSeconds(int newValidSeconds) {
		int oldValidSeconds = validSeconds;
		validSeconds = newValidSeconds;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_REPORT__VALID_SECONDS, oldValidSeconds, validSeconds));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public Object eGet(int featureID, boolean resolve, boolean coreType) {
		switch (featureID) {
			case ConditionsPackage.CONDITION_REPORT__NAME:
				return getName();
			case ConditionsPackage.CONDITION_REPORT__FULFILLED:
				return isFulfilled();
			case ConditionsPackage.CONDITION_REPORT__REASON:
				return getReason();
			case ConditionsPackage.CONDITION_REPORT__VALID_SECONDS:
				return getValidSeconds();
		}
		return super.eGet(featureID, resolve, coreType);
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void eSet(int featureID, Object newValue) {
		switch (featureID) {
			case ConditionsPackage.CONDITION_REPORT__NAME:
				setName((String)newValue);
				return;
			case ConditionsPackage.CONDITION_REPORT__FULFILLED:
				setFulfilled((Boolean)newValue);
				return;
			case ConditionsPackage.CONDITION_REPORT__REASON:
				setReason((String)newValue);
				return;
			case ConditionsPackage.CONDITION_REPORT__VALID_SECONDS:
				setValidSeconds((Integer)newValue);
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
			case ConditionsPackage.CONDITION_REPORT__NAME:
				setName(NAME_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_REPORT__FULFILLED:
				setFulfilled(FULFILLED_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_REPORT__REASON:
				setReason(REASON_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_REPORT__VALID_SECONDS:
				setValidSeconds(VALID_SECONDS_EDEFAULT);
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
			case ConditionsPackage.CONDITION_REPORT__NAME:
				return NAME_EDEFAULT == null ? name != null : !NAME_EDEFAULT.equals(name);
			case ConditionsPackage.CONDITION_REPORT__FULFILLED:
				return fulfilled != FULFILLED_EDEFAULT;
			case ConditionsPackage.CONDITION_REPORT__REASON:
				return REASON_EDEFAULT == null ? reason != null : !REASON_EDEFAULT.equals(reason);
			case ConditionsPackage.CONDITION_REPORT__VALID_SECONDS:
				return validSeconds != VALID_SECONDS_EDEFAULT;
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
		result.append(" (name: ");
		result.append(name);
		result.append(", fulfilled: ");
		result.append(fulfilled);
		result.append(", reason: ");
		result.append(reason);
		result.append(", validSeconds: ");
		result.append(validSeconds);
		result.append(')');
		return result.toString();
	}

} //ConditionReportImpl
