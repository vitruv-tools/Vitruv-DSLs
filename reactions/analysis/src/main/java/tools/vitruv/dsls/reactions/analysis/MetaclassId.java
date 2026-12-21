package tools.vitruv.dsls.reactions.analysis;

import static java.util.Objects.requireNonNull;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;

/**
 * Identifies a class of a metamodel by the namespace URI of the package that contains it and its
 * name. Metamodel elements have no other IDs, so two {@link EClass} objects with the same package
 * URI and name, for example from different resource sets, have the same ID.
 *
 * @param packageNsUri the namespace URI of the package that directly contains the class, which can
 *     be a subpackage of the metamodel's root package
 * @param name the name of the class
 */
public record MetaclassId(String packageNsUri, String name) {

  /**
   * Checks the parts of the ID.
   *
   * @param packageNsUri the namespace URI of the class's package, must not be {@code null}
   * @param name the name of the class, must not be {@code null}
   */
  public MetaclassId {
    requireNonNull(packageNsUri, "packageNsUri");
    requireNonNull(name, "name");
  }

  /**
   * Returns the ID of the given class.
   *
   * @param eClass the class, must be contained in a package with a namespace URI
   * @return the ID of the class
   */
  public static MetaclassId of(EClass eClass) {
    requireNonNull(eClass, "eClass");
    EPackage ePackage = eClass.getEPackage();
    if (ePackage == null || ePackage.getNsURI() == null) {
      throw new IllegalArgumentException(
          "class " + eClass.getName() + " is not contained in a package with a namespace URI");
    }
    return new MetaclassId(ePackage.getNsURI(), eClass.getName());
  }

  /**
   * Returns the ID in the form {@code nsURI#Class}.
   *
   * @return the ID as text
   */
  @Override
  public String toString() {
    return packageNsUri + "#" + name;
  }
}
