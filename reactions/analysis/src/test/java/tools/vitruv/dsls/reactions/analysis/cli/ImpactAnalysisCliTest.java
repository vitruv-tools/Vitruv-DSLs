package tools.vitruv.dsls.reactions.analysis.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import allElementTypes.AllElementTypesPackage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pcm_mockup.Pcm_mockupPackage;
import tools.vitruv.dsls.reactions.analysis.report.AnalysisReport;
import uml_mockup.Uml_mockupPackage;

/** Tests {@link ImpactAnalysisCli} with Reactions files. */
class ImpactAnalysisCliTest {
  private static final String PCM = Pcm_mockupPackage.eNS_URI;
  private static final String UML = Uml_mockupPackage.eNS_URI;
  private static final String HEADER = """
      import "%s" as pcm
      import "%s" as uml

      """.formatted(PCM, UML);

  /** Its reaction is in line 9, and calls a routine of the other file. */
  private static final String PCM_TO_UML = HEADER + """
      reactions: pcmToUml
      in reaction to changes in pcm
      execute actions in uml
      import routines shared

      reaction RepositoryCreated {
        after element pcm::Repository created
        call createPackage(affectedEObject)
      }
      """;
  private static final String SHARED = HEADER + """
      reactions: shared
      in reaction to changes in pcm
      execute actions in uml

      routine createPackage(pcm::Repository repository) {
        create {
          val umlPackage = new uml::UPackage
        }
      }
      """;

  @TempDir
  Path folder;

  private Path reactions;
  private Path output;
  private String printed;
  private String errors;

  @BeforeEach
  void writeReactions() throws IOException {
    reactions = folder.resolve("reactions");
    output = folder.resolve("build").resolve("report.json");
    Files.createDirectories(reactions.resolve("shared"));
    Files.writeString(reactions.resolve("PcmToUml.reactions"), PCM_TO_UML);
    Files.writeString(reactions.resolve("shared").resolve("Shared.reactions"), SHARED);
    Files.writeString(reactions.resolve("notes.txt"), "no Reactions");
  }

