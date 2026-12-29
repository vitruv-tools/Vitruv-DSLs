package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofElement;

import allElementTypes.AllElementTypesPackage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.eclipse.emf.ecore.EClass;
import org.junit.jupiter.api.Test;

/** Tests which routines {@link WriteFootprintExtractor} includes in a footprint. */
class CalledRoutinesTest {
  private static final AllElementTypesPackage METAMODEL = AllElementTypesPackage.eINSTANCE;
  private static final ChangeSignature ROOT = created(METAMODEL.getRoot());
  private static final ChangeSignature NON_ROOT = created(METAMODEL.getNonRoot());
  private static final ChangeSignature HELPER =
      created(METAMODEL.getNonRootObjectContainerHelper());

  private static ChangeSignature created(EClass eClass) {
    return ofElement(ChangeKind.CREATED, eClass);
  }

  private static String segment(String name, String imports, String... elements) {
    return """
        import "%s" as mm

        reactions: %s
        in reaction to changes in mm
        execute actions in mm
        %s

        %s
        """.formatted(AllElementTypesPackage.eNS_URI, name, imports,
            String.join("\n", elements));
  }

  private static String reaction(String name, String call) {
    return "reaction " + name + " { after element mm::Root created call { " + call + " } }";
  }

  private static String routine(String name, String createdClass, String calls) {
    return "routine " + name + "() { create { val x = new mm::" + createdClass + " } update { "
        + calls + " } }";
  }

  /** Returns the creations by "segment.name", with a "+" in front of overriding routines. */
  private static Map<String, Set<ChangeSignature>> creationsIn(String... files) {
    WriteFootprints footprints = new WriteFootprintExtractor(MetamodelIndex.of(List.of(METAMODEL)))
        .footprintsOf(TestReactions.parse(files));
    Map<String, Set<ChangeSignature>> result = new HashMap<>();
    footprints.reactions().forEach((reaction, footprint) -> assertEquals(null, result.put(
        reaction.getReactionsSegment().getName() + "." + reaction.getName(),
        creationsOf(footprint))));
    footprints.routines().forEach((routine, footprint) -> assertEquals(null, result.put(
        (routine.getOverrideImportPath() == null ? "" : "+")
            + routine.getReactionsSegment().getName() + "." + routine.getName(),
        creationsOf(footprint))));
    return result;
  }

  private static Set<ChangeSignature> creationsOf(WriteFootprint footprint) {
    return footprint.signatures().stream()
        .filter(change -> change.kind() == ChangeKind.CREATED).collect(Collectors.toSet());
  }

  @Test
  void calledRoutinesAreIncludedTransitively() {
    assertEquals(
        Map.of("outer.Test", Set.of(ROOT, NON_ROOT),
            "outer.first", Set.of(ROOT, NON_ROOT),
            "outer.second", Set.of(NON_ROOT),
            "outer.unused", Set.of(HELPER)),
        creationsIn(segment("outer", "",
            reaction("Test", "first()"),
            routine("first", "Root", "second()"),
            routine("second", "NonRoot", ""),
            routine("unused", "NonRootObjectContainerHelper", ""))));
  }

  @Test
  void recursiveCallsTerminate() {
    assertEquals(
        Map.of("outer.first", Set.of(ROOT, NON_ROOT),
            "outer.second", Set.of(ROOT, NON_ROOT),
            "outer.self", Set.of(HELPER)),
        creationsIn(segment("outer", "",
            routine("first", "Root", "second()"),
            routine("second", "NonRoot", "first()"),
            routine("self", "NonRootObjectContainerHelper", "self()"))));
  }

  @Test
  void importedRoutinesAreFound() {
    assertEquals(
        Map.of("outer.Test", Set.of(ROOT, NON_ROOT),
            "middle.first", Set.of(ROOT, NON_ROOT),
            "base.second", Set.of(NON_ROOT)),
        creationsIn(
            segment("outer", "import routines middle", reaction("Test", "first()")),
            segment("middle", "import base", routine("first", "Root", "second()")),
            segment("base", "", routine("second", "NonRoot", ""))));
  }

  @Test
  void qualifiedNamesTellRoutinesApart() {
    assertEquals(
        Map.of("outer.Own", Set.of(ROOT),
            "outer.Imported", Set.of(NON_ROOT),
            "outer.same", Set.of(ROOT),
            "base.same", Set.of(NON_ROOT)),
        creationsIn(
            segment("outer", "import base using qualified names",
                reaction("Own", "same()"),
                reaction("Imported", "base.same()"),
                routine("same", "Root", "")),
            segment("base", "", routine("same", "NonRoot", ""))));
  }

  @Test
  void callCanRunOriginalAndOverridingRoutines() {
    String base = segment("base", "",
        reaction("Shared", "caller()"),
        routine("caller", "NonRootObjectContainerHelper", "hook()"),
        routine("hook", "Root", ""));
    assertEquals(
        Map.of("base.Shared", Set.of(HELPER, ROOT, NON_ROOT),
            "base.caller", Set.of(HELPER, ROOT, NON_ROOT),
            "base.hook", Set.of(ROOT),
            "+outer.hook", Set.of(NON_ROOT)),
        creationsIn(
            segment("outer", "import base", routine("base::hook", "NonRoot", "")), base));
    // without the segment that overrides the routine, only the original runs
    assertEquals(
        Map.of("base.Shared", Set.of(HELPER, ROOT),
            "base.caller", Set.of(HELPER, ROOT),
            "base.hook", Set.of(ROOT)),
        creationsIn(base));
  }

  @Test
  void routineCanBeOverriddenAcrossSeveralImports() {
    assertEquals(
        Map.of("base.Shared", Set.of(ROOT, NON_ROOT, HELPER),
            "base.hook", Set.of(ROOT),
            "+middle.hook", Set.of(NON_ROOT),
            "+outer.hook", Set.of(HELPER)),
        creationsIn(
            segment("outer", "import middle",
                routine("middle.base::hook", "NonRootObjectContainerHelper", "")),
            segment("middle", "import base", routine("base::hook", "NonRoot", "")),
            segment("base", "", reaction("Shared", "hook()"), routine("hook", "Root", ""))));
  }

  @Test
  void unresolvedImportIsRejected() {
    var segment =
        TestReactions.parseWithUnresolvedReferences(segment("outer", "import routines missing"));
    var extractor = new WriteFootprintExtractor(MetamodelIndex.of(List.of(METAMODEL)));
    assertThrows(IllegalArgumentException.class, () -> extractor.footprintsOf(segment));
  }
}
