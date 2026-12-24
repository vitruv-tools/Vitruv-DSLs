package tools.vitruv.dsls.reactions.analysis;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.xtext.common.types.JvmDeclaredType;
import org.eclipse.xtext.common.types.JvmField;
import org.eclipse.xtext.common.types.JvmMember;
import org.eclipse.xtext.common.types.JvmOperation;
import org.eclipse.xtext.xbase.XAbstractFeatureCall;
import org.eclipse.xtext.xbase.XExpression;
import org.eclipse.xtext.xbase.XVariableDeclaration;

/** Maps the Java code that EMF generates for the metamodels back to their classes and features. */
final class GeneratedApi {
  private final MetamodelIndex index;
  private final Map<String, Set<MetaclassId>> classesByJavaName = new HashMap<>();
  private final Map<String, Set<MetaclassId>> classesByConstantName = new HashMap<>();
  private final Map<String, Set<FeatureId>> featuresByConstantName = new HashMap<>();

  /** How a generated method accesses a feature. */
  record Access(FeatureId feature, boolean isWrite) {}

  GeneratedApi(MetamodelIndex index) {
    this.index = index;
    for (MetaclassId id : index.classes()) {
      EClass eClass = index.eClass(id);
      String javaName = eClass.getInstanceClassName();
      if (javaName != null && !id.equals(MetamodelIndex.EOBJECT)) {
        classesByJavaName.computeIfAbsent(javaName, name -> new LinkedHashSet<>()).add(id);
        String javaPackage = javaName.substring(0, Math.max(javaName.lastIndexOf('.'), 0));
        classesByConstantName
            .computeIfAbsent(constantKey(javaPackage, eClass.getName()),
                name -> new LinkedHashSet<>())
            .add(id);
        for (EStructuralFeature feature : eClass.getEStructuralFeatures()) {
          featuresByConstantName
              .computeIfAbsent(constantKey(javaPackage, eClass.getName() + feature.getName()),
                  name -> new LinkedHashSet<>())
              .add(FeatureId.of(feature));
        }
      }
    }
  }

  /** Returns the classes whose instances have the given Java type, usually one. */
  Set<MetaclassId> classesOf(String javaName) {
    return classesByJavaName.getOrDefault(javaName, Set.of());
  }

  /** Returns the feature that the method gets or sets, if it is a generated getter or setter. */
  Optional<Access> accessOf(JvmOperation operation) {
    String name = operation.getSimpleName();
    int parameters = operation.getParameters().size();
    for (MetaclassId id : classesOf(operation.getDeclaringType().getQualifiedName())) {
      for (EStructuralFeature feature : index.eClass(id).getEAllStructuralFeatures()) {
        if (parameters == 0 && isGetter(name, feature)) {
          return Optional.of(new Access(FeatureId.of(feature), false));
        }
        if (parameters == 1 && isAccessor(name, "set", feature)
            || parameters == 0 && isAccessor(name, "unset", feature)) {
          return Optional.of(new Access(FeatureId.of(feature), true));
        }
      }
    }
    return Optional.empty();
  }

  /**
   * Returns the features that a member of a generated package interface stands for, such as
   * {@code PersonsPackage.Literals.PERSON__NAME} or {@code getPerson_Name()}. There is more
   * than one only if their names can't be told apart.
   */
  Set<FeatureId> featuresOfConstant(JvmMember member) {
    return member.getSimpleName().contains("_")
        ? featuresByConstantName.getOrDefault(constantKeyOf(member), Set.of())
        : Set.of();
  }

  /** Like {@link #featuresOfConstant}, for classes: {@code PersonsPackage.Literals.PERSON}. */
  Set<MetaclassId> classesOfConstant(JvmMember member) {
    return classesByConstantName.getOrDefault(constantKeyOf(member), Set.of());
  }

  /** Returns the features that the expression stands for, or nothing if it isn't a constant. */
  Set<FeatureId> featuresOf(XExpression expression) {
    if (expression instanceof XAbstractFeatureCall call) {
      if (call.getFeature() instanceof XVariableDeclaration variable && !variable.isWriteable()) {
        return featuresOf(variable.getRight());
      }
      if (call.getFeature() instanceof JvmMember member) {
        return featuresOfConstant(member);
      }
    }
    return Set.of();
  }

  /** Returns the key of a member of a generated package interface, or an empty string. */
  private static String constantKeyOf(JvmMember member) {
    JvmDeclaredType type = member.getDeclaringType();
    while (type.eContainer() instanceof JvmDeclaredType outerType) {
      type = outerType;
    }
    String name = member.getSimpleName();
    if (member instanceof JvmOperation && name.startsWith("get")) {
      name = name.substring("get".length());
    } else if (!(member instanceof JvmField)) {
      return "";
    }
    return type.getSimpleName().endsWith("Package")
        ? constantKey(type.getPackageName(), name) : "";
  }

  /** Generated names differ from the names in the metamodel in upper case and underscores. */
  private static String constantKey(String javaPackage, String name) {
    return javaPackage + "/" + name.replace("_", "").toUpperCase(Locale.ROOT);
  }

  private static boolean isGetter(String method, EStructuralFeature feature) {
    return isAccessor(method, "get", feature)
        || isAccessor(method, "is", feature)
        || isAccessor(method, "isSet", feature)
        // UML2 names the getter of the attribute isAbstract just isAbstract()
        || method.equals(feature.getName()) && method.startsWith("is")
        || feature.isMany() && isPluralGetter(method, feature);
  }

  private static boolean isAccessor(String method, String prefix, EStructuralFeature feature) {
    String accessor = prefix + capitalized(feature);
    // getClass() is taken, so EMF generates getClass_()
    return method.equals(accessor) || method.equals(accessor + "_");
  }

  /** UML2 uses the plural for many-valued features: {@code getOwnedAttributes()}. */
  private static boolean isPluralGetter(String method, EStructuralFeature feature) {
    String singular = "get" + capitalized(feature);
    String stem = singular.substring(0, singular.length() - 1);
    return List.of(singular + "s", singular + "es", stem + "ies", stem + "ices", singular + "ren")
        .contains(method);
  }

  private static String capitalized(EStructuralFeature feature) {
    String name = feature.getName();
    return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
  }
}
