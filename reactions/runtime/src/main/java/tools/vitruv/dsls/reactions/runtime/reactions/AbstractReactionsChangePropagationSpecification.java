package tools.vitruv.dsls.reactions.runtime.reactions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.eclipse.emf.ecore.EObject;
import tools.vitruv.change.atomic.EChange;
import tools.vitruv.change.composite.MetamodelDescriptor;
import tools.vitruv.change.composite.description.AnnotationSource;
import tools.vitruv.change.correspondence.Correspondence;
import tools.vitruv.change.correspondence.view.EditableCorrespondenceModelView;
import tools.vitruv.change.propagation.ChangePropagationInvocation;
import tools.vitruv.change.propagation.ChangePropagationSpecification;
import tools.vitruv.change.propagation.impl.AbstractChangePropagationSpecification;
import tools.vitruv.change.utils.ResourceAccess;
import tools.vitruv.dsls.reactions.runtime.correspondence.CorrespondenceFactory;
import tools.vitruv.dsls.reactions.runtime.correspondence.ReactionsCorrespondence;
import tools.vitruv.dsls.reactions.runtime.state.ReactionExecutionState;

/**
 * A {@link ChangePropagationSpecification} that executes {@link Reaction}s.
 */
public abstract class AbstractReactionsChangePropagationSpecification 
    extends AbstractChangePropagationSpecification {
  private static Logger logger = LogManager.getLogger(
      AbstractReactionsChangePropagationSpecification.class);

  private final List<Reaction> reactions;

  /**
   * Creates an {@link AbstractReactionsChangePropagationSpecification} without reactions 
   * between the metamodels described by sourceMetamodelDescriptor and targetMetamodelDescriptor.
   *
   * @param sourceMetamodelDescriptor - {@link MetamodelDescriptor}
   * @param targetMetamodelDescriptor - {@link MetamodelDescriptor}
   */
  protected AbstractReactionsChangePropagationSpecification(
      MetamodelDescriptor sourceMetamodelDescriptor,
      MetamodelDescriptor targetMetamodelDescriptor) {
    super(sourceMetamodelDescriptor, targetMetamodelDescriptor);
    this.reactions = new ArrayList<>();
    this.setup();
  }

  /**
   * Adds reaction to this specification.
   *
   * @param reaction - {@link Reaction}
   */
  protected void addReaction(Reaction reaction) {
    this.reactions.add(reaction);
  }

  /**
   * Returns the reactions of this specification (read-only), e.g. to analyze what they access.
   *
   * @return the reactions
   */
  public List<Reaction> getReactions() {
    return Collections.unmodifiableList(reactions);
  }

  /**
   * {@inheritDoc}
   * By default, an {@link AbstractReactionsChangePropagationSpecification} handles any change.
   */
  @Override
  public boolean doesHandleChange(EChange<EObject> change,
      EditableCorrespondenceModelView<Correspondence> correspondenceModel) {
    return true;
  }

  /**
   * {@inheritDoc}
   * These modifications happen by executing all reactions this specification has.
   */
  @Override
  public ChangePropagationInvocation propagateChange(EChange<EObject> change,
      EditableCorrespondenceModelView<Correspondence> correspondenceModel,
      ResourceAccess resourceAccess) {
    return propagateChange(change, AnnotationSource.EMPTY, correspondenceModel, resourceAccess);
  }

  @Override
  public ChangePropagationInvocation propagateChange(
      EChange<EObject> change,
      AnnotationSource changeAnnotations,
      EditableCorrespondenceModelView<Correspondence> correspondenceModel,
      ResourceAccess resourceAccess) {
    logger.trace("Call relevant reactions from {} to {}",
        getSourceMetamodelDescriptor(), getTargetMetamodelDescriptor());
    var executionState = new ReactionExecutionState(
        getUserInteractor(),
        getReactionsView(correspondenceModel),
        resourceAccess,
        this,
        changeAnnotations);
    for (var reaction : reactions) {
      logger.trace("Calling reaction: {} with change: {}", reaction, change);
      reaction.execute(change, executionState);
    }

    return ChangePropagationInvocation.succeeded(
        this, List.of(change), List.of());
  }
  
  private static EditableCorrespondenceModelView<ReactionsCorrespondence> getReactionsView(
      EditableCorrespondenceModelView<Correspondence> correspondenceModel) {
    return correspondenceModel.getEditableView(ReactionsCorrespondence.class, 
        CorrespondenceFactory.eINSTANCE::createReactionsCorrespondence);
  }

  /**
   * Sets up this {@link ChangePropagationSpecification}. Called once, by the constructor: the
   * reactions keep no state between executions, and the change propagator sets the user interactor
   * before each propagation step, possibly while other propagations execute the reactions of this
   * specification, so the reactions must not be created anew then.
   */
  protected abstract void setup();
}
