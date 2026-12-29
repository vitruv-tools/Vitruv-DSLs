package tools.vitruv.dsls.reactions.analysis;

import java.util.List;

/**
 * The footprints of all reactions and routines of a V-SUM. They don't refer to the parsed
 * Reactions, so they can be stored and analyzed without them.
 *
 * @param reactions the footprints of the reactions of all change propagation specifications
 * @param routines the footprints of the routines of all change propagation specifications
 */
public record Footprints(List<ReactionFootprint> reactions, List<RoutineFootprint> routines) {

  /**
   * Creates the footprints with copies of the given lists.
   *
   * @param reactions the footprints of the reactions, must not be {@code null}
   * @param routines the footprints of the routines, must not be {@code null}
   */
  public Footprints {
    reactions = List.copyOf(reactions);
    routines = List.copyOf(routines);
  }
}
