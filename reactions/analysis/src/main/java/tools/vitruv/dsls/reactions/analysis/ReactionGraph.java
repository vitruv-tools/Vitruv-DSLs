package tools.vitruv.dsls.reactions.analysis;

import static java.util.Collections.unmodifiableMap;
import static java.util.Collections.unmodifiableSet;
import static java.util.Objects.requireNonNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Which reactions can make which other reactions run, for all change propagation specifications of
 * a V-SUM.
 *
 * <p>Vitruvius records everything that a specification does for one transaction as one new
 * transaction, and propagates that again. So a reaction can trigger every reaction whose trigger
 * matches one of its changes, including itself and reactions of the same specification.
 *
 * <p>The graph is immutable and can be shared between threads.
 */
public final class ReactionGraph {
  private final TriggerMatcher matcher;
  private final Map<ReactionId, ReactionFootprint> reactions;
  private final Map<ReactionId, Map<ReactionId, Edge>> edges;

  /**
   * A reaction that can make another one run.
   *
   * @param from the reaction that makes the changes
   * @param to the reaction that the changes trigger
   * @param changes the signatures of the changes. If one of them is derived without a fallback and
   *     matches the trigger, the first one is.
   */
  public record Edge(ReactionId from, ReactionId to, Set<ChangeSignature> changes) {

    /**
     * Creates an edge.
     *
     * @param from the reaction that makes the changes, must not be {@code null}
     * @param to the triggered reaction, must not be {@code null}
     * @param changes the changes, must not be {@code null}
     */
    public Edge {
      requireNonNull(from, "from");
      requireNonNull(to, "to");
      changes = unmodifiableSet(new LinkedHashSet<>(changes));
    }
  }

  /**
   * Creates the graph.
   *
   * @param index the index of the metamodels
   * @param reactions the footprints of the reactions of all specifications
   * @throws IllegalArgumentException if two footprints have the same ID, or a class or feature
   *     isn't in the index
   */
  public ReactionGraph(MetamodelIndex index, Collection<ReactionFootprint> reactions) {
    requireNonNull(index, "index");
    requireNonNull(reactions, "reactions");
    this.reactions = new LinkedHashMap<>();
    for (ReactionFootprint reaction : reactions) {
      if (this.reactions.put(reaction.id(), reaction) != null) {
        throw new IllegalArgumentException("there are two reactions " + reaction.id());
      }
    }
    this.matcher = new TriggerMatcher(index, reactions);
    this.edges = new EdgeBuilder().build();
  }

  /** Finds the edges. Many reactions make the same changes, so it remembers what they trigger. */
  private final class EdgeBuilder {
    private final Map<ChangeSignature, Set<ReactionId>> triggeredBy = new HashMap<>();
    private final Map<String, Set<String>> metamodelsChangedBy = new HashMap<>();

    Map<ReactionId, Map<ReactionId, Edge>> build() {
      if (matcher.hasUntypedTriggers()) {
        reactions.forEach((id, reaction) -> metamodelsChangedBy
            .computeIfAbsent(id.specification(), specification -> new LinkedHashSet<>())
            .addAll(matcher.metamodelsOf(reaction.writes().signatures())));
      }
      Map<ReactionId, Map<ReactionId, Edge>> result = new LinkedHashMap<>();
      reactions.forEach((id, reaction) -> result.put(id, edgesFrom(reaction)));
      return result;
    }

    private Map<ReactionId, Edge> edgesFrom(ReactionFootprint reaction) {
      ReactionId from = reaction.id();
      Map<ReactionId, Set<ChangeSignature>> changesByTarget = new LinkedHashMap<>();
      // the changes that don't come from a fallback are the first ones
      for (ChangeSignature change : reaction.writes().signatures()) {
        for (ReactionId to : triggeredBy.computeIfAbsent(change, matcher::triggeredBy)) {
          changesByTarget.computeIfAbsent(to, id -> new LinkedHashSet<>()).add(change);
        }
      }
      if (matcher.hasUntypedTriggers()) {
        for (ChangeSignature change : reaction.writes().signatures()) {
          for (ReactionId to : matcher.triggeredInTransaction(
              change, metamodelsChangedBy.get(from.specification()))) {
            changesByTarget.computeIfAbsent(to, id -> new LinkedHashSet<>()).add(change);
          }
        }
      }
      Map<ReactionId, Edge> result = new LinkedHashMap<>();
      changesByTarget.forEach((to, changes) -> result.put(to, new Edge(from, to, changes)));
      return result;
    }
  }

