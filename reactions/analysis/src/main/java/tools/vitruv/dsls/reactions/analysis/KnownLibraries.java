package tools.vitruv.dsls.reactions.analysis;

import java.util.Set;
import org.eclipse.xtext.common.types.JvmDeclaredType;
import org.eclipse.xtext.common.types.JvmOperation;

/**
 * What the methods of Java, Xbase, Guava and EMF do with the objects they get. The code of these
 * libraries is known not to change model elements, except through the collections and methods
 * listed here.
 */
final class KnownLibraries {
  private static final String EMF = "org.eclipse.emf.";
  private static final Set<String> PACKAGES = Set.of(
      "java.io", "java.lang", "java.math", "java.nio.file", "java.text", "java.time", "java.util",
      "java.util.regex", "java.util.stream", "com.google.common.base", "com.google.common.collect",
      "org.eclipse.xtext.xbase.lib", EMF + "common.util", "org.apache.log4j",
      "org.apache.logging.log4j");

  /** Types whose methods run code that was written elsewhere. */
  private static final Set<String> CALLBACKS = Set.of(
      "java.lang.Runnable", "com.google.common.base.Function", "com.google.common.base.Predicate",
      "com.google.common.base.Supplier", "org.eclipse.xtext.xbase.lib.Functions",
      "org.eclipse.xtext.xbase.lib.Procedures");

  private static final Set<String> READ_ONLY_TYPES =
      Set.of("tools.vitruv.dsls.reactions.runtime.helper.PersistenceHelper");

  private static final Set<String> READ_ONLY_EOBJECT_METHODS = Set.of(
      "eAllContents", "eClass", "eContainer", "eContainingFeature", "eContainmentFeature",
      "eContents", "eCrossReferences", "eGet", "eIsProxy", "eIsSet", "eResource");

  private static final Set<String> READ_ONLY_RESOURCE_METHODS = Set.of(
      "getAllContents", "getContents", "getEObject", "getErrors", "getResourceSet", "getResources",
      "getURI", "getURIConverter", "getURIFragment", "getWarnings", "isLoaded", "isModified");

  private static final Set<String> ADDING = Set.of(
      "add", "addAll", "addAllUnique", "addElement", "addFirst", "addLast", "addUnique",
      "insertElementAt", "offer", "offerFirst", "offerLast", "operator_add", "push");

  private static final Set<String> REMOVING = Set.of(
      "clear", "consumingIterable", "consumingIterator", "operator_remove", "poll", "pollFirst",
      "pollFirstEntry", "pollLast", "pollLastEntry", "pop", "remove", "removeAll",
      "removeAllElements", "removeElement", "removeElementAt", "removeFirst",
      "removeFirstOccurrence", "removeIf", "removeKey", "removeLast", "removeLastOccurrence",
      "retainAll");

  /** Methods that replace values, or change their order, which can be recorded as replacing. */
  private static final Set<String> REPLACING = Set.of(
      "compute", "computeIfAbsent", "computeIfPresent", "fill", "merge", "move", "put", "putAll",
      "putIfAbsent", "replace", "replaceAll", "replaceValues", "reverse", "rotate", "set",
      "setEList", "setElementAt", "setSize", "setUnique", "setValue", "shuffle", "sortInplace",
      "sortInplaceBy", "swap");

  /**
   * Methods whose result can write through to the collections they get. {@code toList} and
   * {@code toSet} return the collection itself if it already has the right type.
   */
  private static final Set<String> VIEWS = Set.of(
      "asList", "concat", "descendingIterator", "descendingKeySet", "descendingMap",
      "descendingSet", "drop", "dropWhile", "entrySet", "filter", "filterNull", "headMap",
      "headSet", "iterator", "keySet", "limit", "listIterator", "map", "mapValues",
      "navigableKeySet", "operator_doubleArrow", "operator_plus", "reject", "reverseView",
      "reversed", "skip", "subList", "subMap", "subSet", "tail", "tailMap", "tailSet", "take",
      "takeWhile", "toIterable", "toList", "toSet", "transform", "union", "values");

  /** Methods that return a new collection, besides the ones whose name starts with "new". */
  private static final Set<String> COPIES = Set.of(
      "clone", "copyOf", "emptyList", "emptyMap", "emptySet", "groupBy", "immutableCopy", "of",
      "singleton", "singletonList", "sort", "sortBy", "sortWith", "toEList", "toInvertedMap",
      "toMap");

  private KnownLibraries() {}

  /** Returns whether the type belongs to a library and doesn't run code from elsewhere. */
  static boolean contains(JvmDeclaredType type) {
    JvmDeclaredType outermost = outermost(type);
    return PACKAGES.contains(outermost.getPackageName())
        && !CALLBACKS.contains(outermost.getQualifiedName());
  }

  /** Returns whether the method, which isn't one of a collection, only reads model elements. */
  static boolean isReadOnly(JvmOperation operation) {
    String type = operation.getDeclaringType().getQualifiedName();
    String name = operation.getSimpleName();
    if (type.startsWith(EMF + "ecore.resource.")) {
      return READ_ONLY_RESOURCE_METHODS.contains(name);
    }
    return READ_ONLY_TYPES.contains(type)
        || type.equals(EMF + "ecore.EObject") && READ_ONLY_EOBJECT_METHODS.contains(name);
  }

  static boolean changesCollection(JvmOperation operation) {
    String name = operation.getSimpleName();
    return addsOnly(operation) || removesOnly(operation) || REPLACING.contains(name)
        // the methods of the same name in Xbase return a sorted copy
        || name.equals("sort") && !returnsValue(operation);
  }

  static boolean addsOnly(JvmOperation operation) {
    return ADDING.contains(operation.getSimpleName());
  }

  static boolean removesOnly(JvmOperation operation) {
    return REMOVING.contains(operation.getSimpleName());
  }

  static boolean returnsView(JvmOperation operation) {
    return VIEWS.contains(operation.getSimpleName());
  }

  static boolean returnsCopy(JvmOperation operation) {
    String name = operation.getSimpleName();
    return COPIES.contains(name) || name.startsWith("new");
  }

  private static boolean returnsValue(JvmOperation operation) {
    return !"void".equals(operation.getReturnType().getQualifiedName());
  }

  private static JvmDeclaredType outermost(JvmDeclaredType type) {
    JvmDeclaredType result = type;
    while (result.eContainer() instanceof JvmDeclaredType outer) {
      result = outer;
    }
    return result;
  }
}
