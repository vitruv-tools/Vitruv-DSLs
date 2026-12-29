package tools.vitruv.dsls.reactions.analysis;

import com.google.common.collect.ImmutableSet;
import java.util.Set;

/**
 * The parts of the metamodels that the code of a reaction or routine refers to or reads, including
 * the routines it calls.
 *
 * <p>What a utility method reads isn't part of it. The method can only read what it can reach, and
 * the {@link Fallback} for its call assumes changes of all of that.
 *
 * @param classes the classes that the code names, for example in a match block, as the type of a
 *     parameter or in a type check
 * @param features the features that the code reads. Finding the container or the contents of an
 *     element counts as reading the containment references that are possible there, and
 *     {@code eGet} with a feature that isn't a constant as reading every feature of the element.
 */
public record ReadFootprint(Set<MetaclassId> classes, Set<FeatureId> features) {

  /**
   * Creates a footprint with copies of the given sets.
   *
   * @param classes the classes, must not be {@code null}
   * @param features the features, must not be {@code null}
   */
  public ReadFootprint {
    classes = ImmutableSet.copyOf(classes);
    features = ImmutableSet.copyOf(features);
  }
}
