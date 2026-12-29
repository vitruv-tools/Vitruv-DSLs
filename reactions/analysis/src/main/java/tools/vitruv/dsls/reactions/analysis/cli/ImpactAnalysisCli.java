package tools.vitruv.dsls.reactions.analysis.cli;

import com.google.gson.JsonIOException;
import java.io.IOException;
import java.io.PrintStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.eclipse.emf.ecore.EPackage;
import tools.vitruv.change.propagation.ChangePropagationMode;
import tools.vitruv.dsls.reactions.analysis.ChangeImpact;
import tools.vitruv.dsls.reactions.analysis.ChangeKind;
import tools.vitruv.dsls.reactions.analysis.FootprintExtractor;
import tools.vitruv.dsls.reactions.analysis.MetamodelIndex;
import tools.vitruv.dsls.reactions.analysis.SpecificationImpact;
import tools.vitruv.dsls.reactions.analysis.cli.Options.UsageException;
import tools.vitruv.dsls.reactions.analysis.cli.ReactionsLoader.LoadedSegment;
import tools.vitruv.dsls.reactions.analysis.report.AnalysisReport;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsSegment;

/**
 * Runs the impact analysis from the command line, for example in the build of a V-SUM. The code
 * generated for the metamodels and the utility classes that the Reactions use have to be on the
 * classpath.
 */
public final class ImpactAnalysisCli {
  /** The exit code if the report was written, even if it has warnings, or a query was answered. */
  static final int SUCCESS = 0;
  /** The exit code if the analysis failed. */
  static final int FAILURE = 1;
  /** The exit code if the command line is wrong. */
  static final int WRONG_USAGE = 2;

  private static final String REACTIONS = "--reactions";
  private static final String METAMODEL = "--metamodel";
  private static final String SPECIFICATION = "--specification";
  private static final String OUTPUT = "--output";
  private static final String REPORT = "--report";
  private static final String ELEMENT = "--element";
  private static final String CHANGE = "--change";
  private static final String MODE = "--mode";

  private static final String USAGE = """
      analyze: analyzes Reactions and writes a report
        --reactions <path>       a Reactions file, or a folder with Reactions files; repeatable
        --output <file>          where to write the report
        --metamodel <metamodel>  the namespace URI or the .ecore file of a metamodel that the V-SUM
                                 has, but that no Reactions file imports; repeatable
        --specification <name>   a reactions segment whose change propagation specification the
                                 V-SUM uses; repeatable. The default is every segment.

      query: answers what a change can affect, using a report
        --report <file>          the report
        --element <element>      a class or feature, as nsURI#Class or nsURI#Class.feature
        --change <kind>          the kind of change of a model, such as CREATED or
                                 ATTRIBUTE_REPLACED. Without it, the query is what deals with the
                                 element, in case it changes in the metamodel.
        --mode <mode>            how the V-SUM propagates changes, such as SINGLE_STEP;
                                 the default is TRANSITIVE_CYCLIC

      The generated code of the metamodels has to be on the classpath for analyze.
      Exit codes: 0 success, also if the report has warnings; 1 failure; 2 wrong usage.
      """;

  private final PrintStream out;
  private final PrintStream err;

  ImpactAnalysisCli(PrintStream out, PrintStream err) {
    this.out = out;
    this.err = err;
  }

  /**
   * Runs a command, and exits with a code other than 0 if it fails.
   *
   * @param args the command and its options
   */
  public static void main(String[] args) {
    int exitCode = new ImpactAnalysisCli(System.out, System.err).run(args);
    if (exitCode != SUCCESS) {
      System.exit(exitCode);
    }
  }

  /** Runs a command and returns the exit code. */
  int run(String... args) {
    try {
      runCommand(args);
      return SUCCESS;
    } catch (UsageException e) {
      err.println(e.getMessage());
      err.println();
      err.print(USAGE);
      return WRONG_USAGE;
    } catch (IOException e) {
      err.println("The analysis failed: " + e); // the message is often only a file name
      return FAILURE;
    } catch (AnalysisException | JsonIOException | IllegalArgumentException e) {
      err.println("The analysis failed: " + e.getMessage());
      if (e.getCause() != null) {
        err.println("Caused by: " + e.getCause());
      }
      return FAILURE;
    }
  }

