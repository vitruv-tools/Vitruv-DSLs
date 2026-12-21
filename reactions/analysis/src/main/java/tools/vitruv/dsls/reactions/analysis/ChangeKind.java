package tools.vitruv.dsls.reactions.analysis;

/**
 * The kinds of change of the Reactions trigger language. A {@link ChangeSignature} has exactly one
 * kind.
 */
public enum ChangeKind {
  /** {@code after element C created}. */
  CREATED(false, false),
  /** {@code after element C deleted}. */
  DELETED(false, false),
  /** {@code after element C inserted as root}. */
  INSERTED_AS_ROOT(false, false),
  /** {@code after element C removed as root}. */
  REMOVED_AS_ROOT(false, false),
  /** {@code after element C inserted in X[f]}; only many-valued references. */
  INSERTED_IN(true, false),
  /** {@code after element C removed from X[f]}; only many-valued references. */
  REMOVED_FROM(true, false),
  /** {@code after element C replaced at X[f]}; only single-valued references. */
  REPLACED_AT(true, false),
  /** {@code after attribute inserted in X[a]}; only many-valued attributes. */
  ATTRIBUTE_INSERTED(true, true),
  /** {@code after attribute removed from X[a]}; only many-valued attributes. */
  ATTRIBUTE_REMOVED(true, true),
  /** {@code after attribute replaced at X[a]}; only single-valued attributes. */
  ATTRIBUTE_REPLACED(true, true);

  private final boolean featureChange;
  private final boolean attributeChange;

  ChangeKind(boolean featureChange, boolean attributeChange) {
    this.featureChange = featureChange;
    this.attributeChange = attributeChange;
  }

  /**
   * Returns whether changes of this kind change a feature of an element.
   *
   * @return {@code true} for the reference and attribute kinds, {@code false} for the kinds that
   *     create, delete, insert or remove a whole element as root
   */
  public boolean isFeatureChange() {
    return featureChange;
  }

  /**
   * Returns whether changes of this kind change an attribute.
   *
   * @return {@code true} for the {@code ATTRIBUTE_*} kinds
   */
  public boolean isAttributeChange() {
    return attributeChange;
  }

  /**
   * Returns whether changes of this kind change a reference.
   *
   * @return {@code true} for {@link #INSERTED_IN}, {@link #REMOVED_FROM} and {@link #REPLACED_AT}
   */
  public boolean isReferenceChange() {
    return featureChange && !attributeChange;
  }
}
