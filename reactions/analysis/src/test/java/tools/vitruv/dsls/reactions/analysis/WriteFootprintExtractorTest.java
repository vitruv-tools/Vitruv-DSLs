package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofElement;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofFeature;

import allElementTypes.AllElementTypesPackage;
import allElementTypes2.AllElementTypes2Package;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.EcorePackage;
import org.junit.jupiter.api.Test;
import tools.vitruv.dsls.reactions.analysis.CorrespondenceChange.Kind;

/** Tests {@link WriteFootprintExtractor} for every rule that derives changes from code. */
class WriteFootprintExtractorTest {
  private static final AllElementTypesPackage FIRST = AllElementTypesPackage.eINSTANCE;
  private static final AllElementTypes2Package SECOND = AllElementTypes2Package.eINSTANCE;
  private static final MetamodelIndex INDEX = MetamodelIndex.of(List.of(FIRST, SECOND));

  private static final String HEADER = """
      import allElementTypes.AllElementTypesFactory
      import allElementTypes.AllElementTypesPackage
      import allElementTypes.NonRoot
      import java.util.ArrayList
      import java.util.List
      import org.eclipse.emf.ecore.EObject
      import org.eclipse.emf.ecore.EStructuralFeature
      import static tools.vitruv.dsls.^reactions.analysis.TestUtilities.*

      import "%s" as first
      import "%s" as second

      reactions: testSegment
      in reaction to changes in %s
      execute actions in first

      """;

  /** The factory can give a new NonRoot a generated ID. */
  private static final Set<ChangeSignature> NON_ROOT_CREATED = Set.of(
      ofElement(ChangeKind.CREATED, FIRST.getNonRoot()),
      ofFeature(ChangeKind.ATTRIBUTE_REPLACED, FIRST.getNonRoot(), FIRST.getIdentified_Id()));

  /** What a NonRoot leaves if it is moved or removed: its container or its resource. */
  private static final Set<ChangeSignature> NON_ROOT_LEAVES = Set.of(
      ofFeature(ChangeKind.REPLACED_AT, FIRST.getRoot_SingleValuedContainmentEReference()),
      ofFeature(
          ChangeKind.REPLACED_AT, FIRST.getRoot_SingleValuedUnsettableContainmentEReference()),
      ofFeature(ChangeKind.REMOVED_FROM, FIRST.getRoot_MultiValuedContainmentEReference()),
      ofFeature(
          ChangeKind.REMOVED_FROM, FIRST.getRoot_MultiValuedUnsettableContainmentEReference()),
      ofFeature(
          ChangeKind.REMOVED_FROM, FIRST.getRoot_MultiValuedUnorderedContainmentEReference()),
      ofFeature(ChangeKind.REMOVED_FROM,
          FIRST.getNonRootObjectContainerHelper_NonRootObjectsContainment()),
      ofFeature(ChangeKind.REMOVED_FROM, FIRST.getValueBased_Children()),
      ofElement(ChangeKind.REMOVED_AS_ROOT, FIRST.getNonRoot()));

  private static final Set<ChangeSignature> NON_ROOT_DELETED =
      Set.of(ofElement(ChangeKind.DELETED, FIRST.getNonRoot()));

  private static String header(String source) {
    return HEADER.formatted(
        AllElementTypesPackage.eNS_URI, AllElementTypes2Package.eNS_URI, source);
  }

  private static WriteFootprints footprintsOf(String code) {
    return new WriteFootprintExtractor(INDEX)
        .footprintsOf(TestReactions.parse(header("first") + code));
  }

  /** Returns the footprint of the first routine. */
  private static WriteFootprint footprintOfRoutine(String code) {
    return footprintsOf(code).routines().values().iterator().next();
  }

  /** Returns the footprint of a routine with a Root r and a NonRoot x that runs the statements. */
  private static WriteFootprint footprintOf(String... statements) {
    return footprintOfRoutine("""
        routine test(first::Root r, first::NonRoot x) {
          update {
            %s
          }
        }
        """.formatted(String.join("\n", statements)));
  }

  /** Asserts that the footprint has exactly the given signatures, without a fallback. */
  private static void assertExact(Set<ChangeSignature> expected, WriteFootprint footprint) {
    assertEquals(List.of(), footprint.fallbacks());
    assertEquals(expected, footprint.signatures());
    assertEquals(expected, footprint.derivedSignatures());
  }

