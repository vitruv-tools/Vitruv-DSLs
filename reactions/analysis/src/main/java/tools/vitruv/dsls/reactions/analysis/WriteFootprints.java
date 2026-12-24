package tools.vitruv.dsls.reactions.analysis;

import static java.util.Collections.unmodifiableMap;

import java.util.LinkedHashMap;
import java.util.Map;
import tools.vitruv.dsls.reactions.language.toplevelelements.Reaction;
import tools.vitruv.dsls.reactions.language.toplevelelements.Routine;

/**
 * The write footprints of a reactions segment.
 *
 * @param reactions the footprint of each reaction that is active in the segment
 * @param routines the footprint of each routine of the segment and of the segments it imports
 */
public record WriteFootprints(
    Map<Reaction, WriteFootprint> reactions, Map<Routine, WriteFootprint> routines) {

  /**
   * Creates the footprints with copies of the given maps.
   *
   * @param reactions the footprints of the reactions, must not be {@code null}
   * @param routines the footprints of the routines, must not be {@code null}
   */
  public WriteFootprints {
    reactions = unmodifiableMap(new LinkedHashMap<>(reactions));
    routines = unmodifiableMap(new LinkedHashMap<>(routines));
  }
}
