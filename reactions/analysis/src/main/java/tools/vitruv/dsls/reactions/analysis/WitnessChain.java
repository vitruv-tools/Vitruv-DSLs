package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Explains how a change or a reaction can be reached: a change makes a reaction run, which makes
 * another change, which makes the next reaction run, and so on.
 *
 * @param start the change that the chain starts with, or {@code null} if it starts with a reaction
 * @param steps the reactions that run one after the other, and the change that each of them makes
 * @param imprecisions the reasons why the chain may never happen; empty if no step needs a fallback
 *     or ignores a check of a trigger
 */
public record WitnessChain(
    ChangeSignature start, List<Step> steps, List<Imprecision> imprecisions) {

  /**
   * A reaction that runs because of the change before it.
   *
   * @param reaction the reaction
   * @param change the change it makes that continues the chain; {@code null} in the last step if
   *     the chain leads to the reaction itself
   */
  public record Step(ReactionId reaction, ChangeSignature change) {

    /**
     * Creates a step.
     *
     * @param reaction the reaction, must not be {@code null}
     * @param change the change, or {@code null} if the chain ends with the reaction
     */
    public Step {
      requireNonNull(reaction, "reaction");
    }
  }

  /**
   * Creates a chain with copies of the given lists.
   *
   * @param start the first change, or {@code null} if the chain starts with a reaction
   * @param steps the steps, must not be {@code null}
   * @param imprecisions the reasons why the chain may never happen, must not be {@code null}
   */
  public WitnessChain {
    steps = List.copyOf(steps);
    imprecisions = List.copyOf(imprecisions);
  }

  static WitnessChain startingWith(ChangeSignature start) {
    return new WitnessChain(start, List.of(), List.of());
  }

  /**
   * Returns whether every step was derived without a fallback and without ignoring a check of a
   * trigger. Conditions in the code are always ignored, so this doesn't mean that the chain
   * happens every time.
   *
   * @return {@code true} if there are no imprecisions
   */
  public boolean isCertain() {
    return imprecisions.isEmpty();
  }

  /** Returns the chain continued by a reaction that its last change triggers. */
  WitnessChain running(ReactionId reaction, List<Imprecision> reasons) {
    List<Step> longer = new ArrayList<>(steps);
    longer.add(new Step(reaction, null));
    return new WitnessChain(start, longer, with(reasons));
  }

  /** Returns the chain continued by a change that its last reaction makes. */
  WitnessChain making(ChangeSignature change, List<Imprecision> reasons) {
    List<Step> longer = new ArrayList<>(steps);
    longer.add(new Step(longer.removeLast().reaction(), change));
    return new WitnessChain(start, longer, with(reasons));
  }

  private List<Imprecision> with(List<Imprecision> reasons) {
    if (reasons.isEmpty()) {
      return imprecisions;
    }
    List<Imprecision> result = new ArrayList<>(imprecisions);
    result.addAll(reasons);
    return result;
  }

  /**
   * Returns the changes and reactions in their order, separated by arrows.
   *
   * @return the chain as text
   */
  @Override
  public String toString() {
    List<String> parts = new ArrayList<>();
    if (start != null) {
      parts.add(start.toString());
    }
    for (Step step : steps) {
      parts.add(step.reaction().toString());
      if (step.change() != null) {
        parts.add(step.change().toString());
      }
    }
    return String.join(" -> ", parts) + (isCertain() ? "" : " " + imprecisions);
  }
}
