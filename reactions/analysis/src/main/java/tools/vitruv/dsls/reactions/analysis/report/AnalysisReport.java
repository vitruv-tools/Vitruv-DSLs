package tools.vitruv.dsls.reactions.analysis.report;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import java.io.Reader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EStructuralFeature;
import tools.vitruv.change.propagation.ChangePropagationMode;
import tools.vitruv.dsls.reactions.analysis.ChangeImpact;
import tools.vitruv.dsls.reactions.analysis.ChangeKind;
import tools.vitruv.dsls.reactions.analysis.ChangeSignature;
import tools.vitruv.dsls.reactions.analysis.Conflict;
import tools.vitruv.dsls.reactions.analysis.Cycle;
import tools.vitruv.dsls.reactions.analysis.FeatureId;
import tools.vitruv.dsls.reactions.analysis.Footprints;
import tools.vitruv.dsls.reactions.analysis.ImpactAnalysis;
import tools.vitruv.dsls.reactions.analysis.MetaclassId;
import tools.vitruv.dsls.reactions.analysis.MetamodelIndex;
import tools.vitruv.dsls.reactions.analysis.SpecificationImpact;

/**
 * The result of analyzing the Reactions of a V-SUM. It can be stored as JSON, and answers impact
 * queries without the Reactions and the metamodels it was made from.
 *
 * <p>Elements of metamodels are given as text in the form {@code nsURI#Class} or
 * {@code nsURI#Class.feature}, where the class can also inherit the feature.
 *
 * <p>{@code analysis-report.schema.json} next to this class describes the JSON.
 *
 * <p>A report is immutable and can be shared between threads.
 */
public final class AnalysisReport {
  /**
   * The version of the JSON format. It changes when older versions of this class can't read a
   * report correctly any more, but not when something is added that they can ignore.
   */
  public static final int FORMAT_VERSION = 1;

  private static final String VERSION_PROPERTY = "formatVersion";
  private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

  private final MetamodelIndex metamodels;
  private final Footprints footprints;
  private final Map<String, String> files;
  private final ImpactAnalysis analysis;
  private final List<Cycle> cycles;
  private final List<Conflict> conflicts;

  AnalysisReport(MetamodelIndex metamodels, Footprints footprints, Map<String, String> files,
      List<Cycle> cycles, List<Conflict> conflicts) {
    this(metamodels, footprints, files, new ImpactAnalysis(metamodels, footprints), cycles,
        conflicts);
  }

  private AnalysisReport(MetamodelIndex metamodels, Footprints footprints,
      Map<String, String> files, ImpactAnalysis analysis, List<Cycle> cycles,
      List<Conflict> conflicts) {
    this.metamodels = metamodels;
    this.footprints = footprints;
    this.files = unmodifiableMap(new LinkedHashMap<>(files));
    this.analysis = analysis;
    this.cycles = List.copyOf(cycles);
    this.conflicts = List.copyOf(conflicts);
  }

  /**
   * Creates the report for the Reactions of a V-SUM and searches for cycles and conflicts.
   *
   * @param metamodels the index of the metamodels
   * @param footprints the footprints of all reactions and routines
   * @param files the Reactions file of every reactions segment, by the name of the segment
   * @return the report
   * @throws IllegalArgumentException if two reactions have the same ID, or a class or feature isn't
   *     in the index
   */
  public static AnalysisReport of(
      MetamodelIndex metamodels, Footprints footprints, Map<String, String> files) {
    requireNonNull(files, "files");
    ImpactAnalysis analysis = new ImpactAnalysis(metamodels, footprints);
    return new AnalysisReport(metamodels, footprints, files, analysis,
        analysis.graph().cycles(), analysis.conflicts(ChangePropagationMode.SINGLE_STEP));
  }

  /**
   * Reads a report.
   *
   * @param json the report as JSON; it isn't closed
   * @return the report
   * @throws IllegalArgumentException if it isn't a report, or has another version of the format
   * @throws com.google.gson.JsonIOException if reading fails
   */
  public static AnalysisReport read(Reader json) {
    requireNonNull(json, "json");
    JsonElement content;
    try {
      content = JsonParser.parseReader(json);
    } catch (JsonSyntaxException e) {
      throw new IllegalArgumentException("the analysis report isn't valid JSON", e);
    }
    requireVersion(content);
    try {
      return new ReportReader(GSON.fromJson(content, ReportDocument.class)).report();
    } catch (JsonParseException | NullPointerException | IndexOutOfBoundsException
        | IllegalArgumentException e) {
      throw new IllegalArgumentException("the analysis report has invalid content", e);
    }
  }

  private static void requireVersion(JsonElement content) {
    JsonElement version =
        content.isJsonObject() ? content.getAsJsonObject().get(VERSION_PROPERTY) : null;
    if (version == null) {
      throw new IllegalArgumentException("the JSON isn't an analysis report");
    }
    if (!version.toString().equals(Integer.toString(FORMAT_VERSION))) {
      throw new IllegalArgumentException("the analysis report has format version " + version
          + ", but only version " + FORMAT_VERSION + " can be read");
    }
  }

