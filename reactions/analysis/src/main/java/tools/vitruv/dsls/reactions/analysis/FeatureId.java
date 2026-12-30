package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

import org.eclipse.emf.ecore.EStructuralFeature;

/**
 * Identifies a feature by the class that declares it and its name. An inherited feature has the ID
 * of its declaring class, so {@code Person[name]} and {@code Family[name]} are the same feature if
 * both inherit {@code name} from {@code NamedElement}.
 *
 * @param declaringClass the class that declares the feature
 * @param name the name of the feature
 */
public record FeatureId(MetaclassId declaringClass, String name) {

  /**
   * Checks the parts of the ID.
   *
   * @param declaringClass the class that declares the feature, must not be {@code null}
   * @param name the name of the feature, must not be {@code null}
   */
  public FeatureId {
    requireNonNull(declaringClass, "declaringClass");
    requireNonNull(name, "name");
  }

  /**
   * Returns the ID of the given feature.
   *
   * @param feature the feature, must be contained in a class
   * @return the ID of the feature
   */
  public static FeatureId of(EStructuralFeature feature) {
    requireNonNull(feature, "feature");
    if (feature.getEContainingClass() == null) {
      throw new IllegalArgumentException(
          "feature " + feature.getName() + " is not contained in a class");
    }
    return new FeatureId(MetaclassId.of(feature.getEContainingClass()), feature.getName());
  }

  /**
   * Returns the ID in the form {@code nsURI#Class.feature}.
   *
   * @return the ID as text
   */
  @Override
  public String toString() {
    return declaringClass + "." + name;
  }
}