  private static Fallback onlyFallbackOf(WriteFootprint footprint) {
    assertEquals(1, footprint.fallbacks().size());
    assertEquals(Set.of(), footprint.derivedSignatures());
    assertEquals(footprint.fallbacks().get(0).signatures(), footprint.signatures());
    return footprint.fallbacks().get(0);
  }

  @SafeVarargs
  private static Set<ChangeSignature> union(Collection<ChangeSignature>... sets) {
    Set<ChangeSignature> result = new LinkedHashSet<>();
    for (Collection<ChangeSignature> set : sets) {
      result.addAll(set);
    }
    return result;
  }

  private static Set<ChangeSignature> everyKindOf(EStructuralFeature feature) {
    return everyKindOf(feature, feature.getEContainingClass());
  }

  private static Set<ChangeSignature> everyKindOf(EStructuralFeature feature, EClass owner) {
    Set<ChangeSignature> result = new LinkedHashSet<>();
    for (ChangeKind kind : INDEX.changeKindsOf(FeatureId.of(feature))) {
      result.add(ofFeature(kind, owner, feature));
    }
    return result;
  }

  private static Set<ChangeSignature> everyChangeOf(EClass... classes) {
    Set<ChangeSignature> result = new LinkedHashSet<>();
    for (EClass eClass : classes) {
      result.addAll(INDEX.signaturesOf(MetaclassId.of(eClass)));
    }
    return result;
  }

  @Test
  void createBlockCreatesElements() {
    assertExact(
        union(NON_ROOT_CREATED, Set.of(ofElement(ChangeKind.CREATED, SECOND.getRoot2()),
            ofFeature(ChangeKind.ATTRIBUTE_REPLACED, SECOND.getRoot2(),
                SECOND.getIdentified2_Id2()))),
        footprintOfRoutine("""
            routine test() {
              create {
                val x = new first::NonRoot
                val y = new second::Root2
              }
            }
            """));
  }

  @Test
  void factoryCreatesElement() {
    assertExact(NON_ROOT_CREATED,
        footprintOf("AllElementTypesFactory.eINSTANCE.createNonRoot"));
  }

  @Test
  void readingHasNoEffect() {
    assertExact(Set.of(), footprintOf(
        "val ids = r.multiValuedContainmentEReference.filter[value == \"a\"].map[id].toList",
        "ids.size + r.eContents.size + r.eResource.contents.size",
        "r.singleValuedContainmentEReference?.value",
        "x.eGet(AllElementTypesPackage.Literals.NON_ROOT__VALUE)"));
  }

  @Test
  void setterReplacesValue() {
    assertExact(
        Set.of(
            ofFeature(ChangeKind.ATTRIBUTE_REPLACED, FIRST.getRoot_SingleValuedEAttribute()),
            ofFeature(ChangeKind.ATTRIBUTE_REPLACED,
                FIRST.getRoot_SingleValuedUnsettableEAttribute()),
            ofFeature(
                ChangeKind.REPLACED_AT, FIRST.getRoot_SingleValuedNonContainmentEReference())),
        footprintOf(
            "r.singleValuedEAttribute = 3",
            "r.unsetSingleValuedUnsettableEAttribute",
            "r.setSingleValuedNonContainmentEReference(x)"));
  }

  @Test
  void inheritedFeatureIsChangedOnTheClassInTheCode() {
    assertExact(everyKindOf(FIRST.getIdentified_Id(), FIRST.getNonRoot()),
        footprintOf("x.id = \"a\""));
  }

  @Test
  void changingListOfAttributeCanInsertAndRemove() {
    for (String change : List.of(" += 1", ".add(1)", ".add(0, 1)", ".addAll(#[1, 2])",
        " -= 1", ".remove(0)", ".removeIf[it > 1]", ".set(0, 1)", ".move(0, 1)", ".clear",
        ".sortInplace", ".iterator.remove")) {
      assertExact(everyKindOf(FIRST.getRoot_MultiValuedEAttribute()),
          footprintOf("r.multiValuedEAttribute" + change));
    }
  }

  @Test
  void changingListOfReferenceCanInsertAndRemove() {
    for (String change : List.of(" += x", ".add(x)", " -= x", ".set(0, x)", ".clear")) {
      assertExact(everyKindOf(FIRST.getRoot_MultiValuedNonContainmentEReference()),
          footprintOf("r.multiValuedNonContainmentEReference" + change));
    }
  }

