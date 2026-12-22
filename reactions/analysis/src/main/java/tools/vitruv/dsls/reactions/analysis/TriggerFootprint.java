package tools.vitruv.dsls.reactions.analysis;

import static java.util.Collections.unmodifiableSet;
import static java.util.Objects.requireNonNull;

import java.util.LinkedHashSet;
import java.util.Set;
import tools.vitruv.dsls.reactions.language.toplevelelements.Reaction;

/**
 * The changes that can make a reaction run. This is an over-approximation: the reaction may ignore
 * some of these changes, and {@code imprecisions} says why.
 *
 * @param reaction the reaction
 * @param signatures the signatures of the changes; empty if the reaction can never run because its
 *     trigger describes an impossible change, such as replacing a many-valued attribute
 * @param imprecisions the checks of the trigger that the signatures don't contain; empty if every
 *     change with one of the signatures makes the reaction run
 */
public record TriggerFootprint(
    Reaction reaction, Set<ChangeSignature> signatures, Set<TriggerImprecision> imprecisions) {

  /**
   * Creates a footprint with copies of the given sets.
   *
   * @param reaction the reaction, must not be {@code null}
   * @param signatures the signatures of the changes, must not be {@code null}
   * @param imprecisions the ignored checks of the trigger, must not be {@code null}
   */
  public TriggerFootprint {
    requireNonNull(reaction, "reaction");
    signatures = unmodifiableSet(new LinkedHashSet<>(signatures));
    imprecisions = unmodifiableSet(new LinkedHashSet<>(imprecisions));
  }

  /**
   * Returns whether the trigger has a precondition, which the footprint ignores.
   *
   * @return {@code true} if the trigger has a {@code with} part
   */
  public boolean hasPrecondition() {
    return imprecisions.contains(TriggerImprecision.PRECONDITION);
  }
}
