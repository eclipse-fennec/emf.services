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

package org.eclipse.fennec.services.rsa.topology;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.fennec.services.common.FennecNode;
import org.eclipse.fennec.services.rsa.upkeep.Attempts;
import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.remoteserviceadmin.ExportRegistration;
import org.osgi.service.remoteserviceadmin.RemoteConstants;
import org.osgi.service.remoteserviceadmin.RemoteServiceAdmin;
import org.osgi.util.tracker.ServiceTracker;
import org.osgi.util.tracker.ServiceTrackerCustomizer;

/**
 * Exports every service that asked to be exported.
 *
 * <p>The simplest policy there is, and the one the specification
 * describes: a service says {@code service.exported.interfaces}, and it
 * is exported. Remote Service Admin itself has no opinion about which
 * services those are — that is deliberate, and this is the thing that
 * has the opinion.
 *
 * <p>A deployment that wants another one writes another component:
 * export only what a filter matches, export nothing, export into a
 * particular scope. That is why this is separate and why it is small.
 *
 * <p>Every export happens on this component's own thread, never on the
 * thread that told it something changed (#164). That thread belongs to
 * whoever registered the service or the admin, and an export may have to
 * wait for exactly that someone: the REST distribution waits until the
 * Jakarta REST whiteboard has deployed what it registered, and the
 * whiteboard deploys on the thread that also registers its runtime —
 * which is the thread an admin arrives on, through the chain of
 * components that runtime satisfies. Exporting there waited for itself
 * until it timed out. One thread, too, and not a pool: the claims below
 * stay simple when only one thread ever reads and writes them.
 *
 * <p>An export that fails is asked again on its own, after a pause that
 * doubles from one second up to thirty (#338). Most failures at that
 * point say only that something is not up yet — a broker whose token
 * issuer is still starting or one that is restarting answers 503, one
 * that is not there refuses the connection — and none of them changes
 * the service, so waiting for a change of the service waited for a
 * restart. When the answer names a time to come back, the pause follows it
 * and does not double (#389). The first
 * failure is one line in the log; a refusal, and a failure that lasts, is
 * a warning.
 */
@Designate(ocd = TopologyPolicy.class)
@Component(immediate = true, configurationPid = TopologyPolicy.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE)
public class ExportEverythingAsked implements ServiceTrackerCustomizer<Object, Collection<ExportRegistration>> {

	private static final Logger LOG = Logger.getLogger(ExportEverythingAsked.class.getName());

	/**
	 * Every admin in the framework.
	 *
	 * <p>There is one per configuration type, and they come and go with
	 * the transports they are for — so this is a whiteboard, not a
	 * setting: dynamic, multiple, and bound through methods so the
	 * arrival of one is something this component is told about rather
	 * than something it reads out of a field by luck.
	 */
	@Reference(name = "admins", cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC)
	void addAdmin(RemoteServiceAdmin admin, Map<String, Object> properties) {
		admins.add(admin);
		Object supported = properties.get("remote.configs.supported");
		spokenByAdmin.put(admin, supported == null ? admin.getClass().getSimpleName()
				: String.valueOf(supported));
		run(() -> exportThrough(admin));
	}

	void removeAdmin(RemoteServiceAdmin admin) {
		admins.remove(admin);
		spokenByAdmin.remove(admin);
		// Its exports went with it. Another admin of the same type has to
		// find the service waiting, not exported.
		run(() -> {
			for (Asked asked : List.copyOf(questions.keySet())) {
				if (asked.admin() == admin) {
					withdraw(asked, questions.remove(asked));
				}
			}
		});
	}

	/**
	 * What each admin says it speaks, kept for the one message that
	 * needs it: a service nobody exported, and why.
	 */
	private final Map<RemoteServiceAdmin, String> spokenByAdmin = new ConcurrentHashMap<>();

	private final List<RemoteServiceAdmin> admins = new CopyOnWriteArrayList<>();