  @Test
  void reflectiveSetWithConstantFeatureWritesTheFeature() {
    assertExact(
        union(everyKindOf(FIRST.getRoot_SingleValuedEAttribute()),
            everyKindOf(FIRST.getRoot_MultiValuedEAttribute()),
            everyKindOf(FIRST.getNonRoot_Value())),
        footprintOf(
            "r.eSet(AllElementTypesPackage.Literals.ROOT__SINGLE_VALUED_EATTRIBUTE, 1)",
            "r.eUnset(AllElementTypesPackage.eINSTANCE.root_MultiValuedEAttribute)",
            "val feature = AllElementTypesPackage.Literals.NON_ROOT__VALUE",
            "x.eSet(feature, \"a\")"));
  }

  @Test
  void writingReferenceChangesItsOpposite() {
    // the other test metamodels have no opposites
    EcorePackage ecore = EcorePackage.eINSTANCE;
    MetamodelIndex index = MetamodelIndex.of(List.of(ecore));
    var segment = TestReactions.parse("""
        import "%s" as ecore

        reactions: testSegment
        in reaction to changes in ecore
        execute actions in ecore

        routine test(ecore::EPackage outer, ecore::EPackage inner) {
          update { outer.ESubpackages += inner }
        }
        """.formatted(EcorePackage.eNS_URI));
    WriteFootprint footprint = new WriteFootprintExtractor(index).footprintsOf(segment)
        .routines().values().iterator().next();
    assertEquals(List.of(), footprint.fallbacks());
    assertTrue(footprint.signatures().contains(
        ofFeature(ChangeKind.INSERTED_IN, ecore.getEPackage_ESubpackages())));
    assertTrue(footprint.signatures().contains(
        ofFeature(ChangeKind.REPLACED_AT, ecore.getEPackage_ESuperPackage())));
  }

  @Test
  void settingVolatileFeatureIsFallback() {
    // EMF generates no code for them: this setter changes the generic type of the attribute
    EcorePackage ecore = EcorePackage.eINSTANCE;
    MetamodelIndex index = MetamodelIndex.of(List.of(ecore));
    var segment = TestReactions.parse("""
        import "%s" as ecore

        reactions: testSegment
        in reaction to changes in ecore
        execute actions in ecore

        routine test(ecore::EAttribute changed, ecore::EDataType type) {
          update { changed.EType = type }
        }
        """.formatted(EcorePackage.eNS_URI));
    Fallback fallback = onlyFallbackOf(new WriteFootprintExtractor(index).footprintsOf(segment)
        .routines().values().iterator().next());
    assertEquals(Fallback.Reason.UNKNOWN_CODE, fallback.reason());
    assertEquals("changed.EType = type", fallback.code());
    assertTrue(fallback.signatures().containsAll(List.of(
        ofFeature(ChangeKind.REPLACED_AT, ecore.getEAttribute(), ecore.getETypedElement_EType()),
        ofFeature(ChangeKind.REPLACED_AT, ecore.getEAttribute(),
            ecore.getETypedElement_EGenericType()),
        ofElement(ChangeKind.CREATED, ecore.getEGenericType()))));
  }

  @Test
  void insertedElementLeavesItsOldContainer() {
    assertExact(
        union(everyKindOf(FIRST.getRoot_MultiValuedContainmentEReference()), NON_ROOT_LEAVES),
        footprintOf("r.multiValuedContainmentEReference += x"));
  }

  @Test
  void replacedElementOfContainmentIsDeleted() {
    assertExact(union(NON_ROOT_LEAVES, NON_ROOT_DELETED),
        footprintOf("r.singleValuedContainmentEReference = x"));
  }

  @Test
  void elementsRemovedFromContainmentAreDeleted() {
    for (String change : List.of(" -= x", ".clear")) {
      assertExact(
          union(everyKindOf(FIRST.getRoot_MultiValuedContainmentEReference()), NON_ROOT_DELETED),
          footprintOf("r.multiValuedContainmentEReference" + change));
    }
  }

  @Test
  void persistedElementIsInsertedAsRoot() {
    assertExact(
        union(Set.of(ofElement(ChangeKind.INSERTED_AS_ROOT, FIRST.getNonRoot())),
            NON_ROOT_LEAVES),
        footprintOf("persistProjectRelative(r, x, \"model/x.xmi\")"));
  }

  @Test
  void removedObjectLeavesItsContainerAndIsDeleted() {
    assertExact(union(NON_ROOT_LEAVES, NON_ROOT_DELETED), footprintOf("removeObject(x)"));
  }

