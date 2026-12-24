package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.CLASS_RENAMED;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.FAMILY_RENAMED;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.INDEX;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.MEMBER_RENAMED;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.ON_CLASS;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.ON_FAMILY;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.ON_MEMBER;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.ON_PERSON;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.PERSON_RENAMED;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.created;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.fallback;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.reaction;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import tools.vitruv.dsls.reactions.analysis.ReactionGraph.Edge;

/** Tests the edges and cycles of {@link ReactionGraph}. */
class ReactionGraphTest {

  private static ReactionGraph graphOf(ReactionFootprint... reactions) {
    return new ReactionGraph(INDEX, List.of(reactions));
  }

  private static Edge edge(
      ReactionFootprint from, ReactionFootprint to, ChangeSignature... changes) {
    return new Edge(from.id(), to.id(), Set.of(changes));
  }

  private static Set<ReactionId> ids(ReactionFootprint... reactions) {
    return List.of(reactions).stream().map(ReactionFootprint::id).collect(Collectors.toSet());
  }

  @Test
  void edgesCarryTheChangesThatTriggerTheNextReaction() {
    ReactionGraph graph = new ReactionGraph(INDEX, ExampleNetwork.ALL);
    assertEquals(
        Set.of(edge(ON_PERSON, ON_MEMBER, MEMBER_RENAMED),
            edge(ON_PERSON, ON_FAMILY, FAMILY_RENAMED),
            edge(ON_MEMBER, ON_CLASS, CLASS_RENAMED),
            edge(ON_FAMILY, ON_PERSON, PERSON_RENAMED),
            edge(ON_CLASS, ON_PERSON, PERSON_RENAMED)),
        Set.copyOf(graph.edges()));
    assertEquals(
        Set.of(edge(ON_MEMBER, ON_CLASS, CLASS_RENAMED)),
        Set.copyOf(graph.edgesFrom(ON_MEMBER.id())));
  }

  @Test
  void changesMatchTriggersOfSubclassesAndSuperclasses() {
    ReactionFootprint creating = reaction("a", "Creating")
        .making(created(ExampleNetwork.PERSON), created(ExampleNetwork.MALE)).build();
    ReactionFootprint onMale = reaction("b", "OnMale").on(created(ExampleNetwork.MALE)).build();
    ReactionFootprint onFemale =
        reaction("b", "OnFemale").on(created(ExampleNetwork.FEMALE)).build();
    assertEquals(
        Set.of(edge(creating, onMale, created(ExampleNetwork.PERSON),
                created(ExampleNetwork.MALE)),
            edge(creating, onFemale, created(ExampleNetwork.PERSON))),
        Set.copyOf(graphOf(creating, onMale, onFemale).edges()));
  }

  @Test
  void changesOfFallbacksComeLast() {
    ReactionFootprint from = reaction("a", "From")
        .assuming(fallback(created(ExampleNetwork.PERSON), created(ExampleNetwork.MALE)))
        .making(created(ExampleNetwork.MALE)).build();
    ReactionFootprint to = reaction("b", "To").on(created(ExampleNetwork.PERSON)).build();
    Edge edge = graphOf(from, to).edges().get(0);
    assertEquals(List.of(created(ExampleNetwork.MALE), created(ExampleNetwork.PERSON)),
        List.copyOf(edge.changes()));
  }

  @Test
  void untypedTriggerAlsoRunsForOtherMetamodelsInTheSameTransaction() {
    ReactionFootprint untyped = reaction("familiesToUml", "AnyCreated")
        .onAny(ChangeKind.CREATED, ExampleNetwork.FAMILIES).build();
    ReactionFootprint creatingPerson = reaction("umlToAll", "CreatingPerson")
        .making(created(ExampleNetwork.PERSON)).build();
    ReactionFootprint renamingFamily = reaction("umlToAll", "RenamingFamily")
        .making(FAMILY_RENAMED).build();
    // both reactions can run in one transaction, so their changes are recorded together
    assertEquals(
        List.of(edge(creatingPerson, untyped, created(ExampleNetwork.PERSON))),
        graphOf(untyped, creatingPerson, renamingFamily).edges());
    // without a change in its source metamodel, the specification doesn't run
    assertEquals(List.of(), graphOf(untyped, creatingPerson).edges());
  }

