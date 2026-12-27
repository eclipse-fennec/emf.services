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


package org.eclipse.fennec.tags.service.core;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.common.util.TreeIterator;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.util.EcoreUtil.Copier;
import org.eclipse.fennec.tags.EffectiveTag;
import org.eclipse.fennec.tags.MatchMode;
import org.eclipse.fennec.tags.RequestedTag;
import org.eclipse.fennec.tags.Tag;
import org.eclipse.fennec.tags.TagAssignment;
import org.eclipse.fennec.tags.TagChange;
import org.eclipse.fennec.tags.TagChangeKind;
import org.eclipse.fennec.tags.TagOrigin;
import org.eclipse.fennec.tags.TagRegistry;
import org.eclipse.fennec.tags.TagRule;
import org.eclipse.fennec.tags.TagTarget;
import org.eclipse.fennec.tags.TagsFactory;
import org.eclipse.fennec.tags.service.InvalidTagException;
import org.eclipse.fennec.tags.service.TagService;
import org.eclipse.fennec.tags.service.TagStore;
import org.eclipse.fennec.tags.service.TagStoreException;
import org.eclipse.fennec.tags.service.TagSubjects;
import org.eclipse.fennec.tags.service.TagSubjects.Subject;
import org.eclipse.fennec.tags.service.UnknownTagException;
import org.osgi.framework.Filter;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.InvalidSyntaxException;

/**
 * The tag service over one {@link TagRegistry}, kept in a {@link TagStore}.
 *
 * <p>Every change runs under one write lock, is written before it is
 * acknowledged, and is rolled back when the write fails — the registry is
 * copied before the change and put back. Reads run under the read lock
 * and answer copies. The sources of targets are asked before a lock is
 * taken and listeners are told after it is given back: both are code of
 * somebody else.
 *
 * <p>What a target carries is worked out when a query asks, from three
 * places: the administrator's assignments (kept here), the tags the target
 * asks for itself (from its {@link TagSubjects}, carried when the tag
 * exists and is self-assignable) and the rules over its properties. Nothing of
 * that is stored per target, so a tag created after a target arrived
 * applies to it at once.
 *
 * <p>Needs the Fennec OCL engine: a tag's path is derived in OCL
 * ({@link Tag#getPath()}), and EMF binds that derivation when a tag object
 * is created — the engine has to be registered before the first registry
 * is loaded.
 */
public final class TagServiceImpl implements TagService {

	private static final Logger LOG = Logger.getLogger(TagServiceImpl.class.getName());

	/** The longest path a target may ask for. */
	private static final int LONGEST_PATH = 500;

	/** How many of the requests filed at once the log names. */
	private static final int NAMED_IN_LOG = 5;

	/**
	 * How much targets may ask for.
	 *
	 * @param tagsPerTarget how many of the tags one target asks for are
	 *                      looked at, configured as
	 *                      {@code max.tags.per.target}
	 * @param openRequests  how many requests may wait for an
	 *                      administrator, configured as {@code max.requests}
	 */
	public record Limits(int tagsPerTarget, int openRequests) {

		public static final Limits DEFAULT = new Limits(100, 10_000);
	}

	/** One request: who asks for which path. */
	private record Wanted(String kind, String key, String path) {
	}

	private final TagStore store;

	private final Limits limits;

	private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

	private final List<TagSubjects> sources = new CopyOnWriteArrayList<>();

	private final Map<TagSubjects, AutoCloseable> subscriptions = new ConcurrentHashMap<>();

	private TagRegistry registry;

	/** The tags by the paths they had before; taken anew with every change. */
	private Map<String, Tag> formerPaths = Map.of();

	private final List<Consumer<TagChange>> listeners = new CopyOnWriteArrayList<>();

	/** What the change running under the write lock has done so far; reported once it is kept. */
	private final List<TagChange> pending = new ArrayList<>();

	/** What was kept and not told yet, filled under the write lock: the order of the changes. */
	private final Queue<TagChange> untold = new ConcurrentLinkedQueue<>();

	/** More than zero while a thread tells the listeners; that one takes what others add. */
	private final AtomicInteger telling = new AtomicInteger();

	/** Rules are read once per filter text; a filter is immutable. */
	private final Map<String, Filter> filters = new ConcurrentHashMap<>();

	/**
	 * @throws TagStoreException when the store holds something that is not
	 *                           a tag registry, or cannot be read
	 */
	public TagServiceImpl(TagStore store) {
		this(store, Limits.DEFAULT);
	}

