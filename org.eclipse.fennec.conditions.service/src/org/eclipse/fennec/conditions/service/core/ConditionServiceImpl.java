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

import java.io.IOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.Diagnostician;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.conditions.ConditionDefinition;
import org.eclipse.fennec.conditions.ConditionExpression;
import org.eclipse.fennec.conditions.ConditionReport;
import org.eclipse.fennec.conditions.ConditionState;
import org.eclipse.fennec.conditions.ConditionsFactory;
import org.eclipse.fennec.conditions.ExpectedCondition;
import org.eclipse.fennec.conditions.ExpectedConditionState;
import org.eclipse.fennec.conditions.ExpressionState;
import org.eclipse.fennec.conditions.MatchState;
import org.eclipse.fennec.conditions.Reporter;
import org.eclipse.fennec.conditions.ServiceMatch;
import org.eclipse.fennec.conditions.fingerprint.ConditionFingerprint;
import org.eclipse.fennec.conditions.service.ConditionService;
import org.eclipse.fennec.conditions.service.ConditionStore;
import org.eclipse.fennec.conditions.service.ConditionStoreException;
import org.eclipse.fennec.conditions.service.Expressions;
import org.eclipse.fennec.conditions.service.InvalidConditionException;
import org.eclipse.fennec.conditions.service.InvalidReportException;
import org.eclipse.fennec.conditions.service.ServiceSource;
import org.eclipse.fennec.conditions.service.ServiceSource.Offer;
import org.eclipse.fennec.conditions.service.UnknownConditionException;
import org.osgi.framework.Filter;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.InvalidSyntaxException;

/**
 * The condition service over a store, a source of services and an
 * expression engine.
 *
 * <p>One lock guards every condition. A change of the services only asks
 * the worker for an evaluation, and any number of changes before it runs
 * share that one evaluation. The services are read and the expressions
 * evaluated without the lock, since both may take their time; what was
 * seen is taken over under it. Listeners are told on the worker as well,
 * queued under the lock, so they hear states in the order they came about
 * and may take their time without holding anybody up but each other.
 *
 * <p>The worker must have exactly one thread. It is the caller's to stop,
 * after {@link #close()}.
 */
public final class ConditionServiceImpl implements ConditionService, AutoCloseable {

	private static final Logger LOG = Logger.getLogger(ConditionServiceImpl.class.getName());

	/** How long to wait after an evaluation that failed as a whole. */
	private static final long RETRY_SECONDS = 1;

	/** A mistake in a client must not fill the service. */
	private static final int MOST_PER_OWNER = 100;

	/** The longest text in a condition of an owner, a filter say. */
	private static final int LONGEST_TEXT = 4_000;

	/** How many entries the conditions of one owner have together, unless configured ({@code max.entries.per.owner}). */
	public static final int MOST_ENTRIES_PER_OWNER = 1_000;

	/** Between an owner and the id of a condition of theirs; an id has none. */
	private static final String SEPARATOR = "/";

	/** Ids that are nobody's to register. */
	private static final String RESERVED = "fennec.";

	private final ConditionStore store;
	private final ServiceSource source;
	private final Expressions expressions;
	private final ScheduledExecutorService worker;
	private final Clock clock;
	private final LongSupplier nanos;
	private final int mostEntriesPerOwner;

	private final Object lock = new Object();
	/** Replaced, never changed, so a change that is not kept leaves it as it was. */
	private Map<String, Tracked> conditions = new LinkedHashMap<>();
	/**
	 * Starts with the time, so that after a restart it goes on above what
	 * it was: whoever still holds a state from before takes the new ones.
	 */
	private long revision;
	/** What {@link #READY} is made of: said from outside, and that every condition was looked at. */
	private boolean ready;
	private boolean evaluated;
	private boolean closed;
	/** Why it never becomes ready: what it was given and could not take. */
	private final List<String> problems = new ArrayList<>();

	private final Reports reports;
	/** When a report that is missing no longer may just not have been repeated yet. */
	private final long graceEnds;
	/** When reports are looked at for lapsed ones, or null. */
	private Long nextDrop;
	/** When the conditions are looked at next because of the time, or null. */
	private Long nextLook;
	/** Whether the last evaluation failed as a whole, which is said once. */
	private boolean failing;

