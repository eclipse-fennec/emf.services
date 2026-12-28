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
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.common.util.BasicEList;
import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.URIHandler;
import org.eclipse.emf.ecore.resource.impl.URIHandlerImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.util.InternalEList;
import org.eclipse.emf.ecore.xmi.IllegalValueException;
import org.eclipse.emf.ecore.xmi.XMIResource;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.osgi.service.component.ComponentServiceObjects;


/**
 * Stateless XMI codec used by the JAX-RS message body reader/writer
 * pair (server + client side). The wire ResourceSet is obtained from
 * a {@link ComponentServiceObjects} so each call gets a fresh, fully
 * configured prototype instance from emf.osgi and is released back to
 * the framework on completion.
 * <p>
 * <b>Hardening (S3).</b> Every read path treats the incoming document as
 * untrusted:
 * <ul>
 *   <li>the parser rejects DTDs outright and refuses external entities,
 *       which closes XXE (file disclosure) and entity-expansion DoS
 *       ("billion laughs") — a legitimate DDSR wire document never has
 *       a DTD;</li>
 *   <li>no reference in the document is ever fetched. Cross-document
 *       {@code href}s stay unresolved proxies, so a caller-supplied URI
 *       cannot make us issue a request (SSRF);</li>
 *   <li>no class is loaded because the document names one, nesting is
 *       bounded, and values that would have to be deserialised are
 *       refused (see {@link GuardedResource}).</li>
 * </ul>
 * Leaving cross-document refs unresolved is not a behavioural loss: the
 * broker reads the catalog name from the proxy URI's last path segment
 * and the operation index from its {@code //@operations.N} fragment
 * <em>without</em> resolving (see {@code DdsrBrokerImpl.catalogNameOf}
 * and {@code resolveLiveOperation}, and ARCHITECTURE.md §2.4).
 * Same-document references are resolved by the parser at load time and
 * are unaffected.
 *
 * <h2>The encoding is a choice, not an assumption (#100)</h2>
 *
 * Every entry point takes a content type. XMI answers when nothing
 * else does, which is what every caller got before and still gets by
 * passing {@code null}; anything else is looked up in the
 * ResourceSet's factory registry, so an encoding is available exactly
 * when someone registered a {@code Resource.Factory} for it — EMF's
 * own mechanism, no abstraction of ours on top. A content type nobody
 * registered is refused rather than silently served as XMI: a provider
 * that declared one encoding and got another would be a wire bug that
 * only shows up at the far end.
 *
 * <p><b>The hardening moves with the format.</b> The size cap applies
 * to every read, whatever the encoding, and so does the refusal to
 * fetch anything a document points at — both are about what a body may
 * cost and reach, not about XML. The parser features are XML's own and
 * are set only for an XML resource. A new format brings its own
 * exposure and has to bring its own answer; dropping the XML
 * protections along with the XML is not the same as being safe.
 *
 * <p>The class name is now too narrow. It stays for the moment because
 * renaming it touches eighteen files for no behavioural gain, and the
 * bundle may move to emf.osgi anyway.
 */
public final class XmiCodec {

	private static final Logger LOG = Logger.getLogger(XmiCodec.class.getName());

	private static final URI WIRE_URI = URI.createURI("ddsr-wire.xmi");

	private XmiCodec() {
	}

	/**
	 * The wire document. Intra-document references are always positional
	 * ({@code /1}, {@code /0/@providers.0}) — never the value of an
	 * {@code iD} attribute. EMF's default picks the ID when the target has
	 * one ({@code ServiceReference.id}), which turned every event's
	 * {@code reference="<uuid>"} into something only EMF resolves; the
	 * TypeScript loader, like the wire format spec, knows paths only
	 * (WIRE_FORMAT.md, XMI conventions).
	 */
	static class WireResource extends GuardedResource {
		WireResource(URI uri) {
			super(uri, MAX_DEPTH);
		}

