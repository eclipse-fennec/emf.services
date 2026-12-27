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
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * How the broker writes a file it has to find again after a restart.
 *
 * <p>The document is complete in memory before a file is touched, goes
 * into a file beside the target, is forced to the disk and then takes the
 * target's name in one step. Whoever reads the target, a broker starting
 * after a crash above all, finds the document before the change or the one
 * after it, never a part of one.
 */
final class KeptFile {

	private static final Logger LOG = Logger.getLogger(KeptFile.class.getName());

	private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

	private KeptFile() {
		// no instances
	}

	/** Replaces the file by this content, completely or not at all. */
	static void write(Path file, byte[] content) throws IOException {
		Path target = Files.isSymbolicLink(file) ? file.toRealPath() : file.toAbsolutePath();
		Files.createDirectories(target.getParent());
		Path beside = target.resolveSibling(target.getFileName() + ".tmp");
		try (FileChannel out = FileChannel.open(beside, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
				StandardOpenOption.TRUNCATE_EXISTING)) {
			ByteBuffer rest = ByteBuffer.wrap(content);
			while (rest.hasRemaining()) {
				out.write(rest);
			}
			out.force(true);
		}
		Files.move(beside, target, StandardCopyOption.ATOMIC_MOVE);
		forceDirectory(target.getParent());
	}

	/** The new name is on the disk only with its directory; not every system can open one. */
	private static void forceDirectory(Path directory) {
		try (FileChannel names = FileChannel.open(directory, StandardOpenOption.READ)) {
			names.force(true);
		} catch (IOException notHere) {
			LOG.log(Level.FINE, "[DDSR] the directory " + directory + " cannot be forced to disk", notHere);
		}
	}

	/**
	 * Gives a file that cannot be read another name, so that the next write
	 * does not replace what may still be saved by hand.
	 *
	 * @return the new name, {@code <file>.unreadable-<timestamp>}
	 */
	static Path setAside(Path file) throws IOException {
		Path target = file.toAbsolutePath();
		return Files.move(target, target.resolveSibling(
				target.getFileName() + ".unreadable-" + LocalDateTime.now().format(TIMESTAMP)));
	}
}
