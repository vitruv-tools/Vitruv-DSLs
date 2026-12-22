package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.ATTRIBUTE_INSERTED;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.ATTRIBUTE_REMOVED;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.ATTRIBUTE_REPLACED;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.CREATED;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.DELETED;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.INSERTED_AS_ROOT;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.INSERTED_IN;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.REMOVED_AS_ROOT;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.REMOVED_FROM;
import static tools.vitruv.dsls.reactions.analysis.ChangeKind.REPLACED_AT;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofElement;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofFeature;
import static tools.vitruv.dsls.reactions.analysis.MetamodelIndex.EOBJECT;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.COMPANY;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.CONTACT;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.CONTACTS;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.CONTACTS_URI;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.EMAIL;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.EMPLOYEE;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FAMILIES;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FAMILIES_OF_REGISTER;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FAMILIES_URI;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FAMILY;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FAMILY_OF_MEMBER;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FAMILY_REGISTER;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FATHER;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FEMALE;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FIRST_NAME;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.FOLDER;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.GENERIC;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.GENERIC_URI;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.ITEMS;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.MALE;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.MEMBER;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.MEMBERS;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.NAME;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.NAMED_ELEMENT;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.NICKNAMES;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.PERSON;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.PERSONS;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.PERSONS_OF_REGISTER;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.PERSONS_URI;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.PERSON_OF_MEMBER;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.PERSON_REGISTER;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.ROLES;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.id;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.junit.jupiter.api.Test;

/** Tests the {@link MetamodelIndex}. */
class MetamodelIndexTest {
  private static final MetamodelIndex INDEX = MetamodelIndex.of(List.of(PERSONS, FAMILIES));

  @Test
  void indexesTheMetamodelsThatTheGivenOnesDependOn() {
    MetamodelIndex index = MetamodelIndex.of(List.of(FAMILIES));
    assertEquals(Set.of(FAMILIES_URI, PERSONS_URI), index.metamodels());
    assertTrue(index.contains(id(PERSON)));
    assertTrue(index.contains(id(EMPLOYEE)));
    assertFalse(index.contains(id(FOLDER)));
  }

  @Test
  void indexesTheWholeMetamodelOfASubpackage() {
    MetamodelIndex index = MetamodelIndex.of(List.of(CONTACTS));
    assertEquals(Set.of(PERSONS_URI, FAMILIES_URI), index.metamodels());
    assertTrue(index.contains(id(PERSON_REGISTER)));
  }

  @Test
  void identifiesClassesByTheirPackageAndName() {
    assertEquals(new MetaclassId(CONTACTS_URI, "Employee"), id(EMPLOYEE));
    assertEquals(PERSONS_URI, INDEX.metamodelOf(id(EMPLOYEE)));
    assertEquals(FAMILIES_URI, INDEX.metamodelOf(id(FAMILY)));
    assertEquals(new FeatureId(id(NAMED_ELEMENT), "name"), id(NAME));
  }

  @Test
  void treatsCopiesOfAMetamodelAsTheSameMetamodel() {
    // families still refers to the original persons classes
    EPackage personsCopy = EcoreUtil.copy(PERSONS);
    MetamodelIndex index = MetamodelIndex.of(List.of(personsCopy, FAMILIES));
    assertEquals(Set.of(PERSONS_URI, FAMILIES_URI), index.metamodels());
    assertEquals(INDEX.classes(), index.classes());
    assertTrue(index.isSubtypeOf(id(FAMILY), id(NAMED_ELEMENT)));
    assertTrue(index.containmentsThatCanHold(id(PERSON)).contains(id(PERSONS_OF_REGISTER)));
  }

  @Test
  void listsTheClassesOfAMetamodelAndOfASubpackage() {
    assertTrue(INDEX.classesOf(PERSONS_URI).containsAll(Set.of(id(PERSON), id(EMPLOYEE))));
    assertEquals(Set.of(id(CONTACT), id(EMPLOYEE)), INDEX.classesOf(CONTACTS_URI));
  }

  @Test
  void findsSubtypesTransitivelyAcrossPackagesAndMetamodels() {
    assertEquals(
        Set.of(id(PERSON), id(MALE), id(FEMALE), id(EMPLOYEE), id(COMPANY), id(FAMILY)),
        INDEX.subtypesOf(id(NAMED_ELEMENT)));
    assertEquals(Set.of(id(EMPLOYEE)), INDEX.subtypesOf(id(CONTACT)));
    assertEquals(Set.of(), INDEX.subtypesOf(id(MALE)));
  }

  @Test
  void findsSupertypesWithMultipleInheritance() {
    assertEquals(
        Set.of(id(PERSON), id(NAMED_ELEMENT), id(CONTACT), EOBJECT),
        INDEX.supertypesOf(id(EMPLOYEE)));
    assertEquals(Set.of(EOBJECT), INDEX.supertypesOf(id(MEMBER)));
  }

