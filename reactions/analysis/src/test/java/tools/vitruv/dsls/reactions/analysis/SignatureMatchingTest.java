package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.ATTRIBUTE_REPLACED;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.CREATED;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.DELETED;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.REPLACED_AT;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofAnyElement;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofElement;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofFeature;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.COMPANY;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.CONTACT;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.CONTACTS_URI;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.EMPLOYEE;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FAMILIES;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FAMILIES_URI;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FAMILY;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FAMILY_OF_MEMBER;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FEMALE;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.MALE;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.MEMBER;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.NAME;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.NAMED_ELEMENT;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.PERSON;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.PERSONS;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.PERSONS_URI;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.PERSON_OF_MEMBER;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.id;

import java.util.List;
import org.eclipse.emf.ecore.EcorePackage;
import org.junit.jupiter.api.Test;

/** Tests {@link MetamodelIndex#matches(ChangeSignature, ChangeSignature)}. */
class SignatureMatchingTest {
  private static final MetamodelIndex INDEX = MetamodelIndex.of(List.of(PERSONS, FAMILIES));

  private static void assertMatch(ChangeSignature signature, ChangeSignature trigger) {
    assertTrue(INDEX.matches(signature, trigger), signature + " should match " + trigger);
  }

  private static void assertNoMatch(ChangeSignature signature, ChangeSignature trigger) {
    assertFalse(INDEX.matches(signature, trigger), signature + " should not match " + trigger);
  }

  @Test
  void matchesTheSameSignature() {
    assertMatch(ofElement(CREATED, PERSON), ofElement(CREATED, PERSON));
  }

  @Test
  void doesNotMatchOtherKinds() {
    assertNoMatch(ofElement(CREATED, PERSON), ofElement(DELETED, PERSON));
  }

  @Test
  void matchesSubtypesInBothDirections() {
    assertMatch(ofElement(CREATED, MALE), ofElement(CREATED, PERSON));
    // a created Person can be a Male
    assertMatch(ofElement(CREATED, PERSON), ofElement(CREATED, MALE));
  }

  @Test
  void matchesClassesWithACommonSubclass() {
    assertMatch(ofElement(CREATED, CONTACT), ofElement(CREATED, PERSON));
  }

  @Test
  void doesNotMatchClassesWithoutACommonInstance() {
    assertNoMatch(ofElement(CREATED, MALE), ofElement(CREATED, FEMALE));
    assertNoMatch(ofElement(CREATED, COMPANY), ofElement(CREATED, PERSON));
  }

  @Test
  void matchesFeatureChangesUpToSubtyping() {
    assertMatch(
        ofFeature(ATTRIBUTE_REPLACED, MALE, NAME), ofFeature(ATTRIBUTE_REPLACED, PERSON, NAME));
    assertMatch(
        ofFeature(ATTRIBUTE_REPLACED, NAME), ofFeature(ATTRIBUTE_REPLACED, FAMILY, NAME));
  }

  @Test
  void doesNotMatchAnInheritedFeatureOnUnrelatedClasses() {
    assertNoMatch(
        ofFeature(ATTRIBUTE_REPLACED, PERSON, NAME), ofFeature(ATTRIBUTE_REPLACED, FAMILY, NAME));
  }

  @Test
  void doesNotMatchOtherFeatures() {
    assertNoMatch(
        ofFeature(REPLACED_AT, FAMILY_OF_MEMBER), ofFeature(REPLACED_AT, PERSON_OF_MEMBER));
  }

  @Test
  void matchesAnyWithEveryClassOfItsMetamodel() {
    assertMatch(ofAnyElement(CREATED, PERSONS_URI), ofElement(CREATED, PERSON));
    assertMatch(ofElement(CREATED, PERSON), ofAnyElement(CREATED, PERSONS_URI));
    assertMatch(ofAnyElement(CREATED, PERSONS_URI), ofElement(CREATED, EMPLOYEE));
    assertNoMatch(ofAnyElement(CREATED, FAMILIES_URI), ofElement(CREATED, PERSON));
    assertNoMatch(ofAnyElement(CREATED, PERSONS_URI), ofElement(DELETED, PERSON));
  }

