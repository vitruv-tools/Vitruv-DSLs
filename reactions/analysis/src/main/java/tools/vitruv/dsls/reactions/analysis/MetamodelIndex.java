package tools.vitruv.dsls.reactions.analysis;

import static java.util.Collections.unmodifiableCollection;
import static java.util.Collections.unmodifiableSet;
import static java.util.Objects.requireNonNull;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.EcorePackage;

/**
 * The facts about the metamodels of a V-SUM that the impact analysis needs to match change
 * signatures soundly: subtypes, opposites, containments and what instances of a class can reach.
 *
 * <p>The index contains all classes of the given metamodels and of every metamodel they depend on
 * through supertypes or reference types. Classes and features are identified by
 * {@link MetaclassId} and {@link FeatureId}. {@code EObject} ({@link #EOBJECT}) is treated as the
 * supertype of every class. Asking for a class or feature that isn't in the index throws an
 * {@link IllegalArgumentException}.
 *
 * <p>All answers are over-approximations where they can't be exact: a class stands for its
 * instances, which can be instances of any of its subclasses.
 *
 * <p>The index is immutable and can be shared between threads.
 */
public final class MetamodelIndex {
  /** The ID of {@code EObject}, the implicit supertype of every class. */
  public static final MetaclassId EOBJECT = MetaclassId.of(EcorePackage.Literals.EOBJECT);

  private static final Set<ChangeKind> ELEMENT_KINDS = unmodifiableSet(EnumSet.of(
      ChangeKind.CREATED,
      ChangeKind.DELETED,
      ChangeKind.INSERTED_AS_ROOT,
      ChangeKind.REMOVED_AS_ROOT));
  private static final Set<ChangeKind> SINGLE_ATTRIBUTE_KINDS =
      unmodifiableSet(EnumSet.of(ChangeKind.ATTRIBUTE_REPLACED));
  private static final Set<ChangeKind> MANY_ATTRIBUTE_KINDS = unmodifiableSet(
      EnumSet.of(ChangeKind.ATTRIBUTE_INSERTED, ChangeKind.ATTRIBUTE_REMOVED));
  private static final Set<ChangeKind> SINGLE_REFERENCE_KINDS =
      unmodifiableSet(EnumSet.of(ChangeKind.REPLACED_AT));
  private static final Set<ChangeKind> MANY_REFERENCE_KINDS =
      unmodifiableSet(EnumSet.of(ChangeKind.INSERTED_IN, ChangeKind.REMOVED_FROM));

  private final Map<String, EPackage> metamodels;
  private final Map<MetaclassId, EClass> classes;
  private final Map<MetaclassId, String> metamodelOfClass;
  private final Map<MetaclassId, Set<String>> namespacesOfClass;
  private final Set<String> namespaces;
  private final Map<MetaclassId, Set<MetaclassId>> supertypes;
  private final Map<MetaclassId, Set<MetaclassId>> subtypes;
  private final Map<FeatureId, EStructuralFeature> features;
  private final Map<FeatureId, MetaclassId> containmentTypes;