  @Test
  void treatsEObjectAsTheSupertypeOfEveryClass() {
    assertTrue(INDEX.isSubtypeOf(id(MEMBER), EOBJECT));
    assertEquals(INDEX.classes().size() - 1, INDEX.subtypesOf(EOBJECT).size());
    assertEquals(Set.of(), INDEX.supertypesOf(EOBJECT));
    assertTrue(INDEX.canHaveCommonInstance(EOBJECT, id(COMPANY)));
  }

  @Test
  void countsAClassAsItsOwnSubtype() {
    assertTrue(INDEX.isSubtypeOf(id(PERSON), id(PERSON)));
    assertTrue(INDEX.isSubtypeOf(id(EMPLOYEE), id(CONTACT)));
    assertFalse(INDEX.isSubtypeOf(id(PERSON), id(MALE)));
  }

  @Test
  void decidesWhetherClassesCanHaveACommonInstance() {
    assertTrue(INDEX.canHaveCommonInstance(id(PERSON), id(MALE)));
    assertTrue(INDEX.canHaveCommonInstance(id(MALE), id(PERSON)));
    assertTrue(INDEX.canHaveCommonInstance(id(PERSON), id(CONTACT)), "common subclass Employee");
    assertTrue(INDEX.canHaveCommonInstance(id(NAMED_ELEMENT), id(FAMILY)), "across metamodels");
    assertFalse(INDEX.canHaveCommonInstance(id(MALE), id(FEMALE)));
    assertFalse(INDEX.canHaveCommonInstance(id(COMPANY), id(PERSON)));
    assertFalse(INDEX.canHaveCommonInstance(id(MALE), id(CONTACT)));
  }

  @Test
  void findsOpposites() {
    assertEquals(Optional.of(id(FAMILY_OF_MEMBER)), INDEX.oppositeOf(id(MEMBERS)));
    assertEquals(Optional.of(id(MEMBERS)), INDEX.oppositeOf(id(FAMILY_OF_MEMBER)));
    assertEquals(Optional.of(id(PERSON_OF_MEMBER)), INDEX.oppositeOf(id(ROLES)));
    assertEquals(Optional.of(id(ROLES)), INDEX.oppositeOf(id(PERSON_OF_MEMBER)));
    assertEquals(Optional.empty(), INDEX.oppositeOf(id(FATHER)));
    assertEquals(Optional.empty(), INDEX.oppositeOf(id(NAME)));
  }

  @Test
  void findsTheContainmentsThatCanHoldAClass() {
    assertEquals(Set.of(id(MEMBERS)), INDEX.containmentsThatCanHold(id(MEMBER)));
    assertEquals(Set.of(id(PERSONS_OF_REGISTER)), INDEX.containmentsThatCanHold(id(MALE)));
    assertEquals(
        Set.of(id(PERSONS_OF_REGISTER)), INDEX.containmentsThatCanHold(id(CONTACT)),
        "an Employee is a Contact and a Person");
    assertEquals(
        Set.of(id(PERSONS_OF_REGISTER), id(FAMILIES_OF_REGISTER)),
        INDEX.containmentsThatCanHold(id(NAMED_ELEMENT)));
    assertEquals(Set.of(), INDEX.containmentsThatCanHold(id(COMPANY)));
  }

  @Test
  void findsTheContainmentClosure() {
    assertEquals(Set.of(id(FAMILY), id(MEMBER)), INDEX.containmentClosureOf(id(FAMILY_REGISTER)));
    assertEquals(
        Set.of(id(PERSON), id(MALE), id(FEMALE), id(EMPLOYEE)),
        INDEX.containmentClosureOf(id(PERSON_REGISTER)));
    assertEquals(Set.of(), INDEX.containmentClosureOf(id(MEMBER)));
  }

  @Test
  void includesContainmentsOfSubclassesInTheContainmentClosure() {
    // a NamedElement can be a Family, which contains members
    assertEquals(Set.of(id(MEMBER)), INDEX.containmentClosureOf(id(NAMED_ELEMENT)));
  }

  @Test
  void letsAContainmentOfEObjectHoldEveryClass() {
    MetamodelIndex index = MetamodelIndex.of(List.of(PERSONS, GENERIC));
    assertEquals(Set.of(PERSONS_URI, FAMILIES_URI, GENERIC_URI), index.metamodels());
    assertEquals(Set.of(id(ITEMS)), index.containmentsThatCanHold(id(COMPANY)));
    assertEquals(index.classes(), index.containmentClosureOf(id(FOLDER)));
  }