		/**
		 * EMF's ResourceImpl answers with {@code EcoreUtil.getID(eObject)}
		 * first — the iD attribute — and only then with the positional
		 * path. The wire wants the path, always.
		 */
		@Override
		public String getURIFragment(EObject eObject) {
			InternalEObject internalEObject = (InternalEObject) eObject;
			if (internalEObject.eDirectResource() == this) {
				return "/" + getURIFragmentRootSegment(eObject);
			}
			List<String> path = new ArrayList<>();
			boolean contained = false;
			for (InternalEObject container = internalEObject.eInternalContainer(); container != null;
					container = internalEObject.eInternalContainer()) {
				path.add(container.eURIFragmentSegment(internalEObject.eContainingFeature(), internalEObject));
				internalEObject = container;
				if (container.eDirectResource() == this) {
					contained = true;
					break;
				}
			}
			if (!contained) {
				return "/-1";
			}
			StringBuilder result = new StringBuilder("/").append(getURIFragmentRootSegment(internalEObject));
			for (int i = path.size() - 1; i >= 0; --i) {
				result.append('/').append(path.get(i));
			}
			return result.toString();
		}
	}

	/**
	 * The document being written. It lists its roots without becoming
	 * their resource, so that an object handed over to be written is not
	 * changed by it: it can be written again, and by several threads at
	 * once.
	 */
	private static final class WrittenResource extends WireResource {

		private final EList<EObject> roots;

		private final Map<EObject, Integer> positions = new IdentityHashMap<>();

		WrittenResource(URI uri, Collection<? extends EObject> roots) {
			super(uri);
			this.roots = new BasicEList<>(roots);
			for (int i = 0; i < this.roots.size(); i++) {
				positions.putIfAbsent(this.roots.get(i), i);
			}
		}

		@Override
		public EList<EObject> getContents() {
			// asked by the constructor of the superclass as well
			return roots == null ? super.getContents() : roots;
		}

		@Override
		public String getURIFragment(EObject eObject) {
			InternalEObject at = (InternalEObject) eObject;
			StringBuilder path = new StringBuilder();
			Integer position = positions.get(at);
			while (position == null) {
				InternalEObject container = at.eInternalContainer();
				if (container == null) {
					return "/-1";
				}
				path.insert(0, "/" + container.eURIFragmentSegment(at.eContainingFeature(), at));
				at = container;
				position = positions.get(at);
			}
			return "/" + (roots.size() > 1 ? position.toString() : "") + path;
		}
	}

	public static void write(OutputStream out, ComponentServiceObjects<ResourceSet> rsObjects, EObject... roots)
			throws IOException {
		write(out, rsObjects, Arrays.asList(roots));
	}

	public static void write(OutputStream out, ComponentServiceObjects<ResourceSet> rsObjects,
			Collection<? extends EObject> roots) throws IOException {
		write(out, rsObjects, null, roots);
	}

	/**
	 * Writes the roots in the encoding the content type names.
	 *
	 * <p>What is handed over is never changed. Roots that belong to nobody
	 * are written as they are; as soon as one of them has a resource or a
	 * container, all are written from one set of copies, so that they still
	 * refer to each other inside the document.
	 *
	 * @param contentType the encoding to write, or {@code null} for XMI
	 * @throws XmiCodecException when nothing is registered for that
	 *         content type — better than quietly writing XMI under
	 *         another name
	 */
	public static void write(OutputStream out, ComponentServiceObjects<ResourceSet> rsObjects,
			String contentType, Collection<? extends EObject> roots) throws IOException {
		boolean xml = contentType == null || contentType.isBlank() || isXml(contentType);
		// Another encoding asks each object for its resource, so it needs
		// one of its own; XMI can be written without.
		Collection<? extends EObject> written = !xml || roots.stream().anyMatch(XmiCodec::belongsToSomebody)
				? copiesOf(roots)
				: roots;
		ResourceSet rs = rsObjects.getService();
		try {
			if (xml) {
				Resource res = new WrittenResource(WIRE_URI, written);
				rs.getResources().add(res);
				res.save(out, Map.of(XMIResource.OPTION_ENCODING, "UTF-8"));
			} else {
				Resource res = wireResource(rs, contentType);
				rs.getResources().add(res);
				res.getContents().addAll(written);
				res.save(out, Map.of());
			}
		} finally {
			rsObjects.ungetService(rs);
		}
	}

	private static boolean belongsToSomebody(EObject root) {
		return root.eResource() != null || root.eContainer() != null;
	}