  @Test
  void contentsOfRemovedObjectAreDeleted() {
    EClass helper = FIRST.getNonRootObjectContainerHelper();
    assertExact(
        Set.of(ofFeature(ChangeKind.REPLACED_AT, FIRST.getRoot_NonRootObjectContainerHelper()),
            ofElement(ChangeKind.REMOVED_AS_ROOT, helper),
            ofElement(ChangeKind.DELETED, helper),
            ofFeature(ChangeKind.REMOVED_FROM,
                FIRST.getNonRootObjectContainerHelper_NonRootObjectsContainment()),
            ofElement(ChangeKind.DELETED, FIRST.getNonRoot())),
        footprintOfRoutine("""
            routine test(first::NonRootObjectContainerHelper helper) {
              update { removeObject(helper) }
            }
            """));
  }

  @Test
  void changedCollectionIsTracedToItsFeature() {
    Set<ChangeSignature> expected =
        everyKindOf(FIRST.getRoot_MultiValuedNonContainmentEReference());
    // toList returns the list itself, so clearing it changes the model
    assertExact(expected, footprintOf(
        "val list = r.multiValuedNonContainmentEReference.toList", "list.clear"));
    assertExact(expected, footprintOf(
        "var List<NonRoot> list = null",
        "list = r.multiValuedNonContainmentEReference",
        "list += x"));
    assertExact(
        union(expected, everyKindOf(FIRST.getRoot_MultiValuedUnsettableNonContainmentEReference())),
        footprintOf("(if (x.value == \"a\") r.multiValuedNonContainmentEReference "
            + "else r.multiValuedUnsettableNonContainmentEReference).clear"));
  }

  @Test
  void changingNewCollectionHasNoEffect() {
    assertExact(Set.of(), footprintOf(
        "val list = newArrayList", "list += x",
        "val copy = new ArrayList(r.multiValuedContainmentEReference)", "copy.clear",
        "r.multiValuedContainmentEReference.sortBy[id].remove(x)"));
  }

  @Test
  void codeInConditionsLoopsAndLambdasCounts() {
    assertExact(
        union(everyKindOf(FIRST.getNonRoot_Value()),
            everyKindOf(FIRST.getRoot_SingleValuedEAttribute()),
            everyKindOf(FIRST.getRoot_MultiValuedEAttribute())),
        footprintOf(
            "if (false) r.singleValuedEAttribute = 1",
            "for (i : #[1, 2]) { r.multiValuedEAttribute += i }",
            "r.multiValuedContainmentEReference.forEach[value = \"a\"]"));
  }

  @Test
  void codeOfMatchBlockAndPreconditionCounts() {
    WriteFootprints footprints = footprintsOf("""
        reaction Test {
          after element first::Root created
          with { affectedEObject.singleValuedEAttribute = 1 true }
          call test(affectedEObject)
        }
        routine test(first::Root r) {
          match { check { r.multiValuedEAttribute += 1 true } }
        }
        """);
    assertExact(everyKindOf(FIRST.getRoot_MultiValuedEAttribute()),
        footprints.routines().values().iterator().next());
    assertExact(
        union(everyKindOf(FIRST.getRoot_SingleValuedEAttribute()),
            everyKindOf(FIRST.getRoot_MultiValuedEAttribute())),
        footprints.reactions().values().iterator().next());
  }

  @Test
  void correspondenceChangesAreRecordedWithTheirTags() {
    WriteFootprint footprint = footprintOf(
        "addCorrespondenceBetween(r, x)",
        "addCorrespondenceBetween(r, x, \"literal\")",
        "addCorrespondenceBetween(r, x, TAG)",
        "removeCorrespondenceBetween(r, x, x.value)",
        "removeCorrespondenceBetween(r, x, \"literal\")");
    assertExact(Set.of(), footprint);
    assertEquals(
        Set.of(new CorrespondenceChange(Kind.ADDED, ""),
            new CorrespondenceChange(Kind.ADDED, "literal"),
            new CorrespondenceChange(Kind.ADDED, TestUtilities.TAG),
            new CorrespondenceChange(Kind.REMOVED, null),
            new CorrespondenceChange(Kind.REMOVED, "literal")),
        footprint.correspondenceChanges());
  }

  @Test
  void removingCorrespondencesWithoutTagRemovesAllOfThem() {
    assertEquals(Set.of(new CorrespondenceChange(Kind.REMOVED, null)),
        footprintOf("removeCorrespondenceBetween(r, x)").correspondenceChanges());
  }