	private final AtomicBoolean asked = new AtomicBoolean();
	/** Counts the changes of the services, to tell whether what was seen may be outdated. */
	private final AtomicLong changes = new AtomicLong();
	private final List<Consumer<ConditionState>> listeners = new CopyOnWriteArrayList<>();
	private final AutoCloseable watching;

	/**
	 * @param given what belongs to the configuration and counts over what is kept
	 * @param nanos measures hold times: a time source that never jumps, as
	 *            a wall clock does on a device that sets it after starting
	 * @param graceSeconds how long from now a missing report leaves a
	 *            condition unknown
	 * @param mostEntriesPerOwner how many entries the conditions of one
	 *            owner may have together
	 */
	public ConditionServiceImpl(ConditionStore store, GivenConditions given, ServiceSource source, Expressions expressions,
			ScheduledExecutorService worker, Clock clock, LongSupplier nanos, int graceSeconds, int mostEntriesPerOwner) {
		this.store = store;
		this.source = source;
		this.expressions = expressions;
		this.worker = worker;
		this.clock = clock;
		this.nanos = nanos;
		this.mostEntriesPerOwner = mostEntriesPerOwner;
		this.revision = clock.millis();
		this.reports = new Reports(nanos, this::now);
		this.graceEnds = nanos.getAsLong() + TimeUnit.SECONDS.toNanos(graceSeconds);
		ConditionDefinition own = ConditionsFactory.eINSTANCE.createConditionDefinition();
		own.setId(READY);
		Tracked readiness = new Tracked(own, null, now());
		readiness.known = false;
		conditions.put(READY, readiness);
		take(given);
		takeKept();
		// Listening first, so nothing that changes meanwhile is missed.
		this.watching = source.onChange(this::servicesChanged);
		evaluateAll();
	}

	/**
	 * What the store holds, one definition after the other: one that cannot
	 * be used is left out and the others work. What is dropped here is
	 * dropped in the store too, or it would be back, long outdated, some day.
	 */
	private void takeKept() {
		List<ConditionDefinition> kept;
		try {
			kept = store.load();
		} catch (IOException failure) {
			throw new ConditionStoreException("the conditions could not be read: " + failure.getMessage(), failure);
		}
		List<String> unusable = new ArrayList<>();
		boolean dropped = false;
		for (ConditionDefinition definition : kept) {
			String id = definition.getId();
			Tracked same = id == null ? null : conditions.get(id);
			if (id != null && id.startsWith(RESERVED)) {
				LOG.warning("[Conditions] '" + id + "' is not taken from the store: ids starting with " + RESERVED
						+ " are the service's own");
			} else if (same != null && same.given) {
				LOG.warning("[Conditions] '" + id
						+ "' is given with the configuration, what was kept under that id is dropped");
				dropped = true;
			} else if (same != null) {
				unusable.add("'" + id + "' is there twice, the first one counts");
			} else {
				try {
					checkForm(definition);
					conditions.put(id, new Tracked(definition, null, now()));
				} catch (RuntimeException refused) {
					unusable.add(refused.getMessage());
				}
			}
		}
		if (!unusable.isEmpty()) {
			unusable.forEach(why -> LOG.severe("[Conditions] a kept condition is left out: " + why));
			try {
				LOG.severe("[Conditions] everything that was kept stays readable in " + store.keepCopy());
			} catch (IOException failure) {
				LOG.log(Level.SEVERE, "[Conditions] what was kept could not be copied; it is in the store until the"
						+ " next condition is registered or removed", failure);
				return;
			}
		}
		if (dropped || !unusable.isEmpty()) {
			try {
				replace(conditions, true);
			} catch (ConditionStoreException failure) {
				LOG.log(Level.WARNING, "[Conditions] what was dropped is still in the store", failure);
			}
		}
	}

