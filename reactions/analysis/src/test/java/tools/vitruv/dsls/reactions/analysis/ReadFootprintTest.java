package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import allElementTypes.AllElementTypesPackage;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.junit.jupiter.api.Test;

/** Tests which classes and features {@link FootprintExtractor} finds in the code. */
class ReadFootprintTest {
  private static final AllElementTypesPackage METAMODEL = AllElementTypesPackage.eINSTANCE;
  private static final MetamodelIndex INDEX = MetamodelIndex.of(List.of(METAMODEL));

  private static final String HEADER = """
      import allElementTypes.AllElementTypesPackage
      import allElementTypes.ValueBased
      import org.eclipse.emf.ecore.EObject

      import "%s" as mm

      reactions: test
      in reaction to changes in mm
      execute actions in mm

      """.formatted(AllElementTypesPackage.eNS_URI);

  private static ReadFootprint readsOf(String routine) {
    return new FootprintExtractor(INDEX)
        .footprintsOf(List.of(TestReactions.parse(HEADER + routine)))
        .routines().get(0).reads();
  }

  /** Returns what a routine with a Root r and a NonRoot x reads that runs the statement. */
  private static ReadFootprint readsOfStatement(String statement) {
    return readsOf(
        "routine test(mm::Root r, mm::NonRoot x, plain EObject as any) { update { %s } }"
            .formatted(statement));
  }

  private static Set<FeatureId> ids(EStructuralFeature... features) {
    return ids(List.of(features));
  }

  private static Set<FeatureId> ids(List<? extends EStructuralFeature> features) {
    return features.stream().map(FeatureId::of).collect(Collectors.toSet());
  }

  private static Set<FeatureId> referencesOf(EClass eClass, boolean containment) {
    return ids(eClass.getEAllReferences().stream()
        .filter(reference -> reference.isContainment() == containment).toList());
  }

  @Test
  void parametersAndMatchBlocksNameClasses() {
    ReadFootprint reads = readsOf("""
        routine test(mm::Root r, String name, plain ValueBased as value) {
          match {
            val x = retrieve mm::NonRootObjectContainerHelper corresponding to r
          }
        }
        """);
    assertEquals(
        Set.of(MetaclassId.of(METAMODEL.getRoot()), MetaclassId.of(METAMODEL.getValueBased()),
            MetaclassId.of(METAMODEL.getNonRootObjectContainerHelper())),
        reads.classes());
    assertEquals(Set.of(), reads.features());
  }

  @Test
  void typesInCodeNameClasses() {
    Set<MetaclassId> withoutType = readsOfStatement("").classes();
    MetaclassId valueBased = MetaclassId.of(METAMODEL.getValueBased());
    assertFalse(withoutType.contains(valueBased));
    assertTrue(readsOfStatement("if (any instanceof ValueBased) {}").classes()
        .contains(valueBased));
    assertTrue(readsOfStatement("r.eContents.filter(ValueBased)").classes()
        .contains(valueBased));
    assertTrue(readsOfStatement("println(AllElementTypesPackage.Literals.VALUE_BASED)").classes()
        .contains(valueBased));
  }

  @Test
  void gettersReadTheirFeature() {
    assertEquals(
        ids(METAMODEL.getRoot_SingleValuedEAttribute(), METAMODEL.getIdentified_Id()),
        readsOfStatement("println(r.singleValuedEAttribute + x.id)").features());
  }

  @Test
  void settersDoNotReadTheirFeature() {
    assertEquals(Set.of(), readsOfStatement("r.singleValuedEAttribute = 1").features());
  }

  @Test
  void constantsNameTheirFeature() {
    assertEquals(ids(METAMODEL.getRoot_SingleValuedEAttribute()),
        readsOfStatement(
            "r.eGet(AllElementTypesPackage.Literals.ROOT__SINGLE_VALUED_EATTRIBUTE)")
            .features());
  }

  @Test
  void containerIsReadThroughEveryContainment() {
    Set<FeatureId> expected = new LinkedHashSet<>();
    for (EClass eClass : List.of(METAMODEL.getRoot(),
        METAMODEL.getNonRootObjectContainerHelper(), METAMODEL.getValueBased())) {
      for (EReference reference : eClass.getEReferences()) {
        if (reference.isContainment()
            && INDEX.canHaveCommonInstance(MetaclassId.of(reference.getEReferenceType()),
                MetaclassId.of(METAMODEL.getNonRoot()))) {
          expected.add(FeatureId.of(reference));
        }
      }
    }
    assertEquals(expected, readsOfStatement("println(x.eContainer)").features());
  }

  @Test
  void contentsAndCrossReferencesAreRead() {
    assertEquals(referencesOf(METAMODEL.getRoot(), true),
        readsOfStatement("println(r.eContents)").features());
    assertEquals(referencesOf(METAMODEL.getRoot(), false),
        readsOfStatement("println(r.eCrossReferences)").features());
    Set<FeatureId> allContents = readsOfStatement("println(r.eAllContents)").features();
    assertTrue(allContents.containsAll(referencesOf(METAMODEL.getRoot(), true)));
    assertTrue(allContents.containsAll(
        ids(METAMODEL.getNonRootObjectContainerHelper_NonRootObjectsContainment())));
  }

  @Test
  void calledRoutinesAreIncluded() {
    Footprints footprints = new FootprintExtractor(INDEX).footprintsOf(List.of(
        TestReactions.parse(HEADER + """
            reaction Test {
              after element mm::Root created
              call { first(affectedEObject) }
            }
            routine first(mm::Root r) { update { second(r) } }
            routine second(mm::Root r) { update { println(r.singleValuedEAttribute) } }
            """)));
    Set<FeatureId> expected = ids(METAMODEL.getRoot_SingleValuedEAttribute());
    assertEquals(expected, footprints.reactions().get(0).reads().features());
    assertEquals(List.of(expected, expected),
        footprints.routines().stream().map(routine -> routine.reads().features()).toList());
  }
}
