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
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;

/**
 * Which changes Vitruvius can record when code makes a change, including the ones EMF makes along
 * with it: opposites are updated, and an inserted element leaves its old container.
 */
final class WriteEffects {
  private final MetamodelIndex index;
  private final Map<Set<MetaclassId>, ImmutableSet<ChangeSignature>> anythingFrom =
      new HashMap<>();

  WriteEffects(MetamodelIndex index) {
    this.index = index;
  }

  /** Creating an element of one of the classes. */
  Set<ChangeSignature> creating(Collection<MetaclassId> classes) {
    return elementChanges(ChangeKind.CREATED, classes);
  }

  /** Inserting an existing element of one of the classes as root, which can move it there. */
  Set<ChangeSignature> insertingAsRoot(Collection<MetaclassId> classes) {
    Set<ChangeSignature> result = elementChanges(ChangeKind.INSERTED_AS_ROOT, classes);
    classes.forEach(id -> addLeavingItsContainer(result, id));
    return result;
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
    return result;
  }

  /**
   * Writing a feature.
   *
   * @param id the feature
   * @param owners the classes of the changed element
   * @param values the classes of the new values, if they are elements
   * @param dropsValues whether old values can get lost, unlike when a value is added to a list
   */
  Set<ChangeSignature> writing(FeatureId id, Collection<MetaclassId> owners,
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
