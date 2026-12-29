package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofElement;
import static tools.vitruv.dsls.reactions.analysis.ChangeSignature.ofFeature;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.id;

import java.util.List;
import java.util.Set;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.impl.EFactoryImpl;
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

  @Test
  void createdElementHasTheValuesThatItsFactorySets() {
    var ecore = TestMetamodels.createPackage("ids", "http://vitruv.tools/analysis/test/ids");
    var part = TestMetamodels.createClass(ecore, "Part", false);
    var id = TestMetamodels.createAttribute(part, "id", false);
    TestMetamodels.createAttribute(part, "label", false);
    var whole = TestMetamodels.createClass(ecore, "Whole", false, part);
    var parts = TestMetamodels.createReference(whole, "parts", part, true, true);
    ecore.setEFactoryInstance(new EFactoryImpl() {
      @Override
      public EObject create(EClass eClass) {
        EObject created = super.create(eClass);
        created.eSet(id, "generated");
        if (eClass == whole) {
          created.eSet(parts, List.of(create(part)));
        }
        return created;
      }
    });
    WriteEffects withFactory = new WriteEffects(MetamodelIndex.of(List.of(ecore)));
    assertEquals(
        Set.of(ofElement(ChangeKind.CREATED, part),
            ofFeature(ChangeKind.ATTRIBUTE_REPLACED, id)),
        withFactory.creating(Set.of(id(part))));
    assertEquals(
        Set.of(ofElement(ChangeKind.CREATED, whole),
            ofFeature(ChangeKind.ATTRIBUTE_REPLACED, whole, id),
            ofFeature(ChangeKind.INSERTED_IN, parts),
            ofFeature(ChangeKind.REMOVED_FROM, parts),
            ofElement(ChangeKind.CREATED, part),
            ofFeature(ChangeKind.ATTRIBUTE_REPLACED, id)),
        withFactory.creating(Set.of(id(whole))));
  }

  @Test
  void factoryThatFailsCanSetEveryFeature() {
    var ecore = TestMetamodels.createPackage("broken", "http://vitruv.tools/analysis/test/broken");
    var part = TestMetamodels.createClass(ecore, "Part", false);
    TestMetamodels.createAttribute(part, "id", false);
    ecore.setEFactoryInstance(new EFactoryImpl() {
      @Override
      public EObject create(EClass eClass) {
        throw new IllegalStateException("the metamodel is not set up");
      }
    });
    MetamodelIndex index = MetamodelIndex.of(List.of(ecore));
    assertEquals(index.signaturesOf(id(part)),
        new WriteEffects(index).creating(Set.of(id(part))));
  }

  @Test
  void createdElementHasTheValuesThatItsClassCalculates() {
    // like EnumerationLiteral in UML, whose classifier is the enumeration that contains it
    var ecore = TestMetamodels.createPackage("copies", "http://vitruv.tools/analysis/test/copies");
    var instance = TestMetamodels.createClass(ecore, "Instance", false);
    var classifier =
        TestMetamodels.createReference(instance, "classifier", instance, true, false);
    var copy = EcoreFactory.eINSTANCE.createEReference();
    copy.setName("classifier");
    copy.setVolatile(true);
    annotate(copy, "redefines", classifier);
    var duplicates = EcoreFactory.eINSTANCE.createEAnnotation();
    duplicates.setSource("duplicates");
    duplicates.getContents().add(copy);
    var literal = TestMetamodels.createClass(ecore, "Literal", false, instance);
    literal.getEAnnotations().add(duplicates);
    var special = TestMetamodels.createClass(ecore, "SpecialLiteral", false, literal);
    WriteEffects withCopy = new WriteEffects(MetamodelIndex.of(List.of(ecore)));
    assertEquals(Set.of(ofElement(ChangeKind.CREATED, instance)),
        withCopy.creating(Set.of(id(instance))));
    assertEquals(
        Set.of(ofElement(ChangeKind.CREATED, special),
            ofFeature(ChangeKind.INSERTED_IN, special, classifier),
            ofFeature(ChangeKind.REMOVED_FROM, special, classifier)),
        withCopy.creating(Set.of(id(special))));
  }

  @Test
  void featuresThatSubsetOrRedefineEachOtherChangeTogether() {
    // like Dependency.supplier, InterfaceRealization.contract and ComponentRealization in UML
    var ecore = TestMetamodels.createPackage("links", "http://vitruv.tools/analysis/test/links");
    var target = TestMetamodels.createClass(ecore, "Target", false);
    var dependency = TestMetamodels.createClass(ecore, "Dependency", false);
    var supplier = TestMetamodels.createReference(dependency, "supplier", target, true, false);
    var realization = TestMetamodels.createClass(ecore, "Realization", false, dependency);
    var contract = TestMetamodels.createReference(realization, "contract", target, false, false);
    annotate(contract, "subsets", supplier);
    var usage = TestMetamodels.createClass(ecore, "Usage", false, dependency);
    var used = TestMetamodels.createReference(usage, "used", target, false, false);
    annotate(used, "redefines", supplier);
    var client = TestMetamodels.createReference(dependency, "client", target, true, false);
    WriteEffects withLinks = new WriteEffects(MetamodelIndex.of(List.of(ecore)));
    assertEquals(
        Set.of(ofFeature(ChangeKind.INSERTED_IN, client),
            ofFeature(ChangeKind.REMOVED_FROM, client)),
        withLinks.writing(
            id(client), Set.of(id(dependency)), Set.of(id(target)), false));
    // the supplier changes on a realization, so it can't change what a usage uses
    assertEquals(
        Set.of(ofFeature(ChangeKind.REPLACED_AT, contract),
            ofFeature(ChangeKind.INSERTED_IN, realization, supplier),
            ofFeature(ChangeKind.REMOVED_FROM, realization, supplier)),
        withLinks.writing(
            id(contract), Set.of(id(realization)), Set.of(id(target)), true));
    assertEquals(
        Set.of(ofFeature(ChangeKind.INSERTED_IN, supplier),
            ofFeature(ChangeKind.REMOVED_FROM, supplier),
            ofFeature(ChangeKind.REPLACED_AT, contract),
            ofFeature(ChangeKind.REPLACED_AT, used),
            ofFeature(ChangeKind.INSERTED_IN, realization, supplier),
            ofFeature(ChangeKind.REMOVED_FROM, realization, supplier),
            ofFeature(ChangeKind.INSERTED_IN, usage, supplier),
            ofFeature(ChangeKind.REMOVED_FROM, usage, supplier)),
        withLinks.writing(
            id(supplier), Set.of(id(dependency)), Set.of(id(target)), false));
  }

  @Test
  void leavingAContainerChangesTheFeaturesThatDependOnTheContainment() {
    var ecore = TestMetamodels.createPackage("rules", "http://vitruv.tools/analysis/test/rules");
    var rule = TestMetamodels.createClass(ecore, "Rule", false);
    var space = TestMetamodels.createClass(ecore, "Space", false);
    var owned = TestMetamodels.createReference(space, "ownedRule", rule, true, true);
    var behavior = TestMetamodels.createClass(ecore, "Behavior", false, space);
    var precondition =
        TestMetamodels.createReference(behavior, "precondition", rule, true, false);
    annotate(precondition, "subsets", owned);
    WriteEffects withLinks = new WriteEffects(MetamodelIndex.of(List.of(ecore)));
    assertTrue(withLinks.removing(Set.of(id(rule)))
        .contains(ofFeature(ChangeKind.REMOVED_FROM, precondition)));
    assertTrue(withLinks.insertingAsRoot(Set.of(id(rule)))
        .contains(ofFeature(ChangeKind.REMOVED_FROM, precondition)));
    // a new precondition is moved to the behavior that it belongs to
    assertTrue(withLinks.writing(
            id(precondition), Set.of(id(behavior)), Set.of(id(rule)), false)
        .containsAll(Set.of(ofFeature(ChangeKind.INSERTED_IN, behavior, owned),
            ofFeature(ChangeKind.REMOVED_FROM, owned),
            ofElement(ChangeKind.REMOVED_AS_ROOT, rule))));
  }

  @Test
  void writingVolatileFeatureCanChangeEverythingTheElementReaches() {
    var ecore = TestMetamodels.createPackage("bounds", "http://vitruv.tools/analysis/test/bounds");
    var value = TestMetamodels.createClass(ecore, "Value", false);
    var element = TestMetamodels.createClass(ecore, "Element", false);
    TestMetamodels.createReference(element, "lowerValue", value, false, true);
    var lower = TestMetamodels.createAttribute(element, "lower", false);
    lower.setVolatile(true);
    var elements = TestMetamodels.createReference(element, "general", element, true, false);
    elements.setVolatile(true);
    WriteEffects withVolatile = new WriteEffects(MetamodelIndex.of(List.of(ecore)));
    Set<ChangeSignature> anything = withVolatile.changingAnythingFrom(Set.of(id(element)));
    assertTrue(anything.contains(ofElement(ChangeKind.CREATED, value)));
    assertEquals(anything, withVolatile.writing(id(lower), Set.of(id(element)), Set.of(), true));
    // the collection can be the value of the volatile reference
    assertTrue(withVolatile.changingAnyCollectionOf(Set.of(id(element)), false)
        .containsAll(anything));
  }

  private static void annotate(EReference reference, String source, EReference other) {
    var annotation = EcoreFactory.eINSTANCE.createEAnnotation();
    annotation.setSource(source);
    annotation.getReferences().add(other);
    reference.getEAnnotations().add(annotation);
  }
}
