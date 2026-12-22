package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import tools.vitruv.dsls.common.elements.MetaclassEReferenceReference;
import tools.vitruv.dsls.common.elements.MetaclassReference;
import tools.vitruv.dsls.common.elements.MetamodelImport;
import tools.vitruv.dsls.reactions.codegen.helper.ReactionsImportsHelper;
import tools.vitruv.dsls.reactions.language.ArbitraryModelChange;
import tools.vitruv.dsls.reactions.language.ElementChangeType;
import tools.vitruv.dsls.reactions.language.ElementCreationChangeType;
import tools.vitruv.dsls.reactions.language.ElementDeletionChangeType;
import tools.vitruv.dsls.reactions.language.ElementInsertionAsRootChangeType;
import tools.vitruv.dsls.reactions.language.ElementInsertionInListChangeType;
import tools.vitruv.dsls.reactions.language.ElementReferenceChangeType;
import tools.vitruv.dsls.reactions.language.ElementRemovalAsRootChangeType;
import tools.vitruv.dsls.reactions.language.ElementRemovalFromListChangeType;
import tools.vitruv.dsls.reactions.language.ElementReplacementChangeType;
import tools.vitruv.dsls.reactions.language.ModelAttributeChange;
import tools.vitruv.dsls.reactions.language.ModelAttributeInsertedChange;
import tools.vitruv.dsls.reactions.language.ModelAttributeRemovedChange;
import tools.vitruv.dsls.reactions.language.ModelAttributeReplacedChange;
import tools.vitruv.dsls.reactions.language.ModelElementChange;
import tools.vitruv.dsls.reactions.language.toplevelelements.Reaction;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsImport;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsSegment;
import tools.vitruv.dsls.reactions.language.toplevelelements.Trigger;

/**
 * Extracts from parsed Reactions which changes can make each reaction run.
 *
 * <p>The Reactions must be free of errors: a reaction that the parser couldn't read is missing in
 * the result. References that can't be resolved are reported with an
 * {@link IllegalArgumentException}, because ignoring them would make the result incomplete.
 *
 * <p>{@code after anychange} and element changes without a type are bounded by the source
 * metamodels of the segment. At runtime, such a trigger also accepts a change of another metamodel
 * if it is recorded in the same transaction as a change of a source metamodel. The footprint
 * doesn't contain those changes.
 */
public final class TriggerFootprintExtractor {
  private final MetamodelIndex index;

  /**
   * Creates an extractor.
   *
   * @param index the index of all metamodels that the Reactions use
   */
  public TriggerFootprintExtractor(MetamodelIndex index) {
    this.index = requireNonNull(index, "index");
  }

  /**
   * Returns the trigger footprints of all reactions that are active in the change propagation
   * specification generated for a segment: its own reactions and the imported ones, but not the
   * reactions that are overridden. Segments that are imported with {@code import routines} don't
   * contribute reactions.
   *
   * @param segment the segment
   * @return one footprint for each active reaction
   * @throws IllegalArgumentException if an import, a class or a feature can't be resolved or isn't
   *     in the index
   */
  public List<TriggerFootprint> footprintsOf(ReactionsSegment segment) {
    requireNonNull(segment, "segment");
    requireResolvableImports(segment);
    Set<String> sourceMetamodels = sourceMetamodelsOf(segment);
    List<TriggerFootprint> result = new ArrayList<>();
    for (Reaction reaction : ReactionsImportsHelper.getIncludedReactions(segment).keySet()) {
      result.add(footprintOf(reaction, sourceMetamodels));
    }
    return List.copyOf(result);
  }

  /** The import resolution of the language skips imports that can't be resolved. */
  private static void requireResolvableImports(ReactionsSegment segment) {
    for (ReactionsSegment included
        : ReactionsImportsHelper.getReactionsImportHierarchy(segment).values()) {
      for (ReactionsImport reactionsImport : included.getReactionsImports()) {
        if (!reactionsImport.isRoutinesOnly()
            && !ReactionsImportsHelper.isResolvable(reactionsImport)) {
          throw new IllegalArgumentException(
              "an import of the reactions segment " + included.getName() + " can't be resolved");
        }
      }
    }
  }

  private Set<String> sourceMetamodelsOf(ReactionsSegment segment) {
    Set<String> result = new LinkedHashSet<>();
    for (MetamodelImport source : segment.getFromMetamodels()) {
      EPackage ePackage = requireResolved(source.getPackage(), "source metamodel");
      String metamodel = Metamodels.rootPackage(ePackage).getNsURI();
      if (!index.metamodels().contains(metamodel)) {
        throw new IllegalArgumentException("unknown metamodel " + metamodel);
      }
      result.add(metamodel);
    }
    return result;
  }

  private TriggerFootprint footprintOf(Reaction reaction, Set<String> sourceMetamodels) {
    Trigger trigger = reaction.getTrigger();
    try {
      return new TriggerFootprint(
          reaction, signaturesOf(trigger, sourceMetamodels), imprecisionsOf(trigger));
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("trigger of the reaction " + reaction.getName()
          + " in the segment " + reaction.getReactionsSegment().getName() + ": " + e.getMessage(),
          e);
    }
  }

