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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.fennec.emf.osgi.fingerprint.FingerprintService;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.eclipse.fennec.services.models.ModelDocument;
import org.eclipse.fennec.services.models.ModelSource;
import org.eclipse.fennec.services.models.ModelStore;
import org.eclipse.fennec.services.xmi.codec.ConfinedResourceSet;
import org.eclipse.fennec.services.xmi.codec.EcoreDocuments;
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
 *
 * <p>What it takes is limited by the broker ({@link #limitedBy}); when a
 * limit is reached, models no contract uses make room.
 */
@Component(service = { ModelSource.class, ModelStore.class, EmbeddedModelStore.class }, property = ModelSource.PROPERTY + "=embedded")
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

	/** One hand-in: who, and when it was last repeated. */
	private record HandedIn(ModelDocument document, long size, String owner, Instant at) {
	}

	/** Everything in {@link #models}, in the order it was handed in; its own lock. */
	private final Map<String, HandedIn> handedIn = new LinkedHashMap<>();

	private static final long SMALLEST = 4096;

	private static final Duration WAITS_FOR_ITS_CONTRACT = Duration.ofHours(1);

	private final SteadyClock clock;

	private BrokerLimits limits;

	private Supplier<ModelsInUse> inUse;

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
		this(fingerprints, directory, new SteadyClock());
	}

	EmbeddedModelStore(Function<EPackage, String> fingerprints, Path directory, SteadyClock clock) {
		this.clock = clock;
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
				ModelDocument kept = keep(documentOf(Files.readAllBytes(file)));
				// Whoever publishes again after the start needs time to do so.
				handedIn.put(ModelsInUse.key(kept.nsURI(), kept.fingerprint()), new HandedIn(kept, sizeOf(kept), null,
						clock.now()));
			} catch (IOException | RuntimeException unreadable) {
				skip(file, unreadable);
			}
		}
		if (!files.isEmpty()) {
			LOG.info(() -> "[DDSR] payload models restored from " + directory + ": " + models.keySet());
		}
	}

	/** Its contract is not lost with it: the provider hands the model in again when it registers. */
	private static void skip(Path file, Exception unreadable) {
		try {
			LOG.log(Level.WARNING, "[DDSR] payload model " + file + " cannot be read, kept as "
					+ KeptFile.setAside(file), unreadable);
		} catch (IOException stuck) {
			LOG.log(Level.WARNING, "[DDSR] payload model " + file + " cannot be read", unreadable);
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
		ModelDocument sent = documentOf(ecore);
		synchronized (handedIn) {
			String key = ModelsInUse.key(sent.nsURI(), sent.fingerprint());
			HandedIn before = handedIn.get(key);
			String owner = before == null ? callerKey() : before.owner();
			if (before == null) {
				makeRoom(sizeOf(sent), owner);
			}
			ModelDocument kept = keep(sent);
			// Last in the map is last handed in.
			handedIn.remove(key);
			handedIn.put(key, new HandedIn(kept, sizeOf(kept), owner, clock.now()));
			write(kept);
			return kept;
		}
	}

	/** Who hands in, for the limit per principal; {@code null} for nobody verified. */
	private static String callerKey() {
		Principal caller = CallPrincipal.current();
		return caller == null ? null : caller.getSubject() + " of " + caller.getIssuer();
	}

	/**
	 * What limits the store, from the broker: how much it takes, and which
	 * models the catalog needs. Without a broker nothing is limited.
	 */
	void limitedBy(BrokerLimits limits, Supplier<ModelsInUse> inUse) {
		synchronized (handedIn) {
			this.limits = limits;
			this.inUse = inUse;
		}
	}

	/** The broker that said the limits is gone. */
	void unlimited() {
		limitedBy(null, null);
	}

	private void makeRoom(long size, String owner) {
		if (limits == null || fits(size, owner)) {
			return;
		}
		dropUnused();
		if (!fits(size, null)) {
			throw new IllegalArgumentException("the store of payload models is full, it takes "
					+ limits.modelBytes() + " bytes (" + BrokerLimits.MODEL_BYTES + ")");
		}
		if (!fits(size, owner)) {
			throw new IllegalArgumentException(owner + " has handed in as many payload models as one principal may, "
					+ limits.modelBytesPerPrincipal() + " bytes (" + BrokerLimits.MODEL_BYTES_PER_PRINCIPAL + ")");
		}
	}

	private boolean fits(long size, String owner) {
		long all = 0;
		long owned = 0;
		for (HandedIn model : handedIn.values()) {
			all += model.size();
			owned += owner != null && owner.equals(model.owner()) ? model.size() : 0;
		}
		return all + size <= limits.modelBytes() && (owner == null || owned + size <= limits.modelBytesPerPrincipal());
	}

	/** A small document costs its file and its objects too. */
	private static long sizeOf(ModelDocument document) {
		return Math.max(document.ecore().length, SMALLEST);
	}

	/**
	 * Drops what no contract uses, directly or through another model. A
	 * model comes before its contract, so what was handed in a moment ago is
	 * waiting for it.
	 */
	private void dropUnused() {
		ModelsInUse used = inUse.get().with(handedIn.values().stream().map(HandedIn::document).toList());
		Instant recent = clock.now().minus(WAITS_FOR_ITS_CONTRACT);
		int before = handedIn.size();
		handedIn.values().removeIf(model -> {
			ModelDocument document = model.document();
			if (!model.at().isBefore(recent) || used.contains(document.nsURI(), document.fingerprint())) {
				return false;
			}
			forget(document);
			return true;
		});
		LOG.info(() -> "[DDSR] " + (before - handedIn.size()) + " payload model(s) no contract uses were dropped");
	}

	private void forget(ModelDocument document) {
		String nsURI = document.nsURI();
		Map<String, ModelDocument> versions = models.get(nsURI);
		versions.remove(document.fingerprint());
		if (versions.isEmpty()) {
			models.remove(nsURI);
			latest.remove(nsURI);
		} else if (document.fingerprint().equals(latest.get(nsURI))) {
			handedIn.values().stream().map(HandedIn::document)
					.filter(other -> other != document && other.nsURI().equals(nsURI))
					.reduce((earlier, later) -> later)
					.ifPresent(last -> latest.put(nsURI, last.fingerprint()));
		}
		if (directory != null) {
			Path file = fileOf(document);
			try {
				Files.deleteIfExists(file);
			} catch (IOException stuck) {
				LOG.log(Level.WARNING, "[DDSR] payload model " + file + " could not be deleted", stuck);
			}
		}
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
		Path file = fileOf(document);
		try {
			if (Files.isRegularFile(file)) {
				// The order of the files is the order of handing in.
				Files.setLastModifiedTime(file, FileTime.from(Instant.now()));
				return;
			}
			KeptFile.write(file, document.ecore());
		} catch (IOException unwritable) {
			LOG.log(Level.WARNING, "[DDSR] payload model " + document.nsURI() + " not written to " + directory
					+ "; it is gone when the broker restarts", unwritable);
		}
	}

	private Path fileOf(ModelDocument document) {
		return directory.resolve(fileName(document) + SUFFIX);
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

	private ModelDocument documentOf(byte[] ecore) {
		EPackage ePackage = packageOf(ecore);
		String fingerprint = fingerprints.apply(ePackage);
		if (fingerprint == null || fingerprint.isBlank()) {
			throw new IllegalArgumentException("no fingerprint could be computed for " + ePackage.getNsURI());
		}
		return new ModelDocument(ePackage.getNsURI(), fingerprint, ecore, ORIGIN);
	}

	/** Keeps a document in memory; the one kept before when it is not new. */
	private ModelDocument keep(ModelDocument document) {
		ModelDocument kept = models.computeIfAbsent(document.nsURI(), nsURI -> new ConcurrentHashMap<>())
				.putIfAbsent(document.fingerprint(), document);
		latest.put(document.nsURI(), document.fingerprint());
		if (kept == null) {
			LOG.info(() -> "[DDSR] payload model " + document.nsURI() + " kept as " + document.fingerprint());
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
		return EcoreDocuments.read(ecore, URI.createURI("model.ecore"), new ConfinedResourceSet());
	}
}
