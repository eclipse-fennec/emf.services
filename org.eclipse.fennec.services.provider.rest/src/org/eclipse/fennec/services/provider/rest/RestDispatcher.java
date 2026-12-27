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

package org.eclipse.fennec.services.provider.rest;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Flow;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.Delivery;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.RestExceptionBinding;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.ServiceException;
import org.eclipse.fennec.services.ServiceInvocation;
import org.eclipse.fennec.services.ServiceInvocationResult;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServiceOperationFlavor;
import org.eclipse.fennec.services.cloudevents.CloudEventCodec;
import org.eclipse.fennec.services.cloudevents.CloudEvents;
import org.eclipse.fennec.services.common.CallGuard;
import org.eclipse.fennec.services.common.CallOrigin;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.eclipse.fennec.services.common.ClientOrigin;
import org.eclipse.fennec.services.common.DeclaredErrors;
import org.eclipse.fennec.services.common.UndeclaredFailures;
import org.eclipse.fennec.services.invocation.AsyncReturns;
import org.eclipse.fennec.services.invocation.BroadcastReceivers;
import org.eclipse.fennec.services.invocation.Flows;
import org.eclipse.fennec.services.invocation.Invocations;
import org.eclipse.fennec.services.invocation.PushStreams;
import org.eclipse.fennec.services.invocation.OperationHandler;
import org.eclipse.fennec.services.invocation.ServiceMethods;
import org.eclipse.fennec.services.flavor.rest.RestArguments;
import org.eclipse.fennec.services.flavor.rest.RestArguments.BodyArguments;
import org.eclipse.fennec.services.invocation.ResultDocument;
import org.eclipse.fennec.services.telemetry.CallSpan;
import org.eclipse.fennec.services.telemetry.CallTracer;
import org.eclipse.fennec.services.telemetry.TraceCarrier;
import org.eclipse.fennec.services.flavor.rest.RestErrors;
import org.eclipse.fennec.services.flavor.rest.RestPlacement;
import org.eclipse.fennec.services.flavor.rest.RestRoute;
import org.eclipse.fennec.services.flavor.rest.RestStreams;
import org.eclipse.fennec.services.xmi.codec.WireBody;
import org.eclipse.fennec.services.xmi.codec.XmiBundle;
import org.eclipse.fennec.services.xmi.codec.XmiCodec;
import org.eclipse.fennec.services.xmi.codec.XmiCodecException;
import org.eclipse.fennec.services.xmi.codec.jakartars.XmiHttpErrors;
import org.osgi.framework.ServiceObjects;
import org.osgi.framework.ServiceReference;
import org.osgi.service.component.ComponentServiceObjects;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.container.AsyncResponse;
import jakarta.ws.rs.container.Suspended;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import io.cloudevents.model.ce.CloudEvent;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

/**
 * One resource for a whole contract: it catches everything under its
 * application's base path and decides from the flavor which operation a
 * request means.
 *
 * <p>Jakarta REST usually reads that from annotations on a class, which is
 * what a generated resource carries. Here the same statements come from
 * the model at runtime, so the routing happens in {@link RestRoute} and
 * the argument reading in {@link RestArguments} — the very rules a
 * consumer writes its requests with.
 *
 * <p>The answers follow the same conventions the generated resource
 * implements, and for the same reason: they are HTTP, not something a
 * contract should have to state.
 *
 * <pre>
 * no operation for method and path   404
 * a body that will not decode        400
 * a required argument is missing     400
 * no result, or an empty collection  204
 * a failing Diagnostic               the status bound to its code, 400 without one
 * a declared error                   the status its binding names, 500 without one
 * anything else                      500
 * </pre>
 */
@Path("/")
public class RestDispatcher {

	private static final Logger LOG = Logger.getLogger(RestDispatcher.class.getName());

	/**
	 * What every answer of the dispatcher's own is written as: a reason,
	 * in words. Left unsaid, Jersey labels it with the operation's
	 * {@code produces}, and a caller that trusts the label tries to read
	 * the reason as a document (#353).
	 */
	static final MediaType TEXT = MediaType.TEXT_PLAIN_TYPE.withCharset("UTF-8");

	private final RestFlavor flavor;
	private final Implementations implementations;
	private final String contract;
	private final ComponentServiceObjects<ResourceSet> resourceSets;
	private final CallTracer tracer;
	private final boolean enforce;
	private final long maxBodyBytes;

	/** The one body beyond the backstop this dispatcher reads at a time. */
	final Semaphore largeBodies = new Semaphore(1);

	/** The most {@code max.body.bytes} may ask for: 64 MiB. */
	static final long CEILING = 64L * 1024 * 1024;

	/** Seconds a caller turned away for a concurrent large body is told to wait. */
	static final int RETRY_AFTER_SECONDS = 5;
	private final Map<String, RestBroadcast> broadcasts = new ConcurrentHashMap<>();

	private final OpenStreams streams = new OpenStreams();

