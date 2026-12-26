/*
 */
package org.eclipse.fennec.conditions.impl;

import java.util.Collection;
import java.util.Date;

import org.eclipse.emf.common.notify.Notification;
import org.eclipse.emf.common.notify.NotificationChain;

import org.eclipse.emf.common.util.EList;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.InternalEObject;

import org.eclipse.emf.ecore.impl.ENotificationImpl;
import org.eclipse.emf.ecore.impl.MinimalEObjectImpl;

import org.eclipse.emf.ecore.util.EObjectContainmentEList;
import org.eclipse.emf.ecore.util.InternalEList;

import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.ConditionsPackage;
import org.eclipse.fennec.conditions.ExpectedConditionState;
import org.eclipse.fennec.conditions.ExpressionState;
import org.eclipse.fennec.conditions.MatchState;
import org.eclipse.fennec.conditions.ReportState;

/**
 * <!-- begin-user-doc -->
 * An implementation of the model object '<em><b>Condition State</b></em>'.
 * <!-- end-user-doc -->
 * <p>
 * The following features are implemented:
 * </p>
 * <ul>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#getConditionId <em>Condition Id</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#isSatisfied <em>Satisfied</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#getSince <em>Since</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#getMatchAll <em>Match All</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#getMatchNone <em>Match None</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#getExpressions <em>Expressions</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#getRevision <em>Revision</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#isRemoved <em>Removed</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#getFingerprint <em>Fingerprint</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#getReports <em>Reports</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#isKnown <em>Known</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#getConditions <em>Conditions</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#isGiven <em>Given</em>}</li>
 *   <li>{@link org.eclipse.fennec.conditions.impl.ConditionStateImpl#getProblem <em>Problem</em>}</li>
 * </ul>
 *
 * @generated
 */
public class ConditionStateImpl extends MinimalEObjectImpl.Container implements ConditionState {
	/**
	 * The default value of the '{@link #getConditionId() <em>Condition Id</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getConditionId()
	 * @generated
	 * @ordered
	 */
	protected static final String CONDITION_ID_EDEFAULT = null;

	/**
	 * The cached value of the '{@link #getConditionId() <em>Condition Id</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getConditionId()
	 * @generated
	 * @ordered
	 */
	protected String conditionId = CONDITION_ID_EDEFAULT;

	/**
	 * The default value of the '{@link #isSatisfied() <em>Satisfied</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #isSatisfied()
	 * @generated
	 * @ordered
	 */
	protected static final boolean SATISFIED_EDEFAULT = false;

	/**
	 * The cached value of the '{@link #isSatisfied() <em>Satisfied</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #isSatisfied()
	 * @generated
	 * @ordered
	 */
	protected boolean satisfied = SATISFIED_EDEFAULT;

	/**
	 * The default value of the '{@link #getSince() <em>Since</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getSince()
	 * @generated
	 * @ordered
	 */
	protected static final Date SINCE_EDEFAULT = null;

	/**
	 * The cached value of the '{@link #getSince() <em>Since</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getSince()
	 * @generated
	 * @ordered
	 */
	protected Date since = SINCE_EDEFAULT;

	/**
	 * The cached value of the '{@link #getMatchAll() <em>Match All</em>}' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getMatchAll()
	 * @generated
	 * @ordered
	 */
	protected EList<MatchState> matchAll;

	/**
	 * The cached value of the '{@link #getMatchNone() <em>Match None</em>}' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getMatchNone()
	 * @generated
	 * @ordered
	 */
	protected EList<MatchState> matchNone;

	/**
	 * The cached value of the '{@link #getExpressions() <em>Expressions</em>}' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getExpressions()
	 * @generated
	 * @ordered
	 */
	protected EList<ExpressionState> expressions;

	/**
	 * The default value of the '{@link #getRevision() <em>Revision</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getRevision()
	 * @generated
	 * @ordered
	 */
	protected static final long REVISION_EDEFAULT = 0L;

	/**
	 * The cached value of the '{@link #getRevision() <em>Revision</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getRevision()
	 * @generated
	 * @ordered
	 */
	protected long revision = REVISION_EDEFAULT;

	/**
	 * The default value of the '{@link #isRemoved() <em>Removed</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #isRemoved()
	 * @generated
	 * @ordered
	 */
	protected static final boolean REMOVED_EDEFAULT = false;

	/**
	 * The cached value of the '{@link #isRemoved() <em>Removed</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #isRemoved()
	 * @generated
	 * @ordered
	 */
	protected boolean removed = REMOVED_EDEFAULT;

