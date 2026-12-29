package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

/**
 * A change of the correspondences between model elements. Correspondences aren't part of a model,
 * so changing them can't trigger a reaction and has no {@link ChangeSignature}.
 *
 * @param kind whether correspondences are added or removed
 * @param tag the tag of the correspondences, the empty string if they are added without one;
 *     {@code null} if the tag isn't a constant, or if correspondences are removed whatever their
 *     tag is
 */
public record CorrespondenceChange(Kind kind, String tag) {

  /** What happens to the correspondences. */
  public enum Kind {
    /** {@code addCorrespondenceBetween}. */
    ADDED,
    /** {@code removeCorrespondenceBetween}. */
    REMOVED
  }

  /**
   * Creates a correspondence change.
   *
   * @param kind whether correspondences are added or removed, must not be {@code null}
   * @param tag the tag, or {@code null} if it can be any tag
   */
  public CorrespondenceChange {
    requireNonNull(kind, "kind");
  }
}