  private void runCommand(String... args) throws UsageException, AnalysisException, IOException {
    if (args.length == 0) {
      throw new UsageException("the command is missing");
    }
    List<String> options = Arrays.asList(args).subList(1, args.length);
    switch (args[0]) {
      case "analyze" ->
          analyze(new Options(options, Set.of(REACTIONS, METAMODEL, SPECIFICATION, OUTPUT)));
      case "query" -> query(new Options(options, Set.of(REPORT, ELEMENT, CHANGE, MODE)));
      default -> throw new UsageException("unknown command " + args[0]);
    }
  }

  private void analyze(Options options) throws UsageException, AnalysisException, IOException {
    if (options.all(REACTIONS).isEmpty()) {
      throw new UsageException(REACTIONS + " is missing");
    }
    final Path output = Path.of(options.required(OUTPUT));
    List<LoadedSegment> loaded = ReactionsLoader.loadReactions(
        options.all(REACTIONS).stream().map(Path::of).toList());
    List<EPackage> metamodels = new ArrayList<>(ReactionsLoader.metamodelsOf(loaded));
    for (String metamodel : options.all(METAMODEL)) {
      metamodels.addAll(ReactionsLoader.metamodel(metamodel));
    }
    MetamodelIndex index = MetamodelIndex.of(metamodels);
    List<ReactionsSegment> segments = specifications(loaded, options.all(SPECIFICATION));
    Map<String, String> files = new LinkedHashMap<>();
    loaded.forEach(segment -> files.put(segment.segment().getName(), segment.file()));
    AnalysisReport report =
        AnalysisReport.of(index, new FootprintExtractor(index).footprintsOf(segments), files);
    write(report, output);
    out.printf(
        "Analyzed %d reactions and %d routines: %d possible cycles, %d possible conflicts.%n",
        report.footprints().reactions().size(), report.footprints().routines().size(),
        report.cycles().size(), report.conflicts().size());
    out.println("The report is in " + output + ".");
  }

  private static List<ReactionsSegment> specifications(
      List<LoadedSegment> loaded, List<String> names) throws AnalysisException {
    List<ReactionsSegment> segments = loaded.stream().map(LoadedSegment::segment).toList();
    if (names.isEmpty()) {
      return segments;
    }
    List<ReactionsSegment> result = new ArrayList<>();
    for (String name : names) {
      Optional<ReactionsSegment> segment =
          segments.stream().filter(candidate -> candidate.getName().equals(name)).findFirst();
      result.add(segment.orElseThrow(
          () -> new AnalysisException("there is no reactions segment " + name)));
    }
    return result;
  }

  private static void write(AnalysisReport report, Path output) throws IOException {
    Path folder = output.toAbsolutePath().getParent();
    Files.createDirectories(folder);
    try (Writer writer = Files.newBufferedWriter(output)) {
      report.write(writer);
    }
  }

  private void query(Options options) throws UsageException, IOException {
    String element = options.required(ELEMENT);
    Optional<String> kind = options.optional(CHANGE);
    ChangePropagationMode mode = options.optional(MODE).isPresent()
        ? constant(ChangePropagationMode.class, options.required(MODE))
        : ChangePropagationMode.TRANSITIVE_CYCLIC;
    AnalysisReport report;
    try (Reader reader = Files.newBufferedReader(Path.of(options.required(REPORT)))) {
      report = AnalysisReport.read(reader);
    }
    ImpactPrinter printer = new ImpactPrinter(report, out);
    if (kind.isPresent()) {
      ChangeImpact impact =
          report.impactOfChange(constant(ChangeKind.class, kind.get()), element, mode);
      printer.print(impact);
    } else {
      SpecificationImpact impact = report.impactOfElement(element, mode);
      printer.print(impact);
    }
  }

  private static <E extends Enum<E>> E constant(Class<E> type, String name)
      throws UsageException {
    for (E constant : type.getEnumConstants()) {
      if (constant.name().equalsIgnoreCase(name)) {
        return constant;
      }
    }
    throw new UsageException(name + " isn't one of " + Arrays.toString(type.getEnumConstants()));
  }
}
