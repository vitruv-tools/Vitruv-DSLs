package tools.vitruv.dsls.reactions.analysis.report;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import tools.vitruv.dsls.reactions.analysis.ChangeSignature;
import tools.vitruv.dsls.reactions.analysis.Conflict;
import tools.vitruv.dsls.reactions.analysis.Cycle;
import tools.vitruv.dsls.reactions.analysis.Fallback;
import tools.vitruv.dsls.reactions.analysis.FeatureId;
import tools.vitruv.dsls.reactions.analysis.Imprecision;
import tools.vitruv.dsls.reactions.analysis.MetaclassId;
import tools.vitruv.dsls.reactions.analysis.ReactionFootprint;
import tools.vitruv.dsls.reactions.analysis.ReactionGraph;
import tools.vitruv.dsls.reactions.analysis.ReactionId;
import tools.vitruv.dsls.reactions.analysis.ReadFootprint;
import tools.vitruv.dsls.reactions.analysis.RoutineFootprint;
import tools.vitruv.dsls.reactions.analysis.WitnessChain;
import tools.vitruv.dsls.reactions.analysis.WriteFootprint;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.ChainEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.ClassEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.ConflictEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.CorrespondenceEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.CycleEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.EdgeEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.FallbackEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.FeatureEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.ImprecisionEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.ImprecisionType;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.PackageEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.ReactionEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.ReadEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.RoutineEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.SegmentEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.SignatureEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.StepEntry;
import tools.vitruv.dsls.reactions.analysis.report.ReportDocument.WriteEntry;

/** Turns a report into its JSON structure. A writer can only be used once. */
final class ReportWriter {
  private final Table<ChangeSignature> signatures = new Table<>();
  /**
   * Lists, because sets with another order are other entries: the order decides which one of
   * several chains is reported.
   */
  private final Table<List<ChangeSignature>> signatureSets = new Table<>();
  private final Table<Fallback> fallbacks = new Table<>();
  private final Map<ReactionId, Integer> reactions = new HashMap<>();

  /** Entries that are only written once, in the order of their first use. */
  private static final class Table<T> {
    private final Map<T, Integer> positions = new LinkedHashMap<>();

    int positionOf(T entry) {
      Integer position = positions.putIfAbsent(entry, positions.size());
      return position == null ? positions.size() - 1 : position;
    }

    List<T> entries() {
      return List.copyOf(positions.keySet());
    }
  }

  ReportDocument documentOf(AnalysisReport report) {
    for (ReactionFootprint reaction : report.footprints().reactions()) {
      reactions.put(reaction.id(), reactions.size());
    }
    // the lists of shared entries are written at the end, when everything that uses them is known
    List<ReactionEntry> reactionEntries =
        report.footprints().reactions().stream().map(this::entryOf).toList();
    List<RoutineEntry> routineEntries =
        report.footprints().routines().stream().map(this::entryOf).toList();
    List<EdgeEntry> edges = report.analysis().graph().edges().stream().map(this::entryOf).toList();
    List<CycleEntry> cycles = report.cycles().stream().map(this::entryOf).toList();
    List<ConflictEntry> conflicts = report.conflicts().stream().map(this::entryOf).toList();
    List<FallbackEntry> fallbackEntries =
        fallbacks.entries().stream().map(this::entryOf).toList();
    List<int[]> setEntries =
        signatureSets.entries().stream().map(this::positionsOf).toList();
    return new ReportDocument(
        AnalysisReport.FORMAT_VERSION,
        report.metamodels().rootPackages().stream().map(ReportWriter::entryOf).toList(),
        report.files().entrySet().stream()
            .map(file -> new SegmentEntry(file.getKey(), file.getValue()))
            .toList(),
        signatures.entries().stream().map(ReportWriter::entryOf).toList(),
        setEntries, fallbackEntries, reactionEntries, routineEntries, edges, cycles, conflicts);
  }

  private static PackageEntry entryOf(EPackage ePackage) {
    return new PackageEntry(
        ePackage.getNsURI(),
        orNull(ePackage.getEClassifiers().stream()
            .filter(EClass.class::isInstance)
            .map(classifier -> entryOf((EClass) classifier))
            .toList()),
        orNull(ePackage.getESubpackages().stream().map(ReportWriter::entryOf).toList()));
  }

  private static ClassEntry entryOf(EClass eClass) {
    return new ClassEntry(
        eClass.getName(),
        orNull(eClass.isAbstract()),
        orNull(eClass.getESuperTypes().stream()
            .map(supertype -> MetaclassId.of(supertype).toString())
            .toList()),
        orNull(eClass.getEStructuralFeatures().stream().map(ReportWriter::entryOf).toList()));
  }

