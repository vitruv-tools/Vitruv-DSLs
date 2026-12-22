package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofElement;

import allElementTypes.AllElementTypesPackage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsSegment;

/**
 * Tests which reactions {@link TriggerFootprintExtractor} returns for segments with imports and
 * overridden reactions.
 */
class ActiveReactionsTest {
  private static final AllElementTypesPackage METAMODEL = AllElementTypesPackage.eINSTANCE;
  private static final ChangeSignature ROOT_CREATED =
      ofElement(ChangeKind.CREATED, METAMODEL.getRoot());
  private static final ChangeSignature ROOT_DELETED =
      ofElement(ChangeKind.DELETED, METAMODEL.getRoot());
  private static final ChangeSignature NON_ROOT_CREATED =
      ofElement(ChangeKind.CREATED, METAMODEL.getNonRoot());

  private static final String BASE = segment("base", "", """
      reaction Shared { after element model::Root created call {} }
      reaction Other { after element model::NonRoot created call {} }
      """);

  private static String segment(String name, String imports, String reactions) {
    return """
        import "%s" as model

        reactions: %s
        in reaction to changes in model
        execute actions in model

        %s

        %s
        """.formatted(AllElementTypesPackage.eNS_URI, name, imports, reactions);
  }

  private static List<TriggerFootprint> footprintsOf(ReactionsSegment segment) {
    return new TriggerFootprintExtractor(MetamodelIndex.of(List.of(METAMODEL)))
        .footprintsOf(segment);
  }

  /** Returns the signatures by the declaring segment and name of the active reactions. */
  private static Map<String, Set<ChangeSignature>> activeReactions(String... files) {
    Map<String, Set<ChangeSignature>> result = new HashMap<>();
    for (TriggerFootprint footprint : footprintsOf(TestReactions.parse(files))) {
      String name = footprint.reaction().getReactionsSegment().getName() + "."
          + footprint.reaction().getName();
      assertEquals(null, result.put(name, footprint.signatures()));
    }
    return result;
  }

  @Test
  void segmentWithoutReactionsHasNoFootprints() {
    assertEquals(Map.of(), activeReactions(segment("outer", "", "")));
  }

  @Test
  void importedReactionsAreActive() {
    assertEquals(
        Map.of("outer.Own", Set.of(ROOT_DELETED),
            "base.Shared", Set.of(ROOT_CREATED),
            "base.Other", Set.of(NON_ROOT_CREATED)),
        activeReactions(
            segment("outer", "import base",
                "reaction Own { after element model::Root deleted call {} }"),
            BASE));
  }

  @Test
  void overridingReactionReplacesTheImportedOne() {
    assertEquals(
        Map.of("outer.Shared", Set.of(ROOT_DELETED), "base.Other", Set.of(NON_ROOT_CREATED)),
        activeReactions(
            segment("outer", "import base",
                "reaction base::Shared { after element model::Root deleted call {} }"),
            BASE));
  }

  @Test
  void reactionWithTheSameNameOverridesNothing() {
    assertEquals(
        Map.of("outer.Shared", Set.of(ROOT_DELETED),
            "base.Shared", Set.of(ROOT_CREATED),
            "base.Other", Set.of(NON_ROOT_CREATED)),
        activeReactions(
            segment("outer", "import base",
                "reaction Shared { after element model::Root deleted call {} }"),
            BASE));
  }

  @Test
  void outermostOverrideOfTransitiveImportIsActive() {
    String middle = segment("middle", "import base", """
        reaction base::Shared { after element model::Root deleted call {} }
        reaction base::Other { after element model::Root deleted call {} }
        """);
    String outer = segment("outer", "import middle",
        "reaction base::Shared { after element model::NonRoot created call {} }");

    assertEquals(
        Map.of("outer.Shared", Set.of(NON_ROOT_CREATED), "middle.Other", Set.of(ROOT_DELETED)),
        activeReactions(outer, middle, BASE));
  }

  @Test
  void importedSegmentItselfKeepsTheOverriddenReaction() {
    String outer = segment("outer", "import base",
        "reaction base::Shared { after element model::Root deleted call {} }");

    assertEquals(
        Map.of("base.Shared", Set.of(ROOT_CREATED), "base.Other", Set.of(NON_ROOT_CREATED)),
        activeReactions(BASE, outer));
  }

  @Test
  void routinesImportContributesNoReactions() {
    assertEquals(Map.of(), activeReactions(segment("outer", "import routines base", ""), BASE));
  }

  @Test
  void unresolvedImportIsReported() {
    ReactionsSegment direct =
        TestReactions.parseWithUnresolvedReferences(segment("outer", "import missing", ""));
    ReactionsSegment transitive = TestReactions.parseWithUnresolvedReferences(
        segment("outer", "import middle", ""), segment("middle", "import missing", ""));

    IllegalArgumentException exception =
        assertThrows(IllegalArgumentException.class, () -> footprintsOf(direct));
    assertTrue(exception.getMessage().contains("outer"), exception.getMessage());
    exception = assertThrows(IllegalArgumentException.class, () -> footprintsOf(transitive));
    assertTrue(exception.getMessage().contains("middle"), exception.getMessage());
  }
}
