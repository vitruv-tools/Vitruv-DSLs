package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

import com.google.common.collect.ImmutableSet;
import java.util.Set;

/**
 * Everything the impact analysis knows about a reaction in a change propagation specification.
 *
 * @param id the reaction
 * @param line the line of the reaction in the Reactions file, or 0 if it wasn't parsed from a file
 * @param triggers the signatures of the changes that can make the reaction run
 * @param untypedKinds the kinds of change for which the trigger names neither a class nor a
 *     feature, as in {@code after anychange}. The triggers only contain changes of the source
 *     metamodels, but a specification gets all changes of a transaction with a change of a source
 *     metamodel. For these kinds, the reaction also runs for the changes of other metamodels in it.
 * @param triggerImprecisions the checks of the trigger that the analysis ignores
 * @param reads what the reaction reads, including the routines it calls
 * @param writes what the reaction changes, including the routines it calls
 */
public record ReactionFootprint(
    ReactionId id,
    int line,
    Set<ChangeSignature> triggers,
    Set<ChangeKind> untypedKinds,
    Set<TriggerImprecision> triggerImprecisions,
    ReadFootprint reads,
    WriteFootprint writes) {

  /**
   * Creates a footprint with copies of the given sets.
   *
   * @param id the reaction, must not be {@code null}
   * @param line the line, or 0 if it is unknown
   * @param triggers the signatures of the trigger, must not be {@code null}
   * @param untypedKinds the kinds of change without a type, must not be {@code null}
   * @param triggerImprecisions the ignored checks, must not be {@code null}
   * @param reads what the reaction reads, must not be {@code null}
   * @param writes what the reaction changes, must not be {@code null}
   */
  public ReactionFootprint {
    requireNonNull(id, "id");
    triggers = ImmutableSet.copyOf(triggers);
    untypedKinds = ImmutableSet.copyOf(untypedKinds);
    triggerImprecisions = ImmutableSet.copyOf(triggerImprecisions);
    requireNonNull(reads, "reads");
    requireNonNull(writes, "writes");
  }
}
