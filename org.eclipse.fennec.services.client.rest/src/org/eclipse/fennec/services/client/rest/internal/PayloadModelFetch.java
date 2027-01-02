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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.util.InternalEList;
import org.eclipse.fennec.emf.osgi.configurator.EPackageConfigurator;
import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.eclipse.fennec.services.ModelReference;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.xmi.codec.ConfinedResourceSet;
import org.eclipse.fennec.services.xmi.codec.EcoreDocuments;
import org.eclipse.fennec.services.xmi.codec.WireBody;
import org.osgi.framework.BundleContext;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * The consumer's half of the payload models (#354): what a contract pins
 * and this framework cannot read, fetched from the broker and registered
 * as a dynamic package.
 *
 * <p>A typed consumer has the generated model and never gets here: a
 * package that is registered — globally, or as an {@link EPackage}
 * service by emf.osgi — is not fetched. What remains is a consumer that
 * has only the contract, such as a gateway or a generic invoker. For it
 * this does what the TypeScript client does on {@code consumer.find}:
 * every pinned model it lacks comes from {@code GET /models} in the
 * pinned version, and so do the packages those refer to by nsURI, in
 * whatever version the broker's source gives.
 *
 * <p>A fetched package is registered the way emf.osgi registers a dynamic
 * one: as an {@link EPackage} and an {@link EPackageConfigurator} service
 * with {@code emf.registration=dynamic}, so that every ResourceSet emf.osgi
 * hands out can read it, and in the global registry.
 *
 * <p><strong>A fetched package always yields (#371).</strong> It stands in
 * for a model this framework does not have, and only for as long as it does
 * not: as soon as someone else registers the nsURI — an {@link EPackage}
 * service that is not one of these, which is how emf.osgi offers a
 * generated model, or another package in the global registry — the fetched
 * one is withdrawn everywhere. Two packages with one nsURI side by side
 * mean two {@code EClass}es of one name, and an object of the one is not
 * an object of the other (an application that creates instances of its
 * generated model and a resource set that reads the fetched one cannot
 * save). Nor does a fetched package ever replace an entry it finds: not
 * in the global registry, not in a registry emf.osgi configures, and its
 * configurator takes out only itself.
 *
 * <p><strong>A fetched package follows its provider (#468).</strong> A
 * provider that is updated registers again and may pin another version of
 * the same nsURI. If the broker has that version, the fetched package is
 * exchanged for it, together with the fetched packages that refer to it:
 * those would go on pointing at the classes of the old one. Only one
 * version of an nsURI can be read at a time, so while two providers pin
 * different ones, the registration seen last counts. Each registration
 * causes at most one exchange, which is what keeps the two from being
 * exchanged for each other on every lookup.
 *
 * <p><strong>Nodes share what they fetched.</strong> A framework can read
 * only one package per nsURI, so a second node finds the model the first one
 * fetched. It goes with the last node that uses it.
 *
 * <p>A model the broker does not have is logged, not thrown: the
 * operations that carry no payload of it still work, and the one that
 * does fails where its payload is read, naming the package.
 */
@Component(service = PayloadModelFetch.class, configurationPid = RestTransport.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE)
public final class PayloadModelFetch {

	/** The largest model a broker may take in ({@code max.body.bytes} goes no further). */
	private static final long MAX_MODEL_BYTES = 64L * 1024 * 1024;

	/** How many models one lookup may bring, with everything they refer to. */
	static final int MAX_MODELS = 1000;

	private static final Logger LOG = Logger.getLogger(PayloadModelFetch.class.getName());

	/** The broker's answer to one question for a model: the Ecore, or nothing. */
	interface Broker {
		Optional<byte[]> fetch(String nsURI, String fingerprint);
	}

	/** Whether this framework can read a package already, and with which instance. */
	interface Known extends Function<String, EPackage> {
	}

	private final Broker broker;
	private final Known known;
	private final BundleContext context;

	/** Guards the map below and what its values hold. Only for a look and a change: nothing else is called under it. */
	private static final Object STATE = new Object();

	/** Fetched by any node of this framework and registered, by nsURI. */
	private static final Map<String, Fetched> FETCHED = new HashMap<>();

	/**
	 * Held while models are fetched, so that two lookups do not each get a
	 * copy of one package. Never while something is registered: that runs
	 * other bundles' code, which may be waiting for a lookup.
	 */
	private static final ReentrantLock FETCHING = new ReentrantLock();

	/** How many registrations a package remembers; forgetting one costs at most one more exchange. */
	private static final int MAX_FOLLOWED = 1000;

	/** Guarded by {@link #STATE}. */
	private boolean closed;

	/** nsURI + " " + fingerprint pinned while another version is used: said once at WARNING. */
	private final Set<String> passedOver = ConcurrentHashMap.newKeySet();

	/** nsURI + " " + fingerprint the broker did not have: said once at WARNING. */
	private final Set<String> missing = ConcurrentHashMap.newKeySet();

	private static final class Fetched {

		final EPackage ePackage;
		/** The nsURIs it refers to; whoever uses this one uses them as well. */
		final Set<String> refersTo;
		/** The version it was asked for in, {@code null} when it was only referred to. Guarded by {@link #STATE}. */
		String fingerprint;
		/** What it was read from, and is read from again when a package it refers to is exchanged. */
		final byte[] document;
		/** What it was exchanged for, or {@code null}. */
		final EPackage predecessor;
		/** The references it has followed already, in this version and those before. Guarded by {@link #STATE}. */
		final Set<String> followed = Collections.newSetFromMap(new LinkedHashMap<>() {

			private static final long serialVersionUID = 1L;

			@Override
			protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
				return size() > MAX_FOLLOWED;
			}
		});
		final Set<PayloadModelFetch> users = new HashSet<>();
		List<ServiceRegistration<?>> services = List.of();
		boolean withdrawn;

		Fetched(Read read, String fingerprint, EPackage predecessor) {
			this.ePackage = read.ePackage();
			this.refersTo = read.refersTo();
			this.document = read.document();
			this.fingerprint = fingerprint;
			this.predecessor = predecessor;
		}
	}

	/** A package as the broker gave it, not registered yet. */
	private record Read(EPackage ePackage, Set<String> refersTo, byte[] document) {
	}

	/**
	 * The contracts one registration offers.
	 *
	 * @param referenceId the reference the broker made for it, or
	 *        {@code null} for contracts that came without one; those never
	 *        exchange a package
	 */
	record Offer(String referenceId, Collection<ServiceInterface> contracts) {
	}

	@Activate
	public PayloadModelFetch(BundleContext context,
			@Reference(name = "transport") RestTransport tx) {
		this(viaRest(tx), registeredIn(context), context);
	}

	/**
	 * This part shares the transport's configuration, which is what makes
	 * it one per node (#397). The transport takes what changed; there is
	 * nothing to take here, and without this a new timeout would rebuild it.
	 */
	@Modified
	void modified() {
	}

	PayloadModelFetch(Broker broker, Known known, BundleContext context) {
		this.broker = broker;
		this.known = known;
		this.context = context;
		this.arrivals = context == null ? null : this::arrived;
		if (context != null) {
			try {
				context.addServiceListener(arrivals, "(&(" + "objectClass=" + EPackage.class.getName() + ")("
						+ EMFNamespaces.EMF_MODEL_NSURI + "=*))");
			} catch (InvalidSyntaxException impossible) {
				throw new IllegalStateException(impossible);
			}
		}
	}

	/** Hears every EPackage service that names its nsURI, to give way to it. */
	private final ServiceListener arrivals;

	private void arrived(ServiceEvent event) {
		if (event.getType() != ServiceEvent.REGISTERED) {
			return;
		}
		ServiceReference<?> reference = event.getServiceReference();
		if (isOurs(reference)) {
			return;
		}
		for (String nsURI : nsURIsOf(reference.getProperty(EMFNamespaces.EMF_MODEL_NSURI))) {
			yieldTo(nsURI, "an EPackage service of bundle " + reference.getBundle().getSymbolicName());
		}
	}

	/** This class registers the only EPackage services of this bundle. */
	private boolean isOurs(ServiceReference<?> reference) {
		return context.getBundle().equals(reference.getBundle());
	}

	private static List<String> nsURIsOf(Object property) {
		if (property instanceof String one) {
			return List.of(one);
		}
		if (property instanceof String[] several) {
			return List.of(several);
		}
		if (property instanceof Collection<?> several) {
			return several.stream().map(String::valueOf).toList();
		}
		return List.of();
	}

	/**
	 * Withdraws a fetched package because the framework now has its own:
	 * its services go, and it leaves the global registry if it is still the
	 * one there.
	 */
	void yieldTo(String nsURI, String other) {
		Fetched own;
		synchronized (STATE) {
			own = FETCHED.remove(nsURI);
		}
		if (own == null) {
			return;
		}
		withdraw(nsURI, own);
		LOG.info(() -> "[DDSR-Client] payload model " + nsURI + " fetched from the broker gives way to " + other);
	}

	private static void withdraw(String nsURI, Fetched own) {
		List<ServiceRegistration<?>> services;
		synchronized (STATE) {
			own.withdrawn = true;
			services = own.services;
			own.services = List.of();
		}
		unregister(services);
		EPackage.Registry.INSTANCE.remove(nsURI, own.ePackage);
	}

	private static void unregister(List<ServiceRegistration<?>> services) {
		for (ServiceRegistration<?> service : services) {
			try {
				service.unregister();
			} catch (IllegalStateException alreadyGone) {
				// the framework is stopping
			}
		}
	}

	/** Gives way to every package someone else has put into the global registry since it was fetched. */
	private void yieldToTheGlobalRegistry() {
		Map<String, Fetched> all;
		synchronized (STATE) {
			all = Map.copyOf(FETCHED);
		}
		all.forEach((nsURI, own) -> {
			Object now = EPackage.Registry.INSTANCE.get(nsURI);
			// Its predecessor is there for the moment it takes to exchange them.
			if (now != null && now != own.ePackage && now != own.predecessor) {
				yieldTo(nsURI, "the package in the global registry");
			}
		});
	}

	/** The largest model a broker can be configured to take ({@code DDSR_MODELS_MAX_BYTES}). */
	private static final Long LARGEST_MODEL = 64L * 1024 * 1024;

	private static Broker viaRest(RestTransport tx) {
		return (nsURI, fingerprint) -> {
			var target = UrlValues.query(tx.target().path("models"), "nsURI", nsURI);
			if (fingerprint != null && !fingerprint.isBlank()) {
				target = UrlValues.query(target, "fingerprint", fingerprint);
			}
			Response r = tx.send("BrokerModels/fetch", target.request(MediaType.APPLICATION_XML)
					.property(AnswerLimits.MAX_BYTES, LARGEST_MODEL),
					request -> request.get());
			try {
				if (r.getStatus() == Response.Status.OK.getStatusCode()) {
					try (InputStream ecore = r.readEntity(InputStream.class)) {
						return Optional.of(WireBody.readFully(ecore, MAX_MODEL_BYTES));
					} catch (IOException broken) {
						throw new UncheckedIOException(broken);
					}
				}
				if (r.getStatus() != Response.Status.NOT_FOUND.getStatusCode()) {
					LOG.warning(() -> "[DDSR-Client] the broker answered " + r.getStatus() + " for the payload model "
							+ nsURI + (r.hasEntity() ? ": " + r.readEntity(String.class) : ""));
				}
				return Optional.empty();
			} finally {
				r.close();
			}
		};
	}

	/**
	 * Known means registered: in the global registry, or as an EPackage
	 * service — which is how emf.osgi offers a generated model, and how
	 * this class offers what it fetched.
	 */
	static Known registeredIn(BundleContext context) {
		return nsURI -> {
			EPackage global = EPackage.Registry.INSTANCE.getEPackage(nsURI);
			if (global != null) {
				return global;
			}
			try {
				var references = context.getServiceReferences(EPackage.class,
						"(" + EMFNamespaces.EMF_MODEL_NSURI + "=" + escape(nsURI) + ")");
				for (var reference : references) {
					EPackage service = context.getService(reference);
					if (service != null) {
						context.ungetService(reference);
						return service;
					}
				}
			} catch (InvalidSyntaxException notAFilter) {
				LOG.log(Level.FINE, "[DDSR-Client] nsURI not usable in a filter: " + nsURI, notAFilter);
			}
			return null;
		};
	}

	private static String escape(String value) {
		StringBuilder escaped = new StringBuilder(value.length());
		for (char c : value.toCharArray()) {
			if (c == '\\' || c == '(' || c == ')' || c == '*') {
				escaped.append('\\');
			}
			escaped.append(c);
		}
		return escaped.toString();
	}

	@Deactivate
	void deactivate() {
		if (context != null) {
			try {
				context.removeServiceListener(arrivals);
			} catch (IllegalStateException stopping) {
				// the framework is stopping
			}
		}
		Map<String, Fetched> unused = new HashMap<>();
		synchronized (STATE) {
			closed = true;
			FETCHED.forEach((nsURI, own) -> {
				if (own.users.remove(this) && own.users.isEmpty()) {
					unused.put(nsURI, own);
				}
			});
			FETCHED.keySet().removeAll(unused.keySet());
		}
		unused.forEach(PayloadModelFetch::withdraw);
	}

	/** nsURIs of the fetched packages this node uses, for tests and diagnostics. */
	Set<String> fetched() {
		synchronized (STATE) {
			Set<String> used = new HashSet<>();
			FETCHED.forEach((nsURI, own) -> {
				if (own.users.contains(this)) {
					used.add(nsURI);
				}
			});
			return used;
		}
	}

	/**
	 * Fetches and registers what these contracts pin and this framework
	 * cannot read. Cheap when nothing is missing: no broker call is made.
	 */
	public void ensure(Collection<ServiceInterface> contracts) {
		ensureOffered(List.of(new Offer(null, contracts)));
	}

	/**
	 * The same for what a lookup found, and exchanges the fetched packages
	 * a registration not seen before pins in another version (#468).
	 *
	 * @param offers in the order of the lookup, the latest registration last
	 */
	void ensureOffered(List<Offer> offers) {
		yieldToTheGlobalRegistry();
		if (moved(offers).isEmpty() && wanted(offers).isEmpty()) {
			return;
		}
		Map<String, Fetched> old = new LinkedHashMap<>();
		Map<String, Fetched> fresh = new LinkedHashMap<>();
		FETCHING.lock();
		try {
			// Asked again: whoever held the lock may have brought it. The
			// exchange first, so that what is new refers to the new version.
			exchange(moved(offers), old, fresh);
			fresh.putAll(fetchAll(wanted(offers)));
			// What was fetched for these registrations has followed them.
			moved(offers);
		} finally {
			FETCHING.unlock();
		}
		// The new one before the old one goes: a payload read meanwhile
		// finds one of them.
		fresh.forEach(this::register);
		old.forEach(PayloadModelFetch::withdraw);
	}

	/** The fetched packages these offers pin in another version, by nsURI, and the references that say so. */
	private Map<String, Moved> moved(List<Offer> offers) {
		Map<String, Moved> moved = new LinkedHashMap<>();
		synchronized (STATE) {
			for (Offer offer : offers) {
				if (offer.referenceId() == null) {
					continue;
				}
				for (ServiceInterface contract : offer.contracts()) {
					if (contract == null) {
						continue;
					}
					for (ModelReference model : contract.getModels()) {
						follow(offer.referenceId(), model.getNsURI(), model.getFingerprint(), moved);
					}
				}
			}
		}
		return moved;
	}

	/** Under {@link #STATE}. */
	private void follow(String referenceId, String nsURI, String pin, Map<String, Moved> moved) {
		Fetched own = nsURI == null ? null : FETCHED.get(nsURI);
		if (own == null || pin == null || pin.isBlank()) {
			return;
		}
		boolean same = pin.equals(own.fingerprint);
		if (own.followed.contains(referenceId)) {
			if (!same && !moved.containsKey(nsURI) && passedOver.add(nsURI + " " + pin)) {
				LOG.warning(() -> "[DDSR-Client] payload model " + nsURI + " is pinned at " + pin + " and at "
						+ own.fingerprint + " by providers registered at the same time; only " + own.fingerprint
						+ ", pinned by the one seen last, can be read here");
			}
			return;
		}
		if (same) {
			own.followed.add(referenceId);
			// A later registration than one that pins another version.
			Moved overtaken = moved.remove(nsURI);
			if (overtaken != null) {
				own.followed.addAll(overtaken.followed());
			}
			return;
		}
		Set<String> followed = new LinkedHashSet<>();
		Moved before = moved.get(nsURI);
		if (before != null) {
			followed.addAll(before.followed());
		}
		followed.add(referenceId);
		moved.put(nsURI, new Moved(pin, followed));
	}

	/**
	 * A fetched package that is pinned in another version now.
	 *
	 * @param followed the references whose turn this is
	 */
	private record Moved(String fingerprint, Set<String> followed) {
	}

	/**
	 * Fetches the other version of these packages, and reads again every
	 * fetched package that refers to one of them. All of it or nothing
	 * changes: when one of them cannot be read, everything stays.
	 *
	 * @param old   gets what is to be withdrawn
	 * @param fresh gets what is to be registered in its place
	 */
	private void exchange(Map<String, Moved> moved, Map<String, Fetched> old, Map<String, Fetched> fresh) {
		if (moved.isEmpty()) {
			return;
		}
		// Asked one by one first: a version the broker lacks does not hold
		// up the others, and the same document needs no exchange at all.
		Map<String, byte[]> documents = new HashMap<>();
		Map<String, String> wanted = new LinkedHashMap<>();
		moved.forEach((nsURI, to) -> ask(nsURI, to.fingerprint()).ifPresent(document -> {
			if (isTheSameDocument(nsURI, document, to)) {
				return;
			}
			documents.put(nsURI, document);
			wanted.put(nsURI, to.fingerprint());
		}));
		if (wanted.isEmpty()) {
			return;
		}
		Set<String> repinned = Set.copyOf(wanted.keySet());
		Map<String, Fetched> replaced = withWhatRefersTo(repinned);
		replaced.forEach((nsURI, own) -> {
			if (!repinned.contains(nsURI)) {
				documents.put(nsURI, own.document);
				wanted.put(nsURI, own.fingerprint);
			}
		});
		Map<String, Read> read = readAll(wanted, replaced.keySet(), documents);
		if (!read.keySet().containsAll(replaced.keySet())) {
			LOG.warning(() -> "[DDSR-Client] the payload models " + repinned + " stay in the version they have:"
					+ " not all of " + replaced.keySet() + " can be read");
			return;
		}
		synchronized (STATE) {
			if (closed || replaced.entrySet().stream().anyMatch(was -> FETCHED.get(was.getKey()) != was.getValue())) {
				// One of them gave way meanwhile; the next lookup looks again.
				return;
			}
			read.forEach((nsURI, one) -> {
				Fetched was = replaced.get(nsURI);
				if (was == null && FETCHED.containsKey(nsURI)) {
					return;
				}
				Fetched own = new Fetched(one, wanted.get(nsURI), was == null ? null : was.ePackage);
				if (was != null) {
					own.users.addAll(was.users);
					own.followed.addAll(was.followed);
					old.put(nsURI, was);
				}
				own.users.add(this);
				FETCHED.put(nsURI, own);
				fresh.put(nsURI, own);
			});
			repinned.forEach(nsURI -> fresh.get(nsURI).followed.addAll(moved.get(nsURI).followed()));
			// What a replaced package refers to now is used by whoever used it.
			fresh.values().forEach(own -> own.refersTo.forEach(referred -> {
				Fetched target = FETCHED.get(referred);
				if (target != null) {
					target.users.addAll(own.users);
				}
			}));
		}
		old.keySet().forEach(nsURI -> LOG.info(() -> "[DDSR-Client] payload model " + nsURI + " is exchanged: "
				+ (repinned.contains(nsURI) ? "a provider pins it at " + wanted.get(nsURI) + " now"
						: "it refers to one that is")));
	}

	/** Whether that version is what is registered already; then only its fingerprint was not known. */
	private static boolean isTheSameDocument(String nsURI, byte[] document, Moved to) {
		synchronized (STATE) {
			Fetched own = FETCHED.get(nsURI);
			if (own == null || !Arrays.equals(own.document, document)) {
				return false;
			}
			own.fingerprint = to.fingerprint();
			own.followed.addAll(to.followed());
			return true;
		}
	}

	/** These packages and every fetched one that refers to them, directly or not. */
	private static Map<String, Fetched> withWhatRefersTo(Set<String> nsURIs) {
		Map<String, Fetched> all = new LinkedHashMap<>();
		synchronized (STATE) {
			nsURIs.forEach(nsURI -> {
				if (FETCHED.containsKey(nsURI)) {
					all.put(nsURI, FETCHED.get(nsURI));
				}
			});
			boolean found = true;
			while (found) {
				found = false;
				for (Map.Entry<String, Fetched> one : FETCHED.entrySet()) {
					if (!all.containsKey(one.getKey())
							&& one.getValue().refersTo.stream().anyMatch(all::containsKey)) {
						all.put(one.getKey(), one.getValue());
						found = true;
					}
				}
			}
		}
		return all;
	}

	/** What these contracts pin and this framework lacks; of what is fetched already, this node becomes a user. */
	private Map<String, String> wanted(List<Offer> offers) {
		Map<String, String> wanted = new LinkedHashMap<>();
		for (Offer offer : offers) {
			for (ServiceInterface contract : offer.contracts()) {
				if (contract == null) {
					continue;
				}
				for (ModelReference model : contract.getModels()) {
					String nsURI = model.getNsURI();
					if (nsURI == null || nsURI.isBlank() || use(nsURI) != null || known.apply(nsURI) != null) {
						continue;
					}
					String pin = model.getFingerprint() == null ? "" : model.getFingerprint();
					if (offer.referenceId() != null && !pin.isBlank()) {
						// The latest registration counts.
						wanted.put(nsURI, pin);
					} else {
						wanted.putIfAbsent(nsURI, pin);
					}
				}
			}
		}
		return wanted;
	}

	/** The fetched package of this nsURI, which this node uses from now on, or {@code null}. */
	private EPackage use(String nsURI) {
		synchronized (STATE) {
			Fetched own = FETCHED.get(nsURI);
			if (own == null) {
				return null;
			}
			if (!closed && own.users.add(this)) {
				own.refersTo.forEach(this::use);
			}
			return own.ePackage;
		}
	}

	private Map<String, Fetched> fetchAll(Map<String, String> wanted) {
		if (wanted.isEmpty()) {
			return Map.of();
		}
		Map<String, Fetched> fresh = new LinkedHashMap<>();
		readAll(wanted, Set.of(), Map.of()).forEach((nsURI, read) -> {
			// Asked again: the framework may have got its own meanwhile.
			if (known.apply(nsURI) != null) {
				return;
			}
			String pin = wanted.get(nsURI);
			Fetched own = new Fetched(read, pin == null || pin.isBlank() ? null : pin, null);
			synchronized (STATE) {
				if (closed) {
					return;
				}
				own.users.add(this);
				FETCHED.put(nsURI, own);
			}
			fresh.put(nsURI, own);
		});
		return fresh;
	}

	/**
	 * Reads these packages and what they refer to, all in one place so that
	 * they refer to each other. Registers nothing.
	 *
	 * @param replaced  fetched packages that are read anew although this
	 *                  framework has them; all of them are wanted
	 * @param documents what need not be asked of the broker
	 */
	private Map<String, Read> readAll(Map<String, String> wanted, Set<String> replaced, Map<String, byte[]> documents) {
		// Opens nothing: what a package refers to comes from this framework
		// or from the broker, or it stays a reference.
		ConfinedResourceSet resources = new ConfinedResourceSet();
		Map<String, Read> batch = new LinkedHashMap<>();
		Deque<Map.Entry<String, String>> queue = new ArrayDeque<>();
		wanted.forEach((nsURI, pin) -> queue.add(Map.entry(nsURI, pin == null ? "" : pin)));
		int asked = 0;
		while (!queue.isEmpty()) {
			Map.Entry<String, String> next = queue.poll();
			String nsURI = next.getKey();
			if (batch.containsKey(nsURI)) {
				continue;
			}
			if (++asked > MAX_MODELS) {
				LOG.warning(() -> "[DDSR-Client] more than " + MAX_MODELS + " payload models at once, for "
						+ wanted.keySet() + "; the others are not fetched");
				break;
			}
			byte[] document = documents.get(nsURI);
			if (document == null) {
				document = ask(nsURI, next.getValue()).orElse(null);
			}
			EPackage ePackage = document == null ? null : read(resources, nsURI, document);
			if (ePackage == null) {
				continue;
			}
			// What it refers to by nsURI: from this framework when it has
			// it, otherwise from the broker in the version its source has.
			Set<String> refersTo = referredNsURIs(ePackage.eResource());
			batch.put(nsURI, new Read(ePackage, refersTo, document));
			for (String referred : refersTo) {
				if (batch.containsKey(referred) || replaced.contains(referred)) {
					continue;
				}
				EPackage local = localPackage(referred);
				if (local != null) {
					resources.getPackageRegistry().put(referred, local);
				} else {
					queue.add(Map.entry(referred, ""));
				}
			}
		}
		EcoreUtil.resolveAll(resources);
		return batch;
	}

	private EPackage localPackage(String nsURI) {
		EPackage own = use(nsURI);
		return own != null ? own : known.apply(nsURI);
	}

	/** The document the broker has for this version, or nothing, which is logged. */
	private Optional<byte[]> ask(String nsURI, String fingerprint) {
		String pin = fingerprint == null || fingerprint.isBlank() ? null : fingerprint;
		Optional<byte[]> ecore;
		try {
			ecore = broker.fetch(nsURI, pin);
		} catch (RuntimeException unreachable) {
			LOG.log(Level.WARNING, "[DDSR-Client] the payload model " + nsURI + " could not be fetched: "
					+ unreachable.getMessage(), unreachable);
			return Optional.empty();
		}
		if (ecore.isEmpty() && missing.add(nsURI + " " + pin)) {
			LOG.warning(() -> "[DDSR-Client] the broker has no payload model " + nsURI
					+ (pin == null ? "" : " at " + pin) + "; payloads of it cannot be read here");
		}
		return ecore;
	}

	/** The package in this document, or {@code null}, which is logged. */
	private static EPackage read(ConfinedResourceSet resources, String nsURI, byte[] document) {
		EPackage ePackage;
		try {
			ePackage = EcoreDocuments.read(document, URI.createURI(nsURI), resources);
		} catch (IllegalArgumentException unreadable) {
			LOG.log(Level.WARNING, "[DDSR-Client] the payload model " + nsURI + " from the broker is not readable",
					unreadable);
			return null;
		}
		if (!nsURI.equals(ePackage.getNsURI())) {
			LOG.warning(() -> "[DDSR-Client] the broker's answer for " + nsURI + " is not that package");
			resources.getResources().remove(ePackage.eResource());
			return null;
		}
		return ePackage;
	}

	/**
	 * Registers a fetched package. The {@code fp1} it was fetched at is
	 * carried as {@code emf.fingerprint} like on every other EPackage service
	 * (#359); one fetched without a pin has none.
	 */
	private void register(String nsURI, Fetched own) {
		EPackage ePackage = own.ePackage;
		String fingerprint;
		synchronized (STATE) {
			fingerprint = own.fingerprint;
		}
		Map<String, Object> properties = new LinkedHashMap<>();
		if (ePackage.getName() != null) {
			properties.put(EMFNamespaces.EMF_NAME, ePackage.getName());
		}
		properties.put(EMFNamespaces.EMF_MODEL_NSURI, nsURI);
		properties.put(EMFNamespaces.EMF_MODEL_REGISTRATION, EMFNamespaces.MODEL_REGISTRATION_DYNAMIC);
		if (fingerprint != null) {
			properties.put(EMFNamespaces.EMF_MODEL_FINGERPRINT, fingerprint);
		}
		put(EPackage.Registry.INSTANCE, ePackage, own.predecessor);
		List<ServiceRegistration<?>> services = context == null ? List.of()
				: List.of(context.registerService(EPackageConfigurator.class, new Configurator(ePackage, own.predecessor),
						FrameworkUtil.asDictionary(properties)),
						context.registerService(EPackage.class, ePackage, FrameworkUtil.asDictionary(properties)));
		boolean tooLate;
		synchronized (STATE) {
			tooLate = own.withdrawn;
			own.services = tooLate ? List.of() : services;
		}
		if (tooLate) {
			// It had to give way while it was being registered.
			unregister(services);
			EPackage.Registry.INSTANCE.remove(nsURI, ePackage);
			return;
		}
		LOG.info(() -> "[DDSR-Client] payload model " + nsURI + " fetched from the broker and registered");
		ServiceReference<?> other = foreignService(nsURI);
		if (other != null) {
			// It came between the last look and the moment this one could hear of it.
			yieldTo(nsURI, "an EPackage service of bundle " + other.getBundle());
		}
	}

	/** An EPackage service of this nsURI that is not one of these, or {@code null}. */
	private ServiceReference<?> foreignService(String nsURI) {
		if (context == null) {
			return null;
		}
		try {
			for (ServiceReference<?> reference : context.getServiceReferences(EPackage.class,
					"(" + EMFNamespaces.EMF_MODEL_NSURI + "=" + escape(nsURI) + ")")) {
				if (!isOurs(reference)) {
					return reference;
				}
			}
		} catch (InvalidSyntaxException notAFilter) {
			LOG.log(Level.FINE, "[DDSR-Client] nsURI not usable in a filter: " + nsURI, notAFilter);
		}
		return null;
	}

	/** In place of the fetched package it is exchanged for, or where nothing is. */
	private static void put(EPackage.Registry registry, EPackage ePackage, EPackage predecessor) {
		if (predecessor == null || !registry.replace(ePackage.getNsURI(), predecessor, ePackage)) {
			registry.putIfAbsent(ePackage.getNsURI(), ePackage);
		}
	}

	/** Puts the fetched package into every registry emf.osgi configures, and takes it out again. */
	private record Configurator(EPackage ePackage, EPackage predecessor) implements EPackageConfigurator {

		@Override
		public void configureEPackage(EPackage.Registry registry) {
			// Never over an entry that is there: a registry that already
			// knows the nsURI knows it from the model itself.
			put(registry, ePackage, predecessor);
		}

		@Override
		public void unconfigureEPackage(EPackage.Registry registry) {
			// Only itself, never what another configurator put there.
			registry.remove(ePackage.getNsURI(), ePackage);
		}
	}

	/**
	 * The nsURIs a package refers to outside itself: the documents its
	 * proxies name.
	 *
	 * <p>Read without resolving and over stored references only. A derived
	 * list such as {@code eSuperTypes} would be computed here from the
	 * proxies and keep them after they are resolved.
	 */
	static Set<String> referredNsURIs(Resource resource) {
		Set<String> referred = new LinkedHashSet<>();
		for (var contents = resource.getAllContents(); contents.hasNext();) {
			EObject object = contents.next();
			for (EReference reference : object.eClass().getEAllReferences()) {
				if (reference.isContainment() || reference.isContainer() || reference.isDerived()
						|| reference.isTransient()) {
					continue;
				}
				Object value = object.eGet(reference, false);
				Iterable<?> targets = value instanceof InternalEList<?> many ? many.basicList()
						: value == null ? List.of() : List.of(value);
				for (Object target : targets) {
					if (target instanceof InternalEObject proxy && proxy.eIsProxy()) {
						URI document = proxy.eProxyURI().trimFragment();
						if (!document.isEmpty() && !document.equals(resource.getURI())) {
							referred.add(document.toString());
						}
					}
				}
			}
		}
		return referred;
	}
}
