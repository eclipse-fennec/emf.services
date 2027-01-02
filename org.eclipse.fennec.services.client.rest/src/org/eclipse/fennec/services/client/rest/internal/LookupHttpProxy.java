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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.fennec.services.ConsumerCapability;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.LocalServiceRegistry;
import org.eclipse.fennec.services.Property;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.broker.core.BrokerLookup;
import org.eclipse.fennec.services.fingerprint.ServiceImplementationFingerprint;
import org.eclipse.fennec.services.xmi.codec.XmiBundle;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.propertytypes.ServiceDescription;

import jakarta.ws.rs.client.Invocation;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.MediaType;

/**
 * REST proxy for {@link BrokerLookup}. The endpoint returns a multi-
 * root XMI document (envelope + sibling interfaces) which we
 * deserialise as an {@link XmiBundle} and project to the role
 * interface's slice-shaped API.
 *
 * <p>{@link #getImplementationForReference(ServiceReference)} walks
 * the containment chain of the reference (which is still attached to
 * the deserialised envelope) — no second HTTP call required.
 */
@Component(
		configurationPid = RestTransport.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE,
		service = BrokerLookup.class,
		property = "ddsr.broker.transport=rest")
@ServiceDescription("DDSR BrokerLookup REST proxy")
public final class LookupHttpProxy implements BrokerLookup {

	private static final Logger LOG = Logger.getLogger(LookupHttpProxy.class.getName());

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

	/** What the contracts found pin and this framework cannot read, fetched before anyone reads a payload (#354). */
	@Reference(name = "payloadModels")
	private PayloadModelFetch payloadModels;

	@Override
	public ServiceReference getServiceReference(String interfaceName) {
		List<ServiceReference> refs = getServiceReferences(interfaceName, null, null);
		return refs.isEmpty() ? null : refs.get(0);
	}

	@Override
	public List<ServiceReference> getServiceReferences(String interfaceName, String filter,
			ConsumerCapability capability) {
		return lookup(interfaceName, filter, capability);
	}

	@Override
	public List<ServiceReference> getAllServiceReferences(String interfaceName, String filter,
			ConsumerCapability capability) {
		// REST endpoint does not differentiate visibility-bypassing
		// lookups from regular ones; clients with admin needs should
		// talk to the broker in-process.
		return lookup(interfaceName, filter, capability);
	}

	@Override
	public ServiceImplementation getImplementationForReference(ServiceReference reference) {
		if (reference == null || reference.getProvider() == null) {
			return null;
		}
		// The envelope returned by /references carries the provider tree
		// with its (hit) implementations as containment children. The model
		// has no reference→implementation pointer, so a provider with more
		// than one implementation — two versions under one provider name —
		// is disambiguated by the im1 decoration the broker put on the
		// reference (ddsr.impl.fingerprint); a single implementation needs
		// no key.
		List<ServiceImplementation> implementations = reference.getProvider().getImplementations();
		if (implementations.isEmpty()) {
			return null;
		}
		if (implementations.size() == 1) {
			return implementations.get(0);
		}
		String im1 = implementationFingerprintOf(reference);
		if (im1 != null) {
			for (ServiceImplementation candidate : implementations) {
				if (im1.equals(ServiceImplementationFingerprint.fingerprint(candidate))) {
					return candidate;
				}
			}
		}
		LOG.warning(() -> "[DDSR-Client] none of the " + implementations.size() + " implementations of provider "
				+ reference.getProvider().getName() + " is the one reference " + reference.getId() + " names ("
				+ im1 + "); taking the first");
		return implementations.get(0);
	}

	private static String implementationFingerprintOf(ServiceReference reference) {
		for (Property property : reference.getProperties()) {
			if ("ddsr.impl.fingerprint".equals(property.getName()) && property instanceof StringProperty sp) {
				return sp.getValue();
			}
		}
		return null;
	}

	// ------------------------------------------------------------

	private List<ServiceReference> lookup(String interfaceName, String filter, ConsumerCapability capability) {
		WebTarget t = UrlValues.query(tx.target().path("references"), "interface", interfaceName);
		if (filter != null && !filter.isBlank()) {
			t = UrlValues.query(t, "filter", filter);
		}
		if (capability != null && !capability.getSupportedFlavors().isEmpty()) {
			t = UrlValues.query(t, "flavors", flavorCsv(capability.getSupportedFlavors()));
		}
		if (capability != null && capability.getConsumerId() != null && !capability.getConsumerId().isBlank()) {
			t = UrlValues.query(t, "consumerId", capability.getConsumerId());
		}
		String requestedFingerprint = requestedFingerprint(capability);
		if (requestedFingerprint != null) {
			t = UrlValues.query(t, "fingerprint", requestedFingerprint);
		}
		XmiBundle bundle = CatalogHttpProxy.readDocument(tx.send("BrokerLookup/getServiceReferences",
				t.request(MediaType.APPLICATION_XML), Invocation.Builder::get));
		LocalServiceRegistry envelope = null;
		for (EObject root : bundle.roots()) {
			if (root instanceof LocalServiceRegistry) {
				envelope = (LocalServiceRegistry) root;
				break;
			}
		}
		if (envelope == null) {
			return Collections.emptyList();
		}
		payloadModels.ensureOffered(offersIn(envelope, bundle));
		return new ArrayList<>(envelope.getReferences());
	}

	/** What each registration found offers, in the order of the answer; then the contracts no reference leads to. */
	private List<PayloadModelFetch.Offer> offersIn(LocalServiceRegistry envelope, XmiBundle bundle) {
		List<PayloadModelFetch.Offer> offers = new ArrayList<>();
		for (ServiceReference reference : envelope.getReferences()) {
			ServiceImplementation implementation = getImplementationForReference(reference);
			if (implementation != null) {
				offers.add(new PayloadModelFetch.Offer(reference.getId(),
						List.copyOf(implementation.getServiceInterfaces())));
			}
		}
		offers.add(new PayloadModelFetch.Offer(null, contractsIn(bundle)));
		return offers;
	}

	/** The contracts a lookup answer carries: its sibling roots, and what the implementations name. */
	static Set<ServiceInterface> contractsIn(XmiBundle bundle) {
		Set<ServiceInterface> contracts = new LinkedHashSet<>();
		for (EObject root : bundle.roots()) {
			if (root instanceof ServiceInterface contract) {
				contracts.add(contract);
			} else if (root instanceof LocalServiceRegistry registry) {
				for (ServiceReference reference : registry.getReferences()) {
					if (reference.getProvider() != null) {
						for (ServiceImplementation implementation : reference.getProvider().getImplementations()) {
							contracts.addAll(implementation.getServiceInterfaces());
						}
					}
				}
			}
		}
		return contracts;
	}

	static String flavorCsv(List<FlavorKind> kinds) {
		StringBuilder sb = new StringBuilder();
		for (FlavorKind k : kinds) {
			if (sb.length() > 0) {
				sb.append(',');
			}
			sb.append(k.getName());
		}
		return sb.toString();
	}

	/**
	 * Contract addressing (ACQUISITION.md §11.2): a
	 * {@code ddsr.fingerprint} StringProperty on the capability travels
	 * as the {@code fingerprint} query parameter.
	 */
	static String requestedFingerprint(ConsumerCapability capability) {
		if (capability == null) {
			return null;
		}
		for (Property property : capability.getProperties()) {
			if ("ddsr.fingerprint".equals(property.getName())
					&& property instanceof StringProperty sp
					&& sp.getValue() != null && !sp.getValue().isBlank()) {
				return sp.getValue();
			}
		}
		return null;
	}
}
