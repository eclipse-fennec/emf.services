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

package org.eclipse.fennec.services.client.rest.internal;

import java.time.Duration;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.RemoteServiceRegistry;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.eclipse.fennec.services.common.RetryLaterException;
import org.eclipse.fennec.services.xmi.codec.XmiBundle;
import org.osgi.framework.BundleContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.propertytypes.ServiceDescription;

import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.client.Invocation;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * REST proxy that exposes {@link BrokerCatalog} as an OSGi service
 * but routes every call through the remote broker via HTTP+XMI.
 *
 * <p>4xx responses are not exceptions — the broker emits the
 * {@link Diagnostic} XMI in the body for both 2xx and 4xx, so we read
 * the entity ourselves rather than letting Jakarta Client throw a
 * generic {@code ClientErrorException}.
 */
@Component(
		configurationPid = RestTransport.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE,
		service = BrokerCatalog.class,
		property = "ddsr.broker.transport=rest")
@ServiceDescription("DDSR BrokerCatalog REST proxy")
public final class CatalogHttpProxy implements BrokerCatalog {

	private static final Logger LOG = Logger.getLogger(CatalogHttpProxy.class.getName());

	/**
	 * This part shares the transport's configuration, which is what makes
	 * it one per node (#397). The transport takes what changed; there is
	 * nothing to take here, and without this a new timeout would rebuild it.
	 */
	@Modified
	void modified() {
	}

	@Reference(name = "transport")
	private RestTransport tx;

	/** Where the packages a contract pins beside those of its slots are found (#466). */
	@Activate
	private BundleContext context;

	/**
	 * The requestor a governance call names.
	 *
	 * <p>Until #125 this fell back to {@code "anonymous"}, which meant
	 * the catalog recorded nothing about who changed it in the common
	 * case where a caller passed nothing. The fallback is now this
	 * client's own origin: a caller that knows better still wins, and a
	 * caller that does not is no longer anonymous by accident.
	 */
	private String requestorOr(String requestor) {
		return requestor != null && !requestor.isBlank() ? requestor : tx.originToken();
	}

	@Override
	public Diagnostic addCatalogEntry(ServiceInterface serviceInterface, String requestor) {
		// The payload models first (#256). The contract pins them already
		// (#359); a pin that is not the broker's stops it here.
		Optional<String> mismatch = PayloadModelPins.pin(serviceInterface,
				PayloadModelFetch.registeredIn(context), this::handInModel);
		if (mismatch.isPresent()) {
			Diagnostic refused = ServicesFactory.eINSTANCE.createDiagnostic();
			refused.setSeverity(DiagnosticSeverity.ERROR);
			refused.setMessage(mismatch.get());
			return refused;
		}
		Response r = tx.send("BrokerCatalog/addCatalogEntry",
				tx.target().path("catalog")
						.request(MediaType.APPLICATION_XML)
						.header("X-DDSR-Requestor", requestorOr(requestor)),
				request -> request.post(Entity.entity(serviceInterface, MediaType.APPLICATION_XML)));
		return readDiagnostic(r);
	}

	/**
	 * Hands one payload model to the broker (PUT /models).
	 *
	 * @return the broker's fingerprint of it, or empty when the broker
	 *         takes no models - one older than #256
	 */
	private Optional<String> handInModel(byte[] ecore) {
		Response r = tx.send("BrokerModels/handIn",
				tx.target().path("models").request(MediaType.TEXT_PLAIN),
				request -> request.put(Entity.entity(ecore, MediaType.APPLICATION_XML)));
		try {
			if (r.getStatus() == Response.Status.NOT_FOUND.getStatusCode()
					|| r.getStatus() == Response.Status.METHOD_NOT_ALLOWED.getStatusCode()) {
				LOG.fine("[DDSR-Client] the broker takes no payload models; the contract goes without pins");
				return Optional.empty();
			}
			requireNotLater(r);
			String body = r.readEntity(String.class);
			if (r.getStatus() / 100 != 2) {
				throw new IllegalStateException("the broker refused a payload model (" + r.getStatus() + "): " + body);
			}
			return Optional.of(body.trim());
		} finally {
			r.close();
		}
	}

	@Override
	public Diagnostic deprecateCatalogEntry(ServiceInterface serviceInterface, String requestor) {
		Response r = tx.send("BrokerCatalog/deprecateCatalogEntry",
				tx.target().path("catalog/{name}/deprecate")
						.resolveTemplate("name", serviceInterface.getName())
						.request(MediaType.APPLICATION_XML)
						.header("X-DDSR-Requestor", requestorOr(requestor)),
				request -> request.put(Entity.entity(serviceInterface, MediaType.APPLICATION_XML)));
		return readDiagnostic(r);
	}

	@Override
	public Diagnostic removeCatalogEntry(ServiceInterface serviceInterface, String requestor) {
		Response r = tx.send("BrokerCatalog/removeCatalogEntry",
				tx.target().path("catalog/{name}")
						.resolveTemplate("name", serviceInterface.getName())
						.request(MediaType.APPLICATION_XML)
						.header("X-DDSR-Requestor", requestorOr(requestor)),
				Invocation.Builder::delete);
		return readDiagnostic(r);
	}

	@Override
	public RemoteServiceRegistry getRegistry() {
		// One document with several roots: the registry first, then the
		// providers it names without containing (#174). Read as a bundle,
		// so the siblings share the registry's resource and its
		// references resolve instead of staying proxies.
		return registryOf(readDocument(tx.send("BrokerCatalog/getRegistry",
				tx.target().path("registry").request(MediaType.APPLICATION_XML), Invocation.Builder::get)));
	}

