/**
 * Copyright (c) 2026 Data In Motion and others.
 * All rights reserved.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Data In Motion - initial API and implementation
 */
package org.eclipse.fennec.services.client.rest.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.annotation.Annotation;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.GenericType;
import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;

import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.ModelReference;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.common.RetryLaterException;
import org.junit.jupiter.api.Test;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;

/**
 * How the proxies turn an HTTP response into the Diagnostic the SDK
 * hands to the application (#56). Every path must close the response.
 */
class CatalogHttpProxyTest {

	/** A Response whose entity is either a Diagnostic, a parse failure, or absent. */
	private static final class StubResponse extends Response {
		private final int status;
		private final Object entity;
		private final boolean unreadable;
		private final MediaType mediaType;
		private String retryAfter;
		boolean closed;

		StubResponse(int status, Object entity, boolean unreadable) {
			this(status, entity, unreadable, MediaType.APPLICATION_XML_TYPE);
		}

		StubResponse(int status, Object entity, boolean unreadable, MediaType mediaType) {
			this.status = status;
			this.entity = entity;
			this.unreadable = unreadable;
			this.mediaType = mediaType;
		}

		@Override public int getStatus() { return status; }
		@Override public StatusType getStatusInfo() { return Status.fromStatusCode(status); }
		@Override public Object getEntity() { return entity; }
		@Override public boolean hasEntity() { return entity != null || unreadable; }
		@Override public void close() { closed = true; }

		@SuppressWarnings("unchecked")
		@Override
		public <T> T readEntity(Class<T> entityType) {
			if (unreadable) {
				throw new IllegalStateException("malformed or unacceptable XMI body");
			}
			return (T) entity;
		}

		@SuppressWarnings("unchecked")
		@Override public <T> T readEntity(GenericType<T> entityType) { return readEntity((Class<T>) entityType.getRawType()); }
		@Override public <T> T readEntity(Class<T> entityType, Annotation[] annotations) { return readEntity(entityType); }
		@Override public <T> T readEntity(GenericType<T> entityType, Annotation[] annotations) { return readEntity(entityType); }
		@Override public boolean bufferEntity() { return false; }
		@Override public MediaType getMediaType() { return mediaType; }
		@Override public Locale getLanguage() { return null; }
		@Override public int getLength() { return -1; }
		@Override public Set<String> getAllowedMethods() { return Set.of(); }
		@Override public Map<String, NewCookie> getCookies() { return Map.of(); }
		@Override public EntityTag getEntityTag() { return null; }
		@Override public Date getDate() { return null; }
		@Override public Date getLastModified() { return null; }
		@Override public URI getLocation() { return null; }
		@Override public Set<Link> getLinks() { return Set.of(); }
		@Override public boolean hasLink(String relation) { return false; }
		@Override public Link getLink(String relation) { return null; }
		@Override public Link.Builder getLinkBuilder(String relation) { return null; }
		@Override public MultivaluedMap<String, Object> getMetadata() { return new MultivaluedHashMap<>(); }
		@Override public MultivaluedMap<String, String> getStringHeaders() { return new MultivaluedHashMap<>(); }
		@Override public String getHeaderString(String name) {
			return "Retry-After".equalsIgnoreCase(name) ? retryAfter : null;
		}
	}

	private static Diagnostic diagnostic(DiagnosticSeverity severity, int code) {
		Diagnostic d = ServicesFactory.eINSTANCE.createDiagnostic();
		d.setSeverity(severity);
		d.setCode(code);
		return d;
	}

	@Test
	void aBrokerThatIsNotReadyYetIsNotARefusal() {
		StubResponse notYet = new StubResponse(503, null, false);
		notYet.retryAfter = "5";
		assertThatThrownBy(() -> CatalogHttpProxy.readDiagnostic(notYet)).isInstanceOfSatisfying(
				RetryLaterException.class, later -> {
					assertThat(later.after()).isEqualTo(Duration.ofSeconds(5));
					assertThat(RetryLaterException.pauseAfter(new IllegalStateException(later), 2_000, 30_000)
							.getAsLong()).isBetween(5_000L, 6_000L);
				});
		assertThat(notYet.closed).isTrue();

		StubResponse saysNothing = new StubResponse(503, null, false);
		assertThat(CatalogHttpProxy.readDiagnostic(saysNothing).getCode()).isEqualTo(503);
		StubResponse aDate = new StubResponse(503, null, false);
		aDate.retryAfter = "Wed, 21 Oct 2026 07:28:00 GMT";
		assertThat(CatalogHttpProxy.readDiagnostic(aDate).getCode()).isEqualTo(503);
	}

