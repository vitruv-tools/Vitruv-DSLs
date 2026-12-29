package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tools.vitruv.change.propagation.ChangePropagationMode.SINGLE_STEP;
import static tools.vitruv.change.propagation.ChangePropagationMode.TRANSITIVE_CYCLIC;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.CLASS_RENAMED;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.FAMILY_RENAMED;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.FEMALE;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.MALE;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.MEMBER_RENAMED;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.ON_CLASS;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.ON_FAMILY;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.ON_MEMBER;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.ON_PERSON;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.PERSON;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.PERSON_RENAMED;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.analysisOf;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.created;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.fallback;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.reaction;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.eclipse.emf.ecore.EClass;
import org.junit.jupiter.api.Test;
import tools.vitruv.change.propagation.ChangePropagationMode;
import tools.vitruv.dsls.reactions.analysis.Mention.Place;

/** Tests the queries of {@link ImpactAnalysis}. */
class ImpactAnalysisTest {
  private static final ImpactAnalysis NETWORK =
      analysisOf(ExampleNetwork.ALL.toArray(ReactionFootprint[]::new));

  private static Set<ReactionId> ids(ReactionFootprint... reactions) {
    return Stream.of(reactions).map(ReactionFootprint::id).collect(Collectors.toSet());
  }

  private static ChangeImpact impactOf(ImpactAnalysis analysis, ChangeSignature... changes) {
    return analysis.impactOf(Set.of(changes), TRANSITIVE_CYCLIC);
  }

  private static MetaclassId id(EClass eClass) {
    return MetaclassId.of(eClass);
  }

  @Test
  void transitiveModesFollowTheCycle() {
    for (ChangePropagationMode mode : EnumSet.complementOf(EnumSet.of(SINGLE_STEP))) {
      ChangeImpact impact = NETWORK.impactOf(Set.of(CLASS_RENAMED), mode);
      assertEquals(
          ids(ON_PERSON, ON_MEMBER, ON_FAMILY, ON_CLASS), impact.reactions().keySet());
      assertEquals(Set.of(CLASS_RENAMED, PERSON_RENAMED, MEMBER_RENAMED, FAMILY_RENAMED),
          impact.changes().keySet());
    }
  }

  @Test
  void singleStepStopsAfterTheFirstReactions() {
    ChangeImpact impact = NETWORK.impactOf(Set.of(PERSON_RENAMED), SINGLE_STEP);
    assertEquals(ids(ON_PERSON), impact.reactions().keySet());
    assertEquals(
        Set.of(PERSON_RENAMED, MEMBER_RENAMED, FAMILY_RENAMED), impact.changes().keySet());
  }

  @Test
  void chainsLeadFromTheStartToTheResult() {
    ChangeImpact impact = impactOf(NETWORK, CLASS_RENAMED);
    WitnessChain toMember = impact.reactions().get(ON_MEMBER.id());
    assertEquals(CLASS_RENAMED, toMember.start());
    assertEquals(
        List.of(new WitnessChain.Step(ON_CLASS.id(), PERSON_RENAMED),
            new WitnessChain.Step(ON_PERSON.id(), MEMBER_RENAMED),
            new WitnessChain.Step(ON_MEMBER.id(), null)),
        toMember.steps());
    assertTrue(toMember.isCertain());
    WitnessChain toFamily = impact.changes().get(FAMILY_RENAMED);
    assertEquals(
        List.of(new WitnessChain.Step(ON_CLASS.id(), PERSON_RENAMED),
            new WitnessChain.Step(ON_PERSON.id(), FAMILY_RENAMED)),
        toFamily.steps());
    // nothing has to happen for the start change, although a reaction can make it again
    assertEquals(List.of(), impact.changes().get(CLASS_RENAMED).steps());
  }

  @Test
  void shortestChainIsReported() {
    ReactionFootprint shortcut = reaction("personsToUml", "Shortcut")
        .on(PERSON_RENAMED).making(CLASS_RENAMED).build();
    ChangeImpact impact =
        impactOf(analysisOf(ON_PERSON, ON_MEMBER, ON_CLASS, shortcut), PERSON_RENAMED);
    assertEquals(List.of(new WitnessChain.Step(shortcut.id(), CLASS_RENAMED)),
        impact.changes().get(CLASS_RENAMED).steps());
  }

