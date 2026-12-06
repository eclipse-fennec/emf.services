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
package org.eclipse.fennec.services.bnd.library.itest;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.FrameworkUtil;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Every secret a configuration of ours takes is a private property
 * (#329): Declarative Services copies each configuration property whose
 * name does not start with a dot into the service properties, where any
 * bundle may read it. The metatype of our bundles says which attributes
 * are secrets — {@code type="Password"} — and each of them has to be
 * private.
 */
class PrivateSecretsTest {

	private static final String OURS = "org.eclipse.fennec.services.";

	private final BundleContext context = FrameworkUtil.getBundle(PrivateSecretsTest.class).getBundleContext();

	@Test
	void everyPasswordAttributeOfOursIsPrivate() throws Exception {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(true);
		DocumentBuilder builder = factory.newDocumentBuilder();

		List<String> secrets = new ArrayList<>();
		List<String> exposed = new ArrayList<>();
		for (Bundle bundle : context.getBundles()) {
			if (bundle.getSymbolicName() == null || !bundle.getSymbolicName().startsWith(OURS)) {
				continue;
			}
			Enumeration<URL> entries = bundle.findEntries("OSGI-INF/metatype", "*.xml", false);
			while (entries != null && entries.hasMoreElements()) {
				URL entry = entries.nextElement();
				try (InputStream in = entry.openStream()) {
					NodeList attributes = builder.parse(in).getElementsByTagNameNS("*", "AD");
					for (int i = 0; i < attributes.getLength(); i++) {
						Element attribute = (Element) attributes.item(i);
						if ("Password".equals(attribute.getAttribute("type"))) {
							String id = bundle.getSymbolicName() + " " + attribute.getAttribute("id");
							secrets.add(id);
							if (!attribute.getAttribute("id").startsWith(".")) {
								exposed.add(id);
							}
						}
					}
				}
			}
		}

		assertThat(secrets).as("the libraries carry configurations with secrets")
				.anyMatch(id -> id.startsWith(OURS + "provider.messaging "))
				.anyMatch(id -> id.startsWith(OURS + "security.oauth "));
		assertThat(exposed).as("secrets that would become service properties").isEmpty();
	}
}