	/**
	 * What an application serving a dispatcher tells Jersey: buffer
	 * nothing of an answer. Jersey holds back the first 8 KiB of an
	 * entity to give it a Content-Length, and a {@code flush} does not
	 * push them out — a stream's first event, and its keepalives, would
	 * then sit in the server until a large value came along, and a caller
	 * with a read timeout gives up first (#252, found by the harness).
	 */
	static final Map<String, Object> APPLICATION_PROPERTIES = Map.of("jersey.config.server.contentLength.buffer", 0);

	/**
	 * @param implementations where the service behind the contract comes
	 *        from, asked per call so a provider that comes and goes is
	 *        followed without bookkeeping here. Finding it is the
	 *        component's business, not this dispatcher's.
	 * @param contract how to name the missing implementation in a 503
	 */
	RestDispatcher(RestFlavor flavor, Implementations implementations, String contract,
			ComponentServiceObjects<ResourceSet> resourceSets) {
		this(flavor, implementations, contract, resourceSets, CallTracer.NONE);
	}

	/**
	 * @param tracer whoever is watching calls (#126). A dispatcher built
	 *        without one is built with {@link CallTracer#NONE}, which is
	 *        why the four-argument constructor still exists: serving a
	 *        contract has never required telemetry and still does not.
	 */
	RestDispatcher(RestFlavor flavor, Implementations implementations, String contract,
			ComponentServiceObjects<ResourceSet> resourceSets, CallTracer tracer) {
		this(flavor, implementations, contract, resourceSets, tracer, false);
	}

	/**
	 * @param enforce whether the contract's security requirements are held
	 *        against the caller (SECURITY.md §4). True exactly when this
	 *        dispatcher serves an application of mode bearer, where the
	 *        bearer filter has verified the token and put the principal on
	 *        the thread. In mode none they are passed over, on purpose —
	 *        that mode is the deployment's explicit choice of an open node,
	 *        and the component serving it says so once at startup.
	 */
	RestDispatcher(RestFlavor flavor, Implementations implementations, String contract,
			ComponentServiceObjects<ResourceSet> resourceSets, CallTracer tracer, boolean enforce) {
		this(flavor, implementations, contract, resourceSets, tracer, enforce, WireBody.MAX_BYTES);
	}

	/**
	 * @param maxBodyBytes how much of a request body is read before the
	 *        call is refused with 413 (#219). A deployment's statement:
	 *        the codec's megabyte is the default and stays it for zero or
	 *        less, a deployment that moves larger models says so where it
	 *        configures the distribution.
	 */
	RestDispatcher(RestFlavor flavor, Implementations implementations, String contract,
			ComponentServiceObjects<ResourceSet> resourceSets, CallTracer tracer, boolean enforce,
			long maxBodyBytes) {
		long requested = WireBody.effective(maxBodyBytes);
		if (requested > CEILING) {
			LOG.warning("[DDSR] max.body.bytes for " + contract + " asks for " + requested
					+ " bytes, more than the ceiling of " + CEILING + "; a body is read up to " + CEILING);
			requested = CEILING;
		}
		this.maxBodyBytes = requested;
		this.flavor = flavor;
		this.implementations = implementations;
		this.contract = contract;
		this.resourceSets = resourceSets;
		this.tracer = tracer == null ? CallTracer.NONE : tracer;
		this.enforce = enforce;
	}

	/**
	 * A dispatcher over one implementation object, for a component that
	 * serves a contract from a document under paths of its own rather than
	 * through a {@link GenericRestDistribution} — the tag facade serves the
	 * broker's contracts once per tag this way (#279). Every answer is the
	 * one a distribution of the same document would give: the same
	 * placement, the same documents, the same stream frames.
	 *
	 * <p>The caller routes a request here with
	 * {@link #get(String, UriInfo, HttpHeaders)}, the path taken relative to
	 * the flavor's base, and sends the answer with {@link StreamAnswers}.
	 *
	 * @param mode the authentication mode the serving application states —
	 *        {@code bearer}, {@code bearer-optional}, {@code mtls} or
	 *        {@code none} — which decides whether the document's
	 *        requirements are held against the caller
	 */
	public static RestDispatcher serving(RestFlavor flavor, Object implementation, String contract,
			ComponentServiceObjects<ResourceSet> resourceSets, String mode) {
		boolean enforce = ServedSecurity.enforcedByConfiguration(contract, flavor, mode);
		ServiceObjects<Object> held = new ServiceObjects<>() {
			@Override
			public Object getService() {
				return implementation;
			}

			@Override
			public void ungetService(Object service) {
				// the caller owns the object; nothing to give back
			}

			@Override
			public ServiceReference<Object> getServiceReference() {
				return null;
			}
		};
		return new RestDispatcher(flavor, () -> held, contract, resourceSets, CallTracer.NONE, enforce);
	}