	/** One copier for all of them, and no reference is resolved on the way. */
	private static Collection<EObject> copiesOf(Collection<? extends EObject> roots) {
		EcoreUtil.Copier copier = new EcoreUtil.Copier(false);
		Collection<EObject> copies = copier.copyAll(roots);
		copier.copyReferences();
		return copies;
	}

	public static EObject read(InputStream in, ComponentServiceObjects<ResourceSet> rsObjects) throws IOException {
		return read(in, rsObjects, null);
	}

	/** Reads one root in the encoding the content type names; {@code null} is XMI. */
	public static EObject read(InputStream in, ComponentServiceObjects<ResourceSet> rsObjects, String contentType)
			throws IOException {
		return read(in, rsObjects, contentType, WireBody.MAX_BYTES);
	}

	/** The same, with the limit the caller is prepared to hold (#219). */
	public static EObject read(InputStream in, ComponentServiceObjects<ResourceSet> rsObjects, String contentType,
			long maxBytes) throws IOException {
		return readGuarded(in, rsObjects, contentType, maxBytes, res -> {
			if (res.getContents().isEmpty()) {
				throw new XmiCodecException(XmiCodecException.Reason.EMPTY, "XMI body is empty");
			}
			if (res.getContents().size() > 1) {
				throw new XmiCodecException(XmiCodecException.Reason.UNEXPECTED_ROOTS,
						"XMI body must contain exactly one root, got " + res.getContents().size());
			}
			EObject root = res.getContents().get(0);
			// Detach so the caller can attach the tree to its own resource
			// without it being yanked back when we release the wire RS.
			res.getContents().remove(root);
			return root;
		});
	}

	/**
	 * Read a (possibly multi-root) XMI document and return all roots as
	 * a detached {@link XmiBundle}. Used by the lookup endpoint and its
	 * REST proxy where the wire format is envelope + sibling roots.
	 * <p>
	 * Cross-document references are deliberately left unresolved — see
	 * the class comment on why that is safe and intended.
	 */
	public static XmiBundle readBundle(InputStream in, ComponentServiceObjects<ResourceSet> rsObjects)
			throws IOException {
		return readBundle(in, rsObjects, null);
	}

	/** Reads the envelope in the encoding the content type names; {@code null} is XMI. */
	public static XmiBundle readBundle(InputStream in, ComponentServiceObjects<ResourceSet> rsObjects,
			String contentType) throws IOException {
		return readBundle(in, rsObjects, contentType, WireBody.MAX_BYTES);
	}

	/**
	 * The same, for a caller that serves a contract and has said how
	 * large a document it is prepared to hold (#219). Every other guard
	 * stays as it is: the limit is the one thing a deployment may move.
	 *
	 * @param maxBytes the largest document accepted; anything not
	 *                 positive means {@link WireBody#MAX_BYTES}
	 */
	public static XmiBundle readBundle(InputStream in, ComponentServiceObjects<ResourceSet> rsObjects,
			String contentType, long maxBytes) throws IOException {
		return readGuarded(in, rsObjects, contentType, maxBytes, res -> {
			// Settles what a registered package or the document itself
			// answers. Any other reference stays a proxy — which is the
			// state the broker's rewiring logic expects.
			try {
				resolveKnown(res);
			} catch (ClassCastException | ArrayStoreException unfit) {
				LOG.warning(() -> "rejected wire body: a reference to an object of another type");
				throw new XmiCodecException(XmiCodecException.Reason.MALFORMED,
						"malformed or unacceptable request body");
			}
			List<EObject> roots = new ArrayList<>(res.getContents());
			res.getContents().clear();
			return new XmiBundle(roots);
		});
	}

