package tools.vitruv.dsls.reactions.analysis;

import static java.util.Collections.unmodifiableSet;
import static java.util.Objects.requireNonNull;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Reactions that may trigger each other endlessly: each of them can make every other one run again.
 * This is only a warning, because a reaction can stop the cycle, for example by checking whether a
 * value has the right content already.
 *
 * @param reactions the reactions
 * @param example a shortest path through some of the reactions that leads back to its first change
 */
public record Cycle(Set<ReactionId> reactions, WitnessChain example) {

  /**
   * Creates a cycle with a copy of the reactions.
   *
   * @param reactions the reactions, must not be {@code null}
   * @param example the example, must not be {@code null}
   */
  public Cycle {
    reactions = unmodifiableSet(new LinkedHashSet<>(reactions));
    requireNonNull(example, "example");
  }

  /**
   * Returns whether every step of the example was derived without a fallback and without ignoring a
   * check of a trigger. If it isn't, the reactions may not form a cycle at all.
   *
   * @return {@code true} if the example has no imprecisions
   */
  public boolean isCertain() {
    return example.isCertain();
  }
}