	/**
	 * Refuses an operation no request could ever reach, where it is served
	 * and by name, instead of announcing it.
	 */
	static void requireServable(RestFlavor flavor, String contract) {
		for (ServiceOperationFlavor operationFlavor : flavor.getOperationFlavors()) {
			if (operationFlavor instanceof RestOperationFlavor rest && rest.getMethod() != null
					&& !SERVED_METHODS.contains(rest.getMethod())) {
				throw new IllegalStateException(contract + "/" + rest.getName() + " is bound to " + rest.getMethod()
						+ "; the REST distribution serves " + SERVED_METHODS);
			}
		}
	}

	private static final Set<HttpMethod> SERVED_METHODS = EnumSet.of(HttpMethod.GET, HttpMethod.POST, HttpMethod.PUT,
			HttpMethod.DELETE);

	@GET
	@Path("{path:.*}")
	public void get(@PathParam("path") String path, @Context UriInfo uriInfo, @Context HttpHeaders headers,
			@Suspended AsyncResponse response) {
		StreamAnswers.send(dispatch("GET", path, query(uriInfo), headers::getHeaderString, null), response);
	}

	@POST
	@Path("{path:.*}")
	public void post(@PathParam("path") String path, @Context UriInfo uriInfo, @Context HttpHeaders headers,
			@Suspended AsyncResponse response, InputStream entity) {
		StreamAnswers.send(dispatch("POST", path, query(uriInfo), headers::getHeaderString, entity), response);
	}

	@PUT
	@Path("{path:.*}")
	public void put(@PathParam("path") String path, @Context UriInfo uriInfo, @Context HttpHeaders headers,
			@Suspended AsyncResponse response, InputStream entity) {
		StreamAnswers.send(dispatch("PUT", path, query(uriInfo), headers::getHeaderString, entity), response);
	}

	@DELETE
	@Path("{path:.*}")
	public void delete(@PathParam("path") String path, @Context UriInfo uriInfo, @Context HttpHeaders headers,
			@Suspended AsyncResponse response, InputStream entity) {
		StreamAnswers.send(dispatch("DELETE", path, query(uriInfo), headers::getHeaderString, entity), response);
	}

	/**
	 * A reading request, answered to the caller: for a resource that serves
	 * a contract under paths of its own ({@link #serving}). An answer that
	 * may be a stream is sent with {@link StreamAnswers}.
	 */
	public Response get(String path, UriInfo uriInfo, HttpHeaders headers) {
		return dispatch("GET", path, query(uriInfo), headers::getHeaderString, null);
	}

	/**
	 * Ends the streams of this contract, once it is no longer served. An
	 * application that is only reloaded keeps them.
	 */
	public void close() {
		streams.close();
	}

	private static Function<String, List<String>> query(UriInfo uriInfo) {
		return new QueryParameters(uriInfo.getQueryParameters());
	}

	/** The query of a request, which can also say what is in it — for a broadcast's receiver. */
	record QueryParameters(Map<String, List<String>> all) implements Function<String, List<String>> {

		@Override
		public List<String> apply(String name) {
			return all.get(name);
		}

		/** The first value of every parameter. */
		Map<String, String> firstValues() {
			Map<String, String> first = new LinkedHashMap<>();
			all.forEach((name, values) -> {
				if (values != null && !values.isEmpty()) {
					first.put(name, values.get(0));
				}
			});
			return first;
		}
	}

	/**
	 * The whole decision, in the terms the model is written in rather
	 * than in Jakarta REST's: which operation, which arguments, what to
	 * answer. The annotated methods above only translate a request into
	 * these terms.
	 */
	Response dispatch(String httpMethod, String path, Function<String, List<String>> queryValues,
			Function<String, String> headerValue, InputStream entity) {
		// Where this call came from, bound for the length of it (#125).
		// Here rather than in a whiteboard filter, and that was a lesson:
		// this component registers ONE named JAX-RS application per served
		// contract, each bringing its own providers, so an extension
		// registered against the whiteboard is never asked. The dispatcher
		// is the one place every dispatched call passes through, and it
		// already has the headers because HEADER-bound parameters need
		// them. Unconditional, including the absent case, so a pooled
		// thread cannot carry a previous caller's origin.
		ClientOrigin caller = ClientOrigin.parse(headerValue.apply(ClientOrigin.HEADER));
		CallOrigin.set(caller);
		// The caller's trace, continued here rather than started here
		// (#126). The same place and the same reason as the origin above:
		// every dispatched call passes through, and the headers are
		// already in hand. A request that carries no context begins a
		// trace here, which is the right answer for a caller nobody
		// instrumented.
		try (CallSpan span = tracer.serving(spanName(httpMethod, path),
				TraceCarrier.reading(headerValue::apply))) {
			span.attribute("rpc.system", "fennec.services")
					.attribute("rpc.service", contract)
					.attribute("http.request.method", httpMethod)
					.attribute("fennec.flavor", "REST")
					// Who called (#125), read off the header this dispatcher
					// already binds for the length of the call. On the span
					// too, because a trace that says what happened without
					// saying who asked answers half the question.
					.attribute(ClientOrigin.ATTRIBUTE,
							caller == null ? ClientOrigin.ANONYMOUS : caller.token());
			CloudEvent request = CloudEventCodec.fromHeaders(headerValue::apply,
					headerValue.apply(HttpHeaders.CONTENT_TYPE));
			Response answer = withReplyEnvelope(
					dispatchBound(httpMethod, path, queryValues, headerValue, entity), request);
			span.attribute("http.response.status_code", String.valueOf(answer.getStatus()));
			return answer;
		} finally {
			CallOrigin.clear();
		}
	}