	private void take(GivenConditions given) {
		problems.addAll(given.problems());
		for (ConditionDefinition definition : given.definitions()) {
			try {
				ConditionDefinition copy = registrable(definition);
				if (conditions.containsKey(copy.getId())) {
					throw new InvalidConditionException("condition '" + copy.getId() + "' is given twice");
				}
				refuseCircle(copy);
				Tracked tracked = new Tracked(copy, null, now());
				tracked.given = true;
				conditions.put(copy.getId(), tracked);
			} catch (InvalidConditionException refused) {
				problems.add(refused.getMessage());
			}
		}
		problems.forEach(problem -> LOG.severe(
				"[Conditions] not ready until the given conditions are corrected and this is restarted: " + problem));
	}

	@Override
	public void ready(boolean isReady) {
		synchronized (lock) {
			ready = isReady;
			if (!closed) {
				settle(conditions.get(READY));
				settleExpecting();
			}
		}
	}

	@Override
	public void report(Reporter by, ConditionReport report) {
		if (report == null) {
			throw new InvalidReportException("there is no report in the request");
		}
		Diagnostic result = Diagnostician.INSTANCE.validate(report);
		if (result.getSeverity() >= Diagnostic.ERROR) {
			throw new InvalidReportException("the report '" + report.getName() + "' is not valid: " + problems(result));
		}
		synchronized (lock) {
			if (closed) {
				return;
			}
			if (reports.take(by, report)) {
				servicesChanged();
			}
			dropWhenLapsed();
		}
	}

	/** One look ahead at a time, however often reports are repeated. */
	private void dropWhenLapsed() {
		long left = reports.nextLapse();
		long due = nanos.getAsLong() + left;
		if (left == Long.MAX_VALUE || nextDrop != null && nextDrop - due <= 0) {
			return;
		}
		nextDrop = due;
		worker.schedule(() -> dropLapsed(due), left, TimeUnit.NANOSECONDS);
	}

	private void dropLapsed(long due) {
		synchronized (lock) {
			if (closed || nextDrop == null || nextDrop != due) {
				return;
			}
			nextDrop = null;
			if (reports.dropLapsed()) {
				servicesChanged();
			}
			dropWhenLapsed();
		}
	}

	@Override
	public ConditionState register(ConditionDefinition definition) {
		return put(registrable(definition), null);
	}

	/** A copy of a definition that is nobody's own. */
	private ConditionDefinition registrable(ConditionDefinition definition) {
		ConditionDefinition copy = checked(definition);
		if (copy.getId().startsWith(RESERVED)) {
			throw new InvalidConditionException("the id '" + copy.getId() + "' starts with '" + RESERVED
					+ "', which is kept for the service's own conditions");
		}
		return copy;
	}

	@Override
	public ConditionState registerFor(String owner, ConditionDefinition definition) {
		ConditionDefinition copy = checked(definition);
		if (!copy.getExpressions().isEmpty()) {
			throw new InvalidConditionException("condition '" + copy.getId()
					+ "' has expressions, which only a condition registered by an administrator may have");
		}
		refuseLongText(copy);
		copy.setId(owned(owner, copy.getId()));
		return put(copy, owner);
	}

	private ConditionState put(ConditionDefinition definition, String owner) {
		synchronized (lock) {
			Tracked before = conditions.get(definition.getId());
			if (before != null && before.saysTheSame(definition)
					&& (before.given || EcoreUtil.equals(before.definition, definition))) {
				return before.state();
			}
			refuse(definition, owner, before);
		}
		Tracked tracked = new Tracked(definition, owner, now());
		long seenAt = changes.get();
		Seen seen = tracked.see(new Services());
		synchronized (lock) {
			Tracked before = conditions.get(definition.getId());
			boolean same = before != null && before.saysTheSame(definition);
			if (same && before.given) {
				return before.state();
			}
			refuse(definition, owner, before);
			if (before != null) {
				tracked.satisfied = before.satisfied;
				tracked.since = before.since;
			}
			if (same) {
				// Only another order or description: kept, and no news to anybody.
				tracked.fallingSince = before.fallingSince;
				tracked.changedAt = before.changedAt;
				tracked.known = before.known;
			}
			tracked.take(seen);
			Map<String, Tracked> next = new LinkedHashMap<>(conditions);
			next.put(definition.getId(), tracked);
			replace(next, owner == null);
			if (changes.get() != seenAt) {
				// An evaluation may have begun without this one.
				servicesChanged();
			}
			if (same) {
				return tracked.state();
			}
			tracked.known = !isTooEarly(tracked);
			if (tracked.satisfied != (tracked.known && tracked.fulfilled())) {
				// Another definition, not an interruption: nothing is held.
				tracked.turn();
			}
			tell(tracked);
			settleExpecting();
			return tracked.state();
		}
	}

