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

package org.eclipse.fennec.services.broker.core.internal;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.fennec.emf.osgi.fingerprint.FingerprintService;
import org.eclipse.fennec.services.models.ModelDocument;
import org.eclipse.fennec.services.models.ModelSource;
import org.eclipse.fennec.services.models.ModelStore;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * The broker's own store of payload models (#256): what providers hand
 * in before they register the contracts that use them.
 *
 * <p>Kept by nsURI and fingerprint, and never changed: another version
 * of a package is another entry. The fingerprint is computed here over
 * the package the document defines, with the same scheme fennec EMF
 * generates into every package ({@code fp1}), so a pin written by a Java
 * provider from its generated package and one checked here agree.
 *
 * <p>Kept on disk beside the broker's snapshot (#376): the broker
 * restores its registrations after a restart, and a provider that stayed
 * connected was never withdrawn - it does not hand its models in again.
 * Each document is written once, as a file of its own under
 * {@code directory} (relative to the working directory, like
 * {@code ./broker-state.xmi}), beside the target first and then moved;
 * on activation the files are read back and their fingerprints computed
 * again. An empty directory keeps the models in memory only.
 */
@Component(service = { ModelSource.class, ModelStore.class }, property = ModelSource.PROPERTY + "=embedded")
@Designate(ocd = EmbeddedModelStore.Config.class)
public final class EmbeddedModelStore implements ModelStore {

	private static final Logger LOG = Logger.getLogger(EmbeddedModelStore.class.getName());

	static final String ORIGIN = "embedded";

	private static final String SUFFIX = ".ecore";

	@ObjectClassDefinition(name = "DDSR Embedded Model Store",
			description = "The broker's own store of the payload models providers hand in")
	public @interface Config {

		@AttributeDefinition(name = "Directory", required = false,
				description = "Where the handed-in models are kept across restarts, relative to the working "
						+ "directory like the broker's snapshot. Empty keeps them in memory only.")
		String directory() default "./broker-models";
	}

	private final Function<EPackage, String> fingerprints;

	/** Where the documents are kept; {@code null} = in memory only. */
	private final Path directory;

	/** nsURI, then fingerprint. */
	private final Map<String, Map<String, ModelDocument>> models = new ConcurrentHashMap<>();

	/** The version of each nsURI handed in last: what an unpinned question gets. */
	private final Map<String, String> latest = new ConcurrentHashMap<>();

	@Activate
	public EmbeddedModelStore(@Reference FingerprintService fingerprints, Config config) {
		this(ePackage -> fingerprints.fingerprint(ePackage),
				config.directory() == null || config.directory().isBlank() ? null : Paths.get(config.directory()));
	}

	/** In memory only. */
	EmbeddedModelStore(Function<EPackage, String> fingerprints) {
		this(fingerprints, null);
	}

	EmbeddedModelStore(Function<EPackage, String> fingerprints, Path directory) {
		this.fingerprints = fingerprints;
		this.directory = directory;
		restore();
	}

	/** Reads back what was kept, oldest first, so the latest stays the latest. */
	private void restore() {
		if (directory == null || !Files.isDirectory(directory)) {
			return;
		}
		List<Path> files;
		try (Stream<Path> listed = Files.list(directory)) {
			files = listed.filter(file -> file.getFileName().toString().endsWith(SUFFIX))
					.sorted(Comparator.comparing(EmbeddedModelStore::modified)).toList();
		} catch (IOException unreadable) {
			LOG.log(Level.WARNING, "[DDSR] payload models in " + directory + " could not be listed", unreadable);
			return;
		}
		for (Path file : files) {
			try {
				keep(Files.readAllBytes(file));
			} catch (IOException | RuntimeException unreadable) {
				LOG.log(Level.WARNING, "[DDSR] payload model " + file + " skipped: " + unreadable.getMessage());
			}
		}
		if (!files.isEmpty()) {
			LOG.info(() -> "[DDSR] payload models restored from " + directory + ": " + models.keySet());
		}
	}

