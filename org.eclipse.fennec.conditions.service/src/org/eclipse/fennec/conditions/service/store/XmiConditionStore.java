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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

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
 *
 * <p>A file that is no such document is given another name,
 * {@code <file>.unreadable-<timestamp>}, and there are no definitions: a
 * damaged file must neither keep the broker from starting nor be lost with
 * the next change. A file that is there and cannot be opened is a failure
 * of the machine and is reported as one.
 */
public final class XmiConditionStore implements ConditionStore {

	private static final Logger LOG = Logger.getLogger(XmiConditionStore.class.getName());

	private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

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
		byte[] content = Files.readAllBytes(file);
		try {
			return read(new ByteArrayInputStream(content), file.toString());
		} catch (IOException | RuntimeException damaged) {
			Path aside = Files.move(file.toAbsolutePath(), unreadable());
			LOG.log(Level.SEVERE, "[Conditions] " + file + " cannot be read (" + damaged.getMessage()
					+ "). It is kept as " + aside + ", and the service starts without the conditions in it: repair that"
					+ " file and put it back, or register them again", damaged);
			return List.of();
		}
	}

	@Override
	public String keepCopy() throws IOException {
		return Files.copy(file.toAbsolutePath(), unreadable()).toString();
	}

	private Path unreadable() {
		Path path = file.toAbsolutePath();
		return path.resolveSibling(path.getFileName() + ".unreadable-" + LocalDateTime.now().format(TIMESTAMP));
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
		Resource resource = newResource(URI.createFileURI(file.toAbsolutePath().toString()));
		resource.getContents().addAll(EcoreUtil.copyAll(definitions));
		ByteArrayOutputStream document = new ByteArrayOutputStream();
		resource.save(document, Map.of());

		Path target = Files.isSymbolicLink(file) ? file.toRealPath() : file.toAbsolutePath();
		Files.createDirectories(target.getParent());
		Path next = target.resolveSibling(target.getFileName() + ".next");
		try (FileChannel out = FileChannel.open(next, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
				StandardOpenOption.TRUNCATE_EXISTING)) {
			for (ByteBuffer rest = ByteBuffer.wrap(document.toByteArray()); rest.hasRemaining();) {
				out.write(rest);
			}
			// On the disk before it takes the name: a move alone may survive a power failure without its content.
			out.force(true);
		}
		Files.move(next, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	private static Resource newResource(URI uri) {
		ResourceSet resourceSet = new ResourceSetImpl();
		resourceSet.getPackageRegistry().put(ConditionsPackage.eNS_URI, ConditionsPackage.eINSTANCE);
		resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap()
				.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());
		return resourceSet.createResource(uri);
	}
}
