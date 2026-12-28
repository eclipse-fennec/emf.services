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
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.osgi.framework.InvalidSyntaxException;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;

/**
 * The set of configurations a node owns: written in the order the plan
 * gives them, and removed in the opposite order.
 *
 * <p>The order is the whole point. Writing runs from infrastructure
 * outwards — HTTP, the model registry, the client, the transports, the
 * admin, and the topology manager last, because that is the one that
 * starts exporting. Removing runs back the other way, so exports are
 * withdrawn while the transports that carry the withdrawal are still up
 * (FR-P3). Today that order is whatever bundle stop order happens to be,
 * which is not something a deployment should have to know.
 *
 * <p>Nothing here writes a configuration that already says the same
 * thing. Configuration Admin delivers an update per write, every
 * delivery restarts or modifies components below, and a node that
 * rewrites its nine configurations on every change would shake the stack
 * for nothing.
 */
final class DerivedConfigurations implements AutoCloseable {

	private static final Logger LOG = Logger.getLogger(DerivedConfigurations.class.getName());

	/**
	 * Configuration Admin's own bookkeeping, which is in the properties it
	 * hands back but never in the properties we wrote.
	 */
	private static final Set<String> ADMIN_KEYS = Set.of("service.pid", "service.factoryPid",
			"service.bundleLocation", ":configurator:resource-version", ":configurator:version",
			":configurator:symbolic-name");

	/**
	 * Location {@code "?"} binds a configuration to no bundle in
	 * particular, which is what the Configurator writes too — anything
	 * else would let the first bundle to read it claim it.
	 */
	private static final String ANY_LOCATION = "?";

	/**
	 * Which role configuration wrote this one, by its PID. Two roles that
	 * derive the same configuration are told apart by it, and what a role left
	 * behind when the process was killed is recognised at the next start.
	 */
	static final String DERIVED_BY = "fennec.derived.by";

	private final ConfigurationAdmin admin;

	/** What the role is called in the log. */
	private final String owner;

	private final String ownerPid;

	/** What we wrote, in the order we wrote it. */
	private final List<DerivedConfiguration> written = new ArrayList<>();

	DerivedConfigurations(ConfigurationAdmin admin, String owner, String ownerPid) {
		this.admin = Objects.requireNonNull(admin);
		this.owner = owner;
		this.ownerPid = ownerPid;
	}

	/**
	 * Brings the derived set to exactly this plan.
	 *
	 * <p>Entries are written in plan order, and anything written earlier
	 * that the plan no longer contains is removed afterwards — a node that
	 * turns off its own HTTP stack takes those two configurations with it
	 * rather than leaving them behind.
	 */
	void apply(List<DerivedConfiguration> unmarked) throws IOException {
		List<DerivedConfiguration> plan = unmarked.stream().map(this::marked).toList();
		removeLeftovers();
		requireNoOtherRole(plan);
		requireNoMixture(plan);
		requireOneHttpStack(plan);
		for (DerivedConfiguration entry : plan) {
			// Noted one by one: when the next one fails, these are ours to
			// take back all the same.
			if (write(entry)) {
				written.removeIf(earlier -> earlier.label().equals(entry.label()));
				written.add(entry);
			}
		}
		for (DerivedConfiguration earlier : List.copyOf(written).reversed()) {
			if (plan.stream().noneMatch(kept -> kept.label().equals(earlier.label()))) {
				remove(earlier);
				written.remove(earlier);
			}
		}
		for (Found found : listed("(" + DERIVED_BY + "=" + escaped(ownerPid) + ")")) {
			if (plan.stream().noneMatch(kept -> matches(kept, found))) {
				delete(found);
			}
		}
	}

	private DerivedConfiguration marked(DerivedConfiguration entry) {
		Map<String, Object> properties = new HashMap<>(entry.properties());
		properties.put(DERIVED_BY, ownerPid);
		return new DerivedConfiguration(entry.pid(), entry.name(), Map.copyOf(properties), entry.yields());
	}

	private static boolean matches(DerivedConfiguration entry, Found found) {
		return entry.isFactory() ? found.pid().equals(entry.pid() + "~" + entry.name())
				: found.pid().equals(entry.pid());
	}