	/**
	 * Everything that asked to be exported, with whatever came of it.
	 *
	 * <p>A service with an empty collection is one no admin has taken
	 * yet, and it stays here on purpose: it is what {@link #addAdmin}
	 * comes back to. Only exports that worked are in a collection — a
	 * failed one is not something an admin took.
	 */
	private final Map<ServiceReference<Object>, Collection<ExportRegistration>> exported = new ConcurrentHashMap<>();

	/** One admin's question about one service. */
	private record Asked(RemoteServiceAdmin admin, ServiceReference<Object> reference) {
	}

	/** What came of it. */
	private static final class Answer {
		/** What this admin exported, all of it in the service's collection as well. */
		List<ExportRegistration> registrations = List.of();
		/** Set while the last answer was a failure. */
		Attempts attempts;
	}

	/**
	 * Which admin has already been asked about which service, and what it
	 * said.
	 *
	 * <p>Two events reach the export path routinely: a service
	 * registering, and an admin arriving and being offered everything
	 * that was waiting. Each sees what the other left, so asking without
	 * this note means exporting twice. A note that is no longer the one
	 * here belongs to a question that was overtaken — by a change of the
	 * service, by the policy applied anew — and whoever holds it does
	 * nothing. Read and written on {@link #exporter} only, which is why it
	 * needs no locking.
	 */
	private final Map<Asked, Answer> questions = new HashMap<>();

	/** What each service asked for when the admins were asked about it. On {@link #exporter} only. */
	private final Map<ServiceReference<Object>, List<Object>> demands = new HashMap<>();

	/** The properties that say how a service wants to be exported; when they change, it is exported anew. */
	private static final List<String> DEMANDS = List.of(RemoteConstants.SERVICE_EXPORTED_INTERFACES,
			RemoteConstants.SERVICE_EXPORTED_CONFIGS, RemoteConstants.SERVICE_EXPORTED_INTENTS,
			RemoteConstants.SERVICE_EXPORTED_INTENTS_EXTRA);

	/** The pause before the first retry; doubled for each one after it. */
	long firstRetryMillis = Attempts.Pace.DEFAULT.firstMillis();

	/** The longest pause between two retries. */
	long longestRetryMillis = Attempts.Pace.DEFAULT.longestMillis();

	/** The shortest pause when the broker asked to come back later; up to half of it is added at random. */
	long askedRetryMillis = Attempts.Pace.DEFAULT.askedMillis();

	/** The one thread every export, update, retry and claim runs on. */
	private final ScheduledThreadPoolExecutor exporter = new ScheduledThreadPoolExecutor(1, task -> {
		Thread thread = new Thread(task, "fennec-rsa-topology-export");
		thread.setDaemon(true);
		return thread;
	});

	{
		// A retry still waiting when the component goes is dropped, not run.
		exporter.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
	}

	private ServiceTracker<Object, Collection<ExportRegistration>> tracker;

	private BundleContext context;

	private String policy;

	@Activate
	void activate(BundleContext context, TopologyPolicy policy, Map<String, Object> properties)
			throws InvalidSyntaxException {
		this.context = context;
		if (properties.get(FennecNode.PROPERTY) instanceof String node) {
			run(() -> Thread.currentThread().setName("fennec-rsa-topology-export-" + node));
		}
		apply(policy);
	}

	/**
	 * The policy changed — or, far more often, the same configuration was
	 * delivered a second time while the framework started. Taking it
	 * here rather than letting the component be destroyed and rebuilt is
	 * what keeps an export that is running at that moment from finding
	 * its provider dead (#107). And what does not change the policy does
	 * not take anything back.
	 */
	@Modified
	void modified(TopologyPolicy policy) throws InvalidSyntaxException {
		if (!policy.policy().equals(this.policy)) {
			stop();
			apply(policy);
		}
	}

	private void apply(TopologyPolicy policy) throws InvalidSyntaxException {
		this.policy = policy.policy();
		LOG.info("[DDSR] topology policy is " + this.policy);
		if (TopologyPolicy.MANUAL.equals(this.policy)) {
			return;
		}
		tracker = new ServiceTracker<>(context,
				context.createFilter("(" + RemoteConstants.SERVICE_EXPORTED_INTERFACES + "=*)"), this);
		tracker.open();
	}

