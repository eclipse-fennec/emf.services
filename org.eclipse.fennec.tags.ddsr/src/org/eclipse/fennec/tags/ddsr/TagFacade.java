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

package org.eclipse.fennec.tags.ddsr;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.common.util.TreeIterator;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.SecurityRequirement;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.broker.core.BrokerSessions;
import org.eclipse.fennec.services.common.CallGuard;
import org.eclipse.fennec.services.common.CallPrincipal;
import org.eclipse.fennec.services.provider.rest.RestDispatcher;
import org.eclipse.fennec.services.provider.rest.StreamAnswers;
import org.eclipse.fennec.services.xmi.codec.XmiCodec;
import org.eclipse.fennec.tags.service.TagService;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.jakartars.whiteboard.propertytypes.JakartarsApplicationSelect;
import org.osgi.service.jakartars.whiteboard.propertytypes.JakartarsName;
import org.osgi.service.jakartars.whiteboard.propertytypes.JakartarsResource;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.Encoded;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HEAD;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.container.AsyncResponse;
import jakarta.ws.rs.container.Suspended;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

/**
 * The broker's consumer API under a tag (#279): {@code <broker>/scoped/<tag>}
 * answers {@code /references}, {@code /events}, {@code /catalog} and
 * {@code /consumers} exactly as the broker does, with only what the tag
 * covers. A consumer needs no code of its own — another broker URL.
 *
 * <p>Served from the broker's own documents, run per tag by the
 * same {@link RestDispatcher} the generic distribution uses, so placement,
 * documents and stream frames are the broker's. Two things differ: only
 * the reading operations are offered, and the role asked for is not the
 * broker's {@code service-consumer} but {@code tags-consumer} — whoever
 * holds only that sees the registry through tags and nothing else. It is
 * asked for before anything else is looked at. The facade itself reaches
 * the broker in-process.
 *
 * <p>Who may see which tag is decided in front of this — by the gateway
 * and OPA, from the path ({@code /scoped/<tag>/…}). The facade decides
 * nothing about access; it narrows the answers to the tag.
 */
@JakartarsResource
@JakartarsApplicationSelect("(osgi.jakartars.name=" + TagFacadeApplication.NAME + ")")
@JakartarsName("fennec-tags-facade-resource")
@Component(service = TagFacade.class, configurationPid = "org.eclipse.fennec.tags.ddsr.facade",
		configurationPolicy = ConfigurationPolicy.REQUIRE)
@Designate(ocd = TagFacade.Config.class)
@Path("/")
public class TagFacade {

	private static final Logger LOG = Logger.getLogger(TagFacade.class.getName());

	/** The segment the facade lives under, before the tag path. */
	public static final String SCOPED = "scoped";

	/** The role whoever reads through the facade holds. */
	public static final String ROLE = "tags-consumer";

	/** The mode in which nobody is asked who they are. */
	private static final String OPEN = "none";

	@ObjectClassDefinition(name = "Fennec tag facade", description = "The broker's consumer API under a tag.")
	public @interface Config {

		@AttributeDefinition(name = "Authentication mode",
				description = "The broker's mode — bearer, bearer-optional, mtls or none — from the same placeholder.")
		String auth_mode() default "bearer";
	}

	/** One of the broker's consumer contracts, as the facade offers it. */
	private record Served(String document, String contract, Set<String> operations) {
	}

	private static final Map<String, Served> SERVED = Map.of(
			"references", new Served("broker-lookup-api.xmi", "BrokerLookup", Set.of("getServiceReferences")),
			"events", new Served("broker-events-api.xmi", "BrokerEvents", Set.of("events")),
			"catalog", new Served("broker-catalog-api.xmi", "BrokerCatalog", Set.of("listCatalog", "getCatalogEntry")));

	/** One of the broker's documents, as the facade serves it; shared by all tags, and only read. */
	private record Offer(RestFlavor flavor, String contract) {
	}

	private final TagService tags;

	private final TagScopes scopes;

	private final AutoCloseable changes;

