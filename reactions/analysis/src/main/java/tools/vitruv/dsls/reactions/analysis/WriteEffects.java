package tools.vitruv.dsls.reactions.analysis;

import com.google.common.collect.ImmutableSet;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.util.EcoreUtil;

/**
 * Which changes Vitruvius can record when code makes a change, including the ones that the
 * generated code of the metamodels makes along with it: opposites and {@link DependentFeatures}
 * are updated, an inserted element leaves its old container, and a factory can set features.
 */
final class WriteEffects {
  private final MetamodelIndex index;
  private final DependentFeatures dependentFeatures;
  private final Map<MetaclassId, Set<ChangeSignature>> creating = new HashMap<>();
  private final Map<ChangedFeature, Set<ChangeSignature>> changing = new HashMap<>();
  private final Map<Set<MetaclassId>, ImmutableSet<ChangeSignature>> anythingFrom =
      new HashMap<>();

  /** A feature that changes on an element of a class. */
  private record ChangedFeature(FeatureId id, MetaclassId owner) {}

  WriteEffects(MetamodelIndex index) {
    this.index = index;
    this.dependentFeatures = new DependentFeatures(index);
  }

  /**
   * Creating an element of one of the classes with the factory of its metamodel. Vitruvius records
   * the values that the element has from the start, such as a generated ID, like changes.
   */
  Set<ChangeSignature> creating(Collection<MetaclassId> classes) {
    Set<ChangeSignature> result = new LinkedHashSet<>();
    for (MetaclassId id : classes) {
      result.addAll(creating.computeIfAbsent(id, this::creating));
    }
    return result;
  }

  private Set<ChangeSignature> creating(MetaclassId id) {
    Set<ChangeSignature> result = elementChanges(ChangeKind.CREATED, Set.of(id));
    EClass eClass = index.eClass(id);
    if (!eClass.isAbstract() && !eClass.isInterface()) {
      try {
        addNewElement(result, EcoreUtil.create(eClass));
      } catch (RuntimeException e) {
        // the factory may only work in an application, and then it can set any feature
        result.addAll(index.signaturesOf(id));
      }
    }
    return result;
  }

  private void addNewElement(Set<ChangeSignature> result, EObject element) {
    MetaclassId id = MetaclassId.of(element.eClass());
    result.add(elementChange(ChangeKind.CREATED, id));
    for (EStructuralFeature feature : element.eClass().getEAllStructuralFeatures()) {
      if (!feature.isDerived() && !feature.isTransient() && element.eIsSet(feature)) {
        addEveryKind(result, FeatureId.of(feature), id);
      }
    }
    dependentFeatures.calculatedBy(id).forEach(feature -> addEveryKind(result, feature, id));
    element.eContents().forEach(content -> addNewElement(result, content));
  }

  /** Inserting an existing element of one of the classes as root, which can move it there. */
  Set<ChangeSignature> insertingAsRoot(Collection<MetaclassId> classes) {
    Set<ChangeSignature> result = elementChanges(ChangeKind.INSERTED_AS_ROOT, classes);
    classes.forEach(id -> addLeavingItsContainer(result, id));
    return withDependentFeatures(result);
  }

  /**
   * Removing an element of one of the classes from its container or resource. Vitruvius deletes it
   * and everything it contains.
   */
  Set<ChangeSignature> removing(Collection<MetaclassId> classes) {
    Set<ChangeSignature> result = new LinkedHashSet<>();
    for (MetaclassId id : classes) {
      addLeavingItsContainer(result, id);
      addDeletion(result, id);
    }
    return withDependentFeatures(result);
  }

  /**
   * Returns whether writing the feature runs code that the analysis can't see. EMF generates none
   * for volatile features, so their setters are written by hand and can change other features
   * instead, like {@code MultiplicityElement.lower} in UML, which creates an element for the value.
   */
  boolean isUnknownCode(FeatureId id) {
    return index.feature(id).isVolatile();
  }

  /**
   * Writing a feature. If this {@linkplain #isUnknownCode runs unknown code}, it can change
   * everything that can be reached from the element and the values.
   *
   * @param id the feature
   * @param owners the classes of the changed element
   * @param values the classes of the new values, if they are elements
   * @param dropsValues whether old values can get lost, unlike when a value is added to a list
   */
  Set<ChangeSignature> writing(FeatureId id, Collection<MetaclassId> owners,
      Collection<MetaclassId> values, boolean dropsValues) {
    if (isUnknownCode(id)) {
      Set<MetaclassId> classes = new LinkedHashSet<>(ownersOf(id, owners));
      classes.addAll(values);
      return changingAnythingFrom(classes);
    }
    return withDependentFeatures(writingOnly(id, owners, values, dropsValues));
  }

