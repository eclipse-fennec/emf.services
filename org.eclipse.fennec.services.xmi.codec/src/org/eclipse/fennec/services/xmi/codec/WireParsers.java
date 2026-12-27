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

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

import org.eclipse.emf.ecore.xmi.XMLDefaultHandler;
import org.eclipse.emf.ecore.xmi.XMLHelper;
import org.eclipse.emf.ecore.xmi.XMLLoad;
import org.eclipse.emf.ecore.xmi.XMLParserPool;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.XMLReader;

/**
 * The XML parsers of the wire, used more than once. Making one costs
 * several times what reading a small document does, and a value of a
 * stream is a small document.
 * <p>
 * EMF's own pool would keep a parser for good, and a parser never
 * forgets a name it has read. The names are the caller's choice, so that
 * would let a caller fill the heap one harmless document at a time. Here
 * a parser goes after {@link #MAX_BYTES_PER_PARSER}, and one whose
 * document was refused is never used again (EMF hands back only those
 * that read to the end).
 * <p>
 * Every parser is made with {@link #FEATURES}, which it keeps: it is
 * never reset, because a reset is what would take them away.
 */
final class WireParsers {

	/** What a parser may have read in all before it is let go. */
	static final long MAX_BYTES_PER_PARSER = 256 * 1024;

	/** How many are kept while nobody reads. */
	static final int MAX_IDLE = 32;

	/**
	 * Features that make the parser hostile to everything a wire document
	 * has no business containing. Without a DTD there is no external
	 * entity to dereference and no entity to expand recursively, so the
	 * first is the most effective switch here.
	 */
	static final Map<String, Boolean> FEATURES = Map.of(
			"http://apache.org/xml/features/disallow-doctype-decl", Boolean.TRUE,
			"http://xml.org/sax/features/external-general-entities", Boolean.FALSE,
			"http://xml.org/sax/features/external-parameter-entities", Boolean.FALSE,
			"http://apache.org/xml/features/nonvalidating/load-external-dtd", Boolean.FALSE,
			// JAXP's own processing limits as a second line of defence
			"http://javax.xml.XMLConstants/feature/secure-processing", Boolean.TRUE);

	/**
	 * The parser of the JDK has a limit of its own for nesting: none up to
	 * Java 23, 100 since. A broker that stored a document on one could not
	 * read it on the other. {@link GuardedResource} counts, on every one.
	 */
	private static final String ELEMENT_DEPTH = "http://www.oracle.com/xml/jaxp/properties/maxElementDepth";

	private static final WireParsers SHARED = new WireParsers();

	private record Used(SAXParser parser, long bytes) {
	}

	private final BlockingQueue<Used> idle = new ArrayBlockingQueue<>(MAX_IDLE);

	/** The parsers all reads of this bundle share. */
	static WireParsers shared() {
		return SHARED;
	}

	/** How many wait for the next document. */
	int idle() {
		return idle.size();
	}

	/** Parsers for documents this process wrote itself: made for one document and not kept. */
	static XMLParserPool unshared() {
		return new Handlers() {

			@Override
			public SAXParser get(Map<String, Boolean> features, Map<String, ?> properties, boolean useLexicalHandler)
					throws ParserConfigurationException, SAXException {
				return newParser();
			}

			@Override
			public void release(SAXParser parser, Map<String, Boolean> features, Map<String, ?> properties,
					boolean useLexicalHandler) {
				// not used again
			}
		};
	}

	private static SAXParser newParser() throws ParserConfigurationException, SAXException {
		SAXParser parser = SAXParserFactory.newInstance().newSAXParser();
		for (Map.Entry<String, Boolean> feature : FEATURES.entrySet()) {
			parser.getXMLReader().setFeature(feature.getKey(), feature.getValue());
		}
		try {
			parser.setProperty(ELEMENT_DEPTH, "0");
		} catch (SAXNotRecognizedException | SAXNotSupportedException otherParser) {
			// Not the parser of the JDK; it has no such limit.
		}
		return parser;
	}

	/** For one document, read from the stream this returns with {@link OneRead#in()}. */
	OneRead reading(InputStream in) {
		return new OneRead(in);
	}

	private abstract static class Handlers implements XMLParserPool {

		@Override
		public XMLDefaultHandler getDefaultHandler(XMLResource resource, XMLLoad load, XMLHelper helper,
				Map<?, ?> options) {
			return load.createDefaultHandler();
		}

		@Override
		public void releaseDefaultHandler(XMLDefaultHandler handler, Map<?, ?> options) {
			// made anew for each document: it is cheap, and holds the model
		}
	}

	/** The pool as one load sees it: it knows how much that load read. */
	final class OneRead extends Handlers {

		private final Counted counted;

		private long before;

		private OneRead(InputStream in) {
			this.counted = new Counted(in);
		}

		InputStream in() {
			return counted;
		}

		@Override
		public SAXParser get(Map<String, Boolean> features, Map<String, ?> properties, boolean useLexicalHandler)
				throws ParserConfigurationException, SAXException {
			Used used = idle.poll();
			if (used != null) {
				before = used.bytes();
				return used.parser();
			}
			return newParser();
		}

		@Override
		public void release(SAXParser parser, Map<String, Boolean> features, Map<String, ?> properties,
				boolean useLexicalHandler) {
			long bytes = before + counted.bytes;
			if (bytes >= MAX_BYTES_PER_PARSER || !forgetsTheDocument(parser)) {
				return;
			}
			idle.offer(new Used(parser, bytes));
		}

		/** The handler holds the resource, and with it the whole model that was read. */
		private boolean forgetsTheDocument(SAXParser parser) {
			try {
				XMLReader reader = parser.getXMLReader();
				reader.setContentHandler(null);
				reader.setDTDHandler(null);
				reader.setEntityResolver(null);
				reader.setErrorHandler(null);
				return true;
			} catch (SAXException unusable) {
				return false;
			}
		}

	}

	private static final class Counted extends FilterInputStream {

		private long bytes;

		Counted(InputStream in) {
			super(in);
		}

		@Override
		public int read() throws IOException {
			int b = super.read();
			if (b != -1) {
				bytes++;
			}
			return b;
		}

		@Override
		public int read(byte[] b, int off, int len) throws IOException {
			int read = super.read(b, off, len);
			if (read > 0) {
				bytes += read;
			}
			return read;
		}
	}
}
