package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EStructuralFeature;

/**
 * An abstract change: a kind of change on instances of a class, and for feature changes on one
 * feature of them. Signatures describe both the changes a reaction is triggered by and the changes
 * a routine can make. {@link MetamodelIndex#matches(ChangeSignature, ChangeSignature)} decides
 * whether a change can trigger a reaction.
 *
 * <p>A signature stands for changes on instances of {@code eClass} and all its subclasses. For the
 * element kinds, the class is the class of the created, deleted or (as root) inserted or removed
 * element. For the feature kinds, it is the class of the element whose feature changes, so for
 * {@code after element C inserted in X[f]} it is {@code X}, not {@code C}.
 *
 * @param metamodel the namespace URI of the root package of the metamodel: the one of
 *     {@code eClass}, or the metamodel that bounds {@code ANY}
 * @param eClass the class, or {@code null} for {@code ANY}: every class of the metamodel. Only the
 *     element kinds can have {@code ANY}.
 * @param feature the changed feature for the feature kinds, {@code null} (none) for the element
 *     kinds
 * @param kind the kind of change
 */
public record ChangeSignature(
    String metamodel, MetaclassId eClass, FeatureId feature, ChangeKind kind) {

  /**
   * Checks that the parts of the signature fit together.
   *
   * @param metamodel the namespace URI of the metamodel, must not be {@code null}
   * @param eClass the class, or {@code null} for {@code ANY}
   * @param feature the feature, required exactly for the feature kinds
   * @param kind the kind of change, must not be {@code null}
   */
  public ChangeSignature {
    requireNonNull(metamodel, "metamodel");
    requireNonNull(kind, "kind");
    if (kind.isFeatureChange()) {
      if (feature == null) {
        throw new IllegalArgumentException(kind + " needs a feature");
      }
      if (eClass == null) {
        throw new IllegalArgumentException(kind + " needs a class, not ANY");
      }
    } else if (feature != null) {
      throw new IllegalArgumentException(kind + " can't have a feature");
    }
  }

  /**
   * Returns the signature of a change that creates, deletes, or inserts or removes as root an
   * element of the given class.
   *
   * @param kind one of the element kinds
   * @param eClass the class of the element
   * @return the signature
   */
  public static ChangeSignature ofElement(ChangeKind kind, EClass eClass) {
    requireNonNull(eClass, "eClass");
    return new ChangeSignature(Metamodels.rootNsUri(eClass), MetaclassId.of(eClass), null, kind);
  }

  /**
   * Returns the signature of a change of the given element kind on an element of any class of the
   * given metamodel, as for {@code after element created} without a type.
   *
   * @param kind one of the element kinds
   * @param metamodel the namespace URI of the metamodel's root package
   * @return the signature
   */
  public static ChangeSignature ofAnyElement(ChangeKind kind, String metamodel) {
    return new ChangeSignature(metamodel, null, null, kind);
  }

  /**
   * Returns the signature of a change of the given feature on elements of the class that declares
   * it.
   *
   * @param kind one of the feature kinds that is possible for the feature: an attribute kind for an
   *     attribute, a reference kind for a reference; replacing for a single-valued feature,
   *     inserting or removing for a many-valued one
   * @param feature the changed feature
   * @return the signature
   */
  public static ChangeSignature ofFeature(ChangeKind kind, EStructuralFeature feature) {
    requireNonNull(feature, "feature");
    return ofFeature(kind, feature.getEContainingClass(), feature);
  }

  /**
   * Returns the signature of a change of the given feature on elements of the given class.
   *
   * @param kind one of the feature kinds that is possible for the feature: an attribute kind for an
   *     attribute, a reference kind for a reference; replacing for a single-valued feature,
   *     inserting or removing for a many-valued one
   * @param eClass the class of the changed element; it must have the feature
   * @param feature the changed feature
   * @return the signature
   */
  public static ChangeSignature ofFeature(
      ChangeKind kind, EClass eClass, EStructuralFeature feature) {
    requireNonNull(kind, "kind");
    requireNonNull(eClass, "eClass");
    requireNonNull(feature, "feature");
    if (kind.isFeatureChange() && !kind.fits(feature)) {
      throw new IllegalArgumentException(
          kind + " doesn't fit the " + (feature.isMany() ? "many-valued " : "single-valued ")
              + (feature instanceof EAttribute ? "attribute " : "reference ")
              + feature.getName());
    }
    FeatureId featureId = FeatureId.of(feature);
    boolean hasFeature = eClass.getEAllStructuralFeatures().stream()
        .anyMatch(classFeature -> FeatureId.of(classFeature).equals(featureId));
    if (!hasFeature) {
      throw new IllegalArgumentException(
          "class " + eClass.getName() + " has no feature " + featureId);
    }
    return new ChangeSignature(
        Metamodels.rootNsUri(eClass), MetaclassId.of(eClass), featureId, kind);
  }

  /**
   * Returns whether the signature stands for every class of its metamodel.
   *
   * @return {@code true} if the class is {@code ANY}
   */
  public boolean isAnyClass() {
    return eClass == null;
  }

  /**
   * Returns whether the signature changes a feature.
   *
   * @return {@code true} for the feature kinds
   */
  public boolean hasFeature() {
    return feature != null;
  }

  /**
   * Returns the signature in the form {@code KIND(class)}, {@code KIND(class, feature)} or
   * {@code KIND(ANY of metamodel)}.
   *
   * @return the signature as text
   */
  @Override
  public String toString() {
    String target = isAnyClass() ? "ANY of " + metamodel : eClass.toString();
    return kind + "(" + target + (hasFeature() ? ", " + feature : "") + ")";
  }
}
