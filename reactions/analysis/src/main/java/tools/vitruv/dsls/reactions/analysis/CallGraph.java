package tools.vitruv.dsls.reactions.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.xtext.common.types.JvmOperation;
import org.eclipse.xtext.resource.XtextResource;
import org.eclipse.xtext.xbase.jvmmodel.IJvmModelAssociations;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsSegment;
import tools.vitruv.dsls.reactions.language.toplevelelements.Routine;
import tools.vitruv.dsls.reactions.util.ReactionsLanguageUtil;

/** Finds the routines that a call can run, among the ones of a segment and its imports. */
final class CallGraph {
  /** A routine and the ones that override it have the same qualified name. */
  private final Map<String, List<Routine>> routinesByQualifiedName = new LinkedHashMap<>();

  CallGraph(Collection<ReactionsSegment> segments) {
    for (ReactionsSegment segment : segments) {
      for (Routine routine : segment.getRoutines()) {
        routinesByQualifiedName
            .computeIfAbsent(ReactionsLanguageUtil.getQualifiedName(routine),
                name -> new ArrayList<>())
            .add(routine);
      }
    }
  }

  List<Routine> routines() {
    return routinesByQualifiedName.values().stream().flatMap(List::stream).toList();
  }

  /**
   * Returns the routines that the method of a routines facade can run.
   *
   * @param facadeMethod the called method
   * @return the routine that the method was generated for, and the ones that override it or that it
   *     overrides
   */
  Collection<Routine> routinesCalledBy(JvmOperation facadeMethod) {
    List<Routine> result = routineOf(facadeMethod) instanceof Routine routine
        ? routinesByQualifiedName.get(ReactionsLanguageUtil.getQualifiedName(routine))
        : routinesNamed(facadeMethod.getSimpleName());
    if (result == null || result.isEmpty()) {
      throw new IllegalArgumentException(
          "the called routine " + facadeMethod.getSimpleName() + " can't be found");
    }
    return result;
  }

  private static Object routineOf(JvmOperation facadeMethod) {
    return facadeMethod.eResource() instanceof XtextResource resource
        ? resource.getResourceServiceProvider().get(IJvmModelAssociations.class)
            .getPrimarySourceElement(facadeMethod)
        : null;
  }

  /** For a facade that was loaded from compiled Java code, which doesn't know its routines. */
  private List<Routine> routinesNamed(String name) {
    return routines().stream().filter(routine -> routine.getName().equals(name)).toList();
  }
}
