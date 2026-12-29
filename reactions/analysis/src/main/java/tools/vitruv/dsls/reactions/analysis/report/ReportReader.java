package tools.vitruv.dsls.reactions.analysis.report;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;
import static tools.vitruv.dsls.reactions.analysis.report.MetamodelReader.orEmpty;

import com.google.common.collect.ImmutableSet;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.vitruv.dsls.reactions.analysis.ChangeSignature;
import tools.vitruv.dsls.reactions.analysis.Conflict;
import tools.vitruv.dsls.reactions.analysis.CorrespondenceChange;
import tools.vitruv.dsls.reactions.analysis.Cycle;
import tools.vitruv.dsls.reactions.analysis.Fallback;
import tools.vitruv.dsls.reactions.analysis.FeatureId;
import tools.vitruv.dsls.reactions.analysis.Footprints;
import tools.vitruv.dsls.reactions.analysis.Imprecision;
import tools.vitruv.dsls.reactions.analysis.MetaclassId;
import tools.vitruv.dsls.reactions.analysis.MetamodelIndex;
import tools.vitruv.dsls.reactions.analysis.ReactionFootprint;
import tools.vitruv.dsls.reactions.analysis.ReactionId;
import tools.vitruv.dsls.reactions.analysis.ReadFootprint;
import tools.vitruv.dsls.reactions.analysis.RoutineFootprint;
import tools.vitruv.dsls.reactions.analysis.RoutineId;
import tools.vitruv.dsls.reactions.analysis.WitnessChain;
import tools.vitruv.dsls.reactions.analysis.WriteFootprint;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.ChainEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.ConflictEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.CycleEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.FallbackEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.ImprecisionEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.ReactionEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.ReadEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.RoutineEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.SignatureEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.WriteEntry;

/** Creates a report from its JSON structure. */
final class ReportReader {
  private final ReportDocument document;
  private final MetamodelIndex index;
  private final List<ChangeSignature> signatures;
  private final List<Set<ChangeSignature>> signatureSets;
  private final List<Fallback> fallbacks;
  private final List<ReactionId> reactions;

  ReportReader(ReportDocument document) {
    this.document = document;
    this.index = new MetamodelReader().indexOf(document.metamodels());
    this.signatures = document.signatures().stream().map(this::signatureOf).toList();
    this.signatureSets = document.signatureSets().stream().map(this::signaturesAt).toList();
    this.fallbacks = document.fallbacks().stream().map(this::fallbackOf).toList();
    this.reactions = document.reactions().stream()
        .map(entry -> new ReactionId(entry.specification(), entry.segment(), entry.name()))
        .toList();
  }

  AnalysisReport report() {
    Footprints footprints = new Footprints(
        document.reactions().stream().map(this::footprintOf).toList(),
        document.routines().stream().map(this::footprintOf).toList());
    Map<String, String> files = new LinkedHashMap<>();
    document.segments().forEach(segment -> files.put(segment.name(), segment.file()));
    return new AnalysisReport(index, footprints, files,
        document.cycles().stream().map(this::cycleOf).toList(),
        document.conflicts().stream().map(this::conflictOf).toList());
  }

  private ChangeSignature signatureOf(SignatureEntry entry) {
    if (entry.metaclass() == null) {
      return ChangeSignature.ofAnyElement(entry.kind(), entry.metamodel());
    }
    MetaclassId metaclass = metaclassOf(entry.metaclass());
    return new ChangeSignature(index.metamodelOf(metaclass), metaclass,
        entry.feature() == null ? null : featureOf(entry.feature()), entry.kind());
  }

  private Fallback fallbackOf(FallbackEntry entry) {
    return new Fallback(entry.segment(), entry.line(), entry.code(), entry.reason(),
        signatureSets.get(entry.signatureSet()));
  }