	/**
	 * Resolves the references whose target is at hand: in the document, or
	 * in a package the resource set knows. Nothing else is asked for, so a
	 * document full of references to elsewhere costs no more than any
	 * other.
	 */
	private static void resolveKnown(Resource res) {
		ResourceSet rs = res.getResourceSet();
		Map<URI, Boolean> known = new HashMap<>();
		Predicate<Object> resolvable = target -> target instanceof InternalEObject proxy && proxy.eIsProxy()
				&& known.computeIfAbsent(proxy.eProxyURI().trimFragment(), document -> document.equals(res.getURI())
						|| rs.getPackageRegistry().getEPackage(document.toString()) != null);
		for (Iterator<EObject> all = EcoreUtil.getAllProperContents(res, false); all.hasNext();) {
			EObject object = all.next();
			for (EReference reference : object.eClass().getEAllReferences()) {
				if (reference.isContainer() || reference.isDerived() || !object.eIsSet(reference)) {
					continue;
				}
				Object value = object.eGet(reference, false);
				if (value instanceof InternalEList<?> several) {
					for (int i = 0; i < several.size(); i++) {
						if (resolvable.test(several.basicGet(i))) {
							several.get(i);
						}
					}
				} else if (resolvable.test(value)) {
					object.eGet(reference, true);
				}
			}
		}
	}

	/** What a read path does with the loaded resource before it is released. */
	private interface ResourceReader<T> {
		T read(Resource res) throws IOException;
	}

	/**
	 * Runs a read path with the untrusted-input guards in place: secure
	 * parser options for the load, and the deny-all URI handler installed
	 * for the <em>whole</em> operation.
	 * <p>
	 * The handler has to outlive the parse: proxy resolution happens after
	 * {@code load} returns, so guarding only the load would leave
	 * {@code EcoreUtil.resolveAll} free to fetch whatever the document
	 * points at.
	 */
	private static <T> T readGuarded(InputStream in, ComponentServiceObjects<ResourceSet> rsObjects,
			String contentType, long maxBytes, ResourceReader<T> reader) throws IOException {
		ResourceSet rs = rsObjects.getService();
		// Front of the list so it shadows the file:/http: handlers. The
		// ResourceSet is a prototype instance, but we still restore the
		// list so a pooled implementation cannot leak the handler into an
		// unrelated call.
		List<URIHandler> handlers = rs.getURIConverter().getURIHandlers();
		URIHandler denyAll = new DenyExternalAccess();
		handlers.add(0, denyAll);
		try {
			Resource res = wireResource(rs, contentType);
			rs.getResources().add(res);
			try {
				// Size cap (S7) sits here so every parse path is covered:
				// the resources that take a raw InputStream as well as the
				// ones that go through a MessageBodyReader.
				// The size cap covers every encoding; the parser features
				// are XML's own and would mean nothing to another format.
				InputStream body = WireBody.limited(in, maxBytes);
				if (res instanceof GuardedResource guarded) {
					guarded.loadGuarded(body);
				} else if (res instanceof XMLResource) {
					WireParsers.OneRead read = WireParsers.shared().reading(body);
					res.load(read.in(), Map.of(XMLResource.OPTION_PARSER_FEATURES, WireParsers.FEATURES,
							XMLResource.OPTION_USE_PARSER_POOL, read));
				} else {
					res.load(body, Map.of());
				}
			} catch (IOException parseError) {
				// Malformed or unacceptable XMI is a client problem — 400,
				// not 500. The parser message stays in the log: it can carry
				// local paths or the URI a rejected entity pointed at, and
				// echoing that back would hand an attacker a probing
				// oracle (S5).
				// Without the stack: a caller decides how often this is
				// written. And without a value that did not fit: what an
				// operation is called with may be a secret.
				LOG.log(Level.WARNING, () -> "rejected wire body: " + reasonOf(parseError));
				throw new XmiCodecException(XmiCodecException.Reason.MALFORMED,
						"malformed or unacceptable request body");
			}
			return reader.read(res);
		} finally {
			handlers.remove(denyAll);
			rsObjects.ungetService(rs);
		}
	}

	private static String reasonOf(IOException parseError) {
		Throwable reason = parseError instanceof Resource.IOWrappedException && parseError.getCause() != null
				? parseError.getCause()
				: parseError;
		if (reason instanceof IllegalValueException unfit) {
			return "a value that does not fit "
					+ (unfit.getFeature() == null ? "its attribute" : unfit.getFeature().getName()) + " at line "
					+ unfit.getLine() + ", column " + unfit.getColumn();
		}
		// It may repeat a piece of the document, which must not begin a line of the log.
		return reason.toString().replaceAll("\\p{Cc}", "_");
	}

