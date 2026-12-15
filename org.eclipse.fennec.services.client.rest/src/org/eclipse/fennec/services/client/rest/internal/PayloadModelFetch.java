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
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.impl.EPackageRegistryImpl;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.util.InternalEList;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.fennec.emf.osgi.configurator.EPackageConfigurator;
import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.eclipse.fennec.services.ModelReference;
import org.eclipse.fennec.services.ServiceInterface;
import org.osgi.framework.BundleContext;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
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
 * hands out can read it, and in the global registry. It stays for the
 * life of this component.
 *
 * <p>A model the broker does not have is logged, not thrown: the
 * operations that carry no payload of it still work, and the one that
 * does fails where its payload is read, naming the package.
 */
@Component(service = PayloadModelFetch.class)
public final class PayloadModelFetch {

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

	/** Fetched and registered here, by nsURI. */
	private final Map<String, Registered> registered = new ConcurrentHashMap<>();

	/** nsURI + " " + fingerprint the broker did not have: said once at WARNING. */
	private final Set<String> missing = ConcurrentHashMap.newKeySet();

	private record Registered(EPackage ePackage, List<ServiceRegistration<?>> services) {
	}

	@Activate
	public PayloadModelFetch(BundleContext context, @Reference RestTransport tx) {
		this(viaRest(tx), registeredIn(context), context);
	}

	PayloadModelFetch(Broker broker, Known known, BundleContext context) {
		this.broker = broker;
		this.known = known;
		this.context = context;
	}

