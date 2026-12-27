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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceRegistration;

/**
 * Which registrations are supervised, and by which interval, in a file
 * beside the snapshot (#399).
 *
 * <p>The registrations survive a restart of the broker, so what their
 * providers promised has to survive with them: otherwise one that does
 * not come back is listed for good. Only the promise is kept, never the
 * last heartbeat — how long the broker itself was away says nothing about
 * a provider.
 */
final class SupervisedProviders {

	private static final Logger LOG = Logger.getLogger(SupervisedProviders.class.getName());

	private final Path file;

	/** What the file says, so that it is written only for a change. */
	private Map<String, Long> saved;

	SupervisedProviders(Path snapshot) {
		Path beside = snapshot.toAbsolutePath();
		String name = beside.getFileName().toString();
		this.file = beside.resolveSibling(name.replaceFirst("\\.xmi$", "") + "-liveness.properties");
		this.saved = read();
	}

	/** The interval promised for this registration before the restart, {@code null} if there is none. */
	Long intervalOf(ServiceRegistration registration) {
		return saved.get(keyOf(registration));
	}

	/**
	 * Keeps what is supervised now. A file that cannot be written costs the
	 * supervision after the next restart and nothing now, so it is said and
	 * tried again with the next change or sweep.
	 */
	void keep(Map<ServiceRegistration, Long> intervals) {
		Map<String, Long> now = new HashMap<>();
		intervals.forEach((registration, interval) -> now.put(keyOf(registration), interval));
		if (now.equals(saved)) {
			return;
		}
		Properties properties = new Properties();
		now.forEach((key, interval) -> properties.setProperty(key, Long.toString(interval)));
		try {
			StringWriter document = new StringWriter();
			properties.store(document, "Heartbeat intervals in seconds, by provider and implementation");
			KeptFile.write(file, document.toString().getBytes(StandardCharsets.UTF_8));
			saved = now;
		} catch (IOException failure) {
			LOG.log(Level.WARNING, "[DDSR] could not write " + file
					+ " — after a restart, providers that do not come back will stay listed", failure);
		}
	}

	private Map<String, Long> read() {
		Map<String, Long> read = new HashMap<>();
		if (!Files.isRegularFile(file)) {
			return read;
		}
		Properties properties = new Properties();
		try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			properties.load(in);
			for (String key : properties.stringPropertyNames()) {
				long interval = Long.parseLong(properties.getProperty(key));
				if (interval > 0) {
					read.put(key, interval);
				}
			}
		} catch (IOException | IllegalArgumentException unreadable) {
			LOG.log(Level.WARNING, "[DDSR] could not read " + file + ", kept as " + setAside()
					+ " — providers are supervised again with their next heartbeat", unreadable);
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

	/** Name and version of both: reference ids are new after a restart. */
	private static String keyOf(ServiceRegistration registration) {
		ServiceProvider provider = registration.getProvider();
		ServiceImplementation implementation = registration.getImplementation();
		return String.join("|",
				provider == null ? "" : Objects.toString(provider.getName(), ""),
				provider == null ? "" : Objects.toString(provider.getVersion(), ""),
				implementation == null ? "" : Objects.toString(implementation.getName(), ""),
				implementation == null ? "" : Objects.toString(implementation.getVersion(), ""));
	}
}