	/**
	 * What to call this call in a trace.
	 *
	 * <p>The contract and the operation, which is what a reader wants to
	 * group by — never the path, whose variables would make every call a
	 * name of its own. The route is matched again inside; matching is a
	 * pure function of the flavor and costs a walk over the operation
	 * flavors, and paying it twice is better than threading a name
	 * through the dispatch.
	 */
	private String spanName(String httpMethod, String path) {
		return RestRoute.match(flavor, httpMethod, path)
				.map(route -> route.operationFlavor().getOperation())
				.filter(operation -> operation != null && operation.getName() != null)
				.map(operation -> contract + "/" + operation.getName())
				.orElse(contract + " " + httpMethod);
	}

	/**
	 * The answer, as the second event of the pair (#101): its own id, the
	 * reply type, and the request's id in the correlation extension.
	 *
	 * <p>Answered even when the request carried no envelope, because
	 * binary mode is additive in both directions: what a caller does not
	 * read costs it nothing, and a provider whose answers depend on
	 * which caller asked is harder to reason about than one whose
	 * answers are the same shape every time.
	 *
	 * <p>The body is untouched — headers around exactly the payload the
	 * contract declares, which is what made the envelope free over HTTP.
	 */
	private Response withReplyEnvelope(Response answer, CloudEvent request) {
		CloudEvent reply = request != null
				? CloudEvents.replyTo(request, "/provider/" + contract, null)
				: CloudEvents.newEnvelope(CloudEvents.TYPE_INVOKE_REPLY, "/provider/" + contract, null);
		if (request != null && request.getSubject() != null) {
			reply.setSubject(request.getSubject());
		}
		// What schema the answer's body adheres to, where the body is a
		// model: its root, or the first root of a document that travels
		// with context. A status with a text, or no body at all, names
		// none.
		Object entity = answer.getEntity();
		if (entity instanceof XmiBundle document && !document.roots().isEmpty()) {
			CloudEvents.describing(reply, document.roots().get(0));
		} else if (entity instanceof EObject root) {
			CloudEvents.describing(reply, root);
		}
		Response.ResponseBuilder builder = Response.fromResponse(answer);
		for (Map.Entry<String, String> header : CloudEventCodec.toHeaders(reply).entrySet()) {
			builder.header(header.getKey(), header.getValue());
		}
		return builder.build();
	}

	private Response dispatchBound(String httpMethod, String path, Function<String, List<String>> queryValues,
			Function<String, String> headerValue, InputStream entity) {
		// The path arrives without its leading slash from the annotated
		// methods and with one from anywhere else; the route rule
		// normalises either, so neither caller has to.
		Optional<RestRoute> route = RestRoute.match(flavor, httpMethod, path);
		if (route.isEmpty()) {
			return Response.status(404)
					.entity("no operation of this contract answers " + httpMethod + " " + path)
					.type(TEXT).build();
		}
		RestOperationFlavor operationFlavor = route.get().operationFlavor();
		ServiceOperation operation = operationFlavor.getOperation();

		// Before the body is read: a caller who may not call the operation
		// learns nothing about what it would have accepted.
		Response refused = enforce ? refusal(operation) : null;
		if (refused != null) {
			return refused;
		}

		// The one body beyond the backstop this dispatcher reads at a time
		// (#333, #355): held until the call is answered, because that is
		// how long the bytes are held.
		LargeBody large = new LargeBody();
		try {
			return dispatchRouted(route.get(), operationFlavor, operation, queryValues, headerValue, entity, large);
		} finally {
			large.release();
		}
	}

	private Response dispatchRouted(RestRoute route, RestOperationFlavor operationFlavor, ServiceOperation operation,
			Function<String, List<String>> queryValues, Function<String, String> headerValue, InputStream entity,
			LargeBody large) {
		Object body;
		try {
			body = body(operationFlavor, entity, large);
		} catch (BodyBusy busy) {
			return Response.status(503).header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS)
					.entity("another large request body is being read; try again").type(TEXT).build();
		} catch (WebApplicationException refusal) {
			// The codec's own word on its refusal — 413 for a body over
			// the limit, 400 for one it cannot read. Caught here, before
			// the catch below would call both unreadable: too large is
			// something a caller can act on, and only if it is told.
			return Response.status(refusal.getResponse().getStatus()).entity(refusal.getMessage()).type(TEXT).build();
		} catch (IOException | RuntimeException undecodable) {
			return Response.status(400)
					.entity("the request body is not readable as what the contract declares: "
							+ undecodable.getMessage())
					.type(TEXT).build();
		}