	/** The registry a /registry answer starts with; its siblings stay in its resource. */
	static RemoteServiceRegistry registryOf(XmiBundle bundle) {
		if (bundle.roots().isEmpty() || !(bundle.roots().get(0) instanceof RemoteServiceRegistry registry)) {
			throw new IllegalStateException("the broker's /registry answer does not start with a registry");
		}
		return registry;
	}

	@Override
	public Diagnostic snapshot() {
		// Not exposed over REST — snapshot is a server-side persistence
		// concern. Embedded callers use the in-process BrokerCatalog
		// instead.
		throw new UnsupportedOperationException("snapshot() is not available via REST proxy");
	}

	/**
	 * Read a {@link Diagnostic} body regardless of HTTP status — the
	 * broker emits one for 2xx and 4xx alike. Falls back to a
	 * synthesised diagnostic if the body is empty or unparsable.
	 *
	 * @throws RetryLaterException when the broker cannot answer yet and
	 *         says when to come back; that is no verdict on the request
	 */
	static Diagnostic readDiagnostic(Response r) {
		try {
			requireNotLater(r);
			if (r.hasEntity() && saysInWords(r)) {
				// The answer is a reason, not a document (#353): the
				// broker's own refusals — no route, unreadable body, a
				// missing argument — come as text, and the text is what
				// the caller needs to see.
				String reason = r.readEntity(String.class);
				return synth(r.getStatus(), reason == null || reason.isBlank()
						? "HTTP " + r.getStatus() + " with empty body"
						: reason.strip());
			}
			if (r.hasEntity()) {
				// Buffered so the body can be read a second time when the
				// first read fails. Without it the failure says only that
				// something was wrong, and the one thing that would say
				// what — the body — is gone with the stream.
				try {
					r.bufferEntity();
				} catch (RuntimeException notBufferable) {
					LOG.log(Level.FINE, "[DDSR-Client] response could not be buffered", notBufferable);
				}
				try {
					return r.readEntity(Diagnostic.class);
				} catch (Exception parseFail) {
					return synth(r.getStatus(), "could not parse Diagnostic body: " + parseFail.getMessage()
							+ " [HTTP " + r.getStatus() + ", " + r.getMediaType() + ", body: " + preview(r) + "]");
				}
			}
			if (r.getStatus() / 100 == 2) {
				return ok();
			}
			return synth(r.getStatus(), "HTTP " + r.getStatus() + " with empty body");
		} finally {
			r.close();
		}
	}

	/**
	 * Reads what the broker answered to a question for a document.
	 *
	 * @throws RetryLaterException when the broker cannot answer yet and
	 *         says when to come back
	 * @throws IllegalStateException when it answers anything but the document
	 */
	static XmiBundle readDocument(Response r) {
		try {
			requireNotLater(r);
			if (r.getStatus() / 100 != 2) {
				throw new IllegalStateException("the broker answered HTTP " + r.getStatus()
						+ (r.hasEntity() ? ": " + preview(r) : ""));
			}
			return r.readEntity(XmiBundle.class);
		} finally {
			r.close();
		}
	}

	/**
	 * A 503 that names a time to come back (#389). One without, or with a
	 * date instead of seconds, stays an ordinary refusal.
	 */
	private static void requireNotLater(Response r) {
		if (r.getStatus() != Response.Status.SERVICE_UNAVAILABLE.getStatusCode()) {
			return;
		}
		String after = r.getHeaderString(HttpHeaders.RETRY_AFTER);
		if (after != null && after.strip().matches("\\d{1,6}")) {
			throw new RetryLaterException("the broker cannot answer yet (503), it asks to come back after "
					+ after.strip() + " s", Duration.ofSeconds(Long.parseLong(after.strip())));
		}
	}

	/**
	 * The beginning of the body, for a failure message.
	 *
	 * <p>This goes into our own log and into the exception a caller sees
	 * — not back over HTTP. The parser's own message is deliberately not
	 * echoed to a remote caller (S7 in the codec), but the operator whose
	 * broker answered something unreadable has to be able to see what it
	 * was; "unparsable" alone has cost more than one debugging session.
	 */
	private static String preview(Response r) {
		try {
			String body = r.readEntity(String.class);
			if (body == null || body.isBlank()) {
				return "<empty>";
			}
			String flat = body.strip().replaceAll("\\s+", " ");
			return flat.length() <= 300 ? flat : flat.substring(0, 300) + "… (" + body.length() + " chars)";
		} catch (Exception unreadable) {
			return "<unreadable: " + unreadable.getMessage() + ">";
		}
	}

	/** Plain text: a reason rather than a Diagnostic document. */
	private static boolean saysInWords(Response r) {
		MediaType type = r.getMediaType();
		return type != null && "text".equalsIgnoreCase(type.getType())
				&& "plain".equalsIgnoreCase(type.getSubtype());
	}

	private static Diagnostic ok() {
		Diagnostic d = ServicesFactory.eINSTANCE.createDiagnostic();
		d.setSeverity(DiagnosticSeverity.OK);
		d.setSource("org.eclipse.fennec.services.client.rest");
		return d;
	}

	private static Diagnostic synth(int status, String message) {
		Diagnostic d = ServicesFactory.eINSTANCE.createDiagnostic();
		d.setSeverity(DiagnosticSeverity.ERROR);
		d.setSource("org.eclipse.fennec.services.client.rest");
		d.setMessage(message);
		d.setCode(status);
		return d;
	}
}