	/**
	 * What a role wrote whose own configuration is gone: the process was
	 * killed, and Configuration Admin kept it. A role takes back what it
	 * wrote when it goes in peace.
	 */
	private void removeLeftovers() throws IOException {
		for (Found found : listed("(" + DERIVED_BY + "=*)")) {
			String role = String.valueOf(found.properties().get(DERIVED_BY));
			if (!role.equals(ownerPid) && listed("(service.pid=" + escaped(role) + ")").isEmpty()) {
				delete(found);
			}
		}
	}

	private void delete(Found found) {
		String pid = found.pid();
		try {
			found.configuration().delete();
			LOG.info("[DDSR] " + owner + " removed " + pid + ", left behind by an earlier run");
		} catch (IOException | IllegalStateException failure) {
			LOG.log(Level.WARNING, "[DDSR] " + owner + " could not remove " + pid, failure);
		}
	}

	/**
	 * Two roles of one name, or of names that differ only by a character a
	 * node name cannot have, derive the same configurations. The last one
	 * used to win: the provider exported nothing, and removing one role took
	 * the configurations of the other.
	 */
	private void requireNoOtherRole(List<DerivedConfiguration> plan) throws IOException {
		for (Found found : listed("(" + DERIVED_BY + "=*)")) {
			Object role = found.properties().get(DERIVED_BY);
			if (!ownerPid.equals(role) && plan.stream().anyMatch(entry -> matches(entry, found))) {
				throw new IllegalStateException(found.pid() + " belongs to the role " + role
						+ " already — a node has one role: a provider imports as well, so say everything there, "
						+ "or give this one another name (<role PID>~<name>)");
			}
		}
	}

	private static String escaped(String value) {
		return value.replaceAll("([\\\\*()])", "\\\\$1");
	}

	/**
	 * Declarative Services gives a component either its one configuration
	 * or factory configurations, and drops the one as soon as there is a
	 * factory's (#397). So a named node beside an unnamed one, or beside a
	 * handwritten configuration of the same component, would silently stop
	 * the other: nothing is written then, and the reason is said.
	 */
	private void requireNoMixture(List<DerivedConfiguration> plan) throws IOException {
		for (DerivedConfiguration entry : plan) {
			String other = entry.isFactory() ? "service.pid" : "service.factoryPid";
			for (Found found : listed("(" + other + "=" + entry.pid() + ")")) {
				throw new IllegalStateException(entry.label() + " cannot stand beside " + found.pid()
						+ " — where a framework holds several nodes, each needs a name: configure every role as "
						+ "a factory configuration (<role PID>~<name>) and nothing by the plain PID");
			}
		}
	}

	/**
	 * The applications of every node are taken by every whiteboard, so one
	 * node of a framework runs the HTTP stack and the others use it.
	 */
	private void requireOneHttpStack(List<DerivedConfiguration> plan) throws IOException {
		for (DerivedConfiguration entry : plan) {
			Object node = entry.properties().get(NodeScope.PROPERTY);
			if (node == null || !Derivation.FELIX_HTTP_FACTORY.equals(entry.pid())) {
				continue;
			}
			for (Found found : listed("(&(service.factoryPid=" + entry.pid() + ")(" + NodeScope.PROPERTY
					+ "=*)(!(" + NodeScope.PROPERTY + "=" + node + ")))")) {
				throw new IllegalStateException("the HTTP stack is already run by the node '"
						+ found.properties().get(NodeScope.PROPERTY)
						+ "' — say manage.http=false and the public.url of that stack");
			}
		}
	}

	/** A configuration with what it said when it was looked at. */
	private record Found(Configuration configuration, String pid, Map<String, Object> properties) {
	}

	/**
	 * What matches the filter and is still there: another node may take its
	 * configurations back at this very moment, and one that is gone answers
	 * nothing any more. It must not keep this node from coming up.
	 */
	private List<Found> listed(String filter) throws IOException {
		try {
			Configuration[] listed = admin.listConfigurations(filter);
			List<Found> there = new ArrayList<>();
			for (Configuration configuration : listed == null ? new Configuration[0] : listed) {
				try {
					there.add(new Found(configuration, configuration.getPid(), asMap(configuration.getProperties())));
				} catch (IllegalStateException deletedMeanwhile) {
					LOG.log(Level.FINE, "[DDSR] a configuration went while it was looked at", deletedMeanwhile);
				}
			}
			return there;
		} catch (InvalidSyntaxException impossible) {
			throw new IllegalStateException(impossible);
		}
	}

