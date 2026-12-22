package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofAnyElement;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofElement;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofFeature;

import allElementTypes.AllElementTypesPackage;
import allElementTypes2.AllElementTypes2Package;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.emf.ecore.EcorePackage;
import org.junit.jupiter.api.Test;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsSegment;

/** Tests {@link TriggerFootprintExtractor} for every trigger form of the Reactions language. */
class TriggerFootprintExtractorTest {
  private static final AllElementTypesPackage FIRST = AllElementTypesPackage.eINSTANCE;
  private static final AllElementTypes2Package SECOND = AllElementTypes2Package.eINSTANCE;
  private static final String FIRST_URI = AllElementTypesPackage.eNS_URI;
  private static final String SECOND_URI = AllElementTypes2Package.eNS_URI;
  private static final MetamodelIndex INDEX = MetamodelIndex.of(List.of(FIRST, SECOND));

  private static final String IMPORTS = """
      import "%s" as first
      import "%s" as second

      """.formatted(FIRST_URI, SECOND_URI);

  private static String segment(String source, String reaction) {
    return IMPORTS + """
        reactions: testSegment
        in reaction to changes in %s
        execute actions in second

        %s
        """.formatted(source, reaction);
  }

  private static String reaction(String trigger) {
    return "reaction TestReaction { after " + trigger + " call {} }";
  }

  private static TriggerFootprint footprintOf(String trigger) {
    return footprintIn("first", trigger);
  }

  private static TriggerFootprint footprintIn(String source, String trigger) {
    List<TriggerFootprint> footprints =
        footprintsOf(TestReactions.parse(segment(source, reaction(trigger))));
    assertEquals(1, footprints.size());
    assertEquals("TestReaction", footprints.get(0).reaction().getName());
    return footprints.get(0);
  }

  private static List<TriggerFootprint> footprintsOf(ReactionsSegment segment) {
    return new TriggerFootprintExtractor(INDEX).footprintsOf(segment);
  }

  /** Asserts that the trigger has exactly the given signature and no imprecision. */
  private static void assertExact(ChangeSignature expected, String trigger) {
    TriggerFootprint footprint = footprintOf(trigger);
    assertEquals(Set.of(expected), footprint.signatures());
    assertEquals(Set.of(), footprint.imprecisions());
  }

  private static void assertNeverFires(String trigger) {
    assertEquals(Set.of(), footprintOf(trigger).signatures());
  }

  @Test
  void elementCreatedOrDeleted() {
    assertExact(ofElement(ChangeKind.CREATED, FIRST.getRoot()), "element first::Root created");
    assertExact(ofElement(ChangeKind.DELETED, FIRST.getNonRoot()),
        "element first::NonRoot deleted");
  }

  @Test
  void elementInsertedOrRemovedAsRoot() {
    assertExact(ofElement(ChangeKind.INSERTED_AS_ROOT, FIRST.getRoot()),
        "element first::Root inserted as root");
    assertExact(ofElement(ChangeKind.REMOVED_AS_ROOT, FIRST.getRoot()),
        "element first::Root removed as root");
  }

  @Test
  void elementInsertedInOrRemovedFromReference() {
    assertExact(
        ofFeature(ChangeKind.INSERTED_IN, FIRST.getRoot_MultiValuedContainmentEReference()),
        "element first::NonRoot inserted in first::Root[multiValuedContainmentEReference]");
    assertExact(
        ofFeature(ChangeKind.REMOVED_FROM, FIRST.getRoot_MultiValuedNonContainmentEReference()),
        "element first::NonRoot removed from first::Root[multiValuedNonContainmentEReference]");
  }

  @Test
  void elementReplacedAtReference() {
    assertExact(
        ofFeature(ChangeKind.REPLACED_AT, FIRST.getRoot_SingleValuedContainmentEReference()),
        "element first::NonRoot replaced at first::Root[singleValuedContainmentEReference]");
  }

  @Test
  void attributeInsertedInOrRemovedFromFeature() {
    assertExact(ofFeature(ChangeKind.ATTRIBUTE_INSERTED, FIRST.getRoot_MultiValuedEAttribute()),
        "attribute inserted in first::Root[multiValuedEAttribute]");
    assertExact(ofFeature(ChangeKind.ATTRIBUTE_REMOVED, FIRST.getRoot_MultiValuedEAttribute()),
        "attribute removed from first::Root[multiValuedEAttribute]");
  }

  @Test
  void attributeReplacedAtFeature() {
    assertExact(ofFeature(ChangeKind.ATTRIBUTE_REPLACED, FIRST.getRoot_SingleValuedEAttribute()),
        "attribute replaced at first::Root[singleValuedEAttribute]");
  }

  @Test
  void inheritedFeatureKeepsTheClassOfTheTrigger() {
    assertExact(
        ofFeature(ChangeKind.ATTRIBUTE_REPLACED, FIRST.getRoot(), FIRST.getIdentified_Id()),
        "attribute replaced at first::Root[id]");
  }

  @Test
  void elementChangeWithoutTypeIsAnyClass() {
    assertExact(ofAnyElement(ChangeKind.CREATED, FIRST_URI), "element created");
    assertExact(ofAnyElement(ChangeKind.DELETED, FIRST_URI), "element deleted");
    assertExact(ofAnyElement(ChangeKind.INSERTED_AS_ROOT, FIRST_URI), "element inserted as root");
    assertExact(ofAnyElement(ChangeKind.REMOVED_AS_ROOT, FIRST_URI), "element removed as root");
  }

