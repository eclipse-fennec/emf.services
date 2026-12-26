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

package org.eclipse.fennec.conditions.service.core;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.service.store.XmiConditionStore;

/**
 * The conditions a service is given with its configuration (#413), as they
 * were read: nothing is checked yet.
 *
 * @param definitions what could be read
 * @param problems what could not
 */
public record GivenConditions(List<ConditionDefinition> definitions, List<String> problems) {

	/** Nothing is given. */
	public static final GivenConditions NONE = new GivenConditions(List.of(), List.of());

	/**
	 * Reads both, each as a document of the form the store writes.
	 *
	 * @param file names a file, or is blank
	 * @param content is the document itself, or blank
	 */
	public static GivenConditions read(String file, String content) {
		List<ConditionDefinition> definitions = new ArrayList<>();
		List<String> problems = new ArrayList<>();
		if (!file.isBlank()) {
			Path path = Path.of(file.strip());
			try (InputStream in = Files.newInputStream(path)) {
				definitions.addAll(XmiConditionStore.read(in, path.toString()));
			} catch (IOException | RuntimeException failure) {
				problems.add("the file " + path + " could not be read: " + failure);
			}
		}
		if (!content.isBlank()) {
			// Nothing may stand before the declaration of an XML document.
			try (InputStream in = new ByteArrayInputStream(content.strip().getBytes(StandardCharsets.UTF_8))) {
				definitions.addAll(XmiConditionStore.read(in, "the configuration"));
			} catch (IOException | RuntimeException failure) {
				problems.add("the content in the configuration could not be read: " + failure);
			}
		}
		return new GivenConditions(definitions, problems);
	}
}
