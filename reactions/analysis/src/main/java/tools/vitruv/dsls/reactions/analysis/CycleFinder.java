package tools.vitruv.dsls.reactions.analysis;

import com.google.common.collect.Lists;
import com.google.common.graph.Traverser;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Finds the cycles of a reaction graph, using either all edges or only the certain ones. */
final class CycleFinder {
  private final ReactionGraph graph;
  /** The change that every edge is followed with, by the start and the end of the edge. */
  private final Map<ReactionId, Map<ReactionId, ChangeSignature>> successors =
      new LinkedHashMap<>();
  private final Map<ReactionId, Set<ReactionId>> predecessors = new LinkedHashMap<>();

  CycleFinder(ReactionGraph graph, boolean onlyCertain) {
    this.graph = graph;
    for (ReactionId reaction : graph.reactions().keySet()) {
      successors.put(reaction, new LinkedHashMap<>());
      predecessors.put(reaction, new LinkedHashSet<>());
    }
    for (ReactionGraph.Edge edge : graph.edges()) {
      Optional<ChangeSignature> change = onlyCertain
          ? graph.certainChangeOf(edge) : edge.changes().stream().findFirst();
      if (change.isPresent()) {
        successors.get(edge.from()).put(edge.to(), change.get());
        predecessors.get(edge.to()).add(edge.from());
      }
    }
  }

  /** Returns the strongly connected components with a cycle. */
  List<Cycle> cycles() {
    List<Cycle> result = new ArrayList<>();
    for (Set<ReactionId> component : components()) {
      ReactionId first = component.iterator().next();
      if (component.size() > 1 || successors.get(first).containsKey(first)) {
        result.add(new Cycle(component, shortestCycleIn(component)));
      }
    }
    return result;
  }

  /** Kosaraju's algorithm. */
  private List<Set<ReactionId>> components() {
    Traverser<ReactionId> forward = Traverser.forGraph(id -> successors.get(id).keySet());
    List<ReactionId> finished =
        Lists.newArrayList(forward.depthFirstPostOrder(successors.keySet()));
    Set<ReactionId> visited = new HashSet<>();
    List<Set<ReactionId>> result = new ArrayList<>();
    for (ReactionId reaction : Lists.reverse(finished)) {
      if (!visited.contains(reaction)) {
        Traverser<ReactionId> backward = Traverser.forGraph(id ->
            predecessors.get(id).stream().filter(before -> !visited.contains(before)).toList());
        Set<ReactionId> component =
            new LinkedHashSet<>(Lists.newArrayList(backward.breadthFirst(reaction)));
        visited.addAll(component);
        result.add(component);
      }
    }
    return result;
  }

  private WitnessChain shortestCycleIn(Set<ReactionId> component) {
    List<ReactionId> shortest = null;
    for (ReactionId reaction : component) {
      List<ReactionId> path = shortestPathBackTo(reaction, component);
      if (shortest == null || path.size() < shortest.size()) {
        shortest = path;
      }
      if (shortest.size() == 1) {
        break;
      }
    }
    return chainThrough(shortest);
  }

  /** Returns the reactions of a shortest cycle through the given one, which is the first. */
  private List<ReactionId> shortestPathBackTo(ReactionId reaction, Set<ReactionId> component) {
    Map<ReactionId, ReactionId> previous = new LinkedHashMap<>();
    Deque<ReactionId> pending = new ArrayDeque<>();
    pending.add(reaction);
    while (!previous.containsKey(reaction)) {
      ReactionId current = pending.remove();
      for (ReactionId next : successors.get(current).keySet()) {
        if (component.contains(next) && previous.putIfAbsent(next, current) == null) {
          pending.add(next);
        }
      }
    }
    Deque<ReactionId> result = new ArrayDeque<>();
    ReactionId current = reaction;
    do {
      current = previous.get(current);
      result.addFirst(current);
    } while (!current.equals(reaction));
    return List.copyOf(result);
  }

  private WitnessChain chainThrough(List<ReactionId> path) {
    ChangeSignature start = successors.get(path.getLast()).get(path.getFirst());
    WitnessChain result = WitnessChain.startingWith(start);
    ChangeSignature change = start;
    for (int i = 0; i < path.size(); i++) {
      ReactionId reaction = path.get(i);
      result = result.running(reaction, graph.reasonsFor(change, reaction));
      change = successors.get(reaction).get(path.get((i + 1) % path.size()));
      result = result.making(change, graph.reasonsFor(reaction, change));
    }
    return result;
  }
}