	/** @param before what is there under the id, or null */
	private void refuse(ConditionDefinition definition, String owner, Tracked before) {
		if (before != null && before.given) {
			throw new InvalidConditionException("condition '" + definition.getId()
					+ "' is given with the configuration of this service, which is where it is changed");
		}
		if (owner != null) {
			List<Tracked> theirs = ownedBy(owner);
			if (before == null && theirs.size() >= MOST_PER_OWNER) {
				throw new InvalidConditionException(
						"'" + owner + "' has " + MOST_PER_OWNER + " conditions already, which is as many as one may");
			}
			int entries = entriesOf(definition) + theirs.stream().filter(tracked -> tracked != before)
					.mapToInt(tracked -> entriesOf(tracked.definition)).sum();
			if (entries > mostEntriesPerOwner) {
				throw new InvalidConditionException("the conditions of '" + owner + "' would have " + entries
						+ " entries together, " + mostEntriesPerOwner
						+ " is as many as one may (max.entries.per.owner of the condition service)");
			}
		}
		refuseCircle(definition);
	}

	private static int entriesOf(ConditionDefinition definition) {
		return definition.getMatchAll().size() + definition.getMatchNone().size() + definition.getConditions().size()
				+ definition.getReports().stream().mapToInt(expected -> 1 + expected.getReporters().size()).sum();
	}

	/** For the conditions of owners only: any consumer registers those, and nobody looks at them before. */
	private static void refuseLongText(ConditionDefinition definition) {
		refuseLongText(definition, definition.getId());
		definition.eAllContents().forEachRemaining(entry -> refuseLongText(entry, definition.getId()));
	}

	private static void refuseLongText(EObject entry, String id) {
		for (EAttribute attribute : entry.eClass().getEAllAttributes()) {
			if (entry.eGet(attribute) instanceof String text && text.length() > LONGEST_TEXT) {
				throw new InvalidConditionException("condition '" + abbreviated(id) + "' has a text of " + text.length()
						+ " characters (" + attribute.getName() + "), " + LONGEST_TEXT + " is the longest there may be");
			}
		}
	}

	private static String abbreviated(String id) {
		return id.length() <= 80 ? id : id.substring(0, 80) + "...";
	}

	/** Nobody else's condition can lead back to one of an owner: an expected id names one that is kept. */
	private void refuseCircle(ConditionDefinition definition) {
		List<String> way = new ArrayList<>(List.of(definition.getId()));
		if (leadsBack(definition, definition.getId(), way, new HashSet<>())) {
			throw new InvalidConditionException(
					"condition '" + definition.getId() + "' would expect itself: " + String.join(" -> ", way));
		}
	}

	private boolean leadsBack(ConditionDefinition from, String id, List<String> way, Set<String> seen) {
		for (ExpectedCondition expected : from.getConditions()) {
			way.add(expected.getId());
			Tracked next = conditions.get(expected.getId());
			if (expected.getId().equals(id)
					|| next != null && seen.add(expected.getId()) && leadsBack(next.definition, id, way, seen)) {
				return true;
			}
			way.removeLast();
		}
		return false;
	}

	@Override
	public void unregister(String id) {
		synchronized (lock) {
			if (READY.equals(id)) {
				throw new UnknownConditionException("'" + id + "' is the service's own and cannot be removed");
			}
			Tracked tracked = tracked(id);
			if (tracked.given) {
				throw new UnknownConditionException(
						"'" + id + "' is given with the configuration of this service and cannot be removed");
			}
			remove(tracked);
		}
	}

