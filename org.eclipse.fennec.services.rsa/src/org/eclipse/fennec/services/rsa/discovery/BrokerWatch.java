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

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.ServiceEvent;
import org.eclipse.fennec.services.ServiceEventType;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.ServiceReference;
import org.eclipse.fennec.services.client.DdsrClient;
import org.eclipse.fennec.services.client.ServiceLocator;
import org.eclipse.fennec.services.rsa.spi.ServiceDiscovery.DiscoveryListener;
import org.eclipse.fennec.services.rsa.upkeep.Attempts;
import org.eclipse.fennec.services.rsa.upkeep.InOrder;

/**
 * Hears about every implementation of one contract: what the broker lists
 * now, and what changes from then on.
 *
 * <p>Listening starts first and asking comes second, so nothing that
 * registers in between is missed. What an event said while the question was
 * under way is newer than the answer, and the answer does not overrule it.
 * Everything reaches the listener in the order it happened.
 *
 * <p>A broker that does not answer yet is no reason to fail: a node may well
 * start before its broker. The question is asked again until it is answered,
 * and until then nothing is known.
 */
public final class BrokerWatch implements AutoCloseable {

	private static final Logger LOG = Logger.getLogger(BrokerWatch.class.getName());

	private final DdsrClient client;

	private final String contractName;

	private final DiscoveryListener listener;

	private final Attempts.Pace pace;

	private final InOrder news = new InOrder();

	/** What an event was about while a question was under way; {@code null} when none is. Guarded by {@link #news}. */
	private Set<String> heardMeanwhile;

	private volatile AutoCloseable subscription;

	private volatile Thread asking;

	private volatile boolean closed;

	private BrokerWatch(DdsrClient client, String contractName, DiscoveryListener listener, Attempts.Pace pace) {
		this.client = client;
		this.contractName = contractName;
		this.listener = listener;
		this.pace = pace;
	}

	/** Starts listening and asks what is there. Never fails because the broker does not answer. */
	public static BrokerWatch open(DdsrClient client, String contractName, DiscoveryListener listener) {
		return open(client, contractName, listener, Attempts.Pace.DEFAULT);
	}

	static BrokerWatch open(DdsrClient client, String contractName, DiscoveryListener listener, Attempts.Pace pace) {
		BrokerWatch watch = new BrokerWatch(client, contractName, listener, pace);
		watch.subscription = client.consumer().addServiceListener(contractName, null, watch::heard);
		Attempts attempts = new Attempts();
		long pause = watch.ask(attempts);
		if (pause > 0) {
			watch.askAgain(attempts, pause);
		}
		return watch;
	}

	/** @return how long to wait before asking again, or zero when there was an answer */
	private long ask(Attempts attempts) {
		synchronized (news) {
			heardMeanwhile = new HashSet<>();
		}
		Map<String, ServiceImplementation> listed = new LinkedHashMap<>();
		try {
			for (ServiceLocator known : client.consumer().find(contractName, null)) {
				if (known.reference() != null && known.reference().getId() != null) {
					listed.put(known.reference().getId(), known.implementation());
				}
			}
		} catch (RuntimeException noAnswer) {
			synchronized (news) {
				heardMeanwhile = null;
			}
			return closed ? 0 : attempts.failed(LOG, "looking up " + contractName, noAnswer, pace);
		}
		synchronized (news) {
			listed.keySet().removeAll(heardMeanwhile);
			heardMeanwhile = null;
			listed.forEach((id, implementation) -> tell(() -> listener.appeared(id, implementation)));
		}
		news.run();
		return 0;
	}

	private void askAgain(Attempts attempts, long firstPause) {
		asking = Thread.ofVirtual().name("fennec-rsa-lookup").start(() -> {
			for (long pause = firstPause; pause > 0 && !closed; pause = ask(attempts)) {
				try {
					Thread.sleep(pause);
				} catch (InterruptedException closing) {
					return;
				}
				if (closed) {
					return;
				}
			}
		});
		if (closed) {
			asking.interrupt();
		}
	}

	private void heard(ServiceEvent event) {
		ServiceReference reference = event.getReference();
		String id = reference == null ? null : reference.getId();
		if (id == null) {
			return;
		}
		ServiceEventType type = event.getType();
		ServiceImplementation carried = implementationOf(reference);
		synchronized (news) {
			if (heardMeanwhile != null) {
				heardMeanwhile.add(id);
			}
			if (type != ServiceEventType.REGISTERED && type != ServiceEventType.MODIFIED) {
				// UNREGISTERING, RETIRED, PROVIDER_LOST: whatever the
				// reason, the answer for a consumer is the same - stop
				// using it.
				tell(() -> listener.gone(id));
			} else {
				tell(() -> report(type, id, carried));
			}
		}
		news.run();
	}

	private void report(ServiceEventType type, String id, ServiceImplementation carried) {
		// An event document that did not carry it: ask, rather than report
		// half an arrival.
		ServiceImplementation implementation = carried != null ? carried
				: client.consumer().find(contractName, null).stream()
						.filter(locator -> locator.reference() != null && id.equals(locator.reference().getId()))
						.map(ServiceLocator::implementation)
						.findFirst()
						.orElse(null);
		if (implementation == null) {
			LOG.log(Level.FINE, () -> "[DDSR] " + type + " for " + id
					+ " carried no implementation and none was found - ignored");
		} else if (type == ServiceEventType.REGISTERED) {
			listener.appeared(id, implementation);
		} else {
			listener.changed(id, implementation);
		}
	}

	private void tell(Runnable what) {
		news.add(() -> {
			if (!closed) {
				what.run();
			}
		});
	}

	@Override
	public void close() throws Exception {
		closed = true;
		Thread waiting = asking;
		if (waiting != null) {
			waiting.interrupt();
		}
		AutoCloseable open = subscription;
		subscription = null;
		if (open != null) {
			open.close();
		}
	}

	/** The implementation an event's reference points at, when it travelled with it. */
	private static ServiceImplementation implementationOf(ServiceReference reference) {
		ServiceProvider provider = reference.getProvider();
		if (provider == null || provider.eIsProxy() || provider.getImplementations().isEmpty()) {
			return null;
		}
		return provider.getImplementations().get(0);
	}
}