  @Test
  void matchesAnyWithAClassThatHasASubclassInItsMetamodel() {
    // a NamedElement can be a Family
    assertMatch(ofAnyElement(CREATED, FAMILIES_URI), ofElement(CREATED, NAMED_ELEMENT));
    assertMatch(ofElement(CREATED, NAMED_ELEMENT), ofAnyElement(CREATED, FAMILIES_URI));
  }

  @Test
  void matchesAnyOfASubpackageOnlyWithItsClasses() {
    assertMatch(ofAnyElement(CREATED, CONTACTS_URI), ofElement(CREATED, EMPLOYEE));
    assertMatch(ofAnyElement(CREATED, CONTACTS_URI), ofElement(CREATED, PERSON));
    assertNoMatch(ofAnyElement(CREATED, CONTACTS_URI), ofElement(CREATED, MALE));
  }

  @Test
  void matchesAnyWithAnyOfAnOverlappingMetamodel() {
    assertMatch(ofAnyElement(CREATED, PERSONS_URI), ofAnyElement(CREATED, PERSONS_URI));
    assertMatch(ofAnyElement(CREATED, PERSONS_URI), ofAnyElement(CREATED, CONTACTS_URI));
    assertNoMatch(ofAnyElement(CREATED, PERSONS_URI), ofAnyElement(CREATED, FAMILIES_URI));
  }

  @Test
  void matchesEObjectWithEveryClass() {
    ChangeSignature anyEObjectCreated = ofElement(CREATED, EcorePackage.Literals.EOBJECT);
    assertMatch(anyEObjectCreated, ofElement(CREATED, MEMBER));
    assertMatch(ofAnyElement(CREATED, FAMILIES_URI), anyEObjectCreated);
  }

  @Test
  void rejectsAnyOfAnUnknownMetamodel() {
    ChangeSignature unknown = ofAnyElement(CREATED, "http://unknown");
    ChangeSignature personCreated = ofElement(CREATED, PERSON);
    assertThrows(IllegalArgumentException.class, () -> INDEX.matches(unknown, personCreated));
  }

  @Test
  void rejectsUnknownFeatures() {
    ChangeSignature misspelled = new ChangeSignature(
        PERSONS_URI, id(PERSON), new FeatureId(id(NAMED_ELEMENT), "nmae"), ATTRIBUTE_REPLACED);
    ChangeSignature nameReplaced = ofFeature(ATTRIBUTE_REPLACED, NAME);
    assertThrows(IllegalArgumentException.class, () -> INDEX.matches(misspelled, nameReplaced));
    assertThrows(IllegalArgumentException.class, () -> INDEX.matches(nameReplaced, misspelled));
    assertThrows(IllegalArgumentException.class, () -> INDEX.matches(misspelled, misspelled));
  }

  @Test
  void rejectsUnknownClassesAndMetamodelsEvenIfTheKindsDiffer() {
    ChangeSignature robotCreated =
        new ChangeSignature(PERSONS_URI, new MetaclassId(PERSONS_URI, "Robot"), null, CREATED);
    ChangeSignature unknown = ofAnyElement(CREATED, "http://unknown");
    ChangeSignature personDeleted = ofElement(DELETED, PERSON);
    assertThrows(IllegalArgumentException.class, () -> INDEX.matches(robotCreated, personDeleted));
    assertThrows(IllegalArgumentException.class, () -> INDEX.matches(personDeleted, robotCreated));
    assertThrows(IllegalArgumentException.class, () -> INDEX.matches(unknown, personDeleted));
  }

  @Test
  void matchesAnyOfAMetamodelWithoutClassesWithNothing() {
    String emptyUri = "http://vitruv.tools/analysis/test/empty";
    MetamodelIndex index =
        MetamodelIndex.of(List.of(PERSONS, TestMetamodels.createPackage("empty", emptyUri)));
    assertFalse(index.matches(ofAnyElement(CREATED, emptyUri), ofElement(CREATED, PERSON)));
  }
}
