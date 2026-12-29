package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.common.types.JvmOperation;
import tools.vitruv.dsls.common.elements.MetamodelImport;
import tools.vitruv.dsls.reactions.codegen.helper.ReactionsImportsHelper;
import tools.vitruv.dsls.reactions.language.toplevelelements.Reaction;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsSegment;
import tools.vitruv.dsls.reactions.language.toplevelelements.Routine;

/**
 * Extracts the {@link WriteFootprint}s of reactions and routines.
 *
 * <p>The Java code generated for the metamodels has to be available to the resource set of the
 * Reactions, because their code can only be resolved with it.
 */
public final class WriteFootprintExtractor {
  private final MetamodelIndex index;
  private final GeneratedApi api;
  private final WriteEffects effects;

  /**
   * Creates an extractor.
   *
   * @param index the index of all metamodels that the Reactions use
   */
  public WriteFootprintExtractor(MetamodelIndex index) {
    this.index = requireNonNull(index, "index");
    this.api = new GeneratedApi(index);
    this.effects = new WriteEffects(index);
  }

  /**
   * Returns the write footprints of all reactions that are active in the change propagation
   * specification generated for a segment, and of all routines of the segment and the segments it
   * imports. If a routine is overridden, calls of it are assumed to run the original as well as
   * every routine that overrides it.
   *
   * @param segment the segment
   * @return the footprints
   * @throws IllegalArgumentException if an import, a class or code can't be resolved, or a class or
   *     metamodel isn't in the index
   */
  public WriteFootprints footprintsOf(ReactionsSegment segment) {
    SegmentEffects effectsOfSegment = effectsOf(segment);
    Map<Reaction, WriteFootprint> reactions = new LinkedHashMap<>();
    effectsOfSegment.reactions().forEach(
        (reaction, code) -> reactions.put(reaction, code.writeFootprint()));
    Map<Routine, WriteFootprint> routines = new LinkedHashMap<>();
    effectsOfSegment.routines().forEach(
        (routine, code) -> routines.put(routine, code.writeFootprint()));
    return new WriteFootprints(reactions, routines);
  }

  /** The effects of the code of a segment, each including the routines it calls. */
  record SegmentEffects(Map<Reaction, CodeEffects> reactions, Map<Routine, CodeEffects> routines) {}

  /** Like {@link #footprintsOf}, but also returns what the code reads. */
  SegmentEffects effectsOf(ReactionsSegment segment) {
    requireNonNull(segment, "segment");
    Set<ReactionsSegment> segments = new LinkedHashSet<>(
        ReactionsImportsHelper.getRoutinesImportHierarchy(segment).values());
    References.requireResolvableImports(segments, true);
    CodeAnalyzer.Context context = new CodeAnalyzer.Context(
        index, api, new ModelTypes(api, classesUsedBy(segments)), effects);
    CallGraph callGraph = new CallGraph(segments);
    Map<Routine, CodeEffects> routines = new LinkedHashMap<>();
    for (Routine routine : callGraph.routines()) {
      routines.put(routine, analyze(context, routine.getReactionsSegment(), "routine",
          routine.getName(), routine));
    }
    Map<Reaction, CodeEffects> reactionsWithCalls = new LinkedHashMap<>();
    for (Reaction reaction : ReactionsImportsHelper.getIncludedReactions(segment).keySet()) {
      CodeEffects own = analyze(context, reaction.getReactionsSegment(), "reaction",
          reaction.getName(), reaction);
      reactionsWithCalls.put(reaction, withCalledRoutines(own, routines, callGraph));
    }
    Map<Routine, CodeEffects> routinesWithCalls = new LinkedHashMap<>();
    routines.forEach((routine, own) ->
        routinesWithCalls.put(routine, withCalledRoutines(own, routines, callGraph)));
    return new SegmentEffects(reactionsWithCalls, routinesWithCalls);
  }

  /** Returns the classes of all source and target metamodels, for elements of unknown class. */
  private Set<MetaclassId> classesUsedBy(Collection<ReactionsSegment> segments) {
    Set<MetaclassId> result = new LinkedHashSet<>();
    for (ReactionsSegment segment : segments) {
      List<MetamodelImport> metamodels = new ArrayList<>(segment.getFromMetamodels());
      metamodels.addAll(segment.getToMetamodels());
      for (MetamodelImport metamodel : metamodels) {
        String namespace = Metamodels.rootPackage(
            References.requireResolved(metamodel.getPackage(), "metamodel")).getNsURI();
        if (!index.metamodels().contains(namespace)) {
          throw new IllegalArgumentException("unknown metamodel " + namespace);
        }
        result.addAll(index.classesOf(namespace));
      }
    }
    return result;
  }

  private static CodeEffects analyze(CodeAnalyzer.Context context, ReactionsSegment segment,
      String kind, String name, EObject code) {
    try {
      return new CodeAnalyzer(context, segment.getName(), code).analyze();
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("the " + kind + " " + name + " in the segment "
          + segment.getName() + ": " + e.getMessage(), e);
    }
  }

  /**
   * Adds everything that the called routines do, and the ones they call. Every routine is visited
   * once, so recursion doesn't matter.
   */
  private static CodeEffects withCalledRoutines(
      CodeEffects own, Map<Routine, CodeEffects> routines, CallGraph callGraph) {
    Set<ChangeSignature> signatures = new LinkedHashSet<>();
    Set<CorrespondenceChange> correspondenceChanges = new LinkedHashSet<>();
    List<Fallback> fallbacks = new ArrayList<>();
    Set<MetaclassId> readClasses = new LinkedHashSet<>();
    Set<FeatureId> readFeatures = new LinkedHashSet<>();
    Set<CodeEffects> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    Deque<CodeEffects> pending = new ArrayDeque<>();
    pending.add(own);
    while (!pending.isEmpty()) {
      CodeEffects current = pending.poll();
      if (visited.add(current)) {
        signatures.addAll(current.signatures());
        correspondenceChanges.addAll(current.correspondenceChanges());
        fallbacks.addAll(current.fallbacks());
        readClasses.addAll(current.reads().classes());
        readFeatures.addAll(current.reads().features());
        for (JvmOperation call : current.calls()) {
          callGraph.routinesCalledBy(call).forEach(routine -> pending.add(routines.get(routine)));
        }
      }
    }
    return new CodeEffects(signatures, correspondenceChanges, fallbacks,
        new ReadFootprint(readClasses, readFeatures), own.calls());
  }
}
