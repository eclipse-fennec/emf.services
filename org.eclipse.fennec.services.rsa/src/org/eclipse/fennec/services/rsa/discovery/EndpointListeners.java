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

package org.eclipse.fennec.services.rsa.discovery;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.rsa.spi.EndpointScopes;
import org.eclipse.fennec.services.rsa.spi.OsgiProperties;
import org.eclipse.fennec.services.rsa.upkeep.InOrder;
import org.osgi.framework.Constants;
import org.osgi.service.remoteserviceadmin.EndpointDescription;
import org.osgi.service.remoteserviceadmin.EndpointEvent;
import org.osgi.service.remoteserviceadmin.EndpointEventListener;
import org.osgi.service.remoteserviceadmin.EndpointListener;

/**
 * The endpoint listeners of this framework and what each of them has been
 * told, on behalf of one discovery (122.6.1).
 *
 * <p>A listener names the endpoints it wants with its scope, and the first
 * filter that matches is said along with the news. Endpoints change and so do
 * scopes. What a listener has to hear follows from what it was told before: an
 * endpoint that begins to match is added for it, one that does not match any
 * more has ended to match, and nothing is said twice.
 *
 * <p>Listeners are called one after the other in the order things happened,
 * never under a lock.
 */
@SuppressWarnings("deprecation")
public final class EndpointListeners {

	private static final Logger LOG = Logger.getLogger(EndpointListeners.class.getName());

	private record Told(EndpointDescription endpoint, String filter) {
	}

	@FunctionalInterface
	private interface Call {
		void tell(int type, EndpointDescription endpoint, String filter);
	}

	private static final class Interest {
		final Call call;
		List<String> scope;
		final Map<String, Told> told = new HashMap<>();
		volatile boolean gone;

		Interest(Call call, List<String> scope) {
			this.call = call;
			this.scope = scope;
		}
	}

	private final InOrder news = new InOrder();

	/** Guarded by {@link #news}, like everything below. */
	private final Map<Object, Interest> interests = new IdentityHashMap<>();

	private final Map<String, EndpointDescription> known = new LinkedHashMap<>();

	/** A listener came: it hears about everything known that matches. */
	public void add(EndpointEventListener listener, Map<String, Object> properties) {
		add(listener, (type, endpoint, filter) -> listener.endpointChanged(new EndpointEvent(type, endpoint), filter),
				properties);
	}

	/** One of the older kind. A service that is both is served as the newer one only, as 122.6.1 asks. */
	public void add(EndpointListener listener, Map<String, Object> properties) {
		if (properties.get(Constants.OBJECTCLASS) instanceof String[] types
				&& List.of(types).contains(EndpointEventListener.class.getName())) {
			return;
		}
		add(listener, (type, endpoint, filter) -> {
			if (type == EndpointEvent.REMOVED || type == EndpointEvent.MODIFIED_ENDMATCH) {
				listener.endpointRemoved(endpoint, filter);
			} else {
				listener.endpointAdded(endpoint, filter);
			}
		}, properties);
	}

	private void add(Object listener, Call call, Map<String, Object> properties) {
		synchronized (news) {
			Interest interest = new Interest(call, EndpointScopes.of(properties));
			interests.put(listener, interest);
			known.keySet().forEach(key -> compare(listener, interest, key));
		}
		news.run();
	}

	/** Its scope may be another one now. */
	public void update(Object listener, Map<String, Object> properties) {
		synchronized (news) {
			Interest interest = interests.get(listener);
			if (interest == null) {
				return;
			}
			interest.scope = EndpointScopes.of(properties);
			known.keySet().forEach(key -> compare(listener, interest, key));
		}
		news.run();
	}

	public void remove(Object listener) {
		synchronized (news) {
			Interest interest = interests.remove(listener);
			if (interest != null) {
				interest.gone = true;
			}
		}
	}

	/** This endpoint exists, described like this from now on. */
	public void put(String key, EndpointDescription endpoint) {
		synchronized (news) {
			known.put(key, endpoint);
			interests.forEach((listener, interest) -> compare(listener, interest, key));
		}
		news.run();
	}

	/** This endpoint is gone. */
	public void drop(String key) {
		synchronized (news) {
			if (known.remove(key) == null) {
				return;
			}
			interests.forEach((listener, interest) -> compare(listener, interest, key));
		}
		news.run();
	}

	/** Nothing is known any more: the discovery stops. */
	public void clear() {
		List<String> keys;
		synchronized (news) {
			keys = List.copyOf(known.keySet());
		}
		keys.forEach(this::drop);
	}

	/** What this listener has to hear about this endpoint now, if anything. */
	private void compare(Object listener, Interest interest, String key) {
		EndpointDescription now = known.get(key);
		String filter = now == null ? null : EndpointScopes.matching(interest.scope, now);
		Told before = interest.told.get(key);
		if (filter != null) {
			interest.told.put(key, new Told(now, filter));
			if (before == null) {
				say(listener, interest, EndpointEvent.ADDED, now, filter);
			} else if (!OsgiProperties.same(before.endpoint().getProperties(), now.getProperties())) {
				say(listener, interest, EndpointEvent.MODIFIED, now, filter);
			}
		} else if (before != null) {
			interest.told.remove(key);
			if (now == null) {
				say(listener, interest, EndpointEvent.REMOVED, before.endpoint(), before.filter());
			} else {
				say(listener, interest, EndpointEvent.MODIFIED_ENDMATCH, now, before.filter());
			}
		}
	}

	private void say(Object listener, Interest interest, int type, EndpointDescription endpoint, String filter) {
		news.add(() -> {
			if (interest.gone) {
				return;
			}
			try {
				interest.call.tell(type, endpoint, filter);
			} catch (RuntimeException | LinkageError failure) {
				// One listener that throws must not stop the others hearing.
				LOG.log(Level.WARNING, "[DDSR] " + listener.getClass().getName() + " threw on an endpoint event",
						failure);
			}
		});
	}
}