  private int run(Object... args) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ByteArrayOutputStream err = new ByteArrayOutputStream();
    int exitCode = new ImpactAnalysisCli(
        new PrintStream(out, true, StandardCharsets.UTF_8),
        new PrintStream(err, true, StandardCharsets.UTF_8))
        .run(List.of(args).stream().map(Object::toString).toArray(String[]::new));
    printed = out.toString(StandardCharsets.UTF_8);
    errors = err.toString(StandardCharsets.UTF_8);
    return exitCode;
  }

  private AnalysisReport report() throws IOException {
    try (Reader reader = Files.newBufferedReader(output)) {
      return AnalysisReport.read(reader);
    }
  }

  @Test
  void reactionsFilesInFolderAreAnalyzed() throws IOException {
    int exitCode = run("analyze", "--reactions", reactions, "--output", output);

    assertEquals("", errors);
    assertEquals(ImpactAnalysisCli.SUCCESS, exitCode);
    assertTrue(printed.contains("1 reactions and 2 routines"), printed);
    AnalysisReport report = report();
    assertEquals(
        Map.of("pcmToUml", "PcmToUml.reactions", "shared", "shared/Shared.reactions"),
        report.files());
    assertEquals(9, report.footprints().reactions().get(0).line());
    assertEquals(Set.of(PCM, UML), report.metamodels().metamodels());
  }

  @Test
  void onlyTheGivenSpecificationsAreAnalyzed() throws IOException {
    assertEquals(ImpactAnalysisCli.SUCCESS, run("analyze", "--output", output,
        "--reactions", reactions.resolve("PcmToUml.reactions"),
        "--reactions", reactions.resolve("shared").resolve("Shared.reactions"),
        "--specification", "pcmToUml"), () -> errors);
    // the imported routine still belongs to the specification
    assertEquals(Set.of("pcmToUml.shared"), report().footprints().routines().stream()
        .map(routine -> routine.id().specification() + "." + routine.id().segment())
        .collect(Collectors.toSet()));
  }

  @Test
  void metamodelsThatNoReactionUsesCanBeAdded() throws IOException {
    Path ecore = folder.resolve("model.ecore");
    Files.writeString(ecore, """
        <?xml version="1.0" encoding="UTF-8"?>
        <ecore:EPackage xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI"
            xmlns:ecore="http://www.eclipse.org/emf/2002/Ecore" name="a" nsPrefix="a" nsURI="%s"/>
        """.formatted(AllElementTypesPackage.eNS_URI));
    for (Object metamodel : List.of(ecore, AllElementTypesPackage.eNS_URI)) {
      assertEquals(ImpactAnalysisCli.SUCCESS, run("analyze", "--reactions", reactions,
          "--output", output, "--metamodel", metamodel), () -> errors);
      assertTrue(report().metamodels().metamodels().contains(AllElementTypesPackage.eNS_URI));
    }
  }

  @Test
  void warningsDontFail() throws IOException {
    Files.writeString(reactions.resolve("UmlToPcm.reactions"), HEADER + """
        reactions: umlToPcm
        in reaction to changes in uml
        execute actions in pcm

        reaction PackageCreated {
          after element uml::UPackage created
          call createRepository()
        }

        routine createRepository() {
          create {
            val repository = new pcm::Repository
          }
        }
        """);
    assertEquals(ImpactAnalysisCli.SUCCESS,
        run("analyze", "--reactions", reactions, "--output", output), () -> errors);
    assertTrue(printed.contains("1 possible cycles"), printed);
    assertEquals(1, report().cycles().size());
  }

  @Test
  void errorsInReactionsFailWithTheirPosition() throws IOException {
    Files.writeString(reactions.resolve("PcmToUml.reactions"),
        PCM_TO_UML.replace("pcm::Repository created", "pcm::Unknown created"));
    assertEquals(ImpactAnalysisCli.FAILURE,
        run("analyze", "--reactions", reactions, "--output", output));
    assertTrue(errors.contains("PcmToUml.reactions:10: "), errors);
    assertFalse(Files.exists(output));
  }

  @Test
  void missingInputFails() throws IOException {
    Path empty = Files.createDirectory(folder.resolve("empty"));
    for (List<Object> options : List.<List<Object>>of(
        List.of("--reactions", empty),
        List.of("--reactions", folder.resolve("missing.reactions")),
        List.of("--reactions", reactions, "--specification", "other"),
        List.of("--reactions", reactions, "--metamodel", "http://vitruv.tools/test/unknown"),
        List.of("--reactions", reactions, "--metamodel", folder.resolve("missing.ecore")))) {
      Object[] args = Stream.concat(
          Stream.of("analyze", "--output", output), options.stream()).toArray();
      assertEquals(ImpactAnalysisCli.FAILURE, run(args), options::toString);
      assertTrue(errors.startsWith("The analysis failed: "), errors);
      assertFalse(Files.exists(output));
    }
    assertEquals(ImpactAnalysisCli.FAILURE,
        run("query", "--report", output, "--element", PCM + "#Repository"));
    assertTrue(errors.contains("NoSuchFileException"), errors);
  }

  @Test
  void queriesAreAnsweredFromTheReport() {
    run("analyze", "--reactions", reactions, "--output", output);

    assertEquals(ImpactAnalysisCli.SUCCESS, run("query", "--report", output,
        "--element", PCM + "#Repository", "--change", "created"), () -> errors);
    assertTrue(printed.contains("Reactions that can run: 1"), printed);
    assertTrue(
        printed.contains("pcmToUml.RepositoryCreated (PcmToUml.reactions:9), certain"), printed);
    assertTrue(printed.contains("CREATED(" + UML + "#UPackage), certain"), printed);

    assertEquals(ImpactAnalysisCli.SUCCESS, run("query", "--report", output,
        "--element", UML + "#UPackage", "--mode", "SINGLE_STEP"), () -> errors);
    assertTrue(printed.contains("Reactions that deal with it: 1"), printed);
    assertTrue(printed.contains("createPackage in pcmToUml (shared/Shared.reactions:8): "),
        printed);
  }

  @Test
  void wrongUsageIsExplained() {
    for (List<Object> args : List.<List<Object>>of(
        List.of(),
        List.of("other"),
        List.of("analyze", "--output", output),
        List.of("analyze", "--reactions", reactions),
        List.of("analyze", "--reactions", reactions, "--output"),
        List.of("analyze", "--reactions", reactions, "--output", output, "--output", output),
        List.of("analyze", "--report", output),
        List.of("query", "--report", output),
        List.of("query", "--report", output, "--element", "a#B", "--mode", "OTHER"))) {
      assertEquals(ImpactAnalysisCli.WRONG_USAGE, run(args.toArray()), args::toString);
      assertTrue(errors.contains("analyze: analyzes Reactions"), errors);
    }
  }
}
