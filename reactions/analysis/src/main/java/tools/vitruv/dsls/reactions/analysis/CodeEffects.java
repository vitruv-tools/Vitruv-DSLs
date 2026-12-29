package tools.vitruv.dsls.reactions.analysis;

import java.util.List;
import java.util.Set;
import org.eclipse.xtext.common.types.JvmOperation;

/**
 * What the code of one routine or reaction does itself, without the routines it calls.
 *
 * @param signatures the signatures of the changes that don't come from a fallback
 * @param correspondenceChanges the changes of correspondences
 * @param fallbacks the places where the analysis had to fall back
 * @param calls the methods of the routines facades that the code calls
 */
record CodeEffects(
    Set<ChangeSignature> signatures,
    Set<CorrespondenceChange> correspondenceChanges,
    List<Fallback> fallbacks,
    Set<JvmOperation> calls) {}