  @Test
  void severalChangesCanStart() {
    ChangeImpact impact =
        impactOf(analysisOf(ON_MEMBER, ON_FAMILY), MEMBER_RENAMED, FAMILY_RENAMED);
    assertEquals(ids(ON_MEMBER, ON_FAMILY), impact.reactions().keySet());
    assertEquals(MEMBER_RENAMED, impact.reactions().get(ON_MEMBER.id()).start());
    assertEquals(FAMILY_RENAMED, impact.reactions().get(ON_FAMILY.id()).start());
  }

  @Test
  void changeWithoutReactionOnlyHasItself() {
    ChangeImpact impact = impactOf(NETWORK, created(MALE));
    assertEquals(Map.of(), impact.reactions());
    assertEquals(Set.of(created(MALE)), impact.changes().keySet());
  }

  @Test
  void certainChainWinsOverShorterImpreciseOne() {
    Fallback fallback = fallback(CLASS_RENAMED);
    ReactionFootprint shortcut = reaction("personsToUml", "Shortcut")
        .on(PERSON_RENAMED).assuming(fallback).build();
    ChangeImpact withBoth =
        impactOf(analysisOf(shortcut, ON_PERSON, ON_MEMBER, ON_CLASS), PERSON_RENAMED);
    assertTrue(withBoth.changes().get(CLASS_RENAMED).isCertain());
    assertEquals(2, withBoth.changes().get(CLASS_RENAMED).steps().size());
    assertEquals(3, withBoth.reactions().get(ON_CLASS.id()).steps().size());

    ChangeImpact withShortcut = impactOf(analysisOf(shortcut, ON_CLASS), PERSON_RENAMED);
    List<Imprecision> reasons = List.of(new Imprecision.AssumedChange(shortcut.id(), fallback));
    assertEquals(reasons, withShortcut.changes().get(CLASS_RENAMED).imprecisions());
    assertEquals(reasons, withShortcut.reactions().get(ON_CLASS.id()).imprecisions());
    assertTrue(withShortcut.changes().get(PERSON_RENAMED).isCertain());
  }

  @Test
  void ignoredChecksOfAllTriggersInTheChainAreReasons() {
    ReactionFootprint first = reaction("a", "First")
        .on(CLASS_RENAMED).withPrecondition().making(PERSON_RENAMED).build();
    ReactionFootprint second = reaction("b", "Second")
        .on(PERSON_RENAMED).withPrecondition().making(MEMBER_RENAMED).build();
    ChangeImpact impact = impactOf(analysisOf(first, second), CLASS_RENAMED);
    assertEquals(
        List.of(new Imprecision.IgnoredCheck(first.id(), TriggerImprecision.PRECONDITION),
            new Imprecision.IgnoredCheck(second.id(), TriggerImprecision.PRECONDITION)),
        impact.changes().get(MEMBER_RENAMED).imprecisions());
  }

  @Test
  void untypedTriggerRunsForOtherMetamodelsOnlyInTheSameTransaction() {
    ReactionFootprint untyped = reaction("familiesToUml", "AnyCreated")
        .onAny(ChangeKind.CREATED, ExampleNetwork.FAMILIES).making(CLASS_RENAMED).build();
    ImpactAnalysis analysis = analysisOf(untyped);
    assertEquals(Set.of(), impactOf(analysis, created(MALE)).reactions().keySet());
    assertTrue(impactOf(analysis, created(ExampleNetwork.MEMBER))
        .reactions().get(untyped.id()).isCertain());
    WitnessChain chain =
        impactOf(analysis, created(MALE), FAMILY_RENAMED).reactions().get(untyped.id());
    assertEquals(created(MALE), chain.start());
    assertEquals(
        List.of(new Imprecision.OtherMetamodel(untyped.id())), chain.imprecisions());
  }

