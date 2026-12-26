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

package org.eclipse.fennec.conditions.fingerprint;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionExpression;
import org.eclipse.fennec.conditions.ConditionProperty;
import org.eclipse.fennec.conditions.ConditionsFactory;
import org.eclipse.fennec.conditions.ServiceMatch;
import org.junit.jupiter.api.Test;

/** The TypeScript twin, condition-fingerprint.test.ts, pins the same form and the same value. */
class ConditionFingerprintTest {

	private static final String FORM = """
			C|holdSeconds=10
			  all|InstallmentPlan|filter=(\\|(payment.scheme=card)(region=eu))|minimum=2
			  all|Payment|filter=|minimum=1
			  none|Maintenance|filter=|minimum=1
			  p|label|value=Grüße\\nan alle
			  x|back\\\\slash|expression=true""";

	private static final String FINGERPRINT = "cd1:47775cb8b03932acdfb83bbcf7ac1e5a004f1323ba0e2700bf57d8ee7eadd349";

	@Test
	void theFormAndTheValueAreFixed() {
		assertThat(ConditionFingerprint.canonicalForm(shop())).isEqualTo(FORM);
		assertThat(ConditionFingerprint.fingerprint(shop())).isEqualTo(FINGERPRINT);
	}

	@Test
	void theOrderTheIdAndTheDescriptionDoNotCount() {
		ConditionDefinition other = shop();
		other.setId("another");
		other.setDescription("the same in other words");
		other.getMatchAll().move(0, 1);
		other.getMatchAll().get(1).setFilter(" ");
		assertThat(ConditionFingerprint.fingerprint(other)).isEqualTo(FINGERPRINT);
	}

	@Test
	void whatDecidesOrIsHandedOnCounts() {
		ConditionDefinition held = shop();
		held.setHoldSeconds(11);
		ConditionDefinition fewer = shop();
		fewer.getMatchAll().get(1).setMinimum(1);
		ConditionDefinition turned = shop();
		turned.getMatchNone().addAll(EcoreUtil.copyAll(turned.getMatchAll()));
		turned.getMatchAll().clear();
		ConditionDefinition labelled = shop();
		labelled.getProperties().get(0).setValue("other");
		ConditionDefinition thought = shop();
		thought.getExpressions().get(0).setExpression("false");
		assertThat(new ConditionDefinition[] { held, fewer, turned, labelled, thought })
				.extracting(ConditionFingerprint::fingerprint).doesNotHaveDuplicates().doesNotContain(FINGERPRINT);
	}

	private static ConditionDefinition shop() {
		ConditionDefinition shop = ConditionsFactory.eINSTANCE.createConditionDefinition();
		shop.setId("shop");
		shop.setHoldSeconds(10);
		shop.getMatchAll().add(match("Payment", null, 1));
		shop.getMatchAll().add(match("InstallmentPlan", "(|(payment.scheme=card)(region=eu))", 2));
		shop.getMatchNone().add(match("Maintenance", null, 1));
		ConditionProperty label = ConditionsFactory.eINSTANCE.createConditionProperty();
		label.setName("label");
		label.setValue("Grüße\nan alle");
		shop.getProperties().add(label);
		ConditionExpression expression = ConditionsFactory.eINSTANCE.createConditionExpression();
		expression.setName("back\\slash");
		expression.setExpression("true");
		shop.getExpressions().add(expression);
		return shop;
	}

	private static ServiceMatch match(String contract, String filter, int minimum) {
		ServiceMatch match = ConditionsFactory.eINSTANCE.createServiceMatch();
		match.setContract(contract);
		match.setFilter(filter);
		match.setMinimum(minimum);
		return match;
	}
}
