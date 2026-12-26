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
	synchronized void follows(AutoCloseable source) {
		following = source;
	}

	/** Whether this node needs it for its start only: then it stays once it held. */
	synchronized void startOnly(boolean only) {
		startOnly = only;
		settle();
	}

	@Override
	public synchronized void changed(ConditionState state) {
		holds = state.isSatisfied();
		settle();
	}

	private void settle() {
		set(!stopped && (holds || startOnly && registration != null));
	}

	@Override
	public void unknown() {
		LOG.fine(() -> tag + "nothing is known about '" + id + "' right now, it stays as it was");
	}

	@Override
	public synchronized void close() {
		stopped = true;
		try {
			if (following != null) {
				following.close();
			}
		} catch (Exception failure) {
			LOG.log(Level.FINE, tag + "'" + id + "' was not let go", failure);
		}
		set(false);
	}

	private void set(boolean satisfied) {
		if (satisfied && registration == null) {
			LOG.info(() -> tag + "'" + id + "' is satisfied");
			registration = context.registerService(Condition.class, Condition.INSTANCE, properties);
		} else if (!satisfied && registration != null) {
			LOG.info(() -> tag + "'" + id + "' is no longer satisfied");
			registration.unregister();
			registration = null;
		}
	}
}