	@Deactivate
	void deactivate() {
		stop();
		// Not waited for: an export still running finishes on its own,
		// finds its service no longer tracked and closes what it got.
		exporter.shutdown();
	}

	/** Stop exporting on our own and take back what we exported. */
	private void stop() {
		if (tracker != null) {
			tracker.close();
			tracker = null;
		}
		exported.values().forEach(ExportEverythingAsked::close);
		exported.clear();
		run(() -> {
			questions.forEach(this::withdraw);
			questions.clear();
			demands.clear();
		});
	}

	/** Hands something to the export thread; dropped when the component is gone. */
	private void run(Runnable task) {
		later(task, 0);
	}

	private void later(Runnable task, long millis) {
		try {
			exporter.schedule(() -> {
				try {
					task.run();
				} catch (RuntimeException | LinkageError failure) {
					// An executor keeps this to itself otherwise.
					LOG.log(Level.WARNING, "[DDSR] the topology manager failed at an export", failure);
				}
			}, millis, TimeUnit.MILLISECONDS);
		} catch (RejectedExecutionException shutDown) {
			// The component is going; nothing is exported after it.
		}
	}

	/**
	 * Waits until everything handed to the export thread so far is done.
	 * For tests, which otherwise could not tell "not exported" from "not
	 * exported yet".
	 */
	void settle() {
		CompletableFuture.runAsync(() -> {
		}, exporter).join();
	}

	@Override
	public Collection<ExportRegistration> addingService(ServiceReference<Object> reference) {
		Collection<ExportRegistration> registrations = new CopyOnWriteArrayList<>();
		exported.put(reference, registrations);
		run(() -> exportEverywhere(reference, registrations));
		return registrations;
	}

	private void exportEverywhere(ServiceReference<Object> reference, Collection<ExportRegistration> registrations) {
		if (!stillTracked(reference, registrations)) {
			return;
		}
		demands.put(reference, demandsOf(reference));
		for (RemoteServiceAdmin admin : admins) {
			// Every admin is asked: each serves one configuration type,
			// and a service that names none should be exported by all of
			// them - which is what a promiscuous topology manager means.
			exportThrough(admin, reference, registrations);
		}
		if (!stillTracked(reference, registrations)) {
			return;
		}
		if (!registrations.isEmpty()) {
			LOG.info("[DDSR] exported " + reference);
		} else if (questions.entrySet().stream().noneMatch(
				asked -> asked.getKey().reference().equals(reference) && asked.getValue().attempts != null)) {
			// What failed has been said, with the time of the next attempt.
			//
			// No admin speaks the configuration type this service asked
			// for. It stays tracked all the same, because an admin is a
			// component like any other and may simply not be up yet; when
			// one arrives, addAdmin comes back to it.
			//
			// Both sides in the message, because the two ways this ends
			// badly look identical without them: an admin that is not up
			// yet (fine, it will be asked) and a service asking for a
			// type nobody here will ever speak (not fine, and invisible
			// until someone wonders why nothing happened).
			LOG.info("[DDSR] nothing exports " + reference + " yet — it asks for "
					+ asksFor(reference) + ", and " + spoken() + " is here");
		}
	}

	/** Which configuration types a service asks to be exported over. */
	private static String asksFor(ServiceReference<Object> reference) {
		Object configs = reference.getProperty(RemoteConstants.SERVICE_EXPORTED_CONFIGS);
		if (configs == null) {
			return "any type";
		}
		return configs instanceof Object[] several ? Arrays.toString(several) : String.valueOf(configs);
	}

	/** Which types the admins in this runtime actually speak. */
	private String spoken() {
		return spokenByAdmin.isEmpty() ? "no admin" : List.copyOf(spokenByAdmin.values()).toString();
	}

