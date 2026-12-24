package tools.vitruv.dsls.reactions.analysis;

import allElementTypes.NonRoot;
import org.eclipse.emf.ecore.EObject;
import tools.vitruv.change.correspondence.view.EditableCorrespondenceModelView;

/** Methods that the code in the test Reactions calls, and that the analysis can't look into. */
public final class TestUtilities {
  public static final String TAG = "constant";

  private TestUtilities() {}

  public static void useElement(NonRoot element) {}

  public static void useAnyElement(EObject element) {}

  public static NonRoot findElement(String name) {
    return null;
  }

  public static String formatName(String name) {
    return name;
  }

  public static void useCorrespondences(EditableCorrespondenceModelView<?> correspondences) {}
}
