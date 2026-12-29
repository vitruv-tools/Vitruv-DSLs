package tools.vitruv.dsls.reactions.analysis;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.common.types.JvmConstructor;
import org.eclipse.xtext.common.types.JvmOperation;
import org.eclipse.xtext.xbase.XAbstractFeatureCall;
import org.eclipse.xtext.xbase.XAssignment;
import org.eclipse.xtext.xbase.XBlockExpression;
import org.eclipse.xtext.xbase.XCasePart;
import org.eclipse.xtext.xbase.XCastedExpression;
import org.eclipse.xtext.xbase.XClosure;
import org.eclipse.xtext.xbase.XCollectionLiteral;
import org.eclipse.xtext.xbase.XConstructorCall;
import org.eclipse.xtext.xbase.XExpression;
import org.eclipse.xtext.xbase.XIfExpression;
import org.eclipse.xtext.xbase.XNullLiteral;
import org.eclipse.xtext.xbase.XSwitchExpression;
import org.eclipse.xtext.xbase.XVariableDeclaration;

/** Finds the features whose values a collection in the code can be. */
final class CollectionOrigins {
  private final GeneratedApi api;
  private final Function<XExpression, Set<MetaclassId>> classesOf;
  private final Set<XExpression> visited = new HashSet<>();
  private final Set<Origin> origins = new LinkedHashSet<>();
  private boolean isUnknown;

  /** The feature, and the classes of the element that has the collection as its value. */
  record Origin(FeatureId feature, Set<MetaclassId> owners) {}

  /**
   * Traces a collection back to where it comes from.
   *
   * @param collection the expression that returns the collection
   * @param api the generated code of the metamodels
   * @param classesOf returns the classes of the elements that an expression can return
   */
  CollectionOrigins(XExpression collection, GeneratedApi api,
      Function<XExpression, Set<MetaclassId>> classesOf) {
    this.api = api;
    this.classesOf = classesOf;
    trace(collection);
  }

  /** Returns the features that are known; empty if the collection is a new one. */
  Set<Origin> known() {
    return origins;
  }

  /** Returns whether the collection can also be the value of another feature. */
  boolean isUnknown() {
    return isUnknown;
  }

  private void trace(XExpression expression) {
    if (expression == null || !visited.add(expression)) {
      return;
    }
    switch (expression) {
      case XCollectionLiteral literal -> {}
      case XNullLiteral literal -> {}
      case XConstructorCall call -> traceConstructor(call);
      case XCastedExpression cast -> trace(cast.getTarget());
      case XBlockExpression block when !block.getExpressions().isEmpty() ->
          trace(block.getExpressions().getLast());
      case XIfExpression choice -> {
        trace(choice.getThen());
        trace(choice.getElse());
      }
      case XSwitchExpression choice -> {
        choice.getCases().stream().map(XCasePart::getThen).forEach(this::trace);
        trace(choice.getDefault());
      }
      case XAbstractFeatureCall call -> traceCall(call);
      default -> isUnknown = true;
    }
  }

  private void traceConstructor(XConstructorCall call) {
    JvmConstructor constructor = call.getConstructor();
    if (!KnownLibraries.contains(constructor.getDeclaringType())) {
      isUnknown = true;
    }
  }

  private void traceCall(XAbstractFeatureCall call) {
    if (call.getFeature() instanceof XVariableDeclaration variable) {
      trace(variable.getRight());
      for (XAssignment assignment : assignmentsTo(variable)) {
        trace(assignment.getValue());
      }
    } else if (call.getFeature() instanceof JvmOperation operation) {
      traceOperation(call, operation);
    } else {
      isUnknown = true;
    }
  }

  private static Collection<XAssignment> assignmentsTo(XVariableDeclaration variable) {
    if (!variable.isWriteable()) {
      return List.of();
    }
    return EcoreUtil2.getAllContentsOfType(variable.eContainer(), XAssignment.class).stream()
        .filter(assignment -> assignment.getFeature() == variable)
        .toList();
  }

  private void traceOperation(XAbstractFeatureCall call, JvmOperation operation) {
    GeneratedApi.Access access = api.accessOf(operation).orElse(null);
    if (access != null) {
      origins.add(new Origin(access.feature(), classesOf.apply(call.getActualReceiver())));
    } else if (!KnownLibraries.contains(operation.getDeclaringType())) {
      isUnknown = true;
    } else if (KnownLibraries.returnsView(operation)) {
      if (!operation.isStatic()) {
        trace(call.getActualReceiver());
      }
      call.getActualArguments().stream()
          .filter(argument -> !(argument instanceof XClosure))
          .forEach(this::trace);
    } else if (!KnownLibraries.returnsCopy(operation)) {
      isUnknown = true;
    }
  }
}