	private final Map<String, Offer> offers = new ConcurrentHashMap<>();

	private final ScopedSessions sessions;

	/** The broker's implementation of each of its contracts, once found. */
	private final Map<String, Held> held = new ConcurrentHashMap<>();

	/** A service of the broker's, and where it was found — gone when its bundle is. */
	private record Held(ServiceReference<?> reference, Object service) {
	}

	private final ComponentServiceObjects<ResourceSet> resourceSets;

	private final BundleContext context;

	private final String mode;

	@Activate
	public TagFacade(Config config, BundleContext context, @Reference TagService tags,
			@Reference BrokerSessions sessions,
			@Reference(target = "(emf.name=services)") ComponentServiceObjects<ResourceSet> resourceSets) {
		this.tags = tags;
		this.sessions = new ScopedSessions(sessions, resourceSets);
		this.resourceSets = resourceSets;
		this.context = context;
		this.mode = config.auth_mode();
		this.scopes = new TagScopes(tags, this::build);
		this.changes = tags.onChange(scopes::changed);
		LOG.info("[Tags] the broker's consumer API under a tag: /" + SCOPED + "/<tag>/…, mode " + mode);
	}

	/** The facade goes: the event streams it still writes end with it. */
	@Deactivate
	void deactivate() {
		try {
			changes.close();
		} catch (Exception closeFailure) {
			LOG.log(Level.FINE, "[Tags] closing a subscription failed", closeFailure);
		}
		scopes.close();
		held.values().forEach(this::giveBack);
	}

	@GET
	@Path("{tag: .+?}/{api: references|events|catalog}{rest: (/.*)?}")
	public void get(@PathParam("tag") String tag, @PathParam("api") String api,
			@Encoded @PathParam("rest") String rest, @Context UriInfo uriInfo, @Context HttpHeaders headers, @Suspended AsyncResponse response) {
		Response refused = refusal();
		StreamAnswers.send(refused != null ? refused
				: scopes.dispatcher(tag, api).get(rest == null ? "" : rest, uriInfo, headers), response);
	}

	/** Answered without opening a stream nobody would read. */
	@HEAD
	@Path("{tag: .+?}/{api: references|events|catalog}{rest: (/.*)?}")
	public Response head(@PathParam("tag") String tag, @PathParam("api") String api,
			@Encoded @PathParam("rest") String rest, @Context UriInfo uriInfo, @Context HttpHeaders headers) {
		Response refused = refusal();
		return refused != null ? refused : scopes.dispatcher(tag, api).head(rest == null ? "" : rest, uriInfo, headers);
	}

	@PUT
	@Path("{tag: .+?}/consumers/{consumerId}")
	@Consumes(MediaType.APPLICATION_XML)
	@Produces(MediaType.APPLICATION_XML)
	public Response putSession(@PathParam("tag") String tag, @PathParam("consumerId") String consumerId,
			InputStream entity) throws IOException {
		Response refused = refusal();
		return refused != null ? refused : sessions.put(consumerId, entity);
	}

	@GET
	@Path("{tag: .+?}/consumers/{consumerId}")
	@Produces(MediaType.APPLICATION_XML)
	public Response getSession(@PathParam("tag") String tag, @PathParam("consumerId") String consumerId) {
		Response refused = refusal();
		return refused != null ? refused : sessions.get(consumerId);
	}

	@DELETE
	@Path("{tag: .+?}/consumers/{consumerId}")
	@Produces(MediaType.APPLICATION_XML)
	public Response deleteSession(@PathParam("tag") String tag, @PathParam("consumerId") String consumerId) {
		Response refused = refusal();
		return refused != null ? refused : sessions.delete(consumerId);
	}

	// ------------------------------------------------------------------

