package tools.vitruv.dsls.reactions.analysis;

/**
 * Why a {@link TriggerFootprint} can contain changes that don't make the reaction run: a check of
 * the trigger that change signatures can't express, so the footprint ignores it.
 */
public enum TriggerImprecision {
  /** The trigger has a precondition ({@code with ...}). */
  PRECONDITION,
  /**
   * The trigger only accepts some of the elements that the reference can hold: in
   * {@code after element C inserted in X[f]}, not every element of {@code f} is a {@code C}.
   */
  ELEMENT_TYPE
}