  private ReactionFootprint footprintOf(ReactionEntry entry) {
    return new ReactionFootprint(
        new ReactionId(entry.specification(), entry.segment(), entry.name()),
        entry.line(),
        signaturesAt(entry.triggers()),
        requireNonNullElse(entry.untypedKinds(), Set.of()),
        requireNonNullElse(entry.ignoredChecks(), Set.of()),
        readsOf(entry.reads()),
        writesOf(entry.writes()));
  }

  private RoutineFootprint footprintOf(RoutineEntry entry) {
    return new RoutineFootprint(
        new RoutineId(entry.specification(), entry.segment(), entry.name()),
        entry.line(), readsOf(entry.reads()), writesOf(entry.writes()));
  }

  private static ReadFootprint readsOf(ReadEntry entry) {
    return new ReadFootprint(
        orEmpty(entry.classes()).stream().map(ReportReader::metaclassOf)
            .collect(ImmutableSet.toImmutableSet()),
        orEmpty(entry.features()).stream().map(ReportReader::featureOf)
            .collect(ImmutableSet.toImmutableSet()));
  }

  private WriteFootprint writesOf(WriteEntry entry) {
    return new WriteFootprint(
        signaturesAt(orNone(entry.signatures())),
        orEmpty(entry.correspondences()).stream()
            .map(change -> new CorrespondenceChange(change.kind(), change.tag()))
            .collect(ImmutableSet.toImmutableSet()),
        Arrays.stream(orNone(entry.fallbacks())).mapToObj(fallbacks::get).toList());
  }

  private Cycle cycleOf(CycleEntry entry) {
    Set<ReactionId> members = new LinkedHashSet<>();
    Arrays.stream(entry.reactions()).mapToObj(reactions::get).forEach(members::add);
    return new Cycle(members, chainOf(entry.example()));
  }

  private Conflict conflictOf(ConflictEntry entry) {
    return new Conflict(chainOf(entry.first()), chainOf(entry.second()),
        signatureSets.get(entry.signatureSet()));
  }

  private WitnessChain chainOf(ChainEntry entry) {
    return new WitnessChain(
        signatureAt(entry.start()),
        entry.steps().stream()
            .map(step -> new WitnessChain.Step(
                reactions.get(step.reaction()), signatureAt(step.change())))
            .toList(),
        orEmpty(entry.imprecisions()).stream().map(this::imprecisionOf).toList());
  }

  private Imprecision imprecisionOf(ImprecisionEntry entry) {
    ReactionId reaction = reactions.get(entry.reaction());
    return switch (requireNonNull(entry.type(), "type of imprecision")) {
      case IGNORED_CHECK -> new Imprecision.IgnoredCheck(reaction, entry.check());
      case OTHER_METAMODEL -> new Imprecision.OtherMetamodel(reaction);
      case ASSUMED_CHANGE ->
          new Imprecision.AssumedChange(reaction, fallbacks.get(entry.fallback()));
    };
  }

  private ChangeSignature signatureAt(Integer position) {
    return position == null ? null : signatures.get(position);
  }

  private Set<ChangeSignature> signaturesAt(int[] positions) {
    return Arrays.stream(positions).mapToObj(signatures::get)
        .collect(ImmutableSet.toImmutableSet());
  }

  private static int[] orNone(int[] positions) {
    return requireNonNullElse(positions, new int[0]);
  }

  /** Parses {@code nsURI#Class}. */
  static MetaclassId metaclassOf(String text) {
    int separator = text.lastIndexOf('#');
    if (separator < 0) {
      throw new IllegalArgumentException("not a class: " + text);
    }
    return new MetaclassId(text.substring(0, separator), text.substring(separator + 1));
  }

  /** Parses {@code nsURI#Class.feature}. */
  static FeatureId featureOf(String text) {
    int separator = text.indexOf('.', text.lastIndexOf('#') + 1);
    if (separator < 0) {
      throw new IllegalArgumentException("not a feature: " + text);
    }
    return new FeatureId(
        metaclassOf(text.substring(0, separator)), text.substring(separator + 1));
  }
}
