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
import java.io.Reader;
import java.io.StringWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceRegistration;
import org.eclipse.fennec.services.ServicesFactory;

/**
 * Who owns what the broker keeps, in a file beside the snapshot.
 *
 * <p>The registrations survive a restart, so whose they are has to
 * survive with them; the model keeps the principal at runtime only. It is
 * written before the snapshot that needs it, and only when an owner is new
 * or another one: a broker that stops in between knows an owner of
 * something that does not exist, which is harmless, and never the other
 * way round.
 *
 * <p>A registration that was made without a verified caller has no owner
 * and is not in here. Guarded by the broker's lock.
 */
final class Owners {

	private static final Logger LOG = Logger.getLogger(Owners.class.getName());

	private static final String SUBJECT = ".subject";

	private static final String ISSUER = ".issuer";

	private static final String CONTRACT = "contract|";

	/** Subject and issuer; roles are the token's and change with it. */
	private record Owner(String subject, String issuer) {
	}

	private final Path file;

	/** The owner of everything in the registry now. */
	private final Map<String, Owner> current;

	/** What the last snapshot needs; the file has at least this. */
	private Map<String, Owner> saved;

	/** What the file says. */
	private Map<String, Owner> written;

	Owners(Path snapshot) {
		Path beside = snapshot.toAbsolutePath();
		this.file = beside.resolveSibling(
				beside.getFileName().toString().replaceFirst("\\.xmi$", "") + "-owners.properties");
		this.written = read();
		this.saved = written;
		this.current = new HashMap<>(written);
	}

	/** Of a registration, live or parked. Name and version of both: reference ids are new after a restart. */
	static String keyOf(ServiceProvider provider, ServiceImplementation implementation) {
		return providerKey(provider.getName()) + key(provider.getVersion(), implementation.getName(),
				implementation.getVersion());
	}

	static String keyOf(ServiceRegistration registration) {
		return keyOf(registration.getProvider(), registration.getImplementation());
	}

	/** Of a contract in the catalog, by its address. */
	static String contractKey(String name, String fingerprint) {
		return CONTRACT + key(name, fingerprint);
	}

	/** How many contracts of the catalog this principal added. */
	long contractsOf(Principal principal) {
		Owner owner = new Owner(principal.getSubject(), principal.getIssuer());
		return current.entrySet().stream()
				.filter(entry -> entry.getKey().startsWith(CONTRACT) && entry.getValue().equals(owner)).count();
	}

	/** Whether there is anything to look at after a start. */
	boolean isEmpty() {
		return current.isEmpty();
	}

	private static String providerKey(String name) {
		return "service|" + key(name) + "|";
	}

	/** Encoded, so that no name can be read as two. */
	private static String key(String... parts) {
		return Stream.of(parts)
				.map(part -> URLEncoder.encode(Objects.toString(part, ""), StandardCharsets.UTF_8))
				.collect(Collectors.joining("|"));
	}

	/** The owner, or {@code null}: nobody was verified when it came. */
	Principal of(String key) {
		return principal(current.get(key));
	}

	/** Everybody who holds something of a provider of this name, in any version. */
	List<Principal> ofProvider(String name) {
		String prefix = providerKey(name);
		List<Principal> owners = new ArrayList<>();
		current.forEach((key, owner) -> {
			if (key.startsWith(prefix)) {
				owners.add(principal(owner));
			}
		});
		return owners;
	}

	private static Principal principal(Owner owner) {
		if (owner == null) {
			return null;
		}
		Principal principal = ServicesFactory.eINSTANCE.createPrincipal();
		principal.setSubject(owner.subject());
		principal.setIssuer(owner.issuer());
		return principal;
	}

	/** Says whose this is from now on; {@code null} for nobody's, or because it goes. */
	void set(String key, Principal principal, Change change) {
		Owner before = principal == null || principal.getSubject() == null ? current.remove(key)
				: current.put(key, new Owner(principal.getSubject(), principal.getIssuer()));
		change.undo(() -> {
			if (before == null) {
				current.remove(key);
			} else {
				current.put(key, before);
			}
		});
	}

	/** A parked registration that cannot come back has no owner either. */
	void forget(String key) {
		current.remove(key);
	}

	/** After a start: what the snapshot does not have needs no owner. */
	void retain(Set<String> keys) {
		current.keySet().retainAll(keys);
	}

	/**
	 * Before a snapshot is written: whatever it holds has its owner on the
	 * disk. What the last one held stays, it is the one that counts if the
	 * next is not written.
	 */
	void beforeSnapshot() throws IOException {
		if (written.entrySet().containsAll(current.entrySet())) {
			return;
		}
		Map<String, Owner> both = new HashMap<>(saved);
		both.putAll(current);
		Properties properties = new Properties();
		both.forEach((key, owner) -> {
			properties.setProperty(key + SUBJECT, owner.subject());
			if (owner.issuer() != null) {
				properties.setProperty(key + ISSUER, owner.issuer());
			}
		});
		StringWriter document = new StringWriter();
		properties.store(document, "Who registered what is in the snapshot");
		KeptFile.write(file, document.toString().getBytes(StandardCharsets.UTF_8));
		written = both;
	}

	/** The snapshot is written, the one before does not count any more. */
	void afterSnapshot() {
		saved = Map.copyOf(current);
	}

	private Map<String, Owner> read() {
		Map<String, Owner> read = new HashMap<>();
		if (!Files.isRegularFile(file)) {
			return read;
		}
		Properties properties = new Properties();
		try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			properties.load(in);
			for (String name : properties.stringPropertyNames()) {
				if (name.endsWith(SUBJECT)) {
					String key = name.substring(0, name.length() - SUBJECT.length());
					read.put(key, new Owner(properties.getProperty(name), properties.getProperty(key + ISSUER)));
				}
			}
		} catch (IOException | IllegalArgumentException unreadable) {
			LOG.log(Level.SEVERE, "[DDSR] could not read " + file + ", kept as " + setAside()
					+ " — the restored registrations belong to nobody until they are published again", unreadable);
			read.clear();
		}
		return read;
	}

	private Path setAside() {
		try {
			return KeptFile.setAside(file);
		} catch (IOException stuck) {
			LOG.log(Level.WARNING, "[DDSR] could not rename " + file, stuck);
			return file;
		}
	}
}
