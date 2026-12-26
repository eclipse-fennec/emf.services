/*
 */
package org.eclipse.fennec.conditions.impl;

import org.eclipse.emf.common.notify.Notification;

import org.eclipse.emf.ecore.EClass;

import org.eclipse.emf.ecore.impl.ENotificationImpl;
import org.eclipse.emf.ecore.impl.MinimalEObjectImpl;

import org.eclipse.fennec.conditions.ConditionsPackage;
import org.eclipse.fennec.conditions.ExpectedConditionState;

/**
 * <!-- begin-user-doc -->
 * An implementation of the model object '<em><b>Expected Condition State</b></em>'.
 * <!-- end-user-doc -->
 * <p>
 * The following features are implemented:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ExpectedConditionStateImpl#getId <em>Id</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ExpectedConditionStateImpl#isFulfilled <em>Fulfilled</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ExpectedConditionStateImpl#isRegistered <em>Registered</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ExpectedConditionStateImpl#isKnown <em>Known</em>}</li>
 * </ul>
 *
 * @generated
 */
public class ExpectedConditionStateImpl extends MinimalEObjectImpl.Container implements ExpectedConditionState {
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
	 * The default value of the '{@link #isRegistered() <em>Registered</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #isRegistered()
	 * @generated
	 * @ordered
	 */
	protected static final boolean REGISTERED_EDEFAULT = true;

	/**
	 * The cached value of the '{@link #isRegistered() <em>Registered</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #isRegistered()
	 * @generated
	 * @ordered
	 */
	protected boolean registered = REGISTERED_EDEFAULT;

	/**
	 * The default value of the '{@link #isKnown() <em>Known</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #isKnown()
	 * @generated
	 * @ordered
	 */
	protected static final boolean KNOWN_EDEFAULT = true;

	/**
	 * The cached value of the '{@link #isKnown() <em>Known</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #isKnown()
	 * @generated
	 * @ordered
	 */
	protected boolean known = KNOWN_EDEFAULT;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected ExpectedConditionStateImpl() {
		super();
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	protected EClass eStaticClass() {
		return ConditionsPackage.Literals.EXPECTED_CONDITION_STATE;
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
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.EXPECTED_CONDITION_STATE__ID, oldId, id));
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
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.EXPECTED_CONDITION_STATE__FULFILLED, oldFulfilled, fulfilled));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public boolean isRegistered() {
		return registered;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setRegistered(boolean newRegistered) {
		boolean oldRegistered = registered;
		registered = newRegistered;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.EXPECTED_CONDITION_STATE__REGISTERED, oldRegistered, registered));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public boolean isKnown() {
		return known;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setKnown(boolean newKnown) {
		boolean oldKnown = known;
		known = newKnown;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.EXPECTED_CONDITION_STATE__KNOWN, oldKnown, known));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public Object eGet(int featureID, boolean resolve, boolean coreType) {
		switch (featureID) {
			case ConditionsPackage.EXPECTED_CONDITION_STATE__ID:
				return getId();
			case ConditionsPackage.EXPECTED_CONDITION_STATE__FULFILLED:
				return isFulfilled();
			case ConditionsPackage.EXPECTED_CONDITION_STATE__REGISTERED:
				return isRegistered();
			case ConditionsPackage.EXPECTED_CONDITION_STATE__KNOWN:
				return isKnown();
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
			case ConditionsPackage.EXPECTED_CONDITION_STATE__ID:
				setId((String)newValue);
				return;
			case ConditionsPackage.EXPECTED_CONDITION_STATE__FULFILLED:
				setFulfilled((Boolean)newValue);
				return;
			case ConditionsPackage.EXPECTED_CONDITION_STATE__REGISTERED:
				setRegistered((Boolean)newValue);
				return;
			case ConditionsPackage.EXPECTED_CONDITION_STATE__KNOWN:
				setKnown((Boolean)newValue);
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
			case ConditionsPackage.EXPECTED_CONDITION_STATE__ID:
				setId(ID_EDEFAULT);
				return;
			case ConditionsPackage.EXPECTED_CONDITION_STATE__FULFILLED:
				setFulfilled(FULFILLED_EDEFAULT);
				return;
			case ConditionsPackage.EXPECTED_CONDITION_STATE__REGISTERED:
				setRegistered(REGISTERED_EDEFAULT);
				return;
			case ConditionsPackage.EXPECTED_CONDITION_STATE__KNOWN:
				setKnown(KNOWN_EDEFAULT);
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
			case ConditionsPackage.EXPECTED_CONDITION_STATE__ID:
				return ID_EDEFAULT == null ? id != null : !ID_EDEFAULT.equals(id);
			case ConditionsPackage.EXPECTED_CONDITION_STATE__FULFILLED:
				return fulfilled != FULFILLED_EDEFAULT;
			case ConditionsPackage.EXPECTED_CONDITION_STATE__REGISTERED:
				return registered != REGISTERED_EDEFAULT;
			case ConditionsPackage.EXPECTED_CONDITION_STATE__KNOWN:
				return known != KNOWN_EDEFAULT;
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
		result.append(", fulfilled: ");
		result.append(fulfilled);
		result.append(", registered: ");
		result.append(registered);
		result.append(", known: ");
		result.append(known);
		result.append(')');
		return result.toString();
	}

} //ExpectedConditionStateImpl