  private MetamodelIndex(Collection<? extends EPackage> packages) {
    Map<String, EPackage> foundMetamodels = new LinkedHashMap<>();
    Map<MetaclassId, EClass> foundClasses = new LinkedHashMap<>();
    collectClasses(packages, foundMetamodels, foundClasses);
    foundClasses.putIfAbsent(EOBJECT, EcorePackage.Literals.EOBJECT);
    this.metamodels = foundMetamodels;
    this.classes = foundClasses;

    this.metamodelOfClass = new LinkedHashMap<>();
    this.namespacesOfClass = new LinkedHashMap<>();
    this.supertypes = new LinkedHashMap<>();
    this.features = new LinkedHashMap<>();
    this.containmentTypes = new LinkedHashMap<>();
    Set<String> allNamespaces = new LinkedHashSet<>(foundMetamodels.keySet());
    Map<MetaclassId, Set<MetaclassId>> foundSubtypes = new LinkedHashMap<>();
    for (Map.Entry<MetaclassId, EClass> entry : classes.entrySet()) {
      MetaclassId id = entry.getKey();
      EClass eClass = entry.getValue();
      metamodelOfClass.put(id, Metamodels.rootNsUri(eClass));
      Set<String> classNamespaces = new LinkedHashSet<>(Metamodels.packageNsUris(eClass));
      namespacesOfClass.put(id, unmodifiableSet(classNamespaces));
      allNamespaces.addAll(classNamespaces);
      foundSubtypes.put(id, new LinkedHashSet<>());
      for (EStructuralFeature feature : eClass.getEStructuralFeatures()) {
        FeatureId featureId = FeatureId.of(feature);
        features.putIfAbsent(featureId, feature);
        if (feature instanceof EReference reference) {
          MetaclassId typeId = indexedTypeOf(reference, classes.keySet());
          if (reference.isContainment()) {
            containmentTypes.putIfAbsent(featureId, typeId);
          }
        }
      }
    }
    this.namespaces = unmodifiableSet(allNamespaces);
    for (Map.Entry<MetaclassId, EClass> entry : classes.entrySet()) {
      MetaclassId id = entry.getKey();
      Set<MetaclassId> classSupertypes = indexedSupertypesOf(entry.getValue(), classes.keySet());
      supertypes.put(id, unmodifiableSet(classSupertypes));
      for (MetaclassId supertype : classSupertypes) {
        foundSubtypes.get(supertype).add(id);
      }
    }
    this.subtypes = new LinkedHashMap<>();
    foundSubtypes.forEach((id, classSubtypes) -> subtypes.put(id, unmodifiableSet(classSubtypes)));
  }

  /**
   * Builds the index for the given metamodels. Metamodels that they depend on through supertypes
   * or reference types are indexed as well.
   *
   * @param metamodels the packages of the metamodels; for a subpackage, its whole metamodel (the
   *     root package and all its subpackages) is indexed
   * @return the index
   * @throws IllegalArgumentException if a supertype or reference type can't be resolved or is
   *     missing in the indexed copy of its metamodel, or a package has no namespace URI
   */
  public static MetamodelIndex of(Collection<? extends EPackage> metamodels) {
    requireNonNull(metamodels, "metamodels");
    return new MetamodelIndex(metamodels);
  }

  private static void collectClasses(Collection<? extends EPackage> packages,
      Map<String, EPackage> foundMetamodels, Map<MetaclassId, EClass> foundClasses) {
    Deque<EPackage> pendingRoots = new ArrayDeque<>();
    for (EPackage ePackage : packages) {
      pendingRoots.add(Metamodels.rootPackage(requireNonNull(ePackage, "metamodel")));
    }
    while (!pendingRoots.isEmpty()) {
      EPackage root = pendingRoots.poll();
      if (root.getNsURI() == null) {
        throw new IllegalArgumentException("package " + root.getName() + " has no namespace URI");
      }
      if (foundMetamodels.putIfAbsent(root.getNsURI(), root) != null) {
        continue;
      }
      for (EClass eClass : classesIn(root)) {
        foundClasses.putIfAbsent(MetaclassId.of(eClass), eClass);
        pendingRoots.addAll(rootPackagesUsedBy(eClass));
      }
    }
  }

  /** Returns the root packages of the supertypes and reference types of the class. */
  private static List<EPackage> rootPackagesUsedBy(EClass eClass) {
    List<EPackage> result = new ArrayList<>();
    for (EClass supertype : eClass.getESuperTypes()) {
      result.add(rootPackageOf(supertype, eClass));
    }
    for (EReference reference : eClass.getEReferences()) {
      EClass type = typeOf(reference);
      if (!MetaclassId.of(type).equals(EOBJECT)) {
        result.add(rootPackageOf(type, eClass));
      }
    }
    return result;
  }

  /**
   * Returns the type of the reference. It is missing in the indexed classes if another copy of its
   * metamodel without that class was indexed first.
   */
  private static MetaclassId indexedTypeOf(EReference reference, Set<MetaclassId> indexed) {
    MetaclassId typeId = MetaclassId.of(typeOf(reference));
    if (!indexed.contains(typeId)) {
      throw new IllegalArgumentException("type " + typeId + " of reference "
          + FeatureId.of(reference) + " is not in its metamodel");
    }
    return typeId;
  }

