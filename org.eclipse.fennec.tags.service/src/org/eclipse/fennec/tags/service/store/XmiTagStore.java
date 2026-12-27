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


package org.eclipse.fennec.tags.service.store;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.tags.TagRegistry;
import org.eclipse.fennec.tags.TagsFactory;
import org.eclipse.fennec.tags.TagsPackage;
import org.eclipse.fennec.tags.service.TagStore;

/**
 * The tag registry as one XMI file — {@code broker-tags.xmi} beside the
 * broker's own {@code broker-state.xmi} (#272).
 *
 * <p>Kept apart from the broker state on purpose: the tags are an
 * administrator's hand work, and a change to the registry model that
 * starts the broker empty must not take them along. This file depends on
 * {@code tags.ecore} only.
 *
 * <p>A write goes to a file beside the target first and replaces it in
 * one move, so a crash in the middle leaves the previous version, not
 * half of a new one.
 *
 * <p>A file that cannot be read as a tag registry is given another name,
 * {@code <file>.unreadable-<timestamp>}, and the tags start empty: a
 * damaged file must neither keep the broker from starting nor be lost
 * with the next change. A file that is there and cannot be opened is a
 * failure of the machine and is reported as one.
 */
public final class XmiTagStore implements TagStore {

	private static final Logger LOG = Logger.getLogger(XmiTagStore.class.getName());

	private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

	private final Path file;

	public XmiTagStore(Path file) {
		this.file = file;
	}

	/** Where the registry is kept. */
	public Path file() {
		return file;
	}

	@Override
	public TagRegistry load() throws IOException {
		if (!Files.exists(file)) {
			return TagsFactory.eINSTANCE.createTagRegistry();
		}
		byte[] content = Files.readAllBytes(file);
		try {
			Resource resource = newResource();
			resource.load(new ByteArrayInputStream(content), Map.of());
			if (!resource.getContents().isEmpty() && resource.getContents().get(0) instanceof TagRegistry registry) {
				return registry;
			}
			setAside("it holds no tag registry", null);
		} catch (IOException | RuntimeException damaged) {
			setAside(damaged.getMessage(), damaged);
		}
		return TagsFactory.eINSTANCE.createTagRegistry();
	}

	private void setAside(String why, Exception damaged) throws IOException {
		Path path = file.toAbsolutePath();
		Path aside = Files.move(path, path.resolveSibling(
				path.getFileName() + ".unreadable-" + LocalDateTime.now().format(TIMESTAMP)));
		LOG.log(Level.SEVERE, "[Tags] " + file + " cannot be read (" + why + "). It is kept as " + aside
				+ ", and the service starts without tags: repair that file and put it back, or enter the tags again",
				damaged);
	}

	@Override
	public void save(TagRegistry registry) throws IOException {
		Resource resource = newResource();
		// A copy, so the live registry keeps the resource it belongs to.
		resource.getContents().add(EcoreUtil.copy(registry));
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

	private Resource newResource() {
		ResourceSet resourceSet = new ResourceSetImpl();
		resourceSet.getPackageRegistry().put(TagsPackage.eNS_URI, TagsPackage.eINSTANCE);
		resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap()
				.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());
		return resourceSet.createResource(URI.createFileURI(file.toAbsolutePath().toString()));
	}
}