		Map<String, Object> arguments = RestArguments.of(operationFlavor, route.pathVariables(),
				queryValues, headerValue, body);

		Optional<String> missing = missingRequired(operation, arguments);
		if (missing.isPresent()) {
			return Response.status(400).entity(missing.get() + " is required").type(TEXT).build();
		}

		if (operation.getReturnValue() != null && operation.getReturnValue().getDelivery() == Delivery.BROADCAST) {
			// The receiver's own parameters, beside the contract: what it
			// says about itself, for a service that wants to know.
			Map<String, String> receiver = queryValues instanceof QueryParameters query ? query.firstValues()
					: Map.of();
			// The answer is written on another thread, and who receives it is
			// known on this one.
			Principal caller = CallPrincipal.current();
			return Response.ok(broadcastOf(operationFlavor, operation).receiver(
					() -> toReceivers(caller, receivers -> receivers.joined(operation.getName(), receiver)),
					() -> toReceivers(caller, receivers -> receivers.left(operation.getName(), receiver))),
					RestStreams.MEDIA_TYPE).build();
		}
		ServiceObjects<Object> serviceObjects = implementations.get();
		if (serviceObjects == null) {
			return Response.status(503).entity("no service implements " + contract + " here").type(TEXT).build();
		}
		Object service = serviceObjects.getService();
		if (service == null) {
			// Found and gone again before it could be taken: the same
			// answer as not being there, which is what it is.
			return Response.status(503).entity("no service implements " + contract + " here").type(TEXT).build();
		}
		if (RestStreams.streams(operation)) {
			return stream(operationFlavor, operation, arguments, serviceObjects, service);
		}
		try {
			// A service that answers later (osgi.async) is waited for here:
			// an HTTP request is answered once, on the thread that took it.
			// Its failure comes out as a throw would, so a declared error
			// is the same error either way.
			Object result = AsyncReturns.settled(invoke(service, operation, arguments));
			return answer(operationFlavor, result);
		} catch (InvocationTargetException failure) {
			return failed(operationFlavor, operation, failure.getCause());
		} catch (ReflectiveOperationException | RuntimeException failure) {
			return undeclared(operation, failure);
		} finally {
			try {
				serviceObjects.ungetService(service);
			} catch (IllegalArgumentException | IllegalStateException notCounted) {
				// The framework no longer counts this use — the service or
				// this bundle is on its way out. The call was made and its
				// answer stands; failing it now would report a problem the
				// caller did not have.
				LOG.fine(() -> "[DDSR] the implementation of " + contract + " was gone before it was returned");
			}
		}
	}

	/**
	 * An operation that answers with a stream (#252): the answer is the
	 * stream, as Server-Sent Events ({@link RestStreams}), and the service
	 * is held until it is over. A failure — thrown by the call or ending the
	 * stream — is the last event, holding the Diagnostic a single answer
	 * would have carried, a declared error under its code.
	 */
	private Response stream(RestOperationFlavor operationFlavor, ServiceOperation operation,
			Map<String, Object> arguments, ServiceObjects<Object> serviceObjects, Object service) {
		Flow.Publisher<Object> values;
		try {
			values = PushStreams.asPublisher(invoke(service, operation, arguments));
			if (values == null) {
				values = Flows.failed(new UndeclaredFailures.ForTheCaller("the service answered " + operation.getName()
						+ " with no stream, although its contract says it streams"));
			}
		} catch (InvocationTargetException failure) {
			values = Flows.failed(failure.getCause());
		} catch (ReflectiveOperationException | RuntimeException failure) {
			values = Flows.failed(failure);
		}
		values = implementations.whileThere(serviceObjects.getServiceReference(), values,
				"the stream of " + contract + "/" + operation.getName());
		SseStream body = new SseStream(values, encoderFor(operationFlavor, operation, CloudEvents.TYPE_INVOKE_REPLY),
				() -> release(serviceObjects, service), streams);
		return Response.ok(body, RestStreams.MEDIA_TYPE).build();
	}

	/**
	 * The broadcast of an operation (#252): one per operation of this
	 * dispatcher, shared by every connection that receives it. Its source
	 * is the service, held for as long as a run of the broadcast lasts.
	 */
	private RestBroadcast broadcastOf(RestOperationFlavor operationFlavor, ServiceOperation operation) {
		return broadcasts.computeIfAbsent(operation.getName(),
				name -> new RestBroadcast(() -> broadcastSource(operation),
						encoderFor(operationFlavor, operation, CloudEvents.TYPE_BROADCAST),
						operation.getReturnValue().getOverflow(), RestBroadcast.BUFFER,
						"the broadcast of " + contract + "/" + name, streams));
	}

	/**
	 * Every value of a stream, and its failure, as the CloudEvents message
	 * it is over a messaging broker too: structured mode, of the type given,
	 * holding a {@code ServiceInvocationResult} in the encoding the flavor
	 * produces — with whatever the value needs to be readable beside it
	 * ({@link ResultDocument}).
	 */
	private SseStream.Encoder encoderFor(RestOperationFlavor operationFlavor, ServiceOperation operation,
			String type) {
		String contentType = RestStreams.contentTypeOf(operationFlavor);
		String source = "/provider/" + contract;
		return new SseStream.Encoder() {

			@Override
			public String value(Object value) throws Exception {
				return message(Invocations.result(value, operation.getReturnValue()));
			}

			@Override
			public String failure(Throwable failure) throws Exception {
				return message(thrown(operation, failure));
			}

			private String message(ServiceInvocationResult result) throws IOException {
				CloudEvent envelope = CloudEvents.describing(CloudEvents.newEnvelope(type, source, contentType), result);
				return new String(CloudEventCodec.writeStructured(envelope, document(result, contentType)), UTF_8);
			}
		};
	}

	/** Tells the service about a receiver, where it wants to know — and never fails a receiver for it. */
	private void toReceivers(Principal caller, Consumer<BroadcastReceivers> tell) {
		try {
			ServiceObjects<Object> serviceObjects = implementations.get();
			Object service = serviceObjects == null ? null : serviceObjects.getService();
			if (service == null) {
				return;
			}
			try {
				if (service instanceof BroadcastReceivers receivers) {
					CallGuard.as(caller, () -> {
						tell.accept(receivers);
						return null;
					});
				}
			} finally {
				release(serviceObjects, service);
			}
		} catch (RuntimeException failed) {
			LOG.log(Level.WARNING, "[DDSR] the implementation of " + contract + " failed on a receiver", failed);
		}
	}

	private Flow.Publisher<Object> broadcastSource(ServiceOperation operation) {
		ServiceObjects<Object> serviceObjects = implementations.get();
		Object service = serviceObjects == null ? null : serviceObjects.getService();
		if (service == null) {
			return Flows.failed(new UndeclaredFailures.ForTheCaller("no service implements " + contract + " here"));
		}
		Flow.Publisher<Object> values;
		try {
			values = PushStreams.asPublisher(invoke(service, operation, Map.of()));
			if (values == null) {
				values = Flows.failed(new UndeclaredFailures.ForTheCaller("the service answered " + operation.getName()
						+ " with no stream, although its contract says it broadcasts"));
			}
		} catch (InvocationTargetException failure) {
			values = Flows.failed(failure.getCause());
		} catch (ReflectiveOperationException | RuntimeException failure) {
			values = Flows.failed(failure);
		}
		return implementations.whileThere(serviceObjects.getServiceReference(),
				Flows.whenOver(values, () -> release(serviceObjects, service)),
				"the broadcast of " + contract + "/" + operation.getName());
	}

	private byte[] document(EObject root, String contentType) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		XmiCodec.write(out, resourceSets, contentType, ResultDocument.roots(root));
		return out.toByteArray();
	}

	/** A failure as the result a messaging answer would carry: a declared error under its code. */
	private static ServiceInvocationResult thrown(ServiceOperation operation,
			Throwable failure) {
		Optional<ServiceException> declared = DeclaredErrors.raisedBy(operation, failure);
		if (declared.isEmpty()) {
			return Invocations.failure(UndeclaredFailures.told(operation.getName(), failure), 0);
		}
		String message = failure.getMessage() == null ? declared.get().getName() : failure.getMessage();
		return Invocations.failure(message, DeclaredErrors.codeOf(declared.get()).orElse(0));
	}

	private void release(ServiceObjects<Object> serviceObjects, Object service) {
		try {
			serviceObjects.ungetService(service);
		} catch (IllegalArgumentException | IllegalStateException notCounted) {
			LOG.fine(() -> "[DDSR] the implementation of " + contract + " was gone before it was returned");
		}
	}

	/**
	 * The method behind an operation: by name and by how many arguments the
	 * contract declares. The contract's parameter order is the signature's,
	 * which is what makes this work without parameter names in the bytecode.
	 * A service that answers by name ({@code OperationHandler}, #301) gets
	 * the arguments by name instead.
	 */
	private static Object invoke(Object service, ServiceOperation operation, Map<String, Object> arguments)
			throws ReflectiveOperationException {
		Map<String, Object> ordered = new LinkedHashMap<>();
		for (Parameter parameter : operation.getParameters()) {
			ordered.put(parameter.getName(), arguments.get(parameter.getName()));
		}
		if (service instanceof OperationHandler handler) {
			return ServiceMethods.call(handler, operation.getName(), ordered);
		}
		Method method = ServiceMethods.require(service, operation.getName(), ordered.size());
		return method.invoke(service, ServiceMethods.arguments(method, ordered.values()));
	}

	/**
	 * The contract's requirement for this operation, held against the
	 * verified caller: {@code 401} without a principal, {@code 403} when it
	 * lacks a scope (a role, when the verifier reads roles) the operation
	 * names. The names are the contract's own and public in its document,
	 * so the answer may say which are missing.
	 */
	static Response refusal(ServiceOperation operation) {
		// The bearer filter turns a request without a valid token away
		// before it gets here; asking anyway is the dispatcher not relying
		// on it. The decision is the one every serving path makes (#346).
		return CallGuard.check(operation, CallPrincipal.current())
				.map(refused -> refused.unauthenticated()
						? Response.status(refused.status()).header(HttpHeaders.WWW_AUTHENTICATE, "Bearer").build()
						: Response.status(refused.status()).entity(refused.reason()).type(TEXT).build())
				.orElse(null);
	}

	private static Optional<String> missingRequired(ServiceOperation operation, Map<String, Object> arguments) {
		for (Parameter parameter : operation.getParameters()) {
			if (!parameter.isOptional() && arguments.get(parameter.getName()) == null) {
				return Optional.of(parameter.getName());
			}
		}
		return Optional.empty();
	}

	/**
	 * The payload, as the parameter bound to {@code BODY} declares it.
	 *
	 * <p>Two kinds of body exist, and the contract says which: a
	 * parameter typed by an {@code EClass} carries a model, which is XMI
	 * on this wire; anything else carries a value, which is text and is
	 * converted like a value from any other place. An operation that
	 * binds nothing to the body ignores whatever was sent — the contract
	 * has no slot to put it in.
	 */
	private Object body(RestOperationFlavor operationFlavor, InputStream entity, LargeBody large) throws IOException {
		if (RestPlacement.bodyIsAnInvocation(operationFlavor)) {
			return entity == null ? null : invocationBody(operationFlavor, entity, large);
		}
		Parameter bound = RestArguments.bodyParameter(operationFlavor);
		if (bound == null || entity == null) {
			return null;
		}
		if (bound.getEType() instanceof EClass expected) {
			// Bounded read before anything is parsed: a body is attacker
			// input, and how much of it will be held is not the sender's
			// decision. The codec owns that limit and the mapping of its
			// refusals to HTTP — 413 for too big, 400 for unreadable —
			// so both come from there rather than being decided again.
			byte[] body;
			try {
				body = readBody(entity, large);
			} catch (XmiCodecException refusal) {
				throw XmiHttpErrors.toHttp(refusal);
			}
			// Through readBundle, not read: a model on this wire may
			// arrive with sibling roots beside the one meant as the
			// argument — a publish body carries its contract stubs that
			// way so the references out of the provider resolve. The
			// first root is the argument, the rest is what it needs to
			// be readable.
			List<EObject> roots;
			try {
				// In the encoding the contract declares it takes, not the
				// one this dispatcher happens to prefer (#100). consumes
				// is the provider's own statement about its input; empty
				// means XMI, which is what every caller had before.
				String contentType = operationFlavor.getConsumes().isEmpty() ? null
						: operationFlavor.getConsumes().get(0);
				roots = XmiCodec.readBundle(new ByteArrayInputStream(body), resourceSets, contentType, maxBodyBytes)
						.roots();
			} catch (XmiCodecException refusal) {
				throw XmiHttpErrors.toHttp(refusal);
			}
			if (roots.isEmpty()) {
				return null;
			}
			EObject root = roots.get(0);
			if (!expected.isInstance(root)) {
				throw new IllegalArgumentException("the body carries a " + root.eClass().getName()
						+ " where the contract declares a " + expected.getName());
			}
			return root;
		}
		// The same bound for a body that is no model: text is held in
		// memory just the same.
		String text;
		try {
			text = new String(readBody(entity, large), UTF_8);
		} catch (XmiCodecException refusal) {
			throw XmiHttpErrors.toHttp(refusal);
		}
		return text.isEmpty() ? null : text;
	}

	/**
	 * Several arguments in one body (#365): a {@code ServiceInvocation}
	 * document, read like a call over messaging - its arguments by
	 * parameter name, typed by the contract afterwards like any other.
	 */
	private BodyArguments invocationBody(RestOperationFlavor operationFlavor, InputStream entity, LargeBody large)
			throws IOException {
		List<EObject> roots;
		try {
			byte[] body = readBody(entity, large);
			String contentType = operationFlavor.getConsumes().isEmpty() ? null
					: operationFlavor.getConsumes().get(0);
			roots = XmiCodec.readBundle(new ByteArrayInputStream(body), resourceSets, contentType, maxBodyBytes)
					.roots();
		} catch (XmiCodecException refusal) {
			throw XmiHttpErrors.toHttp(refusal);
		}
		ServiceInvocation invocation = roots.stream()
				.filter(ServiceInvocation.class::isInstance)
				.map(ServiceInvocation.class::cast)
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException(
						"the body carries no ServiceInvocation, and the operation takes several arguments in it"));
		return new BodyArguments(Invocations.argumentsOf(invocation));
	}

	/**
	 * A body, read in two steps (#333, generalised for #355): the
	 * backstop's worth first, as every body; only a dispatcher configured
	 * for more reads further, and only one such body at a time. A second
	 * one is turned away rather than held, so that a few callers sending
	 * the largest documents a deployment allows cannot hold that many times
	 * the limit in memory.
	 */
	private byte[] readBody(InputStream entity, LargeBody large) throws IOException {
		if (maxBodyBytes <= WireBody.MAX_BYTES) {
			return WireBody.readFully(entity, maxBodyBytes);
		}
		byte[] head = entity.readNBytes(WireBody.MAX_BYTES + 1);
		if (head.length <= WireBody.MAX_BYTES) {
			return head;
		}
		if (!large.take(largeBodies)) {
			throw new BodyBusy();
		}
		return WireBody.readFully(new SequenceInputStream(new ByteArrayInputStream(head), entity), maxBodyBytes);
	}

	/** The slot one call may hold for a large body, given back once it is answered. */
	static final class LargeBody {
		private Semaphore held;

		boolean take(Semaphore slots) {
			if (!slots.tryAcquire()) {
				return false;
			}
			held = slots;
			return true;
		}

		void release() {
			if (held != null) {
				held.release();
				held = null;
			}
		}
	}

	/** Another large body is being read: try again. */
	private static final class BodyBusy extends RuntimeException {
		private static final long serialVersionUID = 1L;

		BodyBusy() {
			super("busy", null, false, false);
		}
	}

	/**
	 * No result and an empty collection are both 204; the rest is the
	 * declared success code, in the first media type the flavor says it
	 * produces — that statement is the contract's, not this dispatcher's
	 * guess from the result's Java type.
	 */
	private static Response answer(RestOperationFlavor operationFlavor, Object result) {
		if (result == null || (result instanceof Collection<?> collection && collection.isEmpty())) {
			return Response.noContent().build();
		}
		// A failure that came back as a value rather than as a throw: the
		// body stays what the operation returned, only the status is the
		// transport's word on it.
		if (RestErrors.isFailure(result)) {
			return withMediaType(operationFlavor,
					Response.status(RestErrors.statusFor(operationFlavor, (Diagnostic) result)).entity(result));
		}
		int status = operationFlavor.getReturnCodes().isEmpty() ? 200 : operationFlavor.getReturnCodes().get(0);
		// A value of an Ecore data type as the literal of that type (#368):
		// the text a reader's data type takes back, not what toString says.
		Object written = Invocations.asWritten(result,
				operationFlavor.getOperation() == null ? null : operationFlavor.getOperation().getReturnValue());
		return withMediaType(operationFlavor, Response.status(status).entity(withContext(written)));
	}

	/**
	 * The answer, plus whatever it needs in order to be readable (#88).
	 *
	 * <p>An operation's contract can say what it returns. It cannot say
	 * "and the contracts that value points at", and a document carrying
	 * only the value leaves those references pointing nowhere. The rule
	 * for what travels is {@link ResultDocument}'s, and it is a wire
	 * decision rather than a dispatcher's — this method only applies it.
	 *
	 * <p>A value that needs nothing is returned unwrapped, so the common
	 * case is the single-root document it always was.
	 */
	private static Object withContext(Object result) {
		if (result instanceof Collection<?> several && several.stream().allMatch(EObject.class::isInstance)) {
			// Many values (#302): one document, the values in order and
			// then their context — never a bare list, which has no writer.
			List<EObject> values = several.stream().map(EObject.class::cast).toList();
			return new XmiBundle(ResultDocument.rootsOfAll(values));
		}
		if (!(result instanceof EObject value)) {
			return result;
		}
		List<EObject> roots = ResultDocument.roots(value);
		return roots.size() > 1 ? new XmiBundle(roots) : result;
	}

	private static Response withMediaType(RestOperationFlavor operationFlavor, Response.ResponseBuilder answer) {
		if (!operationFlavor.getProduces().isEmpty()) {
			return answer.type(MediaType.valueOf(operationFlavor.getProduces().get(0))).build();
		}
		return answer.build();
	}

	/**
	 * A declared error answers with the status its flavor binds to it. One
	 * the contract does not declare is a 500 — the provider failed, and
	 * the reason is for its log ({@link UndeclaredFailures}).
	 */
	private static Response failed(RestOperationFlavor operationFlavor, ServiceOperation operation,
			Throwable failure) {
		for (RestExceptionBinding binding : operationFlavor.getExceptionBindings()) {
			ServiceException declared = binding.getException();
			if (DeclaredErrors.raises(failure, declared)) {
				return Response.status(binding.getStatus()).entity(String.valueOf(failure.getMessage())).type(TEXT).build();
			}
		}
		return undeclared(operation, failure);
	}

	private static Response undeclared(ServiceOperation operation, Throwable failure) {
		return Response.serverError().entity(UndeclaredFailures.told(operation.getName(), failure)).type(TEXT).build();
	}
}
