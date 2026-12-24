/********************************************************************
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Data In Motion Consulting - initial implementation
 ********************************************************************/

package org.eclipse.fennec.conditions;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EValidator;
import org.eclipse.emf.ecore.util.Diagnostician;
import org.eclipse.fennec.conditions.util.ConditionsValidator;
import org.eclipse.fennec.m2x.ocl.engine.internal.OclEngineImpl;
import org.eclipse.fennec.m2x.ocl.engine.internal.OclValidationDelegateFactory;
import org.eclipse.fennec.m2x.ocl.parser.OclParserSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The invariants of the condition model (#388), run on the Fennec OCL
 * engine registered standalone; in a launch the same factory arrives as
 * a DS service.
 */
class ConditionModelOclTest {

	private static final String DELEGATE_URI = "http://www.eclipse.org/fennec/m2x/ocl/1.0";

	@BeforeAll
	static void registerOclDelegate() {
		EValidator.ValidationDelegate.Registry.INSTANCE.put(DELEGATE_URI,
				new OclValidationDelegateFactory(new OclEngineImpl(new OclParserSupport())));
		EValidator.Registry.INSTANCE.put(ConditionsPackage.eINSTANCE, ConditionsValidator.INSTANCE);
	}

	@Test
	void aConditionOverTwoServicesIsValid() {
		ConditionDefinition condition = condition("app.ready");
		condition.getMatchAll().add(match("A"));
		condition.getMatchAll().add(match("B"));
		condition.getMatchNone().add(match("Maintenance"));
		condition.getProperties().add(property("app"));

		assertValid(condition);
	}

	@Test
	void aConditionWithoutEntriesIsValid() {
		assertValid(condition("always"));
	}

	@Test
	void aConditionNeedsAnId() {
		assertViolates(condition(" "), "idNotBlank");
	}

	@Test
	void theHoldTimeIsNotNegative() {
		ConditionDefinition condition = condition("app.ready");
		condition.setHoldSeconds(-1);

		assertViolates(condition, "holdNotNegative");
	}

	@Test
	void aPropertyIsNamedOnce() {
		ConditionDefinition condition = condition("app.ready");
		condition.getProperties().add(property("app"));
		condition.getProperties().add(property("app"));

		assertViolates(condition, "propertyNamesUnique");
	}

	@Test
	void anEntryNamesAContract() {
		assertViolates(match(" "), "contractNotBlank");
	}

	@Test
	void anEntryNeedsAtLeastOneImplementation() {
		ServiceMatch match = match("A");
		match.setMinimum(0);

		assertViolates(match, "minimumPositive");
	}

	@Test
	void anExpressionIsNamedOnce() {
		ConditionDefinition condition = condition("app.ready");
		condition.getExpressions().add(expression("same region", "true"));
		condition.getExpressions().add(expression("same region", "false"));

		assertViolates(condition, "expressionNamesUnique");
	}

	@Test
	void anExpressionHasANameAndAText() {
		assertValid(expression("same region", "true"));
		assertViolates(expression(" ", "true"), "nameNotBlank");
		assertViolates(expression("same region", " "), "expressionNotBlank");
	}

	private static ConditionExpression expression(String name, String text) {
		ConditionExpression expression = ConditionsFactory.eINSTANCE.createConditionExpression();
		expression.setName(name);
		expression.setExpression(text);
		return expression;
	}

	private static void assertValid(EObject object) {
		Diagnostic result = Diagnostician.INSTANCE.validate(object);
		assertThat(result.getSeverity()).as(result.toString()).isEqualTo(Diagnostic.OK);
	}

	private static void assertViolates(EObject object, String constraint) {
		Diagnostic result = Diagnostician.INSTANCE.validate(object);
		assertThat(result.getSeverity()).isEqualTo(Diagnostic.ERROR);
		assertThat(result.getChildren()).singleElement()
				.satisfies(problem -> assertThat(problem.getMessage()).contains(constraint));
	}

	private static ConditionDefinition condition(String id) {
		ConditionDefinition condition = ConditionsFactory.eINSTANCE.createConditionDefinition();
		condition.setId(id);
		return condition;
	}

	private static ServiceMatch match(String contract) {
		ServiceMatch match = ConditionsFactory.eINSTANCE.createServiceMatch();
		match.setContract(contract);
		return match;
	}

	private static ConditionProperty property(String name) {
		ConditionProperty property = ConditionsFactory.eINSTANCE.createConditionProperty();
		property.setName(name);
		property.setValue("x");
		return property;
	}
}