  /**
   * Returns all supertypes of the class, including {@link #EOBJECT} for every class but
   * {@code EObject}. One is missing in the indexed classes if another copy of its metamodel without
   * that class was indexed first.
   */
  private static Set<MetaclassId> indexedSupertypesOf(EClass eClass, Set<MetaclassId> indexed) {
    MetaclassId id = MetaclassId.of(eClass);
    Set<MetaclassId> result = new LinkedHashSet<>();
    if (id.equals(EOBJECT)) {
      return result;
    }
    for (EClass supertype : eClass.getEAllSuperTypes()) {
      MetaclassId supertypeId = MetaclassId.of(supertype);
      if (!indexed.contains(supertypeId)) {
        throw new IllegalArgumentException(
            "supertype " + supertypeId + " of " + id + " is not in its metamodel");
      }
      result.add(supertypeId);
    }
    result.add(EOBJECT);
    return result;
  }

  private static List<EClass> classesIn(EPackage ePackage) {
    List<EClass> result = new ArrayList<>();
    for (EClassifier classifier : ePackage.getEClassifiers()) {
      if (classifier instanceof EClass eClass) {
        result.add(eClass);
      }
    }
    for (EPackage subpackage : ePackage.getESubpackages()) {
      result.addAll(classesIn(subpackage));
    }
    return result;
  }

  private static EPackage rootPackageOf(EClass type, EClass usedBy) {
    if (type.eIsProxy() || type.getEPackage() == null) {
      throw new IllegalArgumentException(
          "class " + usedBy.getName() + " uses a class that can't be resolved: " + type);
    }
    return Metamodels.rootPackage(type.getEPackage());
  }

  private static EClass typeOf(EReference reference) {
    EClass type = reference.getEReferenceType();
    if (type == null || type.eIsProxy() || type.getEPackage() == null) {
      throw new IllegalArgumentException("the type of reference "
          + reference.getEContainingClass().getName() + "." + reference.getName()
          + " can't be resolved");
    }
    return type;
  }

  /**
   * Returns the metamodels in the index, including the ones the given metamodels depend on.
   *
   * @return the namespace URIs of the root packages
   */
  public Set<String> metamodels() {
    return unmodifiableSet(metamodels.keySet());
  }

  /**
   * Returns the root packages of the {@link #metamodels()}, in the same order.
   *
   * @return the root packages
   */
  public Collection<EPackage> rootPackages() {
    return unmodifiableCollection(metamodels.values());
  }

  /**
   * Returns all classes in the index, including {@link #EOBJECT}.
   *
   * @return the IDs of the classes
   */
  public Set<MetaclassId> classes() {
    return unmodifiableSet(classes.keySet());
  }

  /**
   * Returns the classes of a metamodel or of one of its subpackages.
   *
   * @param namespace the namespace URI of a root package or a subpackage
   * @return the classes in that package and its subpackages
   */
  public Set<MetaclassId> classesOf(String namespace) {
    requireNamespace(namespace);
    Set<MetaclassId> result = new LinkedHashSet<>();
    for (MetaclassId id : classes.keySet()) {
      if (belongsTo(id, namespace)) {
        result.add(id);
      }
    }
    return unmodifiableSet(result);
  }

  /**
   * Returns whether the index contains the given class.
   *
   * @param id the class
   * @return {@code true} if the class is in the index
   */
  public boolean contains(MetaclassId id) {
    return classes.containsKey(id);
  }

  /**
   * Returns the class with the given ID.
   *
   * @param id the class
   * @return the class
   */
  public EClass eClass(MetaclassId id) {
    requireClass(id);
    return classes.get(id);
  }

  /**
   * Returns the feature with the given ID.
   *
   * @param id the feature
   * @return the feature
   */
  public EStructuralFeature feature(FeatureId id) {
    requireNonNull(id, "feature");
    EStructuralFeature feature = features.get(id);
    if (feature == null) {
      throw new IllegalArgumentException("unknown feature " + id);
    }
    return feature;
  }

  /**
   * Returns the metamodel of a class.
   *
   * @param id the class
   * @return the namespace URI of the root package of the class
   */
  public String metamodelOf(MetaclassId id) {
    requireClass(id);
    return metamodelOfClass.get(id);
  }

  /**
   * Returns all supertypes of a class, transitively and across packages and metamodels.
   *
   * @param id the class
   * @return the supertypes, without the class itself; {@link #EOBJECT} for every class but
   *     {@code EObject}
   */
  public Set<MetaclassId> supertypesOf(MetaclassId id) {
    requireClass(id);
    return supertypes.get(id);
  }