	/**
	 * Whether a service is still the one this component tracks under
	 * that collection. It is not when it went away, or when the policy
	 * was applied anew, while its export was waiting for this thread.
	 */
	private boolean stillTracked(ServiceReference<Object> reference, Collection<ExportRegistration> registrations) {
		return exported.get(reference) == registrations;
	}

	/**
	 * Offers everything that asked to be exported to an admin that just
	 * arrived.
	 *
	 * <p>Without this, an admin is only ever asked about services that
	 * register after it. That is the wrong way round: a service says it
	 * wants to be exported and then waits, while the transports and the
	 * admin above them take their time coming up. The example provider
	 * exported nothing at all for exactly this reason, and the TCK never
	 * showed it because the TCK exports by hand.
	 */
	private void exportThrough(RemoteServiceAdmin admin) {
		if (!admins.contains(admin)) {
			return;
		}
		exported.forEach((reference, registrations) -> {
			boolean wasWaiting = registrations.isEmpty();
			exportThrough(admin, reference, registrations);
			if (wasWaiting && !registrations.isEmpty()) {
				// Said out loud, because the message before it was
				// "nothing exports this yet" and a reader is owed the
				// other half. Without it the only sign that the wait
				// ended is the absence of further complaints.
				LOG.info("[DDSR] exported " + reference + " — the admin it was waiting for is here");
			}
		});
	}

	/**
	 * Asks one admin to export one service, once.
	 *
	 * @return false if the export failed; true if it worked, and also if
	 *         the admin declined or had been asked already
	 */
	private boolean exportThrough(RemoteServiceAdmin admin, ServiceReference<Object> reference,
			Collection<ExportRegistration> registrations) {
		if (!stillTracked(reference, registrations)) {
			return true;
		}
		// One admin exports one service once. Without the note, a service
		// registering while an admin arrives was exported twice through the
		// same admin — two endpoints and two announcements for one service
		// (#124).
		Asked asked = new Asked(admin, reference);
		if (questions.containsKey(asked)) {
			return true;
		}
		Answer answer = new Answer();
		questions.put(asked, answer);
		return ask(asked, answer, registrations);
	}

	/**
	 * Puts the question. What failed is asked about again, later: the note
	 * stays until then, so nothing else asks in between.
	 */
	private boolean ask(Asked asked, Answer answer, Collection<ExportRegistration> registrations) {
		List<ExportRegistration> exports = new ArrayList<>();
		Throwable failure = null;
		try {
			for (ExportRegistration registration : asked.admin().exportService(asked.reference(), null)) {
				if (registration.getException() == null) {
					exports.add(registration);
				} else {
					// Closing it is what releases whatever it holds. It is
					// not kept, because what an admin failed to do is not
					// something it took.
					failure = registration.getException();
					registration.close();
				}
			}
		} catch (RuntimeException | LinkageError failed) {
			// One service that cannot be exported must not stop the others.
			failure = failed;
		}
		if (!exports.isEmpty() || failure == null) {
			// Asked again because one interface of several failed, the
			// others come back a second time. The new hand on them is taken
			// before the old one lets go, so they stay up in between.
			registrations.addAll(exports);
			withdraw(asked, answer);
			answer.registrations = exports;
		}
		if (!stillTracked(asked.reference(), registrations) || !admins.contains(asked.admin())) {
			// The service or the admin left, or the policy was applied
			// anew, while the admin was exporting. Nothing will close this
			// later. The note stays: whoever left has queued its own
			// cleanup behind this task, and dropping it here would let a
			// task queued in between export the same service again.
			withdraw(asked, answer);
			registrations.removeAll(exports);
			return failure == null;
		}
		if (failure == null) {
			answer.attempts = null;
			return true;
		}
		if (answer.attempts == null) {
			answer.attempts = new Attempts();
		}
		long delay = answer.attempts.failed(LOG, "exporting " + asked.reference(), failure, new Attempts.Pace(
				firstRetryMillis, longestRetryMillis, askedRetryMillis, Attempts.Pace.DEFAULT.patienceMillis()));
		later(() -> retry(asked, answer, registrations), delay);
		return false;
	}