	/**
	 * Equal key by key, arrays by content: a derived list of audiences
	 * comes back from Configuration Admin as a new array, and a plain
	 * {@code equals} would rewrite — and reconfigure — on every apply.
	 */
	static boolean same(Map<String, Object> current, Map<String, ?> wanted) {
		if (!current.keySet().equals(wanted.keySet())) {
			return false;
		}
		for (Map.Entry<String, ?> entry : wanted.entrySet()) {
			if (!Objects.deepEquals(current.get(entry.getKey()), entry.getValue())) {
				return false;
			}
		}
		return true;
	}

	/** @return whether the configuration is ours, and so ours to take back */
	private boolean write(DerivedConfiguration entry) throws IOException {
		Configuration configuration = entry.isFactory()
				? admin.getFactoryConfiguration(entry.pid(), entry.name(), ANY_LOCATION)
				: admin.getConfiguration(entry.pid(), ANY_LOCATION);
		Map<String, Object> current = asMap(configuration.getProperties());
		if (entry.yields() && configuration.getProperties() != null && !isOurs(entry.label(), current)) {
			LOG.info("[DDSR] " + owner + " leaves " + entry.label() + " to the setup, which states it itself");
			return false;
		}
		if (configuration.getProperties() != null && same(current, entry.properties())) {
			LOG.fine(() -> "[DDSR] " + owner + " leaves " + entry.label() + " as it is");
			return true;
		}
		configuration.update(asDictionary(entry.properties()));
		LOG.info("[DDSR] " + owner + " configured " + entry.label());
		return true;
	}

	/** Whether what is there now is what we wrote there, and nobody wrote after us. */
	private boolean isOurs(String label, Map<String, Object> current) {
		// An earlier run of this role may have written it, too.
		return ownerPid.equals(current.get(DERIVED_BY)) || written.stream()
				.anyMatch(earlier -> earlier.label().equals(label) && same(current, earlier.properties()));
	}

	private void remove(DerivedConfiguration entry) {
		try {
			Configuration configuration = entry.isFactory()
					? admin.getFactoryConfiguration(entry.pid(), entry.name(), ANY_LOCATION)
					: admin.getConfiguration(entry.pid(), ANY_LOCATION);
			if (entry.yields() && !same(asMap(configuration.getProperties()), entry.properties())) {
				LOG.info("[DDSR] " + owner + " leaves " + entry.label() + ", which the setup has stated since");
				return;
			}
			configuration.delete();
			LOG.info("[DDSR] " + owner + " withdrew " + entry.label());
		} catch (IOException | IllegalStateException failure) {
			// One configuration that will not go must not stop the rest:
			// what follows it in the reverse order is what carries the
			// withdrawals out.
			LOG.log(Level.WARNING, "[DDSR] " + owner + " could not withdraw " + entry.label(), failure);
		}
	}

	/**
	 * Takes the whole set down, last written first.
	 *
	 * <p>Which means the topology manager stops exporting before the admin
	 * goes, and the admin goes before the transports that carry its
	 * withdrawals.
	 */
	@Override
	public void close() {
		for (int i = written.size() - 1; i >= 0; i--) {
			remove(written.get(i));
		}
		written.clear();
	}

	private static Map<String, Object> asMap(Dictionary<String, Object> properties) {
		if (properties == null) {
			return Map.of();
		}
		Map<String, Object> map = new HashMap<>();
		Enumeration<String> keys = properties.keys();
		while (keys.hasMoreElements()) {
			String key = keys.nextElement();
			if (!ADMIN_KEYS.contains(key)) {
				map.put(key, properties.get(key));
			}
		}
		return map;
	}

	private static Dictionary<String, Object> asDictionary(Map<String, Object> properties) {
		Dictionary<String, Object> dictionary = new Hashtable<>();
		new LinkedHashMap<>(properties).forEach(dictionary::put);
		return dictionary;
	}
}