	/**
	 * The default value of the '{@link #getFingerprint() <em>Fingerprint</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getFingerprint()
	 * @generated
	 * @ordered
	 */
	protected static final String FINGERPRINT_EDEFAULT = null;

	/**
	 * The cached value of the '{@link #getFingerprint() <em>Fingerprint</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getFingerprint()
	 * @generated
	 * @ordered
	 */
	protected String fingerprint = FINGERPRINT_EDEFAULT;

	/**
	 * The cached value of the '{@link #getReports() <em>Reports</em>}' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getReports()
	 * @generated
	 * @ordered
	 */
	protected EList<ReportState> reports;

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
	 * The cached value of the '{@link #getConditions() <em>Conditions</em>}' containment reference list.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getConditions()
	 * @generated
	 * @ordered
	 */
	protected EList<ExpectedConditionState> conditions;

	/**
	 * The default value of the '{@link #isGiven() <em>Given</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #isGiven()
	 * @generated
	 * @ordered
	 */
	protected static final boolean GIVEN_EDEFAULT = false;

	/**
	 * The cached value of the '{@link #isGiven() <em>Given</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #isGiven()
	 * @generated
	 * @ordered
	 */
	protected boolean given = GIVEN_EDEFAULT;

	/**
	 * The default value of the '{@link #getProblem() <em>Problem</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getProblem()
	 * @generated
	 * @ordered
	 */
	protected static final String PROBLEM_EDEFAULT = null;

