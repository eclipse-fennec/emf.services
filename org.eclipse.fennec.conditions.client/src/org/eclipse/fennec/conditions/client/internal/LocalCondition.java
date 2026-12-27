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

package org.eclipse.fennec.conditions.client.internal;

import java.util.Dictionary;
import java.util.Hashtable;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.client.ConditionListener;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.condition.Condition;

/**
 * The OSGi {@code Condition} that stands for one at the broker, registered
 * while that holds. While the broker cannot be asked it stays as it was.
 *
 * <p>Registering it activates whatever waits for it, on the same thread and
 * for as long as that takes. So it happens outside the lock, one step at a
 * time: whoever comes meanwhile says what is wanted now and goes on, and the
 * thread that is at it looks again.
 */
final class LocalCondition implements ConditionListener, AutoCloseable {

	private static final Logger LOG = Logger.getLogger(LocalCondition.class.getName());

	private final BundleContext context;

	private final String id;

	private final String tag;

	private final Dictionary<String, Object> properties;

	/** Guarded by this, as is everything below. */
	private AutoCloseable following;

	private ServiceRegistration<Condition> registration;

	private boolean stopped;

	/** Whether it stays once it held. */
	private boolean startOnly;

	/** What was heard last, whether or not it counts here. */
	private boolean holds;

	/** Somebody is registering or unregistering, and looks again afterwards. */
	private boolean settling;

	LocalCondition(BundleContext context, String id, String node, Map<String, ?> properties) {
		this.context = context;
		this.id = id;
		this.tag = tag(node);
		this.properties = new Hashtable<>(properties);
		this.properties.put(Condition.CONDITION_ID, id);
	}

	/** How a log line starts, so that the nodes of one framework can be told apart. */
	static String tag(String node) {
		return node == null ? "[Conditions] " : "[Conditions of " + node + "] ";
	}

	/** What tells this condition, to be ended with it. */
	void follows(AutoCloseable source) {
		synchronized (this) {
			if (!stopped) {
				following = source;
				return;
			}
		}
		letGo(source);
	}

	/** Whether this node needs it for its start only: then it stays once it held. Counts from the next {@link #settle()}. */
	synchronized void startOnly(boolean only) {
		startOnly = only;
	}

	@Override
	public void changed(ConditionState state) {
		synchronized (this) {
			holds = state.isSatisfied();
		}
		settle();
	}

	@Override
	public void unknown() {
		LOG.fine(() -> tag + "nothing is known about '" + id + "' right now, it stays as it was");
	}

	@Override
	public void close() {
		AutoCloseable source;
		synchronized (this) {
			stopped = true;
			source = following;
			following = null;
		}
		letGo(source);
		settle();
	}

	private void letGo(AutoCloseable source) {
		try {
			if (source != null) {
				source.close();
			}
		} catch (Exception failure) {
			LOG.log(Level.FINE, tag + "'" + id + "' was not let go", failure);
		}
	}

	/** Registers or unregisters until that is what is wanted. Never called under a lock. */
	void settle() {
		synchronized (this) {
			if (settling) {
				return;
			}
			settling = true;
		}
		boolean done = false;
		try {
			while (!done) {
				ServiceRegistration<Condition> old;
				synchronized (this) {
					old = registration;
					boolean wanted = !stopped && (holds || startOnly && old != null);
					if (wanted == (old != null)) {
						settling = false;
						done = true;
						continue;
					}
					registration = null;
				}
				if (old != null) {
					unregister(old);
				} else {
					ServiceRegistration<Condition> made = register();
					synchronized (this) {
						registration = made;
					}
				}
			}
		} finally {
			if (!done) {
				synchronized (this) {
					settling = false;
				}
			}
		}
	}

	private ServiceRegistration<Condition> register() {
		LOG.info(() -> tag + "'" + id + "' is satisfied");
		return context.registerService(Condition.class, Condition.INSTANCE, properties);
	}

	private void unregister(ServiceRegistration<Condition> old) {
		LOG.info(() -> tag + "'" + id + "' is no longer satisfied");
		try {
			old.unregister();
		} catch (IllegalStateException gone) {
			LOG.log(Level.FINE, tag + "'" + id + "' went with its bundle", gone);
		}
	}
}