  /** Adds the changes of the features that change along with the ones that the changes affect. */
  private Set<ChangeSignature> withDependentFeatures(Set<ChangeSignature> changes) {
    Set<ChangeSignature> result = new LinkedHashSet<>(changes);
    Set<ChangedFeature> found = new LinkedHashSet<>();
    changes.forEach(change -> addDependentFeatures(found, change));
    Deque<ChangedFeature> pending = new ArrayDeque<>(found);
    while (!pending.isEmpty()) {
      Set<ChangeSignature> dependent = changing.computeIfAbsent(pending.poll(), changed ->
          writingOnly(changed.id(), Set.of(changed.owner()), typeOf(changed.id()), true));
      Set<ChangedFeature> next = new LinkedHashSet<>();
      for (ChangeSignature change : dependent) {
        if (result.add(change)) {
          addDependentFeatures(next, change);
        }
      }
      next.stream().filter(found::add).forEach(pending::add);
    }
    return result;
  }

  private void addDependentFeatures(Set<ChangedFeature> result, ChangeSignature change) {
    if (change.feature() != null) {
      for (FeatureId linked : dependentFeatures.linkedTo(change.feature())) {
        narrow(Set.of(change.eClass()), linked.declaringClass())
            .forEach(owner -> result.add(new ChangedFeature(linked, owner)));
      }
    }
  }

  private Set<MetaclassId> typeOf(FeatureId id) {
    return index.feature(id) instanceof EReference reference
        ? Set.of(MetaclassId.of(reference.getEReferenceType())) : Set.of();
  }

  /** Writing a feature that EMF generates the code for, without {@link DependentFeatures}. */
  private Set<ChangeSignature> writingOnly(FeatureId id, Collection<MetaclassId> owners,
      Collection<MetaclassId> values, boolean dropsValues) {
    Set<ChangeSignature> result = new LinkedHashSet<>();
    for (MetaclassId owner : ownersOf(id, owners)) {
      addEveryKind(result, id, owner);
    }
    if (index.feature(id) instanceof EReference reference) {
      MetaclassId type = MetaclassId.of(reference.getEReferenceType());
      if (reference.getEOpposite() != null) {
        // the old partners on both sides change as well, and they can have any class
        addEveryKind(result, id, id.declaringClass());
        addEveryKind(result, FeatureId.of(reference.getEOpposite()));
      }
      if (reference.isContainment()) {
        narrow(values, type).forEach(value -> addLeavingItsContainer(result, value));
        if (dropsValues) {
          addDeletion(result, type);
        }
      } else if (reference.isContainer()) {
        for (MetaclassId owner : ownersOf(id, owners)) {
          addLeavingItsContainer(result, owner);
          if (dropsValues) {
            addDeletion(result, owner);
          }
        }
      }
    }
    return result;
  }

  /**
   * Every change that unknown code can make if it gets instances of the classes. It can follow
   * their references, go up to their containers, and delete elements including all references to
   * them.
   */
  ImmutableSet<ChangeSignature> changingAnythingFrom(Set<MetaclassId> classes) {
    ImmutableSet<ChangeSignature> known = anythingFrom.get(classes);
    if (known == null) {
      Set<MetaclassId> found = foundFrom(classes);
      Set<ChangeSignature> result = new LinkedHashSet<>();
      found.forEach(id -> result.addAll(index.signaturesOf(id)));
      for (EReference reference : features(EReference.class)) {
        MetaclassId type = MetaclassId.of(reference.getEReferenceType());
        if (found.contains(type) || !Collections.disjoint(found, index.subtypesOf(type))) {
          addEveryKind(result, FeatureId.of(reference));
        }
      }
      known = ImmutableSet.copyOf(result);
      anythingFrom.put(ImmutableSet.copyOf(classes), known);
    }
    return known;
  }

  private Set<MetaclassId> foundFrom(Set<MetaclassId> classes) {
    Set<MetaclassId> found = new LinkedHashSet<>();
    Deque<MetaclassId> pending = new ArrayDeque<>(classes);
    while (!pending.isEmpty()) {
      MetaclassId next = pending.poll();
      if (found.contains(next)) {
        continue; // and so is everything reachable from it
      }
      for (MetaclassId reachable : index.reachableFrom(next)) {
        if (found.add(reachable)) {
          index.containmentsThatCanHold(reachable)
              .forEach(containment -> pending.add(containment.declaringClass()));
        }
      }
    }
    return found;
  }

