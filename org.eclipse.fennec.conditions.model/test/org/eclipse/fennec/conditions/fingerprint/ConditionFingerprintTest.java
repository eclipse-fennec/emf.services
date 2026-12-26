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
import org.eclipse.fennec.conditions.ExpectedCondition;
import org.eclipse.fennec.conditions.ExpectedReport;
import org.eclipse.fennec.conditions.Reporter;
import org.eclipse.fennec.conditions.ServiceMatch;
import org.junit.jupiter.api.Test;

/** The TypeScript twin, condition-fingerprint.test.ts, pins the same form and the same value. */
class ConditionFingerprintTest {

	private static final String FORM = """
			C|holdSeconds=10
			  all|InstallmentPlan|filter=(\\|(payment.scheme=card)(region=eu))|minimum=2
			  all|Payment|filter=|minimum=1
			  c|fennec.services.ready
			  c|login-ready
			  none|Maintenance|filter=|minimum=1
			  p|label|value=Grüße\\nan alle
			  r|identity-ready|by=login|of=CN=Our CA,O=Shop|by=login|of=https://issuer/realms/shop
			  r|store-ready
			  x|back\\\\slash|expression=true""";

	private static final String FINGERPRINT = "cd1:97737389a3adb35ceb75a02fa3d33b0245c32c9b42df3baf1e89a60a22dbc86d";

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
		ConditionDefinition vouched = shop();
		vouched.getReports().get(1).getReporters().get(0).setIssuer("https://elsewhere");
		assertThat(new ConditionDefinition[] { held, fewer, turned, labelled, thought, vouched })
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
		ExpectedReport store = ConditionsFactory.eINSTANCE.createExpectedReport();
		store.setName("store-ready");
		shop.getReports().add(store);
		ExpectedReport identity = ConditionsFactory.eINSTANCE.createExpectedReport();
		identity.setName("identity-ready");
		identity.getReporters().add(reporter("login", "https://issuer/realms/shop"));
		identity.getReporters().add(reporter("login", "CN=Our CA,O=Shop"));
		shop.getReports().add(identity);
		for (String id : new String[] { "login-ready", "fennec.services.ready" }) {
			ExpectedCondition expected = ConditionsFactory.eINSTANCE.createExpectedCondition();
			expected.setId(id);
			shop.getConditions().add(expected);
		}
		return shop;
	}

	private static Reporter reporter(String subject, String issuer) {
		Reporter reporter = ConditionsFactory.eINSTANCE.createReporter();
		reporter.setSubject(subject);
		reporter.setIssuer(issuer);
		return reporter;
	}

	private static ServiceMatch match(String contract, String filter, int minimum) {
		ServiceMatch match = ConditionsFactory.eINSTANCE.createServiceMatch();
		match.setContract(contract);
		match.setFilter(filter);
		match.setMinimum(minimum);
		return match;
	}
}
