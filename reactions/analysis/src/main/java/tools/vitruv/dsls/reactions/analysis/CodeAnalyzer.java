package tools.vitruv.dsls.reactions.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.eclipse.emf.ecore.EFactory;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.common.types.JvmConstructor;
import org.eclipse.xtext.common.types.JvmDeclaredType;
import org.eclipse.xtext.common.types.JvmField;
import org.eclipse.xtext.common.types.JvmIdentifiableElement;
import org.eclipse.xtext.common.types.JvmMember;
import org.eclipse.xtext.common.types.JvmOperation;
import org.eclipse.xtext.common.types.JvmTypeReference;
import org.eclipse.xtext.nodemodel.INode;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.eclipse.xtext.resource.XtextResource;
import org.eclipse.xtext.xbase.XAbstractFeatureCall;
import org.eclipse.xtext.xbase.XConstructorCall;
import org.eclipse.xtext.xbase.XExpression;
import org.eclipse.xtext.xbase.XNullLiteral;
import org.eclipse.xtext.xbase.XStringLiteral;
import org.eclipse.xtext.xbase.XVariableDeclaration;
import org.eclipse.xtext.xbase.XbasePackage;
import org.eclipse.xtext.xbase.typesystem.IBatchTypeResolver;
import org.eclipse.xtext.xbase.typesystem.IResolvedTypes;
import org.eclipse.xtext.xbase.typesystem.references.LightweightTypeReference;
import tools.vitruv.dsls.reactions.language.toplevelelements.CreateBlock;

/**
 * Finds the changes that the code of one routine or reaction makes. The order of the code and the
 * conditions in it are ignored.
 */
final class CodeAnalyzer {
  private static final String RUNTIME = "tools.vitruv.dsls.reactions.runtime.";
  private static final String FACADE = RUNTIME + "routines.AbstractRoutinesFacade";
  private static final String ACTIONS = RUNTIME + "routines.AbstractRoutine";
  private static final String CORRESPONDENCES = "tools.vitruv.change.correspondence.";

  private final MetamodelIndex index;
  private final GeneratedApi api;
  private final ModelTypes modelTypes;
  private final WriteEffects effects;
  private final String segment;
  private final EObject code;
  private final IResolvedTypes types;

  private final Set<ChangeSignature> signatures = new LinkedHashSet<>();
  private final Set<CorrespondenceChange> correspondenceChanges = new LinkedHashSet<>();
  private final List<Fallback> fallbacks = new ArrayList<>();
  private final Set<JvmOperation> calls = new LinkedHashSet<>();

  /** What the analysis of every routine and reaction needs. */
  record Context(
      MetamodelIndex index, GeneratedApi api, ModelTypes modelTypes, WriteEffects effects) {}

  /**
   * Creates an analyzer.
   *
   * @param context the metamodels
   * @param segment the name of the segment that contains the code
   * @param code the routine or reaction
   */
  CodeAnalyzer(Context context, String segment, EObject code) {
    this.index = context.index();
    this.api = context.api();
    this.modelTypes = context.modelTypes();
    this.effects = context.effects();
    this.segment = segment;
    this.code = code;
    this.types = ((XtextResource) code.eResource()).getResourceServiceProvider()
        .get(IBatchTypeResolver.class).resolveTypes(code);
  }

  /** Analyzes the code, including the code that only runs to find out if the rest has to. */
  CodeEffects analyze() {
    for (EObject element : EcoreUtil2.eAllContents(code)) {
      switch (element) {
        case CreateBlock block -> block.getCreateStatements().forEach(created -> signatures.addAll(
            effects.creating(Set.of(MetaclassId.of(References.classOf(created, index))))));
        case XConstructorCall call -> analyzeConstructor(call);
        case XAbstractFeatureCall call -> analyzeCall(call);
        default -> {}
      }
    }
    return new CodeEffects(signatures, correspondenceChanges, fallbacks, calls);
  }

  private void analyzeConstructor(XConstructorCall call) {
    JvmConstructor constructor = requireResolved(call.getConstructor(), call);
    if (!KnownLibraries.contains(constructor.getDeclaringType())) {
      addUnknownCode(call, call.getArguments());
    }
  }