  @Test
  void findsTheClassesReachableByReferences() {
    assertEquals(
        Set.of(id(MEMBER), id(FAMILY), id(PERSON), id(MALE), id(FEMALE), id(EMPLOYEE)),
        INDEX.reachableFrom(id(MEMBER)));
    assertEquals(
        Set.of(id(PERSON_REGISTER), id(PERSON), id(MALE), id(FEMALE), id(EMPLOYEE), id(MEMBER),
            id(FAMILY)),
        INDEX.reachableFrom(id(PERSON_REGISTER)));
    assertEquals(Set.of(id(COMPANY)), INDEX.reachableFrom(id(COMPANY)));
  }

  @Test
  void findsTheChangeKindsOfFeatures() {
    assertEquals(Set.of(ATTRIBUTE_REPLACED), INDEX.changeKindsOf(id(NAME)));
    assertEquals(Set.of(ATTRIBUTE_INSERTED, ATTRIBUTE_REMOVED), INDEX.changeKindsOf(id(NICKNAMES)));
    assertEquals(Set.of(REPLACED_AT), INDEX.changeKindsOf(id(FATHER)));
    assertEquals(Set.of(INSERTED_IN, REMOVED_FROM), INDEX.changeKindsOf(id(MEMBERS)));
  }

  @Test
  void listsEverySignatureOfAClass() {
    assertEquals(
        Set.of(
            ofElement(CREATED, MEMBER),
            ofElement(DELETED, MEMBER),
            ofElement(INSERTED_AS_ROOT, MEMBER),
            ofElement(REMOVED_AS_ROOT, MEMBER),
            ofFeature(ATTRIBUTE_REPLACED, FIRST_NAME),
            ofFeature(REPLACED_AT, FAMILY_OF_MEMBER),
            ofFeature(REPLACED_AT, PERSON_OF_MEMBER)),
        INDEX.signaturesOf(id(MEMBER)));
  }

  @Test
  void includesInheritedButNotSubclassFeaturesInTheSignaturesOfAClass() {
    assertTrue(INDEX.signaturesOf(id(MALE)).contains(ofFeature(ATTRIBUTE_REPLACED, MALE, NAME)));
    assertTrue(INDEX.signaturesOf(id(PERSON)).stream()
        .noneMatch(signature -> id(EMAIL).equals(signature.feature())));
  }

  @Test
  void rejectsUnknownClassesFeaturesAndMetamodels() {
    MetaclassId robot = new MetaclassId(PERSONS_URI, "Robot");
    FeatureId age = new FeatureId(id(PERSON), "age");
    assertThrows(IllegalArgumentException.class, () -> INDEX.subtypesOf(robot));
    assertThrows(IllegalArgumentException.class, () -> INDEX.feature(age));
    assertThrows(IllegalArgumentException.class, () -> INDEX.classesOf("http://unknown"));
  }

  @Test
  void rejectsTypesThatCantBeResolved() {
    EPackage broken = TestMetamodels.createPackage("broken", "http://vitruv.tools/test/broken");
    EClass owner = TestMetamodels.createClass(broken, "Owner", false);
    EClass outsideOfAnyPackage = EcoreFactory.eINSTANCE.createEClass();
    outsideOfAnyPackage.setName("Lost");
    TestMetamodels.createReference(owner, "lost", outsideOfAnyPackage, false, false);
    List<EPackage> metamodels = List.of(broken);
    assertThrows(IllegalArgumentException.class, () -> MetamodelIndex.of(metamodels));
  }

  @Test
  void rejectsTypesThatAreMissingInTheIndexedCopyOfTheirMetamodel() {
    String libraryUri = "http://vitruv.tools/test/library";
    EPackage oldLibrary = TestMetamodels.createPackage("library", libraryUri);
    EPackage newLibrary = TestMetamodels.createPackage("library", libraryUri);
    EClass added = TestMetamodels.createClass(newLibrary, "Added", false);

    EPackage referring = TestMetamodels.createPackage("referring", "http://vitruv.tools/test/ref");
    EClass owner = TestMetamodels.createClass(referring, "Owner", false);
    TestMetamodels.createReference(owner, "added", added, false, false);
    EPackage extending = TestMetamodels.createPackage("extending", "http://vitruv.tools/test/ext");
    TestMetamodels.createClass(extending, "Extension", false, added);

    List<EPackage> withReference = List.of(oldLibrary, referring);
    List<EPackage> withSupertype = List.of(oldLibrary, extending);
    assertThrows(IllegalArgumentException.class, () -> MetamodelIndex.of(withReference));
    assertThrows(IllegalArgumentException.class, () -> MetamodelIndex.of(withSupertype));
    assertTrue(MetamodelIndex.of(List.of(newLibrary, referring)).contains(id(added)));
  }
}