	@Override
	public void unregisterFor(String owner, String id) {
		synchronized (lock) {
			remove(tracked(owned(owner, id)));
		}
	}

	@Override
	public Set<String> owners() {
		synchronized (lock) {
			return conditions.values().stream().map(tracked -> tracked.owner).filter(Objects::nonNull)
					.collect(Collectors.toSet());
		}
	}

	@Override
	public void release(String owner) {
		synchronized (lock) {
			ownedBy(owner).forEach(this::remove);
		}
	}

	private List<Tracked> ownedBy(String owner) {
		return conditions.values().stream().filter(tracked -> owner.equals(tracked.owner)).toList();
	}

	private void remove(Tracked tracked) {
		Map<String, Tracked> next = new LinkedHashMap<>(conditions);
		next.remove(tracked.definition.getId());
		replace(next, tracked.owner == null);
		tracked.satisfied = false;
		tracked.known = true;
		tracked.since = now();
		tracked.removed = true;
		tell(tracked);
		settleExpecting();
	}

	@Override
	public ConditionState getState(String id) {
		synchronized (lock) {
			return tracked(id).state();
		}
	}

	@Override
	public List<ConditionState> getStates() {
		synchronized (lock) {
			return conditions.values().stream().map(Tracked::state).toList();
		}
	}

	@Override
	public AutoCloseable onChange(Consumer<ConditionState> listener) {
		listeners.add(listener);
		return () -> listeners.remove(listener);
	}

	/** Nothing is evaluated or told after this. */
	@Override
	public void close() {
		try {
			watching.close();
		} catch (Exception failure) {
			LOG.log(Level.FINE, "[Conditions] the source did not let go", failure);
		}
		synchronized (lock) {
			closed = true;
		}
	}

	// ---- evaluation ---------------------------------------------------

	private void servicesChanged() {
		changes.incrementAndGet();
		if (asked.compareAndSet(false, true)) {
			synchronized (lock) {
				if (!closed) {
					worker.execute(this::evaluateAll);
				}
			}
		}
	}

	/**
	 * Looks again when this time is over. One look ahead at a time, the
	 * earliest; whoever waits for a later one asks again then.
	 */
	private void lookIn(long left) {
		synchronized (lock) {
			long due = nanos.getAsLong() + left;
			if (closed || nextLook != null && nextLook - due <= 0) {
				return;
			}
			nextLook = due;
			worker.schedule(() -> lookAgain(due), left, TimeUnit.NANOSECONDS);
		}
	}

	private void lookAgain(long due) {
		synchronized (lock) {
			if (nextLook == null || nextLook != due) {
				return;
			}
			nextLook = null;
		}
		evaluateAll();
	}

	private void evaluateAll() {
		// Before reading: what changes from here on asks again.
		asked.set(false);
		try {
			List<Tracked> present;
			synchronized (lock) {
				if (closed) {
					return;
				}
				present = List.copyOf(conditions.values());
			}
			Services services = new Services();
			Map<Tracked, Seen> seen = new LinkedHashMap<>();
			present.forEach(tracked -> seen.put(tracked, tracked.see(services)));
			synchronized (lock) {
				if (closed) {
					return;
				}
				// One that was registered meanwhile has looked for itself.
				seen.forEach((tracked, found) -> {
					if (conditions.get(tracked.definition.getId()) == tracked) {
						tracked.take(found);
					}
				});
				expectedFirst().forEach(this::settle);
				if (!evaluated) {
					evaluated = true;
					settle(conditions.get(READY));
					settleExpecting();
				}
				failing = false;
			}
		} catch (RuntimeException | Error failure) {
			// An error too: the worker would drop it, and the conditions would stay as they are without a word.
			synchronized (lock) {
				LOG.log(failing ? Level.FINE : Level.WARNING,
						"[Conditions] the conditions could not be evaluated, trying again until they can", failure);
				failing = true;
			}
			lookIn(TimeUnit.SECONDS.toNanos(RETRY_SECONDS));
		}
	}

	/** After one condition changed: what others say about the services is as it was. */
	private void settleExpecting() {
		expectedFirst().filter(tracked -> !tracked.definition.getConditions().isEmpty()).forEach(this::settle);
	}

