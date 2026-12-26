package tools.vitruv.dsls.reactions.analysis.report;

import com.google.gson.annotations.SerializedName;
import java.util.List;
import java.util.Set;
import tools.vitruv.dsls.reactions.analysis.ChangeKind;
import tools.vitruv.dsls.reactions.analysis.CorrespondenceChange;
import tools.vitruv.dsls.reactions.analysis.Fallback;
import tools.vitruv.dsls.reactions.analysis.TriggerImprecision;

/**
 * The JSON structure of an analysis report, as {@code analysis-report.schema.json} describes it.
 *
 * <p>Classes and features are written as {@code nsURI#Class} and {@code nsURI#Class.feature}. The
 * same signatures, sets of them and fallbacks occur in many places, so they are only written once,
 * and an {@code int} is the position in the list with these entries. Something that is
 * {@code null}, {@code false} or empty can be left out.
 */
record ReportDocument(
    int formatVersion,
    List<PackageEntry> metamodels,
    List<SegmentEntry> segments,
    List<SignatureEntry> signatures,
    List<int[]> signatureSets,
    List<FallbackEntry> fallbacks,
    List<ReactionEntry> reactions,
    List<RoutineEntry> routines,
    List<EdgeEntry> edges,
    List<CycleEntry> cycles,
    List<ConflictEntry> conflicts) {

  record PackageEntry(String nsUri, List<ClassEntry> classes, List<PackageEntry> subpackages) {}

  record ClassEntry(
      String name,
      @SerializedName("abstract") Boolean isAbstract,
      List<String> supertypes,
      List<FeatureEntry> features) {}

  /** An attribute if it has no type, and otherwise a reference. */
  record FeatureEntry(
      String name, String type, Boolean many, Boolean containment, String opposite) {}

  record SegmentEntry(String name, String file) {}

  /** Has a metamodel instead of a class if it stands for every class of the metamodel. */
  record SignatureEntry(
      ChangeKind kind,
      String metamodel,
      @SerializedName("class") String metaclass,
      String feature) {}

  record FallbackEntry(
      String segment, int line, String code, Fallback.Reason reason, int signatureSet) {}

  record ReactionEntry(
      String specification,
      String segment,
      String name,
      int line,
      int[] triggers,
      Set<ChangeKind> untypedKinds,
      Set<TriggerImprecision> ignoredChecks,
      ReadEntry reads,
      WriteEntry writes) {}

  record RoutineEntry(
      String specification,
      String segment,
      String name,
      int line,
      ReadEntry reads,
      WriteEntry writes) {}

  record ReadEntry(List<String> classes, List<String> features) {}

  record WriteEntry(
      int[] signatures, List<CorrespondenceEntry> correspondences, int[] fallbacks) {}

  /** Stands for every tag if it has none. */
  record CorrespondenceEntry(CorrespondenceChange.Kind kind, String tag) {}

  record EdgeEntry(int from, int to, int signatureSet) {}

  record CycleEntry(int[] reactions, ChainEntry example) {}

  record ConflictEntry(ChainEntry first, ChainEntry second, int signatureSet) {}

  record ChainEntry(Integer start, List<StepEntry> steps, List<ImprecisionEntry> imprecisions) {}

  record StepEntry(int reaction, Integer change) {}

  /** Has a check or a fallback, depending on the type. */
  record ImprecisionEntry(
      ImprecisionType type, int reaction, TriggerImprecision check, Integer fallback) {}

  /** The subtypes of {@link tools.vitruv.dsls.reactions.analysis.Imprecision}. */
  enum ImprecisionType {
    IGNORED_CHECK,
    OTHER_METAMODEL,
    ASSUMED_CHANGE
  }
}
