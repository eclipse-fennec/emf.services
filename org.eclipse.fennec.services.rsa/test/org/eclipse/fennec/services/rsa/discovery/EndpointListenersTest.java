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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.service.remoteserviceadmin.EndpointDescription;
import org.osgi.service.remoteserviceadmin.EndpointEvent;
import org.osgi.service.remoteserviceadmin.EndpointEventListener;
import org.osgi.service.remoteserviceadmin.EndpointListener;
import org.osgi.service.remoteserviceadmin.RemoteConstants;

/** What a listener hears follows from what it was told before (122.6.1). */
@SuppressWarnings("deprecation")
class EndpointListenersTest {

	private final EndpointListeners listeners = new EndpointListeners();

	private final List<String> heard = new ArrayList<>();

	private final EndpointEventListener listener = (event, filter) -> heard.add(switch (event.getType()) {
	case EndpointEvent.ADDED -> "added";
	case EndpointEvent.REMOVED -> "removed";
	case EndpointEvent.MODIFIED -> "modified";
	default -> "endmatch";
	} + " " + event.getEndpoint().getId() + " " + filter);

	private static EndpointDescription endpoint(String id, String room) {
		return new EndpointDescription(Map.of("objectClass", new String[] { "com.acme.Thing" },
				RemoteConstants.ENDPOINT_ID, id, RemoteConstants.SERVICE_IMPORTED_CONFIGS, new String[] { "x" },
				"room", room));
	}

	private static Map<String, Object> scope(String... filters) {
		return Map.of(EndpointEventListener.ENDPOINT_LISTENER_SCOPE, filters);
	}

	@Test
	@DisplayName("an endpoint is added, modified, stops to match and matches again, each said once")
	void theLifeOfAnEndpoint() {
		listeners.put("1", endpoint("e1", "hall"));
		listeners.add(listener, scope("(room=hall)", "(room=attic)"));
		listeners.put("1", endpoint("e1", "hall"));
		listeners.put("1", endpoint("e1", "attic"));
		listeners.put("1", endpoint("e1", "cellar"));
		listeners.put("1", endpoint("e1", "hall"));
		listeners.drop("1");

		assertThat(heard).containsExactly("added e1 (room=hall)", "modified e1 (room=attic)",
				"endmatch e1 (room=attic)", "added e1 (room=hall)", "removed e1 (room=hall)");
	}

	@Test
	@DisplayName("a changed scope brings what matches now and takes what does not")
	void aChangedScope() {
		listeners.put("1", endpoint("e1", "hall"));
		listeners.put("2", endpoint("e2", "attic"));
		listeners.add(listener, scope("(room=hall)"));
		listeners.update(listener, scope("(room=attic)"));
		assertThat(heard).containsExactly("added e1 (room=hall)", "endmatch e1 (room=hall)", "added e2 (room=attic)");
	}

	/** Both kinds in one service. */
	private final class Both implements EndpointEventListener, EndpointListener {
		@Override
		public void endpointChanged(EndpointEvent event, String filter) {
			listener.endpointChanged(event, filter);
		}

		@Override
		public void endpointAdded(EndpointDescription endpoint, String matchedFilter) {
			heard.add("old kind");
		}

		@Override
		public void endpointRemoved(EndpointDescription endpoint, String matchedFilter) {
			heard.add("old kind");
		}
	}

	@Test
	@DisplayName("a service of both kinds is told once")
	void bothKindsAreOne() {
		Both both = new Both();
		Map<String, Object> properties = Map.of("objectClass",
				new String[] { EndpointEventListener.class.getName(), EndpointListener.class.getName() },
				EndpointEventListener.ENDPOINT_LISTENER_SCOPE, "(room=*)");
		listeners.add((EndpointEventListener) both, properties);
		listeners.add((EndpointListener) both, properties);
		listeners.put("1", endpoint("e1", "hall"));
		assertThat(heard).containsExactly("added e1 (room=*)");
	}

	@Test
	@DisplayName("one that does not link does not keep the others from hearing")
	void aBrokenListenerIsAlone() {
		listeners.add((event, filter) -> {
			throw new NoClassDefFoundError("com/acme/Missing");
		}, scope("(room=*)"));
		listeners.add(listener, scope("(room=*)"));
		listeners.put("1", endpoint("e1", "hall"));
		assertThat(heard).hasSize(1);
	}
}
