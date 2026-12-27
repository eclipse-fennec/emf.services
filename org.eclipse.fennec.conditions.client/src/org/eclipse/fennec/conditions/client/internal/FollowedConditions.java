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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.client.ConditionListener;
import org.eclipse.fennec.conditions.client.RemoteConditions;
import org.eclipse.fennec.services.common.FennecNode;
import org.osgi.framework.BundleContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * The conditions at the broker this node said it follows, each an OSGi
 * {@code Condition} while it holds.
 *
 * <p>The broker's own {@code fennec.services.ready} is always among them and
 * comes first: only once it held are the others asked for. That it no
 * longer holds later does not take them away.
 *
 * <p>Those in {@code start.conditions} (#414) are needed for the start of this
 * node only: once such a condition held, it stays here until the node ends.
 */
@Component(service = {}, immediate = true, configurationPid = FollowedConditions.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE)
@Designate(ocd = FollowedConditions.Config.class)
public final class FollowedConditions implements ConditionListener {

	static final String PID = "org.eclipse.fennec.conditions.client";

	/** ConditionService.READY at the broker. */
	static final String READY = "fennec.services.ready";

	@ObjectClassDefinition(name = "Fennec conditions of this node",
			description = "Which conditions at the broker this node follows.")
	public @interface Config {

		@AttributeDefinition(name = "Conditions", required = false,
				description = "The ids of conditions registered at the broker. Each is registered here as an OSGi "
						+ "Condition with that osgi.condition.id while it holds, after fennec.services.ready, "
						+ "which is always followed.")
		String[] conditions() default {};

		@AttributeDefinition(name = "Start conditions", required = false,
				description = "The same, but needed for the start of this node only: once such a condition held, "
						+ "it stays here until the node ends, whatever becomes of it at the broker. "
						+ "No id is in both lists.")
		String[] start_conditions() default {};
	}

	private final BundleContext context;

	private final RemoteConditions remote;

	private final Map<String, Object> properties;

	private final LocalCondition ready;

	/** Guarded by this, as is everything below. */
	private final Map<String, LocalCondition> followed = new LinkedHashMap<>();

	/** Each id, and whether it is needed for the start only. */
	private Map<String, Boolean> wanted;

	private boolean wasReady;

	private boolean stopped;

	@Activate
	public FollowedConditions(BundleContext context, Config config, Map<String, Object> configured,
			@Reference(name = "conditions") RemoteConditions conditions) {
		this.context = context;
		this.remote = conditions;
		Object node = configured.get(FennecNode.PROPERTY);
		this.properties = node == null ? Map.of() : Map.of(FennecNode.PROPERTY, node);
		this.wanted = wanted(config);
		this.ready = new LocalCondition(context, READY, FennecNode.of(properties), properties);
		ready.startOnly(wanted.getOrDefault(READY, false));
		ready.follows(conditions.watch(READY, this));
	}

	private static Map<String, Boolean> wanted(Config config) {
		Map<String, Boolean> ids = new LinkedHashMap<>();
		for (String id : config.conditions()) {
			if (!id.isBlank()) {
				ids.put(id.strip(), false);
			}
		}
		for (String id : config.start_conditions()) {
			if (!id.isBlank() && Boolean.FALSE.equals(ids.put(id.strip(), true))) {
				throw new IllegalArgumentException("'" + id.strip() + "' is in conditions and in start.conditions of "
						+ PID + ": either this node stops with it, or it needs it for its start only");
			}
		}
		return ids;
	}

	/** Another list: what stays on it is not touched. One that cannot be used leaves everything as it was. */
	@Modified
	void modified(Config config) {
		Map<String, Boolean> ids = wanted(config);
		Change change;
		synchronized (this) {
			wanted = ids;
			ready.startOnly(ids.getOrDefault(READY, false));
			change = wasReady && !stopped ? follow() : new Change();
		}
		ready.settle();
		apply(change);
	}

	@Deactivate
	void deactivate() {
		List<LocalCondition> all;
		synchronized (this) {
			stopped = true;
			all = new ArrayList<>(followed.values());
			followed.clear();
		}
		all.forEach(LocalCondition::close);
		ready.close();
	}

	@Override
	public void changed(ConditionState state) {
		ready.changed(state);
		Change change;
		synchronized (this) {
			if (!state.isSatisfied() || wasReady || stopped) {
				return;
			}
			wasReady = true;
			change = follow();
		}
		apply(change);
	}

	@Override
	public void unknown() {
		ready.unknown();
	}

	/** What another list means, found under the lock and done outside it: a condition that comes or goes runs what depends on it. */
	private static final class Change {

		final List<LocalCondition> gone = new ArrayList<>();

		final List<LocalCondition> kept = new ArrayList<>();

		final Map<String, LocalCondition> added = new LinkedHashMap<>();
	}

	/** Under the lock. */
	private Change follow() {
		Change change = new Change();
		for (String id : List.copyOf(followed.keySet())) {
			if (!wanted.containsKey(id)) {
				change.gone.add(followed.remove(id));
			}
		}
		wanted.forEach((id, startOnly) -> {
			if (READY.equals(id)) {
				return;
			}
			LocalCondition local = followed.get(id);
			if (local == null) {
				local = new LocalCondition(context, id, FennecNode.of(properties), properties);
				followed.put(id, local);
				change.added.put(id, local);
			} else {
				change.kept.add(local);
			}
			local.startOnly(startOnly);
		});
		return change;
	}

	private void apply(Change change) {
		change.gone.forEach(LocalCondition::close);
		change.kept.forEach(LocalCondition::settle);
		change.added.forEach((id, local) -> local.follows(remote.watch(id, local)));
	}
}
