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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.fennec.services.ApiKeyLocation;
import org.eclipse.fennec.services.ApiKeyScheme;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.ServiceInvocation;
import org.eclipse.fennec.services.ServiceInvocationResult;
import org.eclipse.fennec.services.ServiceException;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceInvocationResult;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServiceOperationFlavor;
import org.eclipse.fennec.services.client.DdsrException;
import org.eclipse.fennec.services.client.DdsrServiceException;
import org.eclipse.fennec.services.client.ServiceInvoker;
import org.eclipse.fennec.services.client.ServiceLocator;
import org.eclipse.fennec.services.cloudevents.CloudEventCodec;
import org.eclipse.fennec.services.cloudevents.CloudEvents;
import org.eclipse.fennec.services.common.ClientOrigin;
import org.eclipse.fennec.services.common.DeclaredErrors;
import org.eclipse.fennec.services.common.ProviderTokens;
import org.eclipse.fennec.services.common.ProviderTokens.NoTokenException;
import org.eclipse.fennec.services.common.SecurityRequirements;
import org.eclipse.fennec.services.flavor.rest.RestErrors;
import org.eclipse.fennec.services.flavor.rest.RestPlacement;
import org.eclipse.fennec.services.flavor.rest.RestStreams;
import org.eclipse.fennec.services.invocation.JavaValues;
import org.eclipse.fennec.services.invocation.Flows;
import org.eclipse.fennec.services.invocation.Invocations;
import org.eclipse.fennec.services.invocation.ResultDocument;
import org.eclipse.fennec.services.telemetry.CallSpan;
import org.eclipse.fennec.services.telemetry.CallTracer;
import org.eclipse.fennec.services.telemetry.TraceCarrier;
import org.eclipse.fennec.services.xmi.codec.XmiBundle;
import org.eclipse.fennec.services.xmi.codec.XmiCodec;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.propertytypes.ServiceDescription;

import io.cloudevents.model.ce.CloudEvent;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.client.Invocation;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * REST-flavor implementation of {@link ServiceInvoker}.
 *
 * <p><b>Where an argument travels is the provider's statement.</b>
 * {@link RestPlacement} holds that rule — it is the same one the
 * provider side reads the values back with, so the two cannot develop
 * their own reading of a flavor. This class only turns the placement
 * into an HTTP request.
 *
 * <p>Response handling: {@code application/xml} bodies are parsed as
 * {@link EObject}; everything else comes back as {@code String}.
 * Empty bodies return {@code null}.
 */
@Component(
		configurationPid = RestTransport.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE,
		service = ServiceInvoker.class,
		// Two properties, two different questions. The transport one says
		// which broker this talks to; the flavor one says how it calls a
		// service, and that is what the proxy factory picks by.
		property = { "ddsr.broker.transport=rest", ServiceInvoker.FLAVOR_PROPERTY + "=REST" })
@ServiceDescription("DDSR REST-flavor reflective service invoker")
public final class RestServiceInvoker implements ServiceInvoker {

	private static final Logger LOG = Logger.getLogger(RestServiceInvoker.class.getName());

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

	private final SseValues.Streams streams = new SseValues.Streams();

	@Deactivate
	void deactivate() {
		streams.close();
	}

	/**
	 * Whoever is watching calls, if anyone is (#126). Optional and
	 * dynamic: a deployment without telemetry installs nothing and this
	 * invoker notices nothing.
	 */
	private final AtomicReference<CallTracer> tracer = new AtomicReference<>();

	@Reference(name = "tracer", cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC)
	void setTracer(CallTracer tracer) {
		this.tracer.set(tracer);
	}

	void unsetTracer(CallTracer tracer) {
		// Only the one that is bound: a replacement is set before the one
		// it replaces is unset.
		this.tracer.compareAndSet(tracer, null);
	}

	private CallTracer tracer() {
		CallTracer bound = tracer.get();
		return bound == null ? CallTracer.NONE : bound;
	}