  @Test
  void featureLeadsToTheReactionsThatMentionItAndWhatTheyCause() {
    ReactionFootprint reading = reaction("umlToFamilies", "Reading")
        .on(created(ExampleNetwork.CLASS)).reading(ExampleNetwork.CLASS_NAME).build();
    SpecificationImpact impact = analysisOf(ON_PERSON, ON_MEMBER, ON_FAMILY, reading)
        .impactOf(FeatureId.of(ExampleNetwork.CLASS_NAME), TRANSITIVE_CYCLIC);
    assertEquals(
        Map.of(ON_MEMBER.id(), new Mention(Set.of(Place.WRITE), List.of()),
            reading.id(), new Mention(Set.of(Place.READ), List.of())),
        impact.reactions());

    SpecificationImpact ofLastName = NETWORK.impactOf(
        FeatureId.of(ExampleNetwork.LAST_NAME), TRANSITIVE_CYCLIC);
    assertEquals(
        Map.of(ON_PERSON.id(), new Mention(Set.of(Place.WRITE), List.of()),
            ON_FAMILY.id(), new Mention(Set.of(Place.TRIGGER), List.of())),
        ofLastName.reactions());
    ChangeImpact downstream = ofLastName.downstream();
    assertEquals(
        ids(ON_PERSON, ON_FAMILY, ON_MEMBER, ON_CLASS), downstream.reactions().keySet());
    WitnessChain toClass = downstream.changes().get(CLASS_RENAMED);
    assertEquals(null, toClass.start());
    assertEquals(
        List.of(new WitnessChain.Step(ON_PERSON.id(), MEMBER_RENAMED),
            new WitnessChain.Step(ON_MEMBER.id(), CLASS_RENAMED)),
        toClass.steps());
  }

  @Test
  void classIsMentionedByItsSubclassesAndSuperclasses() {
    ReactionFootprint onPerson = reaction("a", "OnPerson").on(created(PERSON)).build();
    ReactionFootprint onFemale = reaction("a", "OnFemale").on(created(FEMALE)).build();
    ReactionFootprint readingMale = reaction("a", "ReadingMale").reading(MALE).build();
    ReactionFootprint onAny = reaction("a", "OnAny")
        .onAny(ChangeKind.DELETED, ExampleNetwork.PERSONS).build();
    ReactionFootprint onOther = reaction("a", "OnOther")
        .onAny(ChangeKind.DELETED, ExampleNetwork.UML).build();
    ImpactAnalysis analysis = analysisOf(onPerson, onFemale, readingMale, onAny, onOther);
    assertEquals(ids(onPerson, readingMale, onAny),
        analysis.impactOf(id(MALE), TRANSITIVE_CYCLIC).reactions().keySet());
    assertEquals(ids(onPerson, onFemale, readingMale, onAny),
        analysis.impactOf(id(PERSON), TRANSITIVE_CYCLIC).reactions().keySet());
  }

  @Test
  void mentionOnlyByFallbackIsImprecise() {
    Fallback fallback = fallback(CLASS_RENAMED);
    ReactionFootprint unclear = reaction("a", "Unclear")
        .on(PERSON_RENAMED).making(MEMBER_RENAMED)
        .assuming(fallback(FAMILY_RENAMED), fallback).build();
    SpecificationImpact impact = analysisOf(unclear)
        .impactOf(FeatureId.of(ExampleNetwork.CLASS_NAME), SINGLE_STEP);
    Mention mention = impact.reactions().get(unclear.id());
    assertEquals(new Mention(Set.of(), List.of(fallback)), mention);
    assertFalse(mention.isCertain());
    assertEquals(List.of(new Imprecision.AssumedChange(unclear.id(), fallback)),
        impact.downstream().changes().get(MEMBER_RENAMED).imprecisions());
  }