  /**
   * Changing a collection that can be the value of any feature with a matching type, or the
   * contents of a resource.
   *
   * @param elements the classes of the elements; empty if the collection contains no model elements
   * @param canHaveValues whether the collection can contain values of attributes
   */
  Set<ChangeSignature> changingAnyCollectionOf(
      Collection<MetaclassId> elements, boolean canHaveValues) {
    Set<ChangeSignature> result = new LinkedHashSet<>();
    if (canHaveValues) {
      features(EAttribute.class).stream().filter(EStructuralFeature::isMany)
          .forEach(attribute -> addEveryKind(result, FeatureId.of(attribute)));
    }
    if (!elements.isEmpty()) {
      result.addAll(insertingAsRoot(elements));
      result.addAll(removing(elements));
      for (EReference reference : features(EReference.class)) {
        FeatureId id = FeatureId.of(reference);
        MetaclassId type = MetaclassId.of(reference.getEReferenceType());
        if (reference.isMany() && !narrow(elements, type).isEmpty()) {
          result.addAll(writing(id, Set.of(id.declaringClass()), elements, true));
        }
      }
    }
    return result;
  }

  /** Returns all features in the index that are attributes or references. */
  private <T extends EStructuralFeature> List<T> features(Class<T> type) {
    return index.classes().stream()
        .flatMap(id -> index.eClass(id).getEStructuralFeatures().stream())
        .filter(type::isInstance)
        .map(type::cast)
        .toList();
  }

  private Set<ChangeSignature> elementChanges(ChangeKind kind, Collection<MetaclassId> classes) {
    Set<ChangeSignature> result = new LinkedHashSet<>();
    classes.forEach(id -> result.add(elementChange(kind, id)));
    return result;
  }

  private ChangeSignature elementChange(ChangeKind kind, MetaclassId id) {
    return ChangeSignature.ofElement(kind, index.eClass(id));
  }

  /** The element can be in any containment that can hold it, or in a resource. */
  private void addLeavingItsContainer(Set<ChangeSignature> result, MetaclassId element) {
    index.containmentsThatCanHold(element)
        .forEach(containment -> addRemovalFrom(result, containment));
    result.add(elementChange(ChangeKind.REMOVED_AS_ROOT, element));
  }

  private void addRemovalFrom(Set<ChangeSignature> result, FeatureId containment) {
    EStructuralFeature feature = index.feature(containment);
    result.add(ChangeSignature.ofFeature(
        feature.isMany() ? ChangeKind.REMOVED_FROM : ChangeKind.REPLACED_AT, feature));
    index.oppositeOf(containment).ifPresent(opposite -> addEveryKind(result, opposite));
  }

  /** Contained elements are removed from their containers and deleted, too. */
  private void addDeletion(Set<ChangeSignature> result, MetaclassId element) {
    Set<MetaclassId> contained = index.containmentClosureOf(element);
    result.add(elementChange(ChangeKind.DELETED, element));
    result.addAll(elementChanges(ChangeKind.DELETED, contained));
    Set<MetaclassId> containers = new LinkedHashSet<>(contained);
    containers.add(element);
    containers.addAll(index.subtypesOf(element));
    for (MetaclassId container : containers) {
      for (EReference containment : index.eClass(container).getEAllContainments()) {
        addRemovalFrom(result, FeatureId.of(containment));
      }
    }
  }

  private void addEveryKind(Set<ChangeSignature> result, FeatureId id) {
    addEveryKind(result, id, id.declaringClass());
  }

  private void addEveryKind(Set<ChangeSignature> result, FeatureId id, MetaclassId owner) {
    for (ChangeKind kind : index.changeKindsOf(id)) {
      result.add(ChangeSignature.ofFeature(kind, index.eClass(owner), index.feature(id)));
    }
  }

  /** Returns the classes of the elements that have the feature. */
  private Set<MetaclassId> ownersOf(FeatureId feature, Collection<MetaclassId> owners) {
    Set<MetaclassId> result = narrow(owners, feature.declaringClass());
    return result.isEmpty() ? Set.of(feature.declaringClass()) : result;
  }

  /** Returns the classes that elements of the given classes can have if they have the type, too. */
  private Set<MetaclassId> narrow(Collection<MetaclassId> classes, MetaclassId type) {
    Set<MetaclassId> result = new LinkedHashSet<>();
    for (MetaclassId id : classes) {
      if (index.isSubtypeOf(id, type)) {
        result.add(id);
      } else if (index.canHaveCommonInstance(id, type)) {
        result.add(type);
      }
    }
    return result;
  }
}
