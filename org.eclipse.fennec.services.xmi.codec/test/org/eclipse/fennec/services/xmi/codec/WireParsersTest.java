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

package org.eclipse.fennec.services.xmi.codec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServicesPackage;
import org.junit.jupiter.api.Test;

/** A parser that is used again is as strict as a new one, and is not kept for good. */
class WireParsersTest {

	private static final String PROVIDER = """
			<services:ServiceProvider xmlns:services="%s" xmlns:xmi="http://www.omg.org/XMI" xmi:version="2.0" name="%s"/>
			""";

	private static final String WITH_DOCTYPE = """
			<!DOCTYPE x [<!ENTITY e "boom">]>
			<services:ServiceProvider xmlns:services="%s" xmlns:xmi="http://www.omg.org/XMI" xmi:version="2.0" name="&e;"/>
			""";

	private final WireParsers parsers = new WireParsers();

	private String nameOf(String xml) throws IOException {
		ResourceSet resourceSet = new ResourceSetImpl();
		resourceSet.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
		Resource resource = new XMIResourceImpl();
		resourceSet.getResources().add(resource);
		WireParsers.OneRead read = parsers.reading(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
		resource.load(read.in(), Map.of(XMLResource.OPTION_USE_PARSER_POOL, read));
		return ((ServiceProvider) resource.getContents().get(0)).getName();
	}

	private static String provider(String name) {
		return PROVIDER.formatted(ServicesPackage.eNS_URI, name);
	}

	@Test
	void aParserIsUsedAgainAndCarriesNothingOver() throws IOException {
		assertThat(nameOf(provider("first"))).isEqualTo("first");
		assertThat(parsers.idle()).isEqualTo(1);
		assertThat(nameOf(provider("second"))).isEqualTo("second");
		assertThat(parsers.idle()).as("the same one again").isEqualTo(1);
	}

	@Test
	void aParserThatIsUsedAgainStillRefusesADoctype() throws IOException {
		nameOf(provider("first"));
		nameOf(provider("second"));

		assertThatThrownBy(() -> nameOf(WITH_DOCTYPE.formatted(ServicesPackage.eNS_URI)))
				.hasMessageContaining("DOCTYPE");
	}

	@Test
	void aParserWhoseDocumentWasRefusedIsNotUsedAgain() throws IOException {
		nameOf(provider("first"));

		assertThatThrownBy(() -> nameOf(WITH_DOCTYPE.formatted(ServicesPackage.eNS_URI)));
		assertThatThrownBy(() -> nameOf("<broken"));

		assertThat(parsers.idle()).isZero();
		assertThat(nameOf(provider("next"))).isEqualTo("next");
	}

	@Test
	void aParserGoesOnceItHasReadItsShare() throws IOException {
		String name = "n".repeat((int) WireParsers.MAX_BYTES_PER_PARSER / 2);

		nameOf(provider(name));
		assertThat(parsers.idle()).isEqualTo(1);
		nameOf(provider(name));

		assertThat(parsers.idle()).as("what it has read adds up").isZero();
	}
}
