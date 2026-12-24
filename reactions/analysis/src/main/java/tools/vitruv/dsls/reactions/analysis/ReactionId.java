package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

/**
 * Identifies a reaction in a change propagation specification. A reaction that is imported by
 * other segments runs in the specification of each of them, where it can call other routines, so
 * it has a different ID in each specification.
 *
 * @param specification the name of the reactions segment that the specification is generated for
 * @param segment the name of the reactions segment that contains the reaction
 * @param name the name of the reaction; {@code overriddenSegment::name} if it overrides another one
 */
public record ReactionId(String specification, String segment, String name) {

  /**
   * Checks the parts of the ID.
   *
   * @param specification the name of the specification's segment, must not be {@code null}
   * @param segment the name of the reaction's segment, must not be {@code null}
   * @param name the name of the reaction, must not be {@code null}
   */
  public ReactionId {
    requireNonNull(specification, "specification");
    requireNonNull(segment, "segment");
    requireNonNull(name, "name");
  }

  /**
   * Returns the ID in the form {@code segment.name}, and the specification if it differs from the
   * segment.
   *
   * @return the ID as text
   */
  @Override
  public String toString() {
    return segment + "." + name
        + (specification.equals(segment) ? "" : " in " + specification);
  }
}