	/**
	 * Every condition after those it expects, so that none turns on what
	 * another one is about to stop saying.
	 */
	private Stream<Tracked> expectedFirst() {
		Set<Tracked> ordered = new LinkedHashSet<>();
		conditions.values().forEach(tracked -> order(tracked, ordered, new HashSet<>()));
		return ordered.stream();
	}

	private void order(Tracked tracked, Set<Tracked> ordered, Set<Tracked> underWay) {
		// Under way already only in a file somebody wrote a circle into.
		if (tracked == null || ordered.contains(tracked) || !underWay.add(tracked)) {
			return;
		}
		tracked.definition.getConditions().forEach(expected -> order(conditions.get(expected.getId()), ordered, underWay));
		ordered.add(tracked);
	}

	/** Turns the condition if its entries say so and its hold time is over. */
	private void settle(Tracked tracked) {
		if (isTooEarly(tracked)) {
			if (tracked.known) {
				tracked.known = false;
				tell(tracked);
			}
			return;
		}
		if (!tracked.known) {
			tracked.known = true;
			if (tracked.fulfilled() == tracked.satisfied) {
				tell(tracked);
				return;
			}
		}
		if (tracked.fulfilled() == tracked.satisfied) {
			tracked.fallingSince = null;
			return;
		}
		if (tracked.satisfied) {
			long now = nanos.getAsLong();
			if (tracked.fallingSince == null) {
				tracked.fallingSince = now;
			}
			long left = TimeUnit.SECONDS.toNanos(tracked.definition.getHoldSeconds()) - (now - tracked.fallingSince);
			if (left > 0) {
				lookIn(left);
				return;
			}
		}
		tracked.turn();
		tell(tracked);
	}

	/**
	 * Whether it cannot be said yet: this service has just started, and all
	 * that is missing may just not have come yet. A condition
	 * that held before stays what it is, the grace is for the start only.
	 */
	private boolean isTooEarly(Tracked tracked) {
		long left = graceEnds - nanos.getAsLong();
		if (left <= 0 || tracked.satisfied || !tracked.lacksOnlyTime()) {
			return false;
		}
		lookIn(left);
		return true;
	}

	/** What there is, read once per evaluation; the model only if an expression needs it. */
	private final class Services {

		private Map<String, List<Offer>> offers;
		private EObject model;

		List<Offer> offersOf(String contract) {
			if (offers == null) {
				offers = source.offers().stream().collect(Collectors.groupingBy(Offer::contract));
			}
			return offers.getOrDefault(contract, List.of());
		}

		EObject model() {
			if (model == null) {
				model = source.model();
			}
			return model;
		}
	}

	private record Entry(ServiceMatch match, Filter filter) {

		int found(Services services) {
			int found = 0;
			for (Offer offer : services.offersOf(match.getContract())) {
				if (filter == null || filter.matches(offer.properties())) {
					found++;
				}
			}
			return found;
		}

		MatchState look(Services services, boolean wanted) {
			MatchState state = ConditionsFactory.eINSTANCE.createMatchState();
			state.setContract(match.getContract());
			state.setFilter(match.getFilter());
			state.setMinimum(match.getMinimum());
			state.setFound(found(services));
			state.setFulfilled(state.getFound() >= match.getMinimum() == wanted);
			return state;
		}
	}

	/** What a condition's entries say about the services at one moment. */
	private record Seen(List<MatchState> all, List<MatchState> none, List<ExpressionState> expressions) {
	}

	/** One condition and what is known about it. Guarded by the lock, but for {@link #see}. */
	private final class Tracked {

		final ConditionDefinition definition;
		/** Whose it is, or null for one that is kept. */
		final String owner;
		final String fingerprint;
		private final List<Entry> all;
		private final List<Entry> none;

		boolean satisfied;
		boolean known = true;
		boolean removed;
		/** Part of the configuration: nobody's to change, and not written to the store. */
		boolean given;
		Date since;
		Long fallingSince;
		private long changedAt;

		private List<MatchState> allFound = List.of();
		private List<MatchState> noneFound = List.of();
		private List<ExpressionState> expressionsFound = List.of();
		private List<Reports.Found> reported = List.of();