  /**
   * Returns all subtypes of a class, transitively and across packages and metamodels.
   *
   * @param id the class
   * @return the subtypes, without the class itself; every other class for {@link #EOBJECT}
   */
  public Set<MetaclassId> subtypesOf(MetaclassId id) {
    requireClass(id);
    return subtypes.get(id);
  }

  /**
   * Returns whether a class is a subtype of another one or the same class.
   *
   * @param subtype the possible subtype
   * @param supertype the possible supertype
   * @return {@code true} if every instance of {@code subtype} is an instance of {@code supertype}
   */
  public boolean isSubtypeOf(MetaclassId subtype, MetaclassId supertype) {
    requireClass(subtype);
    requireClass(supertype);
    return subtype.equals(supertype) || supertypes.get(subtype).contains(supertype);
  }

  /**
   * Returns whether an element can be an instance of both classes: one is a subtype of the other,
   * or they have a common subclass.
   *
   * @param first one class
   * @param second the other class
   * @return {@code true} if the classes can have a common instance
   */
  public boolean canHaveCommonInstance(MetaclassId first, MetaclassId second) {
    if (isSubtypeOf(first, second) || isSubtypeOf(second, first)) {
      return true;
    }
    Set<MetaclassId> subtypesOfFirst = subtypes.get(first);
    return subtypes.get(second).stream().anyMatch(subtypesOfFirst::contains);
  }

  /**
   * Returns the opposite of a reference.
   *
   * @param reference the reference
   * @return the {@code eOpposite} of the reference, or nothing if it has none or is an attribute
   */
  public Optional<FeatureId> oppositeOf(FeatureId reference) {
    if (feature(reference) instanceof EReference eReference && eReference.getEOpposite() != null) {
      return Optional.of(FeatureId.of(eReference.getEOpposite()));
    }
    return Optional.empty();
  }

  /**
   * Returns all containment references that can hold an instance of a class: the ones whose type
   * can have a common instance with the class.
   *
   * @param id the class
   * @return the containment references
   */
  public Set<FeatureId> containmentsThatCanHold(MetaclassId id) {
    requireClass(id);
    Set<FeatureId> result = new LinkedHashSet<>();
    containmentTypes.forEach((containment, type) -> {
      if (canHaveCommonInstance(type, id)) {
        result.add(containment);
      }
    });
    return unmodifiableSet(result);
  }

  /**
   * Returns all classes whose instances an instance of a class can contain, transitively. As an
   * instance of the class can be an instance of a subclass, the containments of the subclasses
   * count as well.
   *
   * @param id the class
   * @return the classes that can be contained; the class itself only if its instances can contain
   *     instances of it
   */
  public Set<MetaclassId> containmentClosureOf(MetaclassId id) {
    return closureOf(id, EClass::getEAllContainments);
  }

  /**
   * Returns all classes whose instances can be reached from an instance of a class by following
   * references (containment and others), transitively. This is the fallback for code the analysis
   * can't see, so the result includes the class and its subclasses.
   *
   * <p>Reaching elements through {@code eContainer()} or the resource is not followed.
   *
   * @param id the class
   * @return the class, its subclasses and all classes reachable from them
   */
  public Set<MetaclassId> reachableFrom(MetaclassId id) {
    Set<MetaclassId> result = new LinkedHashSet<>(withSubtypes(id));
    result.addAll(closureOf(id, EClass::getEAllReferences));
    return unmodifiableSet(result);
  }

  private Set<MetaclassId> closureOf(
      MetaclassId id, Function<EClass, List<EReference>> referencesToFollow) {
    Set<MetaclassId> start = withSubtypes(id);
    Deque<MetaclassId> pending = new ArrayDeque<>(start);
    Set<MetaclassId> visited = new HashSet<>(start);
    Set<MetaclassId> result = new LinkedHashSet<>();
    while (!pending.isEmpty()) {
      MetaclassId current = pending.poll();
      for (EReference reference : referencesToFollow.apply(classes.get(current))) {
        for (MetaclassId target : withSubtypes(MetaclassId.of(typeOf(reference)))) {
          result.add(target);
          if (visited.add(target)) {
            pending.add(target);
          }
        }
      }
    }
    return unmodifiableSet(result);
  }