	private static long modified(Path file) {
		try {
			return Files.getLastModifiedTime(file).toMillis();
		} catch (IOException gone) {
			return 0;
		}
	}

	@Override
	public ModelDocument store(byte[] ecore) {
		ModelDocument kept = keep(ecore);
		write(kept);
		return kept;
	}

	/**
	 * Writes a document that has no file yet, beside its file first and
	 * then moved, so a broker that stops meanwhile finds no file or a whole
	 * one. Failing to write is logged: the model still serves until the
	 * broker restarts, and the next hand-in tries again.
	 */
	private void write(ModelDocument document) {
		if (directory == null) {
			return;
		}
		Path file = directory.resolve(fileName(document) + SUFFIX);
		Path beside = directory.resolve(fileName(document) + SUFFIX + ".tmp");
		if (Files.isRegularFile(file)) {
			return;
		}
		try {
			Files.createDirectories(directory);
			Files.write(beside, document.ecore());
			Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException unwritable) {
			LOG.log(Level.WARNING, "[DDSR] payload model " + document.nsURI() + " not written to " + directory
					+ "; it is gone when the broker restarts", unwritable);
		}
	}

	/** One name per nsURI and fingerprint, safe on every file system. */
	private static String fileName(ModelDocument document) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256")
					.digest((document.nsURI() + "|" + document.fingerprint()).getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException missing) {
			throw new IllegalStateException("every JVM has SHA-256", missing);
		}
	}

	/** Keeps a document in memory; the one kept before when it is not new. */
	private ModelDocument keep(byte[] ecore) {
		EPackage ePackage = packageOf(ecore);
		String fingerprint = fingerprints.apply(ePackage);
		if (fingerprint == null || fingerprint.isBlank()) {
			throw new IllegalArgumentException("no fingerprint could be computed for " + ePackage.getNsURI());
		}
		ModelDocument document = new ModelDocument(ePackage.getNsURI(), fingerprint, ecore, ORIGIN);
		ModelDocument kept = models.computeIfAbsent(ePackage.getNsURI(), nsURI -> new ConcurrentHashMap<>())
				.putIfAbsent(fingerprint, document);
		latest.put(ePackage.getNsURI(), fingerprint);
		if (kept == null) {
			LOG.info(() -> "[DDSR] payload model " + ePackage.getNsURI() + " kept as " + fingerprint);
		}
		return kept != null ? kept : document;
	}

	@Override
	public Optional<ModelDocument> resolve(String nsURI, String fingerprint) {
		Map<String, ModelDocument> versions = nsURI == null ? null : models.get(nsURI);
		if (versions == null) {
			return Optional.empty();
		}
		String version = fingerprint != null ? fingerprint : latest.get(nsURI);
		return version == null ? Optional.empty() : Optional.ofNullable(versions.get(version));
	}

	/** The one package an Ecore document defines. */
	static EPackage packageOf(byte[] ecore) {
		if (ecore == null || ecore.length == 0) {
			throw new IllegalArgumentException("an empty document defines no package");
		}
		ResourceSet resources = new ResourceSetImpl();
		resources.getResourceFactoryRegistry().getExtensionToFactoryMap().put("*", new EcoreResourceFactoryImpl());
		Resource resource = resources.createResource(URI.createURI("model.ecore"));
		try {
			resource.load(new ByteArrayInputStream(ecore), Map.of());
		} catch (IOException | RuntimeException unreadable) {
			throw new IllegalArgumentException("not an Ecore document: " + unreadable.getMessage(), unreadable);
		}
		EObject root = resource.getContents().isEmpty() ? null : resource.getContents().get(0);
		if (!(root instanceof EPackage ePackage)) {
			throw new IllegalArgumentException("the document defines no package");
		}
		if (ePackage.getNsURI() == null || ePackage.getNsURI().isBlank()) {
			throw new IllegalArgumentException("the package " + ePackage.getName() + " names no nsURI");
		}
		return ePackage;
	}
}
