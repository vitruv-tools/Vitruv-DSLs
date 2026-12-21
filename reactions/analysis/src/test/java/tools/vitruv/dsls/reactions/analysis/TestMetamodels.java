package tools.vitruv.dsls.reactions.analysis;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;

/**
 * Metamodels for the tests, with multiple inheritance, abstract classes, an interface, a
 * subpackage, and references and opposites across metamodels.
 *
 * <pre>
 * persons                                   families
 *   abstract NamedElement { name }            FamilyRegister { families: Family[*] containment }
 *   Person extends NamedElement {             Family extends persons::NamedElement {
 *     nicknames[*]                              members: Member[*] containment, opposite family
 *     roles: families::Member[*],               father: Member[0..1]
 *       opposite Member.person                }
 *   }                                         Member {
 *   Male extends Person                         firstName
 *   Female extends Person                       family: Family[0..1], opposite members
 *   Company extends NamedElement                person: persons::Person[0..1], opposite roles
 *   PersonRegister {                          }
 *     persons: Person[*] containment
 *     owner: Person[0..1]                   generic
 *   }                                         Folder { items: EObject[*] containment }
 *   contacts (subpackage)
 *     interface Contact { email }
 *     Employee extends Person, Contact
 * </pre>
 */
final class TestMetamodels {
  static final String PERSONS_URI = "http://vitruv.tools/analysis/test/persons";
  static final String CONTACTS_URI = PERSONS_URI + "/contacts";
  static final String FAMILIES_URI = "http://vitruv.tools/analysis/test/families";
  static final String GENERIC_URI = "http://vitruv.tools/analysis/test/generic";

  static final EPackage PERSONS = createPackage("persons", PERSONS_URI);
  static final EPackage CONTACTS = createPackage("contacts", CONTACTS_URI);
  static final EPackage FAMILIES = createPackage("families", FAMILIES_URI);
  static final EPackage GENERIC = createPackage("generic", GENERIC_URI);

  static final EClass NAMED_ELEMENT = createClass(PERSONS, "NamedElement", true);
  static final EClass PERSON = createClass(PERSONS, "Person", false, NAMED_ELEMENT);
  static final EClass MALE = createClass(PERSONS, "Male", false, PERSON);
  static final EClass FEMALE = createClass(PERSONS, "Female", false, PERSON);
  static final EClass COMPANY = createClass(PERSONS, "Company", false, NAMED_ELEMENT);
  static final EClass PERSON_REGISTER = createClass(PERSONS, "PersonRegister", false);
  static final EClass CONTACT = createInterface(CONTACTS, "Contact");
  static final EClass EMPLOYEE = createClass(CONTACTS, "Employee", false, PERSON, CONTACT);
  static final EClass FAMILY_REGISTER = createClass(FAMILIES, "FamilyRegister", false);
  static final EClass FAMILY = createClass(FAMILIES, "Family", false, NAMED_ELEMENT);
  static final EClass MEMBER = createClass(FAMILIES, "Member", false);
  static final EClass FOLDER = createClass(GENERIC, "Folder", false);

  static final EAttribute NAME = createAttribute(NAMED_ELEMENT, "name", false);
  static final EAttribute NICKNAMES = createAttribute(PERSON, "nicknames", true);
  static final EAttribute EMAIL = createAttribute(CONTACT, "email", false);
  static final EAttribute FIRST_NAME = createAttribute(MEMBER, "firstName", false);

  static final EReference ROLES = createReference(PERSON, "roles", MEMBER, true, false);
  static final EReference PERSONS_OF_REGISTER =
      createReference(PERSON_REGISTER, "persons", PERSON, true, true);
  static final EReference OWNER = createReference(PERSON_REGISTER, "owner", PERSON, false, false);
  static final EReference FAMILIES_OF_REGISTER =
      createReference(FAMILY_REGISTER, "families", FAMILY, true, true);
  static final EReference MEMBERS = createReference(FAMILY, "members", MEMBER, true, true);
  static final EReference FATHER = createReference(FAMILY, "father", MEMBER, false, false);
  static final EReference FAMILY_OF_MEMBER =
      createReference(MEMBER, "family", FAMILY, false, false);
  static final EReference PERSON_OF_MEMBER =
      createReference(MEMBER, "person", PERSON, false, false);
  static final EReference ITEMS =
      createReference(FOLDER, "items", EcorePackage.Literals.EOBJECT, true, true);

  static {
    PERSONS.getESubpackages().add(CONTACTS);
    makeOpposites(MEMBERS, FAMILY_OF_MEMBER);
    makeOpposites(ROLES, PERSON_OF_MEMBER);
  }

  private TestMetamodels() {}

  static MetaclassId id(EClass eClass) {
    return MetaclassId.of(eClass);
  }

  static FeatureId id(EStructuralFeature feature) {
    return FeatureId.of(feature);
  }

  static EPackage createPackage(String name, String nsUri) {
    EPackage ePackage = EcoreFactory.eINSTANCE.createEPackage();
    ePackage.setName(name);
    ePackage.setNsPrefix(name);
    ePackage.setNsURI(nsUri);
    return ePackage;
  }

  static EClass createClass(
      EPackage ePackage, String name, boolean isAbstract, EClass... supertypes) {
    EClass eClass = EcoreFactory.eINSTANCE.createEClass();
    eClass.setName(name);
    eClass.setAbstract(isAbstract);
    for (EClass supertype : supertypes) {
      eClass.getESuperTypes().add(supertype);
    }
    ePackage.getEClassifiers().add(eClass);
    return eClass;
  }

  private static EClass createInterface(EPackage ePackage, String name) {
    EClass eClass = createClass(ePackage, name, true);
    eClass.setInterface(true);
    return eClass;
  }

  private static EAttribute createAttribute(EClass owner, String name, boolean many) {
    EAttribute attribute = EcoreFactory.eINSTANCE.createEAttribute();
    attribute.setName(name);
    attribute.setEType(EcorePackage.Literals.ESTRING);
    attribute.setUpperBound(many ? -1 : 1);
    owner.getEStructuralFeatures().add(attribute);
    return attribute;
  }

  static EReference createReference(
      EClass owner, String name, EClass type, boolean many, boolean containment) {
    EReference reference = EcoreFactory.eINSTANCE.createEReference();
    reference.setName(name);
    reference.setEType(type);
    reference.setUpperBound(many ? -1 : 1);
    reference.setContainment(containment);
    owner.getEStructuralFeatures().add(reference);
    return reference;
  }

  private static void makeOpposites(EReference first, EReference second) {
    first.setEOpposite(second);
    second.setEOpposite(first);
  }
}
