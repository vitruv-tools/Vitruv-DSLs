package tools.vitruv.dsls.reactions.analysis;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The parts of a specification that deal with a class or feature of a metamodel.
 *
 * @param reactions the reactions whose footprint contains the class or feature
 * @param routines the routines whose footprint contains the class or feature
 * @param downstream the reactions and everything they can cause. The chains start with one of the
 *     reactions, and are imprecise if its footprint only contains the class or feature because of a
 *     fallback.
 */
public record SpecificationImpact(Map<ReactionId, Mention> reactions,
    Map<RoutineId, Mention> routines, ChangeImpact downstream) {

  /**
   * Creates an impact with copies of the given maps.
   *
   * @param reactions the reactions, must not be {@code null}
   * @param routines the routines, must not be {@code null}
   * @param downstream what the reactions can cause, must not be {@code null}
   */
  public SpecificationImpact {
    reactions = unmodifiableMap(new LinkedHashMap<>(reactions));
    routines = unmodifiableMap(new LinkedHashMap<>(routines));
    requireNonNull(downstream, "downstream");
  }
}
