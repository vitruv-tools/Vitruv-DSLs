package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.nodemodel.ICompositeNode;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import tools.vitruv.dsls.reactions.language.ArbitraryModelChange;
import tools.vitruv.dsls.reactions.language.toplevelelements.Reaction;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsSegment;
import tools.vitruv.dsls.reactions.util.ReactionsLanguageUtil;

/**
 * Extracts the footprints of all reactions and routines of a V-SUM.
 *
 * <p>The same conditions as for {@link TriggerFootprintExtractor} and
 * {@link WriteFootprintExtractor} apply: the Reactions must be free of errors, and the Java code
 * generated for the metamodels has to be available to their resource set.
 */
public final class FootprintExtractor {
  private final TriggerFootprintExtractor triggers;
  private final WriteFootprintExtractor code;

  /**
   * Creates an extractor.
   *
   * @param index the index of all metamodels that the Reactions use
   */
  public FootprintExtractor(MetamodelIndex index) {
    this.triggers = new TriggerFootprintExtractor(index);
    this.code = new WriteFootprintExtractor(index);
  }

  /**
   * Returns the footprints of all reactions and routines of the given segments and the segments
   * they import.
   *
   * @param segments the segments whose change propagation specifications the V-SUM uses. A segment
   *     that is only imported by others doesn't belong to them.
   * @return the footprints
   * @throws IllegalArgumentException if two segments have the same name, an import, a class or code
   *     can't be resolved, or a class or metamodel isn't in the index
   */
  public Footprints footprintsOf(Collection<ReactionsSegment> segments) {
    requireNonNull(segments, "segments");
    Set<String> names = new HashSet<>();
    List<ReactionFootprint> reactions = new ArrayList<>();
    List<RoutineFootprint> routines = new ArrayList<>();
    for (ReactionsSegment segment : segments) {
      String name = segment.getName();
      if (!names.add(name)) {
        throw new IllegalArgumentException("there are two reactions segments named " + name);
      }
      WriteFootprintExtractor.SegmentEffects effects = code.effectsOf(segment);
      for (TriggerFootprint trigger : triggers.footprintsOf(segment)) {
        reactions.add(footprintOf(name, trigger, effects.reactions().get(trigger.reaction())));
      }
      effects.routines().forEach((routine, codeEffects) -> routines.add(new RoutineFootprint(
          new RoutineId(name, routine.getReactionsSegment().getName(),
              ReactionsLanguageUtil.getDisplayName(routine)),
          lineOf(routine), codeEffects.reads(), codeEffects.writeFootprint())));
    }
    return new Footprints(reactions, routines);
  }

  private static ReactionFootprint footprintOf(
      String specification, TriggerFootprint trigger, CodeEffects effects) {
    Reaction reaction = trigger.reaction();
    ReactionId id = new ReactionId(specification, reaction.getReactionsSegment().getName(),
        ReactionsLanguageUtil.getDisplayName(reaction));
    return new ReactionFootprint(id, lineOf(reaction), trigger.signatures(),
        untypedKindsOf(trigger), trigger.imprecisions(), effects.reads(),
        effects.writeFootprint());
  }

  private static Set<ChangeKind> untypedKindsOf(TriggerFootprint trigger) {
    if (trigger.reaction().getTrigger() instanceof ArbitraryModelChange) {
      return EnumSet.allOf(ChangeKind.class);
    }
    Set<ChangeKind> result = EnumSet.noneOf(ChangeKind.class);
    trigger.signatures().stream()
        .filter(ChangeSignature::isAnyClass)
        .forEach(signature -> result.add(signature.kind()));
    return result;
  }

  private static int lineOf(EObject declaration) {
    ICompositeNode node = NodeModelUtils.findActualNodeFor(declaration);
    return node == null ? 0 : node.getStartLine();
  }
}