	@Test
	void aDiagnosticBodyIsReturnedAsIsWhateverTheStatus() {
		StubResponse notFound = new StubResponse(404, diagnostic(DiagnosticSeverity.ERROR, 212), false);
		Diagnostic d = CatalogHttpProxy.readDiagnostic(notFound);
		assertThat(d.getSeverity()).isEqualTo(DiagnosticSeverity.ERROR);
		assertThat(d.getCode()).as("the broker's code, not the HTTP status").isEqualTo(212);
		assertThat(notFound.closed).isTrue();
	}

	@Test
	void aSuccessWithoutABodyIsASyntheticOk() {
		StubResponse noContent = new StubResponse(204, null, false);
		Diagnostic d = CatalogHttpProxy.readDiagnostic(noContent);
		assertThat(d.getSeverity()).isEqualTo(DiagnosticSeverity.OK);
		assertThat(noContent.closed).isTrue();
	}

	@Test
	void aFailureWithoutABodyBecomesAnErrorCarryingTheHttpStatusAsCode() {
		StubResponse gatewayDown = new StubResponse(503, null, false);
		Diagnostic d = CatalogHttpProxy.readDiagnostic(gatewayDown);
		assertThat(d.getSeverity()).isEqualTo(DiagnosticSeverity.ERROR);
		assertThat(d.getCode()).isEqualTo(503);
		assertThat(d.getMessage()).contains("HTTP 503");
		assertThat(gatewayDown.closed).isTrue();
	}

	@Test
	void anUnparseableBodyBecomesAnErrorNamingTheParseFailure() {
		StubResponse garbage = new StubResponse(200, null, true);
		Diagnostic d = CatalogHttpProxy.readDiagnostic(garbage);
		assertThat(d.getSeverity()).as("a 200 with garbage is not a success").isEqualTo(DiagnosticSeverity.ERROR);
		assertThat(d.getMessage()).contains("could not parse Diagnostic body").contains("malformed");
		assertThat(garbage.closed).isTrue();
	}

	@Test
	void aReasonInWordsBecomesTheMessage() {
		StubResponse refused = new StubResponse(400,
				"the request body is not readable as what the contract declares: malformed or unacceptable request body",
				false, MediaType.TEXT_PLAIN_TYPE.withCharset("UTF-8"));
		Diagnostic d = CatalogHttpProxy.readDiagnostic(refused);
		assertThat(d.getSeverity()).isEqualTo(DiagnosticSeverity.ERROR);
		assertThat(d.getCode()).isEqualTo(400);
		assertThat(d.getMessage()).as("the broker's reason, not a parse failure of it")
				.startsWith("the request body is not readable")
				.doesNotContain("could not parse");
		assertThat(refused.closed).isTrue();
	}

	/** #466: the package is an EPackage service of this framework, and no slot names it. */
	@Test
	void aPinnedPackageOfThisFrameworkIsHandedInBeforeTheContract() throws Exception {
		String nsURI = "http://example.org/pinned-only/1.0";
		EPackage ePackage = EcoreFactory.eINSTANCE.createEPackage();
		ePackage.setName("pinned");
		ePackage.setNsPrefix("pinned");
		ePackage.setNsURI(nsURI);
		@SuppressWarnings("unchecked")
		ServiceReference<EPackage> reference = mock(ServiceReference.class);
		BundleContext context = mock(BundleContext.class);
		when(context.getServiceReferences(EPackage.class, "(emf.nsURI=" + nsURI + ")")).thenReturn(List.of(reference));
		when(context.getService(reference)).thenReturn(ePackage);
		ServiceInterface contract = ServicesFactory.eINSTANCE.createServiceInterface();
		contract.setName("Readings");
		ModelReference model = ServicesFactory.eINSTANCE.createModelReference();
		model.setNsURI(nsURI);
		model.setFingerprint("fp1:pinned");
		contract.getModels().add(model);
		List<String> requests = new CopyOnWriteArrayList<>();
		try (RealHttp http = new RealHttp()) {
			http.serve("/broker", exchange -> {
				String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
				requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath() + " "
						+ body.contains("nsURI=\"" + nsURI + "\""));
				boolean models = exchange.getRequestURI().getPath().endsWith("/models");
				byte[] answer = (models ? "fp1:pinned" : "taken").getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "text/plain");
				exchange.sendResponseHeaders(200, answer.length);
				exchange.getResponseBody().write(answer);
				exchange.close();
			});
			CatalogHttpProxy catalog = new CatalogHttpProxy();
			RealHttp.set(catalog, "tx", http.transport(Map.of()));
			RealHttp.set(catalog, "context", context);

			catalog.addCatalogEntry(contract, "me");
		}

		assertThat(requests).containsExactly("PUT /broker/models true", "POST /broker/catalog true");
	}
}
