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

package org.eclipse.fennec.services.rsa.config;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.component.ComponentException;

/**
 * What a serving node and a consuming node have in common: take the
 * settings, say what is wrong with them, write the derived
 * configurations in order, and take them down in the opposite order.
 *
 * <p>Both are ordinary configured components — they exist because
 * a deployment wrote their one configuration, and they do nothing
 * without it.
 */
abstract class NodeConfiguration {

	private static final Logger LOG = Logger.getLogger(NodeConfiguration.class.getName());

	private DerivedConfigurations derived;

	private String node;

	/** Whether this node serves endpoints, i.e. whether it has an HTTP stack. */
	abstract boolean serves();

	/** The configurations this node owns, in the order they are written. */
	abstract List<DerivedConfiguration> plan(RsaSettings settings);

	/** How this node names itself in the log. */
	abstract String name();

	/**
	 * @param configuration the role's configuration as it was delivered; its
	 *        PID says which node of the framework this is (#397)
	 */
	void start(ConfigurationAdmin admin, RsaSettings settings, Map<String, Object> configuration) {
		node = NodeScope.nodeOf(configuration);
		derived = new DerivedConfigurations(admin, label(), String.valueOf(configuration.get("service.pid")));
		apply(settings);
	}

	/**
	 * A changed configuration updates the derived ones in place.
	 *
	 * <p>Taking the change here rather than letting this component be
	 * destroyed and rebuilt is what keeps the stack below from being torn
	 * down and brought back up for a heartbeat interval nobody urgently
	 * needed changed.
	 */
	void update(RsaSettings settings) {
		apply(settings);
	}

	private String label() {
		return node == null ? name() : name() + " '" + node + "'";
	}

	void stop() {
		if (derived != null) {
			derived.close();
			derived = null;
		}
	}

	private static Set<String> installed() {
		Bundle own = FrameworkUtil.getBundle(NodeConfiguration.class);
		if (own == null || own.getBundleContext() == null) {
			return Set.of();
		}
		return Stream.of(own.getBundleContext().getBundles()).map(Bundle::getSymbolicName).filter(Objects::nonNull)
				.collect(Collectors.toSet());
	}

	private void apply(RsaSettings settings) {
		List<String> problems = SettingsChecks.problems(settings, serves());
		if (!problems.isEmpty()) {
			String message = "[DDSR] the " + label() + " configuration cannot be used: "
					+ String.join("; ", problems);
			LOG.severe(message);
			// Failing here is the point: the node wrote nothing, and the
			// reason stands in the component's own failure rather than
			// surfacing minutes later as an export nobody can explain.
			throw new ComponentException(message);
		}
		SettingsChecks.notes(settings).forEach(note -> LOG.warning("[DDSR] " + label() + ": " + note));
		SettingsChecks.withoutBundle(settings, installed())
				.forEach(note -> LOG.warning("[DDSR] " + label() + ": " + note));
		try {
			derived.apply(NodeScope.scope(plan(settings), node));
		} catch (IOException failure) {
			throw new ComponentException("[DDSR] the " + label() + " could not write its configurations", failure);
		} catch (IllegalStateException conflict) {
			String message = "[DDSR] the " + label() + " wrote nothing: " + conflict.getMessage();
			LOG.severe(message);
			throw new ComponentException(message, conflict);
		}
	}
}