  private static FeatureEntry entryOf(EStructuralFeature feature) {
    Boolean many = orNull(feature.isMany());
    if (feature instanceof EReference reference) {
      EReference opposite = reference.getEOpposite();
      return new FeatureEntry(
          reference.getName(),
          MetaclassId.of(reference.getEReferenceType()).toString(),
          many,
          orNull(reference.isContainment()),
          opposite == null ? null : FeatureId.of(opposite).toString());
    }
    return new FeatureEntry(feature.getName(), null, many, null, null);
  }

  private static SignatureEntry entryOf(ChangeSignature signature) {
    return new SignatureEntry(
        signature.kind(),
        signature.isAnyClass() ? signature.metamodel() : null,
        signature.isAnyClass() ? null : signature.eClass().toString(),
        signature.hasFeature() ? signature.feature().toString() : null);
  }

  private FallbackEntry entryOf(Fallback fallback) {
    return new FallbackEntry(fallback.segment(), fallback.line(), fallback.code(),
        fallback.reason(), positionOf(fallback.signatures()));
  }

  private ReactionEntry entryOf(ReactionFootprint reaction) {
    return new ReactionEntry(
        reaction.id().specification(),
        reaction.id().segment(),
        reaction.id().name(),
        reaction.line(),
        positionsOf(reaction.triggers()),
        orNull(reaction.untypedKinds()),
        orNull(reaction.triggerImprecisions()),
        entryOf(reaction.reads()),
        entryOf(reaction.writes()));
  }

  private RoutineEntry entryOf(RoutineFootprint routine) {
    return new RoutineEntry(
        routine.id().specification(),
        routine.id().segment(),
        routine.id().name(),
        routine.line(),
        entryOf(routine.reads()),
        entryOf(routine.writes()));
  }

  private static ReadEntry entryOf(ReadFootprint reads) {
    return new ReadEntry(
        orNull(reads.classes().stream().map(MetaclassId::toString).toList()),
        orNull(reads.features().stream().map(FeatureId::toString).toList()));
  }

  private WriteEntry entryOf(WriteFootprint writes) {
    int[] fallbackPositions =
        writes.fallbacks().stream().mapToInt(fallbacks::positionOf).toArray();
    return new WriteEntry(
        writes.derivedSignatures().isEmpty() ? null : positionsOf(writes.derivedSignatures()),
        orNull(writes.correspondenceChanges().stream()
            .map(change -> new CorrespondenceEntry(change.kind(), change.tag()))
            .toList()),
        fallbackPositions.length == 0 ? null : fallbackPositions);
  }

  private EdgeEntry entryOf(ReactionGraph.Edge edge) {
    return new EdgeEntry(reactions.get(edge.from()), reactions.get(edge.to()),
        positionOf(edge.changes()));
  }

  private CycleEntry entryOf(Cycle cycle) {
    return new CycleEntry(
        cycle.reactions().stream().mapToInt(reactions::get).toArray(), entryOf(cycle.example()));
  }

  private ConflictEntry entryOf(Conflict conflict) {
    return new ConflictEntry(entryOf(conflict.first()), entryOf(conflict.second()),
        positionOf(conflict.changes()));
  }

  private ChainEntry entryOf(WitnessChain chain) {
    return new ChainEntry(
        positionOf(chain.start()),
        chain.steps().stream()
            .map(step -> new StepEntry(reactions.get(step.reaction()), positionOf(step.change())))
            .toList(),
        orNull(chain.imprecisions().stream().map(this::entryOf).toList()));
  }

  private ImprecisionEntry entryOf(Imprecision imprecision) {
    int reaction = reactions.get(imprecision.reaction());
    return switch (imprecision) {
      case Imprecision.IgnoredCheck ignored ->
          new ImprecisionEntry(ImprecisionType.IGNORED_CHECK, reaction, ignored.check(), null);
      case Imprecision.OtherMetamodel other ->
          new ImprecisionEntry(ImprecisionType.OTHER_METAMODEL, reaction, null, null);
      case Imprecision.AssumedChange assumed ->
          new ImprecisionEntry(ImprecisionType.ASSUMED_CHANGE, reaction, null,
              fallbacks.positionOf(assumed.fallback()));
    };
  }

  private Integer positionOf(ChangeSignature signature) {
    return signature == null ? null : signatures.positionOf(signature);
  }

  private int positionOf(Set<ChangeSignature> changes) {
    return signatureSets.positionOf(List.copyOf(changes));
  }

  private int[] positionsOf(Collection<ChangeSignature> changes) {
    return changes.stream().mapToInt(signatures::positionOf).toArray();
  }

  private static Boolean orNull(boolean value) {
    return value ? Boolean.TRUE : null;
  }

  private static <C extends Collection<?>> C orNull(C collection) {
    return collection.isEmpty() ? null : collection;
  }
}
