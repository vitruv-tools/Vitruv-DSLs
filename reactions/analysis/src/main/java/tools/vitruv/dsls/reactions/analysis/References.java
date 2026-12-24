package tools.vitruv.dsls.reactions.analysis;

import java.util.Collection;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import tools.vitruv.dsls.common.elements.MetaclassReference;
import tools.vitruv.dsls.reactions.codegen.helper.ReactionsImportsHelper;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsImport;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsSegment;

/** Follows references in Reactions and fails if they can't be resolved. */
final class References {
  private References() {}

  static <T extends EObject> T requireResolved(T element, String description) {
    if (element == null || element.eIsProxy()) {
      throw new IllegalArgumentException("the " + description + " can't be resolved");
    }
    return element;
  }

  /** Returns the class in the index that the reference refers to. */
  static EClass classOf(MetaclassReference reference, MetamodelIndex index) {
    if (requireResolved(reference.getMetaclass(), "class") instanceof EClass eClass) {
      return index.eClass(MetaclassId.of(eClass));
    }
    throw new IllegalArgumentException(reference.getMetaclass().getName() + " is not a class");
  }

  /**
   * Checks the imports of the segments, because the import resolution of the language skips imports
   * that can't be resolved.
   */
  static void requireResolvableImports(
      Collection<ReactionsSegment> segments, boolean includeRoutinesOnly) {
    for (ReactionsSegment segment : segments) {
      for (ReactionsImport reactionsImport : segment.getReactionsImports()) {
        if ((includeRoutinesOnly || !reactionsImport.isRoutinesOnly())
            && !ReactionsImportsHelper.isResolvable(reactionsImport)) {
          throw new IllegalArgumentException(
              "an import of the reactions segment " + segment.getName() + " can't be resolved");
        }
      }
    }
  }
}
