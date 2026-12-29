package tools.vitruv.dsls.reactions.analysis;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.eclipse.emf.ecore.EAnnotation;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EModelElement;
import org.eclipse.emf.ecore.EStructuralFeature;

/**
 * The features whose values the generated code of a metamodel changes along with others. EMF has
 * no such features itself. Metamodels that were generated from a UML model, such as UML, have them
 * and declare them with annotations.
 *
 * <p>For example, {@code InterfaceRealization.contract} subsets {@code Dependency.supplier}, so
 * setting the contract also adds it to the suppliers.
 */
final class DependentFeatures {
  private static final String SUBSETS = "subsets";
  private static final String REDEFINES = "redefines";
  /** Contains copies of inherited features that a class changes, for example in their type. */
  private static final String DUPLICATES = "duplicates";

  private final Map<FeatureId, Set<FeatureId>> linked = new LinkedHashMap<>();
  private final Map<MetaclassId, Set<FeatureId>> calculated = new LinkedHashMap<>();

  DependentFeatures(MetamodelIndex index) {
    for (MetaclassId id : index.classes()) {
      EClass eClass = index.eClass(id);
      for (EStructuralFeature feature : eClass.getEStructuralFeatures()) {
        if (!feature.isVolatile()) {
          storedFeaturesIn(index, feature, SUBSETS, REDEFINES)
              .forEach(other -> link(FeatureId.of(feature), other));
        }
      }
      EAnnotation duplicates = eClass.getEAnnotation(DUPLICATES);
      if (duplicates != null) {
        duplicates.getContents().stream()
            .filter(EStructuralFeature.class::isInstance).map(EStructuralFeature.class::cast)
            .filter(EStructuralFeature::isVolatile)
            .flatMap(copy -> storedFeaturesIn(index, copy, REDEFINES))
            .forEach(feature -> addCalculated(index, id, feature));
      }
    }
  }

  /** Returns the features that can change if the feature changes, without the indirect ones. */
  Collection<FeatureId> linkedTo(FeatureId id) {
    return linked.getOrDefault(id, Set.of());
  }

  /**
   * Returns the inherited features whose values instances of the class calculate. Vitruvius can't
   * know that and records the values when it records the creation of the element.
   */
  Collection<FeatureId> calculatedBy(MetaclassId id) {
    return calculated.getOrDefault(id, Set.of());
  }

  private void link(FeatureId first, FeatureId second) {
    linked.computeIfAbsent(first, key -> new LinkedHashSet<>()).add(second);
    linked.computeIfAbsent(second, key -> new LinkedHashSet<>()).add(first);
  }

  private void addCalculated(MetamodelIndex index, MetaclassId id, FeatureId feature) {
    Stream.concat(Stream.of(id), index.subtypesOf(id).stream()).forEach(owner ->
        calculated.computeIfAbsent(owner, key -> new LinkedHashSet<>()).add(feature));
  }

  /** Returns the features in the annotations that have a value of their own. */
  private static Stream<FeatureId> storedFeaturesIn(
      MetamodelIndex index, EModelElement element, String... annotations) {
    return Stream.of(annotations)
        .map(element::getEAnnotation).filter(Objects::nonNull)
        .flatMap(annotation -> annotation.getReferences().stream())
        .filter(EStructuralFeature.class::isInstance).map(EStructuralFeature.class::cast)
        // a copy in a duplicates annotation has no class
        .filter(feature -> feature.getEContainingClass() != null && !feature.isVolatile())
        .filter(feature -> index.contains(MetaclassId.of(feature.getEContainingClass())))
        .map(FeatureId::of);
  }
}
