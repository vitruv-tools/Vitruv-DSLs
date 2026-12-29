package tools.vitruv.dsls.reactions.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Finds the reactions that a change can make run. */
final class TriggerMatcher {
  private final MetamodelIndex index;
  private final Map<Target, List<Trigger>> triggers = new HashMap<>();
  private final List<ReactionFootprint> untyped = new ArrayList<>();

  /** The parts of a signature that have to be the same in a change and a trigger. */
  private record Target(ChangeKind kind, FeatureId feature) {
    static Target of(ChangeSignature signature) {
      return new Target(signature.kind(), signature.feature());
    }
  }

  private record Trigger(ChangeSignature signature, ReactionId reaction) {}

  TriggerMatcher(MetamodelIndex index, Collection<ReactionFootprint> reactions) {
    this.index = index;
    for (ReactionFootprint reaction : reactions) {
      for (ChangeSignature signature : reaction.triggers()) {
        triggers.computeIfAbsent(Target.of(signature), target -> new ArrayList<>())
            .add(new Trigger(signature, reaction.id()));
      }
      if (!reaction.untypedKinds().isEmpty()) {
        untyped.add(reaction);
      }
    }
  }

  /** Returns the reactions with a trigger that matches the change. */
  Set<ReactionId> triggeredBy(ChangeSignature change) {
    return reactionsOn(change, trigger -> index.matches(change, trigger));
  }

  /** Like {@link #triggeredBy}, for a change of an element that isn't an instance of a subclass. */
  Set<ReactionId> triggeredByInstance(ChangeSignature change) {
    return reactionsOn(change, trigger -> trigger.isAnyClass()
        ? index.classesOf(trigger.metamodel()).contains(change.eClass())
        : index.isSubtypeOf(change.eClass(), trigger.eClass()));
  }

  private Set<ReactionId> reactionsOn(
      ChangeSignature change, Predicate<ChangeSignature> triggerMatches) {
    Set<ReactionId> result = new LinkedHashSet<>();
    for (Trigger trigger : triggers.getOrDefault(Target.of(change), List.of())) {
      if (triggerMatches.test(trigger.signature())) {
        result.add(trigger.reaction());
      }
    }
    return result;
  }

  /**
   * Returns the reactions that a change of another metamodel can make run if it is recorded in a
   * transaction that changes one of their source metamodels.
   *
   * @param change the change
   * @param changedMetamodels the metamodels with changes in the same transaction
   */
  Set<ReactionId> triggeredInTransaction(ChangeSignature change, Set<String> changedMetamodels) {
    Set<ReactionId> result = new LinkedHashSet<>();
    for (ReactionFootprint reaction : untyped) {
      if (reaction.untypedKinds().contains(change.kind()) && reaction.triggers().stream()
          .anyMatch(trigger -> changedMetamodels.contains(trigger.metamodel()))) {
        result.add(reaction.id());
      }
    }
    return result;
  }

  /** Returns whether {@link #triggeredInTransaction} can return something. */
  boolean hasUntypedTriggers() {
    return !untyped.isEmpty();
  }

  /** Returns the metamodels of the elements that the changes can affect. */
  Set<String> metamodelsOf(Collection<ChangeSignature> changes) {
    Set<String> result = new LinkedHashSet<>();
    for (ChangeSignature change : changes) {
      result.add(change.metamodel());
      Set<MetaclassId> subtypes =
          change.isAnyClass() ? Collections.emptySet() : index.subtypesOf(change.eClass());
      subtypes.forEach(subtype -> result.add(index.metamodelOf(subtype)));
    }
    return result;
  }
}
