package tools.vitruv.dsls.reactions.analysis.cli;

import java.io.PrintStream;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import tools.vitruv.dsls.reactions.analysis.ChangeImpact;
import tools.vitruv.dsls.reactions.analysis.Fallback;
import tools.vitruv.dsls.reactions.analysis.Mention;
import tools.vitruv.dsls.reactions.analysis.ReactionFootprint;
import tools.vitruv.dsls.reactions.analysis.ReactionId;
import tools.vitruv.dsls.reactions.analysis.RoutineFootprint;
import tools.vitruv.dsls.reactions.analysis.RoutineId;
import tools.vitruv.dsls.reactions.analysis.SpecificationImpact;
import tools.vitruv.dsls.reactions.analysis.WitnessChain;
import tools.vitruv.dsls.reactions.analysis.report.AnalysisReport;

/** Prints the answers of impact queries for people to read. */
final class ImpactPrinter {
  private final AnalysisReport report;
  private final PrintStream out;
  private final Map<ReactionId, Integer> reactionLines = new HashMap<>();
  private final Map<RoutineId, Integer> routineLines = new HashMap<>();

  ImpactPrinter(AnalysisReport report, PrintStream out) {
    this.report = report;
    this.out = out;
    for (ReactionFootprint reaction : report.footprints().reactions()) {
      reactionLines.put(reaction.id(), reaction.line());
    }
    for (RoutineFootprint routine : report.footprints().routines()) {
      routineLines.put(routine.id(), routine.line());
    }
  }

  void print(ChangeImpact impact) {
    out.printf("Reactions that can run: %d%n", impact.reactions().size());
    impact.reactions().forEach((id, chain) -> {
      out.printf("  %s, %s%n", describe(id), certainty(chain));
      out.printf("    %s%n", chainText(chain));
    });
    out.printf("Changes that can happen: %d%n", impact.changes().size());
    impact.changes().forEach((change, chain) ->
        out.printf("  %s, %s%n", change, certainty(chain)));
  }

  void print(SpecificationImpact impact) {
    out.printf("Reactions that deal with it: %d%n", impact.reactions().size());
    impact.reactions().forEach((id, mention) ->
        out.printf("  %s: %s%n", describe(id), describe(mention)));
    out.printf("Routines that deal with it: %d%n", impact.routines().size());
    impact.routines().forEach((id, mention) ->
        out.printf("  %s: %s%n", describe(id), describe(mention)));
    out.println("What the reactions can cause:");
    print(impact.downstream());
  }

  private String describe(ReactionId id) {
    return id + " (" + location(id.segment(), reactionLines.get(id)) + ")";
  }

  private String describe(RoutineId id) {
    return id + " (" + location(id.segment(), routineLines.get(id)) + ")";
  }

  private String describe(Mention mention) {
    if (mention.isCertain()) {
      return mention.places().stream()
          .map(place -> place.name().toLowerCase(Locale.ROOT))
          .collect(Collectors.joining(", "));
    }
    Fallback fallback = mention.fallbacks().get(0);
    return "possibly, in " + fallback.code() + " ("
        + location(fallback.segment(), fallback.line()) + ")";
  }

  private String location(String segment, int line) {
    return report.fileOf(segment).orElse(segment) + ":" + line;
  }

  private static String certainty(WitnessChain chain) {
    return chain.isCertain() ? "certain" : "possible";
  }

  private static String chainText(WitnessChain chain) {
    return new WitnessChain(chain.start(), chain.steps(), List.of()).toString();
  }
}
