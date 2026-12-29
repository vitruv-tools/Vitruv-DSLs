package tools.vitruv.dsls.reactions.analysis;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Function;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.xtext.common.types.JvmMember;
import org.eclipse.xtext.common.types.JvmOperation;
import org.eclipse.xtext.common.types.JvmType;
import org.eclipse.xtext.common.types.JvmTypeReference;
import org.eclipse.xtext.xbase.XAbstractFeatureCall;
import org.eclipse.xtext.xbase.XExpression;
import org.eclipse.xtext.xbase.XTypeLiteral;
import tools.vitruv.dsls.common.elements.MetaclassEAttributeReference;
import tools.vitruv.dsls.common.elements.MetaclassEReferenceReference;
import tools.vitruv.dsls.common.elements.MetaclassFeatureReference;
import tools.vitruv.dsls.common.elements.MetaclassReference;
import tools.vitruv.dsls.reactions.language.inputTypes.InputTypesPackage;

/** Collects the classes and features that the code of one routine or reaction reads. */
final class ReadAnalyzer {
  private final MetamodelIndex index;
  private final GeneratedApi api;
  private final Function<XExpression, Set<MetaclassId>> classesIn;

  private final Set<MetaclassId> classes = new LinkedHashSet<>();
  private final Set<FeatureId> features = new LinkedHashSet<>();

  /**
   * Creates an analyzer.
   *
   * @param index the metamodels
   * @param api the generated code of the metamodels
   * @param classesIn returns the classes of the model elements that an expression can result in
   */
  ReadAnalyzer(MetamodelIndex index, GeneratedApi api,
      Function<XExpression, Set<MetaclassId>> classesIn) {
    this.index = index;
    this.api = api;
    this.classesIn = classesIn;
  }

  ReadFootprint footprint() {
    return new ReadFootprint(classes, features);
  }

  /** Adds what the element of the code reads itself, without the elements it contains. */
  void add(EObject element) {
    switch (element) {
      case MetaclassReference reference -> addReference(reference);
      case JvmTypeReference reference -> addType(reference.getType());
      case XTypeLiteral literal -> addType(literal.getType());
      case XAbstractFeatureCall call when !call.isPackageFragment() -> addCall(call);
      default -> {}
    }
  }

  private void addReference(MetaclassReference reference) {
    // routines can also have parameters such as String, which look like classes of a metamodel
    if (reference.getMetaclass() instanceof EClass eClass
        && !InputTypesPackage.eNS_URI.equals(eClass.getEPackage().getNsURI())) {
      classes.add(MetaclassId.of(References.classOf(reference, index)));
    }
    EStructuralFeature feature = switch (reference) {
      case MetaclassFeatureReference any -> any.getFeature();
      case MetaclassEAttributeReference attribute -> attribute.getFeature();
      case MetaclassEReferenceReference eReference -> eReference.getFeature();
      default -> null;
    };
    if (feature != null) {
      features.add(FeatureId.of(feature));
    }
  }

  private void addType(JvmType type) {
    if (type != null) {
      classes.addAll(api.classesOf(type.getQualifiedName()));
    }
  }

  private void addCall(XAbstractFeatureCall call) {
    if (call.getFeature() instanceof JvmType type) {
      addType(type);
    } else if (call.getFeature() instanceof JvmMember member) {
      features.addAll(api.featuresOfConstant(member));
      classes.addAll(api.classesOfConstant(member));
      if (member instanceof JvmOperation operation) {
        api.accessOf(operation).filter(access -> !access.isWrite())
            .ifPresent(access -> features.add(access.feature()));
        if (KnownLibraries.isReadOnly(operation)) {
          addReflectiveCall(call, operation);
        }
      }
    }
  }

  private void addReflectiveCall(XAbstractFeatureCall call, JvmOperation operation) {
    switch (operation.getSimpleName()) {
      case "eContainer", "eContainingFeature", "eContainmentFeature" -> classesOf(call)
          .forEach(id -> features.addAll(index.containmentsThatCanHold(id)));
      case "eContents" -> addReferences(classesOf(call), true);
      case "eAllContents", "getAllContents" -> {
        Set<MetaclassId> elements = classesOf(call);
        addReferences(elements, true);
        elements.forEach(id -> addReferences(index.containmentClosureOf(id), true));
      }
      case "eCrossReferences" -> addReferences(classesOf(call), false);
      case "eGet", "eIsSet" -> {
        if (api.featuresOf(call.getActualArguments().get(0)).isEmpty()) {
          for (EClass eClass : allClassesOf(classesOf(call))) {
            eClass.getEAllStructuralFeatures()
                .forEach(feature -> features.add(FeatureId.of(feature)));
          }
        }
      }
      default -> {}
    }
  }

  private Set<MetaclassId> classesOf(XAbstractFeatureCall call) {
    return classesIn.apply(call.getActualReceiver());
  }

  private void addReferences(Collection<MetaclassId> ids, boolean containments) {
    for (EClass eClass : allClassesOf(ids)) {
      for (EReference reference : eClass.getEAllReferences()) {
        if (reference.isContainment() == containments) {
          features.add(FeatureId.of(reference));
        }
      }
    }
  }

  /** Returns the classes and their subclasses. */
  private Set<EClass> allClassesOf(Collection<MetaclassId> ids) {
    Set<EClass> result = new LinkedHashSet<>();
    for (MetaclassId id : ids) {
      result.add(index.eClass(id));
      index.subtypesOf(id).forEach(subtype -> result.add(index.eClass(subtype)));
    }
    return result;
  }
}
