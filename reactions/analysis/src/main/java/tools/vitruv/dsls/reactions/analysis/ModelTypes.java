package tools.vitruv.dsls.reactions.analysis;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.emf.ecore.EModelElement;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.common.types.JvmTypeParameter;
import org.eclipse.xtext.xbase.typesystem.references.LightweightTypeReference;

/** Tells which model elements a value of a Java type can be or contain. */
final class ModelTypes {
  /** Types that can hold any model element, but don't say so with a type argument. */
  private static final Set<String> CAN_HOLD_ANY_ELEMENT = Set.of(
      "java.lang.Object",
      "org.eclipse.emf.common.notify.Notifier",
      "org.eclipse.emf.ecore.EObject",
      "org.eclipse.emf.ecore.InternalEObject",
      "org.eclipse.emf.ecore.resource.Resource",
      "org.eclipse.emf.ecore.resource.ResourceSet");

  private static final String CORRESPONDENCES = "tools.vitruv.change.correspondence.";
  private static final String EXECUTION_STATE =
      "tools.vitruv.dsls.reactions.runtime.state.ReactionExecutionState";

  private final GeneratedApi api;
  private final Set<MetaclassId> anyClass;

  /**
   * Creates the type mapping.
   *
   * @param api the generated code of the metamodels
   * @param anyClass the classes that an element with an unknown class can have
   */
  ModelTypes(GeneratedApi api, Set<MetaclassId> anyClass) {
    this.api = api;
    this.anyClass = anyClass;
  }

  /** Returns the classes that an element with an unknown class can have. */
  Set<MetaclassId> anyClass() {
    return anyClass;
  }

  /**
   * Returns the classes of the elements that a value of the type can be or contain. An object of
   * another Java class doesn't count, even if one of its fields is a model element: the element was
   * passed to unknown code before, when the object got it.
   */
  Set<MetaclassId> classesIn(LightweightTypeReference type) {
    Set<MetaclassId> result = new LinkedHashSet<>();
    addClassesIn(type, result, 0);
    return result;
  }

  /** Returns whether code can use an object of the type to find and change correspondences. */
  static boolean givesCorrespondences(LightweightTypeReference type) {
    if (type == null || type.getType() == null) {
      return false;
    }
    String name = type.getType().getQualifiedName();
    return name.startsWith(CORRESPONDENCES) || name.equals(EXECUTION_STATE);
  }

  private void addClassesIn(LightweightTypeReference type, Set<MetaclassId> result, int depth) {
    if (type == null || type.isAny() || type.isPrimitive() || type.isWrapper()) {
      return;
    }
    if (type.isUnknown() || depth > 10) {
      result.addAll(anyClass);
    } else if (type.isWildcard()
        || type.getKind() == LightweightTypeReference.KIND_UNBOUND_TYPE_REFERENCE) {
      LightweightTypeReference bound = type.getUpperBoundSubstitute();
      if (bound == type) {
        result.addAll(anyClass);
      } else {
        addClassesIn(bound, result, depth + 1);
      }
    } else if (type.isMultiType()) {
      type.getMultiTypeComponents().forEach(part -> addClassesIn(part, result, depth + 1));
    } else if (type.isArray()) {
      addClassesIn(type.getComponentType(), result, depth + 1);
    } else if (type.getType() instanceof JvmTypeParameter) {
      addClassesOfTypeParameter(type, result, depth);
    } else {
      addClassesOfDeclaredType(type, result, depth);
    }
  }

  private void addClassesOfTypeParameter(
      LightweightTypeReference type, Set<MetaclassId> result, int depth) {
    List<LightweightTypeReference> bounds = type.getSuperTypes();
    if (bounds.isEmpty()) {
      result.addAll(anyClass);
    }
    bounds.forEach(bound -> addClassesIn(bound, result, depth + 1));
  }

  private void addClassesOfDeclaredType(
      LightweightTypeReference type, Set<MetaclassId> result, int depth) {
    String name = type.getType().getQualifiedName();
    Set<MetaclassId> classes = api.classesOf(name);
    if (!classes.isEmpty()) {
      result.addAll(classes);
    } else if (CAN_HOLD_ANY_ELEMENT.contains(name) || type.isRawType()
        || givesCorrespondences(type)) {
      result.addAll(anyClass);
    } else if (type.isSubtypeOf(EObject.class)) {
      if (!type.isSubtypeOf(EModelElement.class)) {
        addClassesOfUnknownElement(type, result);
      }
    } else {
      type.getTypeArguments().forEach(argument -> addClassesIn(argument, result, depth + 1));
      LightweightTypeReference iterable = type.getSuperType(Iterable.class);
      if (iterable != null && !iterable.getIdentifier().equals(type.getIdentifier())) {
        addClassesIn(iterable, result, depth + 1);
      }
    }
  }

  /** For example an implementation class, or a change, which refers to elements of any class. */
  private void addClassesOfUnknownElement(LightweightTypeReference type, Set<MetaclassId> result) {
    Set<MetaclassId> superclasses = new LinkedHashSet<>();
    for (LightweightTypeReference supertype : type.getAllSuperTypes()) {
      superclasses.addAll(api.classesOf(supertype.getType().getQualifiedName()));
    }
    result.addAll(superclasses.isEmpty() ? anyClass : superclasses);
  }
}
