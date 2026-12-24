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

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.ConditionsFactory;
import org.eclipse.fennec.conditions.client.ConditionListener;
import org.eclipse.fennec.conditions.client.RemoteConditions;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.condition.Condition;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * One configuration is one OSGi {@code Condition}, registered while the
 * condition holds at the broker. The attributes are those of the OSGi
 * Condition Factory design (osgi/osgi#168), as far as they fit.
 *
 * <p>While the broker cannot be asked, everything stays as it was: a broker
 * that restarts must not stop what runs.
 */
@Component(service = {}, configurationPid = "org.eclipse.fennec.conditions.client.condition",
		configurationPolicy = ConfigurationPolicy.REQUIRE)
@Designate(ocd = RemoteCondition.Config.class, factory = true)
public final class RemoteCondition implements ConditionListener {

	private static final Logger LOG = Logger.getLogger(RemoteCondition.class.getName());

	static final String PROPERTIES = "condition.properties.";

	@ObjectClassDefinition(name = "Fennec remote condition",
			description = "Registers an OSGi Condition while a condition over distributed services holds. With "
					+ "match.all or match.none the condition is this node's own; without, the one of this id at "
					+ "the broker is followed.")
	public @interface Config {

		@AttributeDefinition(name = "Id", description = "The osgi.condition.id of the Condition, and the id of the "
				+ "condition at the broker.")
		String condition_id();

		@AttributeDefinition(name = "Match all", required = false,
				description = "Services that must be there: a contract's name, then optionally ;minimum=<number> and "
						+ ";filter=<LDAP filter>, the filter last.")
		String[] match_all() default {};

		@AttributeDefinition(name = "Match none", required = false,
				description = "Services that must not be there, written the same way.")
		String[] match_none() default {};

		@AttributeDefinition(name = "Hold (seconds)", required = false,
				description = "How long the condition outlives an interruption. For this node's own conditions; one "
						+ "at the broker says it itself.")
		int hold_seconds() default 0;
	}

	private final BundleContext context;

	private final Dictionary<String, Object> properties = new Hashtable<>();

	private final String id;

	private final AutoCloseable following;

	/** Guarded by this, as is everything the listener does. */
	private ServiceRegistration<Condition> registration;

	private boolean stopped;

	@Activate
	public RemoteCondition(BundleContext context, Config config, Map<String, Object> configured,
			@Reference RemoteConditions conditions) {
		this.context = context;
		this.id = config.condition_id();
		if (id == null || id.isBlank()) {
			throw new IllegalArgumentException("condition.id is missing");
		}
		configured.forEach((name, value) -> {
			if (name.startsWith(PROPERTIES)) {
				properties.put(name.substring(PROPERTIES.length()), value);
			}
		});
		properties.put(Condition.CONDITION_ID, id);
		boolean own = config.match_all().length > 0 || config.match_none().length > 0;
		this.following = own ? conditions.declare(definition(config), this) : conditions.watch(id, this);
	}

	private static ConditionDefinition definition(Config config) {
		ConditionDefinition definition = ConditionsFactory.eINSTANCE.createConditionDefinition();
		definition.setId(config.condition_id());
		definition.setHoldSeconds(config.hold_seconds());
		for (String entry : config.match_all()) {
			definition.getMatchAll().add(Matches.parse(entry));
		}
		for (String entry : config.match_none()) {
			definition.getMatchNone().add(Matches.parse(entry));
		}
		return definition;
	}

	@Deactivate
	void deactivate() {
		try {
			following.close();
		} catch (Exception failure) {
			LOG.log(Level.FINE, "[Conditions] '" + id + "' was not let go", failure);
		}
		synchronized (this) {
			stopped = true;
			set(false);
		}
	}

	@Override
	public synchronized void changed(ConditionState state) {
		set(!stopped && state.isSatisfied());
	}

	@Override
	public void unknown() {
		LOG.fine(() -> "[Conditions] nothing is known about '" + id + "' right now, it stays as it was");
	}

	private void set(boolean satisfied) {
		if (satisfied && registration == null) {
			LOG.info(() -> "[Conditions] '" + id + "' is satisfied");
			registration = context.registerService(Condition.class, Condition.INSTANCE, properties);
		} else if (!satisfied && registration != null) {
			LOG.info(() -> "[Conditions] '" + id + "' is no longer satisfied");
			registration.unregister();
			registration = null;
		}
	}
}
