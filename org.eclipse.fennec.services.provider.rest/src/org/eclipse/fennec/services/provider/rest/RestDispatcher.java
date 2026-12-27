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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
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
import org.eclipse.fennec.services.invocation.JavaValues;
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
import org.eclipse.fennec.services.flavor.rest.RestRoutes;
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
import jakarta.ws.rs.Encoded;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HEAD;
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
	private final Limits limits;
	private final RestRoutes routes;

	/** The one body beyond the backstop this dispatcher reads at a time. */
	final Semaphore largeBodies = new Semaphore(1);

	/** The most {@code max.body.bytes} may ask for: 64 MiB. */
	static final long CEILING = 64L * 1024 * 1024;

	/** Seconds a caller turned away for a concurrent large body is told to wait. */
	static final int RETRY_AFTER_SECONDS = 5;
	private final Map<String, RestBroadcast> broadcasts = new ConcurrentHashMap<>();

	private final OpenStreams streams;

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
		this(flavor, implementations, contract, resourceSets, tracer, enforce, Limits.DEFAULT);
	}

	/**
	 * @param limits what this contract spends on its callers: a deployment's
	 *        statement, where it configures the distribution
	 */
	RestDispatcher(RestFlavor flavor, Implementations implementations, String contract,
			ComponentServiceObjects<ResourceSet> resourceSets, CallTracer tracer, boolean enforce,
			Limits limits) {
		long requested = WireBody.effective(limits.maxBodyBytes());
		if (requested > CEILING) {
			LOG.warning("[DDSR] max.body.bytes for " + contract + " asks for " + requested
					+ " bytes, more than the ceiling of " + CEILING + "; a body is read up to " + CEILING);
			requested = CEILING;
		}
		this.maxBodyBytes = requested;
		this.limits = limits;
		this.streams = new OpenStreams(limits.maxStreams());
		this.flavor = flavor;
		this.routes = RestRoutes.of(flavor);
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
	public void get(@Encoded @PathParam("path") String path, @Context UriInfo uriInfo, @Context HttpHeaders headers,
			@Suspended AsyncResponse response) {
		answer("GET", path, uriInfo, headers, null, response);
	}

	@POST
	@Path("{path:.*}")
	public void post(@Encoded @PathParam("path") String path, @Context UriInfo uriInfo, @Context HttpHeaders headers,
			@Suspended AsyncResponse response, InputStream entity) {
		answer("POST", path, uriInfo, headers, entity, response);
	}

	@PUT
	@Path("{path:.*}")
	public void put(@Encoded @PathParam("path") String path, @Context UriInfo uriInfo, @Context HttpHeaders headers,
			@Suspended AsyncResponse response, InputStream entity) {
		answer("PUT", path, uriInfo, headers, entity, response);
	}

	@DELETE
	@Path("{path:.*}")
	public void delete(@Encoded @PathParam("path") String path, @Context UriInfo uriInfo, @Context HttpHeaders headers,
			@Suspended AsyncResponse response, InputStream entity) {
		answer("DELETE", path, uriInfo, headers, entity, response);
	}

	/**
	 * Whether a reading operation answers, and as what — never the answer of
	 * one that streams: without a body nobody would ever read it to its end.
	 * Said here, because Jakarta REST otherwise calls the {@code GET} method
	 * and throws its body away.
	 */
	@HEAD
	@Path("{path:.*}")
	public void head(@Encoded @PathParam("path") String path, @Context UriInfo uriInfo, @Context HttpHeaders headers,
			@Suspended AsyncResponse response) {
		answer("HEAD", path, uriInfo, headers, null, response);
	}

	/**
	 * Answers a request, on this thread where the answer is there soon and on
	 * another where the service gives it much later or it is a stream. Either way
	 * the thread goes back to the server as soon as it has nothing to do.
	 */
	private void answer(String httpMethod, String path, UriInfo uriInfo, HttpHeaders headers, InputStream entity,
			AsyncResponse response) {
		CompletableFuture<Response> answer = call(httpMethod, path, query(uriInfo), headers::getHeaderString, entity);
		if (soon(answer)) {
			StreamAnswers.send(answer.join(), response);
			return;
		}
		answer.thenAccept(late -> {
			try {
				StreamAnswers.send(late, response);
			} catch (RuntimeException lost) {
				// The whiteboard reloads every application whenever one
				// comes or goes, and Jersey answers nothing through one
				// that was replaced. The request thread waited for the answer
				// as long as it may hold up that reload, and with it every
				// other caller.
				LOG.log(Level.WARNING, "[DDSR] the late answer to " + httpMethod + " " + path + " of " + contract
						+ " is lost: the application was reloaded in the meantime", lost);
			}
		});
		// The response filters run where the answer is written. What they
		// clear there is still bound here, on a thread of the server's pool.
		CallPrincipal.clear();
		CallOrigin.clear();
	}

	/**
	 * What a reading request would be answered with, without a stream being
	 * opened: for a resource that serves a contract under paths of its own
	 * ({@link #serving}).
	 *
	 * @param path below the contract's base, still encoded
	 */
	public Response head(String path, UriInfo uriInfo, HttpHeaders headers) {
		return dispatch("HEAD", path, query(uriInfo), headers::getHeaderString, null);
	}

	/**
	 * How long a request waits for a service that answers later. Most do so
	 * at once, and while the request lasts no reload can lose their answer;
	 * a reload is held up for no longer than this.
	 */
	static final long SOON_MILLIS = 2_000;

	private static boolean soon(CompletableFuture<Response> answer) {
		try {
			answer.get(SOON_MILLIS, TimeUnit.MILLISECONDS);
		} catch (TimeoutException | ExecutionException notYet) {
			return answer.isDone();
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
		return answer.isDone();
	}

	/**
	 * A reading request, answered to the caller: for a resource that serves
	 * a contract under paths of its own ({@link #serving}). An answer that
	 * may be a stream is sent with {@link StreamAnswers}.
	 *
	 * @param path below the contract's base, still encoded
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

	/** The answer of {@link #call}, waited for. */
	Response dispatch(String httpMethod, String path, Function<String, List<String>> queryValues,
			Function<String, String> headerValue, InputStream entity) {
		return call(httpMethod, path, queryValues, headerValue, entity).join();
	}

	/**
	 * The whole decision, in the terms the model is written in rather
	 * than in Jakarta REST's: which operation, which arguments, what to
	 * answer. The annotated methods above only translate a request into
	 * these terms.
	 *
	 * @return never fails; done already unless the service answers later
	 */
	private CompletableFuture<Response> call(String httpMethod, String path,
			Function<String, List<String>> queryValues, Function<String, String> headerValue, InputStream entity) {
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
		Optional<RestRoute> route = routes.match(HEAD.equals(httpMethod) ? "GET" : httpMethod, path);
		try (CallSpan span = tracer.serving(spanName(route, httpMethod),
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
			CloudEvent request;
			try {
				request = CloudEventCodec.fromHeaders(headerValue::apply, headerValue.apply(HttpHeaders.CONTENT_TYPE));
			} catch (RuntimeException malformed) {
				span.attribute(STATUS, "400");
				return CompletableFuture.completedFuture(
						refused(400, "the ce- headers are no CloudEvent: " + malformed.getMessage()));
			}
			CompletableFuture<Response> answer = dispatchBound(route, httpMethod, path, queryValues, headerValue,
					entity).thenApply(plain -> withReplyEnvelope(plain, request));
			// A span ends on the thread it began on, and that is this one: a
			// call answered later ends it with the dispatch, as over
			// messaging.
			if (answer.isDone()) {
				span.attribute(STATUS, String.valueOf(answer.join().getStatus()));
			}
			return answer;
		} finally {
			CallOrigin.clear();
		}
	}

	private static final String HEAD = "HEAD";

	private static final String STATUS = "http.response.status_code";

	private static Response refused(int status, String reason) {
		return Response.status(status).entity(reason).type(TEXT).build();
	}

	/**
	 * What to call this call in a trace: the contract and the operation,
	 * which is what a reader wants to group by — never the path, whose
	 * variables would make every call a name of its own.
	 */
	private String spanName(Optional<RestRoute> route, String httpMethod) {
		return route.map(matched -> matched.operationFlavor().getOperation())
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

	private CompletableFuture<Response> dispatchBound(Optional<RestRoute> route, String httpMethod, String path,
			Function<String, List<String>> queryValues, Function<String, String> headerValue, InputStream entity) {
		if (route.isEmpty()) {
			return CompletableFuture.completedFuture(
					refused(404, "no operation of this contract answers " + httpMethod + " " + path));
		}
		RestOperationFlavor operationFlavor = route.get().operationFlavor();
		ServiceOperation operation = operationFlavor.getOperation();

		// Before the body is read: a caller who may not call the operation
		// learns nothing about what it would have accepted.
		Response refused = enforce ? refusal(operation) : null;
		if (refused != null) {
			return CompletableFuture.completedFuture(refused);
		}
		if (HEAD.equals(httpMethod) && RestStreams.streams(operation)) {
			return CompletableFuture.completedFuture(Response.ok().type(RestStreams.MEDIA_TYPE).build());
		}

		// The one body beyond the backstop this dispatcher reads at a time
		// (#333, #355): held until the call is answered, because that is
		// how long the bytes are held.
		LargeBody large = new LargeBody();
		CompletableFuture<Response> answer = null;
		try {
			answer = dispatchRouted(route.get(), operationFlavor, operation, queryValues, headerValue, entity, large);
			return answer.whenComplete((answered, never) -> large.release());
		} finally {
			if (answer == null) {
				large.release();
			}
		}
	}

	private CompletableFuture<Response> dispatchRouted(RestRoute route, RestOperationFlavor operationFlavor,
			ServiceOperation operation, Function<String, List<String>> queryValues,
			Function<String, String> headerValue, InputStream entity, LargeBody large) {
		Map<String, Object> arguments;
		try {
			arguments = argumentsOf(route, operationFlavor, queryValues, headerValue, entity, large);
		} catch (Refused refused) {
			return CompletableFuture.completedFuture(refused.answer);
		}

		if (RestStreams.streams(operation) && streams.full()) {
			LOG.warning("[DDSR] " + limits.maxStreams() + " streams of " + contract
					+ " are open; the next is refused (max.streams)");
			return CompletableFuture.completedFuture(Response.status(503)
					.header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS)
					.entity("too many open streams; try again").type(TEXT).build());
		}
		if (operation.getReturnValue() != null && operation.getReturnValue().getDelivery() == Delivery.BROADCAST) {
			// The receiver's own parameters, beside the contract: what it
			// says about itself, for a service that wants to know.
			Map<String, String> receiver = queryValues instanceof QueryParameters query ? query.firstValues()
					: Map.of();
			// The answer is written on another thread, and who receives it is
			// known on this one.
			Principal caller = CallPrincipal.current();
			return CompletableFuture.completedFuture(Response.ok(broadcastOf(operationFlavor, operation).receiver(
					() -> toReceivers(caller, receivers -> receivers.joined(operation.getName(), receiver)),
					() -> toReceivers(caller, receivers -> receivers.left(operation.getName(), receiver))),
					RestStreams.MEDIA_TYPE).build());
		}
		ServiceObjects<Object> serviceObjects = implementations.get();
		Object service = serviceObjects == null ? null : serviceObjects.getService();
		if (service == null) {
			// Not there, or found and gone again before it could be taken,
			// which is the same to a caller.
			return CompletableFuture.completedFuture(refused(503, "no service implements " + contract + " here"));
		}
		if (RestStreams.streams(operation)) {
			return CompletableFuture
					.completedFuture(stream(operationFlavor, operation, arguments, serviceObjects, service));
		}
		CompletableFuture<Response> later = null;
		try {
			Object returned = invoke(service, operation, arguments);
			if (answersLater(returned)) {
				later = later(operationFlavor, operation, returned, serviceObjects, service);
				return later;
			}
			// A failure comes out as a throw would, so a declared error is
			// the same error either way.
			return CompletableFuture.completedFuture(answer(operationFlavor, AsyncReturns.settled(returned)));
		} catch (InvocationTargetException failure) {
			return CompletableFuture.completedFuture(failed(operationFlavor, failure.getCause()));
		} catch (ReflectiveOperationException | RuntimeException failure) {
			return CompletableFuture.completedFuture(undeclared(operation, failure));
		} finally {
			if (later == null) {
				release(serviceObjects, service);
			}
		}
	}

	/** A holder of an answer (osgi.async) that has none yet. */
	private static boolean answersLater(Object returned) {
		return AsyncReturns.isPending(returned) && !(returned instanceof Future<?> future && future.isDone());
	}

	/** How a call that is answered later turned out. */
	private record Outcome(Object value, Throwable failure) {
	}

	/** Where an answer that came later is written: the thread that settled it is the service's. */
	private static final Executor LATER = answer -> Thread.ofVirtual().name("fennec-rest-late").start(answer);

	/**
	 * The answer of a service that gives it later: the request thread does
	 * not wait for it. The service is held until the answer is there, or
	 * until nobody waits for it any more.
	 */
	private CompletableFuture<Response> later(RestOperationFlavor operationFlavor, ServiceOperation operation,
			Object returned, ServiceObjects<Object> serviceObjects, Object service) {
		CompletableFuture<Outcome> outcome = new CompletableFuture<>();
		Runnable wait = () -> AsyncReturns.whenDone(returned,
				(value, failure) -> outcome.complete(new Outcome(value, failure)));
		Thread waiting = null;
		if (returned instanceof Future<?> && !(returned instanceof CompletionStage<?>)) {
			// A plain Future tells nobody when it is done: somebody waits.
			waiting = Thread.ofVirtual().name("fennec-rest-future").start(wait);
		} else {
			wait.run();
		}
		if (limits.answerSeconds() > 0) {
			outcome.orTimeout(limits.answerSeconds(), TimeUnit.SECONDS);
		}
		Thread waited = waiting;
		return outcome.handleAsync((settled, late) -> {
			try {
				if (late != null) {
					if (waited != null) {
						waited.interrupt();
					}
					LOG.warning("[DDSR] " + contract + "/" + operation.getName() + " has not answered within "
							+ limits.answerSeconds() + " s; the caller is told 504 (answer.timeout.seconds)");
					return refused(504, operation.getName() + " did not answer in time");
				}
				return settled.failure() != null ? failed(operationFlavor, settled.failure())
						: answer(operationFlavor, settled.value());
			} catch (RuntimeException unanswerable) {
				return failed(operationFlavor, unanswerable);
			} finally {
				release(serviceObjects, service);
			}
		}, LATER);
	}

	/** A request the contract cannot take, with the answer that says why. */
	private static final class Refused extends Exception {

		private static final long serialVersionUID = 1L;

		private final transient Response answer;

		Refused(Response answer) {
			super(null, null, false, false);
			this.answer = answer;
		}
	}

	private Map<String, Object> argumentsOf(RestRoute route, RestOperationFlavor operationFlavor,
			Function<String, List<String>> queryValues, Function<String, String> headerValue, InputStream entity,
			LargeBody large) throws Refused {
		Object body;
		try {
			body = body(operationFlavor, TimedBody.of(entity, limits.bodySeconds(), System::nanoTime), large);
		} catch (BodyBusy busy) {
			throw new Refused(Response.status(503).header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS)
					.entity("another large request body is being read; try again").type(TEXT).build());
		} catch (TimedBody.Late late) {
			throw new Refused(refused(408, late.getMessage()));
		} catch (WebApplicationException refusal) {
			// The codec's own word on its refusal — 413 for a body over
			// the limit, 400 for one it cannot read. Caught here, before
			// the catch below would call both unreadable: too large is
			// something a caller can act on, and only if it is told.
			throw new Refused(refused(refusal.getResponse().getStatus(), refusal.getMessage()));
		} catch (IOException | RuntimeException undecodable) {
			throw new Refused(refused(400, "the request body is not readable as what the contract declares: "
					+ undecodable.getMessage()));
		}
		Map<String, Object> arguments;
		try {
			arguments = RestArguments.of(operationFlavor, route.pathVariables(), queryValues, headerValue, body);
		} catch (IllegalArgumentException unreadable) {
			throw new Refused(refused(400, unreadable.getMessage()));
		}
		Optional<String> missing = missingRequired(operationFlavor.getOperation(), arguments);
		if (missing.isPresent()) {
			throw new Refused(refused(400, missing.get() + " is required"));
		}
		return arguments;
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
		values = implementations.whileThere(serviceObjects.getServiceReference(), reported(operation, values),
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
				Flows.whenOver(reported(operation, values), () -> release(serviceObjects, service)),
				"the broadcast of " + contract + "/" + operation.getName());
	}

	/** The same stream; a failure its contract does not declare is said here once, not only to who receives it. */
	private Flow.Publisher<Object> reported(ServiceOperation operation, Flow.Publisher<Object> values) {
		return Flows.mapFailure(values, failure -> {
			if (DeclaredErrors.raisedBy(operation, failure).isEmpty()) {
				LOG.log(Level.WARNING, "[DDSR] the stream of " + contract + "/" + operation.getName()
						+ " failed with an error its contract does not declare", failure);
			}
			return failure;
		});
	}

	private byte[] document(EObject root, String contentType) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		XmiCodec.write(out, resourceSets, contentType, ResultDocument.roots(root));
		return out.toByteArray();
	}

	/** A failure as the result a messaging answer would carry: a declared error under its code. */
	private ServiceInvocationResult thrown(ServiceOperation operation,
			Throwable failure) {
		Optional<ServiceException> declared = DeclaredErrors.raisedBy(operation, failure);
		if (declared.isEmpty()) {
			return Invocations.failure(UndeclaredFailures.told(operation.getName(), failure, limits.readable()), 0);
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
			// A byte[] may be null in Java, but its elements may not, and that
			// is all a derived contract says about it.
			if (!parameter.isOptional() && arguments.get(parameter.getName()) == null
					&& !Invocations.isBytes(parameter)) {
				return Optional.of(parameter.getName());
			}
		}
		return Optional.empty();
	}

	/** How much of a body nobody asked for is read. */
	private static final int IGNORED_BYTES = 8192;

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
		if (entity == null) {
			return null;
		}
		if (bound == null) {
			// To its end all the same: an answer that overtakes the end of
			// its request makes the HTTP server close the connection, and
			// the next call on it is lost.
			entity.readNBytes(IGNORED_BYTES);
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
						"the body carries no ServiceInvocation, and the operation takes several values in it"));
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
	 * No result and an empty list are both 204 (no bytes are not: they are
	 * a value); the rest is the declared success code, in the first media type the flavor says it
	 * produces — that statement is the contract's, not this dispatcher's
	 * guess from the result's Java type.
	 */
	private static Response answer(RestOperationFlavor operationFlavor, Object result) {
		Parameter returned = operationFlavor.getOperation() == null ? null
				: operationFlavor.getOperation().getReturnValue();
		if (result == null || JavaValues.isSeveral(result) && JavaValues.elementsOf(result).isEmpty()
				&& !Invocations.isBytes(returned)) {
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
		Object written = Invocations.asWritten(result, returned);
		if (JavaValues.isSeveral(written)
				&& !JavaValues.elementsOf(written).stream().allMatch(EObject.class::isInstance)
				|| Invocations.isBytes(returned)) {
			// Several values that are no models have no text of their own:
			// they travel as they do over messaging, whatever media type
			// the flavor names for one value.
			return Response.status(status).type(MediaType.APPLICATION_XML_TYPE)
					.entity(new XmiBundle(Invocations.result(written, returned))).build();
		}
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
		if (JavaValues.isSeveral(result)) {
			// Many values (#302): one document, the values in order and
			// then their context — never a bare list, which has no writer.
			List<EObject> values = JavaValues.elementsOf(result).stream().map(EObject.class::cast).toList();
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
	private Response failed(RestOperationFlavor operationFlavor, Throwable failure) {
		for (RestExceptionBinding binding : operationFlavor.getExceptionBindings()) {
			ServiceException declared = binding.getException();
			if (DeclaredErrors.raises(failure, declared)) {
				return refused(binding.getStatus(),
						failure.getMessage() == null ? declared.getName() : failure.getMessage());
			}
		}
		if (DeclaredErrors.raisedBy(operationFlavor.getOperation(), failure).isPresent()) {
			// Declared, and only without a status of its own: it keeps its message.
			return refused(500, messageOf(failure));
		}
		return undeclared(operationFlavor.getOperation(), failure);
	}

	private Response undeclared(ServiceOperation operation, Throwable failure) {
		return refused(500, UndeclaredFailures.told(operation.getName(), failure, limits.readable()));
	}

	/** What a failure says, and its kind where it says nothing. */
	private static String messageOf(Throwable failure) {
		return failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
	}
}