  private void analyzeCall(XAbstractFeatureCall call) {
    if (call.isPackageFragment()) {
      return;
    }
    JvmIdentifiableElement feature = requireResolved(call.getFeature(), call);
    if (feature instanceof JvmOperation operation) {
      String type = operation.getDeclaringType().getQualifiedName();
      GeneratedApi.Access access = api.accessOf(operation).orElse(null);
      if (access != null) {
        if (access.isWrite()) {
          addWriting(Set.of(access.feature()), call);
        }
      } else if (isFacade(operation.getDeclaringType())) {
        calls.add(operation);
      } else if (type.startsWith(ACTIONS)) {
        analyzeAction(call, operation);
      } else if (type.startsWith(CORRESPONDENCES)) {
        analyzeCorrespondenceModelCall(call, operation);
      } else if (KnownLibraries.contains(operation.getDeclaringType())) {
        analyzeLibraryCall(call, operation);
      } else if (!KnownLibraries.isReadOnly(operation)) {
        analyzeOtherCall(call, operation);
      }
    }
  }

  /** Analyzes a call of one of the methods that the runtime offers to routines. */
  private void analyzeAction(XAbstractFeatureCall call, JvmOperation operation) {
    List<XExpression> arguments = call.getActualArguments();
    switch (operation.getSimpleName()) {
      case "addCorrespondenceBetween", "removeCorrespondenceBetween" ->
          analyzeCorrespondenceModelCall(call, operation);
      case "removeObject" -> signatures.addAll(effects.removing(classesIn(arguments.get(0))));
      case "persistProjectRelative" ->
          signatures.addAll(effects.insertingAsRoot(classesIn(arguments.get(1))));
      case "getCorrespondingElement", "getCorrespondingElements", "hasCorrespondingElements",
          "changeAnnotations", "userInteractor" -> {}
      default -> addUnknownCode(call, arguments);
    }
  }

  private void analyzeCorrespondenceModelCall(XAbstractFeatureCall call, JvmOperation operation) {
    List<XExpression> arguments = call.getActualArguments();
    XExpression tag = arguments.size() > 2 ? arguments.get(2) : null;
    if (operation.getSimpleName().startsWith("add")) {
      boolean hasNoTag = tag == null || tag instanceof XNullLiteral;
      correspondenceChanges.add(new CorrespondenceChange(
          CorrespondenceChange.Kind.ADDED, hasNoTag ? "" : constantOf(tag)));
    } else if (operation.getSimpleName().startsWith("remove")) {
      correspondenceChanges.add(
          new CorrespondenceChange(CorrespondenceChange.Kind.REMOVED, constantOf(tag)));
    }
  }

  private static String constantOf(XExpression expression) {
    return switch (expression) {
      case XStringLiteral literal -> literal.getValue();
      case XAbstractFeatureCall call when call.getFeature() instanceof JvmField field
          && field.isConstant() && field.getConstantValue() instanceof String value -> value;
      case null, default -> null;
    };
  }

  private void analyzeLibraryCall(XAbstractFeatureCall call, JvmOperation operation) {
    if (KnownLibraries.changesCollection(operation)) {
      List<XExpression> arguments = new ArrayList<>(call.getActualArguments());
      XExpression collection =
          operation.isStatic() ? arguments.removeFirst() : call.getActualReceiver();
      addChangingCollection(call, operation, collection, arguments);
    }
  }

  private void addChangingCollection(XAbstractFeatureCall call, JvmOperation operation,
      XExpression collection, List<XExpression> arguments) {
    CollectionOrigins origins = new CollectionOrigins(collection, api, this::classesIn);
    Set<MetaclassId> values =
        KnownLibraries.removesOnly(operation) ? Set.of() : classesIn(arguments);
    for (CollectionOrigins.Origin origin : origins.known()) {
      addWriting(call, origin.feature(), effects.writing(
          origin.feature(), origin.owners(), values, !KnownLibraries.addsOnly(operation)));
    }
    if (origins.isUnknown()) {
      Set<MetaclassId> elements = classesIn(collection);
      boolean canHaveValues = elements.isEmpty() || elements.containsAll(modelTypes.anyClass());
      addFallback(call, Fallback.Reason.UNKNOWN_COLLECTION,
          effects.changingAnyCollectionOf(elements, canHaveValues));
    }
  }

  private void analyzeOtherCall(XAbstractFeatureCall call, JvmOperation operation) {
    String name = operation.getSimpleName();
    if (isFactory(call.getActualReceiver()) && name.startsWith("create")
        && call.getActualArguments().isEmpty()) {
      signatures.addAll(effects.creating(classesIn(call)));
    } else if ((name.equals("eSet") || name.equals("eUnset"))
        && operation.getDeclaringType().getPackageName().equals("org.eclipse.emf.ecore")) {
      Set<FeatureId> features = constantFeaturesOf(call.getActualArguments().get(0));
      if (features.isEmpty()) {
        addFallback(call, Fallback.Reason.UNKNOWN_FEATURE,
            effects.changingAnythingFrom(classesIn(receiverAndArgumentsOf(call))));
      } else {
        addWriting(features, call);
      }
    } else {
      addUnknownCode(call, receiverAndArgumentsOf(call));
    }
  }

