package tools.vitruv.dsls.reactions.analysis;

import java.util.ArrayList;
import java.util.List;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;

/** Helpers for the packages of metamodel classes. */
final class Metamodels {

  private Metamodels() {}

  /**
   * Returns the root package of the given package, which identifies its metamodel, like the
   * metamodel descriptors of Vitruvius.
   */
  static EPackage rootPackage(EPackage ePackage) {
    EPackage root = ePackage;
    while (root.getESuperPackage() != null) {
      root = root.getESuperPackage();
    }
    return root;
  }

  /** Returns the namespace URI of the root package of the given class's package. */
  static String rootNsUri(EClass eClass) {
    EPackage ePackage = eClass.getEPackage();
    if (ePackage == null) {
      throw new IllegalArgumentException("class " + eClass.getName() + " is not in a package");
    }
    return rootPackage(ePackage).getNsURI();
  }

  /**
   * Returns the namespace URIs of the given class's package and all its super packages, innermost
   * first.
   */
  static List<String> packageNsUris(EClass eClass) {
    List<String> nsUris = new ArrayList<>();
    for (EPackage ePackage = eClass.getEPackage();
        ePackage != null;
        ePackage = ePackage.getESuperPackage()) {
      if (ePackage.getNsURI() != null) {
        nsUris.add(ePackage.getNsURI());
      }
    }
    return nsUris;
  }
}
