package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tools.vitruv.change.propagation.ChangePropagationMode.TRANSITIVE_CYCLIC;

import allElementTypes.AllElementTypesPackage;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.eclipse.emf.ecore.EPackage;
import org.junit.jupiter.api.Test;
import pcm_mockup.Pcm_mockupPackage;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsSegment;
import uml_mockup.Uml_mockupPackage;

/** Tests {@link FootprintExtractor} and the analysis of the Reactions it extracts. */
class FootprintExtractorTest {
  private static final Pcm_mockupPackage PCM = Pcm_mockupPackage.eINSTANCE;
  private static final Uml_mockupPackage UML = Uml_mockupPackage.eINSTANCE;
  private static final AllElementTypesPackage ALL = AllElementTypesPackage.eINSTANCE;
  private static final MetamodelIndex INDEX = MetamodelIndex.of(List.of(PCM, UML, ALL));

  /** Returns a file whose first reaction or routine is in line 9. */
  private static String segment(
      String name, EPackage source, EPackage target, String imports, String elements) {
    return """
        import "%s" as source
        import "%s" as target

        reactions: %s
        in reaction to changes in source
        execute actions in target
        %s

        %s
        """.formatted(source.getNsURI(), target.getNsURI(), name, imports, elements);
  }

  private static Footprints footprintsOf(ReactionsSegment... segments) {
    return new FootprintExtractor(INDEX).footprintsOf(List.of(segments));
  }


  @Test
  void idsAndLinesTellWhereTheCodeIs() {
    Footprints footprints = footprintsOf(TestReactions.parse(
        segment("outer", PCM, UML, "import base", """
            reaction Own {
              after element source::Repository created
              call { empty() }
            }

            routine base::empty() {}
            """),
        segment("base", PCM, UML, "", """
            routine empty() {}

            reaction Imported {
              after element source::Repository deleted
              call { empty() }
            }
            """)));
    assertEquals(
        Map.of(new ReactionId("outer", "outer", "Own"), 9,
            new ReactionId("outer", "base", "Imported"), 11),
        footprints.reactions().stream()
            .collect(Collectors.toMap(ReactionFootprint::id, ReactionFootprint::line)));
    assertTrue(footprints.routines().stream()
        .anyMatch(routine -> routine.id().segment().equals("outer") && routine.line() == 14));
    assertTrue(footprints.routines().stream()
        .allMatch(routine -> routine.id().specification().equals("outer")));
  }

  @Test
  void untypedTriggersAreMarked() {
    Footprints footprints = footprintsOf(TestReactions.parse(
        segment("test", PCM, UML, "", """
            reaction AnyChange { after anychange call { empty() } }
            reaction AnyCreated { after element created call { empty() } }
            reaction Typed { after element source::Repository created call { empty() } }
            routine empty() {}
            """)));
    assertEquals(
        List.of(EnumSet.allOf(ChangeKind.class), EnumSet.of(ChangeKind.CREATED),
            EnumSet.noneOf(ChangeKind.class)),
        footprints.reactions().stream().map(ReactionFootprint::untypedKinds).toList());
  }

  @Test
  void segmentsNeedDifferentNames() {
    String file = segment("same", PCM, UML, "", "routine empty() {}");
    ReactionsSegment first = TestReactions.parse(file);
    ReactionsSegment second = TestReactions.parse(file);
    assertThrows(IllegalArgumentException.class, () -> footprintsOf(first, second));
  }

  @Test
  void cycleAcrossThreeMetamodelsIsFoundInRealReactions() {
    List<ReactionsSegment> segments = TestReactions.parseAll(
        segment("pcmToUml", PCM, UML, "", """
            reaction ComponentRenamed {
              after attribute replaced at source::Component[name]
              call renameClass(affectedEObject, newValue)
            }
            routine renameClass(source::Component component, String newName) {
              match {
                val umlClass = retrieve target::UClass corresponding to component
              }
              update { umlClass.name = newName }
            }
            """),
        segment("umlToAll", UML, ALL, "", """
            reaction ClassRenamed {
              after attribute replaced at source::UClass[name]
              call renameRoot(affectedEObject, newValue)
            }
            routine renameRoot(source::UClass umlClass, String newName) {
              match {
                val renamed = retrieve target::Root corresponding to umlClass
              }
              update { renamed.id = newName }
            }
            """),
        segment("allToPcm", ALL, PCM, "", """
            reaction RootRenamed {
              after attribute replaced at source::Root[id]
              with newValue !== null
              call renameComponent(affectedEObject, newValue)
            }
            routine renameComponent(source::Root changed, String newName) {
              match {
                val component = retrieve target::Component corresponding to changed
              }
              update { component.name = newName }
            }
            """));
    ImpactAnalysis analysis =
        new ImpactAnalysis(INDEX, footprintsOf(segments.toArray(ReactionsSegment[]::new)));
    ReactionId onComponent = new ReactionId("pcmToUml", "pcmToUml", "ComponentRenamed");
    ReactionId onClass = new ReactionId("umlToAll", "umlToAll", "ClassRenamed");
    ReactionId onRoot = new ReactionId("allToPcm", "allToPcm", "RootRenamed");

    ChangeImpact impact = analysis.impactOf(
        Set.of(ChangeSignature.ofFeature(ChangeKind.ATTRIBUTE_REPLACED, PCM.getComponent(),
            PCM.getPNamedElement_Name())),
        TRANSITIVE_CYCLIC);
    assertEquals(Set.of(onComponent, onClass, onRoot), impact.reactions().keySet());
    WitnessChain chain = impact.reactions().get(onRoot);
    assertEquals(List.of(onComponent, onClass, onRoot),
        chain.steps().stream().map(WitnessChain.Step::reaction).toList());
    assertEquals(
        List.of(new Imprecision.IgnoredCheck(onRoot, TriggerImprecision.PRECONDITION)),
        chain.imprecisions());
    assertTrue(impact.reactions().get(onClass).isCertain());

    List<Cycle> cycles = analysis.graph().cycles();
    assertEquals(1, cycles.size());
    assertEquals(Set.of(onComponent, onClass, onRoot), cycles.get(0).reactions());

    SpecificationImpact ofName =
        analysis.impactOf(FeatureId.of(UML.getUNamedElement_Name()), TRANSITIVE_CYCLIC);
    assertEquals(Set.of(onComponent, onClass), ofName.reactions().keySet());
    assertEquals(Set.of(new RoutineId("pcmToUml", "pcmToUml", "renameClass")),
        ofName.routines().keySet());
  }
}
