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

package org.eclipse.fennec.conditions.service.store;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionsPackage;
import org.eclipse.fennec.conditions.service.ConditionStore;

/**
 * The definitions as one XMI file, {@code broker-conditions.xmi} beside
 * the broker's own state.
 *
 * <p>A write goes to a file beside the target first and replaces it in
 * one move, so a crash in the middle leaves the previous version.
 */
public final class XmiConditionStore implements ConditionStore {

	private final Path file;

	public XmiConditionStore(Path file) {
		this.file = file;
	}

	/** Where the definitions are kept. */
	public Path file() {
		return file;
	}

	@Override
	public List<ConditionDefinition> load() throws IOException {
		if (!Files.exists(file)) {
			return List.of();
		}
		try (InputStream in = Files.newInputStream(file)) {
			return read(in, file.toString());
		}
	}

	/**
	 * The definitions in a document of the form this store writes.
	 *
	 * @param name what the document is called in a failure
	 */
	public static List<ConditionDefinition> read(InputStream in, String name) throws IOException {
		Resource resource = newResource(URI.createURI("conditions.xmi"));
		resource.load(in, Map.of());
		List<ConditionDefinition> definitions = new ArrayList<>();
		for (EObject root : List.copyOf(resource.getContents())) {
			if (!(root instanceof ConditionDefinition definition)) {
				throw new IOException(name + " holds something that is no condition: " + root.eClass().getName());
			}
			definitions.add(definition);
		}
		resource.getContents().clear();
		return definitions;
	}

	@Override
	public void save(List<ConditionDefinition> definitions) throws IOException {
		Path parent = file.toAbsolutePath().getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		Resource resource = newResource(URI.createFileURI(file.toAbsolutePath().toString()));
		resource.getContents().addAll(EcoreUtil.copyAll(definitions));
		Path next = file.resolveSibling(file.getFileName() + ".next");
		try (OutputStream out = Files.newOutputStream(next)) {
			resource.save(out, Map.of());
		}
		Files.move(next, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	private static Resource newResource(URI uri) {
		ResourceSet resourceSet = new ResourceSetImpl();
		resourceSet.getPackageRegistry().put(ConditionsPackage.eNS_URI, ConditionsPackage.eINSTANCE);
		resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap()
				.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());
		return resourceSet.createResource(uri);
	}
}