	/**
	 * @throws TagStoreException when the store holds something that is not
	 *                           a tag registry, or cannot be read
	 */
	public TagServiceImpl(TagStore store, Limits limits) {
		this.store = store;
		this.limits = limits;
		try {
			this.registry = store.load();
		} catch (IOException readFailure) {
			throw new TagStoreException("the tag registry could not be read: " + readFailure.getMessage(), readFailure);
		}
		settle();
	}

	/**
	 * A source of targets arrived. Its targets ask for their tags now —
	 * that is the first time this service sees them — and again whenever
	 * the source says they registered.
	 */
	public void addSubjects(TagSubjects subjects) {
		sources.add(subjects);
		subscriptions.put(subjects, subjects.onRegistered(this::registered));
		try {
			List<Subject> present = new ArrayList<>();
			for (String kind : subjects.kinds()) {
				present.addAll(subjects.subjects(kind));
			}
			registered(present);
		} catch (RuntimeException sourceFailure) {
			LOG.log(Level.WARNING, "[Tags] the targets of a new source could not be read", sourceFailure);
		}
	}

	/** A source of targets went away; its targets are no longer answered. */
	public void removeSubjects(TagSubjects subjects) {
		sources.remove(subjects);
		AutoCloseable subscription = subscriptions.remove(subjects);
		if (subscription != null) {
			try {
				subscription.close();
			} catch (Exception closeFailure) {
				LOG.log(Level.FINE, "[Tags] closing a subscription failed", closeFailure);
			}
		}
	}

	/**
	 * Targets registered: what each asks for and may not give itself is
	 * filed as a request, unless the same request is open already. A
	 * request an administrator discarded is filed again this way — nothing
	 * is blocked. Filed under the target's family, so one decision holds
	 * for the next version of the target too.
	 */
	void registered(Collection<Subject> subjects) {
		if (subjects == null || subjects.isEmpty()) {
			return;
		}
		for (Subject subject : subjects) {
			if (subject.requestedTags().size() > limits.tagsPerTarget()) {
				LOG.warning("[Tags] " + subject.kind() + " " + subject.key() + " asks for "
						+ subject.requestedTags().size() + " tags, only the first " + limits.tagsPerTarget()
						+ " are looked at (max.tags.per.target of the tag service)");
			}
		}
		int wanted = read(() -> wanted(subjects).size());
		if (wanted == 0) {
			return;
		}
		boolean tight = read(() -> registry.getRequests().size()) + wanted > limits.openRequests();
		Map<String, Set<String>> present = tight ? presentKeys() : Map.of();
		try {
			write(() -> {
				file(wanted(subjects), present);
				return null;
			});
		} catch (RuntimeException notKept) {
			LOG.log(Level.WARNING, "[Tags] requests could not be filed", notKept);
		}
	}

	/** What the targets ask for that is neither granted nor filed yet, with who asks. */
	private Map<Wanted, Subject> wanted(Collection<Subject> subjects) {
		Set<Wanted> filed = new HashSet<>();
		for (RequestedTag request : registry.getRequests()) {
			if (request.getTarget() != null) {
				filed.add(new Wanted(request.getTarget().getKind(), request.getTarget().getKey(), request.getPath()));
			}
		}
		Map<Wanted, Subject> wanted = new LinkedHashMap<>();
		for (Subject subject : subjects) {
			for (String path : asked(subject)) {
				Wanted one = new Wanted(subject.kind(), subject.family(), path);
				if (!filed.contains(one) && !granted(path, subject)) {
					wanted.putIfAbsent(one, subject);
				}
			}
		}
		return wanted;
	}

	private void file(Map<Wanted, Subject> wanted, Map<String, Set<String>> present) {
		int room = limits.openRequests() - registry.getRequests().size();
		if (wanted.size() > room) {
			room += dropWhatIsGone(present, wanted.keySet());
		}
		List<String> named = new ArrayList<>();
		int filed = 0;
		for (Map.Entry<Wanted, Subject> one : wanted.entrySet()) {
			if (filed >= room) {
				break;
			}
			Wanted asked = one.getKey();
			RequestedTag request = TagsFactory.eINSTANCE.createRequestedTag();
			request.setPath(asked.path());
			request.setTarget(target(asked.kind(), asked.key()));
			request.setRequestedBy(one.getValue().key());
			request.setRequestedAt(new Date());
			registry.getRequests().add(request);
			changed(TagChangeKind.REQUESTED, asked.path(), null, request.getTarget(), null, null);
			filed++;
			if (named.size() < NAMED_IN_LOG) {
				named.add(asked.kind() + " " + asked.key() + " asks for '" + asked.path() + "'");
			}
		}
		if (filed > 0) {
			LOG.info("[Tags] filed for an administrator: " + String.join(", ", named)
					+ (filed > named.size() ? " and " + (filed - named.size()) + " more" : ""));
		}
		if (filed < wanted.size()) {
			LOG.warning("[Tags] " + (wanted.size() - filed) + " requests were not filed: " + limits.openRequests()
					+ " are open already. Accept or discard some, or raise max.requests of the tag service");
		}
	}

