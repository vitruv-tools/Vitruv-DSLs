package tools.vitruv.dsls.reactions.analysis;

import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Finds the footprints that mention a class or feature. A class is also mentioned by its subclasses
 * and superclasses, as their instances can be instances of it, like when a change is matched with a
 * trigger.
 */
final class MentionFinder {
  private final Predicate<MetaclassId> mentionsClass;
  private final Predicate<FeatureId> mentionsFeature;
  private final Predicate<ChangeSignature> mentionsSignature;
  /** Many fallbacks share the same large set. */
  private final Map<Set<ChangeSignature>, Boolean> knownSets = new IdentityHashMap<>();

  private MentionFinder(Predicate<MetaclassId> mentionsClass, Predicate<FeatureId> mentionsFeature,
      Predicate<ChangeSignature> mentionsSignature) {
    this.mentionsClass = mentionsClass;
    this.mentionsFeature = mentionsFeature;
    this.mentionsSignature = mentionsSignature;
  }

  static MentionFinder of(MetaclassId wanted, MetamodelIndex index) {
    Map<MetaclassId, Boolean> known = new HashMap<>();
    Predicate<MetaclassId> mentionsClass =
        id -> known.computeIfAbsent(id, other -> index.canHaveCommonInstance(other, wanted));
    // any kind will do, only the class matters
    ChangeSignature change = ChangeSignature.ofElement(ChangeKind.CREATED, index.eClass(wanted));
    return new MentionFinder(mentionsClass, feature -> false,
        signature -> signature.isAnyClass()
            ? index.matches(change,
                ChangeSignature.ofAnyElement(ChangeKind.CREATED, signature.metamodel()))
            : mentionsClass.test(signature.eClass()));
  }

  static MentionFinder of(FeatureId wanted) {
    return new MentionFinder(id -> false, wanted::equals,
        signature -> wanted.equals(signature.feature()));
  }

  Mention in(ReactionFootprint reaction) {
    return in(reaction.triggers(), reaction.reads(), reaction.writes());
  }

  Mention in(RoutineFootprint routine) {
    return in(Set.of(), routine.reads(), routine.writes());
  }

  private Mention in(
      Set<ChangeSignature> triggers, ReadFootprint reads, WriteFootprint writes) {
    Set<Mention.Place> places = EnumSet.noneOf(Mention.Place.class);
    if (isIn(triggers)) {
      places.add(Mention.Place.TRIGGER);
    }
    if (reads.classes().stream().anyMatch(mentionsClass)
        || reads.features().stream().anyMatch(mentionsFeature)) {
      places.add(Mention.Place.READ);
    }
    if (isIn(writes.derivedSignatures())) {
      places.add(Mention.Place.WRITE);
    }
    List<Fallback> fallbacks = writes.fallbacks().stream()
        .filter(fallback -> knownSets.computeIfAbsent(fallback.signatures(), this::isIn))
        .toList();
    return new Mention(places, fallbacks);
  }

  private boolean isIn(Collection<ChangeSignature> signatures) {
    return signatures.stream().anyMatch(mentionsSignature);
  }
}