  @Test
  void referenceChangeWithoutTypeIsBoundedByTheReference() {
    assertExact(
        ofFeature(ChangeKind.INSERTED_IN, FIRST.getRoot_MultiValuedContainmentEReference()),
        "element inserted in first::Root[multiValuedContainmentEReference]");
    assertExact(
        ofFeature(ChangeKind.REMOVED_FROM, FIRST.getRoot_MultiValuedContainmentEReference()),
        "element removed from first::Root[multiValuedContainmentEReference]");
    assertExact(
        ofFeature(ChangeKind.REPLACED_AT, FIRST.getRoot_SingleValuedNonContainmentEReference()),
        "element replaced at first::Root[singleValuedNonContainmentEReference]");
  }

  @Test
  void anyClassIsBoundedByAllSourceMetamodels() {
    assertEquals(
        Set.of(ofAnyElement(ChangeKind.CREATED, FIRST_URI),
            ofAnyElement(ChangeKind.CREATED, SECOND_URI)),
        footprintIn("first and second", "element created").signatures());
  }

  @Test
  void typeEObjectIsEveryClass() {
    TriggerFootprint footprint = footprintOf("element EObject created");

    assertEquals(Set.of(ofElement(ChangeKind.CREATED, EcorePackage.Literals.EOBJECT)),
        footprint.signatures());
    assertTrue(INDEX.matches(ofElement(ChangeKind.CREATED, FIRST.getRoot()),
        footprint.signatures().iterator().next()));
  }

  @Test
  void anychangeIsEverySignatureOfTheSourceMetamodels() {
    TriggerFootprint footprint = footprintOf("anychange");

    Set<ChangeSignature> expected = new HashSet<>();
    INDEX.classesOf(FIRST_URI).forEach(id -> expected.addAll(INDEX.signaturesOf(id)));
    assertEquals(expected, footprint.signatures());
    assertTrue(footprint.signatures().contains(
        ofFeature(ChangeKind.ATTRIBUTE_REPLACED, FIRST.getRoot(), FIRST.getIdentified_Id())));
    assertTrue(footprint.signatures().stream()
        .allMatch(signature -> signature.metamodel().equals(FIRST_URI)));
    assertEquals(Set.of(), footprint.imprecisions());
  }

  @Test
  void anychangeContainsAllSourceMetamodels() {
    Set<ChangeSignature> signatures = footprintIn("first and second", "anychange").signatures();

    assertTrue(signatures.contains(ofElement(ChangeKind.CREATED, FIRST.getRoot())));
    assertTrue(signatures.contains(ofElement(ChangeKind.CREATED, SECOND.getRoot2())));
  }

  @Test
  void preconditionIsIgnoredButRecorded() {
    for (String trigger : List.of(
        "element first::Root created",
        "element first::NonRoot replaced at first::Root[singleValuedContainmentEReference]",
        "attribute replaced at first::Root[id]",
        "element created",
        "anychange")) {
      TriggerFootprint without = footprintOf(trigger);
      TriggerFootprint with = footprintOf(trigger + " with 1 == 2");

      assertEquals(without.signatures(), with.signatures(), trigger);
      assertFalse(without.hasPrecondition(), trigger);
      assertTrue(with.hasPrecondition(), trigger);
      assertEquals(Set.of(TriggerImprecision.PRECONDITION), with.imprecisions(), trigger);
    }
  }

  @Test
  void narrowerElementTypeIsRecorded() {
    TriggerFootprint narrower =
        footprintOf("element first::NonRoot inserted in first::ValueBased[children]");
    TriggerFootprint wider =
        footprintOf("element first::Containable inserted in first::ValueBased[children]");

    assertEquals(Set.of(ofFeature(ChangeKind.INSERTED_IN, FIRST.getValueBased_Children())),
        narrower.signatures());
    assertEquals(narrower.signatures(), wider.signatures());
    assertEquals(Set.of(TriggerImprecision.ELEMENT_TYPE), narrower.imprecisions());
    assertEquals(Set.of(), wider.imprecisions());
  }

  @Test
  void impossibleChangeNeverFires() {
    assertNeverFires("attribute replaced at first::Root[multiValuedEAttribute]");
    assertNeverFires("attribute inserted in first::Root[singleValuedEAttribute]");
    assertNeverFires("attribute removed from first::Root[singleValuedEAttribute]");
    assertNeverFires(
        "element first::NonRoot inserted in first::Root[singleValuedContainmentEReference]");
    assertNeverFires(
        "element first::NonRoot removed from first::Root[singleValuedContainmentEReference]");
  }

  @Test
  void sourceMetamodelMustBeInTheIndex() {
    ReactionsSegment segment = TestReactions.parse(segment("first", reaction("element created")));
    TriggerFootprintExtractor extractor =
        new TriggerFootprintExtractor(MetamodelIndex.of(List.of(SECOND)));

    IllegalArgumentException exception =
        assertThrows(IllegalArgumentException.class, () -> extractor.footprintsOf(segment));
    assertTrue(exception.getMessage().contains(FIRST_URI), exception.getMessage());
  }

  @Test
  void unresolvedClassIsReportedWithTheReaction() {
    ReactionsSegment segment = TestReactions.parseWithUnresolvedReferences(
        segment("first", reaction("element first::Missing created")));

    IllegalArgumentException exception =
        assertThrows(IllegalArgumentException.class, () -> footprintsOf(segment));
    assertTrue(exception.getMessage().contains("TestReaction"), exception.getMessage());
  }

  @Test
  void unresolvedFeatureIsReportedWithTheReaction() {
    ReactionsSegment segment = TestReactions.parseWithUnresolvedReferences(
        segment("first", reaction("attribute replaced at first::Root[missing]")));

    IllegalArgumentException exception =
        assertThrows(IllegalArgumentException.class, () -> footprintsOf(segment));
    assertTrue(exception.getMessage().contains("TestReaction"), exception.getMessage());
  }
}