	/** Makes room: requests of targets no source knows any more go. Answers how many. */
	private int dropWhatIsGone(Map<String, Set<String>> present, Set<Wanted> asking) {
		Set<String> askingNow = asking.stream().map(one -> one.kind() + " " + one.key()).collect(Collectors.toSet());
		List<RequestedTag> gone = new ArrayList<>();
		for (RequestedTag request : registry.getRequests()) {
			TagTarget target = request.getTarget();
			Set<String> known = target == null ? null : present.get(target.getKind());
			if (known != null && !known.contains(target.getKey())
					&& !askingNow.contains(target.getKind() + " " + target.getKey())) {
				gone.add(request);
			}
		}
		if (!gone.isEmpty()) {
			registry.getRequests().removeAll(gone);
			gone.forEach(request -> changed(TagChangeKind.REQUEST_DISCARDED, request.getPath(), null,
					request.getTarget(), null, null));
			LOG.info("[Tags] " + gone.size() + " requests of targets that are gone were dropped to make room");
		}
		return gone.size();
	}

	/** Per kind the keys and families there are; a kind one of whose sources failed is left out. */
	private Map<String, Set<String>> presentKeys() {
		Map<String, Set<String>> present = new HashMap<>();
		Set<String> unsure = new HashSet<>();
		for (TagSubjects source : sources) {
			for (String kind : source.kinds()) {
				try {
					Set<String> keys = present.computeIfAbsent(kind, k -> new HashSet<>());
					for (Subject subject : source.subjects(kind)) {
						keys.add(subject.key());
						keys.add(subject.family());
					}
				} catch (RuntimeException sourceFailure) {
					LOG.log(Level.FINE, "[Tags] a source of '" + kind + "' could not be read", sourceFailure);
					unsure.add(kind);
				}
			}
		}
		present.keySet().removeAll(unsure);
		return present;
	}

	/** The paths a target asks for that a tag can have, as far as the limit goes. */
	private Set<String> asked(Subject subject) {
		Set<String> paths = new LinkedHashSet<>();
		for (String requested : subject.requestedTags()) {
			String path = normalize(requested);
			if (!isPath(path)) {
				LOG.log(Level.FINE, () -> "[Tags] " + subject.kind() + " " + subject.key()
						+ " asks for a path no tag can have");
				continue;
			}
			if (paths.size() == limits.tagsPerTarget()) {
				break;
			}
			paths.add(path);
		}
		return paths;
	}