	@Override
	public Object invoke(ServiceLocator locator, String operationName, Map<String, Object> args) {
		Call call = prepare(locator, operationName, args, null);
		Response response;
		try (CallSpan span = tracer().calling(call.subject(), TraceCarrier.over(call.headers()))) {
			span.attribute("rpc.system", "fennec.services")
					.attribute("rpc.method", operationName)
					.attribute("server.address", call.url())
					.attribute("fennec.flavor", "REST")
					.attribute(ClientOrigin.ATTRIBUTE, tx.originToken());
			try {
				response = call.send();
			} catch (ProcessingException unreachable) {
				// Connect refused, connect/read timeout, reset: the provider is
				// registered but not answering. A transport failure, so the proxy
				// rebinds (#59); it repeats the call only where that is harmless.
				DdsrException failed = RestFailures.unanswered("invoking " + operationName + " at " + call.url(),
						call.method(), unreachable);
				span.failed(failed);
				throw failed;
			}
			span.attribute("http.response.status_code", String.valueOf(response.getStatus()));
			checkCorrelation(call.envelope(), response, operationName);
			return readResponse(response, call.operationFlavor());
		}
	}

	/** A stream comes back as Server-Sent Events (#252). */
	@Override
	public boolean carriesStreams() {
		return true;
	}

	/**
	 * A call whose return value is a stream: sent when the stream has a
	 * subscriber, answered as Server-Sent Events, every value the
	 * document a messaging answer would carry ({@link RestStreams}).
	 */
	@Override
	public Flow.Publisher<Object> invokeStream(ServiceLocator locator, String operationName,
			Map<String, Object> args) {
		Call call;
		try {
			call = prepare(locator, operationName, args, RestStreams.MEDIA_TYPE);
		} catch (RuntimeException unsendable) {
			return Flows.failed(unsendable);
		}
		ServiceOperation operation = call.operationFlavor().getOperation();
		SseValues.Decoder decoder = new SseValues.Decoder() {

			@Override
			public Object value(String message) throws Exception {
				ServiceInvocationResult result = resultOf(message, operationName);
				if (result.getDiagnostic() != null) {
					throw failureOf(operation, result.getDiagnostic(), operationName);
				}
				return Invocations.asDeclared(Invocations.valueOf(result), operation.getReturnValue());
			}

			@Override
			public RuntimeException failure(String message) throws Exception {
				ServiceInvocationResult result = resultOf(message, operationName);
				return result.getDiagnostic() == null
						? new DdsrException("the stream of " + operationName + " failed without saying why")
						: failureOf(operation, result.getDiagnostic(), operationName);
			}
		};
		return new SseValues(operationName, streams, tx.maxBodyBytes(), () -> {
			Response response;
			try {
				response = call.send();
			} catch (ProcessingException unreachable) {
				throw RestFailures.unanswered("invoking " + operationName + " at " + call.url(), call.method(),
						unreachable);
			}
			if (response.getStatus() / 100 != 2) {
				// The same failure a single answer would be: a declared
				// error by its status, otherwise the status and the body.
				readResponse(response, call.operationFlavor());
				throw new DdsrException(operationName + " answered with no stream: HTTP " + response.getStatus());
			}
			return new SseValues.Opened(response.readEntity(InputStream.class), response::close);
		}, decoder);
	}

	/** The result a value's CloudEvents message carries, read in the encoding the message names. */
	private ServiceInvocationResult resultOf(String message, String operationName) throws IOException {
		CloudEventCodec.Message read = CloudEventCodec.readStructured(message.getBytes(StandardCharsets.UTF_8));
		if (read.data() == null) {
			throw new DdsrException("a value of the stream of " + operationName + " carried no document");
		}
		XmiBundle bundle = XmiCodec.readBundle(new ByteArrayInputStream(read.data()), tx.resourceSets(),
				read.attributes().getDatacontenttype(), tx.maxBodyBytes());
		for (EObject root : bundle.roots()) {
			if (root instanceof ServiceInvocationResult result) {
				return result;
			}
		}
		throw new DdsrException("a value of the stream of " + operationName + " carried no result");
	}

