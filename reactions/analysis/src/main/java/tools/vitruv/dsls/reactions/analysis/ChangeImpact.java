package tools.vitruv.dsls.reactions.analysis;

import static java.util.Collections.unmodifiableMap;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Everything that can happen because of the start changes or reactions of an impact query, each
 * with a chain that explains it. If there is a certain chain, it is the shortest certain one, and
 * otherwise the shortest one, so {@link WitnessChain#isCertain()} tells whether the reaction or
 * change depends on something the analysis can't see.
 *
 * @param reactions the reactions that can run, nearest first, with a chain that ends with the
 *     reaction
 * @param changes the signatures of the changes that can happen, the certain ones first, with a
 *     chain that ends with the change. The start changes are included.
 */
public record ChangeImpact(
    Map<ReactionId, WitnessChain> reactions, Map<ChangeSignature, WitnessChain> changes) {

  /**
   * Creates an impact with copies of the given maps.
   *
   * @param reactions the chains to the reactions, must not be {@code null}
   * @param changes the chains to the changes, must not be {@code null}
   */
  public ChangeImpact {
    reactions = unmodifiableMap(new LinkedHashMap<>(reactions));
    changes = unmodifiableMap(new LinkedHashMap<>(changes));
  }
}