	private static boolean isPath(String path) {
		if (path.isEmpty() || path.length() > LONGEST_PATH) {
			return false;
		}
		for (String segment : path.split("/", -1)) {
			if (whyNoId(segment) != null) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Whether a target asking for this path has it without asking an
	 * administrator: it may give it itself, an administrator already
	 * assigned it, or a rule gives it.
	 */
	private boolean granted(String path, Subject subject) {
		Tag tag = resolve(path);
		return tag != null && (tag.isSelfAssignable() || assigned(tag, subject) || byRule(tag, subject));
	}

	/** Whether an administrator put this tag on the target or on its family. */
	private boolean assigned(Tag tag, Subject subject) {
		for (TagAssignment assignment : registry.getAssignments()) {
			if (assignment.getTag() == tag && names(assignment.getTarget(), subject)) {
				return true;
			}
		}
		return false;
	}

	private static boolean names(TagTarget target, Subject subject) {
		return target != null && subject.kind().equals(target.getKind()) && subject.namedBy(target.getKey());
	}

	/** Whether a rule puts this tag on the target. */
	private boolean byRule(Tag tag, Subject subject) {
		for (TagRule rule : registry.getRules()) {
			if (rule.getTag() == tag && matches(rule, subject)) {
				return true;
			}
		}
		return false;
	}

	private boolean matches(TagRule rule, Subject subject) {
		if (!subject.kind().equals(rule.getKind())) {
			return false;
		}
		try {
			return filter(rule.getFilter()).matches(subject.properties());
		} catch (InvalidTagException unreadable) {
			// Kept from an earlier version that read it differently; a rule
			// that cannot be read matches nothing rather than failing a query.
			LOG.log(Level.FINE, "[Tags] a rule cannot be read: " + rule.getFilter(), unreadable);
			return false;
		}
	}

	private Filter filter(String text) {
		return filters.computeIfAbsent(text == null ? "" : text, raw -> {
			try {
				return FrameworkUtil.createFilter(raw);
			} catch (InvalidSyntaxException unreadable) {
				throw new InvalidTagException("not an LDAP filter: '" + raw + "' (" + unreadable.getMessage() + ")");
			}
		});
	}

	private RequestedTag request(String path, String kind, String key) {
		for (RequestedTag request : registry.getRequests()) {
			TagTarget target = request.getTarget();
			if (path.equals(request.getPath()) && target != null
					&& kind.equals(target.getKind()) && key.equals(target.getKey())) {
				return request;
			}
		}
		return null;
	}

	@Override
	public AutoCloseable onChange(Consumer<TagChange> listener) {
		listeners.add(listener);
		return () -> listeners.remove(listener);
	}

	/** Notes a change of the write running now; reported once it is kept. */
	private void changed(TagChangeKind kind, String path, String formerPath, TagTarget target, String ruleKind,
			String filter) {
		TagChange change = TagsFactory.eINSTANCE.createTagChange();
		change.setKind(kind);
		change.setPath(path);
		change.setFormerPath(formerPath);
		change.setTarget(target == null ? null : EcoreUtil.copy(target));
		change.setRuleKind(ruleKind);
		change.setFilter(filter);
		change.setAt(new Date());
		pending.add(change);
	}

	// ------------------------------------------------------------------
	// The tree
	// ------------------------------------------------------------------

	@Override
	public List<Tag> tags() {
		return read(() -> new ArrayList<>(EcoreUtil.copyAll(registry.getTags())));
	}

	@Override
	public String known(String path) {
		return read(() -> resolve(path)) == null ? null : normalize(path);
	}

	@Override
	public boolean carries(String path, Subject subject) {
		return read(() -> {
			Tag wanted = resolve(path);
			return wanted != null && carries(wanted, subject);
		});
	}

	@Override
	public String putTag(String parentPath, String id, String name, String description, boolean selfAssignable) {
		return write(() -> {
			Tag parent = isRoot(parentPath) ? null : require(parentPath);
			String checked = validId(id);
			Tag tag = sibling(parent, checked, null);
			if (tag == null) {
				tag = TagsFactory.eINSTANCE.createTag();
				tag.setId(checked);
				siblingsOf(parent).add(tag);
			}
			tag.setName(name);
			tag.setDescription(description);
			tag.setSelfAssignable(selfAssignable);
			changed(TagChangeKind.TAG_PUT, tag.getPath(), null, null, null, null);
			return tag.getPath();
		});
	}

	@Override
	public String moveTag(String path, String newParentPath, String newId) {
		return write(() -> {
			Tag tag = require(path);
			Tag newParent = isRoot(newParentPath) ? null : require(newParentPath);
			for (Tag above = newParent; above != null; above = above.getParent()) {
				if (above == tag) {
					throw new InvalidTagException("'" + tag.getPath() + "' cannot move under itself");
				}
			}
			String id = newId == null || newId.isBlank() ? tag.getId() : validId(newId);
			if (sibling(newParent, id, tag) != null) {
				throw new InvalidTagException("'" + id + "' is taken under " + describe(newParent));
			}
			String from = tag.getPath();
			Map<Tag, String> before = new LinkedHashMap<>();
			for (Tag moving : subtree(tag)) {
				before.put(moving, moving.getPath());
			}
			siblingsOf(newParent).add(tag);
			tag.setId(id);
			before.forEach((moved, oldPath) -> {
				if (!oldPath.equals(moved.getPath()) && !moved.getFormerPaths().contains(oldPath)) {
					moved.getFormerPaths().add(oldPath);
				}
			});
			if (!from.equals(tag.getPath())) {
				changed(TagChangeKind.TAG_MOVED, tag.getPath(), from, null, null, null);
			}
			return tag.getPath();
		});
	}

	@Override
	public void removeTag(String path) {
		write(() -> {
			Tag tag = require(path);
			changed(TagChangeKind.TAG_REMOVED, tag.getPath(), null, null, null, null);
			Set<Tag> going = new HashSet<>(subtree(tag));
			registry.getAssignments().removeIf(assignment -> going.contains(assignment.getTag()));
			registry.getRules().removeIf(rule -> going.contains(rule.getTag()));
			EcoreUtil.remove(tag);
			return null;
		});
	}

	// ------------------------------------------------------------------
	// Assignments
	// ------------------------------------------------------------------

	@Override
	public void assign(String path, String kind, String key) {
		write(() -> {
			Tag tag = require(path);
			if (assignment(tag, kind, key) == null) {
				TagAssignment assignment = TagsFactory.eINSTANCE.createTagAssignment();
				assignment.setTag(tag);
				assignment.setTarget(target(kind, key));
				assignment.setAssignedAt(new Date());
				registry.getAssignments().add(assignment);
				changed(TagChangeKind.ASSIGNED, tag.getPath(), null, assignment.getTarget(), null, null);
			}
			return null;
		});
	}

	@Override
	public void unassign(String path, String kind, String key) {
		write(() -> {
			Tag tag = require(path);
			TagAssignment assignment = assignment(tag, kind, key);
			if (assignment != null) {
				registry.getAssignments().remove(assignment);
				changed(TagChangeKind.UNASSIGNED, tag.getPath(), null, assignment.getTarget(), null, null);
			}
			return null;
		});
	}

	// ------------------------------------------------------------------
	// Rules
	// ------------------------------------------------------------------

	@Override
	public void putRule(String path, String kind, String filter) {
		write(() -> {
			Tag tag = require(path);
			if (kind == null || kind.isBlank()) {
				throw new InvalidTagException("a rule needs the kind of target it looks at");
			}
			filter(filter);
			if (rule(tag, kind, filter) == null) {
				TagRule rule = TagsFactory.eINSTANCE.createTagRule();
				rule.setTag(tag);
				rule.setKind(kind);
				rule.setFilter(filter);
				registry.getRules().add(rule);
				changed(TagChangeKind.RULE_PUT, tag.getPath(), null, null, kind, filter);
			}
			return null;
		});
	}

	@Override
	public void removeRule(String path, String kind, String filter) {
		write(() -> {
			Tag tag = require(path);
			TagRule rule = rule(tag, kind, filter);
			if (rule == null) {
				throw new UnknownTagException("no rule " + filter + " for " + kind + " to '" + tag.getPath() + "'");
			}
			registry.getRules().remove(rule);
			changed(TagChangeKind.RULE_REMOVED, tag.getPath(), null, null, kind, filter);
			return null;
		});
	}

	@Override
	public TagRegistry rules() {
		return read(() -> {
			// One copier for the tree and the rules, so the copied rules
			// point at the copied tags and the answer is one document.
			Copier copier = new Copier();
			Collection<Tag> tree = copier.copyAll(registry.getTags());
			Collection<TagRule> rules = copier.copyAll(registry.getRules());
			copier.copyReferences();
			TagRegistry answer = TagsFactory.eINSTANCE.createTagRegistry();
			answer.getTags().addAll(tree);
			answer.getRules().addAll(rules);
			return answer;
		});
	}

	private TagRule rule(Tag tag, String kind, String filter) {
		for (TagRule rule : registry.getRules()) {
			if (rule.getTag() == tag && String.valueOf(kind).equals(rule.getKind())
					&& String.valueOf(filter).equals(rule.getFilter())) {
				return rule;
			}
		}
		return null;
	}

	// ------------------------------------------------------------------
	// Requests
	// ------------------------------------------------------------------

	@Override
	public List<RequestedTag> requestedTags() {
		Set<String> kinds = read(() -> registry.getRequests().stream().map(RequestedTag::getTarget)
				.filter(target -> target != null).map(TagTarget::getKind).collect(Collectors.toSet()));
		Map<String, Map<String, List<Subject>>> familiesByKind = new HashMap<>();
		for (String kind : kinds) {
			familiesByKind.put(kind, subjects(kind).stream().collect(Collectors.groupingBy(Subject::family)));
		}
		return read(() -> {
			List<RequestedTag> open = new ArrayList<>();
			for (RequestedTag request : registry.getRequests()) {
				TagTarget target = request.getTarget();
				List<Subject> family = target == null ? List.of()
						: familiesByKind.getOrDefault(target.getKind(), Map.of()).getOrDefault(target.getKey(), List.of());
				if (target == null || !settled(request, family)) {
					open.add(EcoreUtil.copy(request));
				}
			}
			open.sort(Comparator.comparing(RequestedTag::getRequestedAt,
					Comparator.nullsFirst(Comparator.naturalOrder())));
			return open;
		});
	}

	/** Whether whoever asks has the tag by now, without anybody deciding on the request. */
	private boolean settled(RequestedTag request, List<Subject> family) {
		Tag tag = resolve(request.getPath());
		if (tag == null) {
			return false;
		}
		if (tag.isSelfAssignable()
				|| assignment(tag, request.getTarget().getKind(), request.getTarget().getKey()) != null) {
			return true;
		}
		List<Subject> asking = family.stream().filter(subject -> asked(subject).contains(request.getPath())).toList();
		return !asking.isEmpty() && asking.stream().allMatch(subject -> granted(request.getPath(), subject));
	}

	@Override
	public void acceptRequestedTag(String path, String kind, String key) {
		write(() -> {
			String normalized = normalize(path);
			RequestedTag request = request(normalized, kind, key);
			if (request == null) {
				throw new UnknownTagException("no request for '" + normalized + "' by " + kind + " " + key);
			}
			Tag tag = ensure(normalized);
			if (assignment(tag, kind, key) == null) {
				TagAssignment assignment = TagsFactory.eINSTANCE.createTagAssignment();
				assignment.setTag(tag);
				assignment.setTarget(target(kind, key));
				assignment.setAssignedAt(new Date());
				registry.getAssignments().add(assignment);
			}
			registry.getRequests().remove(request);
			changed(TagChangeKind.REQUEST_ACCEPTED, tag.getPath(), null, request.getTarget(), null, null);
			return null;
		});
	}

	@Override
	public void discardRequestedTag(String path, String kind, String key) {
		write(() -> {
			String normalized = normalize(path);
			RequestedTag request = request(normalized, kind, key);
			if (request == null) {
				throw new UnknownTagException("no request for '" + normalized + "' by " + kind + " " + key);
			}
			registry.getRequests().remove(request);
			changed(TagChangeKind.REQUEST_DISCARDED, normalized, null, request.getTarget(), null, null);
			return null;
		});
	}

	/** The tag a path names, created with the parents it needs where missing. */
	private Tag ensure(String path) {
		Tag existing = resolve(path);
		if (existing != null) {
			return existing;
		}
		Tag parent = null;
		for (String segment : path.split("/")) {
			String id = validId(segment);
			Tag next = sibling(parent, id, null);
			if (next == null) {
				next = TagsFactory.eINSTANCE.createTag();
				next.setId(id);
				siblingsOf(parent).add(next);
			}
			parent = next;
		}
		return parent;
	}

	// ------------------------------------------------------------------
	// Queries
	// ------------------------------------------------------------------

	@Override
	public List<String> find(List<String> paths, MatchMode mode, String kind) {
		List<Subject> subjects = subjects(kind);
		return read(() -> {
			List<Tag> wanted = new ArrayList<>();
			for (String path : paths == null ? List.<String>of() : paths) {
				Tag tag = resolve(path);
				if (tag != null) {
					wanted.add(tag);
				} else if (mode == MatchMode.ALL) {
					return List.of();
				}
			}
			if (wanted.isEmpty()) {
				return List.of();
			}
			Set<String> keys = new TreeSet<>();
			for (Subject subject : subjects) {
				if (mode == MatchMode.ALL ? wanted.stream().allMatch(tag -> carries(tag, subject))
						: wanted.stream().anyMatch(tag -> carries(tag, subject))) {
					keys.add(subject.key());
				}
			}
			return List.copyOf(keys);
		});
	}

	@Override
	public List<EffectiveTag> tagsOf(String kind, String key) {
		List<Subject> named = subjects(kind).stream().filter(subject -> subject.namedBy(key)).toList();
		return read(() -> {
			Map<Tag, Set<TagOrigin>> carried = new LinkedHashMap<>();
			for (TagAssignment assignment : registry.getAssignments()) {
				TagTarget target = assignment.getTarget();
				if (target != null && target.getKind().equals(kind) && (target.getKey().equals(key)
						|| named.stream().anyMatch(subject -> subject.namedBy(target.getKey())))) {
					add(carried, assignment.getTag(), TagOrigin.ADMIN);
				}
			}
			for (Subject subject : named) {
				for (TagRule rule : registry.getRules()) {
					if (matches(rule, subject)) {
						add(carried, rule.getTag(), TagOrigin.RULE);
					}
				}
				for (String path : asked(subject)) {
					Tag tag = resolve(path);
					if (tag != null && tag.isSelfAssignable()) {
						add(carried, tag, TagOrigin.SOURCE);
					}
				}
			}
			List<EffectiveTag> effective = new ArrayList<>();
			carried.forEach((tag, origins) -> {
				for (TagOrigin origin : origins) {
					EffectiveTag one = TagsFactory.eINSTANCE.createEffectiveTag();
					one.setPath(tag.getPath());
					one.setOrigin(origin);
					effective.add(one);
				}
			});
			effective.sort(Comparator.comparing(EffectiveTag::getPath).thenComparing(EffectiveTag::getOrigin));
			return effective;
		});
	}

	// ------------------------------------------------------------------

	private static void add(Map<Tag, Set<TagOrigin>> carried, Tag tag, TagOrigin origin) {
		carried.computeIfAbsent(tag, t -> EnumSet.noneOf(TagOrigin.class)).add(origin);
	}

	/** Whether a target carries the wanted tag, itself or through a descendant. */
	private boolean carries(Tag wanted, Subject subject) {
		for (TagAssignment assignment : registry.getAssignments()) {
			if (names(assignment.getTarget(), subject) && covers(wanted, assignment.getTag())) {
				return true;
			}
		}
		for (TagRule rule : registry.getRules()) {
			if (covers(wanted, rule.getTag()) && matches(rule, subject)) {
				return true;
			}
		}
		for (String path : asked(subject)) {
			Tag tag = resolve(path);
			if (tag != null && tag.isSelfAssignable() && covers(wanted, tag)) {
				return true;
			}
		}
		return false;
	}

	/** Whether the wanted tag is this one or an ancestor of it. */
	private static boolean covers(Tag wanted, Tag tag) {
		for (Tag above = tag; above != null; above = above.getParent()) {
			if (above == wanted) {
				return true;
			}
		}
		return false;
	}

	/** The targets of a kind every source knows. Never under the lock: a source is somebody else's code. */
	private List<Subject> subjects(String kind) {
		List<Subject> subjects = new ArrayList<>();
		for (TagSubjects source : sources) {
			try {
				if (source.kinds().contains(kind)) {
					subjects.addAll(source.subjects(kind));
				}
			} catch (RuntimeException sourceFailure) {
				// One source that cannot answer must not take the others along.
				LOG.log(Level.WARNING, "[Tags] a source of '" + kind + "' failed, answering without it", sourceFailure);
			}
		}
		return subjects;
	}

	/**
	 * The tag a path names: its current path first, a former one second.
	 * {@code null} when no tag has it.
	 */
	private Tag resolve(String path) {
		String normalized = normalize(path);
		if (normalized.isEmpty()) {
			return null;
		}
		Tag tag = null;
		EList<Tag> level = registry.getTags();
		for (String segment : normalized.split("/")) {
			tag = null;
			for (Tag candidate : level) {
				if (segment.equals(candidate.getId())) {
					tag = candidate;
					break;
				}
			}
			if (tag == null) {
				break;
			}
			level = tag.getChildren();
		}
		return tag != null ? tag : formerPaths.get(normalized);
	}

	private Tag require(String path) {
		Tag tag = resolve(path);
		if (tag == null) {
			throw new UnknownTagException("no tag '" + normalize(path) + "'");
		}
		return tag;
	}

	private List<Tag> allTags() {
		List<Tag> all = new ArrayList<>();
		for (Tag root : registry.getTags()) {
			all.addAll(subtree(root));
		}
		return all;
	}

	private static List<Tag> subtree(Tag tag) {
		List<Tag> all = new ArrayList<>();
		all.add(tag);
		for (TreeIterator<EObject> contents = tag.eAllContents(); contents.hasNext();) {
			if (contents.next() instanceof Tag descendant) {
				all.add(descendant);
			}
		}
		return all;
	}

	private EList<Tag> siblingsOf(Tag parent) {
		return parent == null ? registry.getTags() : parent.getChildren();
	}

	/** The sibling with this id under the parent, other than {@code except}. */
	private Tag sibling(Tag parent, String id, Tag except) {
		for (Tag candidate : siblingsOf(parent)) {
			if (candidate != except && id.equals(candidate.getId())) {
				return candidate;
			}
		}
		return null;
	}

	private TagAssignment assignment(Tag tag, String kind, String key) {
		for (TagAssignment assignment : registry.getAssignments()) {
			TagTarget target = assignment.getTarget();
			if (assignment.getTag() == tag && target != null
					&& kind.equals(target.getKind()) && key.equals(target.getKey())) {
				return assignment;
			}
		}
		return null;
	}

	private static TagTarget target(String kind, String key) {
		if (kind == null || kind.isBlank() || key == null || key.isBlank()) {
			throw new InvalidTagException("a target needs a kind and a key");
		}
		TagTarget target = TagsFactory.eINSTANCE.createTagTarget();
		target.setKind(kind);
		target.setKey(key);
		return target;
	}

	private static String validId(String id) {
		String wrong = whyNoId(id);
		if (wrong != null) {
			throw new InvalidTagException(wrong);
		}
		return id;
	}

	/** What keeps this from being an id, or {@code null}. A path is trimmed where it is read, so an id has no blanks around it. */
	private static String whyNoId(String id) {
		if (id == null || id.isBlank()) {
			return "a tag needs an id";
		}
		if (id.contains("/")) {
			return "an id has no '/': '" + id + "'";
		}
		if (!id.equals(id.trim())) {
			return "an id has no blanks around it: '" + id + "'";
		}
		if (id.chars().anyMatch(Character::isISOControl)) {
			return "an id has no control characters";
		}
		return null;
	}

	private static String describe(Tag parent) {
		return parent == null ? "the roots" : "'" + parent.getPath() + "'";
	}

	private static boolean isRoot(String parentPath) {
		return normalize(parentPath).isEmpty();
	}

	private static String normalize(String path) {
		if (path == null) {
			return "";
		}
		String trimmed = path.trim();
		while (trimmed.startsWith("/")) {
			trimmed = trimmed.substring(1);
		}
		while (trimmed.endsWith("/")) {
			trimmed = trimmed.substring(0, trimmed.length() - 1);
		}
		return trimmed;
	}

	// ------------------------------------------------------------------
	// Locking and keeping
	// ------------------------------------------------------------------

	private <T> T read(Supplier<T> query) {
		lock.readLock().lock();
		try {
			return query.get();
		} finally {
			lock.readLock().unlock();
		}
	}

	/**
	 * Runs a change, keeps it, and puts the registry back as it was when
	 * the change is refused or cannot be kept. One that changed nothing is
	 * neither written nor told.
	 */
	private <T> T write(Supplier<T> change) {
		T result;
		lock.writeLock().lock();
		try {
			TagRegistry before = EcoreUtil.copy(registry);
			pending.clear();
			try {
				result = change.get();
				if (!pending.isEmpty()) {
					store.save(registry);
					settle();
					untold.addAll(pending);
				}
			} catch (IOException writeFailure) {
				registry = before;
				settle();
				throw new TagStoreException("the change could not be kept and was rolled back: "
						+ writeFailure.getMessage(), writeFailure);
			} catch (RuntimeException | Error refused) {
				registry = before;
				settle();
				throw refused;
			} finally {
				pending.clear();
			}
		} finally {
			lock.writeLock().unlock();
		}
		tell();
		return result;
	}

	/** Takes anew what is derived from the registry: the former paths, and which filters are still used. */
	private void settle() {
		Map<String, Tag> former = new HashMap<>();
		for (Tag tag : allTags()) {
			for (String path : tag.getFormerPaths()) {
				former.putIfAbsent(path, tag);
			}
		}
		formerPaths = former;
		filters.keySet().retainAll(registry.getRules().stream()
				.map(rule -> rule.getFilter() == null ? "" : rule.getFilter()).collect(Collectors.toSet()));
	}

	/**
	 * Tells the listeners what was kept, one change after the other and
	 * outside the lock, since a listener may read the service again. One
	 * thread tells at a time; a change made meanwhile, by a listener or by
	 * another thread, is told by that one, after what came before it.
	 */
	private void tell() {
		if (telling.getAndIncrement() != 0) {
			return;
		}
		int seen = 1;
		do {
			for (TagChange change = untold.poll(); change != null; change = untold.poll()) {
				for (Consumer<TagChange> listener : listeners) {
					try {
						listener.accept(EcoreUtil.copy(change));
					} catch (RuntimeException | Error listenerFailure) {
						LOG.log(Level.WARNING, "[Tags] a change listener failed", listenerFailure);
					}
				}
			}
			seen = telling.addAndGet(-seen);
		} while (seen != 0);
	}
}
