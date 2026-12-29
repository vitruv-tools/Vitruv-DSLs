package tools.vitruv.dsls.reactions.analysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/** Finds the changes that two reactions can both make to the same element. */
final class CommonChanges {
  private final MetamodelIndex index;
  /** The changes in each set by what they change. Many fallbacks share the same large set. */
  private final Map<Set<ChangeSignature>, Map<Target, List<ChangeSignature>>> changesByTarget =
      new IdentityHashMap<>();
  private final Map<WriteFootprint, List<Set<ChangeSignature>>> assumedSets =
      new IdentityHashMap<>();
  private final Map<MetaclassId, Set<MetaclassId>> overlapping = new HashMap<>();

  /** The parts of a signature that have to be the same in both changes. */
  private record Target(ChangeKind kind, FeatureId feature) {
    static Target of(ChangeSignature change) {
      return new Target(change.kind(), change.feature());
    }
  }

  /**
   * The common changes of two reactions.
   *
   * @param first one of them as it is described in the footprint of the first reaction
   * @param second the same one as it is described in the footprint of the second reaction
   * @param all all of them
   */
  record Result(ChangeSignature first, ChangeSignature second, Set<ChangeSignature> all) {}

  CommonChanges(MetamodelIndex index) {
    this.index = index;
  }

  /**
   * Returns the common changes that depend on the fewest fallbacks, as described in
   * {@link Conflict}, or nothing if there are none.
   */
  Optional<Result> of(WriteFootprint first, WriteFootprint second) {
    return derivedByBoth(first.derivedSignatures(), second.derivedSignatures())
        .or(() -> derivedByOne(first, second))
        .or(() -> assumedByBoth(first, second));
  }

  private Optional<Result> derivedByBoth(
      Set<ChangeSignature> first, Set<ChangeSignature> second) {
    Set<ChangeSignature> all = new LinkedHashSet<>();
    Result example = null;
    for (ChangeSignature one : first) {
      for (ChangeSignature other : byTarget(second).getOrDefault(Target.of(one), List.of())) {
        if (overlapping(one.eClass()).contains(other.eClass())) {
          // the more specific description of the change
          all.add(index.isSubtypeOf(one.eClass(), other.eClass()) ? one : other);
          example = example == null ? new Result(one, other, all) : example;
        }
      }
    }
    return Optional.ofNullable(example);
  }

  private Optional<Result> derivedByOne(WriteFootprint first, WriteFootprint second) {
    Set<ChangeSignature> all = new LinkedHashSet<>();
    Result example = null;
    for (ChangeSignature change : first.derivedSignatures()) {
      Optional<ChangeSignature> assumed = assumedBy(second, change);
      if (assumed.isPresent()) {
        all.add(change);
        example = example == null ? new Result(change, assumed.get(), all) : example;
      }
    }
    for (ChangeSignature change : second.derivedSignatures()) {
      Optional<ChangeSignature> assumed = assumedBy(first, change);
      if (assumed.isPresent()) {
        all.add(change);
        example = example == null ? new Result(assumed.get(), change, all) : example;
      }
    }
    return Optional.ofNullable(example);
  }

  private Optional<Result> assumedByBoth(WriteFootprint first, WriteFootprint second) {
    return assumedBy(first)
        .flatMap(Set::stream)
        .flatMap(one -> assumedBy(second, one).stream()
            .map(other -> new Result(one, other, Set.of(one))))
        .findFirst();
  }

  /** Returns a change that a fallback of the code assumes and that can be the given one. */
  private Optional<ChangeSignature> assumedBy(WriteFootprint writes, ChangeSignature change) {
    Set<MetaclassId> classes = overlapping(change.eClass());
    return assumedBy(writes)
        .flatMap(assumed ->
            byTarget(assumed).getOrDefault(Target.of(change), List.of()).stream())
        .filter(assumed -> classes.contains(assumed.eClass()))
        .findFirst();
  }

  /** Returns the different sets of changes that the fallbacks assume, in the order of the code. */
  private Stream<Set<ChangeSignature>> assumedBy(WriteFootprint writes) {
    return assumedSets.computeIfAbsent(writes, footprint -> {
      Set<Set<ChangeSignature>> found = Collections.newSetFromMap(new IdentityHashMap<>());
      return footprint.fallbacks().stream().map(Fallback::signatures).filter(found::add).toList();
    }).stream();
  }

  private Map<Target, List<ChangeSignature>> byTarget(Set<ChangeSignature> changes) {
    return changesByTarget.computeIfAbsent(changes, set -> {
      Map<Target, List<ChangeSignature>> result = new HashMap<>();
      for (ChangeSignature change : set) {
        result.computeIfAbsent(Target.of(change), target -> new ArrayList<>()).add(change);
      }
      return result;
    });
  }

  /** Returns the classes that can have a common instance with the class. */
  private Set<MetaclassId> overlapping(MetaclassId id) {
    return overlapping.computeIfAbsent(id, wanted -> {
      Set<MetaclassId> result = new LinkedHashSet<>();
      result.add(wanted);
      result.addAll(index.supertypesOf(wanted));
      for (MetaclassId subtype : index.subtypesOf(wanted)) {
        result.add(subtype);
        result.addAll(index.supertypesOf(subtype));
      }
      return result;
    });
  }
}
