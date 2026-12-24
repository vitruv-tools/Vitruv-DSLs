package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.vitruv.change.propagation.ChangePropagationMode;

/**
 * Answers what a change of a model or of a metamodel can affect in a V-SUM.
 *
 * <p>The answers are over-approximations: they can contain reactions and changes that never happen,
 * because the conditions in the code aren't evaluated. {@link WitnessChain#isCertain()} tells which
 * ones don't depend on a fallback or on an ignored check of a trigger.
 *
 * <p>The analysis is immutable and can be shared between threads.
 */
public final class ImpactAnalysis {
  private final MetamodelIndex index;
  private final Footprints footprints;
  private final ReactionGraph graph;

  /**
   * Creates the analysis and builds the reaction graph.
   *
   * @param index the index of the metamodels
   * @param footprints the footprints of all reactions and routines of the V-SUM
   * @throws IllegalArgumentException if two reactions have the same ID, or a class or feature
   *     isn't in the index
   */
  public ImpactAnalysis(MetamodelIndex index, Footprints footprints) {
    this.index = requireNonNull(index, "index");
    this.footprints = requireNonNull(footprints, "footprints");
    this.graph = new ReactionGraph(index, footprints.reactions());
  }

  /**
   * Returns which reactions can make which other reactions run.
   *
   * @return the graph
   */
  public ReactionGraph graph() {
    return graph;
  }

  /**
   * Returns everything that changes can cause.
   *
   * @param changes the signatures of all changes that are made together, in one transaction. When
   *     an element is deleted, for example, that includes removing it from its container.
   * @param mode how the V-SUM propagates changes. With {@link ChangePropagationMode#SINGLE_STEP},
   *     only the reactions run that the changes trigger directly.
   * @return the reactions that can run and the changes that can happen
   * @throws IllegalArgumentException if a class or feature isn't in the index
   */
  public ChangeImpact impactOf(Collection<ChangeSignature> changes, ChangePropagationMode mode) {
    requireNonNull(changes, "changes");
    return new Propagation(graph, requireNonNull(mode, "mode")).impactOf(changes);
  }

  /**
   * Returns the reactions and routines that deal with instances of a class, for example to find out
   * what has to be checked when the class changes in the metamodel. That includes the ones that
   * deal with a subclass or superclass, whose instances can also be instances of the class.
   *
   * @param metaclass the class
   * @param mode how the V-SUM propagates changes
   * @return the reactions and routines, and everything the reactions can cause
   * @throws IllegalArgumentException if the class isn't in the index
   */
  public SpecificationImpact impactOf(MetaclassId metaclass, ChangePropagationMode mode) {
    return impactOfMentions(
        MentionFinder.of(requireNonNull(metaclass, "class"), index), mode);
  }

  /**
   * Returns the reactions and routines that deal with a feature, for example to find out what has
   * to be checked when the feature changes in the metamodel.
   *
   * @param feature the feature
   * @param mode how the V-SUM propagates changes
   * @return the reactions and routines, and everything the reactions can cause
   * @throws IllegalArgumentException if the feature isn't in the index
   */
  public SpecificationImpact impactOf(FeatureId feature, ChangePropagationMode mode) {
    index.feature(feature); // fails if it is unknown
    return impactOfMentions(MentionFinder.of(feature), mode);
  }

  /**
   * Returns the pairs of reactions that can both run because of the same change and make the same
   * change. Reactions that run because of different changes in one transaction, such as deleting an
   * element and removing it from its container, aren't compared.
   *
   * @param mode how the V-SUM propagates changes. With {@link ChangePropagationMode#SINGLE_STEP},
   *     both reactions are triggered by the start change itself. The other modes also find
   *     reactions that a chain of other reactions leads to, which is true for many pairs in a V-SUM
   *     with cycles.
   * @return the possible conflicts, the certain ones first
   */
  public List<Conflict> conflicts(ChangePropagationMode mode) {
    return new ConflictFinder(index, graph, requireNonNull(mode, "mode")).conflicts();
  }

  private SpecificationImpact impactOfMentions(
      MentionFinder finder, ChangePropagationMode mode) {
    requireNonNull(mode, "mode");
    Map<ReactionId, Mention> reactions = new LinkedHashMap<>();
    Map<ReactionId, WitnessChain> chains = new LinkedHashMap<>();
    for (ReactionFootprint reaction : footprints.reactions()) {
      Mention mention = finder.in(reaction);
      if (!mention.isEmpty()) {
        reactions.put(reaction.id(), mention);
        chains.put(reaction.id(), chainFrom(reaction.id(), mention));
      }
    }
    Map<RoutineId, Mention> routines = new LinkedHashMap<>();
    for (RoutineFootprint routine : footprints.routines()) {
      Mention mention = finder.in(routine);
      if (!mention.isEmpty()) {
        routines.put(routine.id(), mention);
      }
    }
    return new SpecificationImpact(
        reactions, routines, new Propagation(graph, mode).impactOf(chains));
  }

  private static WitnessChain chainFrom(ReactionId reaction, Mention mention) {
    List<Imprecision> reasons = mention.isCertain() ? List.of()
        : List.of(new Imprecision.AssumedChange(reaction, mention.fallbacks().get(0)));
    return new WitnessChain(null, List.of(), List.of()).running(reaction, reasons);
  }
}