	/**
	 * Whether this deployment can speak the named encoding.
	 *
	 * <p>Asked by the JAX-RS providers before they claim a media type.
	 * They are registered for the wildcard so a deployment that adds an
	 * encoding needs no new provider — but claiming a media type nobody
	 * registered would take it away from whoever could actually serve
	 * it, so the claim is made only when the answer is yes.
	 */
	public static boolean canDecode(ComponentServiceObjects<ResourceSet> rsObjects, String contentType) {
		if (contentType == null || contentType.isBlank() || isXml(contentType)
				|| MediaTypes.WILDCARD.equals(contentType)) {
			return true;
		}
		ResourceSet rs = rsObjects.getService();
		try {
			wireResource(rs, contentType);
			return true;
		} catch (XmiCodecException unsupported) {
			return false;
		} finally {
			rsObjects.ungetService(rs);
		}
	}

	/** Spellings this codec has to recognise without dragging in JAX-RS. */
	private static final class MediaTypes {
		static final String WILDCARD = "*/*";

		private MediaTypes() {
		}
	}

	/**
	 * The resource the wire document is read from or written to.
	 *
	 * <p>Nothing said, or XML said, means the hardened {@link
	 * WireResource} — the path-only fragments and the XMI behaviour
	 * every caller had before. Anything else is looked up in the
	 * ResourceSet's content-type registry, which is EMF's own mechanism
	 * and the reason this needs no serializer abstraction of its own: an
	 * encoding exists exactly when someone registered a factory for it.
	 *
	 * <p>An unregistered content type is refused. Falling back to XMI
	 * would be worse than failing: the body would be written under a
	 * name that does not describe it, and the mismatch would surface at
	 * the far end as a parse error with no clue where it came from.
	 */
	private static Resource wireResource(ResourceSet rs, String contentType) {
		if (contentType == null || contentType.isBlank() || isXml(contentType)) {
			return new WireResource(WIRE_URI);
		}
		Object registered = rs.getResourceFactoryRegistry().getContentTypeToFactoryMap().get(contentType);
		if (registered == null) {
			registered = Resource.Factory.Registry.INSTANCE.getContentTypeToFactoryMap().get(contentType);
		}
		// The registry map is Object-valued: EMF allows a descriptor that
		// creates the factory lazily as well as the factory itself.
		Resource.Factory factory = registered instanceof Resource.Factory ready ? ready
				: registered instanceof Resource.Factory.Descriptor descriptor ? descriptor.createFactory()
				: null;
		if (factory == null) {
			throw new XmiCodecException(XmiCodecException.Reason.MALFORMED,
					"no encoding is registered for content type '" + contentType + "'");
		}
		Resource res = factory.createResource(URI.createURI("ddsr-wire"));
		return res;
	}

	/** XML in any of its spellings, including the +xml suffix family. */
	private static boolean isXml(String contentType) {
		String type = contentType.toLowerCase(java.util.Locale.ROOT);
		int parameters = type.indexOf(';');
		if (parameters >= 0) {
			type = type.substring(0, parameters).trim();
		}
		return type.equals("application/xml") || type.equals("text/xml") || type.endsWith("+xml");
	}

	/**
	 * URI handler that claims every URI and then refuses to do any I/O.
	 * Installed only for the duration of a load, so the sole effect is
	 * that demand-loads triggered by proxy resolution fail — the wire
	 * document itself is read from the caller's stream and never goes
	 * through the URI converter.
	 */
	private static final class DenyExternalAccess extends URIHandlerImpl {

		@Override
		public boolean canHandle(URI uri) {
			return true;
		}

		@Override
		public InputStream createInputStream(URI uri, Map<?, ?> options) throws IOException {
			LOG.log(Level.FINE, () -> "refused to resolve external reference in an XMI body: " + uri);
			throw new IOException("external reference resolution is disabled");
		}

		@Override
		public OutputStream createOutputStream(URI uri, Map<?, ?> options) throws IOException {
			throw new IOException("external reference resolution is disabled");
		}

		@Override
		public boolean exists(URI uri, Map<?, ?> options) {
			return false;
		}
	}
}