  @Test
  void reactionsNeedDifferentIds() {
    assertThrows(IllegalArgumentException.class, () -> graphOf(ON_PERSON, ON_PERSON));
  }

  @Test
  void edgesOfUnknownReactionAreAnError() {
    ReactionGraph graph = graphOf(ON_PERSON);
    ReactionId unknown = ON_CLASS.id();
    assertThrows(IllegalArgumentException.class, () -> graph.edgesFrom(unknown));
  }

  @Test
  void reactionsInACycleAreReportedWithAShortestPath() {
    List<Cycle> cycles = new ReactionGraph(INDEX, ExampleNetwork.ALL).cycles();
    assertEquals(1, cycles.size());
    Cycle cycle = cycles.get(0);
    assertEquals(ids(ON_PERSON, ON_MEMBER, ON_FAMILY, ON_CLASS), cycle.reactions());
    assertTrue(cycle.isCertain());
    assertEquals(cycle.example().start(), cycle.example().steps().getLast().change());
    // the other cycle, over the member and the class, has three reactions
    assertEquals(ids(ON_PERSON, ON_FAMILY), reactionsIn(cycle.example()));
    assertEquals(2, cycle.example().steps().size());
  }

  @Test
  void cycleAcrossThreeMetamodelsIsFound() {
    List<Cycle> cycles = graphOf(ON_PERSON, ON_MEMBER, ON_CLASS).cycles();
    assertEquals(1, cycles.size());
    assertEquals(
        "%s -> personsToFamilies.NameChanged -> %s -> familiesToUml.MemberRenamed -> %s"
            .formatted(PERSON_RENAMED, MEMBER_RENAMED, CLASS_RENAMED)
            + " -> umlToPersons.ClassRenamed -> " + PERSON_RENAMED,
        cycles.get(0).example().toString());
  }

  @Test
  void reactionThatTriggersItselfIsACycle() {
    ReactionFootprint loop =
        reaction("a", "Loop").on(CLASS_RENAMED).making(CLASS_RENAMED).build();
    List<Cycle> cycles = graphOf(loop, ON_MEMBER).cycles();
    assertEquals(1, cycles.size());
    assertEquals(ids(loop), cycles.get(0).reactions());
    assertEquals(1, cycles.get(0).example().steps().size());
  }

  @Test
  void reactionsWithoutCycleAreNotReported() {
    assertEquals(List.of(), graphOf(ON_PERSON, ON_MEMBER).cycles());
  }

  @Test
  void certainCycleIsAlsoReportedIfFallbacksConnectMoreReactions() {
    ReactionFootprint unclear = reaction("umlToFamilies", "Unclear")
        .on(CLASS_RENAMED).assuming(fallback(FAMILY_RENAMED)).build();
    List<Cycle> cycles = graphOf(ON_PERSON, ON_MEMBER, ON_FAMILY, unclear).cycles();
    assertEquals(2, cycles.size());
    assertTrue(cycles.get(0).isCertain());
    assertEquals(ids(ON_PERSON, ON_FAMILY), cycles.get(0).reactions());
    assertEquals(ids(ON_PERSON, ON_MEMBER, ON_FAMILY, unclear), cycles.get(1).reactions());
  }

  @Test
  void cycleThroughPreconditionIsImprecise() {
    ReactionFootprint checked = reaction("familiesToPersons", "Checked")
        .on(FAMILY_RENAMED).withPrecondition().making(PERSON_RENAMED).build();
    Cycle cycle = graphOf(ON_PERSON, checked).cycles().get(0);
    assertFalse(cycle.isCertain());
    assertEquals(
        List.of(new Imprecision.IgnoredCheck(checked.id(), TriggerImprecision.PRECONDITION)),
        cycle.example().imprecisions());
  }

  private static Set<ReactionId> reactionsIn(WitnessChain chain) {
    return chain.steps().stream().map(WitnessChain.Step::reaction).collect(Collectors.toSet());
  }
}
