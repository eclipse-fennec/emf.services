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

package org.eclipse.fennec.services.rsa.internal;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.rsa.upkeep.InOrder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.event.Event;
import org.osgi.service.event.EventAdmin;
import org.osgi.service.remoteserviceadmin.EndpointDescription;
import org.osgi.service.remoteserviceadmin.ExportReference;
import org.osgi.service.remoteserviceadmin.ImportReference;
import org.osgi.service.remoteserviceadmin.RemoteConstants;
import org.osgi.service.remoteserviceadmin.RemoteServiceAdminEvent;
import org.osgi.service.remoteserviceadmin.RemoteServiceAdminListener;

/**
 * What this admin has exported and imported, and who gets told.
 *
 * <p>The admin service itself is bundle-scoped — the specification wants
 * a bundle's registrations closed when it lets go of the service, and
 * one instance per bundle is how that is known. But
 * {@code getExportedServices()} answers for the whole implementation,
 * and an endpoint exported by two bundles is one endpoint. So the
 * bookkeeping lives here, once, and every instance reads it.
 *
 * <p>Every change is an event: to each {@link RemoteServiceAdminListener}
 * directly, and to Event Admin under
 * {@code org/osgi/service/remoteserviceadmin/<TYPE>} when there is one
 * (122.7). A listener that throws is logged and skipped — the others
 * still hear.
 */
@Component(service = Registrations.class)
public class Registrations {

	private static final Logger LOG = Logger.getLogger(Registrations.class.getName());

	private static final String TOPIC_PREFIX = "org/osgi/service/remoteserviceadmin/";

	// Listeners and Event Admin are the audience, not the setup: anyone
	// may register a listener at any time, and Event Admin is there or it
	// is not. That is what dynamic is for — and bound through methods, so
	// a change is something this component is told about rather than
	// something it reads out of a field and hopes is current.
	@Reference(cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC)
	void addListener(RemoteServiceAdminListener listener) {
		listeners.add(listener);
	}

	void removeListener(RemoteServiceAdminListener listener) {
		listeners.remove(listener);
	}

	private final List<RemoteServiceAdminListener> listeners = new CopyOnWriteArrayList<>();

