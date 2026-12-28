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

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EFactory;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.PackageNotFoundException;
import org.eclipse.emf.ecore.xmi.XMLHelper;
import org.eclipse.emf.ecore.xmi.XMLLoad;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.eclipse.emf.ecore.xmi.impl.SAXXMIHandler;
import org.eclipse.emf.ecore.xmi.impl.XMIHelperImpl;
import org.eclipse.emf.ecore.xmi.impl.XMILoadImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * An XMI document somebody else wrote. EMF reads such a document as the
 * work of a colleague; here it is read as a claim:
 * <ul>
 *   <li>a namespace is the name of a registered package and nothing
 *       else: it loads no class, and neither it nor a schema location
 *       opens a document;</li>
 *   <li>elements may nest only so deep, because everything done with a
 *       model afterwards walks it recursively;</li>
 *   <li>a value that would have to be deserialised is refused, and a type
 *       defined in the document stands only for a Java class
 *       {@link OutsideTypes} knows;</li>
 *   <li>references by an identifier are looked up in an index made once,
 *       not by a walk over the document for each of them.</li>
 * </ul>
 */
class GuardedResource extends XMIResourceImpl {

	/** How deep a document from the wire may nest. Contracts and payloads stay below 30. */
	static final int MAX_DEPTH = 200;

	private final int maxDepth;

	/** Identifier attributes of the document, while it is being read; {@code null} otherwise. */
	private Map<String, EObject> identified;

	/** Whether every element is there, so that the index is complete. */
	private boolean indexed;

	private boolean atTheEnd;

	private boolean definesTypes;

	GuardedResource(URI uri, int maxDepth) {
		super(uri);
		this.maxDepth = maxDepth;
	}

	/** Reads the document with the parsers and limits meant for one from outside. */
	void loadGuarded(InputStream in) throws IOException {
		WireParsers.OneRead read = WireParsers.shared().reading(in);
		load(read.in(), Map.of(XMLResource.OPTION_PARSER_FEATURES, WireParsers.FEATURES,
				XMLResource.OPTION_USE_PARSER_POOL, read));
	}

	@Override
	public void doLoad(InputStream in, Map<?, ?> options) throws IOException {
		identified = new HashMap<>();
		indexed = false;
		atTheEnd = false;
		try {
			super.doLoad(in, options);
		} catch (XmiCodecException | UnreadBodyException refused) {
			throw refused;
		} catch (RuntimeException unfit) {
			// EMF expects a document of its own making and answers some
			// broken ones with whatever went wrong inside it. To a caller
			// it is a document that cannot be read, like any other. The
			// message may repeat a value, so only its kind is told.
			throw unreadable(unfit);
		} finally {
			identified = null;
		}
		if (definesTypes) {
			for (Iterator<EObject> all = EcoreUtil.getAllProperContents(this, false); all.hasNext();) {
				try {
					OutsideTypes.check(all.next());
				} catch (IllegalArgumentException refused) {
					throw new Resource.IOWrappedException(refused);
				} catch (RuntimeException unfit) {
					throw unreadable(unfit);
				}
			}
		}
	}

	private static IOException unreadable(RuntimeException unfit) {
		return new IOException("not a document of this model (" + unfit.getClass().getSimpleName() + ")");
	}

	@Override
	protected EObject getEObjectByID(String id) {
		if (identified == null) {
			return super.getEObjectByID(id);
		}
		EObject explicit = idToEObjectMap == null ? null : idToEObjectMap.get(id);
		if (explicit != null) {
			return explicit;
		}
		if (atTheEnd && !indexed) {
			identify();
		}
		// Before the end nothing is found, and EMF asks again there.
		return identified.get(id);
	}

	private void identify() {
		indexed = true;
		for (Iterator<EObject> all = EcoreUtil.getAllProperContents(this, false); all.hasNext();) {
			EObject element = all.next();
			String id = EcoreUtil.getID(element);
			if (id != null) {
				identified.putIfAbsent(id, element);
			}
		}
	}

	@Override
	protected XMLHelper createXMLHelper() {
		return new Helper(this);
	}

	@Override
	protected XMLLoad createXMLLoad() {
		return new Load(createXMLHelper());
	}

	@Override
	protected XMLLoad createXMLLoad(Map<?, ?> options) {
		return createXMLLoad();
	}

	private static final class Load extends XMILoadImpl {

		Load(XMLHelper helper) {
			super(helper);
		}

		@Override
		protected DefaultHandler makeDefaultHandler() {
			return new Handler((GuardedResource) resource, helper, options);
		}
	}

	private static final class Helper extends XMIHelperImpl {

		private final GuardedResource read;

		Helper(GuardedResource read) {
			super(read);
			this.read = read;
		}

		@Override
		public EObject createObject(EFactory eFactory, EClassifier type) {
			EObject defined = eFactory == null ? null : OutsideTypes.create(type);
			if (defined == null) {
				read.definesTypes |= type != null && type.getEPackage() == EcorePackage.eINSTANCE;
				return super.createObject(eFactory, type);
			}
			read.definesTypes = true;
			return defined;
		}

		@Override
		protected Object createFromString(EFactory eFactory, EDataType eDataType, String value) {
			if (OutsideTypes.neverRead(eDataType)) {
				throw new IllegalArgumentException("values of type " + eDataType.getName() + " are never read");
			}
			if (ArrayLiterals.isSerial(eDataType, value)) {
				return ArrayLiterals.read(eDataType, value);
			}
			return super.createFromString(eFactory, eDataType, value);
		}
	}

	private static final class Handler extends SAXXMIHandler {

		private final GuardedResource read;

		private int depth;

		Handler(GuardedResource read, XMLHelper helper, Map<?, ?> options) {
			super(read, helper, options);
			this.read = read;
		}

		@Override
		public void startElement(String uri, String localName, String name, Attributes attributes)
				throws SAXException {
			if (++depth > read.maxDepth) {
				throw new SAXException("elements nest deeper than " + read.maxDepth);
			}
			super.startElement(uri, localName, name, attributes);
		}

		@Override
		public void endElement(String uri, String localName, String name) {
			depth--;
			super.endElement(uri, localName, name);
		}

		@Override
		public void endDocument() {
			read.atTheEnd = true;
			super.endDocument();
		}

		@Override
		protected EPackage getPackageForURI(String uriString) {
			if (uriString == null) {
				return null;
			}
			EPackage ePackage = packageRegistry.getEPackage(uriString);
			if (ePackage == null || ePackage.eIsProxy()) {
				ePackage = handleMissingPackage(uriString);
			}
			if (ePackage == null) {
				error(new PackageNotFoundException(uriString, getLocation(), getLineNumber(), getColumnNumber()));
			}
			return ePackage;
		}

		@Override
		protected void handleXSISchemaLocation(String schemaLocations) {
			// says where a model could be fetched, and nothing is
		}

		@Override
		protected void handleXSINoNamespaceSchemaLocation(String schemaLocation) {
			// says where a model could be fetched, and nothing is
		}
	}
}
