package tools.vitruv.dsls.reactions.analysis;

import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.createClass;
import static tools.vitruv.dsls.reactions.analysis.TestMetamodels.createPackage;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;

/**
 * Reactions that keep the names in three metamodels consistent, given by their footprints.
 *
 * <pre>
 * Person.name -> NameChanged -> Member.firstName -> MemberRenamed -> Class.name
 *                            -> Family.lastName  -> FamilyRenamed -> Person.name
 * Class.name -> ClassRenamed -> Person.name
 * </pre>
 */
final class ExampleNetwork {
  static final EPackage PERSONS = createPackage("persons", "http://vitruv.tools/example/persons");
  static final EPackage FAMILIES =
      createPackage("families", "http://vitruv.tools/example/families");
  static final EPackage UML = createPackage("uml", "http://vitruv.tools/example/uml");

  static final EClass PERSON = createClass(PERSONS, "Person", true);
  static final EClass MALE = createClass(PERSONS, "Male", false, PERSON);
  static final EClass FEMALE = createClass(PERSONS, "Female", false, PERSON);
  static final EClass FAMILY = createClass(FAMILIES, "Family", false);
  static final EClass MEMBER = createClass(FAMILIES, "Member", false);
  static final EClass CLASS = createClass(UML, "Class", false);

  static final EAttribute PERSON_NAME = createAttribute(PERSON, "name");
  static final EAttribute LAST_NAME = createAttribute(FAMILY, "lastName");
  static final EAttribute FIRST_NAME = createAttribute(MEMBER, "firstName");
  static final EAttribute CLASS_NAME = createAttribute(CLASS, "name");

  static final ChangeSignature PERSON_RENAMED = replaced(PERSON_NAME);
  static final ChangeSignature FAMILY_RENAMED = replaced(LAST_NAME);
  static final ChangeSignature MEMBER_RENAMED = replaced(FIRST_NAME);
  static final ChangeSignature CLASS_RENAMED = replaced(CLASS_NAME);

  static final ReactionFootprint ON_PERSON = reaction("personsToFamilies", "NameChanged")
      .on(PERSON_RENAMED).making(MEMBER_RENAMED, FAMILY_RENAMED).build();
  static final ReactionFootprint ON_MEMBER = reaction("familiesToUml", "MemberRenamed")
      .on(MEMBER_RENAMED).making(CLASS_RENAMED).build();
  static final ReactionFootprint ON_FAMILY = reaction("familiesToPersons", "FamilyRenamed")
      .on(FAMILY_RENAMED).making(PERSON_RENAMED).build();
  static final ReactionFootprint ON_CLASS = reaction("umlToPersons", "ClassRenamed")
      .on(CLASS_RENAMED).making(PERSON_RENAMED).build();

  static final List<ReactionFootprint> ALL = List.of(ON_PERSON, ON_MEMBER, ON_FAMILY, ON_CLASS);

  static final MetamodelIndex INDEX = MetamodelIndex.of(List.of(PERSONS, FAMILIES, UML));

  private ExampleNetwork() {}

  static ChangeSignature replaced(EAttribute attribute) {
    return ChangeSignature.ofFeature(ChangeKind.ATTRIBUTE_REPLACED, attribute);
  }

  static ChangeSignature created(EClass eClass) {
    return ChangeSignature.ofElement(ChangeKind.CREATED, eClass);
  }

  static ImpactAnalysis analysisOf(ReactionFootprint... reactions) {
    return new ImpactAnalysis(INDEX, new Footprints(List.of(reactions), List.of()));
  }

  static Fallback fallback(ChangeSignature... changes) {
    return new Fallback("test", 7, "helper(x)", Fallback.Reason.UNKNOWN_CODE, Set.of(changes));
  }

  static Builder reaction(String segment, String name) {
    return new Builder(new ReactionId(segment, segment, name));
  }

  private static EAttribute createAttribute(EClass owner, String name) {
    EAttribute attribute = EcoreFactory.eINSTANCE.createEAttribute();
    attribute.setName(name);
    attribute.setEType(EcorePackage.Literals.ESTRING);
    owner.getEStructuralFeatures().add(attribute);
    return attribute;
  }

  /** Builds a footprint of a reaction. */
  static final class Builder {
    private final ReactionId id;
    private final List<ChangeSignature> triggers = new ArrayList<>();
    private final Set<ChangeKind> untypedKinds = EnumSet.noneOf(ChangeKind.class);
    private final Set<TriggerImprecision> checks = EnumSet.noneOf(TriggerImprecision.class);
    private final List<ChangeSignature> writes = new ArrayList<>();
    private final List<Fallback> fallbacks = new ArrayList<>();
    private final List<MetaclassId> readClasses = new ArrayList<>();
    private final List<FeatureId> readFeatures = new ArrayList<>();

    private Builder(ReactionId id) {
      this.id = id;
    }

    Builder on(ChangeSignature... changes) {
      triggers.addAll(List.of(changes));
      return this;
    }

    /** Adds a trigger without a type, for one source metamodel. */
    Builder onAny(ChangeKind kind, EPackage source) {
      triggers.add(ChangeSignature.ofAnyElement(kind, source.getNsURI()));
      untypedKinds.add(kind);
      return this;
    }

    Builder withPrecondition() {
      checks.add(TriggerImprecision.PRECONDITION);
      return this;
    }

    Builder making(ChangeSignature... changes) {
      writes.addAll(List.of(changes));
      return this;
    }

    Builder assuming(Fallback... places) {
      fallbacks.addAll(List.of(places));
      return this;
    }

    Builder reading(EClass... classes) {
      Arrays.stream(classes).map(MetaclassId::of).forEach(readClasses::add);
      return this;
    }

    Builder reading(EAttribute... features) {
      Arrays.stream(features).map(FeatureId::of).forEach(readFeatures::add);
      return this;
    }

    ReactionFootprint build() {
      return new ReactionFootprint(id, 1, Set.copyOf(triggers), untypedKinds, checks,
          new ReadFootprint(Set.copyOf(readClasses), Set.copyOf(readFeatures)),
          new WriteFootprint(new LinkedHashSet<>(writes), Set.of(), fallbacks));
    }
  }
}