  /**
   * Writes the report as JSON.
   *
   * @param json where to write it; it isn't closed
   * @throws com.google.gson.JsonIOException if writing fails
   */
  public void write(Appendable json) {
    GSON.toJson(new ReportWriter().documentOf(this), requireNonNull(json, "json"));
  }

  /**
   * Returns the metamodels. If the report was read, their packages only contain what the analysis
   * needs, and attributes have no types, for example.
   *
   * @return the index of the metamodels
   */
  public MetamodelIndex metamodels() {
    return metamodels;
  }

  /**
   * Returns what every reaction and routine reads and changes.
   *
   * @return the footprints
   */
  public Footprints footprints() {
    return footprints;
  }

  /**
   * Returns the analysis for all queries that this class has no method for.
   *
   * @return the analysis of the footprints
   */
  public ImpactAnalysis analysis() {
    return analysis;
  }

  /**
   * Returns the Reactions files.
   *
   * @return the file of every reactions segment, by the name of the segment
   */
  public Map<String, String> files() {
    return files;
  }

  /**
   * Returns the file that contains a reactions segment, for example the one of a reaction or a
   * fallback.
   *
   * @param segment the name of the segment
   * @return the file, or nothing if it is unknown
   */
  public Optional<String> fileOf(String segment) {
    return Optional.ofNullable(files.get(segment));
  }

  /**
   * Returns the reactions that may trigger each other endlessly, see
   * {@link tools.vitruv.dsls.reactions.analysis.ReactionGraph#cycles()}.
   *
   * @return the possible cycles, the certain ones first
   */
  public List<Cycle> cycles() {
    return cycles;
  }

  /**
   * Returns the pairs of reactions that the same change triggers and that can make the same change.
   * {@link ImpactAnalysis#conflicts(ChangePropagationMode)} also finds pairs that a chain of other
   * reactions leads to, but these are too many for a report if a V-SUM has cycles.
   *
   * @return the possible conflicts, the certain ones first
   */
  public List<Conflict> conflicts() {
    return conflicts;
  }

  /**
   * Returns everything that a change of a model can cause. If several changes are made together,
   * use {@link ImpactAnalysis#impactOf(java.util.Collection, ChangePropagationMode)} instead.
   *
   * @param kind the kind of change
   * @param element the class of the created, deleted, inserted or removed element for the element
   *     kinds; the changed feature with the class of the changed element for the feature kinds
   * @param mode how the V-SUM propagates changes
   * @return the reactions that can run and the changes that can happen
   * @throws IllegalArgumentException if the class or feature is unknown or doesn't fit the kind
   */
  public ChangeImpact impactOfChange(
      ChangeKind kind, String element, ChangePropagationMode mode) {
    return analysis.impactOf(Set.of(signatureOf(kind, element)), mode);
  }

  /**
   * Returns the reactions and routines that deal with a class or feature, for example to find out
   * what has to be checked when it changes in the metamodel.
   *
   * @param element the class or feature
   * @param mode how the V-SUM propagates changes
   * @return the reactions and routines, and everything the reactions can cause
   * @throws IllegalArgumentException if the class or feature is unknown
   */
  public SpecificationImpact impactOfElement(String element, ChangePropagationMode mode) {
    requireNonNull(element, "element");
    return namesFeature(element)
        ? analysis.impactOf(FeatureId.of(featureNamed(element)), mode)
        : analysis.impactOf(ReportReader.metaclassOf(element), mode);
  }

  private ChangeSignature signatureOf(ChangeKind kind, String element) {
    requireNonNull(kind, "kind");
    requireNonNull(element, "element");
    if (kind.isFeatureChange() != namesFeature(element)) {
      throw new IllegalArgumentException(
          kind + " needs a " + (kind.isFeatureChange() ? "feature" : "class") + ", not " + element);
    }
    return kind.isFeatureChange()
        ? ChangeSignature.ofFeature(kind, classOf(element), featureNamed(element))
        : ChangeSignature.ofElement(kind, metamodels.eClass(ReportReader.metaclassOf(element)));
  }

  private static boolean namesFeature(String element) {
    return element.indexOf('.', element.lastIndexOf('#') + 1) >= 0;
  }

  private EClass classOf(String feature) {
    MetaclassId metaclass = ReportReader.featureOf(feature).declaringClass();
    return metamodels.eClass(metaclass);
  }

  private EStructuralFeature featureNamed(String element) {
    EStructuralFeature result =
        classOf(element).getEStructuralFeature(ReportReader.featureOf(element).name());
    if (result == null) {
      throw new IllegalArgumentException("unknown feature " + element);
    }
    return result;
  }
}
