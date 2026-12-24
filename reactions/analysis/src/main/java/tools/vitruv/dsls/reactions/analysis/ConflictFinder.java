package tools.vitruv.dsls.reactions.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import tools.vitruv.change.propagation.ChangePropagationMode;

/** Finds the pairs of reactions that can make the same change because of the same start change. */
final class ConflictFinder {
  private final ReactionGraph graph;
  private final Propagation propagation;
  private final CommonChanges commonChanges;
  private final Collection<ChangeSignature> starts;

  private final Map<Pair, Optional<CommonChanges.Result>> changesOfPairs = new HashMap<>();
  private final Map<Pair, Conflict> conflicts = new LinkedHashMap<>();

  private record Pair(ReactionId first, ReactionId second) {}

  ConflictFinder(MetamodelIndex index, ReactionGraph graph, ChangePropagationMode mode) {
    this.graph = graph;
    this.propagation = new Propagation(graph, mode);
    this.commonChanges = new CommonChanges(index);
    this.starts = startsIn(index);
  }

  /**
   * Returns one change for every set of reactions that a single change can trigger. A change
   * happens to an instance of one class that isn't abstract. Using the signatures of the triggers
   * instead would also combine reactions that run for different subclasses.
   */
  private Collection<ChangeSignature> startsIn(MetamodelIndex index) {
    Map<Set<ReactionId>, ChangeSignature> result = new LinkedHashMap<>();
    for (MetaclassId id : index.classes()) {
      if (!index.eClass(id).isAbstract()) {
        for (ChangeSignature change : index.signaturesOf(id)) {
          Set<ReactionId> triggered = graph.matcher().triggeredByInstance(change);
          if (!triggered.isEmpty()) {
            result.putIfAbsent(triggered, change);
          }
        }
      }
    }
    return result.values();
  }

  /** Returns the conflicts, the certain ones first. */
  List<Conflict> conflicts() {
    List<Map<ReactionId, WitnessChain>> reached = new ArrayList<>();
    for (ChangeSignature start : starts) {
      WitnessChain chain = WitnessChain.startingWith(start);
      Map<ReactionId, WitnessChain> triggered = new LinkedHashMap<>();
      for (ReactionId reaction : graph.matcher().triggeredByInstance(start)) {
        triggered.put(reaction, chain.running(reaction, graph.reasonsFor(start, reaction)));
      }
      reached.add(propagation.reactionsReachedFrom(triggered));
    }
    reached.forEach(chains -> addConflicts(chains, true));
    reached.forEach(chains -> addConflicts(chains, false));
    return List.copyOf(conflicts.values());
  }

  private void addConflicts(Map<ReactionId, WitnessChain> chains, boolean onlyCertain) {
    // in the order of the graph, so that every pair is only found once
    List<ReactionId> reactions = graph.reactions().keySet().stream()
        .filter(chains::containsKey)
        .filter(reaction -> !onlyCertain || chains.get(reaction).isCertain())
        .toList();
    for (int i = 0; i < reactions.size(); i++) {
      for (int j = i + 1; j < reactions.size(); j++) {
        Pair pair = new Pair(reactions.get(i), reactions.get(j));
        if (!conflicts.containsKey(pair)) {
          changesOfPairs.computeIfAbsent(pair, this::changesOf)
              .map(changes -> conflictOf(pair, chains, changes))
              .filter(conflict -> !onlyCertain || conflict.isCertain())
              .ifPresent(conflict -> conflicts.put(pair, conflict));
        }
      }
    }
  }

  private Optional<CommonChanges.Result> changesOf(Pair pair) {
    return commonChanges.of(graph.reactions().get(pair.first()).writes(),
        graph.reactions().get(pair.second()).writes());
  }

  private Conflict conflictOf(
      Pair pair, Map<ReactionId, WitnessChain> chains, CommonChanges.Result changes) {
    return new Conflict(
        chains.get(pair.first())
            .making(changes.first(), graph.reasonsFor(pair.first(), changes.first())),
        chains.get(pair.second())
            .making(changes.second(), graph.reasonsFor(pair.second(), changes.second())),
        changes.all());
  }
}