	/** The role, before the tag: who may not use the facade learns nothing about the tree. {@code null} to go on. */
	private Response refusal() {
		if (OPEN.equals(mode)) {
			return null;
		}
		Principal caller = CallPrincipal.current();
		return CallGuard.check("this", List.of(ROLE), caller == null ? null : caller.getScopes())
				.map(refused -> refused.unauthenticated()
						? Response.status(refused.status()).header(HttpHeaders.WWW_AUTHENTICATE, "Bearer").build()
						: Response.status(refused.status()).entity(refused.reason()).type(MediaType.TEXT_PLAIN)
								.build())
				.orElse(null);
	}

	private RestDispatcher build(String api, String tag, Set<String> shown) {
		Offer offer = offers.get(api);
		if (offer == null) {
			offer = offer(SERVED.get(api));
			offers.put(api, offer);
		}
		Supplier<Object> broker = brokerImplementation(offer.contract());
		Object implementation = switch (api) {
			case "references" -> new ScopedLookup(broker, tags, tag, shown);
			case TagScopes.EVENTS -> new ScopedEvents(broker, tags, tag, shown);
			default -> new ScopedCatalog(broker, tags, tag);
		};
		return RestDispatcher.serving(offer.flavor(), implementation, offer.contract() + " under " + tag, resourceSets,
				mode);
	}

	private Offer offer(Served served) {
		List<EObject> roots = document(served.document());
		ServiceProvider provider = (ServiceProvider) roots.get(0);
		ServiceInterface contract = (ServiceInterface) roots.get(1);
		RestFlavor flavor = (RestFlavor) provider.getImplementations().get(0).getFlavors().get(0);
		flavor.getOperationFlavors().removeIf(operationFlavor -> !(operationFlavor instanceof RestOperationFlavor rest)
				|| rest.getOperation() == null || !served.operations().contains(rest.getOperation().getName()));
		// The role is asked for in one place, refusal(), and it is another
		// one than the broker's: what the document demands is not held
		// against the caller a second time.
		List<EObject> demands = new ArrayList<>();
		for (TreeIterator<EObject> all = contract.eAllContents(); all.hasNext();) {
			if (all.next() instanceof SecurityRequirement requirement) {
				demands.add(requirement);
			}
		}
		EcoreUtil.removeAll(demands);
		return new Offer(flavor, contract.getName());
	}

	/** The broker's own document, as a copy of the facade's. */
	private List<EObject> document(String name) {
		for (Bundle bundle : context.getBundles()) {
			if ("org.eclipse.fennec.services.broker.rest".equals(bundle.getSymbolicName())) {
				URL entry = bundle.getEntry(name);
				if (entry != null) {
					try (InputStream in = entry.openStream()) {
						List<EObject> roots = XmiCodec.readBundle(in, resourceSets).roots();
						return new ArrayList<>(EcoreUtil.copyAll(roots));
					} catch (IOException unreadable) {
						throw new IllegalStateException("cannot read the broker's " + name, unreadable);
					}
				}
			}
		}
		throw new IllegalStateException("the broker's " + name + " is not in this framework");
	}

	/**
	 * The broker's implementation of one of its contracts, found when it is
	 * used and kept while it is there. It is the object the broker's own
	 * distribution calls, found the way that distribution finds it.
	 */
	private Supplier<Object> brokerImplementation(String contract) {
		String filter = "(&(ddsr.contract=" + contract + ")(!(ddsr.distribution=*)))";
		return () -> {
			Held known = held.get(contract);
			if (known != null && known.reference().getBundle() != null) {
				return known.service();
			}
			try {
				ServiceReference<?>[] found = context.getServiceReferences((String) null, filter);
				if (found == null || found.length == 0) {
					return null;
				}
				Object service = context.getService(found[0]);
				if (service != null) {
					Held before = held.put(contract, new Held(found[0], service));
					if (before != null) {
						giveBack(before);
					}
				}
				return service;
			} catch (InvalidSyntaxException impossible) {
				throw new IllegalStateException(impossible);
			}
		};
	}

	private void giveBack(Held one) {
		try {
			context.ungetService(one.reference());
		} catch (IllegalStateException stopped) {
			LOG.log(Level.FINE, "[Tags] the bundle is stopped, its services are given back already", stopped);
		}
	}
}