		Tracked(ConditionDefinition definition, String owner, Date since) {
			this.definition = definition;
			this.owner = owner;
			this.fingerprint = ConditionFingerprint.fingerprint(definition);
			this.since = since;
			this.all = entries(definition.getMatchAll());
			this.none = entries(definition.getMatchNone());
		}

		/** Reads only what never changes here, so it needs no lock. */
		Seen see(Services services) {
			return new Seen(all.stream().map(entry -> entry.look(services, true)).toList(),
					none.stream().map(entry -> entry.look(services, false)).toList(),
					definition.getExpressions().stream().map(entry -> evaluate(entry, services)).toList());
		}

		void take(Seen seen) {
			allFound = seen.all();
			noneFound = seen.none();
			expressionsFound = seen.expressions();
			reported = definition.getReports().stream().map(reports::find).toList();
		}

		/** Apart from its order and its description. */
		boolean saysTheSame(ConditionDefinition other) {
			return fingerprint.equals(ConditionFingerprint.fingerprint(other));
		}

		boolean isOwn() {
			return READY.equals(definition.getId());
		}

		boolean fulfilled() {
			if (isOwn()) {
				return ready && evaluated && problems.isEmpty();
			}
			return servicesFulfilled() && reported.stream().allMatch(found -> found.state().isFulfilled())
					&& expected().allMatch(ExpectedConditionState::isFulfilled);
		}

		/** Something has not come yet, and nothing says no. */
		boolean lacksOnlyTime() {
			if (isOwn() && !problems.isEmpty()) {
				return false;
			}
			return !fulfilled() && servicesFulfilled()
					&& reported.stream().allMatch(found -> found.missing() || found.state().isFulfilled())
					&& expected().allMatch(state -> !state.isKnown() || state.isFulfilled());
		}

		/** How the expected conditions stand right now, not when the services were looked at. */
		private Stream<ExpectedConditionState> expected() {
			return definition.getConditions().stream().map(entry -> {
				ExpectedConditionState state = ConditionsFactory.eINSTANCE.createExpectedConditionState();
				state.setId(entry.getId());
				Tracked other = conditions.get(entry.getId());
				state.setRegistered(other != null);
				state.setKnown(other == null || other.known);
				state.setFulfilled(other != null && other.satisfied);
				return state;
			});
		}

		private boolean servicesFulfilled() {
			return allFound.stream().allMatch(MatchState::isFulfilled)
					&& noneFound.stream().allMatch(MatchState::isFulfilled)
					&& expressionsFound.stream().allMatch(ExpressionState::isFulfilled);
		}

		void turn() {
			satisfied = !satisfied;
			since = now();
			fallingSince = null;
		}

		ConditionState state() {
			ConditionState state = ConditionsFactory.eINSTANCE.createConditionState();
			state.setConditionId(definition.getId());
			state.setSatisfied(satisfied);
			state.setSince(since);
			state.setRevision(changedAt);
			state.setRemoved(removed);
			state.setFingerprint(fingerprint);
			state.setKnown(known);
			state.setGiven(given);
			if (isOwn() && !problems.isEmpty()) {
				state.setProblem("given conditions could not be taken: " + String.join("; ", problems));
			}
			state.getMatchAll().addAll(EcoreUtil.copyAll(allFound));
			state.getMatchNone().addAll(EcoreUtil.copyAll(noneFound));
			state.getExpressions().addAll(EcoreUtil.copyAll(expressionsFound));
			// Asked again: a repeated or reworded report is no reason to evaluate.
			definition.getReports().forEach(expected -> state.getReports().add(reports.find(expected).state()));
			expected().forEach(state.getConditions()::add);
			return state;
		}
	}

	private ExpressionState evaluate(ConditionExpression entry, Services services) {
		Expressions.Outcome outcome = expressions.evaluate(entry.getExpression(), services.model());
		ExpressionState state = ConditionsFactory.eINSTANCE.createExpressionState();
		state.setName(entry.getName());
		state.setFulfilled(outcome.holds());
		state.setProblem(outcome.problem());
		return state;
	}

