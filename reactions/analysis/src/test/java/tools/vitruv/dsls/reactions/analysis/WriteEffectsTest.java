package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofElement;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofFeature;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.id;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Tests the changes that {@link WriteEffects} derives from the structure of the metamodels. */
class WriteEffectsTest {
  private static final MetamodelIndex INDEX = MetamodelIndex.of(
      List.of(TestMetamodels.PERSONS, TestMetamodels.FAMILIES));

  private final WriteEffects effects = new WriteEffects(INDEX);

  @Test
  void crossReferenceChangesOppositeInOtherMetamodel() {
    assertEquals(
        Set.of(ofFeature(ChangeKind.REPLACED_AT, TestMetamodels.PERSON_OF_MEMBER),
            ofFeature(ChangeKind.INSERTED_IN, TestMetamodels.ROLES),
            ofFeature(ChangeKind.REMOVED_FROM, TestMetamodels.ROLES)),
        effects.writing(id(TestMetamodels.PERSON_OF_MEMBER), Set.of(id(TestMetamodels.MEMBER)),
            Set.of(id(TestMetamodels.PERSON)), true));
  }

  @Test
  void settingTheContainerMovesTheElement() {
    assertEquals(
        Set.of(ofFeature(ChangeKind.REPLACED_AT, TestMetamodels.FAMILY_OF_MEMBER),
            ofFeature(ChangeKind.INSERTED_IN, TestMetamodels.MEMBERS),
            ofFeature(ChangeKind.REMOVED_FROM, TestMetamodels.MEMBERS),
            ofElement(ChangeKind.REMOVED_AS_ROOT, TestMetamodels.MEMBER),
            ofElement(ChangeKind.DELETED, TestMetamodels.MEMBER)),
        effects.writing(id(TestMetamodels.FAMILY_OF_MEMBER), Set.of(id(TestMetamodels.MEMBER)),
            Set.of(id(TestMetamodels.FAMILY)), true));
  }

  @Test
  void ownerCanBeInstanceOfSubclassWithTheFeature() {
    assertEquals(
        Set.of(ofFeature(ChangeKind.ATTRIBUTE_INSERTED, TestMetamodels.MALE,
                TestMetamodels.NICKNAMES),
            ofFeature(ChangeKind.ATTRIBUTE_REMOVED, TestMetamodels.MALE,
                TestMetamodels.NICKNAMES),
            ofFeature(ChangeKind.ATTRIBUTE_INSERTED, TestMetamodels.NICKNAMES),
            ofFeature(ChangeKind.ATTRIBUTE_REMOVED, TestMetamodels.NICKNAMES)),
        effects.writing(id(TestMetamodels.NICKNAMES),
            Set.of(id(TestMetamodels.MALE), id(TestMetamodels.NAMED_ELEMENT),
                id(TestMetamodels.MEMBER)),
            Set.of(), true));
  }

  @Test
  void removedElementCanBeInstanceOfSubclass() {
    Set<ChangeSignature> signatures = effects.removing(Set.of(id(TestMetamodels.NAMED_ELEMENT)));
    // the named element can be a family with members
    assertTrue(signatures.contains(ofElement(ChangeKind.DELETED, TestMetamodels.MEMBER)));
    assertTrue(signatures.contains(ofFeature(ChangeKind.REMOVED_FROM, TestMetamodels.MEMBERS)));
    assertTrue(signatures.contains(
        ofFeature(ChangeKind.REMOVED_FROM, TestMetamodels.PERSONS_OF_REGISTER)));
  }

  @Test
  void unknownCodeCanGoUpToContainers() {
    Set<ChangeSignature> signatures =
        effects.changingAnythingFrom(Set.of(id(TestMetamodels.MEMBER)));
    assertTrue(signatures.containsAll(INDEX.signaturesOf(id(TestMetamodels.FAMILY_REGISTER))));
    assertTrue(signatures.containsAll(INDEX.signaturesOf(id(TestMetamodels.PERSON_REGISTER))));
  }

  @Test
  void unknownCodeCanRemoveReferencesToTheElement() {
    // nothing leads from a company to a folder that only refers to it
    var ecore = TestMetamodels.createPackage("links", "http://vitruv.tools/analysis/test/links");
    var link = TestMetamodels.createClass(ecore, "Link", false);
    var target =
        TestMetamodels.createReference(link, "target", TestMetamodels.COMPANY, false, false);
    WriteEffects withLinks = new WriteEffects(MetamodelIndex.of(
        List.of(TestMetamodels.PERSONS, TestMetamodels.FAMILIES, ecore)));
    Set<ChangeSignature> signatures =
        withLinks.changingAnythingFrom(Set.of(id(TestMetamodels.COMPANY)));
    assertTrue(signatures.contains(ofFeature(ChangeKind.REPLACED_AT, target)));
    assertFalse(signatures.contains(ofElement(ChangeKind.CREATED, link)));
  }
}