  /** Returns the features that the expression stands for, or nothing if it isn't a constant. */
  private Set<FeatureId> constantFeaturesOf(XExpression expression) {
    if (expression instanceof XAbstractFeatureCall call) {
      if (call.getFeature() instanceof XVariableDeclaration variable && !variable.isWriteable()) {
        return constantFeaturesOf(variable.getRight());
      }
      if (call.getFeature() instanceof JvmMember member) {
        return api.featuresOfConstant(member);
      }
    }
    return Set.of();
  }

  private void addWriting(Set<FeatureId> features, XAbstractFeatureCall call) {
    Set<MetaclassId> owners = classesIn(call.getActualReceiver());
    Set<MetaclassId> values = classesIn(call.getActualArguments());
    for (FeatureId feature : features) {
      addWriting(call, feature, effects.writing(feature, owners, values, true));
    }
  }

  private void addWriting(
      XAbstractFeatureCall call, FeatureId feature, Set<ChangeSignature> changes) {
    if (effects.isUnknownCode(feature)) {
      addFallback(call, Fallback.Reason.UNKNOWN_CODE, changes);
    } else {
      signatures.addAll(changes);
    }
  }

  /** The code can change every element it gets, and every element it returns can be a new one. */
  private void addUnknownCode(XExpression call, Collection<XExpression> inputs) {
    Set<MetaclassId> classes = new LinkedHashSet<>(classesIn(inputs));
    classes.addAll(classesIn(call));
    if (!classes.isEmpty()) {
      addFallback(call, Fallback.Reason.UNKNOWN_CODE, effects.changingAnythingFrom(classes));
    }
    if (inputs.stream().map(types::getActualType).anyMatch(ModelTypes::givesCorrespondences)) {
      for (CorrespondenceChange.Kind kind : CorrespondenceChange.Kind.values()) {
        correspondenceChanges.add(new CorrespondenceChange(kind, null));
      }
    }
  }

  private void addFallback(
      XExpression call, Fallback.Reason reason, Set<ChangeSignature> assumedChanges) {
    INode node = NodeModelUtils.findActualNodeFor(call);
    String text = node == null ? "" : NodeModelUtils.getTokenText(node);
    fallbacks.add(new Fallback(segment, lineOf(call), text, reason, assumedChanges));
  }

  private static List<XExpression> receiverAndArgumentsOf(XAbstractFeatureCall call) {
    return Stream.concat(
        Stream.ofNullable(call.getActualReceiver()), call.getActualArguments().stream()).toList();
  }

  private Set<MetaclassId> classesIn(Collection<XExpression> expressions) {
    Set<MetaclassId> result = new LinkedHashSet<>();
    expressions.forEach(expression -> result.addAll(classesIn(expression)));
    return result;
  }

  private Set<MetaclassId> classesIn(XExpression expression) {
    if (expression instanceof XAbstractFeatureCall call
        && (call.isTypeLiteral() || call.isPackageFragment())) {
      return Set.of();
    }
    LightweightTypeReference type = types.getActualType(expression);
    return type == null ? modelTypes.anyClass() : modelTypes.classesIn(type);
  }

  private boolean isFactory(XExpression expression) {
    LightweightTypeReference type = expression == null ? null : types.getActualType(expression);
    return type != null && type.isSubtypeOf(EFactory.class);
  }

  /** Returns whether the type was generated for a segment to offer its routines. */
  private static boolean isFacade(JvmDeclaredType type) {
    JvmTypeReference superclass = type.getExtendedClass();
    return superclass != null && superclass.getType() instanceof JvmDeclaredType declared
        && (declared.getQualifiedName().equals(FACADE) || isFacade(declared));
  }

  private <T extends EObject> T requireResolved(T element, XExpression usage) {
    if (element == null || element.eIsProxy()) {
      throw new IllegalArgumentException("the code in line " + lineOf(usage)
          + " can't be resolved: "
          + NodeModelUtils.getTokenText(NodeModelUtils.findActualNodeFor(usage)));
    }
    return element;
  }

  /** Returns the line of the method name, as a call can start several lines before it. */
  private static int lineOf(XExpression call) {
    List<INode> nodes = NodeModelUtils.findNodesForFeature(
        call, XbasePackage.Literals.XABSTRACT_FEATURE_CALL__FEATURE);
    INode node = nodes.isEmpty() ? NodeModelUtils.findActualNodeFor(call) : nodes.get(0);
    return node == null ? 0 : node.getStartLine();
  }
}