  /**
   * Returns the kinds of change that are possible for a feature, as Vitruvius records them:
   * replacing for single-valued features, inserting and removing for many-valued ones.
   *
   * @param id the feature
   * @return the possible kinds of change
   */
  public Set<ChangeKind> changeKindsOf(FeatureId id) {
    EStructuralFeature feature = feature(id);
    if (feature instanceof EAttribute) {
      return feature.isMany() ? MANY_ATTRIBUTE_KINDS : SINGLE_ATTRIBUTE_KINDS;
    }
    return feature.isMany() ? MANY_REFERENCE_KINDS : SINGLE_REFERENCE_KINDS;
  }

  /**
   * Returns every signature of a change on instances of a class: creating, deleting, inserting and
   * removing as root, and every possible change of each of its features, including inherited ones.
   * Features that only subclasses have are not included.
   *
   * @param id the class
   * @return the signatures
   */
  public Set<ChangeSignature> signaturesOf(MetaclassId id) {
    EClass eClass = eClass(id);
    String metamodel = metamodelOf(id);
    Set<ChangeSignature> result = new LinkedHashSet<>();
    for (ChangeKind kind : ELEMENT_KINDS) {
      result.add(new ChangeSignature(metamodel, id, null, kind));
    }
    for (EStructuralFeature feature : eClass.getEAllStructuralFeatures()) {
      FeatureId featureId = FeatureId.of(feature);
      for (ChangeKind kind : changeKindsOf(featureId)) {
        result.add(new ChangeSignature(metamodel, id, featureId, kind));
      }
    }
    return unmodifiableSet(result);
  }

  /**
   * Returns whether a change with the given signature can trigger a reaction with the given trigger
   * signature: the kinds and features are the same, and the classes can have a common instance.
   * {@code ANY} stands for every class of its metamodel; it matches a class if the class or one of
   * its subclasses belongs to that metamodel.
   *
   * @param signature the signature of the change
   * @param trigger the signature of the trigger
   * @return {@code true} if the change can trigger the reaction
   * @throws IllegalArgumentException if the class, feature or {@code ANY} metamodel of one of the
   *     signatures is not in the index, even if the signatures differ in other parts
   */
  public boolean matches(ChangeSignature signature, ChangeSignature trigger) {
    requireNonNull(signature, "signature");
    requireNonNull(trigger, "trigger");
    requireKnown(signature);
    requireKnown(trigger);
    if (signature.kind() != trigger.kind()
        || !Objects.equals(signature.feature(), trigger.feature())) {
      return false;
    }
    if (signature.isAnyClass() && trigger.isAnyClass()) {
      return classesOf(signature.metamodel()).stream()
          .anyMatch(id -> belongsTo(id, trigger.metamodel()));
    }
    if (signature.isAnyClass()) {
      return hasInstancesIn(trigger.eClass(), signature.metamodel());
    }
    if (trigger.isAnyClass()) {
      return hasInstancesIn(signature.eClass(), trigger.metamodel());
    }
    return canHaveCommonInstance(signature.eClass(), trigger.eClass());
  }

  private boolean hasInstancesIn(MetaclassId id, String namespace) {
    return withSubtypes(id).stream().anyMatch(candidate -> belongsTo(candidate, namespace));
  }

  private boolean belongsTo(MetaclassId id, String namespace) {
    return namespacesOfClass.get(id).contains(namespace);
  }

  private Set<MetaclassId> withSubtypes(MetaclassId id) {
    requireClass(id);
    Set<MetaclassId> result = new LinkedHashSet<>();
    result.add(id);
    result.addAll(subtypes.get(id));
    return result;
  }

  private void requireKnown(ChangeSignature signature) {
    if (signature.isAnyClass()) {
      requireNamespace(signature.metamodel());
    } else {
      requireClass(signature.eClass());
    }
    if (signature.hasFeature()) {
      feature(signature.feature());
    }
  }

  private void requireClass(MetaclassId id) {
    requireNonNull(id, "class");
    if (!classes.containsKey(id)) {
      throw new IllegalArgumentException("unknown class " + id);
    }
  }

  private void requireNamespace(String namespace) {
    requireNonNull(namespace, "namespace");
    if (!namespaces.contains(namespace)) {
      throw new IllegalArgumentException("unknown metamodel " + namespace);
    }
  }
}
