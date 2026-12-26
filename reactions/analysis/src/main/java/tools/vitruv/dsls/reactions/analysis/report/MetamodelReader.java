package tools.vitruv.dsls.reactions.analysis.report;

import static java.util.Objects.requireNonNullElse;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.ETypedElement;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import tools.vitruv.dsls.reactions.analysis.FeatureId;
import tools.vitruv.dsls.reactions.analysis.MetaclassId;
import tools.vitruv.dsls.reactions.analysis.MetamodelIndex;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.ClassEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.FeatureEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.PackageEntry;

/**
 * Creates the index of the metamodels in a report. The report only contains what the index needs,
 * so the packages can't be used for anything else: the attributes have no types, for example.
 */
final class MetamodelReader {
  private final Map<String, EClass> classes = new HashMap<>();
  private final Map<String, EReference> references = new HashMap<>();

  MetamodelIndex indexOf(List<PackageEntry> metamodels) {
    final List<EPackage> packages = metamodels.stream().map(this::createPackage).toList();
    // every class can refer to all others, so the packages are only complete now
    classes.putIfAbsent(MetamodelIndex.EOBJECT.toString(), EcorePackage.Literals.EOBJECT);
    metamodels.forEach(this::completeClasses);
    metamodels.forEach(this::completeOpposites);
    return MetamodelIndex.of(packages);
  }

  private EPackage createPackage(PackageEntry entry) {
    EPackage result = EcoreFactory.eINSTANCE.createEPackage();
    result.setNsURI(entry.nsUri());
    for (ClassEntry classEntry : orEmpty(entry.classes())) {
      EClass eClass = EcoreFactory.eINSTANCE.createEClass();
      eClass.setName(classEntry.name());
      eClass.setAbstract(Boolean.TRUE.equals(classEntry.isAbstract()));
      result.getEClassifiers().add(eClass);
      classes.put(MetaclassId.of(eClass).toString(), eClass);
    }
    for (PackageEntry subpackage : orEmpty(entry.subpackages())) {
      result.getESubpackages().add(createPackage(subpackage));
    }
    return result;
  }

  private void completeClasses(PackageEntry entry) {
    for (ClassEntry classEntry : orEmpty(entry.classes())) {
      EClass eClass = classNamed(new MetaclassId(entry.nsUri(), classEntry.name()).toString());
      for (String supertype : orEmpty(classEntry.supertypes())) {
        eClass.getESuperTypes().add(classNamed(supertype));
      }
      for (FeatureEntry featureEntry : orEmpty(classEntry.features())) {
        EStructuralFeature feature = createFeature(featureEntry);
        eClass.getEStructuralFeatures().add(feature);
        if (feature instanceof EReference reference) {
          references.put(FeatureId.of(reference).toString(), reference);
        }
      }
    }
    orEmpty(entry.subpackages()).forEach(this::completeClasses);
  }

  private EStructuralFeature createFeature(FeatureEntry entry) {
    EStructuralFeature result;
    if (entry.type() == null) {
      result = EcoreFactory.eINSTANCE.createEAttribute();
    } else {
      EReference reference = EcoreFactory.eINSTANCE.createEReference();
      reference.setEType(classNamed(entry.type()));
      reference.setContainment(Boolean.TRUE.equals(entry.containment()));
      result = reference;
    }
    result.setName(entry.name());
    result.setUpperBound(
        Boolean.TRUE.equals(entry.many()) ? ETypedElement.UNBOUNDED_MULTIPLICITY : 1);
    return result;
  }

  private void completeOpposites(PackageEntry entry) {
    for (ClassEntry classEntry : orEmpty(entry.classes())) {
      MetaclassId id = new MetaclassId(entry.nsUri(), classEntry.name());
      for (FeatureEntry featureEntry : orEmpty(classEntry.features())) {
        if (featureEntry.opposite() != null) {
          referenceNamed(new FeatureId(id, featureEntry.name()).toString())
              .setEOpposite(referenceNamed(featureEntry.opposite()));
        }
      }
    }
    orEmpty(entry.subpackages()).forEach(this::completeOpposites);
  }

  private EClass classNamed(String id) {
    EClass result = classes.get(id);
    if (result == null) {
      throw new IllegalArgumentException("unknown class " + id);
    }
    return result;
  }

  private EReference referenceNamed(String id) {
    EReference result = references.get(id);
    if (result == null) {
      throw new IllegalArgumentException("unknown reference " + id);
    }
    return result;
  }

  static <T> List<T> orEmpty(List<T> list) {
    return requireNonNullElse(list, List.of());
  }
}
