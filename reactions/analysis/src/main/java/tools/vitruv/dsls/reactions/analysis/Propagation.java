package tools.vitruv.dsls.reactions.analysis;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import tools.vitruv.change.propagation.ChangePropagationMode;

/**
 * Follows the reaction graph like Vitruvius propagates changes. Every reaction is visited once, in
 * the order of the number of reactions before it, so this ends if the graph has cycles, and the
 * chains are the shortest ones.
 */
final class Propagation {
  private final ReactionGraph graph;
  private final boolean isTransitive;

  Propagation(ReactionGraph graph, ChangePropagationMode mode) {
    this.graph = graph;
    this.isTransitive = mode != ChangePropagationMode.SINGLE_STEP;
  }

  /** Returns what changes can cause that are recorded in one transaction. */
  ChangeImpact impactOf(Collection<ChangeSignature> changes) {
    Map<ChangeSignature, WitnessChain> start = new LinkedHashMap<>();
    changes.forEach(change -> start.put(change, WitnessChain.startingWith(change)));
    Map<ReactionId, WitnessChain> triggered = new LinkedHashMap<>();
    TriggerMatcher matcher = graph.matcher();
    start.forEach((change, chain) -> addTriggered(matcher.triggeredBy(change), chain, triggered));
    if (matcher.hasUntypedTriggers()) {
      Set<String> metamodels = matcher.metamodelsOf(changes);
      start.forEach((change, chain) -> addTriggered(
          matcher.triggeredInTransaction(change, metamodels), chain, triggered));
    }
    return collect(start, triggered);
  }

  /** Returns what reactions can cause, given the chains that lead to them. */
  ChangeImpact impactOf(Map<ReactionId, WitnessChain> reactions) {
    return collect(Map.of(), reactions);
  }

  private void addTriggered(Set<ReactionId> reactions, WitnessChain change,
      Map<ReactionId, WitnessChain> result) {
    for (ReactionId reaction : reactions) {
      if (!result.containsKey(reaction)) {
        result.put(reaction,
            change.running(reaction, graph.reasonsFor(change.start(), reaction)));
      }
    }
  }

  /** Like {@link #impactOf(Map)}, but only returns the reactions. */
  Map<ReactionId, WitnessChain> reactionsReachedFrom(Map<ReactionId, WitnessChain> reactions) {
    Map<ReactionId, WitnessChain> result = follow(reactions, false);
    result.putAll(certainlyReachedFrom(reactions));
    return result;
  }

  private Map<ReactionId, WitnessChain> certainlyReachedFrom(
      Map<ReactionId, WitnessChain> reactions) {
    Map<ReactionId, WitnessChain> certain = new LinkedHashMap<>(reactions);
    certain.values().removeIf(chain -> !chain.isCertain());
    return follow(certain, true);
  }

  private ChangeImpact collect(Map<ChangeSignature, WitnessChain> start,
      Map<ReactionId, WitnessChain> triggered) {
    Map<ReactionId, WitnessChain> reactions = follow(triggered, false);
    Map<ReactionId, WitnessChain> certain = certainlyReachedFrom(triggered);
    Map<ChangeSignature, WitnessChain> changes = new LinkedHashMap<>(start);
    certain.forEach((id, chain) -> addDerivedChanges(id, chain, changes));
    // many fallbacks share the same large set, which is only added once
    Set<Set<ChangeSignature>> added = Collections.newSetFromMap(new IdentityHashMap<>());
    reactions.forEach((id, chain) -> {
      addDerivedChanges(id, chain, changes);
      for (Fallback fallback : writesOf(id).fallbacks()) {
        if (added.add(fallback.signatures())) {
          addAssumedChanges(id, chain, fallback, changes);
        }
      }
    });
    reactions.putAll(certain);
    return new ChangeImpact(reactions, changes);
  }

  private Map<ReactionId, WitnessChain> follow(
      Map<ReactionId, WitnessChain> triggered, boolean onlyCertain) {
    Map<ReactionId, WitnessChain> result = new LinkedHashMap<>(triggered);
    Deque<ReactionId> pending = new ArrayDeque<>(isTransitive ? triggered.keySet() : Set.of());
    while (!pending.isEmpty()) {
      ReactionId reaction = pending.poll();
      WitnessChain chain = result.get(reaction);
      for (ReactionGraph.Edge edge : graph.edgesByTarget(reaction).values()) {
        if (!result.containsKey(edge.to())) {
          Optional<ChangeSignature> change = onlyCertain
              ? graph.certainChangeOf(edge) : edge.changes().stream().findFirst();
          if (change.isPresent()) {
            result.put(edge.to(), follow(chain, edge, change.get()));
            pending.add(edge.to());
          }
        }
      }
    }
    return result;
  }

  private WitnessChain follow(
      WitnessChain chain, ReactionGraph.Edge edge, ChangeSignature change) {
    return chain.making(change, graph.reasonsFor(edge.from(), change))
        .running(edge.to(), graph.reasonsFor(change, edge.to()));
  }

  private void addDerivedChanges(
      ReactionId reaction, WitnessChain chain, Map<ChangeSignature, WitnessChain> result) {
    for (ChangeSignature change : writesOf(reaction).derivedSignatures()) {
      if (!result.containsKey(change)) {
        result.put(change, chain.making(change, List.of()));
      }
    }
  }

  private static void addAssumedChanges(ReactionId reaction, WitnessChain chain,
      Fallback fallback, Map<ChangeSignature, WitnessChain> result) {
    List<Imprecision> reasons = List.of(new Imprecision.AssumedChange(reaction, fallback));
    for (ChangeSignature change : fallback.signatures()) {
      if (!result.containsKey(change)) {
        result.put(change, chain.making(change, reasons));
      }
    }
  }

  private WriteFootprint writesOf(ReactionId reaction) {
    return graph.reactions().get(reaction).writes();
  }
}
