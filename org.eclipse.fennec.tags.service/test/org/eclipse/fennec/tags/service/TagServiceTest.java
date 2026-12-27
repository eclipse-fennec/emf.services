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


package org.eclipse.fennec.tags.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.m2x.ocl.engine.internal.OclEngineImpl;
import org.eclipse.fennec.m2x.ocl.engine.internal.OclSettingDelegateFactory;
import org.eclipse.fennec.m2x.ocl.parser.OclParserSupport;
import org.eclipse.fennec.tags.EffectiveTag;
import org.eclipse.fennec.tags.MatchMode;
import org.eclipse.fennec.tags.RequestedTag;
import org.eclipse.fennec.tags.Tag;
import org.eclipse.fennec.tags.TagChange;
import org.eclipse.fennec.tags.TagChangeKind;
import org.eclipse.fennec.tags.TagOrigin;
import org.eclipse.fennec.tags.TagRegistry;
import org.eclipse.fennec.tags.TagsFactory;
import org.eclipse.fennec.tags.TagsPackage;
import org.eclipse.fennec.tags.service.TagSubjects.Subject;
import org.eclipse.fennec.tags.service.core.TagServiceImpl;
import org.eclipse.fennec.tags.service.store.XmiTagStore;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The tag service over a fake source of targets (#274): the tree, the
 * administrator's assignments, what a target carries and why, the
 * queries, renames that keep old names working, and a change that cannot
 * be kept being rolled back.
 */
class TagServiceTest {

	private static final String CONTRACT = "contract";
	private static final String IMPLEMENTATION = "implementation";

	@BeforeAll
	static void registerOcl() {
		EStructuralFeature.Internal.SettingDelegate.Factory.Registry.INSTANCE.put(
				"http://www.eclipse.org/fennec/m2x/ocl/1.0",
				new OclSettingDelegateFactory(new OclEngineImpl(new OclParserSupport())));
		((EStructuralFeature.Internal) TagsPackage.Literals.TAG__PATH).setSettingDelegate(null);
	}

	/** A store in memory that can be told to fail. */
	private static final class MemoryStore implements TagStore {
		TagRegistry kept = TagsFactory.eINSTANCE.createTagRegistry();
		boolean failing;
		int saves;

		@Override
		public TagRegistry load() {
			return EcoreUtil.copy(kept);
		}

		@Override
		public void save(TagRegistry registry) throws IOException {
			if (failing) {
				throw new IOException("disk full");
			}
			saves++;
			kept = EcoreUtil.copy(registry);
		}
	}

	/** Targets of two kinds, changeable by the test. */
	private static final class FakeSubjects implements TagSubjects {
		final List<Subject> subjects = new ArrayList<>();
		Consumer<Collection<Subject>> listener;

		/** A target registers (anew): the source says so. */
		void register(String kind, String key, String... requestedTags) {
			Subject subject = new Subject(kind, key, Map.of(), List.of(requestedTags));
			subjects.removeIf(s -> s.kind().equals(kind) && s.key().equals(key));
			subjects.add(subject);
			listener.accept(List.of(subject));
		}

		@Override
		public AutoCloseable onRegistered(Consumer<Collection<Subject>> registered) {
			listener = registered;
			return () -> listener = null;
		}

		void addWith(String kind, String key, Map<String, Object> properties) {
			subjects.add(new Subject(kind, key, properties, List.of()));
		}

		void add(String kind, String key, String... requestedTags) {
			subjects.add(new Subject(kind, key, Map.of(), List.of(requestedTags)));
		}

		@Override
		public Set<String> kinds() {
			return Set.of(CONTRACT, IMPLEMENTATION);
		}

		@Override
		public Collection<Subject> subjects(String kind) {
			return subjects.stream().filter(s -> s.kind().equals(kind)).toList();
		}
	}

	private final MemoryStore store = new MemoryStore();
	private final FakeSubjects subjects = new FakeSubjects();
	private TagServiceImpl tags;

	@BeforeEach
	void setUp() {
		tags = new TagServiceImpl(store);
		tags.addSubjects(subjects);
		tags.putTag(null, "payment", "Payment", null, false);
		tags.putTag("payment", "method", "Method", null, false);
		tags.putTag("payment/method", "card", "Card", null, true);
		tags.putTag("payment/method", "paypal", "PayPal", null, true);
		tags.putTag("payment", "terms", "Terms", null, false);
		tags.putTag("payment/terms", "instant", "Instant", null, false);
		tags.putTag("payment/terms", "installment", "Installment", null, false);
	}

	// ------------------------------------------------------------------ tree

	@Test
	void theTreeIsAnsweredAsCopies() {
		List<Tag> roots = tags.tags();

		assertThat(roots).extracting(Tag::getId).containsExactly("payment");
		roots.get(0).setId("changed");
		assertThat(tags.tags().get(0).getId()).as("a caller's copy changes nothing").isEqualTo("payment");
	}

	@Test
	void putTagUpdatesWhatIsThere() {
		String path = tags.putTag("payment/method", "card", "Credit card", "Visa and friends", false);

		assertThat(path).isEqualTo("payment/method/card");
		Tag card = tags.tags().get(0).getChildren().get(0).getChildren().get(0);
		assertThat(card.getName()).isEqualTo("Credit card");
		assertThat(card.isSelfAssignable()).isFalse();
		assertThat(card.getParent().getChildren()).hasSize(2);
	}

	@Test
	void anIdWithASlashOrUnderAMissingParentIsRefused() {
		assertThatThrownBy(() -> tags.putTag(null, "a/b", null, null, false)).isInstanceOf(InvalidTagException.class);
		assertThatThrownBy(() -> tags.putTag("nope", "x", null, null, false)).isInstanceOf(UnknownTagException.class);
	}

	@Test
	void aRenameKeepsTheOldPathsWorkingForTheWholeSubtree() {
		tags.assign("payment/method/card", IMPLEMENTATION, "card-provider");
		subjects.add(IMPLEMENTATION, "card-provider");

		String renamed = tags.moveTag("payment", null, "billing");

		assertThat(renamed).isEqualTo("billing");
		assertThat(tags.find(List.of("billing/method/card"), MatchMode.ANY, IMPLEMENTATION)).containsExactly("card-provider");
		assertThat(tags.find(List.of("payment/method/card"), MatchMode.ANY, IMPLEMENTATION))
				.as("the old path still names the tag").containsExactly("card-provider");
		assertThat(tags.tagsOf(IMPLEMENTATION, "card-provider")).extracting(EffectiveTag::getPath)
				.as("answers carry the current path").containsExactly("billing/method/card");
	}

	@Test
	void aMoveUnderAnotherParentMovesTheSubtree() {
		tags.putTag(null, "shop", null, null, false);

		assertThat(tags.moveTag("payment/terms", "shop", null)).isEqualTo("shop/terms");
		assertThat(tags.moveTag("payment/terms/instant", "shop/terms", "now")).as("found by its former path").isEqualTo("shop/terms/now");
	}

	@Test
	void aTagCannotMoveUnderItselfOrOntoATakenId() {
		assertThatThrownBy(() -> tags.moveTag("payment", "payment/method", null)).isInstanceOf(InvalidTagException.class);
		assertThatThrownBy(() -> tags.moveTag("payment/terms", "payment", "method")).isInstanceOf(InvalidTagException.class);
	}

	@Test
	void removingATagTakesItsSubtreeAndTheirAssignments() {
		tags.assign("payment/method/card", IMPLEMENTATION, "card-provider");
		subjects.add(IMPLEMENTATION, "card-provider");

		tags.removeTag("payment/method");

		assertThat(tags.tags().get(0).getChildren()).extracting(Tag::getId).containsExactly("terms");
		assertThat(tags.tagsOf(IMPLEMENTATION, "card-provider")).isEmpty();
		assertThat(store.kept.getAssignments()).isEmpty();
	}

	// ------------------------------------------------------------- carried

	@Test
	void anAdministratorsAssignmentIsCarried() {
		subjects.add(CONTRACT, "Payment");

		tags.assign("payment/terms/instant", CONTRACT, "Payment");
		tags.assign("payment/terms/instant", CONTRACT, "Payment");

		assertThat(tags.tagsOf(CONTRACT, "Payment")).extracting(EffectiveTag::getPath, EffectiveTag::getOrigin)
				.as("assigning twice changes nothing").containsExactly(tuple("payment/terms/instant", TagOrigin.ADMIN));
	}

	@Test
	void aTargetGetsWhatItAsksForOnlyWhereTheTagAllowsIt() {
		subjects.add(IMPLEMENTATION, "card-provider", "payment/method/card", "payment/terms/instant", "nowhere");

		assertThat(tags.tagsOf(IMPLEMENTATION, "card-provider")).extracting(EffectiveTag::getPath)
				.as("card is self-assignable, instant is not, nowhere does not exist").containsExactly("payment/method/card");
	}

	@Test
	void aTagCarriedForTwoReasonsIsReportedTwice() {
		subjects.add(IMPLEMENTATION, "card-provider", "payment/method/card");
		tags.assign("payment/method/card", IMPLEMENTATION, "card-provider");

		assertThat(tags.tagsOf(IMPLEMENTATION, "card-provider")).extracting(EffectiveTag::getOrigin)
				.containsExactly(TagOrigin.SOURCE, TagOrigin.ADMIN);
	}

	@Test
	void unassignLeavesWhatTheTargetCarriesForAnotherReason() {
		subjects.add(IMPLEMENTATION, "card-provider", "payment/method/card");
		tags.assign("payment/method/card", IMPLEMENTATION, "card-provider");

		tags.unassign("payment/method/card", IMPLEMENTATION, "card-provider");

		assertThat(tags.tagsOf(IMPLEMENTATION, "card-provider")).extracting(EffectiveTag::getOrigin)
				.containsExactly(TagOrigin.SOURCE);
	}

	// --------------------------------------------------------------- find

	@Test
	void aParentFindsWhatCarriesAChild() {
		subjects.add(IMPLEMENTATION, "card-provider", "payment/method/card");
		subjects.add(IMPLEMENTATION, "paypal-provider", "payment/method/paypal");
		subjects.add(IMPLEMENTATION, "unrelated");

		assertThat(tags.find(List.of("payment"), MatchMode.ANY, IMPLEMENTATION))
				.containsExactly("card-provider", "paypal-provider");
		assertThat(tags.find(List.of("payment/method/card"), MatchMode.ANY, IMPLEMENTATION))
				.containsExactly("card-provider");
	}

	@Test
	void anyAndAll() {
		subjects.add(CONTRACT, "Payment");
		subjects.add(CONTRACT, "InstallmentPlan");
		tags.assign("payment/terms/instant", CONTRACT, "Payment");
		tags.assign("payment/terms/installment", CONTRACT, "InstallmentPlan");
		tags.assign("payment/method/card", CONTRACT, "InstallmentPlan");

		assertThat(tags.find(List.of("payment/terms/instant", "payment/terms/installment"), MatchMode.ANY, CONTRACT))
				.containsExactly("InstallmentPlan", "Payment");
		assertThat(tags.find(List.of("payment/terms/installment", "payment/method/card"), MatchMode.ALL, CONTRACT))
				.containsExactly("InstallmentPlan");
		assertThat(tags.find(List.of("payment/terms/instant", "nowhere"), MatchMode.ALL, CONTRACT))
				.as("a path no tag has matches nothing").isEmpty();
	}

	@Test
	void onlyTargetsTheirSourceKnowsAreFound() {
		tags.assign("payment/terms/instant", CONTRACT, "Gone");

		assertThat(tags.find(List.of("payment"), MatchMode.ANY, CONTRACT)).isEmpty();
		assertThat(tags.tagsOf(CONTRACT, "Gone")).as("the assignment waits for it").hasSize(1);

		subjects.add(CONTRACT, "Gone");
		assertThat(tags.find(List.of("payment"), MatchMode.ANY, CONTRACT)).containsExactly("Gone");
	}

	@Test
	void aTagCreatedLaterAppliesToATargetThatAskedForItEarlier() {
		subjects.add(IMPLEMENTATION, "card-provider", "payment/method/debit");
		assertThat(tags.tagsOf(IMPLEMENTATION, "card-provider")).isEmpty();

		tags.putTag("payment/method", "debit", null, null, true);

		assertThat(tags.find(List.of("payment/method/debit"), MatchMode.ANY, IMPLEMENTATION)).containsExactly("card-provider");
	}

	// ------------------------------------------------------------ keeping

	@Test
	void everyChangeIsKeptBeforeItIsAcknowledged() {
		int before = store.saves;

		tags.putTag(null, "iot", null, null, false);

		assertThat(store.saves).isEqualTo(before + 1);
		assertThat(store.kept.getTags()).extracting(Tag::getId).contains("iot");
	}

	@Test
	void aChangeThatCannotBeKeptIsRolledBack() {
		store.failing = true;

		assertThatThrownBy(() -> tags.putTag(null, "iot", null, null, false)).isInstanceOf(TagStoreException.class);
		assertThatThrownBy(() -> tags.removeTag("payment")).isInstanceOf(TagStoreException.class);

		assertThat(tags.tags()).extracting(Tag::getId).containsExactly("payment");
		assertThat(tags.tags().get(0).getChildren()).hasSize(2);
	}

	@Test
	void aRestartReadsWhatWasKept(@TempDir Path dir) {
		XmiTagStore xmi = new XmiTagStore(dir.resolve("broker-tags.xmi"));
		TagServiceImpl first = new TagServiceImpl(xmi);
		first.addSubjects(subjects);
		first.putTag(null, "iot", "IoT", "things", true);
		first.putTag("iot", "sensors", null, null, true);
		first.assign("iot/sensors", CONTRACT, "Thermometer");
		first.moveTag("iot", null, "things");
		subjects.add(CONTRACT, "Thermometer");

		TagServiceImpl restarted = new TagServiceImpl(xmi);
		restarted.addSubjects(subjects);

		assertThat(Files.exists(dir.resolve("broker-tags.xmi"))).isTrue();
		assertThat(restarted.tagsOf(CONTRACT, "Thermometer")).extracting(EffectiveTag::getPath)
				.containsExactly("things/sensors");
		assertThat(restarted.find(List.of("iot/sensors"), MatchMode.ANY, CONTRACT))
				.as("former paths survive the restart").containsExactly("Thermometer");
	}

	// ------------------------------------------------------------- requests

	@Test
	void whatATargetMayNotGiveItselfIsFiledWhenItRegisters() {
		subjects.register(IMPLEMENTATION, "card-provider", "payment/method/card", "payment/terms/instant", "iot/sensors");

		assertThat(tags.requestedTags()).extracting(RequestedTag::getPath)
				.as("card is self-assignable and carried; instant is not self-assignable; iot does not exist")
				.containsExactly("payment/terms/instant", "iot/sensors");
		assertThat(tags.tagsOf(IMPLEMENTATION, "card-provider")).extracting(EffectiveTag::getPath)
				.containsExactly("payment/method/card");
		assertThat(store.kept.getRequests()).as("requests are kept").hasSize(2);
	}

	@Test
	void theSameRequestIsFiledOnce() {
		subjects.register(IMPLEMENTATION, "card-provider", "iot/sensors");
		subjects.register(IMPLEMENTATION, "card-provider", "iot/sensors");

		assertThat(tags.requestedTags()).hasSize(1);
	}

	@Test
	void targetsPresentWhenTheSourceArrivesAskToo() {
		FakeSubjects late = new FakeSubjects();
		late.add(CONTRACT, "Thermometer", "iot/sensors");

		tags.addSubjects(late);

		assertThat(tags.requestedTags()).extracting(r -> r.getTarget().getKey()).containsExactly("Thermometer");
	}

	@Test
	void acceptingCreatesTheTagWithItsParentsAndAssignsIt() {
		subjects.register(CONTRACT, "Thermometer", "iot/sensors");

		tags.acceptRequestedTag("iot/sensors", CONTRACT, "Thermometer");

		assertThat(tags.requestedTags()).isEmpty();
		assertThat(tags.tagsOf(CONTRACT, "Thermometer")).extracting(EffectiveTag::getPath, EffectiveTag::getOrigin)
				.containsExactly(tuple("iot/sensors", TagOrigin.ADMIN));
		assertThat(tags.tags()).extracting(Tag::getId).containsExactly("payment", "iot");
		assertThat(tags.tags().get(1).getChildren().get(0).isSelfAssignable())
				.as("created by accepting, not opened to everyone").isFalse();
	}

	@Test
	void aDiscardedRequestComesBackWithTheNextRegistration() {
		subjects.register(IMPLEMENTATION, "card-provider", "payment/terms/instant");

		tags.discardRequestedTag("payment/terms/instant", IMPLEMENTATION, "card-provider");
		assertThat(tags.requestedTags()).isEmpty();

		subjects.register(IMPLEMENTATION, "card-provider", "payment/terms/instant");
		assertThat(tags.requestedTags()).extracting(RequestedTag::getPath).containsExactly("payment/terms/instant");
	}

	@Test
	void anAcceptedRequestIsNotFiledAgain() {
		subjects.register(CONTRACT, "Thermometer", "iot/sensors");
		tags.acceptRequestedTag("iot/sensors", CONTRACT, "Thermometer");

		subjects.register(CONTRACT, "Thermometer", "iot/sensors");

		assertThat(tags.requestedTags()).as("the target carries it now").isEmpty();
	}

	@Test
	void aRequestWhoseTagBecameSelfAssignableIsNoLongerOpen() {
		subjects.register(IMPLEMENTATION, "card-provider", "payment/terms/instant");

		tags.putTag("payment/terms", "instant", "Instant", null, true);

		assertThat(tags.requestedTags()).isEmpty();
		assertThat(tags.tagsOf(IMPLEMENTATION, "card-provider")).extracting(EffectiveTag::getOrigin)
				.containsExactly(TagOrigin.SOURCE);
	}

	@Test
	void acceptingOrDiscardingWhatNobodyAskedForIsRefused() {
		assertThatThrownBy(() -> tags.acceptRequestedTag("iot", CONTRACT, "Nobody")).isInstanceOf(UnknownTagException.class);
		assertThatThrownBy(() -> tags.discardRequestedTag("iot", CONTRACT, "Nobody")).isInstanceOf(UnknownTagException.class);
	}

	// --------------------------------------------------------------- rules

	@Test
	void aRuleTagsWhatItsFilterMatches() {
		subjects.addWith(IMPLEMENTATION, "card-provider", Map.of("payment.scheme", "card"));
		subjects.addWith(IMPLEMENTATION, "paypal-provider", Map.of("payment.scheme", "paypal"));

		tags.putRule("payment/method/card", IMPLEMENTATION, "(payment.scheme=card)");

		assertThat(tags.find(List.of("payment/method/card"), MatchMode.ANY, IMPLEMENTATION)).containsExactly("card-provider");
		assertThat(tags.tagsOf(IMPLEMENTATION, "card-provider")).extracting(EffectiveTag::getPath, EffectiveTag::getOrigin)
				.containsExactly(tuple("payment/method/card", TagOrigin.RULE));
	}

	@Test
	void aRuleCoversWhatArrivesLater() {
		tags.putRule("payment/method", IMPLEMENTATION, "(&(payment.scheme=*)(payment.sandbox=false))");

		subjects.addWith(IMPLEMENTATION, "live", Map.of("payment.scheme", "card", "payment.sandbox", Boolean.FALSE));
		subjects.addWith(IMPLEMENTATION, "sandbox", Map.of("payment.scheme", "card", "payment.sandbox", Boolean.TRUE));

		assertThat(tags.find(List.of("payment"), MatchMode.ANY, IMPLEMENTATION)).containsExactly("live");
	}

	@Test
	void aRuleLooksAtItsKindOnly() {
		subjects.addWith(CONTRACT, "Payment", Map.of("payment.scheme", "card"));

		tags.putRule("payment/method/card", IMPLEMENTATION, "(payment.scheme=card)");

		assertThat(tags.find(List.of("payment"), MatchMode.ANY, CONTRACT)).isEmpty();
	}

	@Test
	void aRuleFollowsARenameAndGoesWithItsTag() {
		subjects.addWith(IMPLEMENTATION, "card-provider", Map.of("payment.scheme", "card"));
		tags.putRule("payment/method/card", IMPLEMENTATION, "(payment.scheme=card)");

		tags.moveTag("payment/method/card", null, "cards");
		assertThat(tags.tagsOf(IMPLEMENTATION, "card-provider")).extracting(EffectiveTag::getPath).containsExactly("cards");
		assertThat(tags.rules().getRules()).extracting(rule -> rule.getTag().getPath()).containsExactly("cards");

		tags.removeTag("cards");
		assertThat(tags.rules().getRules()).isEmpty();
	}

	@Test
	void anUnreadableFilterIsRefusedAndARuleIsKeptOnce() {
		assertThatThrownBy(() -> tags.putRule("payment", IMPLEMENTATION, "payment.scheme=card"))
				.isInstanceOf(InvalidTagException.class);

		tags.putRule("payment", IMPLEMENTATION, "(x=1)");
		tags.putRule("payment", IMPLEMENTATION, "(x=1)");
		assertThat(tags.rules().getRules()).hasSize(1);

		tags.removeRule("payment", IMPLEMENTATION, "(x=1)");
		assertThat(tags.rules().getRules()).isEmpty();
		assertThatThrownBy(() -> tags.removeRule("payment", IMPLEMENTATION, "(x=1)")).isInstanceOf(UnknownTagException.class);
	}

	@Test
	void aTagARuleGivesIsNotRequested() {
		tags.putRule("payment/terms/instant", IMPLEMENTATION, "(payment.scheme=card)");

		subjects.listener.accept(List.of(new Subject(IMPLEMENTATION, "card-provider",
				Map.of("payment.scheme", "card"), List.of("payment/terms/instant"))));

		assertThat(tags.requestedTags()).isEmpty();
	}

	// ------------------------------------------------------------- changes

	@Test
	void everyKeptChangeIsReportedInOrder() {
		List<TagChange> heard = new ArrayList<>();
		tags.onChange(heard::add);
		subjects.add(CONTRACT, "Payment");

		tags.putTag(null, "iot", null, null, false);
		tags.moveTag("iot", null, "things");
		tags.assign("things", CONTRACT, "Payment");
		tags.putRule("things", IMPLEMENTATION, "(x=1)");
		tags.removeRule("things", IMPLEMENTATION, "(x=1)");
		tags.unassign("things", CONTRACT, "Payment");
		subjects.register(CONTRACT, "Payment", "nowhere/yet");
		tags.discardRequestedTag("nowhere/yet", CONTRACT, "Payment");
		tags.removeTag("things");

		assertThat(heard).extracting(TagChange::getKind).containsExactly(TagChangeKind.TAG_PUT, TagChangeKind.TAG_MOVED,
				TagChangeKind.ASSIGNED, TagChangeKind.RULE_PUT, TagChangeKind.RULE_REMOVED, TagChangeKind.UNASSIGNED,
				TagChangeKind.REQUESTED, TagChangeKind.REQUEST_DISCARDED, TagChangeKind.TAG_REMOVED);
		assertThat(heard.get(1).getPath()).isEqualTo("things");
		assertThat(heard.get(1).getFormerPath()).isEqualTo("iot");
		assertThat(heard.get(2).getTarget().getKey()).isEqualTo("Payment");
		assertThat(heard.get(3).getFilter()).isEqualTo("(x=1)");
		assertThat(heard.get(3).getRuleKind()).isEqualTo(IMPLEMENTATION);
	}

	@Test
	void whatChangesNothingOrIsRolledBackIsNotReported() {
		List<TagChange> heard = new ArrayList<>();
		tags.onChange(heard::add);
		tags.assign("payment", CONTRACT, "Payment");
		heard.clear();

		tags.assign("payment", CONTRACT, "Payment");
		assertThatThrownBy(() -> tags.putTag(null, "a/b", null, null, false)).isInstanceOf(InvalidTagException.class);
		store.failing = true;
		assertThatThrownBy(() -> tags.putTag(null, "iot", null, null, false)).isInstanceOf(TagStoreException.class);

		assertThat(heard).isEmpty();
	}

	@Test
	void aClosedListenerHearsNoMore() throws Exception {
		List<TagChange> heard = new ArrayList<>();
		AutoCloseable listening = tags.onChange(heard::add);

		listening.close();
		tags.putTag(null, "iot", null, null, false);

		assertThat(heard).isEmpty();
	}

	// ------------------------------------------------------------- damaged

	@Test
	void aDamagedFileIsKeptUnderAnotherNameAndTheServiceStarts(@TempDir Path dir) throws IOException {
		Path file = dir.resolve("broker-tags.xmi");
		Files.writeString(file, "<tags:TagRegistry xmi:ver");

		TagServiceImpl restarted = new TagServiceImpl(new XmiTagStore(file));
		restarted.putTag(null, "iot", null, null, false);

		assertThat(new TagServiceImpl(new XmiTagStore(file)).tags()).extracting(Tag::getId).containsExactly("iot");
		try (Stream<Path> files = Files.list(dir)) {
			List<Path> aside = files.filter(f -> f.getFileName().toString().startsWith("broker-tags.xmi.unreadable-"))
					.toList();
			assertThat(aside).hasSize(1);
			assertThat(aside.get(0)).hasContent("<tags:TagRegistry xmi:ver");
		}
	}

	@Test
	void aFileThatCannotBeOpenedStopsTheStart(@TempDir Path dir) throws IOException {
		Path directoryInItsPlace = Files.createDirectory(dir.resolve("broker-tags.xmi"));

		assertThatThrownBy(() -> new TagServiceImpl(new XmiTagStore(directoryInItsPlace)))
				.isInstanceOf(TagStoreException.class);
	}
}
