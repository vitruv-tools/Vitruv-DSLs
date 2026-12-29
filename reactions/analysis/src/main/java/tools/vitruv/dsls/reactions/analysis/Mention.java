package tools.vitruv.dsls.reactions.analysis;

import com.google.common.collect.ImmutableSet;
import java.util.List;
import java.util.Set;

/**
 * Where the footprint of a reaction or routine contains a class or feature.
 *
 * @param places the parts of the footprint that contain it, without the fallbacks
 * @param fallbacks the places in the code that may read or change it, because the analysis can't
 *     see what they do
 */
public record Mention(Set<Place> places, List<Fallback> fallbacks) {

  /** A part of a footprint. */
  public enum Place {
    /** The trigger of the reaction. */
    TRIGGER,
    /** The code refers to the class or reads the feature. */
    READ,
    /** The code changes instances of the class or the feature. */
    WRITE
  }

  /**
   * Creates a mention with copies of the given collections.
   *
   * @param places the parts of the footprint, must not be {@code null}
   * @param fallbacks the fallbacks, must not be {@code null}
   */
  public Mention {
    places = ImmutableSet.copyOf(places);
    fallbacks = List.copyOf(fallbacks);
  }

  /**
   * Returns whether the class or feature is mentioned without a fallback.
   *
   * @return {@code true} if there is a place that mentions it
   */
  public boolean isCertain() {
    return !places.isEmpty();
  }

  boolean isEmpty() {
    return places.isEmpty() && fallbacks.isEmpty();
  }
}
