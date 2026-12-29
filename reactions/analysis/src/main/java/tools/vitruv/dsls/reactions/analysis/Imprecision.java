package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

/** A reason why something that the impact analysis reports may never happen. */
public sealed interface Imprecision {

  /**
   * Returns the reaction whose trigger or code can't be analyzed exactly.
   *
   * @return the reaction
   */
  ReactionId reaction();

  /**
   * The reaction only runs if the trigger's check succeeds, which the analysis ignores.
   *
   * @param reaction the reaction
   * @param check the ignored check
   */
  record IgnoredCheck(ReactionId reaction, TriggerImprecision check) implements Imprecision {

    /**
     * Creates the reason.
     *
     * @param reaction the reaction, must not be {@code null}
     * @param check the ignored check, must not be {@code null}
     */
    public IgnoredCheck {
      requireNonNull(reaction, "reaction");
      requireNonNull(check, "check");
    }
  }

  /**
   * The reaction only runs if the change is recorded in the same transaction as a change of one of
   * its source metamodels.
   *
   * @param reaction the reaction, whose trigger names no class or feature
   */
  record OtherMetamodel(ReactionId reaction) implements Imprecision {

    /**
     * Creates the reason.
     *
     * @param reaction the reaction, must not be {@code null}
     */
    public OtherMetamodel {
      requireNonNull(reaction, "reaction");
    }
  }

  /**
   * The analysis can't see what the reaction's code or a called routine changes at one place and
   * assumes every change that is possible there.
   *
   * @param reaction the reaction
   * @param fallback the place in the code
   */
  record AssumedChange(ReactionId reaction, Fallback fallback) implements Imprecision {

    /**
     * Creates the reason.
     *
     * @param reaction the reaction, must not be {@code null}
     * @param fallback the place in the code, must not be {@code null}
     */
    public AssumedChange {
      requireNonNull(reaction, "reaction");
      requireNonNull(fallback, "fallback");
    }

    /**
     * Returns the reason without the assumed changes, which can be thousands.
     *
     * @return the reason as text
     */
    @Override
    public String toString() {
      return "AssumedChange[reaction=" + reaction + ", code=" + fallback.code() + ", segment="
          + fallback.segment() + ", line=" + fallback.line() + ", reason=" + fallback.reason()
          + "]";
    }
  }
}
