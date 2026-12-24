package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

import com.google.common.collect.ImmutableSet;
import java.util.Set;

/**
 * Two reactions that can both run because of the same change and make the same change, so that the
 * result can depend on their order, or an element is created twice.
 *
 * @param first how the start change leads to the first reaction and one of the common changes
 * @param second how the same start change leads to the second reaction and that common change
 * @param changes the signatures of the common changes. Common changes that depend on a fallback are
 *     only contained if there are no others, and if both reactions need a fallback for all of them,
 *     only one is given.
 */
public record Conflict(WitnessChain first, WitnessChain second, Set<ChangeSignature> changes) {

  /**
   * Creates a conflict with a copy of the changes.
   *
   * @param first the chain through the first reaction, must not be {@code null}
   * @param second the chain through the second reaction, must not be {@code null}
   * @param changes the common changes, must not be {@code null}
   */
  public Conflict {
    requireNonNull(first, "first");
    requireNonNull(second, "second");
    changes = ImmutableSet.copyOf(changes);
  }

  /**
   * Returns the reaction that makes the last change of the first chain.
   *
   * @return the first reaction
   */
  public ReactionId firstReaction() {
    return first.steps().getLast().reaction();
  }

  /**
   * Returns the reaction that makes the last change of the second chain.
   *
   * @return the second reaction
   */
  public ReactionId secondReaction() {
    return second.steps().getLast().reaction();
  }

  /**
   * Returns whether both chains were derived without a fallback and without ignoring a check of a
   * trigger.
   *
   * @return {@code true} if none of the chains has imprecisions
   */
  public boolean isCertain() {
    return first.isCertain() && second.isCertain();
  }
}
