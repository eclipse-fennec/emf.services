/*
 */
package org.eclipse.fennec.services.impl;

import java.util.Collection;

import org.eclipse.emf.common.notify.Notification;

import org.eclipse.emf.common.util.EList;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.InternalEObject;

import org.eclipse.emf.ecore.impl.ENotificationImpl;

import org.eclipse.emf.ecore.util.EDataTypeEList;
import org.eclipse.emf.ecore.util.EDataTypeUniqueEList;

import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.ValueListProperty;

/**
 * <!-- begin-user-doc -->
 * An implementation of the model object '<em><b>Value List Property</b></em>'.
 * <!-- end-user-doc -->
 * <p>
 * The following features are implemented:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.services.impl.ValueListPropertyImpl#getType <em>Type</em>}</li>
 *   <li>{@link org.eclipse.fennec.services.impl.ValueListPropertyImpl#getEType <em>EType</em>}</li>
 *   <li>{@link org.eclipse.fennec.services.impl.ValueListPropertyImpl#getValue <em>Value</em>}</li>
 *   <li>{@link org.eclipse.fennec.services.impl.ValueListPropertyImpl#getNullAt <em>Null At</em>}</li>
 * </ul>
 *
 * @generated
 */
public class ValueListPropertyImpl extends PropertyImpl implements ValueListProperty {
	/**
	 * The default value of the '{@link #getType() <em>Type</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getType()
	 * @generated
	 * @ordered
	 */
	protected static final String TYPE_EDEFAULT = null;

	/**
	 * The cached value of the '{@link #getType() <em>Type</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getType()
	 * @generated
	 * @ordered
	 */
	protected String type = TYPE_EDEFAULT;

	/**
	 * The cached value of the '{@link #getEType() <em>EType</em>}' reference.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getEType()
	 * @generated
	 * @ordered
	 */
	protected EDataType eType;

	/**
	 * The cached value of the '{@link #getValue() <em>Value</em>}' attribute list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getValue()
	 * @generated
	 * @ordered
	 */
	protected EList<String> value;

	/**
	 * The cached value of the '{@link #getNullAt() <em>Null At</em>}' attribute list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getNullAt()
	 * @generated
	 * @ordered
	 */
	protected EList<Integer> nullAt;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected ValueListPropertyImpl() {
		super();
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	protected EClass eStaticClass() {
		return ServicesPackage.Literals.VALUE_LIST_PROPERTY;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public String getType() {
		return type;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setType(String newType) {
		String oldType = type;
		type = newType;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ServicesPackage.VALUE_LIST_PROPERTY__TYPE, oldType, type));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EDataType getEType() {
		if (eType != null && eType.eIsProxy()) {
			InternalEObject oldEType = (InternalEObject)eType;
			eType = (EDataType)eResolveProxy(oldEType);
			if (eType != oldEType) {
				if (eNotificationRequired())
					eNotify(new ENotificationImpl(this, Notification.RESOLVE, ServicesPackage.VALUE_LIST_PROPERTY__ETYPE, oldEType, eType));
			}
		}
		return eType;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	public EDataType basicGetEType() {
		return eType;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setEType(EDataType newEType) {
		EDataType oldEType = eType;
		eType = newEType;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ServicesPackage.VALUE_LIST_PROPERTY__ETYPE, oldEType, eType));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EList<String> getValue() {
		if (value == null) {
			value = new EDataTypeEList<String>(String.class, this, ServicesPackage.VALUE_LIST_PROPERTY__VALUE);
		}
		return value;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EList<Integer> getNullAt() {
		if (nullAt == null) {
			nullAt = new EDataTypeUniqueEList<Integer>(Integer.class, this, ServicesPackage.VALUE_LIST_PROPERTY__NULL_AT);
		}
		return nullAt;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public Object eGet(int featureID, boolean resolve, boolean coreType) {
		switch (featureID) {
			case ServicesPackage.VALUE_LIST_PROPERTY__TYPE:
				return getType();
			case ServicesPackage.VALUE_LIST_PROPERTY__ETYPE:
				if (resolve) return getEType();
				return basicGetEType();
			case ServicesPackage.VALUE_LIST_PROPERTY__VALUE:
				return getValue();
			case ServicesPackage.VALUE_LIST_PROPERTY__NULL_AT:
				return getNullAt();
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
			case ServicesPackage.VALUE_LIST_PROPERTY__TYPE:
				setType((String)newValue);
				return;
			case ServicesPackage.VALUE_LIST_PROPERTY__ETYPE:
				setEType((EDataType)newValue);
				return;
			case ServicesPackage.VALUE_LIST_PROPERTY__VALUE:
				getValue().clear();
				getValue().addAll((Collection<? extends String>)newValue);
				return;
			case ServicesPackage.VALUE_LIST_PROPERTY__NULL_AT:
				getNullAt().clear();
				getNullAt().addAll((Collection<? extends Integer>)newValue);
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
			case ServicesPackage.VALUE_LIST_PROPERTY__TYPE:
				setType(TYPE_EDEFAULT);
				return;
			case ServicesPackage.VALUE_LIST_PROPERTY__ETYPE:
				setEType((EDataType)null);
				return;
			case ServicesPackage.VALUE_LIST_PROPERTY__VALUE:
				getValue().clear();
				return;
			case ServicesPackage.VALUE_LIST_PROPERTY__NULL_AT:
				getNullAt().clear();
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
			case ServicesPackage.VALUE_LIST_PROPERTY__TYPE:
				return TYPE_EDEFAULT == null ? type != null : !TYPE_EDEFAULT.equals(type);
			case ServicesPackage.VALUE_LIST_PROPERTY__ETYPE:
				return eType != null;
			case ServicesPackage.VALUE_LIST_PROPERTY__VALUE:
				return value != null && !value.isEmpty();
			case ServicesPackage.VALUE_LIST_PROPERTY__NULL_AT:
				return nullAt != null && !nullAt.isEmpty();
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
		result.append(" (type: ");
		result.append(type);
		result.append(", value: ");
		result.append(value);
		result.append(", nullAt: ");
		result.append(nullAt);
		result.append(')');
		return result.toString();
	}

} //ValueListPropertyImpl
