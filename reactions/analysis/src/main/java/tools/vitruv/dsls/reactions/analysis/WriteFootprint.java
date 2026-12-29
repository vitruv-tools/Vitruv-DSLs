package tools.vitruv.dsls.reactions.analysis;

import com.google.common.collect.ImmutableSet;
import java.util.List;
import java.util.Set;

/**
 * The changes that a routine or a reaction can make, including the routines it calls. This is an
 * over-approximation: conditions, loops and the order of the code are ignored.
 *
 * @param derivedSignatures the signatures of the changes that follow from code the analysis
 *     understands
 * @param correspondenceChanges the changes of correspondences
 * @param fallbacks the places where the analysis had to assume every possible change; empty if it
 *     understood all the code
 */
public record WriteFootprint(
    Set<ChangeSignature> derivedSignatures,
    Set<CorrespondenceChange> correspondenceChanges,
    List<Fallback> fallbacks) {

  /**
   * Creates a footprint with copies of the given collections.
   *
   * @param derivedSignatures the signatures that don't come from a fallback, must not be
   *     {@code null}
   * @param correspondenceChanges the changes of correspondences, must not be {@code null}
   * @param fallbacks the fallbacks, must not be {@code null}
   */
  public WriteFootprint {
    derivedSignatures = ImmutableSet.copyOf(derivedSignatures);
    correspondenceChanges = ImmutableSet.copyOf(correspondenceChanges);
    fallbacks = List.copyOf(fallbacks);
  }

  /**
   * Returns the signatures of all changes that can be made, including the ones that are only
   * assumed by a fallback.
   *
   * @return the signatures
   */
  public Set<ChangeSignature> signatures() {
    ImmutableSet.Builder<ChangeSignature> result = ImmutableSet.builder();
    result.addAll(derivedSignatures);
    fallbacks.forEach(fallback -> result.addAll(fallback.signatures()));
    return result.build();
  }
}