	private void retry(Asked asked, Answer answer, Collection<ExportRegistration> registrations) {
		if (questions.get(asked) != answer || !admins.contains(asked.admin())
				|| !stillTracked(asked.reference(), registrations)) {
			return;
		}
		int failures = answer.attempts.count();
		if (ask(asked, answer, registrations) && !answer.registrations.isEmpty()) {
			LOG.info("[DDSR] exported " + asked.reference() + " — on attempt " + (failures + 1));
		}
	}

	/** Closes what one admin exported for one service. */
	private void withdraw(Asked asked, Answer answer) {
		Collection<ExportRegistration> registrations = exported.get(asked.reference());
		if (registrations != null) {
			registrations.removeAll(answer.registrations);
		}
		close(answer.registrations);
		answer.registrations = List.of();
	}

	/** Forgets what the admins said about a service, and closes what they exported for it. */
	private void withdrawAll(ServiceReference<Object> reference) {
		for (Asked asked : List.copyOf(questions.keySet())) {
			if (asked.reference().equals(reference)) {
				withdraw(asked, questions.remove(asked));
			}
		}
	}

	private static List<Object> demandsOf(ServiceReference<Object> reference) {
		return DEMANDS.stream().map(reference::getProperty)
				.map(value -> value instanceof Object[] several ? List.of(several) : value == null ? "" : value)
				.map(Object.class::cast)
				.toList();
	}

	@Override
	public void modifiedService(ServiceReference<Object> reference, Collection<ExportRegistration> registrations) {
		run(() -> modified(reference, registrations));
	}

	private void modified(ServiceReference<Object> reference, Collection<ExportRegistration> registrations) {
		if (!stillTracked(reference, registrations)) {
			return;
		}
		List<Object> asks = demandsOf(reference);
		boolean asksDifferently = !asks.equals(demands.put(reference, asks));
		if (asksDifferently || registrations.isEmpty()) {
			// It wants another transport, other interfaces, other intents:
			// what is up is not what it asks for any more. Or nothing is
			// exported yet, and the change may be exactly what makes it
			// exportable: a service that named a configuration type nobody
			// here spoke, reconfigured to one that is up. Every admin has
			// answered about the old properties, so the question is put
			// again.
			//
			// Found with #98: the example provider asks to be exported
			// over the transport its deployment names, which arrives as
			// a configuration after the service is registered. Without
			// this, it was never exported at all and nothing said why.
			withdrawAll(reference);
			for (RemoteServiceAdmin admin : admins) {
				exportThrough(admin, reference, registrations);
			}
			if (!registrations.isEmpty()) {
				LOG.info("[DDSR] exported " + reference + " after it changed what it asks for");
			}
			return;
		}
		// Properties changed. Re-exporting would mean closing and opening
		// the endpoint, which a consumer would see as the service going
		// away and coming back. Saying the endpoint anew is what
		// ExportRegistration.update is for (#99), and the transport stays
		// up while it happens.
		for (ExportRegistration registration : registrations) {
			try {
				registration.update(null);
			} catch (RuntimeException | LinkageError failure) {
				LOG.log(Level.WARNING, "[DDSR] updating the export of " + reference + " failed", failure);
			}
		}
	}

	@Override
	public void removedService(ServiceReference<Object> reference, Collection<ExportRegistration> registrations) {
		// Withdrawn here and now, not on the export thread: the service is
		// going away, and its endpoint must not outlive it. An export of
		// it still waiting there finds it untracked and closes its own.
		exported.remove(reference, registrations);
		close(registrations);
		run(() -> {
			withdrawAll(reference);
			demands.remove(reference);
		});
		LOG.info("[DDSR] withdrew " + reference);
	}

	private static void close(Collection<ExportRegistration> registrations) {
		registrations.forEach(registration -> {
			try {
				registration.close();
			} catch (RuntimeException | LinkageError failure) {
				LOG.log(Level.WARNING, "[DDSR] withdrawing an export failed", failure);
			}
		});
	}
}