  /**
   * Returns the footprints of all reactions.
   *
   * @return the footprints by the ID of the reaction
   */
  public Map<ReactionId, ReactionFootprint> reactions() {
    return unmodifiableMap(reactions);
  }

  /**
   * Returns all edges of the graph.
   *
   * @return the edges
   */
  public List<Edge> edges() {
    return edges.values().stream().flatMap(targets -> targets.values().stream()).toList();
  }

  /**
   * Returns the edges to the reactions that a reaction can make run.
   *
   * @param reaction the reaction
   * @return the edges that start at the reaction
   * @throws IllegalArgumentException if the reaction isn't in the graph
   */
  public Collection<Edge> edgesFrom(ReactionId reaction) {
    requireNonNull(reaction, "reaction");
    if (!edges.containsKey(reaction)) {
      throw new IllegalArgumentException("unknown reaction " + reaction);
    }
    return List.copyOf(edges.get(reaction).values());
  }

  /**
   * Returns the reactions that may trigger each other endlessly: the strongly connected components
   * with more than one reaction, or with a reaction that triggers itself. Fallbacks can connect
   * many reactions that have nothing to do with each other, so the components that only certain
   * edges connect are returned as well, although they are parts of the other ones.
   *
   * @return the possible cycles, the certain ones first
   */
  public List<Cycle> cycles() {
    List<Cycle> result = new ArrayList<>(new CycleFinder(this, true).cycles());
    Set<Set<ReactionId>> found = new HashSet<>();
    result.forEach(cycle -> found.add(cycle.reactions()));
    for (Cycle cycle : new CycleFinder(this, false).cycles()) {
      if (found.add(cycle.reactions())) {
        result.add(cycle);
      }
    }
    return List.copyOf(result);
  }

  /** Returns the edges from a reaction by the reaction they lead to, without copying them. */
  Map<ReactionId, Edge> edgesByTarget(ReactionId from) {
    return edges.get(from);
  }

  TriggerMatcher matcher() {
    return matcher;
  }

  /** Returns the change of the edge that needs no fallback and ignores no check of the trigger. */
  Optional<ChangeSignature> certainChangeOf(Edge edge) {
    ChangeSignature change = edge.changes().iterator().next();
    boolean certain = reasonsFor(edge.from(), change).isEmpty()
        && reasonsFor(change, edge.to()).isEmpty();
    return certain ? Optional.of(change) : Optional.empty();
  }

  /** Returns why the reaction may not make the change. */
  List<Imprecision> reasonsFor(ReactionId reaction, ChangeSignature change) {
    WriteFootprint writes = reactions.get(reaction).writes();
    if (writes.derivedSignatures().contains(change)) {
      return List.of();
    }
    for (Fallback fallback : writes.fallbacks()) {
      if (fallback.signatures().contains(change)) {
        return List.of(new Imprecision.AssumedChange(reaction, fallback));
      }
    }
    throw new IllegalArgumentException(reaction + " doesn't make the change " + change);
  }

  /** Returns why the change may not make the reaction run. */
  List<Imprecision> reasonsFor(ChangeSignature change, ReactionId reaction) {
    ReactionFootprint footprint = reactions.get(reaction);
    List<Imprecision> result = new ArrayList<>();
    for (TriggerImprecision check : footprint.triggerImprecisions()) {
      result.add(new Imprecision.IgnoredCheck(reaction, check));
    }
    if (footprint.untypedKinds().contains(change.kind())
        && !matcher.triggeredBy(change).contains(reaction)) {
      result.add(new Imprecision.OtherMetamodel(reaction));
    }
    return result;
  }
}
