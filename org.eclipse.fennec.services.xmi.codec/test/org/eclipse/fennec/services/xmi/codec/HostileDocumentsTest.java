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

package org.eclipse.fennec.services.xmi.codec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Whatever arrives, the codec either reads it or says that it cannot, with the
 * one exception a transport turns into a 400. An exception from inside EMF would
 * be a 500, as if the receiver were broken.
 */
class HostileDocumentsTest {

	private static final String HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
			+ "<xmi:XMI xmi:version=\"2.0\" xmlns:xmi=\"http://www.omg.org/XMI\""
			+ " xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\""
			+ " xmlns:services=\"http://eclipse.org/fennec/services/1.0\">";

	private static final List<String> PIECES = List.of("", "-1", "9223372036854775808", "NaN", "//@x",
			"/0/@operations.0", "/1/@implementations.x", "#//", "file:///etc/passwd#/", "http://127.0.0.1:1/x", "&amp;",
			"&#0;", "xsi:type", "xsi:nil=\"true\"", "services:", "services:Property", "services:FlavorKind", "<!--", "]]>",
			"rO0ABXA=", "[B", "\"", "\ud800", "(".repeat(2000));

	/** Each of these came out of EMF as another exception. */
	@ParameterizedTest
	@ValueSource(strings = {
			// a position in a reference that is no number
			"<services:RemoteServiceRegistry name=\"r\" implementations=\"/0/@implementations.x\"/>",
			// an enumeration where a class belongs
			"<services:FlavorKind/>",
			// an encoding without quotes
			"<?xml version=\"1.0\" encoding=UTF-8?><services:ServiceProvider/>" })
	void whatEmfTripsOverIsAMalformedDocument(String body) {
		String document = body.startsWith("<?xml") ? body : HEAD + body + "</xmi:XMI>";

		assertThatThrownBy(() -> read(document)).isInstanceOfSatisfying(XmiCodecException.class,
				refused -> assertThat(refused.reason()).isEqualTo(XmiCodecException.Reason.MALFORMED));
	}

	/** The target is there, in a package the receiver knows, and is something else. */
	@ParameterizedTest
	@ValueSource(strings = {
			"<services:RestExceptionBinding><exception href=\"http://eclipse.org/fennec/services/1.0#//Property\"/>"
					+ "</services:RestExceptionBinding>",
			"<services:ServiceImplementation><serviceInterfaces href=\"http://eclipse.org/fennec/services/1.0#//Property\"/>"
					+ "</services:ServiceImplementation>",
			"<services:ServiceImplementation serviceInterfaces=\"/1\"/><services:ServiceProvider/>" })
	void aReferenceToAnObjectOfAnotherTypeIsRefused(String body) {
		assertThatThrownBy(() -> read(HEAD + body + "</xmi:XMI>")).isInstanceOf(XmiCodecException.class);
	}

	/** The same documents each time, so that a failure can be repeated. */
	@Test
	void aDamagedDocumentIsReadOrRefusedAndNothingElse() throws IOException {
		Random random = new Random(440);
		List<String> valid = List.of(fixture("payment-impl.xmi"), fixture("secure-payment-impl.xmi"),
				fixture("property-values.xmi"));
		int read = 0;
		for (int i = 0; i < 4000; i++) {
			String document = valid.get(random.nextInt(valid.size()));
			for (int damage = random.nextInt(3); damage >= 0; damage--) {
				document = damaged(document, random);
			}
			try {
				read(document);
				read++;
			} catch (XmiCodecException refused) {
				// the answer meant for it
			} catch (IOException | RuntimeException unexpected) {
				fail("document " + i + ": " + document, unexpected);
			}
		}
		assertThat(read).as("some damage does not matter; all or nothing would test nothing").isBetween(200, 3800);
	}

	private static String damaged(String document, Random random) {
		if (document.isEmpty()) {
			return document;
		}
		int from = random.nextInt(document.length());
		int to = Math.min(document.length(), from + 1 + random.nextInt(20));
		String piece = PIECES.get(random.nextInt(PIECES.size()));
		String[] quoted = document.split("\"");
		return switch (random.nextInt(5)) {
		case 0 -> document.substring(0, from) + document.substring(to);
		case 1 -> document.substring(0, to) + document.substring(from);
		case 2 -> document.substring(0, from) + piece + document.substring(to);
		case 3 -> document.substring(0, from);
		default -> {
			if (quoted.length < 4) {
				yield document;
			}
			quoted[1 + 2 * random.nextInt((quoted.length - 1) / 2)] = piece;
			yield String.join("\"", quoted);
		}
		};
	}

	private static XmiBundle read(String document) throws IOException {
		return XmiCodec.readBundle(new ByteArrayInputStream(document.getBytes(StandardCharsets.UTF_8)), new WireSets());
	}

	private static String fixture(String name) throws IOException {
		for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
			Path file = dir.resolve("itest/fixtures/fingerprint").resolve(name);
			if (Files.exists(file)) {
				return Files.readString(file);
			}
		}
		throw new IllegalStateException(name + " not found");
	}
}
