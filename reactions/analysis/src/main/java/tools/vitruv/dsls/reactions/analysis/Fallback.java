package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

import com.google.common.collect.ImmutableSet;
import java.util.Set;

/**
 * A place in the code where the analysis can't see which changes are made and has to assume every
 * change that is possible there.
 *
 * @param segment the name of the reactions segment that contains the code
 * @param line the line in the Reactions file, or 0 if the segment wasn't parsed from a file
 * @param code the code that caused the fallback
 * @param reason why the analysis can't see the changes
 * @param signatures the signatures of all changes that are assumed
 */
public record Fallback(
    String segment, int line, String code, Reason reason, Set<ChangeSignature> signatures) {

  /** Why the analysis has to fall back. */
  public enum Reason {
    /**
     * The code calls a method that isn't part of the Reactions and that receives or returns model
     * elements, such as a utility method or an operation of the metamodel. Writing a volatile
     * feature counts as well, because its setter is written by hand and can change other features.
     */
    UNKNOWN_CODE,
    /** The code calls {@code eSet} or {@code eUnset} with a feature that isn't a constant. */
    UNKNOWN_FEATURE,
    /**
     * The code changes a collection that can be the value of any feature with a matching type, such
     * as a parameter.
     */
    UNKNOWN_COLLECTION
  }

  /**
   * Creates a fallback with a copy of the signatures.
   *
   * @param segment the name of the segment, must not be {@code null}
   * @param line the line, or 0 if it is unknown
   * @param code the code, must not be {@code null}
   * @param reason the reason, must not be {@code null}
   * @param signatures the assumed changes, must not be {@code null}
   */
  public Fallback {
    requireNonNull(segment, "segment");
    requireNonNull(code, "code");
    requireNonNull(reason, "reason");
    // the sets can be large, and this shares the ones that are immutable already
    signatures = ImmutableSet.copyOf(signatures);
  }
}