  private Set<ChangeSignature> signaturesOf(Trigger trigger, Set<String> sourceMetamodels) {
    return switch (trigger) {
      case ArbitraryModelChange anyChange -> allSignatures(sourceMetamodels);
      case ModelElementChange change
          when change.getChangeType() instanceof ElementReferenceChangeType referenceChange -> {
        MetaclassEReferenceReference changed = referenceChange.getFeature();
        yield featureSignatures(kindOf(change.getChangeType()), changed, changed.getFeature());
      }
      case ModelElementChange change ->
          elementSignatures(
              kindOf(change.getChangeType()), change.getElementType(), sourceMetamodels);
      case ModelAttributeChange change ->
          featureSignatures(
              kindOf(change), change.getFeature(), change.getFeature().getFeature());
      case null, default ->
          throw new IllegalArgumentException("unknown kind of trigger " + trigger);
    };
  }

  private Set<ChangeSignature> allSignatures(Set<String> metamodels) {
    Set<ChangeSignature> result = new LinkedHashSet<>();
    for (String metamodel : metamodels) {
      for (MetaclassId id : index.classesOf(metamodel)) {
        result.addAll(index.signaturesOf(id));
      }
    }
    return result;
  }

  private Set<ChangeSignature> elementSignatures(
      ChangeKind kind, MetaclassReference elementType, Set<String> sourceMetamodels) {
    Set<ChangeSignature> result = new LinkedHashSet<>();
    if (elementType != null) {
      result.add(ChangeSignature.ofElement(kind, classOf(elementType)));
    } else {
      for (String metamodel : sourceMetamodels) {
        result.add(ChangeSignature.ofAnyElement(kind, metamodel));
      }
    }
    return result;
  }

  /** Returns no signature if Vitruvius never records this kind of change for the feature. */
  private Set<ChangeSignature> featureSignatures(
      ChangeKind kind, MetaclassReference changedClass, EStructuralFeature changedFeature) {
    FeatureId id = FeatureId.of(requireResolved(changedFeature, "feature"));
    EClass eClass = classOf(changedClass);
    if (!index.changeKindsOf(id).contains(kind)) {
      return Set.of();
    }
    return Set.of(ChangeSignature.ofFeature(kind, eClass, index.feature(id)));
  }

  private Set<TriggerImprecision> imprecisionsOf(Trigger trigger) {
    Set<TriggerImprecision> result = EnumSet.noneOf(TriggerImprecision.class);
    if (trigger.getPrecondition() != null) {
      result.add(TriggerImprecision.PRECONDITION);
    }
    if (trigger instanceof ModelElementChange change
        && change.getElementType() != null
        && change.getChangeType() instanceof ElementReferenceChangeType referenceChange) {
      EReference reference = referenceChange.getFeature().getFeature();
      MetaclassId expected = MetaclassId.of(classOf(change.getElementType()));
      if (!index.isSubtypeOf(MetaclassId.of(reference.getEReferenceType()), expected)) {
        result.add(TriggerImprecision.ELEMENT_TYPE);
      }
    }
    return result;
  }

  private static ChangeKind kindOf(ElementChangeType changeType) {
    return switch (changeType) {
      case ElementCreationChangeType created -> ChangeKind.CREATED;
      case ElementDeletionChangeType deleted -> ChangeKind.DELETED;
      case ElementInsertionAsRootChangeType inserted -> ChangeKind.INSERTED_AS_ROOT;
      case ElementRemovalAsRootChangeType removed -> ChangeKind.REMOVED_AS_ROOT;
      case ElementInsertionInListChangeType inserted -> ChangeKind.INSERTED_IN;
      case ElementRemovalFromListChangeType removed -> ChangeKind.REMOVED_FROM;
      case ElementReplacementChangeType replaced -> ChangeKind.REPLACED_AT;
      case null, default ->
          throw new IllegalArgumentException("unknown kind of element change " + changeType);
    };
  }

  private static ChangeKind kindOf(ModelAttributeChange change) {
    return switch (change) {
      case ModelAttributeInsertedChange inserted -> ChangeKind.ATTRIBUTE_INSERTED;
      case ModelAttributeRemovedChange removed -> ChangeKind.ATTRIBUTE_REMOVED;
      case ModelAttributeReplacedChange replaced -> ChangeKind.ATTRIBUTE_REPLACED;
      default -> throw new IllegalArgumentException("unknown kind of attribute change " + change);
    };
  }

  /** Returns the class in the index that the trigger refers to. */
  private EClass classOf(MetaclassReference reference) {
    if (requireResolved(reference.getMetaclass(), "class") instanceof EClass eClass) {
      return index.eClass(MetaclassId.of(eClass));
    }
    throw new IllegalArgumentException(reference.getMetaclass().getName() + " is not a class");
  }

  private static <T extends EObject> T requireResolved(T element, String description) {
    if (element == null || element.eIsProxy()) {
      throw new IllegalArgumentException("the " + description + " can't be resolved");
    }
    return element;
  }
}