	// ---- helpers ------------------------------------------------------

	private static String owned(String owner, String id) {
		return owner + SEPARATOR + id;
	}

	/** A copy of the definition that can be evaluated. */
	private ConditionDefinition checked(ConditionDefinition definition) {
		if (definition == null) {
			throw new InvalidConditionException("there is no condition in the request");
		}
		ConditionDefinition copy = EcoreUtil.copy(definition);
		check(copy);
		return copy;
	}

	private void check(ConditionDefinition definition) {
		checkForm(definition);
		for (ConditionExpression entry : definition.getExpressions()) {
			try {
				expressions.check(entry.getExpression());
			} catch (InvalidConditionException refused) {
				throw new InvalidConditionException(
						"expression '" + entry.getName() + "': " + refused.getMessage(), refused);
			}
		}
	}

	/** All but the expressions: one that cannot be read is said in the state of its condition. */
	private static void checkForm(ConditionDefinition definition) {
		Diagnostic result = Diagnostician.INSTANCE.validate(definition);
		if (result.getSeverity() >= Diagnostic.ERROR) {
			throw new InvalidConditionException("condition '" + definition.getId() + "' is not valid: "
					+ problems(result));
		}
		if (definition.getId().contains(SEPARATOR)) {
			throw new InvalidConditionException("the id '" + definition.getId() + "' has a '" + SEPARATOR
					+ "', which only separates an owner from the id of a condition of theirs");
		}
		entries(definition.getMatchAll());
		entries(definition.getMatchNone());
		for (ExpectedCondition expected : definition.getConditions()) {
			if (expected.getId().contains(SEPARATOR)) {
				throw new InvalidConditionException("condition '" + definition.getId() + "' expects '" + expected.getId()
						+ "', which belongs to an owner and would come and go with them");
			}
		}
	}

	private static String problems(Diagnostic result) {
		return result.getChildren().stream().map(Diagnostic::getMessage).collect(Collectors.joining("; "));
	}

	private static List<Entry> entries(List<ServiceMatch> matches) {
		List<Entry> entries = new ArrayList<>();
		for (ServiceMatch match : matches) {
			String raw = match.getFilter();
			try {
				entries.add(new Entry(match,
						raw == null || raw.isBlank() ? null : FrameworkUtil.createFilter(raw)));
			} catch (InvalidSyntaxException unreadable) {
				throw new InvalidConditionException("the filter " + raw + " for " + match.getContract()
						+ " cannot be read: " + unreadable.getMessage(), unreadable);
			}
		}
		return entries;
	}

	private Tracked tracked(String id) {
		Tracked tracked = conditions.get(id);
		if (tracked == null) {
			throw new UnknownConditionException("there is no condition '" + id + "'");
		}
		return tracked;
	}

	/** @param keep whether the change concerns a condition that is kept */
	private void replace(Map<String, Tracked> next, boolean keep) {
		if (keep) {
			try {
				store.save(next.values().stream().filter(tracked -> tracked.owner == null && !tracked.isOwn() && !tracked.given)
						.map(tracked -> tracked.definition).toList());
			} catch (IOException failure) {
				throw new ConditionStoreException("the conditions could not be written: " + failure.getMessage(),
						failure);
			}
		}
		conditions = next;
	}

	private void tell(Tracked tracked) {
		tracked.changedAt = ++revision;
		if (closed) {
			return;
		}
		ConditionState state = tracked.state();
		LOG.log(tracked.isOwn() ? Level.INFO : Level.FINE, () -> "[Conditions] " + state.getConditionId() + (state.isRemoved() ? " is removed"
				: !state.isKnown() ? " is not known yet"
				: state.isSatisfied() ? " is satisfied" : " is not satisfied"));
		worker.execute(() -> {
			for (Consumer<ConditionState> listener : listeners) {
				try {
					listener.accept(EcoreUtil.copy(state));
				} catch (RuntimeException | Error failure) {
					LOG.log(Level.WARNING, "[Conditions] a listener failed", failure);
				}
			}
		});
	}

	private Date now() {
		return Date.from(clock.instant());
	}
}