	@Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC)
	void setEventAdmin(EventAdmin eventAdmin) {
		this.eventAdmin.set(eventAdmin);
	}

	void unsetEventAdmin(EventAdmin eventAdmin) {
		this.eventAdmin.compareAndSet(eventAdmin, null);
	}

	private final AtomicReference<EventAdmin> eventAdmin = new AtomicReference<>();

	/** Guarded by {@link #news}, as is the order of the events about them. */
	private final Set<ExportedService> exported = new LinkedHashSet<>();

	private final Set<ImportedService> imported = new LinkedHashSet<>();

	private final InOrder news = new InOrder();

	/** The endpoints that are up, by what they were exported as. */
	private final SharedExports shared = new SharedExports();

	private Bundle self;

	@Activate
	void activate(BundleContext context) {
		self = context.getBundle();
	}

	SharedExports shared() {
		return shared;
	}

	Collection<ExportReference> exports() {
		synchronized (news) {
			return List.copyOf(exported);
		}
	}

	Collection<ImportReference> imports() {
		synchronized (news) {
			return List.copyOf(imported);
		}
	}

	/** One that was closed before it got here never was, for anybody listening. */
	void exported(ExportedService registration) {
		synchronized (news) {
			if (!registration.isOpen()) {
				return;
			}
			exported.add(registration);
			tell(exportEvent(RemoteServiceAdminEvent.EXPORT_REGISTRATION, registration), registration.description());
		}
		news.run();
	}

	void exportClosed(ExportedService registration) {
		synchronized (news) {
			if (!exported.remove(registration)) {
				return;
			}
			tell(exportEvent(RemoteServiceAdminEvent.EXPORT_UNREGISTRATION, registration),
					registration.description());
		}
		news.run();
	}

	void exportUpdated(ExportedService registration) {
		tell(exportEvent(RemoteServiceAdminEvent.EXPORT_UPDATE, registration), registration.description());
		news.run();
	}

	void exportFailed(ExportedService registration, Throwable failure) {
		tell(new RemoteServiceAdminEvent(RemoteServiceAdminEvent.EXPORT_ERROR, self, registration, failure), null);
		news.run();
	}

	void imported(ImportedService registration) {
		synchronized (news) {
			if (!registration.isOpen()) {
				return;
			}
			imported.add(registration);
			tell(importEvent(RemoteServiceAdminEvent.IMPORT_REGISTRATION, registration), registration.description());
		}
		news.run();
	}

	void importClosed(ImportedService registration) {
		synchronized (news) {
			if (!imported.remove(registration)) {
				return;
			}
			tell(importEvent(RemoteServiceAdminEvent.IMPORT_UNREGISTRATION, registration),
					registration.description());
		}
		news.run();
	}

	void importUpdated(ImportedService registration) {
		tell(importEvent(RemoteServiceAdminEvent.IMPORT_UPDATE, registration), registration.description());
		news.run();
	}

	void importFailed(ImportedService registration, Throwable failure) {
		tell(new RemoteServiceAdminEvent(RemoteServiceAdminEvent.IMPORT_ERROR, self, registration, failure),
				registration.description());
		news.run();
	}

	private RemoteServiceAdminEvent exportEvent(int type, ExportedService registration) {
		return new RemoteServiceAdminEvent(type, self, registration, null);
	}

	private RemoteServiceAdminEvent importEvent(int type, ImportedService registration) {
		return new RemoteServiceAdminEvent(type, self, registration, null);
	}

	private void tell(RemoteServiceAdminEvent event, EndpointDescription endpoint) {
		news.add(() -> fire(event, endpoint));
	}

	private void fire(RemoteServiceAdminEvent event, EndpointDescription endpoint) {
		for (RemoteServiceAdminListener listener : listeners) {
			try {
				listener.remoteAdminEvent(event);
			} catch (RuntimeException | LinkageError failure) {
				LOG.log(Level.WARNING, "[DDSR] a RemoteServiceAdminListener threw on " + topicOf(event.getType()),
						failure);
			}
		}
		EventAdmin admin = eventAdmin.get();
		if (admin != null) {
			admin.postEvent(asEvent(event, endpoint));
		}
	}

	/** The Event Admin form of an RSA event, with the properties 122.7 lists. */
	private Event asEvent(RemoteServiceAdminEvent event, EndpointDescription endpoint) {
		Map<String, Object> properties = new HashMap<>();
		properties.put("bundle", self);
		properties.put("bundle.id", self.getBundleId());
		properties.put("bundle.symbolicname", self.getSymbolicName());
		properties.put("bundle.version", self.getVersion());
		properties.put("event", event);
		properties.put("timestamp", System.currentTimeMillis());
		Throwable cause = event.getException();
		if (cause != null) {
			properties.put("cause", cause);
			properties.put("exception", cause);
			properties.put("exception.class", cause.getClass().getName());
			if (cause.getMessage() != null) {
				properties.put("exception.message", cause.getMessage());
			}
		}
		if (endpoint != null) {
			properties.put(RemoteConstants.ENDPOINT_SERVICE_ID, endpoint.getServiceId());
			properties.put(RemoteConstants.ENDPOINT_FRAMEWORK_UUID, endpoint.getFrameworkUUID());
			properties.put(RemoteConstants.ENDPOINT_ID, endpoint.getId());
			properties.put(Constants.OBJECTCLASS, endpoint.getInterfaces().toArray(String[]::new));
			properties.put(RemoteConstants.SERVICE_IMPORTED_CONFIGS,
					endpoint.getConfigurationTypes().toArray(String[]::new));
		}
		return new Event(TOPIC_PREFIX + topicOf(event.getType()), properties);
	}

	private static String topicOf(int type) {
		return switch (type) {
		case RemoteServiceAdminEvent.IMPORT_REGISTRATION -> "IMPORT_REGISTRATION";
		case RemoteServiceAdminEvent.EXPORT_REGISTRATION -> "EXPORT_REGISTRATION";
		case RemoteServiceAdminEvent.EXPORT_UNREGISTRATION -> "EXPORT_UNREGISTRATION";
		case RemoteServiceAdminEvent.IMPORT_UNREGISTRATION -> "IMPORT_UNREGISTRATION";
		case RemoteServiceAdminEvent.IMPORT_ERROR -> "IMPORT_ERROR";
		case RemoteServiceAdminEvent.EXPORT_ERROR -> "EXPORT_ERROR";
		case RemoteServiceAdminEvent.EXPORT_WARNING -> "EXPORT_WARNING";
		case RemoteServiceAdminEvent.IMPORT_WARNING -> "IMPORT_WARNING";
		case RemoteServiceAdminEvent.IMPORT_UPDATE -> "IMPORT_UPDATE";
		case RemoteServiceAdminEvent.EXPORT_UPDATE -> "EXPORT_UPDATE";
		default -> "UNKNOWN_" + type;
		};
	}
}
