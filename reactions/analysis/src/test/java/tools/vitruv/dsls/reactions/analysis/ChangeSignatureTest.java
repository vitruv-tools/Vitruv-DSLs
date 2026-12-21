package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.ATTRIBUTE_INSERTED;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.ATTRIBUTE_REPLACED;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.CREATED;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.INSERTED_IN;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.REMOVED_AS_ROOT;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.REPLACED_AT;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofAnyElement;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofElement;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofFeature;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.COMPANY;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.EMAIL;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.EMPLOYEE;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FATHER;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.MALE;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.NAME;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.NAMED_ELEMENT;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.PERSON;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.PERSONS_URI;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.id;

import org.junit.jupiter.api.Test;

/** Tests {@link ChangeSignature} and {@link ChangeKind}. */
class ChangeSignatureTest {

  @Test
  void givesAnElementSignatureTheRootMetamodelOfItsClass() {
    ChangeSignature signature = ofElement(CREATED, EMPLOYEE);
    assertEquals(PERSONS_URI, signature.metamodel());
    assertEquals(id(EMPLOYEE), signature.eClass());
    assertNull(signature.feature());
    assertFalse(signature.isAnyClass());
    assertFalse(signature.hasFeature());
  }

  @Test
  void usesTheDeclaringClassForAFeatureByDefault() {
    ChangeSignature signature = ofFeature(ATTRIBUTE_REPLACED, NAME);
    assertEquals(id(NAMED_ELEMENT), signature.eClass());
    assertEquals(id(NAME), signature.feature());
    assertTrue(signature.hasFeature());
  }

  @Test
  void acceptsASubclassForAnInheritedFeature() {
    ChangeSignature signature = ofFeature(ATTRIBUTE_REPLACED, MALE, NAME);
    assertEquals(id(MALE), signature.eClass());
    assertEquals(new FeatureId(id(NAMED_ELEMENT), "name"), signature.feature());
  }

  @Test
  void hasNoClassForAny() {
    ChangeSignature signature = ofAnyElement(CREATED, PERSONS_URI);
    assertTrue(signature.isAnyClass());
    assertNull(signature.eClass());
    assertEquals(PERSONS_URI, signature.metamodel());
  }

  @Test
  void rejectsFeatureKindsWithoutAFeature() {
    assertThrows(IllegalArgumentException.class, () -> ofElement(ATTRIBUTE_REPLACED, PERSON));
    assertThrows(IllegalArgumentException.class, () -> ofAnyElement(INSERTED_IN, PERSONS_URI));
    FeatureId name = id(NAME);
    assertThrows(IllegalArgumentException.class,
        () -> new ChangeSignature(PERSONS_URI, null, name, ATTRIBUTE_REPLACED));
  }

  @Test
  void rejectsElementKindsWithAFeature() {
    assertThrows(IllegalArgumentException.class, () -> ofFeature(CREATED, NAME));
  }

  @Test
  void rejectsKindsThatDontFitTheFeature() {
    assertThrows(IllegalArgumentException.class, () -> ofFeature(INSERTED_IN, NAME));
    assertThrows(IllegalArgumentException.class, () -> ofFeature(ATTRIBUTE_INSERTED, FATHER));
  }

  @Test
  void rejectsAClassWithoutTheFeature() {
    assertThrows(
        IllegalArgumentException.class, () -> ofFeature(ATTRIBUTE_REPLACED, COMPANY, EMAIL));
  }

  @Test
  void comparesSignaturesByValue() {
    ChangeSignature signature = new ChangeSignature(
        PERSONS_URI, new MetaclassId(PERSONS_URI, "Person"), null, CREATED);
    assertEquals(ofElement(CREATED, PERSON), signature);
    assertEquals(ofElement(CREATED, PERSON).hashCode(), signature.hashCode());
  }

  @Test
  void printsSignatures() {
    assertEquals(
        "CREATED(" + PERSONS_URI + "#Person)", ofElement(CREATED, PERSON).toString());
    assertEquals(
        "ATTRIBUTE_REPLACED(" + PERSONS_URI + "#Male, " + PERSONS_URI + "#NamedElement.name)",
        ofFeature(ATTRIBUTE_REPLACED, MALE, NAME).toString());
    assertEquals(
        "REMOVED_AS_ROOT(ANY of " + PERSONS_URI + ")",
        ofAnyElement(REMOVED_AS_ROOT, PERSONS_URI).toString());
  }

  @Test
  void groupsTheChangeKinds() {
    assertFalse(CREATED.isFeatureChange());
    assertTrue(REPLACED_AT.isFeatureChange());
    assertTrue(REPLACED_AT.isReferenceChange());
    assertFalse(REPLACED_AT.isAttributeChange());
    assertTrue(ATTRIBUTE_INSERTED.isAttributeChange());
    assertFalse(ATTRIBUTE_INSERTED.isReferenceChange());
    assertFalse(CREATED.isReferenceChange());
  }
}