	private static Broker viaRest(RestTransport tx) {
		return (nsURI, fingerprint) -> {
			var target = tx.target().path("models").queryParam("nsURI", nsURI);
			if (fingerprint != null && !fingerprint.isBlank()) {
				target = target.queryParam("fingerprint", fingerprint);
			}
			Response r = tx.send("BrokerModels/fetch", target.request(MediaType.APPLICATION_XML),
					request -> request.get());
			try {
				if (r.getStatus() == Response.Status.OK.getStatusCode()) {
					return Optional.ofNullable(r.readEntity(byte[].class));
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
	private static Known registeredIn(BundleContext context) {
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
		for (Map.Entry<String, Registered> entry : registered.entrySet()) {
			for (ServiceRegistration<?> service : entry.getValue().services()) {
				try {
					service.unregister();
				} catch (IllegalStateException alreadyGone) {
					// the framework is stopping
				}
			}
			EPackage.Registry.INSTANCE.remove(entry.getKey(), entry.getValue().ePackage());
		}
		registered.clear();
	}

	/** nsURIs fetched and registered so far, for tests and diagnostics. */
	Set<String> fetched() {
		return Set.copyOf(registered.keySet());
	}

	/**
	 * Fetches and registers what these contracts pin and this framework
	 * cannot read. Cheap when nothing is missing: no broker call is made.
	 */
	public synchronized void ensure(Collection<ServiceInterface> contracts) {
		Map<String, String> wanted = new LinkedHashMap<>();
		for (ServiceInterface contract : contracts) {
			if (contract == null) {
				continue;
			}
			for (ModelReference model : contract.getModels()) {
				String nsURI = model.getNsURI();
				if (nsURI != null && !nsURI.isBlank() && lacks(nsURI)) {
					wanted.putIfAbsent(nsURI, model.getFingerprint());
				}
			}
		}
		if (wanted.isEmpty()) {
			return;
		}
		ResourceSet resources = new ResourceSetImpl();
		resources.setPackageRegistry(new EPackageRegistryImpl(EPackage.Registry.INSTANCE));
		resources.getResourceFactoryRegistry().getExtensionToFactoryMap()
				.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new EcoreResourceFactoryImpl());
		Map<String, EPackage> batch = new LinkedHashMap<>();
		Deque<Map.Entry<String, String>> queue = new ArrayDeque<>(wanted.entrySet());
		while (!queue.isEmpty()) {
			Map.Entry<String, String> next = queue.poll();
			String nsURI = next.getKey();
			if (batch.containsKey(nsURI)) {
				continue;
			}
			Optional<EPackage> ePackage = fetch(resources, nsURI, next.getValue());
			if (ePackage.isEmpty()) {
				continue;
			}
			batch.put(nsURI, ePackage.get());
			// What it refers to by nsURI: from this framework when it has
			// it, otherwise from the broker in the version its source has.
			for (String referred : referredNsURIs(ePackage.get().eResource())) {
				if (batch.containsKey(referred)) {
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
		batch.forEach(this::register);
	}

	private boolean lacks(String nsURI) {
		return !registered.containsKey(nsURI) && known.apply(nsURI) == null;
	}

	private EPackage localPackage(String nsURI) {
		Registered own = registered.get(nsURI);
		return own != null ? own.ePackage() : known.apply(nsURI);
	}

	private Optional<EPackage> fetch(ResourceSet resources, String nsURI, String fingerprint) {
		String pin = fingerprint == null || fingerprint.isBlank() ? null : fingerprint;
		Optional<byte[]> ecore;
		try {
			ecore = broker.fetch(nsURI, pin);
		} catch (RuntimeException unreachable) {
			LOG.log(Level.WARNING, "[DDSR-Client] the payload model " + nsURI + " could not be fetched: "
					+ unreachable.getMessage(), unreachable);
			return Optional.empty();
		}
		if (ecore.isEmpty()) {
			if (missing.add(nsURI + " " + pin)) {
				LOG.warning(() -> "[DDSR-Client] the broker has no payload model " + nsURI
						+ (pin == null ? "" : " at " + pin) + "; payloads of it cannot be read here");
			}
			return Optional.empty();
		}
		Resource resource = resources.createResource(URI.createURI(nsURI));
		try {
			resource.load(new ByteArrayInputStream(ecore.get()), Map.of());
		} catch (IOException unreadable) {
			LOG.log(Level.WARNING, "[DDSR-Client] the payload model " + nsURI + " from the broker is not readable",
					unreadable);
			resources.getResources().remove(resource);
			return Optional.empty();
		}
		if (resource.getContents().isEmpty() || !(resource.getContents().get(0) instanceof EPackage ePackage)
				|| !nsURI.equals(ePackage.getNsURI())) {
			LOG.warning(() -> "[DDSR-Client] the broker's answer for " + nsURI + " is not that package");
			resources.getResources().remove(resource);
			return Optional.empty();
		}
		return Optional.of(ePackage);
	}

	private void register(String nsURI, EPackage ePackage) {
		Map<String, Object> properties = new LinkedHashMap<>();
		if (ePackage.getName() != null) {
			properties.put(EMFNamespaces.EMF_NAME, ePackage.getName());
		}
		properties.put(EMFNamespaces.EMF_MODEL_NSURI, nsURI);
		properties.put(EMFNamespaces.EMF_MODEL_REGISTRATION, EMFNamespaces.MODEL_REGISTRATION_DYNAMIC);
		EPackage.Registry.INSTANCE.put(nsURI, ePackage);
		List<ServiceRegistration<?>> services = context == null ? List.of()
				: List.of(context.registerService(EPackageConfigurator.class, new Configurator(ePackage),
						FrameworkUtil.asDictionary(properties)),
						context.registerService(EPackage.class, ePackage, FrameworkUtil.asDictionary(properties)));
		registered.put(nsURI, new Registered(ePackage, services));
		LOG.info(() -> "[DDSR-Client] payload model " + nsURI + " fetched from the broker and registered");
	}

	/** Puts the fetched package into every registry emf.osgi configures, and takes it out again. */
	private record Configurator(EPackage ePackage) implements EPackageConfigurator {

		@Override
		public void configureEPackage(EPackage.Registry registry) {
			registry.put(ePackage.getNsURI(), ePackage);
		}

		@Override
		public void unconfigureEPackage(EPackage.Registry registry) {
			registry.remove(ePackage.getNsURI());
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