	/**
	 * The cached value of the '{@link #getProblem() <em>Problem</em>}' attribute.
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @see #getProblem()
	 * @generated
	 * @ordered
	 */
	protected String problem = PROBLEM_EDEFAULT;

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	protected ConditionStateImpl() {
		super();
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	protected EClass eStaticClass() {
		return ConditionsPackage.Literals.CONDITION_STATE;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public String getConditionId() {
		return conditionId;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setConditionId(String newConditionId) {
		String oldConditionId = conditionId;
		conditionId = newConditionId;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_STATE__CONDITION_ID, oldConditionId, conditionId));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public boolean isSatisfied() {
		return satisfied;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setSatisfied(boolean newSatisfied) {
		boolean oldSatisfied = satisfied;
		satisfied = newSatisfied;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_STATE__SATISFIED, oldSatisfied, satisfied));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public Date getSince() {
		return since;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setSince(Date newSince) {
		Date oldSince = since;
		since = newSince;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_STATE__SINCE, oldSince, since));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EList<MatchState> getMatchAll() {
		if (matchAll == null) {
			matchAll = new EObjectContainmentEList<MatchState>(MatchState.class, this, ConditionsPackage.CONDITION_STATE__MATCH_ALL);
		}
		return matchAll;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EList<MatchState> getMatchNone() {
		if (matchNone == null) {
			matchNone = new EObjectContainmentEList<MatchState>(MatchState.class, this, ConditionsPackage.CONDITION_STATE__MATCH_NONE);
		}
		return matchNone;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EList<ExpressionState> getExpressions() {
		if (expressions == null) {
			expressions = new EObjectContainmentEList<ExpressionState>(ExpressionState.class, this, ConditionsPackage.CONDITION_STATE__EXPRESSIONS);
		}
		return expressions;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public long getRevision() {
		return revision;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setRevision(long newRevision) {
		long oldRevision = revision;
		revision = newRevision;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_STATE__REVISION, oldRevision, revision));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public boolean isRemoved() {
		return removed;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setRemoved(boolean newRemoved) {
		boolean oldRemoved = removed;
		removed = newRemoved;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_STATE__REMOVED, oldRemoved, removed));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public String getFingerprint() {
		return fingerprint;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setFingerprint(String newFingerprint) {
		String oldFingerprint = fingerprint;
		fingerprint = newFingerprint;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_STATE__FINGERPRINT, oldFingerprint, fingerprint));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EList<ReportState> getReports() {
		if (reports == null) {
			reports = new EObjectContainmentEList<ReportState>(ReportState.class, this, ConditionsPackage.CONDITION_STATE__REPORTS);
		}
		return reports;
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
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_STATE__KNOWN, oldKnown, known));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public EList<ExpectedConditionState> getConditions() {
		if (conditions == null) {
			conditions = new EObjectContainmentEList<ExpectedConditionState>(ExpectedConditionState.class, this, ConditionsPackage.CONDITION_STATE__CONDITIONS);
		}
		return conditions;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public boolean isGiven() {
		return given;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setGiven(boolean newGiven) {
		boolean oldGiven = given;
		given = newGiven;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_STATE__GIVEN, oldGiven, given));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public String getProblem() {
		return problem;
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public void setProblem(String newProblem) {
		String oldProblem = problem;
		problem = newProblem;
		if (eNotificationRequired())
			eNotify(new ENotificationImpl(this, Notification.SET, ConditionsPackage.CONDITION_STATE__PROBLEM, oldProblem, problem));
	}

	/**
	 * <!-- begin-user-doc -->
	 * <!-- end-user-doc -->
	 * @generated
	 */
	@Override
	public NotificationChain eInverseRemove(InternalEObject otherEnd, int featureID, NotificationChain msgs) {
		switch (featureID) {
			case ConditionsPackage.CONDITION_STATE__MATCH_ALL:
				return ((InternalEList<?>)getMatchAll()).basicRemove(otherEnd, msgs);
			case ConditionsPackage.CONDITION_STATE__MATCH_NONE:
				return ((InternalEList<?>)getMatchNone()).basicRemove(otherEnd, msgs);
			case ConditionsPackage.CONDITION_STATE__EXPRESSIONS:
				return ((InternalEList<?>)getExpressions()).basicRemove(otherEnd, msgs);
			case ConditionsPackage.CONDITION_STATE__REPORTS:
				return ((InternalEList<?>)getReports()).basicRemove(otherEnd, msgs);
			case ConditionsPackage.CONDITION_STATE__CONDITIONS:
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
			case ConditionsPackage.CONDITION_STATE__CONDITION_ID:
				return getConditionId();
			case ConditionsPackage.CONDITION_STATE__SATISFIED:
				return isSatisfied();
			case ConditionsPackage.CONDITION_STATE__SINCE:
				return getSince();
			case ConditionsPackage.CONDITION_STATE__MATCH_ALL:
				return getMatchAll();
			case ConditionsPackage.CONDITION_STATE__MATCH_NONE:
				return getMatchNone();
			case ConditionsPackage.CONDITION_STATE__EXPRESSIONS:
				return getExpressions();
			case ConditionsPackage.CONDITION_STATE__REVISION:
				return getRevision();
			case ConditionsPackage.CONDITION_STATE__REMOVED:
				return isRemoved();
			case ConditionsPackage.CONDITION_STATE__FINGERPRINT:
				return getFingerprint();
			case ConditionsPackage.CONDITION_STATE__REPORTS:
				return getReports();
			case ConditionsPackage.CONDITION_STATE__KNOWN:
				return isKnown();
			case ConditionsPackage.CONDITION_STATE__CONDITIONS:
				return getConditions();
			case ConditionsPackage.CONDITION_STATE__GIVEN:
				return isGiven();
			case ConditionsPackage.CONDITION_STATE__PROBLEM:
				return getProblem();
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
			case ConditionsPackage.CONDITION_STATE__CONDITION_ID:
				setConditionId((String)newValue);
				return;
			case ConditionsPackage.CONDITION_STATE__SATISFIED:
				setSatisfied((Boolean)newValue);
				return;
			case ConditionsPackage.CONDITION_STATE__SINCE:
				setSince((Date)newValue);
				return;
			case ConditionsPackage.CONDITION_STATE__MATCH_ALL:
				getMatchAll().clear();
				getMatchAll().addAll((Collection<? extends MatchState>)newValue);
				return;
			case ConditionsPackage.CONDITION_STATE__MATCH_NONE:
				getMatchNone().clear();
				getMatchNone().addAll((Collection<? extends MatchState>)newValue);
				return;
			case ConditionsPackage.CONDITION_STATE__EXPRESSIONS:
				getExpressions().clear();
				getExpressions().addAll((Collection<? extends ExpressionState>)newValue);
				return;
			case ConditionsPackage.CONDITION_STATE__REVISION:
				setRevision((Long)newValue);
				return;
			case ConditionsPackage.CONDITION_STATE__REMOVED:
				setRemoved((Boolean)newValue);
				return;
			case ConditionsPackage.CONDITION_STATE__FINGERPRINT:
				setFingerprint((String)newValue);
				return;
			case ConditionsPackage.CONDITION_STATE__REPORTS:
				getReports().clear();
				getReports().addAll((Collection<? extends ReportState>)newValue);
				return;
			case ConditionsPackage.CONDITION_STATE__KNOWN:
				setKnown((Boolean)newValue);
				return;
			case ConditionsPackage.CONDITION_STATE__CONDITIONS:
				getConditions().clear();
				getConditions().addAll((Collection<? extends ExpectedConditionState>)newValue);
				return;
			case ConditionsPackage.CONDITION_STATE__GIVEN:
				setGiven((Boolean)newValue);
				return;
			case ConditionsPackage.CONDITION_STATE__PROBLEM:
				setProblem((String)newValue);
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
			case ConditionsPackage.CONDITION_STATE__CONDITION_ID:
				setConditionId(CONDITION_ID_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_STATE__SATISFIED:
				setSatisfied(SATISFIED_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_STATE__SINCE:
				setSince(SINCE_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_STATE__MATCH_ALL:
				getMatchAll().clear();
				return;
			case ConditionsPackage.CONDITION_STATE__MATCH_NONE:
				getMatchNone().clear();
				return;
			case ConditionsPackage.CONDITION_STATE__EXPRESSIONS:
				getExpressions().clear();
				return;
			case ConditionsPackage.CONDITION_STATE__REVISION:
				setRevision(REVISION_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_STATE__REMOVED:
				setRemoved(REMOVED_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_STATE__FINGERPRINT:
				setFingerprint(FINGERPRINT_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_STATE__REPORTS:
				getReports().clear();
				return;
			case ConditionsPackage.CONDITION_STATE__KNOWN:
				setKnown(KNOWN_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_STATE__CONDITIONS:
				getConditions().clear();
				return;
			case ConditionsPackage.CONDITION_STATE__GIVEN:
				setGiven(GIVEN_EDEFAULT);
				return;
			case ConditionsPackage.CONDITION_STATE__PROBLEM:
				setProblem(PROBLEM_EDEFAULT);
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
			case ConditionsPackage.CONDITION_STATE__CONDITION_ID:
				return CONDITION_ID_EDEFAULT == null ? conditionId != null : !CONDITION_ID_EDEFAULT.equals(conditionId);
			case ConditionsPackage.CONDITION_STATE__SATISFIED:
				return satisfied != SATISFIED_EDEFAULT;
			case ConditionsPackage.CONDITION_STATE__SINCE:
				return SINCE_EDEFAULT == null ? since != null : !SINCE_EDEFAULT.equals(since);
			case ConditionsPackage.CONDITION_STATE__MATCH_ALL:
				return matchAll != null && !matchAll.isEmpty();
			case ConditionsPackage.CONDITION_STATE__MATCH_NONE:
				return matchNone != null && !matchNone.isEmpty();
			case ConditionsPackage.CONDITION_STATE__EXPRESSIONS:
				return expressions != null && !expressions.isEmpty();
			case ConditionsPackage.CONDITION_STATE__REVISION:
				return revision != REVISION_EDEFAULT;
			case ConditionsPackage.CONDITION_STATE__REMOVED:
				return removed != REMOVED_EDEFAULT;
			case ConditionsPackage.CONDITION_STATE__FINGERPRINT:
				return FINGERPRINT_EDEFAULT == null ? fingerprint != null : !FINGERPRINT_EDEFAULT.equals(fingerprint);
			case ConditionsPackage.CONDITION_STATE__REPORTS:
				return reports != null && !reports.isEmpty();
			case ConditionsPackage.CONDITION_STATE__KNOWN:
				return known != KNOWN_EDEFAULT;
			case ConditionsPackage.CONDITION_STATE__CONDITIONS:
				return conditions != null && !conditions.isEmpty();
			case ConditionsPackage.CONDITION_STATE__GIVEN:
				return given != GIVEN_EDEFAULT;
			case ConditionsPackage.CONDITION_STATE__PROBLEM:
				return PROBLEM_EDEFAULT == null ? problem != null : !PROBLEM_EDEFAULT.equals(problem);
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
		result.append(" (conditionId: ");
		result.append(conditionId);
		result.append(", satisfied: ");
		result.append(satisfied);
		result.append(", since: ");
		result.append(since);
		result.append(", revision: ");
		result.append(revision);
		result.append(", removed: ");
		result.append(removed);
		result.append(", fingerprint: ");
		result.append(fingerprint);
		result.append(", known: ");
		result.append(known);
		result.append(", given: ");
		result.append(given);
		result.append(", problem: ");
		result.append(problem);
		result.append(')');
		return result.toString();
	}

} //ConditionStateImpl
