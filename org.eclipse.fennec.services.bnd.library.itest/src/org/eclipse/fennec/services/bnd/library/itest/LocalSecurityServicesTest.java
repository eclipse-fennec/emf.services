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
import java.util.Set;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.FrameworkUtil;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * No component of ours takes a security service another framework offers:
 * each reference to one says so in its target. A supplier of tokens is
 * named by its kind instead, a property that no import carries.
 */
class LocalSecurityServicesTest {

	private static final String OURS = "org.eclipse.fennec.services.";

	private static final Set<String> SECURITY = Set.of(
			OURS + "common.ApiKeySupplier",
			OURS + "common.CallerIdentity",
			OURS + "common.TokenSupplier",
			OURS + "common.TokenVerifier",
			OURS + "invocation.LocalEndpoint",
			OURS + "security.jwt.JwtVerifier");

	private final BundleContext context = FrameworkUtil.getBundle(LocalSecurityServicesTest.class).getBundleContext();

	@Test
	void securityServicesComeFromThisFramework() throws Exception {
		DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
		List<String> seen = new ArrayList<>();
		List<String> open = new ArrayList<>();
		for (Bundle bundle : context.getBundles()) {
			if (bundle.getSymbolicName() == null || !bundle.getSymbolicName().startsWith(OURS)) {
				continue;
			}
			Enumeration<URL> entries = bundle.findEntries("OSGI-INF", "*.xml", false);
			while (entries != null && entries.hasMoreElements()) {
				URL entry = entries.nextElement();
				try (InputStream in = entry.openStream()) {
					NodeList references = builder.parse(in).getElementsByTagName("reference");
					for (int i = 0; i < references.getLength(); i++) {
						Element reference = (Element) references.item(i);
						if (!SECURITY.contains(reference.getAttribute("interface"))) {
							continue;
						}
						String target = reference.getAttribute("target");
						String id = entry.getPath() + " " + reference.getAttribute("name") + " " + target;
						seen.add(reference.getAttribute("interface"));
						if (!target.contains("(!(service.imported=*))") && !target.contains("(fennec.tokens=")) {
							open.add(id);
						}
					}
				}
			}
		}

		assertThat(seen).as("the libraries carry components that need them").containsAll(SECURITY);
		assertThat(open).as("references an imported service could fill").isEmpty();
	}
}
