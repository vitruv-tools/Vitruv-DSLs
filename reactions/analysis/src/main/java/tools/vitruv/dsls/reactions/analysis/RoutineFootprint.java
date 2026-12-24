package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

/**
 * Everything the impact analysis knows about a routine in a change propagation specification.
 *
 * @param id the routine
 * @param line the line of the routine in the Reactions file, or 0 if it wasn't parsed from a file
 * @param reads what the routine reads, including the routines it calls
 * @param writes what the routine changes, including the routines it calls
 */
public record RoutineFootprint(
    RoutineId id, int line, ReadFootprint reads, WriteFootprint writes) {

  /**
   * Creates a footprint.
   *
   * @param id the routine, must not be {@code null}
   * @param line the line, or 0 if it is unknown
   * @param reads what the routine reads, must not be {@code null}
   * @param writes what the routine changes, must not be {@code null}
   */
  public RoutineFootprint {
    requireNonNull(id, "id");
    requireNonNull(reads, "reads");
    requireNonNull(writes, "writes");
  }
}
