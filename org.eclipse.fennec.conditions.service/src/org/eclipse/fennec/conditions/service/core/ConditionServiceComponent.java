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

package org.eclipse.fennec.conditions.service.core;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;
import java.util.logging.Logger;

import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionReport;
import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.Reporter;
import org.eclipse.fennec.conditions.service.ConditionService;
import org.eclipse.fennec.conditions.service.Expressions;
import org.eclipse.fennec.conditions.service.ServiceSource;
import org.eclipse.fennec.conditions.service.store.XmiConditionStore;
import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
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
 * The condition service as a component, over an {@link XmiConditionStore}.
 *
 * <p>The source of services is mandatory: without one a condition that
 * only says what must <em>not</em> be there would be satisfied. It also
 * waits for the validation delegate the model's invariants need, the way
 * the broker does; which delegate that is, the configuration says
 * ({@code invariants.target}).
 */
@Component(service = ConditionService.class, configurationPid = "org.eclipse.fennec.conditions.service",
		configurationPolicy = ConfigurationPolicy.REQUIRE,
		property = "invariants.target=" + ConditionServiceComponent.INVARIANTS,
		// Bound for its presence only, never injected.
		reference = @Reference(name = "invariants", service = Condition.class))
@Designate(ocd = ConditionServiceComponent.Config.class)
public final class ConditionServiceComponent implements ConditionService {

	private static final Logger LOG = Logger.getLogger(ConditionServiceComponent.class.getName());

	/** The delegates condition of emf.osgi, listing the delegate URI conditions.ecore names. */
	static final String INVARIANTS = "(&(" + Condition.CONDITION_ID + "=" + EMFNamespaces.DELEGATES_CONDITION_ID
			+ ")(" + EMFNamespaces.EMF_VALIDATION_DELEGATE + "=http://www.eclipse.org/fennec/m2x/ocl/1.0))";

	@ObjectClassDefinition(name = "Fennec condition service",
			description = "Conditions over services and where their definitions are kept.")
	public @interface Config {

		@AttributeDefinition(name = "Store file",
				description = "The XMI file the definitions are kept in; relative to the working directory.")
		String store_file() default "conditions.xmi";

		@AttributeDefinition(name = "Given file", required = false,
				description = "An XMI file with conditions that belong to this configuration: nobody replaces or removes "
						+ "them while the service runs, and they count over kept ones with the same id. If one of them "
						+ "cannot be taken, the service does not become ready. Empty: none.")
		String given_file() default "";

		@AttributeDefinition(name = "Given content", required = false,
				description = "The same as the content of such a file. Both may be used at once. Empty: none.")
		String given_content() default "";

		@AttributeDefinition(name = "Report grace (seconds)",
				description = "How long after the start a condition is unknown instead of not satisfied while only "
						+ "reports are missing. Reports do not survive a restart, so this has to be longer than "
						+ "reporters take to repeat theirs.")
		int report_grace_seconds() default 60;

		@AttributeDefinition(name = "Entries per owner",
				description = "How many entries, services, conditions and reports, the conditions of one consumer session "
						+ "may have together.")
		int max_entries_per_owner() default ConditionServiceImpl.MOST_ENTRIES_PER_OWNER;
	}

	private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(task -> {
		Thread thread = new Thread(task, "fennec-conditions");
		thread.setDaemon(true);
		return thread;
	});

	private final ConditionServiceImpl service;

	@Activate
	public ConditionServiceComponent(Config config, @Reference ServiceSource source,
			@Reference Expressions expressions) {
		GivenConditions given = GivenConditions.read(config.given_file(), config.given_content());
		XmiConditionStore store = new XmiConditionStore(Path.of(config.store_file()));
		try {
			this.service = new ConditionServiceImpl(store, given, source, expressions, worker, Clock.systemUTC(),
					System::nanoTime, config.report_grace_seconds(), config.max_entries_per_owner());
		} catch (RuntimeException failure) {
			worker.shutdownNow();
			throw failure;
		}
		LOG.info("[Conditions] serving the conditions kept in " + store.file().toAbsolutePath());
	}

	@Deactivate
	void deactivate() {
		service.close();
		worker.shutdownNow();
	}

	@Override
	public void ready(boolean ready) {
		service.ready(ready);
	}

	@Override
	public void report(Reporter by, ConditionReport report) {
		service.report(by, report);
	}

	@Override
	public ConditionState register(ConditionDefinition definition) {
		return service.register(definition);
	}

	@Override
	public void unregister(String id) {
		service.unregister(id);
	}

	@Override
	public ConditionState registerFor(String owner, ConditionDefinition definition) {
		return service.registerFor(owner, definition);
	}

	@Override
	public void unregisterFor(String owner, String id) {
		service.unregisterFor(owner, id);
	}

	@Override
	public Set<String> owners() {
		return service.owners();
	}

	@Override
	public void release(String owner) {
		service.release(owner);
	}

	@Override
	public ConditionState getState(String id) {
		return service.getState(id);
	}

	@Override
	public List<ConditionState> getStates() {
		return service.getStates();
	}

	@Override
	public AutoCloseable onChange(Consumer<ConditionState> listener) {
		return service.onChange(listener);
	}
}
