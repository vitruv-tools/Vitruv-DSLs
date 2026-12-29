package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

/**
 * Identifies a routine in a change propagation specification. A routine of an imported segment has
 * a different ID in each specification, because the routines it calls can be overridden there.
 *
 * @param specification the name of the reactions segment that the specification is generated for
 * @param segment the name of the reactions segment that contains the routine
 * @param name the name of the routine; with the path of the overridden segment if it overrides
 *     another one
 */
public record RoutineId(String specification, String segment, String name) {

  /**
   * Checks the parts of the ID.
   *
   * @param specification the name of the specification's segment, must not be {@code null}
   * @param segment the name of the routine's segment, must not be {@code null}
   * @param name the name of the routine, must not be {@code null}
   */
  public RoutineId {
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