	/**
	 * What a failing value of a stream is to the caller: the declared
	 * error of its code, or a failure nobody announced — the rule the
	 * messaging invoker applies to the same document.
	 */
	static DdsrException failureOf(ServiceOperation operation, Diagnostic diagnostic, String operationName) {
		Optional<ServiceException> declared = DeclaredErrors.byCode(operation, diagnostic.getCode());
		if (declared.isPresent()) {
			return new DdsrServiceException(diagnostic.getMessage() == null
					? declared.get().getName() : diagnostic.getMessage(), declared.get(), diagnostic);
		}
		return new DdsrException(operationName + " failed: " + diagnostic.getMessage());
	}

	/** Everything a call needs before it is sent, the same for a single answer and a stream. */
	private record Call(String url, String subject, CloudEvent envelope, Map<String, String> headers,
			RestOperationFlavor operationFlavor, WebTarget target, HttpMethod method, RestPlacement placement,
			String accept, String contentType, ApiKey apiKey) {

		Response send() {
			return RestServiceInvoker.send(target, method, placement, accept, contentType, headers, apiKey);
		}
	}

	/** An API key and where it travels (#299). */
	record ApiKey(ApiKeyLocation in, String name, String value) {
	}

	/**
	 * @param accept what the answer is asked for in; {@code null} for the
	 *        first type the flavor produces, XMI otherwise
	 */
	private Call prepare(ServiceLocator locator, String operationName, Map<String, Object> args, String accept) {
		if (locator == null || operationName == null) {
			throw new DdsrException("locator and operationName must not be null");
		}
		RestFlavor rf = locator.restFlavor().orElseThrow(
				() -> new DdsrException("service does not expose a REST flavor"));
		RestOperationFlavor op = findOperationFlavor(rf, operationName);
		if (op == null) {
			throw new DdsrException("operation '" + operationName + "' has no REST flavor on this service");
		}
		String url = tx.addressOf(rf, locator.endpointFor(operationName).orElseThrow(
				() -> new DdsrException("cannot build URL for '" + operationName + "' — RestFlavor.host is missing")));

		Map<String, Object> safeArgs = args != null ? args : Map.of();
		WebTarget target = tx.targetFor(url);

		// Accept header reflects what the OperationFlavor advertises;
		// xml fallback covers the broker's own catalog/registry/etc.
		if (accept == null) {
			accept = !op.getProduces().isEmpty()
					? op.getProduces().get(0)
					: MediaType.APPLICATION_XML;
		}

		// What the body is written AS, which is a different question from
		// what we accept back (#100): consumes is the provider's statement
		// about its input, produces about its output, and an operation may
		// well take protobuf and answer XML.
		String contentType = !op.getConsumes().isEmpty()
				? op.getConsumes().get(0)
				: MediaType.APPLICATION_XML;

		HttpMethod method = op.getMethod() != null ? op.getMethod() : HttpMethod.GET;
		// Binary mode (#101): the attributes ride as ce-* headers and the
		// body stays exactly the payload it was. That is why this is
		// additive over HTTP and breaking nowhere — a provider that does
		// not read the headers reads the same request it always did.
		CloudEvent envelope = CloudEvents.newEnvelope(CloudEvents.TYPE_INVOKE,
				tx.originReference(), null);
		String subject = subjectOf(op, operationName);
		envelope.setSubject(subject);
		// Where the arguments travel, decided before the headers are
		// written: a call whose body is a model object says what schema
		// that body adheres to (dataschema), the way a call over a
		// messaging broker does. One without a body says nothing — query
		// parameters have no schema to name.
		RestPlacement placement = RestPlacement.of(op, asWritten(op, safeArgs));
		if (placement.body().orElse(null) instanceof EObject body) {
			CloudEvents.describing(envelope, body);
		}

		// The envelope's headers and the trace context share one map, and
		// the trace context is written into it by the span — after the
		// span exists, because what travels must name THIS call. Native
		// `traceparent` rather than a ce- attribute: over HTTP that is
		// the header every instrumented server already extracts.
		Map<String, String> headers = new LinkedHashMap<>(CloudEventCodec.toHeaders(envelope));
		// What the broker serves itself gets the broker's token, from the
		// transport, by address; everything else is a provider.
		String bearer = tx.isBroker(url) ? null : bearerFor(rf, op);
		ApiKey apiKey = null;
		if (bearer != null) {
			headers.put(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
		} else {
			apiKey = apiKeyFor(rf, op, operationName, url);
		}
		return new Call(url, subject, envelope, headers, op, target, method, placement, accept, contentType, apiKey);
	}

	/**
	 * What the call is about: the contract and the operation, which is
	 * what a reader of the attribute wants and what a trace can group
	 * by. Falls back to the operation name when the flavor's operation
	 * is not resolvable — an envelope with a thinner subject is still
	 * better than no envelope.
	 */
	private static String subjectOf(RestOperationFlavor op, String operationName) {
		ServiceOperation operation = op.getOperation();
		if (operation != null && operation.eContainer() instanceof ServiceInterface contract
				&& contract.getName() != null) {
			return contract.getName() + "/" + operation.getName();
		}
		return operationName;
	}

	/**
	 * An answer says which call it answers. Over HTTP the connection
	 * already said it, so a mismatch cannot normally happen — which is
	 * precisely why it is worth a line: if it ever does, something
	 * between here and the provider is handing out somebody else's
	 * answer, and that is not a thing to discover from the values.
	 *
	 * <p>A missing envelope is not a mismatch. Binary mode is additive
	 * and a provider is free not to have gained it.
	 */
	private static void checkCorrelation(CloudEvent request, Response response, String operationName) {
		String correlation = response.getHeaderString(
				CloudEvents.HEADER_PREFIX + CloudEvents.EXTENSION_CORRELATION_ID);
		if (correlation != null && !correlation.equals(request.getEventId())) {
			LOG.warning("[DDSR-Client] the answer to " + operationName + " correlates with "
					+ correlation + ", not with the request " + request.getEventId());
		}
	}

	/**
	 * Whether this response can be read back as a model.
	 *
	 * <p>Decided by the media type: XML is one, plain text and JSON are read
	 * as values, and anything else the provider named is a model's encoding.
	 */
	private static boolean readsAsModel(Response response, MediaType mediaType) {
		if (MediaType.APPLICATION_XML_TYPE.isCompatible(mediaType)) {
			return true;
		}
		return response.getMediaType() != null
				&& !MediaType.TEXT_PLAIN_TYPE.isCompatible(mediaType)
				&& !MediaType.APPLICATION_JSON_TYPE.isCompatible(mediaType);
	}

	/**
	 * The token a call to this target carries: one of the audience its
	 * flavor's bearer scheme names, or none when the flavor names no
	 * scheme ({@link ProviderTokens}). A guarded operation there is no token
	 * for fails here, saying why, rather than as a bare 401 from the provider.
	 */
	String bearerFor(RestFlavor flavor, RestOperationFlavor op) {
		try {
			return tx.providerToken(flavor, op.getOperation());
		} catch (NoTokenException refused) {
			throw new DdsrException(refused.getMessage(), refused);
		}
	}

	/**
	 * The API key a call to this target presents, when its flavor offers an
	 * API-key scheme and no bearer token is used (#299): the key the node's
	 * configuration holds for that endpoint and scheme. A guarded operation
	 * without one fails here, saying why, rather than as a bare 401.
	 */
	ApiKey apiKeyFor(RestFlavor flavor, RestOperationFlavor op, String operationName, String url) {
		ApiKeyScheme scheme = SecurityRequirements.apiKeyScheme(flavor);
		if (scheme == null) {
			return null;
		}
		String host = hostOf(url);
		String key = tx.apiKey(host, scheme.getName());
		if (key == null) {
			if (SecurityRequirements.demandsAuthentication(op.getOperation())) {
				throw new DdsrException("'" + operationName + "' needs an API key (scheme " + scheme.getName()
						+ ") for " + host + ", and this node holds none — configure "
						+ ConfiguredApiKey.PID + " with that host and scheme");
			}
			return null;
		}
		return new ApiKey(scheme.getIn(), scheme.getParameterName(), key);
	}

	/**
	 * The arguments as they travel (#368): a value typed by an Ecore data
	 * type as the literal of that type, wherever the flavor puts it —
	 * which is what the dispatcher's {@code RestArguments} reads back.
	 */
	private static Map<String, Object> asWritten(RestOperationFlavor operationFlavor, Map<String, Object> arguments) {
		if (operationFlavor.getOperation() == null) {
			return arguments;
		}
		Map<String, Object> written = new LinkedHashMap<>(arguments);
		for (Parameter parameter : operationFlavor.getOperation().getParameters()) {
			written.computeIfPresent(parameter.getName(), (name, value) -> Invocations.asWritten(value, parameter));
		}
		return written;
	}

	/** {@code scheme://host[:port]} of a URL. */
	static String hostOf(String url) {
		// Not parsed as a URI: the path still has its {parameters}.
		int authority = url.indexOf("://") + 3;
		for (int i = authority; i < url.length(); i++) {
			char c = url.charAt(i);
			if (c == '/' || c == '?' || c == '#') {
				return url.substring(0, i);
			}
		}
		return url;
	}

	static Response send(WebTarget target, HttpMethod method, RestPlacement placement, String accept,
			String contentType, Map<String, String> envelopeHeaders, ApiKey apiKey) {
		// The body first: it decides whether an undeclared argument was
		// consumed as the payload or still has to travel as a query
		// parameter.
		Entity<?> body = placement.body()
				// Several body arguments are one ServiceInvocation (#365):
				// written with the description of the operation it points at.
				.map(payload -> payload instanceof ServiceInvocation invocation
						&& placement.bodyIsInvocation()
								? Entity.entity(new XmiBundle(Invocations.roots(invocation)), contentType)
								: Entity.entity(payload, contentType))
				.orElse(null);

		for (Map.Entry<String, Object> e : placement.path().entrySet()) {
			target = target.resolveTemplate(e.getKey(), String.valueOf(e.getValue()));
		}
		for (Map.Entry<String, Object> e : placement.query().entrySet()) {
			// Several values are the parameter repeated, one value each
			// (#361) — what the dispatchers read as a list.
			Object[] values = JavaValues.isSeveral(e.getValue())
					? JavaValues.elementsOf(e.getValue()).stream().map(String::valueOf).toArray()
					: new Object[] { String.valueOf(e.getValue()) };
			target = UrlValues.query(target, e.getKey(), values);
		}
		if (apiKey != null && apiKey.in() == ApiKeyLocation.QUERY) {
			target = UrlValues.query(target, apiKey.name(), apiKey.value());
		}

		Invocation.Builder request = target.request(accept);
		for (Map.Entry<String, String> e : envelopeHeaders.entrySet()) {
			request = request.header(e.getKey(), e.getValue());
		}
		// After the envelope, so a contract that binds a parameter to a
		// header wins over it: the call is what the contract says, and
		// the envelope is what carries it.
		for (Map.Entry<String, Object> e : placement.header().entrySet()) {
			request = request.header(e.getKey(), e.getValue());
		}
		if (apiKey != null && apiKey.in() == ApiKeyLocation.HEADER) {
			request = request.header(apiKey.name(), apiKey.value());
		} else if (apiKey != null && apiKey.in() == ApiKeyLocation.COOKIE) {
			request = request.cookie(apiKey.name(), apiKey.value());
		}

		switch (method) {
		case GET:
			return request.get();
		case POST:
		case PUT:
		case DELETE:
			return body == null ? request.method(method.name()) : request.method(method.name(), body);
		default:
			throw new UnsupportedOperationException("HTTP method not supported: " + method);
		}
	}

	/**
	 * The flavor for an operation: by the flavor's own name first, then by
	 * the name of the operation it binds — a provider may name a flavor
	 * differently from the operation it serves.
	 */
	private static RestOperationFlavor findOperationFlavor(RestFlavor rf, String name) {
		for (ServiceOperationFlavor of : rf.getOperationFlavors()) {
			if (of instanceof RestOperationFlavor && name.equals(of.getName())) {
				return (RestOperationFlavor) of;
			}
		}
		for (ServiceOperationFlavor of : rf.getOperationFlavors()) {
			if (of instanceof RestOperationFlavor && of.getOperation() != null
					&& name.equals(of.getOperation().getName())) {
				return (RestOperationFlavor) of;
			}
		}
		return null;
	}

	static Object readResponse(Response response, RestOperationFlavor operationFlavor) {
		try {
			if (response.getStatus() / 100 != 2) {
				String body = reasonIn(response);
				// A status the flavor binds to a declared error is that error:
				// the reading side of what RestDispatcher answers. Anything
				// else is a failure nobody announced.
				Optional<ServiceException> declared = RestErrors.declaredFor(operationFlavor, response.getStatus());
				if (declared.isPresent()) {
					throw new DdsrServiceException(body.isBlank()
							? declared.get().getName() + " (HTTP " + response.getStatus() + ")" : body,
							declared.get(), response.getStatus());
				}
				throw new DdsrException("HTTP " + response.getStatus() + ": " + body);
			}
			Parameter returned = operationFlavor == null || operationFlavor.getOperation() == null ? null
					: operationFlavor.getOperation().getReturnValue();
			if (!response.hasEntity()) {
				// No content for many values is none of them (#351): an empty
				// list, as over messaging and locally — not null, which would
				// make the same contract answer differently per transport.
				// Bytes are the exception: no bytes come as a document.
				if (Invocations.isBytes(returned)) {
					return null;
				}
				return returned != null && returned.getUpperBound() != 1 ? List.of() : null;
			}
			// A model comes back whenever a provider is registered for what
			// arrived — the message body reader answers that question, and
			// since #100 it answers it for every encoding the deployment
			// knows, not only for XML. Anything else is text, as before.
			MediaType mt = response.getMediaType();
			if (mt != null && MediaType.APPLICATION_XML_TYPE.isCompatible(mt)) {
				// Read as a document, not as one root: a value that points
				// at objects it does not contain travels with them as
				// sibling roots (#88), and the value is the first of them.
				// The siblings stay reachable through its references.
				List<EObject> roots = response.readEntity(XmiBundle.class).roots();
				if (returned != null && !roots.isEmpty() && roots.get(0) instanceof ServiceInvocationResult result
						&& !(returned.getEType() instanceof EClass)) {
					// Several values that are no models: the document they
					// are over messaging.
					return Invocations.asDeclared(Invocations.valueOf(result), returned);
				}
				if (returned != null && returned.getUpperBound() != 1) {
					if (!(returned.getEType() instanceof EClass) && !roots.isEmpty()
							&& roots.get(0) instanceof ServiceInvocationResult result) {
						// Several values that are no models: the document
						// they have over messaging.
						return Invocations.asDeclared(Invocations.valueOf(result), returned);
					}
					// Many values (#302): every root of the return type, in order.
					return ResultDocument.values(roots, returned.getEType());
				}
				return roots.isEmpty() ? null : roots.get(0);
			}
			if (mt != null && response.hasEntity() && readsAsModel(response, mt)) {
				return response.readEntity(EObject.class);
			}
			return Invocations.asDeclared(response.readEntity(String.class), returned);
		} catch (AnswerLimits.Unread unread) {
			if (unread.tooLarge()) {
				// Answered, only not in a size this node reads: another
				// provider would answer the same.
				throw new DdsrException(unread.getMessage(), unread);
			}
			throw RestFailures.brokenOff(unread, operationFlavor == null ? HttpMethod.POST : operationFlavor.getMethod());
		} catch (WebApplicationException | ProcessingException unread) {
			// The body readers refuse a document the way a server does; here
			// it is an answer, and the provider did give it (#468).
			if (!isRefusedDocument(unread)) {
				throw unread;
			}
			throw DdsrException.unreadableAnswer(operationFlavor == null || operationFlavor.getOperation() == null
					? "the call" : operationFlavor.getOperation().getName(), unread);
		} finally {
			response.close();
		}
	}

	private static boolean isRefusedDocument(Throwable failure) {
		for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
			if (cause instanceof WebApplicationException) {
				return true;
			}
		}
		return false;
	}

	/** What a failing answer says; an answer that cannot be read is still a failure of its status. */
	private static String reasonIn(Response response) {
		try {
			return response.hasEntity() ? response.readEntity(String.class) : "";
		} catch (AnswerLimits.Unread | ProcessingException unread) {
			return "(" + unread.getMessage() + ")";
		}
	}
}