  @Test
  void routinesAreFoundEvenIfNoReactionCallsThem() {
    RoutineId id = new RoutineId("a", "a", "rename");
    RoutineFootprint routine = new RoutineFootprint(id, 3,
        new ReadFootprint(Set.of(id(MALE)), Set.of()),
        new WriteFootprint(Set.of(CLASS_RENAMED), Set.of(), List.of()));
    ImpactAnalysis analysis = new ImpactAnalysis(
        ExampleNetwork.INDEX, new Footprints(List.of(), List.of(routine)));
    assertEquals(Map.of(id, new Mention(Set.of(Place.READ), List.of())),
        analysis.impactOf(id(PERSON), TRANSITIVE_CYCLIC).routines());
    assertEquals(Map.of(id, new Mention(Set.of(Place.WRITE), List.of())),
        analysis.impactOf(FeatureId.of(ExampleNetwork.CLASS_NAME), TRANSITIVE_CYCLIC)
            .routines());
    assertEquals(Map.of(),
        analysis.impactOf(id(ExampleNetwork.FAMILY), TRANSITIVE_CYCLIC).routines());
  }

  @Test
  void unknownElementsAreAnError() {
    MetaclassId unknownClass = new MetaclassId("http://unknown", "Class");
    FeatureId unknownFeature = new FeatureId(id(MALE), "unknown");
    assertThrows(IllegalArgumentException.class,
        () -> NETWORK.impactOf(unknownClass, TRANSITIVE_CYCLIC));
    assertThrows(IllegalArgumentException.class,
        () -> NETWORK.impactOf(unknownFeature, TRANSITIVE_CYCLIC));
  }

  private static Conflict onlyConflictIn(
      ChangePropagationMode mode, ReactionFootprint... reactions) {
    List<Conflict> conflicts = analysisOf(reactions).conflicts(mode);
    assertEquals(1, conflicts.size());
    return conflicts.get(0);
  }

  @Test
  void reactionsThatMakeTheSameChangeAreAConflict() {
    ReactionFootprint other = reaction("personsToUml", "AlsoRenamingMember")
        .on(PERSON_RENAMED).making(MEMBER_RENAMED).build();
    Conflict conflict = onlyConflictIn(SINGLE_STEP, ON_PERSON, ON_MEMBER, other);
    assertEquals(ON_PERSON.id(), conflict.firstReaction());
    assertEquals(other.id(), conflict.secondReaction());
    assertEquals(Set.of(MEMBER_RENAMED), conflict.changes());
    assertEquals(conflict.first().start(), conflict.second().start());
    assertEquals(MEMBER_RENAMED, conflict.first().steps().getLast().change());
    assertTrue(conflict.isCertain());
  }

  @Test
  void conflictCanAriseAfterSeveralSteps() {
    ReactionFootprint shortcut = reaction("personsToUml", "Shortcut")
        .on(PERSON_RENAMED).making(CLASS_RENAMED).build();
    assertEquals(List.of(),
        analysisOf(ON_PERSON, ON_MEMBER, shortcut).conflicts(SINGLE_STEP));
    Conflict conflict = onlyConflictIn(TRANSITIVE_CYCLIC, ON_PERSON, ON_MEMBER, shortcut);
    assertEquals(ON_MEMBER.id(), conflict.firstReaction());
    assertEquals(2, conflict.first().steps().size());
    assertEquals(shortcut.id(), conflict.secondReaction());
    assertEquals(1, conflict.second().steps().size());
  }

  @Test
  void reactionsForDifferentSubclassesAreNoConflict() {
    ReactionFootprint onMale =
        reaction("a", "OnMale").on(created(MALE)).making(MEMBER_RENAMED).build();
    ReactionFootprint onFemale =
        reaction("a", "OnFemale").on(created(FEMALE)).making(MEMBER_RENAMED).build();
    assertEquals(List.of(), analysisOf(onMale, onFemale).conflicts(TRANSITIVE_CYCLIC));

    ReactionFootprint onPerson =
        reaction("a", "OnPerson").on(created(PERSON)).making(MEMBER_RENAMED).build();
    List<Conflict> conflicts =
        analysisOf(onMale, onFemale, onPerson).conflicts(TRANSITIVE_CYCLIC);
    assertEquals(
        Set.of(ids(onMale, onPerson), ids(onFemale, onPerson)),
        conflicts.stream()
            .map(conflict -> Set.of(conflict.firstReaction(), conflict.secondReaction()))
            .collect(Collectors.toSet()));
  }