  @Test
  void utilityMethodCanChangeEverythingItReaches() {
    WriteFootprint footprint =
        footprintOf("val name = formatName(\"a\")", "useElement(x)");
    Fallback fallback = onlyFallbackOf(footprint);
    assertEquals(Fallback.Reason.UNKNOWN_CODE, fallback.reason());
    assertEquals("testSegment", fallback.segment());
    assertEquals("useElement(x)", fallback.code());
    assertEquals(header("first").lines().count() + 4, fallback.line());
    // a NonRoot has no references, but the method can go up to its containers
    Set<ChangeSignature> expected = everyChangeOf(FIRST.getNonRoot(), FIRST.getRoot(),
        FIRST.getNonRootObjectContainerHelper(), FIRST.getValueBased());
    assertTrue(fallback.signatures().containsAll(expected));
    assertTrue(fallback.signatures().stream()
        .allMatch(signature -> signature.metamodel().equals(AllElementTypesPackage.eNS_URI)));
  }

  @Test
  void utilityMethodCanReturnNewOrExistingElement() {
    Fallback fallback = onlyFallbackOf(footprintOf("findElement(\"a\")"));
    assertEquals(Fallback.Reason.UNKNOWN_CODE, fallback.reason());
    assertTrue(fallback.signatures()
        .contains(ofElement(ChangeKind.CREATED, FIRST.getNonRoot())));
  }

  @Test
  void elementOfUnknownClassCanBelongToTheMetamodelsOfTheSegment() {
    String code = """
        routine test(first::Root r) {
          update { useAnyElement(r.eContainer) }
        }
        """;
    ChangeSignature changeInOtherMetamodel = ofElement(ChangeKind.CREATED, SECOND.getRoot2());
    WriteFootprintExtractor extractor = new WriteFootprintExtractor(INDEX);
    for (String source : List.of("first", "second")) {
      Fallback fallback = onlyFallbackOf(
          extractor.footprintsOf(TestReactions.parse(header(source) + code)).routines().values()
              .iterator().next());
      assertTrue(fallback.signatures().containsAll(everyChangeOf(FIRST.getRoot())));
      assertEquals(source.equals("second"),
          fallback.signatures().contains(changeInOtherMetamodel));
    }
  }

  @Test
  void utilityMethodWithCorrespondencesCanChangeAnyOfThem() {
    assertEquals(
        Set.of(new CorrespondenceChange(Kind.ADDED, null),
            new CorrespondenceChange(Kind.REMOVED, null)),
        footprintOf("useCorrespondences(correspondenceModel)").correspondenceChanges());
  }

  @Test
  void reflectiveSetWithOtherFeatureIsFallback() {
    Fallback fallback = onlyFallbackOf(footprintOf(
        "r.eSet(r.eClass.getEStructuralFeature(\"recursiveRoot\"), null)"));
    assertEquals(Fallback.Reason.UNKNOWN_FEATURE, fallback.reason());
    assertTrue(fallback.signatures().containsAll(everyChangeOf(FIRST.getRoot())));
  }

  @Test
  void changingCollectionFromElsewhereIsFallback() {
    Fallback fallback = onlyFallbackOf(
        footprintOf("#[r.multiValuedNonContainmentEReference].forEach[list | list += x]"));
    assertEquals(Fallback.Reason.UNKNOWN_COLLECTION, fallback.reason());
    assertTrue(fallback.signatures().containsAll(union(
        everyKindOf(FIRST.getRoot_MultiValuedNonContainmentEReference()),
        everyKindOf(FIRST.getRoot_MultiValuedContainmentEReference()),
        Set.of(ofElement(ChangeKind.INSERTED_AS_ROOT, FIRST.getNonRoot())))));
    assertTrue(fallback.signatures().stream().noneMatch(everyKindOf(
        FIRST.getRoot_MultiValuedEAttribute())::contains));
  }

  @Test
  void unresolvedCodeIsRejected() {
    String code = """
        routine test(first::Root r) {
          update { r.missing = 1 }
        }
        """;
    IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
        () -> new WriteFootprintExtractor(INDEX).footprintsOf(
            TestReactions.parseWithUnresolvedReferences(header("first") + code)));
    assertTrue(e.getMessage().contains("routine test in the segment testSegment"), e.getMessage());
    assertTrue(e.getMessage().contains("r.missing = 1"), e.getMessage());
  }

  @Test
  void unknownMetamodelIsRejected() {
    WriteFootprintExtractor extractor =
        new WriteFootprintExtractor(MetamodelIndex.of(List.of(FIRST)));
    var segment = TestReactions.parse(header("second"));
    assertThrows(IllegalArgumentException.class, () -> extractor.footprintsOf(segment));
  }
}