  @Test
  void commonChangeHasTheMoreSpecificClass() {
    ReactionFootprint general =
        reaction("a", "General").on(CLASS_RENAMED).making(created(PERSON)).build();
    ReactionFootprint specific =
        reaction("a", "Specific").on(CLASS_RENAMED).making(created(MALE)).build();
    Conflict conflict = onlyConflictIn(SINGLE_STEP, general, specific);
    assertEquals(Set.of(created(MALE)), conflict.changes());
    assertEquals(created(PERSON), conflict.first().steps().getLast().change());
    assertEquals(created(MALE), conflict.second().steps().getLast().change());

    ReactionFootprint unrelated =
        reaction("a", "Unrelated").on(CLASS_RENAMED).making(created(FEMALE)).build();
    assertEquals(List.of(), analysisOf(specific, unrelated).conflicts(SINGLE_STEP));
  }

  @Test
  void conflictThroughSeveralFallbacksShowsTheFirstOne() {
    // reports of the same Reactions would differ otherwise
    ReactionFootprint clear =
        reaction("b", "Clear").on(CLASS_RENAMED).making(PERSON_RENAMED).build();
    for (List<EClass> classes : List.of(List.of(PERSON, MALE, FEMALE),
        List.of(MALE, FEMALE, PERSON), List.of(FEMALE, PERSON, MALE),
        List.of(FEMALE, MALE, PERSON), List.of(MALE, PERSON, FEMALE))) {
      ReactionFootprint unclear = reaction("a", "Unclear").on(CLASS_RENAMED)
          .assuming(classes.stream().map(eClass -> fallback(renamed(eClass)))
              .toArray(Fallback[]::new))
          .build();
      Conflict conflict = onlyConflictIn(SINGLE_STEP, unclear, clear);
      assertEquals(renamed(classes.getFirst()), conflict.first().steps().getLast().change());
    }
  }

  private static ChangeSignature renamed(EClass person) {
    return ChangeSignature.ofFeature(
        ChangeKind.ATTRIBUTE_REPLACED, person, ExampleNetwork.PERSON_NAME);
  }

  @Test
  void conflictThroughFallbackIsImpreciseAndComesLast() {
    Fallback fallback = fallback(MEMBER_RENAMED, FAMILY_RENAMED);
    ReactionFootprint unclear =
        reaction("a", "Unclear").on(PERSON_RENAMED).assuming(fallback).build();
    ReactionFootprint clear =
        reaction("b", "Clear").on(PERSON_RENAMED).making(MEMBER_RENAMED).build();
    List<Conflict> conflicts = analysisOf(unclear, clear, ON_PERSON).conflicts(SINGLE_STEP);
    assertEquals(3, conflicts.size());
    assertEquals(clear.id(), conflicts.get(0).firstReaction());
    assertEquals(ON_PERSON.id(), conflicts.get(0).secondReaction());
    assertTrue(conflicts.get(0).isCertain());

    Conflict imprecise = conflicts.get(1);
    assertFalse(imprecise.isCertain());
    assertEquals(List.of(new Imprecision.AssumedChange(unclear.id(), fallback)),
        imprecise.first().imprecisions());
    assertTrue(imprecise.second().isCertain());
    assertEquals(Set.of(MEMBER_RENAMED), imprecise.changes());
    assertEquals(Set.of(MEMBER_RENAMED, FAMILY_RENAMED), conflicts.get(2).changes());
  }

  @Test
  void onlyOneChangeIsGivenIfBothReactionsAssumeAllOfThem() {
    ReactionFootprint one = reaction("a", "One").on(PERSON_RENAMED)
        .assuming(fallback(MEMBER_RENAMED, FAMILY_RENAMED)).build();
    ReactionFootprint other = reaction("a", "Other").on(PERSON_RENAMED)
        .assuming(fallback(FAMILY_RENAMED, MEMBER_RENAMED)).build();
    Conflict conflict = onlyConflictIn(SINGLE_STEP, one, other);
    assertEquals(1, conflict.changes().size());
    assertFalse(conflict.first().isCertain());
    assertFalse(conflict.second().isCertain());
  }
}
